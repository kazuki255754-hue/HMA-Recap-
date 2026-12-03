package com.example.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import android.util.Log
import com.example.ensureFirebaseInitialized
import com.example.model.AudioMixSettings
import com.example.model.VoiceGender
import com.example.model.VoicePersona
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.math.tanh

private const val TAG = "VoiceoverManager"
private const val MASTER_SAMPLE_RATE = 24000

data class VoiceSynthesisResult(
    val file: File?,
    val usedGeminiAi: Boolean,
    val usedMaleDspShift: Boolean = false,
    val failureReason: String? = null
)

data class VoicePreviewResult(
    val played: Boolean,
    val usedGeminiAi: Boolean,
    val usedMaleDspShift: Boolean = false,
    val failureReason: String? = null
)

class VoiceoverManager(context: Context) {

    private val appContext = context.applicationContext
    private val ttsInitDeferred = CompletableDeferred<Boolean>()
    private val ttsMutex = Mutex()
    private var tts: TextToSpeech? = null
    @Volatile
    private var isTtsReady = false

    private var activeMediaPlayer: MediaPlayer? = null
    private val ttsModels = ConcurrentHashMap<String, GenerativeModel>()

    @Volatile
    private var customApiKey: String = ""

    fun setCustomApiKey(apiKey: String) {
        customApiKey = apiKey.trim()
    }

    init {
        tts = TextToSpeech(appContext) { status ->
            val ok = if (status == TextToSpeech.SUCCESS) {
                val myLocale = Locale.forLanguageTag("my-MM")
                val result = tts?.setLanguage(myLocale)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale.getDefault())
                }
                true
            } else {
                Log.w(TAG, "Local TextToSpeech init failed with status=$status")
                false
            }
            isTtsReady = ok
            if (!ttsInitDeferred.isCompleted) {
                ttsInitDeferred.complete(ok)
            }
        }
    }

    @OptIn(PublicPreviewAPI::class)
    private fun getGeminiTtsModel(
        voiceId: String,
        modelId: String = "gemini-3.1-flash-tts-preview"
    ): GenerativeModel {
        ensureFirebaseInitialized(appContext)
        val cacheKey = "$modelId:$voiceId"
        return ttsModels.getOrPut(cacheKey) {
            Firebase.ai.generativeModel(
                modelName = modelId,
                generationConfig = generationConfig {
                    responseModalities = listOf(ResponseModality.AUDIO)
                    speechConfig = SpeechConfig(voice = Voice(voiceId))
                }
            )
        }
    }

    private suspend fun awaitLocalTtsReady(): Boolean {
        if (isTtsReady) return true
        return withTimeoutOrNull(2500L) { ttsInitDeferred.await() } ?: false
    }

    private fun configureLocalTtsPersona(
        engine: TextToSpeech,
        persona: VoicePersona,
        rate: Float,
        forFileSynthesis: Boolean
    ): Boolean {
        engine.setSpeechRate(rate.coerceIn(0.70f, 1.65f))
        var matchedGenderVoice = false
        val wantMale = persona.gender == VoiceGender.MALE
        try {
            val voices = engine.voices
            if (voices != null) {
                val burmeseVoices = voices.filter { it.locale.language.equals("my", ignoreCase = true) }
                val candidates = burmeseVoices.ifEmpty { voices.toList() }
                val matched = candidates.firstOrNull { v ->
                    val name = v.name.lowercase(Locale.US)
                    if (wantMale) {
                        (name.contains("male") && !name.contains("female")) ||
                            name.contains("#male") || name.contains("-m-") || name.endsWith("_m") || name.endsWith("-m")
                    } else {
                        name.contains("female") || name.contains("#female") ||
                            name.contains("-f-") || name.endsWith("_f") || name.endsWith("-f")
                    }
                }
                if (matched != null) {
                    engine.voice = matched
                    matchedGenderVoice = true
                } else {
                    burmeseVoices.firstOrNull()?.let { engine.voice = it }
                }
            }
        } catch (_: Exception) {
        }

        // Most Android phones only ship a single female Burmese voice (`my-mm`).
        // For WAV file synthesis of Male presets when no native male TTS voice is installed,
        // synthesize clean neutral pitch (1.0f) first, then apply real WSOLA + resample formant/pitch
        // lowering on the PCM WAV so the output sounds authentically deep and masculine.
        val effectivePitch = when {
            forFileSynthesis && wantMale && !matchedGenderVoice -> 1.0f
            matchedGenderVoice -> persona.pitch
            else -> persona.fallbackPitch
        }
        engine.setPitch(effectivePitch.coerceIn(0.62f, 1.55f))
        return matchedGenderVoice
    }

    suspend fun previewVoiceWithAi(
        text: String,
        persona: VoicePersona,
        rate: Float
    ): VoicePreviewResult {
        if (text.isBlank()) return VoicePreviewResult(played = false, usedGeminiAi = false, failureReason = "Empty sample text")
        val cacheDir = File(appContext.cacheDir, "voice_previews").apply { mkdirs() }
        val key = "v2_${persona.id}_${(rate * 100).toInt()}_${text.hashCode()}"
        val cachedAiWav = File(cacheDir, "prev_ai_$key.wav")

        if (cachedAiWav.exists() && cachedAiWav.length() > 44L) {
            val played = playAudioFile(cachedAiWav)
            return VoicePreviewResult(played = played, usedGeminiAi = true)
        }

        val synthResult = synthesizeToWavDetailed(
            text = text,
            persona = persona,
            rate = rate,
            outputFile = cachedAiWav
        )

        val audioFile = synthResult.file
        if (audioFile != null && audioFile.exists() && audioFile.length() > 44L) {
            if (!synthResult.usedGeminiAi && audioFile == cachedAiWav) {
                // Never keep local fallback audio under the Gemini AI cache key
                val tempFallback = File(cacheDir, "prev_local_${System.nanoTime()}.wav")
                audioFile.copyTo(tempFallback, overwrite = true)
                cachedAiWav.delete()
                val played = playAudioFile(tempFallback)
                return VoicePreviewResult(
                    played = played,
                    usedGeminiAi = false,
                    usedMaleDspShift = synthResult.usedMaleDspShift,
                    failureReason = synthResult.failureReason
                )
            }
            val played = playAudioFile(audioFile)
            return VoicePreviewResult(
                played = played,
                usedGeminiAi = synthResult.usedGeminiAi,
                usedMaleDspShift = synthResult.usedMaleDspShift,
                failureReason = synthResult.failureReason
            )
        }
        val fallbackSpoken = speakPreviewFallback(text, persona, rate)
        return VoicePreviewResult(
            played = fallbackSpoken,
            usedGeminiAi = false,
            failureReason = synthResult.failureReason
        )
    }

    private fun speakPreviewFallback(
        text: String,
        persona: VoicePersona,
        rate: Float
    ): Boolean {
        stopPlayback()
        val engine = tts ?: return false
        if (!isTtsReady || text.isBlank()) return false

        configureLocalTtsPersona(engine, persona, rate, forFileSynthesis = false)
        val params = Bundle()
        val utteranceId = "preview_${UUID.randomUUID()}"
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
        return true
    }

    suspend fun playAudioFile(file: File): Boolean = withContext(Dispatchers.Main) {
        if (!file.exists() || file.length() <= 44L) return@withContext false
        stopPlayback()
        try {
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener { player ->
                    try {
                        player.release()
                    } catch (_: Exception) {
                    }
                    if (activeMediaPlayer === player) {
                        activeMediaPlayer = null
                    }
                }
                setOnErrorListener { player, _, _ ->
                    try {
                        player.release()
                    } catch (_: Exception) {
                    }
                    if (activeMediaPlayer === player) {
                        activeMediaPlayer = null
                    }
                    true
                }
                prepare()
                start()
            }
            activeMediaPlayer = mp
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed playing preview WAV file", e)
            false
        }
    }

    fun stop() {
        stopPlayback()
    }

    private fun stopPlayback() {
        try {
            activeMediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        } catch (_: Exception) {
        } finally {
            activeMediaPlayer = null
        }
        try {
            tts?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to stop TTS", e)
        }
    }

    /**
     * Synthesizes spoken Burmese narration using Gemini AI Neural TTS (`gemini-3.1-flash-tts-preview`)
     * with the selected studio voice (`Puck`, `Charon`, `Fenrir`, `Kore`, `Aoede`, `Leda`),
     * falling back cleanly to on-device Android TTS if offline or unavailable.
     */
    suspend fun synthesizeToWavDetailed(
        text: String,
        persona: VoicePersona,
        rate: Float,
        outputFile: File
    ): VoiceSynthesisResult {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return VoiceSynthesisResult(file = null, usedGeminiAi = false, failureReason = "Empty text")
        }
        outputFile.parentFile?.mkdirs()

        val (geminiFile, geminiErr) = synthesizeWithGeminiTts(cleanText, persona, rate, outputFile)
        if (geminiFile != null && geminiFile.exists() && geminiFile.length() > 44L) {
            return VoiceSynthesisResult(file = geminiFile, usedGeminiAi = true, failureReason = null)
        }

        val (localFile, usedMaleDspShift) = synthesizeWithLocalTts(cleanText, persona, rate, outputFile)
        return VoiceSynthesisResult(
            file = localFile,
            usedGeminiAi = false,
            usedMaleDspShift = usedMaleDspShift,
            failureReason = geminiErr
        )
    }

    private suspend fun synthesizeWithGeminiTts(
        text: String,
        persona: VoicePersona,
        rate: Float,
        outputFile: File
    ): Pair<File?, String?> = withContext(Dispatchers.IO) {
        try {
            val activeKey = customApiKey.trim()
            val paceInstruction = when {
                rate <= 0.88f -> "slow, calm, and deliberate pace"
                rate >= 1.18f -> "brisk, energetic, and lively pace"
                else -> "natural, steady movie recap storytelling pace"
            }
            val genderTimbreInstruction = if (persona.gender == VoiceGender.MALE) {
                "Speak in a distinctly deep, resonant adult male voice (${persona.voiceStyleHint})"
            } else {
                "Speak in a natural adult female voice (${persona.voiceStyleHint})"
            }
            val prompt = buildString {
                append("Read aloud ONLY the following Burmese narration text accurately in Burmese. ")
                append("$genderTimbreInstruction at a $paceInstruction. ")
                append("Do not add extra commentary or translations.\n\n")
                append(text)
            }

            val (audioBytes, mime) = if (activeKey.isNotEmpty()) {
                withTimeout(75_000L) {
                    synthesizeViaGeminiRestTts(
                        apiKey = activeKey,
                        prompt = prompt,
                        voiceName = persona.id
                    )
                }
            } else {
                if (ensureFirebaseInitialized(appContext) == null) {
                    return@withContext null to "FirebaseApp is not initialized"
                }
                val firebaseTtsModels = listOf("gemini-3.1-flash-tts-preview")
                var lastErr: Exception? = null
                var resultPair: Pair<ByteArray, String>? = null
                for (modelId in firebaseTtsModels) {
                    for (attempt in 1..2) {
                        try {
                            val model = getGeminiTtsModel(persona.id, modelId)
                            val response = withTimeout(30_000L) {
                                model.generateContent(prompt)
                            }
                            val audioPart = response.inlineDataParts.firstOrNull {
                                it.mimeType.startsWith("audio/", ignoreCase = true)
                            } ?: response.inlineDataParts.firstOrNull()
                            val bytes = audioPart?.inlineData
                            if (bytes != null && bytes.size > 44) {
                                resultPair = bytes to audioPart.mimeType.lowercase(Locale.US)
                                break
                            }
                            lastErr = IllegalStateException("Gemini TTS returned empty audio payload")
                        } catch (e: TimeoutCancellationException) {
                            lastErr = e
                            if (attempt < 2) {
                                delay(600L)
                                continue
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            lastErr = e
                            val msg = e.message.orEmpty()
                            if (isNonTransientClientOrAuthError(-1, msg) || !isModelUnavailableOrBusyError(-1, msg)) {
                                throw e
                            }
                            if (attempt < 2) {
                                delay(800L)
                            }
                        }
                    }
                    if (resultPair != null) break
                }
                resultPair ?: return@withContext null to (lastErr?.localizedMessage ?: "Gemini TTS failed")
            }

            if (audioBytes.size <= 44) {
                return@withContext null to "Gemini TTS returned empty audio payload"
            }

            val ok = decodeOrWrapAudioBytesToWav(audioBytes, mime, outputFile)
            if (ok && outputFile.exists() && outputFile.length() > 44L) {
                outputFile to null
            } else {
                null to "Unable to decode Gemini TTS audio ($mime)"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "Gemini TTS timed out for ${persona.id}; falling back to local TTS")
            null to "Gemini TTS request timed out"
        } catch (e: Exception) {
            val reason = e.localizedMessage ?: e.javaClass.simpleName
            Log.w(TAG, "Gemini TTS failed for ${persona.id}; falling back to local TTS: $reason")
            null to reason
        }
    }

    private suspend fun synthesizeViaGeminiRestTts(
        apiKey: String,
        prompt: String,
        voiceName: String
    ): Pair<ByteArray, String> {
        val payload = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", prompt))
                    )
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("responseModalities", JSONArray().put("AUDIO"))
                    put(
                        "speechConfig",
                        JSONObject().put(
                            "voiceConfig",
                            JSONObject().put(
                                "prebuiltVoiceConfig",
                                JSONObject().put("voiceName", voiceName)
                            )
                        )
                    )
                }
            )
        }.toString()

        val modelCandidates = listOf(
            "gemini-3.1-flash-tts-preview",
            "gemini-3.8-flash-tts",
            "gemini-3.8-flash-lite-tts"
        )
        var lastError: Exception? = null
        for ((modelIndex, modelId) in modelCandidates.withIndex()) {
            val maxAttempts = if (modelIndex == 0) 2 else 1
            for (attempt in 1..maxAttempts) {
                var conn: HttpURLConnection? = null
                try {
                    val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent")
                    conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 15_000
                        readTimeout = 35_000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                        setRequestProperty("x-goog-api-key", apiKey)
                    }
                    conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    if (code !in 200..299) {
                        val errMsg = runCatching {
                            JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                        }.getOrDefault("").ifBlank { "Gemini TTS HTTP $code" }
                        lastError = IllegalStateException(errMsg)

                        if (isNonTransientClientOrAuthError(code, errMsg)) {
                            throw lastError
                        }
                        if (attempt < maxAttempts && isTransientBusyError(code, errMsg)) {
                            delay(attempt * 1200L)
                            continue
                        }
                        if (isModelUnavailableOrBusyError(code, errMsg) && modelIndex < modelCandidates.lastIndex) {
                            delay(500L)
                            break
                        }
                        throw lastError
                    }

                    val root = JSONObject(body)
                    val parts = root.optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                        ?: throw IllegalStateException("Gemini TTS returned no parts")
                    for (i in 0 until parts.length()) {
                        val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                        val b64 = inline.optString("data")
                        val mime = inline.optString("mimeType", "audio/pcm").lowercase(Locale.US)
                        if (b64.isNotBlank()) {
                            return Base64.decode(b64, Base64.DEFAULT) to mime
                        }
                    }
                    throw IllegalStateException("Gemini TTS returned empty audio payload")
                } catch (e: TimeoutCancellationException) {
                    lastError = e
                    if (modelIndex < modelCandidates.lastIndex) break
                    throw e
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                    val msg = e.message.orEmpty()
                    if (isNonTransientClientOrAuthError(-1, msg)) {
                        throw e
                    }
                    if (attempt < maxAttempts && isTransientBusyError(-1, msg)) {
                        delay(attempt * 1200L)
                        continue
                    }
                    if (isModelUnavailableOrBusyError(-1, msg) && modelIndex < modelCandidates.lastIndex) {
                        break
                    }
                    throw e
                } finally {
                    conn?.disconnect()
                }
            }
        }
        throw lastError ?: IllegalStateException("Gemini TTS request failed")
    }

    private fun isNonTransientClientOrAuthError(code: Int, message: String): Boolean {
        if (code == 400 || code == 401 || code == 403) return true
        val lower = message.lowercase(Locale.US)
        return lower.contains("app check") ||
            Regex("\\b(?:400|401|403)\\b").containsMatchIn(lower) ||
            lower.contains("api key not valid") ||
            lower.contains("permission denied")
    }

    private fun isTransientBusyError(code: Int, message: String): Boolean {
        if (isNonTransientClientOrAuthError(code, message)) return false
        if (code == 429 || code == 500 || code == 502 || code == 503 || code == 504) return true
        val lower = message.lowercase(Locale.US)
        return lower.contains("high demand") ||
            lower.contains("overloaded") ||
            lower.contains("try again later") ||
            lower.contains("temporarily unavailable") ||
            lower.contains("unavailable") ||
            lower.contains("resource exhausted") ||
            lower.contains("resource_exhausted") ||
            lower.contains("rate limit") ||
            lower.contains("too many requests") ||
            lower.contains("503") ||
            lower.contains("429")
    }

    private fun isModelUnavailableOrBusyError(code: Int, message: String): Boolean {
        if (isNonTransientClientOrAuthError(code, message)) return false
        if (code == 404 || code == 410 || isTransientBusyError(code, message)) return true
        val lower = message.lowercase(Locale.US)
        return lower.contains("no longer available") ||
            lower.contains("not found") ||
            lower.contains("deprecated") ||
            lower.contains("not supported for generatecontent") ||
            lower.contains("unknown model")
    }

    private fun decodeOrWrapAudioBytesToWav(
        bytes: ByteArray,
        mimeType: String,
        outputFile: File
    ): Boolean {
        // Case 1: Already RIFF/WAVE
        if (bytes.size > 44 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()
        ) {
            FileOutputStream(outputFile).use { it.write(bytes) }
            return true
        }

        // Case 2: Raw PCM (e.g., audio/L16;rate=24000 or audio/pcm)
        if (mimeType.contains("l16") || mimeType.contains("pcm") || mimeType.contains("raw")) {
            val rateMatch = Regex("""rate=(\d+)""").find(mimeType)
            val sampleRate = rateMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(8000, 48000) ?: 24000
            val channelsMatch = Regex("""channels=(\d+)""").find(mimeType)
            val channels = channelsMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 2) ?: 1

            // If audio/L16 is big-endian per RFC 2586 when explicitly specified, check endianness; Gemini returns little-endian L16
            writeWavFromBytes(outputFile, bytes, sampleRate, channels)
            return true
        }

        // Case 3: Encoded format (MP3/OGG/AAC/FLAC) -> decode with MediaExtractor + MediaCodec to WAV
        val tempEncoded = File(outputFile.parentFile, "tmp_tts_${System.nanoTime()}.bin")
        return try {
            FileOutputStream(tempEncoded).use { it.write(bytes) }
            decodeEncodedAudioFileToWav(tempEncoded, outputFile)
        } catch (e: Exception) {
            Log.w(TAG, "Failed decoding encoded TTS audio ($mimeType)", e)
            false
        } finally {
            tempEncoded.delete()
        }
    }

    private fun decodeEncodedAudioFileToWav(inputFile: File, outputFile: File): Boolean {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        val pcmBuffer = ByteArrayOutputStream()
        var outSampleRate = MASTER_SAMPLE_RATE
        var outChannels = 1

        return try {
            extractor.setDataSource(inputFile.absolutePath)
            var audioTrack = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrack = i
                    format = fmt
                    break
                }
            }
            if (audioTrack < 0 || format == null) return false

            extractor.selectTrack(audioTrack)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            outSampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            } else {
                MASTER_SAMPLE_RATE
            }
            outChannels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            } else {
                1
            }

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val startWall = System.currentTimeMillis()
            while (!outputDone && (System.currentTimeMillis() - startWall) < 20_000L) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)
                        if (buf != null) {
                            val sz = extractor.readSampleData(buf, 0)
                            if (sz < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sz, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 5_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            outSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            outChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            val chunk = ByteArray(info.size)
                            outBuf.position(info.offset)
                            outBuf.get(chunk)
                            pcmBuffer.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            val rawBytes = pcmBuffer.toByteArray()
            if (rawBytes.size <= 44) return false
            writeWavFromBytes(outputFile, rawBytes, outSampleRate, outChannels)
            true
        } finally {
            try {
                codec?.stop()
                codec?.release()
            } catch (_: Exception) {
            }
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun synthesizeWithLocalTts(
        text: String,
        persona: VoicePersona,
        rate: Float,
        outputFile: File
    ): Pair<File?, Boolean> {
        var matchedGenderVoice = false
        val synthesizedFile = ttsMutex.withLock<File?> {
            val ready = awaitLocalTtsReady()
            val engine = tts ?: return@withLock null
            if (!ready || text.isBlank()) return@withLock null

            matchedGenderVoice = configureLocalTtsPersona(
                engine = engine,
                persona = persona,
                rate = rate,
                forFileSynthesis = true
            )

            withTimeoutOrNull(25_000L) {
                suspendCancellableCoroutine<File?> { continuation ->
                    val utteranceId = "export_${UUID.randomUUID()}"
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}
                        override fun onDone(id: String?) {
                            if (id == utteranceId && continuation.isActive) {
                                continuation.resume(if (outputFile.exists() && outputFile.length() > 44L) outputFile else null)
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(id: String?) {
                            if (id == utteranceId && continuation.isActive) {
                                continuation.resume(null)
                            }
                        }

                        override fun onError(id: String?, errorCode: Int) {
                            if (id == utteranceId && continuation.isActive) {
                                continuation.resume(null)
                            }
                        }
                    })

                    val params = Bundle()
                    val result = engine.synthesizeToFile(text, params, outputFile, utteranceId)
                    if (result != TextToSpeech.SUCCESS && continuation.isActive) {
                        continuation.resume(null)
                    }

                    continuation.invokeOnCancellation {
                        try {
                            engine.stop()
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        } ?: return null to false

        if (persona.gender == VoiceGender.MALE && !matchedGenderVoice) {
            val shifted = applyMaleFormantPitchShiftToWav(synthesizedFile, persona.fallbackPitch)
            return synthesizedFile to shifted
        }
        return synthesizedFile to false
    }

    private suspend fun applyMaleFormantPitchShiftToWav(file: File, shiftFactor: Float): Boolean = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() <= 44L) return@withContext false
        val mono = readWavAsMonoResampledFloat(file, MASTER_SAMPLE_RATE)
        if (mono.size < 256) return@withContext false
        val shifted = shiftPitchAndFormantsMono(mono, MASTER_SAMPLE_RATE, shiftFactor)
        if (shifted.isEmpty()) return@withContext false
        writeWavFromFloats(file, shifted, MASTER_SAMPLE_RATE)
        true
    }

    /**
     * Studio-grade audio mastering for a 20s recap part:
     * 1) Decodes & trims leading/trailing silence from the synthesized Burmese voiceover
     * 2) Pitch-preserving OLA time-fit if voiceover slightly exceeds target duration (no mid-word cutoff)
     * 3) RMS broadcast normalization + soft-knee limiter on Burmese narration
     * 4) Smooth envelope Auto-Ducking mix with original movie audio/SFX bed
     * 5) 15ms anti-click boundary fade-in/fade-out for seamless concatenation
     */
    suspend fun masterPartAudioWav(
        narrationWavFile: File?,
        originalAudioWavFile: File?,
        targetDurationMs: Long,
        mixSettings: AudioMixSettings,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        val safeTargetMs = targetDurationMs.coerceAtLeast(1000L)
        val totalSamples = ((MASTER_SAMPLE_RATE.toLong() * safeTargetMs) / 1000L).toInt().coerceAtLeast(MASTER_SAMPLE_RATE)

        val rawNarration = if (narrationWavFile != null && narrationWavFile.exists() && narrationWavFile.length() > 44L) {
            readWavAsMonoResampledFloat(narrationWavFile, MASTER_SAMPLE_RATE)
        } else {
            FloatArray(0)
        }

        val trimmedNarration = trimSilencePcm(rawNarration, MASTER_SAMPLE_RATE)
        val fittedNarration = if (trimmedNarration.isNotEmpty()) {
            val maxAllowedSamples = (totalSamples - (MASTER_SAMPLE_RATE * 0.12f).toInt()).coerceAtLeast(MASTER_SAMPLE_RATE / 2)
            val timeFitted = if (trimmedNarration.size > maxAllowedSamples) {
                olaTimeCompress(trimmedNarration, maxAllowedSamples, MASTER_SAMPLE_RATE)
            } else {
                trimmedNarration
            }
            val voiceGain = (mixSettings.narrationGainPercent / 100f).coerceIn(0.6f, 1.8f)
            normalizeAndLimitVoice(timeFitted, targetRms = 0.22f * voiceGain)
        } else {
            FloatArray(0)
        }

        val origBedRatio = (mixSettings.originalBgmPercent / 100f).coerceIn(0f, 0.70f)
        val rawOriginal = if (origBedRatio > 0.005f &&
            originalAudioWavFile != null &&
            originalAudioWavFile.exists() &&
            originalAudioWavFile.length() > 44L
        ) {
            val loaded = readWavAsMonoResampledFloat(originalAudioWavFile, MASTER_SAMPLE_RATE)
            if (loaded.isNotEmpty()) normalizeAndLimitVoice(loaded, targetRms = 0.16f) else FloatArray(0)
        } else {
            FloatArray(0)
        }

        val voiceEnvelope = if (fittedNarration.isNotEmpty() && rawOriginal.isNotEmpty() && mixSettings.autoDuckingEnabled) {
            computeSpeechEnvelope(fittedNarration, totalSamples, MASTER_SAMPLE_RATE)
        } else {
            FloatArray(0)
        }

        val master = FloatArray(totalSamples)
        val leadPadSamples = (MASTER_SAMPLE_RATE * 0.06f).toInt()
        for (i in 0 until totalSamples) {
            val voiceIdx = i - leadPadSamples
            val v = if (voiceIdx in fittedNarration.indices) fittedNarration[voiceIdx] else 0f

            val bg = if (i in rawOriginal.indices && origBedRatio > 0.005f) {
                val duckFactor = if (voiceEnvelope.isNotEmpty()) {
                    // Duck BGM smoothly to 26% of its bed level while narrator speaks
                    1f - (0.74f * voiceEnvelope[i])
                } else {
                    1f
                }
                rawOriginal[i] * origBedRatio * duckFactor
            } else {
                0f
            }

            // Soft limiter sum
            val mixed = v + bg
            master[i] = if (abs(mixed) > 0.85f) {
                tanh(mixed.toDouble()).toFloat() * 0.96f
            } else {
                mixed
            }
        }

        // Apply 15ms boundary fade-in & fade-out for zero-pop concatenation
        val fadeSamples = ((MASTER_SAMPLE_RATE * 15) / 1000).coerceAtMost(totalSamples / 4)
        for (i in 0 until fadeSamples) {
            val gain = i.toFloat() / fadeSamples.toFloat()
            master[i] *= gain
            master[totalSamples - 1 - i] *= gain
        }

        writeWavFromFloats(outputFile, master, MASTER_SAMPLE_RATE)
        outputFile
    }

    private fun trimSilencePcm(pcm: FloatArray, sampleRate: Int): FloatArray {
        if (pcm.isEmpty()) return pcm
        val threshold = 0.012f
        var start = 0
        while (start < pcm.size && abs(pcm[start]) < threshold) start++
        var end = pcm.lastIndex
        while (end > start && abs(pcm[end]) < threshold) end--
        if (start >= end) return FloatArray(0)

        val pad = (sampleRate * 0.08f).toInt()
        val paddedStart = (start - pad).coerceAtLeast(0)
        val paddedEnd = (end + pad).coerceAtMost(pcm.lastIndex)
        return pcm.copyOfRange(paddedStart, paddedEnd + 1)
    }

    /**
     * Pitch-preserving Overlap-Add (OLA) time compression to cleanly fit slightly long
     * Burmese narration inside the 20s segment without abrupt mid-word cutoffs or chipmunk pitch.
     */
    private fun olaTimeCompress(input: FloatArray, targetLength: Int, sampleRate: Int): FloatArray {
        if (input.size <= targetLength || targetLength <= 0) return input
        val winSize = (sampleRate * 0.045f).toInt().coerceIn(256, 2048) // 45ms Hann grain
        val synthesisHop = winSize / 2
        val speedRatio = (input.size.toDouble() / targetLength.toDouble()).coerceIn(1.0, 1.55)
        val analysisHop = (synthesisHop * speedRatio).toInt().coerceAtLeast(synthesisHop + 1)

        val out = FloatArray(targetLength)
        val weightSum = FloatArray(targetLength)
        val window = FloatArray(winSize) { i ->
            (0.5 * (1.0 - kotlin.math.cos(2.0 * Math.PI * i / (winSize - 1)))).toFloat()
        }

        var inPos = 0
        var outPos = 0
        while (outPos < targetLength && inPos + winSize <= input.size) {
            val len = minOf(winSize, targetLength - outPos)
            for (i in 0 until len) {
                val w = window[i]
                out[outPos + i] += input[inPos + i] * w
                weightSum[outPos + i] += w
            }
            inPos += analysisHop
            outPos += synthesisHop
        }

        for (i in out.indices) {
            if (weightSum[i] > 1e-4f) {
                out[i] /= weightSum[i]
            }
        }
        return out
    }

    private fun normalizeAndLimitVoice(pcm: FloatArray, targetRms: Float): FloatArray {
        if (pcm.isEmpty()) return pcm
        var sumSq = 0.0
        var activeCount = 0
        for (s in pcm) {
            if (abs(s) > 0.01f) {
                sumSq += s * s
                activeCount++
            }
        }
        if (activeCount < 64) return pcm
        val currentRms = sqrt(sumSq / activeCount.toDouble()).toFloat().coerceAtLeast(1e-4f)
        val gain = (targetRms / currentRms).coerceIn(0.35f, 4.5f)
        return FloatArray(pcm.size) { i ->
            val scaled = pcm[i] * gain
            if (abs(scaled) > 0.82f) tanh(scaled.toDouble()).toFloat() * 0.94f else scaled
        }
    }

    private fun computeSpeechEnvelope(voicePcm: FloatArray, totalSamples: Int, sampleRate: Int): FloatArray {
        val env = FloatArray(totalSamples)
        val leadPad = (sampleRate * 0.06f).toInt()
        val attackCoeff = 1f / (sampleRate * 0.14f)
        val releaseCoeff = 1f / (sampleRate * 0.32f)
        var current = 0f
        for (i in 0 until totalSamples) {
            val vIdx = i - leadPad
            val level = if (vIdx in voicePcm.indices) abs(voicePcm[vIdx]) else 0f
            val target = if (level > 0.025f) 1f else 0f
            current = if (target > current) {
                (current + attackCoeff).coerceAtMost(1f)
            } else {
                (current - releaseCoeff).coerceAtLeast(0f)
            }
            env[i] = current
        }
        return env
    }

    private fun readWavAsMonoResampledFloat(file: File, targetRate: Int): FloatArray {
        return try {
            FileInputStream(file).use { fis ->
                val all = fis.readBytes()
                if (all.size < 44) return FloatArray(0)
                if (String(all, 0, 4, Charsets.US_ASCII) != "RIFF" ||
                    String(all, 8, 4, Charsets.US_ASCII) != "WAVE"
                ) {
                    return FloatArray(0)
                }

                var pos = 12
                var channels = 1
                var sampleRate = targetRate
                var bitsPerSample = 16
                var dataStart = -1
                var dataSize = 0

                while (pos + 8 <= all.size) {
                    val id = String(all, pos, 4, Charsets.US_ASCII)
                    val sz = ByteBuffer.wrap(all, pos + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
                    if (id == "fmt " && sz >= 16 && pos + 8 + 16 <= all.size) {
                        val bb = ByteBuffer.wrap(all, pos + 8, 16).order(ByteOrder.LITTLE_ENDIAN)
                        bb.short // format
                        channels = bb.short.toInt().coerceAtLeast(1)
                        sampleRate = bb.int.coerceAtLeast(8000)
                        bb.int // byteRate
                        bb.short // blockAlign
                        bitsPerSample = bb.short.toInt().coerceAtLeast(8)
                    } else if (id == "data") {
                        dataStart = pos + 8
                        dataSize = minOf(sz.coerceAtLeast(0), all.size - dataStart)
                        break
                    }
                    val step = 8 + sz.coerceAtLeast(0) + (sz and 1)
                    if (step <= 8) break
                    pos += step
                }

                if (dataStart < 0 || dataSize <= 0 || bitsPerSample != 16) return FloatArray(0)
                val bytesPerFrame = channels * 2
                val frameCount = dataSize / bytesPerFrame
                if (frameCount <= 0) return FloatArray(0)

                val shortBuf = ByteBuffer.wrap(all, dataStart, dataSize)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .asShortBuffer()

                val monoSrc = FloatArray(frameCount)
                for (f in 0 until frameCount) {
                    var sum = 0f
                    for (c in 0 until channels) {
                        sum += shortBuf.get(f * channels + c) / 32768f
                    }
                    monoSrc[f] = sum / channels
                }

                if (sampleRate == targetRate) {
                    monoSrc
                } else {
                    val outLen = ((frameCount.toLong() * targetRate) / sampleRate).toInt().coerceAtLeast(1)
                    val ratio = sampleRate.toDouble() / targetRate.toDouble()
                    FloatArray(outLen) { i ->
                        val srcPos = i * ratio
                        val idx0 = srcPos.toInt().coerceIn(0, frameCount - 1)
                        val idx1 = (idx0 + 1).coerceAtMost(frameCount - 1)
                        val frac = (srcPos - idx0).toFloat()
                        monoSrc[idx0] * (1f - frac) + monoSrc[idx1] * frac
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed reading WAV PCM: ${file.name}", e)
            FloatArray(0)
        }
    }

    private fun writeWavFromBytes(file: File, pcmBytes: ByteArray, sampleRate: Int, channels: Int) {
        file.parentFile?.mkdirs()
        val dataBytes = pcmBytes.size.toLong()
        val byteRate = sampleRate * channels * 16 / 8
        BufferedOutputStream(FileOutputStream(file)).use { out ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt((36L + dataBytes).toInt())
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16)
                putShort(1)
                putShort(channels.toShort())
                putInt(sampleRate)
                putInt(byteRate)
                putShort((channels * 2).toShort())
                putShort(16)
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(dataBytes.toInt())
            }.array()
            out.write(header)
            out.write(pcmBytes)
        }
    }

    private fun writeWavFromFloats(file: File, samples: FloatArray, sampleRate: Int) {
        file.parentFile?.mkdirs()
        val dataBytes = samples.size.toLong() * 2L
        val byteRate = sampleRate * 1 * 16 / 8
        BufferedOutputStream(FileOutputStream(file)).use { out ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt((36L + dataBytes).toInt())
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16)
                putShort(1)
                putShort(1)
                putInt(sampleRate)
                putInt(byteRate)
                putShort(2)
                putShort(16)
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(dataBytes.toInt())
            }.array()
            out.write(header)

            val chunk = ByteArray(4096)
            var cIdx = 0
            for (s in samples) {
                val clamped = (s.coerceIn(-1f, 1f) * 32767f).toInt()
                chunk[cIdx++] = (clamped and 0xFF).toByte()
                chunk[cIdx++] = ((clamped shr 8) and 0xFF).toByte()
                if (cIdx >= chunk.size) {
                    out.write(chunk, 0, cIdx)
                    cIdx = 0
                }
            }
            if (cIdx > 0) {
                out.write(chunk, 0, cIdx)
            }
        }
    }

    fun release() {
        stopPlayback()
        try {
            tts?.shutdown()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to release TTS", e)
        } finally {
            tts = null
            isTtsReady = false
        }
    }

    companion object {
        /**
         * Shifts both fundamental pitch and vocal-tract formants downward by [shiftFactor]
         * (e.g., 0.68f for deep baritone male) while preserving exact speaking duration via WSOLA.
         */
        internal fun shiftPitchAndFormantsMono(
            input: FloatArray,
            sampleRate: Int,
            shiftFactor: Float
        ): FloatArray {
            if (input.size < 256 || sampleRate <= 0) return input
            val safeShift = shiftFactor.coerceIn(0.60f, 0.92f)

            val stretchedLen = (input.size / safeShift.toDouble()).toInt().coerceAtLeast(input.size)
            val pitched = FloatArray(stretchedLen) { i ->
                val srcPos = i * safeShift.toDouble()
                val idx0 = srcPos.toInt().coerceIn(0, input.lastIndex)
                val idx1 = (idx0 + 1).coerceAtMost(input.lastIndex)
                val frac = (srcPos - idx0).toFloat()
                input[idx0] * (1f - frac) + input[idx1] * frac
            }

            val compressed = wsolaTimeCompress(pitched, input.size, sampleRate)
            return applyBaritoneWarmthFilter(compressed, sampleRate)
        }

        private fun wsolaTimeCompress(
            input: FloatArray,
            targetLength: Int,
            sampleRate: Int
        ): FloatArray {
            val rawWin = (sampleRate * 0.040f).toInt().coerceIn(256, 2048)
            val winSize = rawWin and 1.inv() // even size for symmetric 50% Hann overlap
            val synHop = winSize / 2
            if (input.size <= targetLength || input.size <= winSize + synHop || targetLength <= winSize) {
                return if (input.size >= targetLength) input.copyOf(targetLength) else input
            }

            val maxLag = (sampleRate * 0.010f).toInt().coerceIn(16, synHop)
            val hann = FloatArray(winSize) { i ->
                (0.5 * (1.0 - kotlin.math.cos(2.0 * Math.PI * i / (winSize - 1)))).toFloat()
            }

            val out = FloatArray(targetLength)
            val weightSum = FloatArray(targetLength)

            // Seed first grain at 0
            for (i in 0 until minOf(winSize, targetLength)) {
                val w = hann[i]
                out[i] += input[i] * w
                weightSum[i] += w
            }

            var prevInPos = 0
            var outPos = synHop
            val stepRatio = (input.size - winSize).toDouble() / (targetLength - winSize).coerceAtLeast(1).toDouble()

            while (outPos < targetLength) {
                val nomInPos = (outPos * stepRatio).toInt().coerceIn(0, input.size - winSize)
                val naturalPos = (prevInPos + synHop).coerceIn(0, input.size - synHop)

                var natEnergy = 0.0
                var k = 0
                while (k < synHop) {
                    val v = input[naturalPos + k].toDouble()
                    natEnergy += v * v
                    k += 2
                }

                val bestInPos = if (natEnergy < 1e-5) {
                    nomInPos
                } else {
                    val minCand = (nomInPos - maxLag).coerceAtLeast(0)
                    val maxCand = (nomInPos + maxLag).coerceAtMost(input.size - winSize)
                    var bestPos = nomInPos
                    var bestScore = Double.NEGATIVE_INFINITY
                    var cand = minCand
                    while (cand <= maxCand) {
                        var dot = 0.0
                        var candEnergy = 0.0
                        var j = 0
                        while (j < synHop) {
                            val a = input[naturalPos + j].toDouble()
                            val b = input[cand + j].toDouble()
                            dot += a * b
                            candEnergy += b * b
                            j += 2
                        }
                        val score = if (candEnergy > 1e-7) dot / sqrt(candEnergy) else 0.0
                        if (score > bestScore) {
                            bestScore = score
                            bestPos = cand
                        }
                        cand += 2
                    }
                    bestPos
                }

                val len = minOf(winSize, targetLength - outPos, input.size - bestInPos)
                for (i in 0 until len) {
                    val w = hann[i]
                    out[outPos + i] += input[bestInPos + i] * w
                    weightSum[outPos + i] += w
                }
                prevInPos = bestInPos
                outPos += synHop
            }

            for (i in out.indices) {
                if (weightSum[i] > 1e-4f) {
                    out[i] /= weightSum[i]
                }
            }
            return out
        }

        private fun applyBaritoneWarmthFilter(pcm: FloatArray, sampleRate: Int): FloatArray {
            if (pcm.isEmpty()) return pcm
            val alphaLow = ((2.0 * Math.PI * 240.0) / sampleRate).coerceIn(0.01, 0.35).toFloat()
            val alphaHigh = ((2.0 * Math.PI * 5200.0) / sampleRate).coerceIn(0.25, 0.92).toFloat()
            var lp = 0f
            var smoothed = 0f
            return FloatArray(pcm.size) { i ->
                val x = pcm[i]
                lp += alphaLow * (x - lp)
                val warm = x + 0.28f * lp
                smoothed += alphaHigh * (warm - smoothed)
                if (abs(smoothed) > 0.88f) tanh(smoothed.toDouble()).toFloat() * 0.95f else smoothed
            }
        }
    }
}
