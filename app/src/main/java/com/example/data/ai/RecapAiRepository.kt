package com.example.data.ai

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.ensureFirebaseInitialized
import com.example.media.PreparedSegmentAudio
import com.example.media.SegmentAudioPrepService
import com.example.model.ScenePart
import com.example.model.SourceAudioLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

private const val TAG = "RecapAiRepository"

data class GeneratedSceneScript(
    val partNumber: Int,
    val originalSummary: String,
    val burmeseNarration: String
)

class RecapAiRepository(context: Context) {

    private val appContext = context.applicationContext ?: context

    @Volatile
    private var customApiKey: String = ""

    fun setCustomApiKey(apiKey: String) {
        customApiKey = apiKey.trim()
    }

    private fun createStructuredModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema
    ): GenerativeModel {
        ensureFirebaseInitialized(appContext)
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = schema
                maxOutputTokens = STRUCTURED_MAX_OUTPUT_TOKENS
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )
    }

    private val audioTranscriptionSchema = Schema.obj(
        properties = mapOf(
            "parts" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "partNumber" to Schema.integer(description = "1-based part number matching the input clip"),
                        "originalText" to Schema.string(description = "Verbatim transcription of original spoken dialogue/audio heard in the 20s clip in its original language")
                    )
                ),
                description = "Transcribed original spoken text per 20s part"
            )
        )
    )

    private val audioTranscriptionModel by lazy {
        createStructuredModel(
            modelName = PRIMARY_MODEL,
            level = thinkingLevelForModel(PRIMARY_MODEL),
            schema = audioTranscriptionSchema
        )
    }

    private val audioTranscriptionFallbackModel by lazy {
        createStructuredModel(
            modelName = FALLBACK_MODEL,
            level = thinkingLevelForModel(FALLBACK_MODEL),
            schema = audioTranscriptionSchema
        )
    }

    suspend fun transcribeOriginalAudioParts(
        videoTitle: String,
        scenes: List<ScenePart>,
        audioFilesByPartIndex: Map<Int, File>,
        preparedAudioByPartIndex: Map<Int, PreparedSegmentAudio> = emptyMap(),
        sourceLanguage: SourceAudioLanguage = SourceAudioLanguage.AUTO,
        parallelWorkers: Int = 3,
        onBatchCompleted: (batchScripts: List<GeneratedSceneScript>, progressPct: Int) -> Unit = { _, _ -> }
    ): Result<List<GeneratedSceneScript>> {
        return try {
            val activeKey = customApiKey.trim()
            if (activeKey.isEmpty()) {
                ensureFirebaseInitialized(appContext)
                    ?: return Result.failure(IllegalStateException("Firebase unavailable. Enter your Gemini API Key in the About tab."))
            }
            val effectivePrepared = preparedAudioByPartIndex.ifEmpty {
                audioFilesByPartIndex.mapNotNull { (idx, file) ->
                    val part = scenes.getOrNull(idx) ?: return@mapNotNull null
                    if (!file.exists() || file.length() <= 44L) return@mapNotNull null
                    idx to PreparedSegmentAudio(
                        partIndex = idx,
                        partId = part.id,
                        wavFile = file,
                        durationMs = part.durationSec * 1000L,
                        fileSizeBytes = file.length(),
                        rmsEnergy = 0.05,
                        hasSpeechSignal = true
                    )
                }.toMap()
            }
            val batches = SegmentAudioPrepService.buildGeminiTranslationBatches(
                scenes = scenes,
                preparedByPartIndex = effectivePrepared,
                maxItemsPerBatch = 5
            )
            if (batches.isEmpty()) return Result.success(emptyList())

            val workerCount = parallelWorkers.coerceIn(1, 5)
            val semaphore = Semaphore(workerCount)
            val completedCount = AtomicInteger(0)
            val totalBatches = batches.size.coerceAtLeast(1)

            val batchResults = coroutineScope {
                batches.mapIndexed { batchIdx, batch ->
                    async {
                        semaphore.withPermit {
                            val headerPrompt = buildString {
                                appendLine("You are an expert movie dialogue speech-to-text transcriber.")
                                appendLine("Movie Title: $videoTitle | Batch ${batchIdx + 1}/$totalBatches")
                                appendLine("Source Spoken Language Focus: ${sourceLanguage.promptHint}")
                                appendLine("Task: Listen closely to each attached 20-second audio clip and transcribe ONLY the exact original spoken dialogue/speech in its original language (${sourceLanguage.promptHint}) into 'originalText'.")
                                appendLine("Do NOT translate into Burmese or another language. Keep exact original words.")
                                appendLine("If a clip has only music, SFX, or silence with no speech, return a brief bracketed note like '[Music / SFX]' or '[Silent scene]'.")
                            }

                            val rawJson = if (activeKey.isNotEmpty()) {
                                withTimeout(90_000L) {
                                    val partsJson = JSONArray().apply {
                                        put(JSONObject().put("text", headerPrompt))
                                        for ((partIndex, part) in batch) {
                                            val prepared = effectivePrepared[partIndex]
                                            val fallbackFile = audioFilesByPartIndex[partIndex]
                                            val validAudioFile = (prepared?.wavFile ?: fallbackFile)
                                                ?.takeIf { it.exists() && it.length() > 44L }

                                            put(
                                                JSONObject().put(
                                                    "text",
                                                    buildString {
                                                        append("[Part ${part.id} | ${part.startFormatted}-${part.endFormatted}]")
                                                        if (validAudioFile == null) {
                                                            append(" (No audio file extracted)")
                                                        } else if (prepared != null && !prepared.hasSpeechSignal) {
                                                            append(" (Low speech energy / SFX-ambient clip)")
                                                        }
                                                    }
                                                )
                                            )
                                            if (validAudioFile != null) {
                                                val mime = prepared?.geminiMimeType ?: "audio/wav"
                                                val bytes = validAudioFile.readBytes()
                                                if (bytes.size <= 12 * 1024 * 1024) {
                                                    put(bytesToInlinePart(bytes, mime))
                                                }
                                            }
                                        }
                                    }
                                    callGeminiRestJson(
                                        apiKey = activeKey,
                                        partsArray = partsJson,
                                        schemaJson = buildAudioTranscriptionRestSchema()
                                    )
                                }
                            } else {
                                executeFirebaseWithFallback(audioTranscriptionModel, audioTranscriptionFallbackModel) { model ->
                                    val accumulated = StringBuilder()
                                    model.generateContentStream(
                                        content {
                                            text(headerPrompt)
                                            for ((partIndex, part) in batch) {
                                                val prepared = effectivePrepared[partIndex]
                                                val fallbackFile = audioFilesByPartIndex[partIndex]
                                                val validAudioFile = (prepared?.wavFile ?: fallbackFile)
                                                    ?.takeIf { it.exists() && it.length() > 44L }

                                                text(
                                                    buildString {
                                                        append("[Part ${part.id} | ${part.startFormatted}-${part.endFormatted}]")
                                                        if (validAudioFile == null) {
                                                            append(" (No audio file extracted)")
                                                        } else if (prepared != null && !prepared.hasSpeechSignal) {
                                                            append(" (Low speech energy / SFX-ambient clip)")
                                                        }
                                                    }
                                                )
                                                if (validAudioFile != null) {
                                                    val mime = prepared?.geminiMimeType ?: "audio/wav"
                                                    val bytes = validAudioFile.readBytes()
                                                    if (bytes.size <= 12 * 1024 * 1024) {
                                                        inlineData(bytes, mime)
                                                    }
                                                }
                                            }
                                        }
                                    ).collect { chunk ->
                                        val delta = chunk.text
                                        if (!delta.isNullOrEmpty()) {
                                            accumulated.append(delta)
                                        }
                                    }
                                    accumulated.toString().trim().ifEmpty {
                                        throw IllegalStateException("Gemini returned an empty transcription response on batch ${batchIdx + 1}.")
                                    }
                                }
                            }
                            val json = JSONObject(rawJson)
                            val partsArray = json.getJSONArray("parts")
                            val batchParsed = buildList {
                                for (i in 0 until partsArray.length()) {
                                    val item = partsArray.getJSONObject(i)
                                    val fallbackPartNum = batch.getOrNull(i)?.second?.id ?: (i + 1)
                                    add(
                                        GeneratedSceneScript(
                                            partNumber = item.optInt("partNumber", fallbackPartNum),
                                            originalSummary = item.optString("originalText", ""),
                                            burmeseNarration = ""
                                        )
                                    )
                                }
                            }
                            val done = completedCount.incrementAndGet()
                            val pct = ((done.toFloat() / totalBatches) * 100f).toInt().coerceIn(5, 100)
                            onBatchCompleted(batchParsed, pct)
                            batchParsed
                        }
                    }
                }.awaitAll()
            }

            val allParsed = batchResults.flatten().sortedBy { it.partNumber }
            Result.success(allParsed)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Audio transcription timed out", e)
            Result.failure(IllegalStateException("Original audio transcription timed out on a batch. Already-transcribed parts were kept."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Audio transcription failed", e)
            Result.failure(e)
        }
    }

    private val burmeseTranslationSchema = Schema.obj(
        properties = mapOf(
            "parts" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "partNumber" to Schema.integer(description = "1-based part number matching input"),
                        "burmeseNarration" to Schema.string(description = "Natural, engaging Burmese spoken voiceover narration translated from the part's original script")
                    )
                ),
                description = "Sequential Burmese spoken voiceover scripts matching each input part"
            )
        )
    )

    private val burmeseTranslationModel by lazy {
        createStructuredModel(
            modelName = PRIMARY_MODEL,
            level = thinkingLevelForModel(PRIMARY_MODEL),
            schema = burmeseTranslationSchema
        )
    }

    private val burmeseTranslationFallbackModel by lazy {
        createStructuredModel(
            modelName = FALLBACK_MODEL,
            level = thinkingLevelForModel(FALLBACK_MODEL),
            schema = burmeseTranslationSchema
        )
    }

    suspend fun translatePartsToBurmeseVoiceover(
        videoTitle: String,
        scenes: List<ScenePart>,
        sourceLanguage: SourceAudioLanguage = SourceAudioLanguage.AUTO,
        parallelWorkers: Int = 3,
        onBatchCompleted: (batchScripts: List<GeneratedSceneScript>, progressPct: Int) -> Unit = { _, _ -> }
    ): Result<List<GeneratedSceneScript>> {
        return try {
            if (scenes.isEmpty()) return Result.success(emptyList())
            val activeKey = customApiKey.trim()
            if (activeKey.isEmpty()) {
                ensureFirebaseInitialized(appContext)
                    ?: return Result.failure(IllegalStateException("Firebase unavailable. Enter your Gemini API Key in the About tab."))
            }

            val indexedBatches = scenes.mapIndexed { idx, part -> idx to part }.chunked(10)
            val totalBatches = indexedBatches.size.coerceAtLeast(1)
            val workerCount = parallelWorkers.coerceIn(1, 5)
            val semaphore = Semaphore(workerCount)
            val completedCount = AtomicInteger(0)

            val batchResults = coroutineScope {
                indexedBatches.mapIndexed { batchIdx, batch ->
                    async {
                        semaphore.withPermit {
                            val firstIdx = batch.first().first
                            val lastIdx = batch.last().first
                            val prevHint = scenes.getOrNull(firstIdx - 1)
                                ?.let { it.burmeseText.ifBlank { it.originalText } }
                                ?.trim()
                                ?.takeIf { it.isNotEmpty() }
                                ?.takeLast(140)
                            val nextHint = scenes.getOrNull(lastIdx + 1)
                                ?.let { it.burmeseText.ifBlank { it.originalText } }
                                ?.trim()
                                ?.takeIf { it.isNotEmpty() }
                                ?.take(140)

                            val promptText = buildString {
                                appendLine("You are an expert Burmese Movie Recap narrator and translator.")
                                appendLine("Movie Title: $videoTitle | Batch ${batchIdx + 1}/$totalBatches")
                                appendLine("Source Language Context: ${sourceLanguage.promptHint}")
                                appendLine("Task: Convert each 20-second part's original dialogue/summary into natural, smooth, engaging spoken Burmese narration (မြန်မာအသံထပ် စကားပြေ) ready for voiceover dubbing.")
                                appendLine("Return ONLY fluent Burmese spoken narration in 'burmeseNarration' matching each 'partNumber' 1-to-1. Do NOT echo foreign original text.")
                                appendLine("If a part is silent or music/SFX only (e.g. '[Silent scene]' or '[Music / SFX]'), write a short, cohesive 1-sentence Burmese narrative transition fitting the movie flow.")
                                if (prevHint != null) {
                                    appendLine("Previous context before Part ${batch.first().second.id}: $prevHint")
                                }
                                if (nextHint != null) {
                                    appendLine("Upcoming context after Part ${batch.last().second.id}: $nextHint")
                                }
                                appendLine()
                                appendLine("Parts to convert:")
                                batch.forEach { (_, part) ->
                                    val inputScript = part.originalText.ifBlank { part.burmeseText }.trim()
                                        .ifEmpty { "(Continue movie narration smoothly)" }
                                    appendLine("[Part ${part.id} | ${part.startFormatted}-${part.endFormatted}] $inputScript")
                                }
                            }

                            val rawJson = if (activeKey.isNotEmpty()) {
                                withTimeout(90_000L) {
                                    val partsJson = JSONArray().put(JSONObject().put("text", promptText))
                                    callGeminiRestJson(
                                        apiKey = activeKey,
                                        partsArray = partsJson,
                                        schemaJson = buildBurmeseTranslationRestSchema()
                                    )
                                }
                            } else {
                                executeFirebaseWithFallback(burmeseTranslationModel, burmeseTranslationFallbackModel) { model ->
                                    val accumulated = StringBuilder()
                                    model.generateContentStream(promptText).collect { chunk ->
                                        val delta = chunk.text
                                        if (!delta.isNullOrEmpty()) {
                                            accumulated.append(delta)
                                        }
                                    }
                                    accumulated.toString().trim().ifEmpty {
                                        throw IllegalStateException("Gemini returned an empty Burmese translation response on batch ${batchIdx + 1}.")
                                    }
                                }
                            }

                            val json = JSONObject(rawJson)
                            val partsArray = json.getJSONArray("parts")
                            val batchParsed = buildList {
                                for (i in 0 until partsArray.length()) {
                                    val item = partsArray.getJSONObject(i)
                                    val fallbackPartNum = batch.getOrNull(i)?.second?.id ?: (i + 1)
                                    add(
                                        GeneratedSceneScript(
                                            partNumber = item.optInt("partNumber", fallbackPartNum),
                                            originalSummary = "",
                                            burmeseNarration = item.optString("burmeseNarration", "").trim()
                                        )
                                    )
                                }
                            }
                            val done = completedCount.incrementAndGet()
                            val pct = ((done.toFloat() / totalBatches) * 100f).toInt().coerceIn(5, 100)
                            onBatchCompleted(batchParsed, pct)
                            batchParsed
                        }
                    }
                }.awaitAll()
            }

            Result.success(batchResults.flatten().sortedBy { it.partNumber })
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Burmese voiceover translation timed out", e)
            Result.failure(IllegalStateException("Burmese AI conversion timed out on a batch. Already-converted parts were kept."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Burmese voiceover translation failed", e)
            Result.failure(e)
        }
    }

    suspend fun translateSinglePartToBurmeseVoiceover(
        videoTitle: String,
        part: ScenePart,
        previousPartText: String = "",
        nextPartText: String = "",
        audioFile: File? = null,
        sourceLanguage: SourceAudioLanguage = SourceAudioLanguage.AUTO
    ): Result<GeneratedSceneScript> {
        return try {
            val activeKey = customApiKey.trim()
            if (activeKey.isEmpty()) {
                ensureFirebaseInitialized(appContext)
                    ?: return Result.failure(IllegalStateException("Firebase unavailable. Enter your Gemini API Key in the About tab."))
            }

            val sourceText = part.originalText.ifBlank { part.burmeseText }.trim()
            val validAudioFallback = if (sourceText.isEmpty()) {
                audioFile?.takeIf { it.exists() && it.length() > 44L }
            } else {
                null
            }

            val promptText = buildString {
                appendLine("You are an expert Burmese Movie Recap narrator and translator.")
                appendLine("Movie Title: $videoTitle | Part #${part.id} (${part.startFormatted}-${part.endFormatted})")
                appendLine("Source Language Context: ${sourceLanguage.promptHint}")
                appendLine("Task: Produce natural, engaging spoken Burmese voiceover narration (မြန်မာအသံထပ် စကားပြေ) for Part #${part.id} in 'burmeseNarration'.")
                appendLine("Return ONLY fluent Burmese narration ready for TTS dubbing.")
                if (previousPartText.isNotBlank()) {
                    appendLine("Previous part context: ${previousPartText.takeLast(160)}")
                }
                if (nextPartText.isNotBlank()) {
                    appendLine("Next part context: ${nextPartText.take(160)}")
                }
                if (sourceText.isNotEmpty()) {
                    appendLine("Input script to convert/refine into Burmese voiceover:")
                    appendLine(sourceText)
                } else {
                    appendLine("Listen to the attached audio clip and write engaging Burmese voiceover narration for this scene.")
                }
            }

            val rawJson = if (activeKey.isNotEmpty()) {
                withTimeout(90_000L) {
                    val partsJson = JSONArray().apply {
                        put(JSONObject().put("text", promptText))
                        if (validAudioFallback != null) {
                            val bytes = validAudioFallback.readBytes()
                            if (bytes.size <= 12 * 1024 * 1024) {
                                put(bytesToInlinePart(bytes, "audio/wav"))
                            }
                        }
                    }
                    callGeminiRestJson(
                        apiKey = activeKey,
                        partsArray = partsJson,
                        schemaJson = buildBurmeseTranslationRestSchema()
                    )
                }
            } else {
                executeFirebaseWithFallback(burmeseTranslationModel, burmeseTranslationFallbackModel) { model ->
                    val accumulated = StringBuilder()
                    val flow = if (validAudioFallback != null) {
                        val bytes = validAudioFallback.readBytes()
                        if (bytes.size <= 12 * 1024 * 1024) {
                            model.generateContentStream(
                                content {
                                    text(promptText)
                                    inlineData(bytes, "audio/wav")
                                }
                            )
                        } else {
                            model.generateContentStream(promptText)
                        }
                    } else {
                        model.generateContentStream(promptText)
                    }
                    flow.collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            accumulated.append(delta)
                        }
                    }
                    accumulated.toString().trim().ifEmpty {
                        throw IllegalStateException("Gemini returned an empty response.")
                    }
                }
            }

            val json = JSONObject(rawJson)
            val arr = json.getJSONArray("parts")
            val item = if (arr.length() > 0) arr.getJSONObject(0) else throw IllegalStateException("No part returned.")
            val burmeseOut = item.optString("burmeseNarration", "").trim()
            if (burmeseOut.isEmpty()) {
                throw IllegalStateException("Gemini returned empty Burmese narration for Part #${part.id}.")
            }
            Result.success(
                GeneratedSceneScript(
                    partNumber = item.optInt("partNumber", part.id),
                    originalSummary = "",
                    burmeseNarration = burmeseOut
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Single part Burmese conversion timed out for Part #${part.id}", e)
            Result.failure(IllegalStateException("Burmese conversion timed out for Part #${part.id}. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Single part Burmese conversion failed for Part #${part.id}", e)
            Result.failure(e)
        }
    }

    private suspend fun executeFirebaseWithFallback(
        primaryModel: GenerativeModel,
        fallbackModel: GenerativeModel,
        block: suspend (GenerativeModel) -> String
    ): String {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Firebase Gemini model ($PRIMARY_MODEL) timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary Firebase Gemini model ($PRIMARY_MODEL) hit transient error (${e.message}); falling back to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private suspend fun callGeminiRestJson(
        apiKey: String,
        partsArray: JSONArray,
        schemaJson: JSONObject
    ): String = withContext(Dispatchers.IO) {
        val modelCandidates = listOf(PRIMARY_MODEL, REST_SECONDARY_MODEL, FALLBACK_MODEL)
        var lastError: Exception? = null

        for ((modelIndex, modelId) in modelCandidates.withIndex()) {
            val payload = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().put("parts", partsArray)))
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("responseMimeType", "application/json")
                        put("responseSchema", schemaJson)
                        put("maxOutputTokens", STRUCTURED_MAX_OUTPUT_TOKENS)
                        put(
                            "thinkingConfig",
                            JSONObject().put("thinkingLevel", thinkingLevelNameForModel(modelId))
                        )
                    }
                )
            }.toString()

            val maxAttempts = if (modelIndex == modelCandidates.lastIndex) 2 else 1
            for (attempt in 1..maxAttempts) {
                var conn: HttpURLConnection? = null
                try {
                    val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent")
                    conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 15_000
                        readTimeout = if (modelIndex == 0) PRIMARY_TIMEOUT_MS.toInt() else FALLBACK_TIMEOUT_MS.toInt()
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                        setRequestProperty("x-goog-api-key", apiKey)
                    }
                    conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val rawResponse = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                    if (code !in 200..299) {
                        val errMsg = runCatching {
                            JSONObject(rawResponse).optJSONObject("error")?.optString("message").orEmpty()
                        }.getOrDefault("").ifBlank { "Gemini API HTTP $code" }
                        lastError = IllegalStateException(errMsg)

                        if (isNonTransientClientOrAuthError(code, errMsg)) {
                            throw lastError
                        }
                        if (attempt < maxAttempts && isTransientBusyError(code, errMsg)) {
                            Log.w(TAG, "Model $modelId busy (HTTP $code, attempt $attempt/$maxAttempts); retrying...")
                            delay(attempt * 1200L)
                            continue
                        }
                        if (isModelUnavailableOrBusyError(code, errMsg) && modelIndex < modelCandidates.lastIndex) {
                            Log.w(TAG, "Model $modelId unavailable/busy ($errMsg); switching to fallback model...")
                            break
                        }
                        throw lastError
                    }

                    val root = JSONObject(rawResponse)
                    val textOut = root.optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                        ?.optJSONObject(0)
                        ?.optString("text")
                        ?.trim()
                    if (!textOut.isNullOrBlank()) return@withContext textOut
                    throw IllegalStateException("Gemini API returned an empty text candidate.")
                } catch (e: TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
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
        throw lastError ?: IllegalStateException("Gemini API request failed.")
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        val msg = e.message.orEmpty()
        if (isNonTransientClientOrAuthError(-1, msg)) {
            return false
        }
        if (e is ServerException) {
            return isTransientBusyError(-1, msg)
        }
        return isTransientBusyError(-1, msg) || isModelUnavailableOrBusyError(-1, msg)
    }

    private fun bytesToInlinePart(bytes: ByteArray, mimeType: String): JSONObject {
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return JSONObject().put(
            "inlineData",
            JSONObject().apply {
                put("mimeType", mimeType)
                put("data", b64)
            }
        )
    }

    private fun buildAudioTranscriptionRestSchema(): JSONObject = JSONObject().apply {
        put("type", "OBJECT")
        put(
            "properties",
            JSONObject().apply {
                put(
                    "parts",
                    JSONObject().apply {
                        put("type", "ARRAY")
                        put(
                            "items",
                            JSONObject().apply {
                                put("type", "OBJECT")
                                put(
                                    "properties",
                                    JSONObject().apply {
                                        put("partNumber", JSONObject().put("type", "INTEGER"))
                                        put("originalText", JSONObject().put("type", "STRING"))
                                    }
                                )
                                put("required", JSONArray().put("partNumber").put("originalText"))
                            }
                        )
                    }
                )
            }
        )
        put("required", JSONArray().put("parts"))
    }

    private fun buildBurmeseTranslationRestSchema(): JSONObject = JSONObject().apply {
        put("type", "OBJECT")
        put(
            "properties",
            JSONObject().apply {
                put(
                    "parts",
                    JSONObject().apply {
                        put("type", "ARRAY")
                        put(
                            "items",
                            JSONObject().apply {
                                put("type", "OBJECT")
                                put(
                                    "properties",
                                    JSONObject().apply {
                                        put("partNumber", JSONObject().put("type", "INTEGER"))
                                        put("burmeseNarration", JSONObject().put("type", "STRING"))
                                    }
                                )
                                put("required", JSONArray().put("partNumber").put("burmeseNarration"))
                            }
                        )
                    }
                )
            }
        )
        put("required", JSONArray().put("parts"))
    }

    companion object {
        const val PRIMARY_MODEL = "gemini-4-hydrogen"
        const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        const val REST_SECONDARY_MODEL = "gemini-3.8-flash"
        const val PRIMARY_TIMEOUT_MS = 25_000L
        const val FALLBACK_TIMEOUT_MS = 35_000L
        const val STRUCTURED_MAX_OUTPUT_TOKENS = 8192

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|500|502|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "high demand",
            "overloaded",
            "try again later",
            "temporarily unavailable",
            "unavailable",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )

        fun thinkingLevelNameForModel(modelId: String): String =
            if (modelId.equals(FALLBACK_MODEL, ignoreCase = true)) "MINIMAL" else "LOW"

        fun thinkingLevelForModel(modelId: String): ThinkingLevel =
            if (modelId.equals(FALLBACK_MODEL, ignoreCase = true)) ThinkingLevel.MINIMAL else ThinkingLevel.LOW

        fun isNonTransientClientOrAuthError(code: Int = -1, message: String): Boolean {
            if (code == 400 || code == 401 || code == 403) return true
            val lower = message.lowercase(Locale.US)
            return "app check" in lower ||
                NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(lower) ||
                "api key not valid" in lower ||
                "permission denied" in lower ||
                "invalid argument" in lower
        }

        fun isTransientBusyError(code: Int = -1, message: String): Boolean {
            if (isNonTransientClientOrAuthError(code, message)) return false
            if (code == 429 || code == 500 || code == 502 || code == 503 || code == 504) return true
            val lower = message.lowercase(Locale.US)
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(lower) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in lower }
        }

        fun isModelUnavailableOrBusyError(code: Int = -1, message: String): Boolean {
            if (isNonTransientClientOrAuthError(code, message)) return false
            if (code == 404 || code == 410 || isTransientBusyError(code, message)) return true
            val lower = message.lowercase(Locale.US)
            return lower.contains("no longer available") ||
                lower.contains("not found") ||
                lower.contains("deprecated") ||
                lower.contains("not supported for generatecontent") ||
                lower.contains("unknown model")
        }
    }
}
