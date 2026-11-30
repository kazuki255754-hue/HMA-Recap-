package com.example.media

import android.content.Context
import android.media.MediaExtractor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.model.TimeRangeMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.math.sqrt

private const val TAG = "Media3Pipeline"

/**
 * Media3 [AudioProcessor] attached inside a [Transformer] pipeline to analyze decoded PCM
 * energy in 250ms buckets and detect continuous silent segments (>= 3 seconds by default).
 */
@UnstableApi
class SilenceDetectionAudioProcessor(
    private val totalDurationMs: Long,
    private val bucketMs: Long = 250L,
    private val silenceThresholdRms: Double = 0.015,
    private val onScanProgress: (Int) -> Unit = {}
) : BaseAudioProcessor() {

    private val lock = Any()
    private val initialBuckets = ((totalDurationMs.coerceAtLeast(3000L) + bucketMs - 1L) / bucketMs)
        .toInt()
        .coerceAtLeast(16)

    private var bucketSumSq = DoubleArray(initialBuckets)
    private var bucketSamples = IntArray(initialBuckets)
    private var highestBucketIndex = -1
    private var lastDecodedMs = 0L
    private var processedFrames = 0L
    private var sampleRate = 44100
    private var channels = 2
    private var encoding = C.ENCODING_PCM_16BIT
    private var lastReportedPct = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        synchronized(lock) {
            sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
            channels = inputAudioFormat.channelCount.coerceAtLeast(1)
            encoding = inputAudioFormat.encoding
            processedFrames = 0L
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val readBuf = inputBuffer.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN)
        val basePos = readBuf.position()
        val bytesPerSample = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val bytesPerFrame = (bytesPerSample * channels).coerceAtLeast(bytesPerSample)
        val frameCount = remaining / bytesPerFrame

        if (frameCount > 0) {
            val step = (frameCount / 64).coerceAtLeast(1)
            synchronized(lock) {
                var frame = 0
                while (frame < frameCount) {
                    val sampleMs = ((processedFrames + frame) * 1000L) / sampleRate
                    val bIdx = (sampleMs / bucketMs).toInt()
                    if (bIdx >= 0) {
                        ensureCapacity(bIdx)
                        val offset = basePos + frame * bytesPerFrame
                        val normSample = if (encoding == C.ENCODING_PCM_FLOAT) {
                            readBuf.getFloat(offset).toDouble().coerceIn(-1.0, 1.0)
                        } else {
                            readBuf.getShort(offset).toDouble() / 32768.0
                        }
                        bucketSumSq[bIdx] += normSample * normSample
                        bucketSamples[bIdx] += 1
                        if (bIdx > highestBucketIndex) {
                            highestBucketIndex = bIdx
                        }
                        if (sampleMs > lastDecodedMs) {
                            lastDecodedMs = sampleMs
                        }
                    }
                    frame += step
                }
                processedFrames += frameCount
                val pct = ((lastDecodedMs.toFloat() / totalDurationMs.coerceAtLeast(1000L).toFloat()) * 100f)
                    .toInt()
                    .coerceIn(0, 99)
                if (pct >= lastReportedPct + 4) {
                    lastReportedPct = pct
                    onScanProgress(pct)
                }
            }
        }

        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()
    }

    override fun onReset() {
        // Keep accumulated timeline metrics until explicit reset/collection
    }

    fun hasDecodedSamples(): Boolean = synchronized(lock) { highestBucketIndex >= 0 }

    fun buildSilenceCutPlan(
        minSilenceMs: Long = 3000L,
        chunkMs: Long = 20_000L
    ): SilenceCutPlan {
        val safeTotalMs = totalDurationMs.coerceAtLeast(3000L)
        val activeRanges = mutableListOf<TimeRangeMs>()
        var removedSilenceCount = 0
        var removedSilenceMs = 0L

        synchronized(lock) {
            if (highestBucketIndex >= 0) {
                val totalBuckets = maxOf(
                    ((safeTotalMs + bucketMs - 1L) / bucketMs).toInt().coerceAtLeast(1),
                    highestBucketIndex + 1
                )
                val maxAnalyzedBucket = ((lastDecodedMs + bucketMs) / bucketMs).toInt()
                    .coerceIn(0, totalBuckets - 1)

                val isQuiet = BooleanArray(totalBuckets) { i ->
                    val count = if (i < bucketSamples.size) bucketSamples[i] else 0
                    when {
                        i > maxAnalyzedBucket -> false
                        count == 0 -> true
                        else -> {
                            val rms = sqrt(bucketSumSq[i] / count.toDouble())
                            rms < silenceThresholdRms
                        }
                    }
                }

                val minQuietBuckets = ((minSilenceMs + bucketMs - 1L) / bucketMs).toInt().coerceAtLeast(1)
                val cutStart = mutableListOf<Int>()
                val cutEnd = mutableListOf<Int>()

                var idx = 0
                while (idx < totalBuckets) {
                    if (isQuiet[idx]) {
                        val start = idx
                        while (idx < totalBuckets && isQuiet[idx]) idx++
                        val runLen = idx - start
                        if (runLen >= minQuietBuckets) {
                            // Keep 250ms padding on either edge so speech attacks/tails stay crisp
                            val paddedStart = (start + 1).coerceAtMost(idx)
                            val paddedEnd = (idx - 1).coerceAtLeast(paddedStart)
                            if (paddedEnd - paddedStart >= (minQuietBuckets - 2).coerceAtLeast(1)) {
                                cutStart.add(paddedStart)
                                cutEnd.add(paddedEnd)
                                removedSilenceCount++
                                removedSilenceMs += (paddedEnd - paddedStart) * bucketMs
                            }
                        }
                    } else {
                        idx++
                    }
                }

                var cursorMs = 0L
                for (c in cutStart.indices) {
                    val silStartMs = (cutStart[c] * bucketMs).coerceIn(0L, safeTotalMs)
                    val silEndMs = (cutEnd[c] * bucketMs).coerceIn(silStartMs, safeTotalMs)
                    if (silStartMs - cursorMs >= 500L) {
                        activeRanges.add(TimeRangeMs(cursorMs, silStartMs))
                    }
                    cursorMs = silEndMs
                }
                if (safeTotalMs - cursorMs >= 500L) {
                    activeRanges.add(TimeRangeMs(cursorMs, safeTotalMs))
                }
            }
        }

        if (activeRanges.isEmpty()) {
            activeRanges.add(TimeRangeMs(0L, safeTotalMs))
            removedSilenceCount = 0
            removedSilenceMs = 0L
        }

        val partChunks = splitRangesInto20sChunks(activeRanges, chunkMs)
        val totalActiveMs = activeRanges.sumOf { it.durationMs }
        return SilenceCutPlan(
            partChunks = partChunks,
            removedSilenceCount = removedSilenceCount,
            removedSilenceSec = (removedSilenceMs / 1000L).coerceAtLeast(0L),
            totalActiveSec = (totalActiveMs / 1000L).coerceAtLeast(1L)
        )
    }

    private fun ensureCapacity(index: Int) {
        if (index < bucketSumSq.size) return
        val newSize = maxOf(index + 64, bucketSumSq.size * 2)
        bucketSumSq = bucketSumSq.copyOf(newSize)
        bucketSamples = bucketSamples.copyOf(newSize)
    }
}

/**
 * Pure helper to partition arbitrary non-silent [TimeRangeMs] spans into sequential chunks
 * whose active playback duration is at most [chunkMs] (default 20,000 ms = 20 seconds).
 */
fun splitRangesInto20sChunks(
    ranges: List<TimeRangeMs>,
    chunkMs: Long = 20_000L
): List<List<TimeRangeMs>> {
    val safeChunkMs = chunkMs.coerceAtLeast(1000L)
    val result = mutableListOf<List<TimeRangeMs>>()
    var currentList = mutableListOf<TimeRangeMs>()
    var currentAccumMs = 0L

    for (range in ranges) {
        var cursor = range.startMs
        while (cursor < range.endMs) {
            val remainingInChunk = safeChunkMs - currentAccumMs
            val available = range.endMs - cursor
            val take = minOf(remainingInChunk, available)
            if (take > 0L) {
                currentList.add(TimeRangeMs(cursor, cursor + take))
                currentAccumMs += take
                cursor += take
            }
            if (currentAccumMs >= safeChunkMs) {
                result.add(currentList)
                currentList = mutableListOf()
                currentAccumMs = 0L
            }
        }
    }
    if (currentList.isNotEmpty()) {
        result.add(currentList)
    }
    return result
}

object Media3TransformerPipeline {

    /**
     * Stage 1: Uses Media3 [Transformer] + [SilenceDetectionAudioProcessor] to scan the video's
     * audio track, strip silent intervals >= [minSilenceMs] (default 3s+), and plan active
     * 20-second segment chunks. Automatically skips audio pass if the container has no audio track,
     * and falls back safely if an exotic codec rejects audio-only export.
     */
    @androidx.annotation.OptIn(UnstableApi::class)
    suspend fun detectSilenceAndPlan20sSegments(
        context: Context,
        uri: Uri,
        durationMs: Long,
        minSilenceMs: Long = 3000L,
        chunkMs: Long = 20_000L,
        onProgress: (Int) -> Unit = {}
    ): SilenceCutPlan {
        val safeTotalMs = durationMs.coerceAtLeast(3000L)
        val hasAudio = withContext(Dispatchers.IO) { checkHasAudioTrack(context, uri) }
        if (!hasAudio) {
            onProgress(100)
            val fallbackChunks = splitRangesInto20sChunks(listOf(TimeRangeMs(0L, safeTotalMs)), chunkMs)
            return SilenceCutPlan(
                partChunks = fallbackChunks,
                removedSilenceCount = 0,
                removedSilenceSec = 0L,
                totalActiveSec = (safeTotalMs / 1000L).coerceAtLeast(1L)
            )
        }

        val processor = SilenceDetectionAudioProcessor(
            totalDurationMs = safeTotalMs,
            bucketMs = 250L,
            onScanProgress = onProgress
        )

        val scanDir = File(context.cacheDir, "analysis").apply { mkdirs() }
        val tempScanFile = File(scanDir, "silence_scan_${System.currentTimeMillis()}.mp4")

        val transformerResult = runAudioAnalysisTransformer(
            context = context,
            uri = uri,
            processor = processor,
            tempOutputFile = tempScanFile,
            onProgress = onProgress
        )

        withContext(Dispatchers.IO) {
            if (tempScanFile.exists()) tempScanFile.delete()
        }

        return if (transformerResult.isSuccess || processor.hasDecodedSamples()) {
            onProgress(100)
            processor.buildSilenceCutPlan(minSilenceMs = minSilenceMs, chunkMs = chunkMs)
        } else {
            Log.w(TAG, "Media3 Transformer audio-only analysis failed; using MediaCodec PCM fallback", transformerResult.exceptionOrNull())
            VideoStudioEngine.detectActiveSegmentsAndSplit20s(
                context = context,
                uri = uri,
                durationMs = safeTotalMs,
                minSilenceMs = minSilenceMs,
                chunkMs = chunkMs,
                onProgress = onProgress
            )
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private suspend fun runAudioAnalysisTransformer(
        context: Context,
        uri: Uri,
        processor: SilenceDetectionAudioProcessor,
        tempOutputFile: File,
        onProgress: (Int) -> Unit
    ): Result<Unit> = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            if (tempOutputFile.exists()) tempOutputFile.delete()
            tempOutputFile.parentFile?.mkdirs()

            val mainHandler = Handler(Looper.getMainLooper())
            val progressHolder = ProgressHolder()
            var isFinished = false

            val editedMediaItem = EditedMediaItem.Builder(MediaItem.fromUri(uri))
                .setRemoveVideo(true)
                .setEffects(Effects(listOf(processor), emptyList<Effect>()))
                .build()

            val transformer = Transformer.Builder(context)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (isFinished) return
                        isFinished = true
                        onProgress(100)
                        if (cont.isActive) cont.resume(Result.success(Unit))
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        if (isFinished) return
                        isFinished = true
                        Log.w(TAG, "Media3 audio analysis Transformer onError", exportException)
                        if (cont.isActive) cont.resume(Result.failure(exportException))
                    }
                })
                .build()

            cont.invokeOnCancellation {
                isFinished = true
                mainHandler.post {
                    try {
                        transformer.cancel()
                    } catch (_: Exception) {
                    }
                    if (tempOutputFile.exists()) tempOutputFile.delete()
                }
            }

            try {
                transformer.start(editedMediaItem, tempOutputFile.absolutePath)
            } catch (e: Exception) {
                isFinished = true
                if (cont.isActive) cont.resume(Result.failure(e))
                return@suspendCancellableCoroutine
            }

            mainHandler.post(object : Runnable {
                override fun run() {
                    if (isFinished) return
                    val state = transformer.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress(progressHolder.progress.coerceIn(0, 99))
                    }
                    if (state != Transformer.PROGRESS_STATE_NOT_STARTED && !isFinished) {
                        mainHandler.postDelayed(this, 200L)
                    }
                }
            })
        }
    }

    /**
     * Stage 2: Automatically splits the source video into standalone 20-second (silence-cut)
     * MP4 segments using Media3 [Transformer] with [MediaItem.ClippingConfiguration] and
     * [Composition] / [EditedMediaItemSequence], ready for downstream transcription, dubbing,
     * and previewing.
     */
    @androidx.annotation.OptIn(UnstableApi::class)
    suspend fun splitVideoInto20sSegments(
        context: Context,
        sourceUri: Uri,
        partChunks: List<List<TimeRangeMs>>,
        outputDir: File,
        onPartReady: (partIndex: Int, outputFile: File) -> Unit = { _, _ -> },
        onProgress: (overallPercent: Int, currentPart: Int, totalParts: Int) -> Unit = { _, _, _ -> }
    ): Result<List<File>> {
        if (partChunks.isEmpty()) {
            return Result.failure(IllegalArgumentException("No 20s segments to split."))
        }
        withContext(Dispatchers.IO) {
            outputDir.mkdirs()
            outputDir.listFiles()?.forEach { old ->
                if (old.isFile && old.name.startsWith("split_part_")) {
                    old.delete()
                }
            }
        }

        val totalParts = partChunks.size
        val timestamp = System.currentTimeMillis()
        val splitFiles = mutableListOf<File>()

        for ((index, segments) in partChunks.withIndex()) {
            val partNum = index + 1
            val outFile = File(outputDir, "split_part_${partNum}_$timestamp.mp4")

            val partResult = splitSingleChunkWithTransformer(
                context = context,
                sourceUri = sourceUri,
                segments = segments,
                outputFile = outFile,
                onSubProgress = { subPct ->
                    val overall = (((index + subPct / 100f) / totalParts) * 100f).toInt().coerceIn(0, 99)
                    onProgress(overall, partNum, totalParts)
                }
            )

            val readyFile = partResult.getOrElse { err ->
                return Result.failure(
                    IllegalStateException("Media3 failed splitting 20s Part #$partNum: ${err.localizedMessage ?: "Export error"}")
                )
            }
            splitFiles.add(readyFile)
            onPartReady(index, readyFile)
            val completedPct = ((partNum.toFloat() / totalParts.toFloat()) * 100f).toInt().coerceIn(1, 100)
            onProgress(completedPct, partNum, totalParts)
        }

        return Result.success(splitFiles)
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private suspend fun splitSingleChunkWithTransformer(
        context: Context,
        sourceUri: Uri,
        segments: List<TimeRangeMs>,
        outputFile: File,
        onSubProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            if (outputFile.exists()) outputFile.delete()
            outputFile.parentFile?.mkdirs()

            val mainHandler = Handler(Looper.getMainLooper())
            val progressHolder = ProgressHolder()
            var isFinished = false

            val safeSegments = segments.ifEmpty { listOf(TimeRangeMs(0L, 20_000L)) }
            val items = safeSegments.map { seg ->
                val clipped = MediaItem.Builder()
                    .setUri(sourceUri)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(seg.startMs.coerceAtLeast(0L))
                            .setEndPositionMs(seg.endMs.coerceAtLeast(seg.startMs + 250L))
                            .build()
                    )
                    .build()
                EditedMediaItem.Builder(clipped).build()
            }

            val builder = Transformer.Builder(context)
            if (items.size == 1) {
                builder.experimentalSetTrimOptimizationEnabled(true)
            }

            val transformer = builder
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (isFinished) return
                        isFinished = true
                        onSubProgress(100)
                        if (cont.isActive) cont.resume(Result.success(outputFile))
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        if (isFinished) return
                        isFinished = true
                        Log.e(TAG, "Media3 Transformer 20s segment split error", exportException)
                        if (cont.isActive) {
                            cont.resume(
                                Result.failure(
                                    IllegalStateException(exportException.localizedMessage ?: "Media3 segment split failed.")
                                )
                            )
                        }
                    }
                })
                .build()

            cont.invokeOnCancellation {
                isFinished = true
                mainHandler.post {
                    try {
                        transformer.cancel()
                    } catch (_: Exception) {
                    }
                    if (outputFile.exists()) outputFile.delete()
                }
            }

            try {
                if (items.size == 1) {
                    transformer.start(items.first(), outputFile.absolutePath)
                } else {
                    val sequence = EditedMediaItemSequence.Builder(items).build()
                    val composition = Composition.Builder(listOf(sequence)).build()
                    transformer.start(composition, outputFile.absolutePath)
                }
            } catch (e: Exception) {
                isFinished = true
                if (cont.isActive) cont.resume(Result.failure(e))
                return@suspendCancellableCoroutine
            }

            mainHandler.post(object : Runnable {
                override fun run() {
                    if (isFinished) return
                    val state = transformer.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onSubProgress(progressHolder.progress.coerceIn(0, 99))
                    }
                    if (state != Transformer.PROGRESS_STATE_NOT_STARTED && !isFinished) {
                        mainHandler.postDelayed(this, 200L)
                    }
                }
            })
        }
    }

    private fun checkHasAudioTrack(context: Context, uri: Uri): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) return true
            }
            false
        } catch (e: Exception) {
            Log.w(TAG, "Unable to inspect tracks for $uri", e)
            false
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }
}
