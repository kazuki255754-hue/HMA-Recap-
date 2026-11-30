package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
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
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

private const val TAG = "RecapAiRepository"

data class GeneratedSceneScript(
    val partNumber: Int,
    val originalSummary: String,
    val burmeseNarration: String
)

class RecapAiRepository(context: Context) {

    private val appContext = context.applicationContext ?: context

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
        onBatchCompleted: (batchScripts: List<GeneratedSceneScript>, summarySoFar: String, progressPct: Int) -> Unit = { _, _, _ -> }
    ): Result<Pair<String, List<GeneratedSceneScript>>> {
        return try {
            ensureFirebaseInitialized(appContext)
                ?: return Result.failure(IllegalStateException("Firebase initialization failed. Check google-services.json configuration."))
            val allParsed = mutableListOf<GeneratedSceneScript>()
            val batches = scenes.chunked(15)
            var rollingSummary = ""
            var lastBurmeseTail = ""

            for ((batchIdx, batch) in batches.withIndex()) {
                val sceneInputBlock = batch.joinToString("\n") { part ->
                    val text = part.burmeseText.ifBlank { part.originalText }.trim()
                    "[Part ${part.id} | ${part.startFormatted}-${part.endFormatted}] ${text.ifEmpty { "(Continue story smoothly from movie timeline)" }}"
                }

                // Pick up to 2 representative keyframes aligned to this batch's position in the movie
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

                val response = withTimeout(90_000L) {
                    if (batchFrames.isNotEmpty()) {
                        structuredModel.generateContent(
                            content {
                                batchFrames.forEach { frame -> image(frame) }
                                text(promptText)
                            }
                        )
                    } else {
                        structuredModel.generateContent(promptText)
                    }
                }

                val rawJson = response.text?.trim()
                    ?: return Result.failure(IllegalStateException("Gemini returned an empty response on batch ${batchIdx + 1}."))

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
                onBatchCompleted(batchParsed, rollingSummary, pct)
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

    private val audioTranslationSchema = Schema.obj(
        properties = mapOf(
            "parts" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "partNumber" to Schema.integer(description = "1-based part number matching the input clip"),
                        "originalSummary" to Schema.string(description = "Exact transcription or concise summary of original spoken dialogue/audio heard in the clip"),
                        "burmeseNarration" to Schema.string(description = "Natural, accurate Burmese translation/adaptation for voiceover")
                    )
                ),
                description = "Transcribed original audio and Burmese translation per 20s part"
            )
        )
    )

    private val audioTranslationModel by lazy {
        ensureFirebaseInitialized(appContext)
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = audioTranslationSchema
            }
        )
    }

    suspend fun transcribeAndTranslateAudioParts(
        videoTitle: String,
        scenes: List<ScenePart>,
        audioFilesByPartIndex: Map<Int, File>,
        preparedAudioByPartIndex: Map<Int, PreparedSegmentAudio> = emptyMap(),
        sourceLanguage: SourceAudioLanguage = SourceAudioLanguage.AUTO,
        parallelWorkers: Int = 3,
        onBatchCompleted: (batchScripts: List<GeneratedSceneScript>, progressPct: Int) -> Unit = { _, _ -> }
    ): Result<List<GeneratedSceneScript>> {
        return try {
            ensureFirebaseInitialized(appContext)
                ?: return Result.failure(IllegalStateException("Firebase initialization failed. Check google-services.json configuration."))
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
                            val response = withTimeout(90_000L) {
                                audioTranslationModel.generateContent(
                                    content {
                                        text(
                                            buildString {
                                                appendLine("You are an expert movie dialogue transcriber and Burmese translator.")
                                                appendLine("Movie Title: $videoTitle | Batch ${batchIdx + 1}/$totalBatches")
                                                appendLine("Source Spoken Language Focus: ${sourceLanguage.promptHint}")
                                                appendLine("Task: For each 20-second part below:")
                                                appendLine("1) Listen closely to the attached audio clip and extract/transcribe the exact original spoken text/dialogue in its original language (${sourceLanguage.promptHint}) into 'originalSummary'.")
                                                appendLine("2) Translate that extracted original text into smooth, natural, engaging Burmese text in 'burmeseNarration' suitable for synced voiceover dubbing.")
                                                appendLine("If no spoken dialogue is audible in a clip, capture the scene action/context in 'originalSummary' and refine natural Burmese text in 'burmeseNarration'.")
                                            }
                                        )

                                        for ((partIndex, part) in batch) {
                                            val contextHint = part.burmeseText.ifBlank { part.originalText }.trim()
                                            val prepared = effectivePrepared[partIndex]
                                            val fallbackFile = audioFilesByPartIndex[partIndex]
                                            val audioFile = prepared?.wavFile ?: fallbackFile
                                            val hasValidFile = audioFile != null && audioFile.exists() && audioFile.length() > 44L

                                            text(
                                                buildString {
                                                    append("[Part ${part.id} | ${part.startFormatted}-${part.endFormatted}]")
                                                    if (contextHint.isNotEmpty()) {
                                                        append(" Context: $contextHint")
                                                    }
                                                    if (!hasValidFile) {
                                                        append(" (No audible speech extracted; use context)")
                                                    } else if (prepared != null && !prepared.hasSpeechSignal) {
                                                        append(" (Low speech energy / SFX-ambient clip)")
                                                    }
                                                }
                                            )
                                            if (hasValidFile) {
                                                val safeFile = audioFile!!
                                                val mime = prepared?.geminiMimeType ?: "audio/wav"
                                                val bytes = safeFile.readBytes()
                                                if (bytes.size <= 12 * 1024 * 1024) {
                                                    inlineData(bytes, mime)
                                                }
                                            }
                                        }
                                    }
                                )
                            }

                            val rawJson = response.text?.trim()
                                ?: throw IllegalStateException("Gemini returned an empty translation response on batch ${batchIdx + 1}.")
                            val json = JSONObject(rawJson)
                            val partsArray = json.getJSONArray("parts")
                            val batchParsed = buildList {
                                for (i in 0 until partsArray.length()) {
                                    val item = partsArray.getJSONObject(i)
                                    val fallbackPartNum = batch.getOrNull(i)?.second?.id ?: (i + 1)
                                    add(
                                        GeneratedSceneScript(
                                            partNumber = item.optInt("partNumber", fallbackPartNum),
                                            originalSummary = item.optString("originalSummary", ""),
                                            burmeseNarration = item.optString("burmeseNarration", "")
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
            Log.e(TAG, "Audio transcription & translation timed out", e)
            Result.failure(IllegalStateException("Audio translation timed out on a batch. Already-translated parts were kept."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Audio transcription & translation failed", e)
            Result.failure(e)
        }
    }

    suspend fun transcribeSingleAudioPart(
        videoTitle: String,
        part: ScenePart,
        audioFile: File?,
        sourceLanguage: SourceAudioLanguage = SourceAudioLanguage.AUTO
    ): Result<GeneratedSceneScript> {
        return try {
            ensureFirebaseInitialized(appContext)
                ?: return Result.failure(IllegalStateException("Firebase initialization failed."))
            val hasValidFile = audioFile != null && audioFile.exists() && audioFile.length() > 44L
            val contextHint = part.burmeseText.ifBlank { part.originalText }.trim()
            val response = withTimeout(60_000L) {
                audioTranslationModel.generateContent(
                    content {
                        text(
                            buildString {
                                appendLine("You are an expert movie dialogue transcriber and Burmese translator.")
                                appendLine("Movie Title: $videoTitle | Part #${part.id} (${part.startFormatted}-${part.endFormatted})")
                                appendLine("Source Spoken Language Focus: ${sourceLanguage.promptHint}")
                                appendLine("1) Transcribe original spoken dialogue into 'originalSummary'.")
                                appendLine("2) Translate into smooth, natural Burmese voiceover dialogue in 'burmeseNarration'.")
                                if (contextHint.isNotEmpty()) appendLine("Current text hint: $contextHint")
                            }
                        )
                        if (hasValidFile) {
                            val bytes = audioFile!!.readBytes()
                            if (bytes.size <= 12 * 1024 * 1024) {
                                inlineData(bytes, "audio/wav")
                            }
                        }
                    }
                )
            }
            val rawJson = response.text?.trim()
                ?: return Result.failure(IllegalStateException("Gemini returned an empty response."))
            val json = JSONObject(rawJson)
            val arr = json.getJSONArray("parts")
            val item = if (arr.length() > 0) arr.getJSONObject(0) else throw IllegalStateException("No part returned.")
            Result.success(
                GeneratedSceneScript(
                    partNumber = item.optInt("partNumber", part.id),
                    originalSummary = item.optString("originalSummary", part.originalText),
                    burmeseNarration = item.optString("burmeseNarration", part.burmeseText)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Single part transcription failed for Part #${part.id}", e)
            Result.failure(e)
        }
    }
}
