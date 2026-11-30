package com.example.media

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.model.ScenePart
import com.example.model.TimeRangeMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

private const val TAG = "SegmentAudioPrepService"
private const val MAX_INLINE_AUDIO_BYTES = 12L * 1024L * 1024L

/**
 * Validated, normalized 16 kHz mono WAV audio clip prepared from a 20-second segment.
 * Compatible with both Gemini AI multimodal audio transcription/Burmese translation
 * and Step 4 per-part dubbing / auto-ducking mastering in [VoiceoverManager].
 */
data class PreparedSegmentAudio(
    val partIndex: Int,
    val partId: Int,
    val wavFile: File,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val rmsEnergy: Double,
    val hasSpeechSignal: Boolean,
    val geminiMimeType: String = "audio/wav",
    val extractedFromSplitMp4: Boolean = true
) {
    val isGeminiInlineEligible: Boolean
        get() = wavFile.exists() && fileSizeBytes in 45L..MAX_INLINE_AUDIO_BYTES
}

data class AudioPrepBatchResult(
    val preparedByPartIndex: Map<Int, PreparedSegmentAudio>,
    val updatedScenes: List<ScenePart>,
    val extractedFilesByPartIndex: Map<Int, File>,
    val audibleSpeechCount: Int
)

/**
 * Utility service that extracts audio tracks from Media3-split 20-second MP4 segments
 * (with automatic fallback to source timeline ranges), inspects PCM signal energy,
 * normalizes quiet tracks non-destructively for clearer Gemini speech recognition, and
 * packages batches safely within Gemini AI payload limits while keeping WAV files
 * ready for Step 4 per-part dubbing & Auto-Ducking BGM mixing.
 */
object SegmentAudioPrepService {

    suspend fun extractAndPrepareAll(
        context: Context,
        sourceUri: Uri,
        scenes: List<ScenePart>,
        outputDir: File,
        onProgress: (percent: Int, statusText: String) -> Unit = { _, _ -> }
    ): AudioPrepBatchResult = withContext(Dispatchers.IO) {
        if (scenes.isEmpty()) {
            return@withContext AudioPrepBatchResult(
                preparedByPartIndex = emptyMap(),
                updatedScenes = emptyList(),
                extractedFilesByPartIndex = emptyMap(),
                audibleSpeechCount = 0
            )
        }

        outputDir.mkdirs()

        val splitFilesByIndex = mutableMapOf<Int, File>()
        val missingSplitIndices = mutableListOf<Int>()
        scenes.forEachIndexed { idx, part ->
            val splitFile = part.splitVideoPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
            if (splitFile != null) {
                splitFilesByIndex[idx] = splitFile
            } else {
                missingSplitIndices.add(idx)
            }
        }

        val rawExtractedFiles = mutableMapOf<Int, File>()
        val extractedFromSplitMap = mutableMapOf<Int, Boolean>()

        if (splitFilesByIndex.isNotEmpty()) {
            val splitResult = VideoStudioEngine.extractAudioFromSplitPartsWav(
                context = context,
                splitFilesByPartIndex = splitFilesByIndex,
                outputDir = outputDir,
                onProgress = { pct ->
                    val scaled = (pct * 0.70f).toInt().coerceIn(1, 70)
                    onProgress(scaled, "Extracting audio tracks from 20s split MP4s ($pct%)...")
                }
            )
            splitResult.forEach { (idx, file) ->
                rawExtractedFiles[idx] = file
                extractedFromSplitMap[idx] = true
            }
        }

        if (missingSplitIndices.isNotEmpty()) {
            val fallbackDir = File(outputDir, "source_fallback").apply { mkdirs() }
            val fallbackPartSegments = scenes.map { part ->
                part.sourceSegments.ifEmpty {
                    listOf(TimeRangeMs(part.startSec * 1000L, part.endSec * 1000L))
                }
            }
            val fallbackResult = VideoStudioEngine.extractAllPartsAudioWav(
                context = context,
                uri = sourceUri,
                partSegments = fallbackPartSegments,
                outputDir = fallbackDir,
                onProgress = { pct ->
                    val scaled = if (splitFilesByIndex.isEmpty()) {
                        (pct * 0.75f).toInt().coerceIn(1, 75)
                    } else {
                        (70 + pct * 0.15f).toInt().coerceIn(70, 85)
                    }
                    onProgress(scaled, "Extracting fallback audio segments ($pct%)...")
                }
            )
            missingSplitIndices.forEach { idx ->
                val f = fallbackResult[idx]
                if (f != null && f.exists()) {
                    rawExtractedFiles[idx] = f
                    extractedFromSplitMap[idx] = false
                }
            }
        }

        val preparedMap = mutableMapOf<Int, PreparedSegmentAudio>()
        val fileMap = mutableMapOf<Int, File>()
        var speechCount = 0

        val totalToPrep = scenes.size.coerceAtLeast(1)
        scenes.forEachIndexed { idx, part ->
            val wavFile = rawExtractedFiles[idx]
            if (wavFile != null && wavFile.exists() && wavFile.length() > 44L) {
                val stats = analyzeAndConditionWavForAiAndDubbing(wavFile)
                val prepared = PreparedSegmentAudio(
                    partIndex = idx,
                    partId = part.id,
                    wavFile = wavFile,
                    durationMs = stats.durationMs.coerceAtLeast(part.durationSec * 1000L),
                    fileSizeBytes = wavFile.length(),
                    rmsEnergy = stats.rmsEnergy,
                    hasSpeechSignal = stats.hasSpeechSignal,
                    extractedFromSplitMp4 = extractedFromSplitMap[idx] ?: false
                )
                preparedMap[idx] = prepared
                fileMap[idx] = wavFile
                if (prepared.hasSpeechSignal) speechCount++
            }
            val prepPct = 85 + (((idx + 1).toFloat() / totalToPrep.toFloat()) * 15f).toInt()
            onProgress(prepPct.coerceIn(85, 100), "Preparing audio track ${idx + 1}/$totalToPrep for Gemini AI & Dubbing...")
        }

        val updatedScenes = scenes.mapIndexed { idx, existing ->
            val audioPath = fileMap[idx]?.absolutePath
            if (audioPath != null) existing.copy(extractedAudioPath = audioPath) else existing
        }

        AudioPrepBatchResult(
            preparedByPartIndex = preparedMap,
            updatedScenes = updatedScenes,
            extractedFilesByPartIndex = fileMap,
            audibleSpeechCount = speechCount
        )
    }

    /**
     * Ensures original segment audio WAV files exist on disk for Step 4 per-part dubbing
     * (used when Original BGM / Auto-Ducking is enabled without having visited Step 3).
     */
    suspend fun ensureAudioForPerPartDubbing(
        context: Context,
        sourceUri: Uri,
        scenes: List<ScenePart>,
        outputDir: File
    ): List<ScenePart> = withContext(Dispatchers.IO) {
        val missingAny = scenes.any {
            it.extractedAudioPath.isNullOrBlank() || !File(it.extractedAudioPath).exists()
        }
        if (!missingAny) return@withContext scenes

        val prepResult = extractAndPrepareAll(
            context = context,
            sourceUri = sourceUri,
            scenes = scenes,
            outputDir = outputDir
        )
        prepResult.updatedScenes
    }

    /**
     * Safely extracts and normalizes audio for a single part without deleting other parts'
     * cached `orig_part_*.wav` files in [outputDir].
     */
    suspend fun extractSinglePartAudioSafe(
        context: Context,
        sourceUri: Uri,
        part: ScenePart,
        outputDir: File
    ): File? = withContext(Dispatchers.IO) {
        val singleWorkDir = File(outputDir, "single_part_${part.id}").apply { mkdirs() }
        singleWorkDir.listFiles()?.forEach { it.delete() }

        val splitFile = part.splitVideoPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
        val extracted = if (splitFile != null) {
            VideoStudioEngine.extractAudioFromSplitPartsWav(
                context = context,
                splitFilesByPartIndex = mapOf(0 to splitFile),
                outputDir = singleWorkDir
            )[0]
        } else {
            val segs = part.sourceSegments.ifEmpty {
                listOf(TimeRangeMs(part.startSec * 1000L, part.endSec * 1000L))
            }
            VideoStudioEngine.extractAllPartsAudioWav(
                context = context,
                uri = sourceUri,
                partSegments = listOf(segs),
                outputDir = singleWorkDir
            )[0]
        } ?: return@withContext null

        if (!extracted.exists() || extracted.length() <= 44L) return@withContext null
        analyzeAndConditionWavForAiAndDubbing(extracted)
        extracted
    }

    /**
     * Groups indexed scenes into Gemini API-safe multimodal batches respecting both
     * item count ([maxItemsPerBatch]) and cumulative inline audio payload size ([maxBatchAudioBytes]).
     */
    fun buildGeminiTranslationBatches(
        scenes: List<ScenePart>,
        preparedByPartIndex: Map<Int, PreparedSegmentAudio>,
        maxItemsPerBatch: Int = 5,
        maxBatchAudioBytes: Long = 10L * 1024L * 1024L
    ): List<List<Pair<Int, ScenePart>>> {
        if (scenes.isEmpty()) return emptyList()
        val batches = mutableListOf<List<Pair<Int, ScenePart>>>()
        var currentBatch = mutableListOf<Pair<Int, ScenePart>>()
        var currentBytes = 0L

        scenes.forEachIndexed { idx, part ->
            val audioBytes = preparedByPartIndex[idx]
                ?.takeIf { it.isGeminiInlineEligible }
                ?.fileSizeBytes ?: 0L

            if (currentBatch.isNotEmpty() &&
                (currentBatch.size >= maxItemsPerBatch || currentBytes + audioBytes > maxBatchAudioBytes)
            ) {
                batches.add(currentBatch)
                currentBatch = mutableListOf()
                currentBytes = 0L
            }
            currentBatch.add(idx to part)
            currentBytes += audioBytes
        }
        if (currentBatch.isNotEmpty()) {
            batches.add(currentBatch)
        }
        return batches
    }

    internal data class WavSignalStats(
        val durationMs: Long,
        val rmsEnergy: Double,
        val hasSpeechSignal: Boolean
    )

    /**
     * Inspects a 16-bit PCM WAV file for RMS loudness and duration. If dialogue is audible
     * but very quiet (0.008 <= RMS < 0.055), applies gentle peak-safe gain up to target 0.09 RMS
     * so Gemini transcription hears soft speech accurately without clipping Step 4 BGM mixing.
     */
    internal fun analyzeAndConditionWavForAiAndDubbing(wavFile: File): WavSignalStats {
        if (!wavFile.exists() || wavFile.length() <= 44L) {
            return WavSignalStats(durationMs = 0L, rmsEnergy = 0.0, hasSpeechSignal = false)
        }
        return try {
            val allBytes = wavFile.readBytes()
            if (allBytes.size <= 44) {
                return WavSignalStats(0L, 0.0, false)
            }
            val header = ByteBuffer.wrap(allBytes, 0, 44).order(ByteOrder.LITTLE_ENDIAN)
            val sampleRate = header.getInt(24).coerceAtLeast(8000)
            val channels = header.getShort(22).toInt().coerceAtLeast(1)
            val pcmByteCount = allBytes.size - 44
            val frameCount = pcmByteCount / (channels * 2)
            if (frameCount <= 0) {
                return WavSignalStats(0L, 0.0, false)
            }

            val shortBuf = ByteBuffer.wrap(allBytes, 44, pcmByteCount)
                .order(ByteOrder.LITTLE_ENDIAN)
                .asShortBuffer()
            val totalShorts = shortBuf.remaining()
            var sumSq = 0.0
            var peakAbs = 0
            for (i in 0 until totalShorts) {
                val s = shortBuf.get(i).toInt()
                val absS = abs(s)
                if (absS > peakAbs) peakAbs = absS
                val norm = s / 32768.0
                sumSq += norm * norm
            }
            val rms = sqrt(sumSq / totalShorts.coerceAtLeast(1))
            val durationMs = (frameCount * 1000L) / sampleRate
            val hasSpeech = rms >= 0.008

            var finalRms = rms

            // Gentle gain boost only when quiet speech is present and plenty of headroom remains
            if (rms in 0.008..0.055 && peakAbs in 100..16000) {
                val desiredGain = (0.09 / rms).coerceAtMost(28000.0 / peakAbs.toDouble()).coerceIn(1.0, 3.5)
                if (desiredGain > 1.15) {
                    val outBuf = ByteBuffer.wrap(allBytes, 44, pcmByteCount)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .asShortBuffer()
                    for (i in 0 until totalShorts) {
                        val boosted = (outBuf.get(i).toDouble() * desiredGain).toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        outBuf.put(i, boosted.toShort())
                    }
                    RandomAccessFile(wavFile, "rw").use { raf ->
                        raf.seek(44L)
                        raf.write(allBytes, 44, pcmByteCount)
                    }
                    finalRms = rms * desiredGain
                }
            }

            WavSignalStats(
                durationMs = durationMs,
                rmsEnergy = finalRms,
                hasSpeechSignal = hasSpeech
            )
        } catch (e: Exception) {
            Log.w(TAG, "Unable to analyze WAV file ${wavFile.name}", e)
            WavSignalStats(durationMs = 0L, rmsEnergy = 0.0, hasSpeechSignal = true)
        }
    }
}
