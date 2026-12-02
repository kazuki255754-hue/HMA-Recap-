package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.ensureFirebaseInitialized
import com.example.media.PreparedSegmentAudio
import com.example.media.SegmentAudioPrepService
import com.example.model.ScenePart
import com.example.model.SourceAudioLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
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

    private val recapSchema = Schema.obj(
        properties = mapOf(
            "storySummary" to Schema.string(
                description = "Brief cohesive overview of the movie recap in Burmese"
            ),
            "parts" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "partNumber" to Schema.integer(description = "1-based part number matching the input scene part"),
                        "originalSummary" to Schema.string(description = "Concise English scene dialogue or visual summary"),
                        "burmeseNarration" to Schema.string(description = "Natural, engaging Burmese voiceover narration script for this part")
                    )
                ),
                description = "Sequential list of narrated movie recap parts"
            )
        )
    )

    private val structuredModel by lazy {
        ensureFirebaseInitialized(appContext)
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = recapSchema
            }
        )
    }

    suspend fun generateSmoothBurmeseRecap(
        videoTitle: String,
        scenes: List<ScenePart>,
        sampledFrames: List<Bitmap>,
        onBatchCompleted: (batchScripts: List<GeneratedSceneScript>, progressPct: Int) -> Unit = { _, _ -> }
    ): Result<Pair<String, List<GeneratedSceneScript>>> {
        return try {
            val activeKey = customApiKey.trim()
            if (activeKey.isEmpty()) {
                ensureFirebaseInitialized(appContext)
                    ?: return Result.failure(IllegalStateException("Firebase unavailable. Enter your Gemini API Key in the About tab."))
            }
            val allParsed = mutableListOf<GeneratedSceneScript>()
            val batches = scenes.chunked(15)
            var rollingSummary = ""
            var lastBurmeseTail = ""

            for ((batchIdx, batch) in batches.withIndex()) {
                val sceneInputBlock = batch.joinToString("\n") { part ->
                    val text = part.burmeseText.ifBlank { part.originalText }.trim()
                    "[Part ${part.id} | ${part.startFormatted}-${part.endFormatted}] ${text.ifEmpty { "(Continue story smoothly from movie timeline)" }}"
                }

                // Pick up to 3 representative keyframes aligned to this batch's position in the movie
                val batchFrames = if (sampledFrames.isNotEmpty()) {
                    val totalBatches = batches.size.coerceAtLeast(1)
                    val startFrame = ((batchIdx.toFloat() / totalBatches) * sampledFrames.size).toInt()
                        .coerceIn(0, sampledFrames.lastIndex)
                    val endFrame = (((batchIdx + 1).toFloat() / totalBatches) * sampledFrames.size).toInt()
                        .coerceIn(startFrame, sampledFrames.lastIndex)
                    sampledFrames.slice(startFrame..endFrame).take(3)
                } else {
                    emptyList()
                }

                val promptText = buildString {
                    appendLine("You are an expert Burmese Movie Recap narrator and scriptwriter for long-form full-movie recaps.")
                    appendLine("Video Title: $videoTitle")
                    appendLine("Total Parts in Movie: ${scenes.size} | Current Batch: ${batchIdx + 1}/${batches.size} (Part ${batch.first().id} to Part ${batch.last().id})")
                    appendLine("Instruction: ဇာတ်လမ်းအပိုင်းတစ်ခုချင်းစီကို အချိတ်အဆက်မိမိ၊ သဘာဝကျကျနှင့် နားထောင်သူ စိတ်ဝင်စားအောင် မြန်မာစကားပြေပြစ်စွာ ဇာတ်ကြောင်းပြန်ပေးပါ။")
                    if (rollingSummary.isNotBlank() || lastBurmeseTail.isNotBlank()) {
                        appendLine()
                        appendLine("Story Continuity So Far:")
                        if (rollingSummary.isNotBlank()) appendLine("- Overall Plot: $rollingSummary")
                        if (lastBurmeseTail.isNotBlank()) appendLine("- Previous Part Ending: $lastBurmeseTail")
                    }
                    appendLine()
                    appendLine("Generate/polish exactly ${batch.size} sequential parts matching Part ${batch.first().id} to Part ${batch.last().id}.")
                    appendLine("Keep each burmeseNarration cohesive, natural for Burmese voiceover, and smoothly connected to adjacent parts.")
                    appendLine()
                    appendLine("Scene Parts in This Batch:")
                    appendLine(sceneInputBlock)
                }

                val rawJson = withTimeout(90_000L) {
                    if (activeKey.isNotEmpty()) {
                        val partsJson = JSONArray().apply {
                            batchFrames.forEach { frame ->
                                put(bitmapToInlinePart(frame))
                            }
                            put(JSONObject().put("text", promptText))
                        }
                        callGeminiRestJson(
                            apiKey = activeKey,
                            partsArray = partsJson,
                            schemaJson = buildRecapRestSchema()
                        )
                    } else {
                        val response = if (batchFrames.isNotEmpty()) {
                            structuredModel.generateContent(
                                content {
                                    batchFrames.forEach { frame -> image(frame) }
                                    text(promptText)
                                }
                            )
                        } else {
                            structuredModel.generateContent(promptText)
                        }
                        response.text?.trim()
                            ?: throw IllegalStateException("Gemini returned an empty response on batch ${batchIdx + 1}.")
                    }
                }

                val json = JSONObject(rawJson)
                val batchSummary = json.optString("storySummary", "")
                if (batchSummary.isNotBlank()) {
                    rollingSummary = batchSummary
                }
                val partsArray = json.getJSONArray("parts")
                val batchParsed = buildList {
                    for (i in 0 until partsArray.length()) {
                        val item = partsArray.getJSONObject(i)
                        val fallbackPartNum = batch.getOrNull(i)?.id ?: (i + 1)
                        add(
                            GeneratedSceneScript(
                                partNumber = item.optInt("partNumber", fallbackPartNum),
                                originalSummary = item.optString("originalSummary", ""),
                                burmeseNarration = item.optString("burmeseNarration", "")
                            )
                        )
                    }
                }
                allParsed.addAll(batchParsed)
                batchParsed.lastOrNull { it.burmeseNarration.isNotBlank() }?.let {
                    lastBurmeseTail = it.burmeseNarration.takeLast(180)
                }

                val pct = (((batchIdx + 1).toFloat() / batches.size.coerceAtLeast(1)) * 100f).toInt().coerceIn(5, 100)
                onBatchCompleted(batchParsed, pct)
            }

            Result.success(rollingSummary to allParsed)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini recap generation timed out", e)
            Result.failure(IllegalStateException("AI generation timed out on a batch. Already-generated parts were kept."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini recap generation failed", e)
            Result.failure(e)
        }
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
        ensureFirebaseInitialized(appContext)
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = audioTranscriptionSchema
            }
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

                            val rawJson = withTimeout(90_000L) {
                                if (activeKey.isNotEmpty()) {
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
                                } else {
                                    val response = audioTranscriptionModel.generateContent(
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
                                    )
                                    response.text?.trim()
                                        ?: throw IllegalStateException("Gemini returned an empty transcription response on batch ${batchIdx + 1}.")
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

    suspend fun transcribeSingleOriginalAudioPart(
        videoTitle: String,
        part: ScenePart,
        audioFile: File?,
        sourceLanguage: SourceAudioLanguage = SourceAudioLanguage.AUTO
    ): Result<GeneratedSceneScript> {
        return try {
            val activeKey = customApiKey.trim()
            if (activeKey.isEmpty()) {
                ensureFirebaseInitialized(appContext)
                    ?: return Result.failure(IllegalStateException("Firebase unavailable. Enter your Gemini API Key in the About tab."))
            }
            val validAudioFile = audioFile?.takeIf { it.exists() && it.length() > 44L }
            val promptText = buildString {
                appendLine("You are an expert movie dialogue speech-to-text transcriber.")
                appendLine("Movie Title: $videoTitle | Part #${part.id} (${part.startFormatted}-${part.endFormatted})")
                appendLine("Source Spoken Language Focus: ${sourceLanguage.promptHint}")
                appendLine("Transcribe ONLY the exact original spoken dialogue heard in the attached audio in its original language into 'originalText'. Do NOT translate.")
                appendLine("If no speech is audible, return '[Music / SFX]' or '[Silent scene]'.")
            }

            val rawJson = withTimeout(60_000L) {
                if (activeKey.isNotEmpty()) {
                    val partsJson = JSONArray().apply {
                        put(JSONObject().put("text", promptText))
                        if (validAudioFile != null) {
                            val bytes = validAudioFile.readBytes()
                            if (bytes.size <= 12 * 1024 * 1024) {
                                put(bytesToInlinePart(bytes, "audio/wav"))
                            }
                        }
                    }
                    callGeminiRestJson(
                        apiKey = activeKey,
                        partsArray = partsJson,
                        schemaJson = buildAudioTranscriptionRestSchema()
                    )
                } else {
                    val response = audioTranscriptionModel.generateContent(
                        content {
                            text(promptText)
                            if (validAudioFile != null) {
                                val bytes = validAudioFile.readBytes()
                                if (bytes.size <= 12 * 1024 * 1024) {
                                    inlineData(bytes, "audio/wav")
                                }
                            }
                        }
                    )
                    response.text?.trim()
                        ?: throw IllegalStateException("Gemini returned an empty response.")
                }
            }
            val json = JSONObject(rawJson)
            val arr = json.getJSONArray("parts")
            val item = if (arr.length() > 0) arr.getJSONObject(0) else throw IllegalStateException("No part returned.")
            Result.success(
                GeneratedSceneScript(
                    partNumber = item.optInt("partNumber", part.id),
                    originalSummary = item.optString("originalText", part.originalText),
                    burmeseNarration = ""
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Single part transcription failed for Part #${part.id}", e)
            Result.failure(e)
        }
    }

    private suspend fun callGeminiRestJson(
        apiKey: String,
        partsArray: JSONArray,
        schemaJson: JSONObject
    ): String = withContext(Dispatchers.IO) {
        val modelCandidates = listOf("gemini-3.8-flash", "gemini-3.5-flash-lite")
        var lastError: Exception? = null
        val payload = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().put("parts", partsArray)))
            put(
                "generationConfig",
                JSONObject().apply {
                    put("responseMimeType", "application/json")
                    put("responseSchema", schemaJson)
                }
            )
        }.toString()

        for (modelId in modelCandidates) {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20_000
                    readTimeout = 75_000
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
                    if (isModelUnavailableError(code, errMsg)) continue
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (!isModelUnavailableError(-1, e.message.orEmpty())) break
            } finally {
                conn?.disconnect()
            }
        }
        throw lastError ?: IllegalStateException("Gemini API request failed.")
    }

    private fun isModelUnavailableError(code: Int, message: String): Boolean {
        if (code == 404 || code == 410) return true
        val lower = message.lowercase(Locale.US)
        return lower.contains("no longer available") ||
            lower.contains("not found") ||
            lower.contains("deprecated") ||
            lower.contains("not supported for generatecontent") ||
            lower.contains("unknown model")
    }

    private fun bitmapToInlinePart(bitmap: Bitmap): JSONObject {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
        return bytesToInlinePart(out.toByteArray(), "image/jpeg")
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

    private fun buildRecapRestSchema(): JSONObject = JSONObject().apply {
        put("type", "OBJECT")
        put(
            "properties",
            JSONObject().apply {
                put("storySummary", JSONObject().put("type", "STRING"))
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
                                        put("originalSummary", JSONObject().put("type", "STRING"))
                                        put("burmeseNarration", JSONObject().put("type", "STRING"))
                                    }
                                )
                                put("required", JSONArray().put("partNumber").put("originalSummary").put("burmeseNarration"))
                            }
                        )
                    }
                )
            }
        )
        put("required", JSONArray().put("storySummary").put("parts"))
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
}
