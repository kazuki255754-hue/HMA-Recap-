package com.example.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.model.AspectPreset
import com.example.model.BlurMaskConfig
import com.example.model.BlurMaskStyle
import com.example.model.MAX_VIDEO_SPEED
import com.example.model.MIN_VIDEO_SPEED
import com.example.model.ScenePart
import com.example.model.ScreenFitMode
import com.example.model.TimeRangeMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.sqrt

private const val TAG = "VideoStudioEngine"

data class VideoMetadataInfo(
    val displayName: String,
    val durationSeconds: Long,
    val width: Int,
    val height: Int
)

data class SilenceCutPlan(
    val partChunks: List<List<TimeRangeMs>>,
    val removedSilenceCount: Int,
    val removedSilenceSec: Long
)

object VideoStudioEngine {

    suspend fun inspectVideoMetadata(context: Context, uri: Uri): VideoMetadataInfo =
        withContext(Dispatchers.IO) {
            var displayName = "Movie_Recap.mp4"
            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && cursor.moveToFirst()) {
                        displayName = cursor.getString(nameIdx) ?: displayName
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Unable to query display name", e)
            }

            var durationSec = 20L
            var width = 1080
            var height = 1920
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 20_000L
                durationSec = (durMs / 1000L).coerceAtLeast(3L)
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1080
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 1920
            } catch (e: Exception) {
                Log.w(TAG, "MediaMetadataRetriever failed", e)
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }

            VideoMetadataInfo(
                displayName = displayName,
                durationSeconds = durationSec,
                width = width,
                height = height
            )
        }

    suspend fun detectActiveSegmentsAndSplit20s(
        context: Context,
        uri: Uri,
        durationMs: Long,
        minSilenceMs: Long = 3000L,
        chunkMs: Long = 20_000L,
        onProgress: (Int) -> Unit = {}
    ): SilenceCutPlan = withContext(Dispatchers.IO) {
        val safeTotalMs = durationMs.coerceAtLeast(3000L)
        val bucketMs = 250L
        val bucketCount = ((safeTotalMs + bucketMs - 1L) / bucketMs).toInt().coerceAtLeast(1)
        val bucketSumSq = DoubleArray(bucketCount)
        val bucketSamples = IntArray(bucketCount)

        var hasAudioTrack = false
        var lastDecodedMs = 0L
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = format
                    break
                }
            }

            if (audioTrackIndex >= 0 && audioFormat != null) {
                hasAudioTrack = true
                extractor.selectTrack(audioTrackIndex)
                val mime = audioFormat.getString(MediaFormat.KEY_MIME)!!
                codec = MediaCodec.createDecoderByType(mime).apply {
                    configure(audioFormat, null, null, 0)
                    start()
                }

                var sampleRate = if (audioFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                } else {
                    44100
                }
                var channels = if (audioFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                } else {
                    2
                }

                val bufferInfo = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                val startWallMs = System.currentTimeMillis()
                val wallCapMs = (60_000L + (safeTotalMs / 1000L) * 100L).coerceIn(60_000L, 600_000L)
                var lastReportedPct = 0

                while (!outputDone && (System.currentTimeMillis() - startWallMs) < wallCapMs) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(5_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                val sampleSize = extractor.readSampleData(inBuf, 0)
                                if (sampleSize < 0) {
                                    codec.queueInputBuffer(
                                        inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    inputDone = true
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = codec.outputFormat
                            if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                            }
                            if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size > 0) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                val ptsMs = (bufferInfo.presentationTimeUs / 1000L).coerceAtLeast(0L)
                                if (ptsMs > lastDecodedMs) {
                                    lastDecodedMs = ptsMs
                                }
                                val totalShorts = shortBuf.remaining()
                                val frameCount = totalShorts / channels
                                val step = (frameCount / 64).coerceAtLeast(1)
                                var frame = 0
                                while (frame < frameCount) {
                                    val sampleMs = ptsMs + (frame * 1000L) / sampleRate
                                    val bIdx = (sampleMs / bucketMs).toInt()
                                    if (bIdx in 0 until bucketCount) {
                                        val s = shortBuf.get(frame * channels) / 32768.0
                                        bucketSumSq[bIdx] += s * s
                                        bucketSamples[bIdx] += 1
                                    }
                                    frame += step
                                }
                                val pct = ((ptsMs.toFloat() / safeTotalMs.toFloat()) * 100f).toInt().coerceIn(0, 99)
                                if (pct >= lastReportedPct + 5) {
                                    lastReportedPct = pct
                                    onProgress(pct)
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audio silence analysis fallback to full video", e)
            hasAudioTrack = false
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

        onProgress(100)

        val activeRanges = mutableListOf<TimeRangeMs>()
        var removedSilenceCount = 0
        var removedSilenceMs = 0L

        if (hasAudioTrack && bucketSamples.any { it > 0 }) {
            val silenceThreshold = 0.015
            val maxAnalyzedBucket = ((lastDecodedMs + bucketMs) / bucketMs).toInt().coerceIn(0, bucketCount - 1)
            val isQuiet = BooleanArray(bucketCount) { i ->
                val count = bucketSamples[i]
                when {
                    i > maxAnalyzedBucket -> false // Never cut unscanned tail on very long videos
                    count == 0 -> true
                    else -> {
                        val rms = sqrt(bucketSumSq[i] / count.toDouble())
                        rms < silenceThreshold
                    }
                }
            }

            val minQuietBuckets = ((minSilenceMs + bucketMs - 1L) / bucketMs).toInt().coerceAtLeast(1)
            val cutStart = mutableListOf<Int>()
            val cutEnd = mutableListOf<Int>()

            var idx = 0
            while (idx < bucketCount) {
                if (isQuiet[idx]) {
                    val start = idx
                    while (idx < bucketCount && isQuiet[idx]) idx++
                    val runLen = idx - start
                    if (runLen >= minQuietBuckets) {
                        val paddedStart = (start + 1).coerceAtMost(idx)
                        val paddedEnd = (idx - 1).coerceAtLeast(paddedStart)
                        if (paddedEnd - paddedStart >= minQuietBuckets - 2) {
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

        if (activeRanges.isEmpty()) {
            activeRanges.clear()
            activeRanges.add(TimeRangeMs(0L, safeTotalMs))
            removedSilenceCount = 0
            removedSilenceMs = 0L
        }

        val partChunks = splitRangesInto20sChunks(activeRanges, chunkMs)
        SilenceCutPlan(
            partChunks = partChunks,
            removedSilenceCount = removedSilenceCount,
            removedSilenceSec = (removedSilenceMs / 1000L).coerceAtLeast(0L)
        )
    }

    suspend fun extractAudioFromSplitPartsWav(
        context: Context,
        splitFilesByPartIndex: Map<Int, File>,
        outputDir: File,
        onProgress: (Int) -> Unit = {}
    ): Map<Int, File> = withContext(Dispatchers.IO) {
        if (splitFilesByPartIndex.isEmpty()) return@withContext emptyMap()
        outputDir.mkdirs()
        outputDir.listFiles()?.forEach { old ->
            if (old.isFile && old.name.startsWith("orig_part_")) {
                old.delete()
            }
        }
        val resultMap = mutableMapOf<Int, File>()
        val sortedEntries = splitFilesByPartIndex.entries.sortedBy { it.key }
        val total = sortedEntries.size.coerceAtLeast(1)
        val batchTs = System.currentTimeMillis()
        for ((i, entry) in sortedEntries.withIndex()) {
            val partIdx = entry.key
            val splitFile = entry.value
            if (!splitFile.exists()) continue
            val singleMap = extractSingleSplitAudioWav(
                context = context,
                splitFile = splitFile,
                outFile = File(outputDir, "orig_part_${partIdx + 1}_$batchTs.wav")
            )
            if (singleMap != null) {
                resultMap[partIdx] = singleMap
            }
            onProgress((((i + 1).toFloat() / total.toFloat()) * 100f).toInt().coerceIn(1, 100))
        }
        resultMap
    }

    private fun extractSingleSplitAudioWav(
        context: Context,
        splitFile: File,
        outFile: File
    ): File? {
        val targetSampleRate = 16000
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var bos: BufferedOutputStream? = null
        var dataBytes = 0L
        return try {
            extractor.setDataSource(context, Uri.fromFile(splitFile), null)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) return null

            extractor.selectTrack(audioTrackIndex)
            val mime = audioFormat.getString(MediaFormat.KEY_MIME)!!
            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(audioFormat, null, null, 0)
                start()
            }

            var sampleRate = if (audioFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            } else {
                44100
            }
            var channels = if (audioFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            } else {
                2
            }

            bos = BufferedOutputStream(FileOutputStream(outFile))
            bos.write(ByteArray(44))

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var phaseAcc = 0.0
            val startWall = System.currentTimeMillis()
            while (!outputDone && (System.currentTimeMillis() - startWall) < 30_000L) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sz = extractor.readSampleData(inBuf, 0)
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
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val frameCount = shortBuf.remaining() / channels
                            val step = (sampleRate.toDouble() / targetSampleRate.toDouble()).coerceAtLeast(1.0)
                            var pos = phaseAcc
                            while (pos < frameCount) {
                                val startF = pos.toInt().coerceIn(0, frameCount - 1)
                                val nextPos = pos + step
                                val endF = nextPos.toInt().coerceIn(startF + 1, frameCount)
                                var avgSum = 0L
                                var avgCount = 0
                                for (f in startF until endF) {
                                    var chSum = 0
                                    for (c in 0 until channels) {
                                        chSum += shortBuf.get(f * channels + c).toInt()
                                    }
                                    avgSum += (chSum / channels)
                                    avgCount++
                                }
                                val mono = (avgSum / avgCount.coerceAtLeast(1))
                                    .toInt()
                                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                                bos.write(mono and 0xFF)
                                bos.write((mono shr 8) and 0xFF)
                                dataBytes += 2L
                                pos = nextPos
                            }
                            phaseAcc = (pos - frameCount).coerceAtLeast(0.0)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            bos.flush()
            bos.close()
            bos = null

            if (dataBytes <= 640L || !outFile.exists()) {
                outFile.delete()
                return null
            }

            val byteRate = targetSampleRate * 1 * 16 / 8
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt((36L + dataBytes).toInt())
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16)
                putShort(1)
                putShort(1)
                putInt(targetSampleRate)
                putInt(byteRate)
                putShort(2)
                putShort(16)
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(dataBytes.toInt())
            }.array()
            RandomAccessFile(outFile, "rw").use { raf ->
                raf.seek(0L)
                raf.write(header)
            }
            outFile
        } catch (e: Exception) {
            Log.w(TAG, "Failed extracting audio from split file ${splitFile.name}", e)
            outFile.delete()
            null
        } finally {
            try {
                bos?.close()
            } catch (_: Exception) {
            }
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

    suspend fun extractAllPartsAudioWav(
        context: Context,
        uri: Uri,
        partSegments: List<List<TimeRangeMs>>,
        outputDir: File,
        onProgress: (Int) -> Unit = {}
    ): Map<Int, File> = withContext(Dispatchers.IO) {
        if (partSegments.isEmpty()) return@withContext emptyMap()
        outputDir.mkdirs()
        outputDir.listFiles()?.forEach { old ->
            if (old.isFile && old.name.startsWith("orig_part_")) {
                old.delete()
            }
        }

        val targetSampleRate = 16000
        val partBounds = Array(partSegments.size) { idx ->
            val segs = partSegments[idx]
            val minStart = segs.minOfOrNull { it.startMs } ?: Long.MAX_VALUE
            val maxEnd = segs.maxOfOrNull { it.endMs } ?: Long.MIN_VALUE
            minStart to maxEnd
        }
        val writtenDataBytes = LongArray(partSegments.size)
        val outFiles = Array<File?>(partSegments.size) { null }
        val resultMap = mutableMapOf<Int, File>()

        var activePartIdx = -1
        var activeStream: BufferedOutputStream? = null
        val batchTimestamp = System.currentTimeMillis()

        fun finalizeWavHeader(file: File, dataBytes: Long) {
            val byteRate = targetSampleRate * 1 * 16 / 8
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt((36L + dataBytes).toInt())
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16)
                putShort(1)
                putShort(1)
                putInt(targetSampleRate)
                putInt(byteRate)
                putShort(2)
                putShort(16)
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(dataBytes.toInt())
            }.array()
            RandomAccessFile(file, "rw").use { raf ->
                raf.seek(0L)
                raf.write(header)
            }
        }

        fun closeActivePartStream() {
            val prevIdx = activePartIdx
            val stream = activeStream
            activeStream = null
            activePartIdx = -1
            if (stream != null) {
                try {
                    stream.flush()
                    stream.close()
                } catch (_: Exception) {
                }
            }
            if (prevIdx in outFiles.indices) {
                val f = outFiles[prevIdx]
                val bytes = writtenDataBytes[prevIdx]
                if (f != null && bytes > 640L && f.exists()) {
                    try {
                        finalizeWavHeader(f, bytes)
                        resultMap[prevIdx] = f
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed finalizing WAV header for part ${prevIdx + 1}", e)
                        f.delete()
                    }
                } else {
                    f?.delete()
                }
            }
        }

        fun ensureStreamForPart(pIdx: Int): BufferedOutputStream? {
            if (pIdx == activePartIdx && activeStream != null) {
                return activeStream
            }
            closeActivePartStream()
            val file = outFiles[pIdx] ?: File(outputDir, "orig_part_${pIdx + 1}_$batchTimestamp.wav").also {
                outFiles[pIdx] = it
            }
            val isAppend = file.exists() && writtenDataBytes[pIdx] > 0L
            return try {
                val fos = FileOutputStream(file, isAppend)
                val bos = BufferedOutputStream(fos)
                if (!isAppend) {
                    bos.write(ByteArray(44))
                }
                activePartIdx = pIdx
                activeStream = bos
                bos
            } catch (e: Exception) {
                Log.w(TAG, "Unable to open WAV stream for part ${pIdx + 1}", e)
                null
            }
        }

        var lastMatchedPartIdx = 0
        fun findPartIndexFast(sampleMs: Long): Int {
            fun matchesPart(idx: Int): Boolean {
                if (idx !in partSegments.indices) return false
                val (minS, maxE) = partBounds[idx]
                if (sampleMs < minS || sampleMs > maxE) return false
                for (seg in partSegments[idx]) {
                    if (sampleMs in seg.startMs..seg.endMs) return true
                }
                return false
            }

            if (matchesPart(lastMatchedPartIdx)) return lastMatchedPartIdx
            if (matchesPart(lastMatchedPartIdx + 1)) {
                lastMatchedPartIdx += 1
                return lastMatchedPartIdx
            }
            for (pIdx in partSegments.indices) {
                if (matchesPart(pIdx)) {
                    lastMatchedPartIdx = pIdx
                    return pIdx
                }
            }
            return -1
        }

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null

        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = format
                    break
                }
            }

            if (audioTrackIndex >= 0 && audioFormat != null) {
                extractor.selectTrack(audioTrackIndex)
                val firstTargetMs = partBounds.minOfOrNull { it.first } ?: 0L
                if (firstTargetMs > 2000L && firstTargetMs < Long.MAX_VALUE) {
                    extractor.seekTo(
                        (firstTargetMs - 1000L).coerceAtLeast(0L) * 1000L,
                        MediaExtractor.SEEK_TO_PREVIOUS_SYNC
                    )
                }
                val mime = audioFormat.getString(MediaFormat.KEY_MIME)!!
                codec = MediaCodec.createDecoderByType(mime).apply {
                    configure(audioFormat, null, null, 0)
                    start()
                }

                var sampleRate = if (audioFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                } else {
                    44100
                }
                var channels = if (audioFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                } else {
                    2
                }
                val totalEndMs = partSegments.flatten().maxOfOrNull { it.endMs }?.coerceAtLeast(1000L) ?: 20_000L
                val wallCapMs = (60_000L + (totalEndMs / 1000L) * 100L).coerceIn(60_000L, 600_000L)

                val bufferInfo = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                val startWallMs = System.currentTimeMillis()
                var lastReportedPct = 0

                while (!outputDone && (System.currentTimeMillis() - startWallMs) < wallCapMs) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(5_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                val sampleSize = extractor.readSampleData(inBuf, 0)
                                if (sampleSize < 0) {
                                    codec.queueInputBuffer(
                                        inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    inputDone = true
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = codec.outputFormat
                            if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                            }
                            if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size > 0) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                val ptsMs = (bufferInfo.presentationTimeUs / 1000L).coerceAtLeast(0L)
                                val totalShorts = shortBuf.remaining()
                                val frameCount = totalShorts / channels
                                val step = (sampleRate.toDouble() / targetSampleRate.toDouble()).coerceAtLeast(1.0)

                                var pos = 0.0
                                while (pos < frameCount) {
                                    val startF = pos.toInt().coerceIn(0, frameCount - 1)
                                    val nextPos = pos + step
                                    val endF = nextPos.toInt().coerceIn(startF + 1, frameCount)
                                    val sampleMs = ptsMs + (startF * 1000L) / sampleRate
                                    val pIdx = findPartIndexFast(sampleMs)
                                    if (pIdx >= 0) {
                                        val stream = ensureStreamForPart(pIdx)
                                        if (stream != null) {
                                            var avgSum = 0L
                                            var avgCount = 0
                                            for (f in startF until endF) {
                                                var chSum = 0
                                                for (ch in 0 until channels) {
                                                    chSum += shortBuf.get(f * channels + ch).toInt()
                                                }
                                                avgSum += (chSum / channels)
                                                avgCount++
                                            }
                                            val monoSample = (avgSum / avgCount.coerceAtLeast(1))
                                                .toInt()
                                                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                                            val lo = (monoSample and 0xFF)
                                            val hi = ((monoSample shr 8) and 0xFF)
                                            stream.write(lo)
                                            stream.write(hi)
                                            writtenDataBytes[pIdx] += 2L
                                        }
                                    }
                                    pos = nextPos
                                }

                                val pct = ((ptsMs.toFloat() / totalEndMs.toFloat()) * 100f).toInt().coerceIn(0, 99)
                                if (pct >= lastReportedPct + 4) {
                                    lastReportedPct = pct
                                    onProgress(pct)
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audio extraction error", e)
        } finally {
            closeActivePartStream()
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

        onProgress(100)
        resultMap
    }

    fun buildSrtContent(scenes: List<ScenePart>): String {
        return scenes.mapIndexed { index, part ->
            val start = formatSrtTimestamp(part.startSec * 1000L)
            val end = formatSrtTimestamp(part.endSec * 1000L)
            val text = part.burmeseText.ifBlank { part.originalText }.ifBlank { "Part ${index + 1}" }
            "${index + 1}\n$start --> $end\n$text\n"
        }.joinToString("\n")
    }

    private fun formatSrtTimestamp(ms: Long): String {
        val totalMs = ms.coerceAtLeast(0L)
        val hours = totalMs / 3_600_000L
        val mins = (totalMs % 3_600_000L) / 60_000L
        val secs = (totalMs % 60_000L) / 1000L
        val millis = totalMs % 1000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, mins, secs, millis)
    }

    fun createBlurOverlayBitmap(
        width: Int,
        height: Int,
        blurConfig: BlurMaskConfig
    ): Bitmap {
        val bitmap = createBitmap(width.coerceAtLeast(64), height.coerceAtLeast(64))
        val canvas = Canvas(bitmap)

        val bw = width * blurConfig.normalizedWidth()
        val bh = height * blurConfig.normalizedHeight()
        val left = (width - bw) / 2f
        val top = (height * blurConfig.normalizedCenterY()) - (bh / 2f)
        val rect = RectF(left, top, left + bw, top + bh)

        val alpha = (145 + (blurConfig.strengthPercent + 50) * 1.0f).toInt().coerceIn(85, 242)
        val edgeAlpha = (alpha * 0.25f).toInt().coerceIn(10, 90)
        val shieldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, rect.top,
                0f, rect.bottom,
                intArrayOf(
                    Color.argb(edgeAlpha, 11, 16, 27),
                    Color.argb(alpha, 11, 16, 27),
                    Color.argb(alpha, 11, 16, 27),
                    Color.argb(edgeAlpha, 11, 16, 27)
                ),
                floatArrayOf(0f, 0.16f, 0.84f, 1f),
                Shader.TileMode.CLAMP
            )
            style = Paint.Style.FILL
        }

        val radius = if (blurConfig.style == BlurMaskStyle.FILM_STRIP) 0f else 22f
        canvas.drawRoundRect(rect, radius, radius, shieldPaint)

        if (blurConfig.style == BlurMaskStyle.FILM_STRIP) {
            val perfPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(70, 248, 250, 252)
                style = Paint.Style.FILL
            }
            val holeW = 18f
            val holeH = 7f
            var x = rect.left + 12f
            while (x + holeW < rect.right) {
                canvas.drawRect(x, rect.top + 8f, x + holeW, rect.top + 8f + holeH, perfPaint)
                canvas.drawRect(x, rect.bottom - 15f, x + holeW, rect.bottom - 15f + holeH, perfPaint)
                x += 34f
            }
        }
        return bitmap
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    suspend fun renderMp4PartSuspend(
        context: Context,
        sourceUri: Uri,
        segments: List<TimeRangeMs>,
        aspectPreset: AspectPreset,
        fitMode: ScreenFitMode,
        blurConfig: BlurMaskConfig,
        narrationWavFile: File?,
        outputFile: File,
        targetDurationMs: Long? = null,
        videoSpeedFactor: Float = 1.0f,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            if (outputFile.exists()) outputFile.delete()
            outputFile.parentFile?.mkdirs()

            val mainHandler = Handler(Looper.getMainLooper())
            val progressHolder = ProgressHolder()
            var isFinished = false

            val videoEffects = mutableListOf<Effect>()
            val safeSpeed = videoSpeedFactor.coerceIn(MIN_VIDEO_SPEED, MAX_VIDEO_SPEED)
            if (kotlin.math.abs(safeSpeed - 1.0f) >= 0.015f) {
                videoEffects.add(SpeedChangeEffect(safeSpeed))
            }
            val targetAspect = aspectPreset.widthRatio / aspectPreset.heightRatio
            val layoutMode = if (fitMode == ScreenFitMode.FILL) {
                Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
            } else {
                Presentation.LAYOUT_SCALE_TO_FIT
            }
            if (aspectPreset != AspectPreset.ORIGINAL) {
                videoEffects.add(Presentation.createForAspectRatio(targetAspect, layoutMode))
            }

            if (blurConfig.enabled) {
                val overlayBitmap = createBlurOverlayBitmap(
                    width = aspectPreset.exportWidth,
                    height = aspectPreset.exportHeight,
                    blurConfig = blurConfig
                )
                val bitmapOverlay = BitmapOverlay.createStaticBitmapOverlay(overlayBitmap)
                videoEffects.add(OverlayEffect(listOf(bitmapOverlay)))
            }

            val validNarrationWav = narrationWavFile?.takeIf { it.exists() && it.length() > 44L }
            val hasNarrationWav = validNarrationWav != null

            val clippedItems = if (segments.isEmpty()) {
                listOf(
                    EditedMediaItem.Builder(MediaItem.fromUri(sourceUri))
                        .setRemoveAudio(hasNarrationWav)
                        .setEffects(Effects(emptyList(), videoEffects))
                        .build()
                )
            } else {
                segments.map { seg ->
                    val clippedMedia = MediaItem.Builder()
                        .setUri(sourceUri)
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(seg.startMs.coerceAtLeast(0L))
                                .setEndPositionMs(seg.endMs.coerceAtLeast(seg.startMs + 250L))
                                .build()
                        )
                        .build()
                    EditedMediaItem.Builder(clippedMedia)
                        .setRemoveAudio(hasNarrationWav)
                        .setEffects(Effects(emptyList(), videoEffects))
                        .build()
                }
            }

            val encoderFactory = DefaultEncoderFactory.Builder(context)
                .setRequestedAudioEncoderSettings(
                    AudioEncoderSettings.Builder()
                        .setBitrate(192_000)
                        .build()
                )
                .build()

            val transformer = Transformer.Builder(context)
                .setEncoderFactory(encoderFactory)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (isFinished) return
                        isFinished = true
                        onProgress(100)
                        if (cont.isActive) cont.resume(Result.success(outputFile))
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        if (isFinished) return
                        isFinished = true
                        Log.e(TAG, "Media3 Transformer export error", exportException)
                        if (cont.isActive) {
                            cont.resume(
                                Result.failure(
                                    IllegalStateException(exportException.localizedMessage ?: "Video export failed.")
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
                }
            }

            val partTotalMs = when {
                targetDurationMs != null && targetDurationMs > 0L -> targetDurationMs
                segments.isNotEmpty() -> segments.sumOf { it.durationMs }.coerceAtLeast(1000L)
                else -> readMediaDurationMs(context, sourceUri).coerceAtLeast(1000L)
            }
            if (validNarrationWav != null) {
                val videoSeq = EditedMediaItemSequence.Builder(clippedItems).build()
                val wavDurationMs = readMediaDurationMs(context, Uri.fromFile(validNarrationWav))
                val audioMediaBuilder = MediaItem.Builder().setUri(Uri.fromFile(validNarrationWav))
                if (wavDurationMs > partTotalMs && partTotalMs > 500L) {
                    audioMediaBuilder.setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(0L)
                            .setEndPositionMs(partTotalMs)
                            .build()
                    )
                }
                val audioItem = EditedMediaItem.Builder(audioMediaBuilder.build()).build()
                val audioSeq = EditedMediaItemSequence.Builder(listOf(audioItem)).build()
                val composition = Composition.Builder(listOf(videoSeq, audioSeq)).build()
                transformer.start(composition, outputFile.absolutePath)
            } else {
                val videoSeq = EditedMediaItemSequence.Builder(clippedItems).build()
                val composition = Composition.Builder(listOf(videoSeq)).build()
                transformer.start(composition, outputFile.absolutePath)
            }

            mainHandler.post(object : Runnable {
                override fun run() {
                    if (isFinished) return
                    val state = transformer.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress(progressHolder.progress.coerceIn(0, 99))
                    }
                    if (state != Transformer.PROGRESS_STATE_NOT_STARTED && !isFinished) {
                        mainHandler.postDelayed(this, 250L)
                    }
                }
            })
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    suspend fun concatenateMp4PartsSuspend(
        context: Context,
        partFiles: List<File>,
        outputFile: File,
        onProgress: (Int) -> Unit
    ): Result<File> {
        if (partFiles.isEmpty()) {
            return Result.failure(IllegalArgumentException("No MP4 parts to combine."))
        }
        if (partFiles.size == 1) {
            withContext(Dispatchers.IO) {
                if (outputFile.exists()) outputFile.delete()
                outputFile.parentFile?.mkdirs()
                partFiles.first().copyTo(outputFile, overwrite = true)
            }
            onProgress(100)
            return Result.success(outputFile)
        }

        // Prefer bit-exact lossless MP4 muxing so audio never goes through 2-3x lossy AAC re-encoding on long videos.
        val lossless = concatenateLosslessMuxerSuspend(partFiles, outputFile, onProgress)
        if (lossless.isSuccess) {
            return lossless
        }
        Log.w(TAG, "Lossless MP4 muxer fallback to Transformer: ${lossless.exceptionOrNull()?.message}")

        val maxBatchSize = 48
        if (partFiles.size <= maxBatchSize) {
            return concatenateSinglePassSuspend(context, partFiles, outputFile, onProgress)
        }

        // Hierarchical batch concatenation fallback prevents FD/codec exhaustion on long-form movies
        val tempFiles = mutableListOf<File>()
        return try {
            var currentStageFiles = partFiles
            var stageIndex = 0
            while (currentStageFiles.size > maxBatchSize) {
                stageIndex++
                val batches = currentStageFiles.chunked(maxBatchSize)
                val nextStageFiles = mutableListOf<File>()
                for ((batchIdx, batch) in batches.withIndex()) {
                    val batchFile = File(outputFile.parentFile ?: context.cacheDir, "concat_stage${stageIndex}_b${batchIdx}_${System.currentTimeMillis()}.mp4")
                    tempFiles.add(batchFile)
                    val res = concatenateSinglePassSuspend(context, batch, batchFile) { subPct ->
                        val base = if (stageIndex == 1) 0 else 65
                        val span = if (stageIndex == 1) 65 else 20
                        val overall = base + (((batchIdx + subPct / 100f) / batches.size.coerceAtLeast(1)) * span).toInt()
                        onProgress(overall.coerceIn(1, 88))
                    }
                    if (res.isFailure) {
                        return res
                    }
                    nextStageFiles.add(batchFile)
                }
                currentStageFiles = nextStageFiles
            }

            concatenateSinglePassSuspend(context, currentStageFiles, outputFile) { finalPct ->
                val scaled = 88 + (finalPct * 0.12f).toInt()
                onProgress(scaled.coerceIn(88, 100))
            }
        } finally {
            tempFiles.forEach { tmp ->
                try {
                    if (tmp.exists()) tmp.delete()
                } catch (_: Exception) {
                }
            }
        }
    }

    private suspend fun concatenateLosslessMuxerSuspend(
        partFiles: List<File>,
        outputFile: File,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        try {
            if (outputFile.exists()) outputFile.delete()
            outputFile.parentFile?.mkdirs()

            fun bytesOfCsd(fmt: MediaFormat, key: String): ByteArray? {
                val bb = fmt.getByteBuffer(key) ?: return null
                val dup = bb.duplicate()
                val arr = ByteArray(dup.remaining())
                dup.get(arr)
                return arr
            }

            fun formatsMatch(a: MediaFormat, b: MediaFormat, isVideo: Boolean): Boolean {
                if (a.getString(MediaFormat.KEY_MIME) != b.getString(MediaFormat.KEY_MIME)) return false
                if (isVideo) {
                    if (a.getInteger(MediaFormat.KEY_WIDTH) != b.getInteger(MediaFormat.KEY_WIDTH)) return false
                    if (a.getInteger(MediaFormat.KEY_HEIGHT) != b.getInteger(MediaFormat.KEY_HEIGHT)) return false
                } else {
                    if (a.getInteger(MediaFormat.KEY_SAMPLE_RATE) != b.getInteger(MediaFormat.KEY_SAMPLE_RATE)) return false
                    if (a.getInteger(MediaFormat.KEY_CHANNEL_COUNT) != b.getInteger(MediaFormat.KEY_CHANNEL_COUNT)) return false
                }
                val csdA0 = bytesOfCsd(a, "csd-0")
                val csdB0 = bytesOfCsd(b, "csd-0")
                if ((csdA0 == null) != (csdB0 == null)) return false
                if (csdA0 != null && !csdA0.contentEquals(csdB0)) return false
                return true
            }

            // Inspect reference track formats from Part 1
            var refVideoFormat: MediaFormat? = null
            var refAudioFormat: MediaFormat? = null
            val refExtractor = MediaExtractor()
            try {
                refExtractor.setDataSource(partFiles.first().absolutePath)
                for (i in 0 until refExtractor.trackCount) {
                    val fmt = refExtractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("video/") && refVideoFormat == null) {
                        refVideoFormat = fmt
                    } else if (mime.startsWith("audio/") && refAudioFormat == null) {
                        refAudioFormat = fmt
                    }
                }
            } finally {
                try {
                    refExtractor.release()
                } catch (_: Exception) {
                }
            }

            if (refVideoFormat == null || refAudioFormat == null) {
                return@withContext Result.failure(IllegalStateException("Missing video or audio track in reference part"))
            }

            val refAudioSampleRate = if (refAudioFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                refAudioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            } else {
                48000
            }
            val defaultAudioStepUs = (1024L * 1_000_000L) / refAudioSampleRate
            val defaultVideoStepUs = 33_333L

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxVideoTrack = muxer.addTrack(refVideoFormat)
            val muxAudioTrack = muxer.addTrack(refAudioFormat)
            muxer.start()
            muxerStarted = true

            var nextVideoStartUs = 0L
            var nextAudioStartUs = 0L
            var buffer = ByteBuffer.allocateDirect(1024 * 1024)
            val bufferInfo = MediaCodec.BufferInfo()
            val totalParts = partFiles.size.coerceAtLeast(1)

            for ((partIdx, file) in partFiles.withIndex()) {
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(file.absolutePath)
                    var srcVideoTrack = -1
                    var srcAudioTrack = -1
                    var srcVideoFmt: MediaFormat? = null
                    var srcAudioFmt: MediaFormat? = null
                    for (i in 0 until extractor.trackCount) {
                        val fmt = extractor.getTrackFormat(i)
                        val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                        if (mime.startsWith("video/") && srcVideoTrack < 0) {
                            srcVideoTrack = i
                            srcVideoFmt = fmt
                        } else if (mime.startsWith("audio/") && srcAudioTrack < 0) {
                            srcAudioTrack = i
                            srcAudioFmt = fmt
                        }
                    }

                    if (srcVideoTrack < 0 || srcAudioTrack < 0 || srcVideoFmt == null || srcAudioFmt == null) {
                        throw IllegalStateException("Part #${partIdx + 1} missing video/audio track")
                    }
                    if (!formatsMatch(refVideoFormat, srcVideoFmt, isVideo = true) ||
                        !formatsMatch(refAudioFormat, srcAudioFmt, isVideo = false)
                    ) {
                        throw IllegalStateException("Part #${partIdx + 1} track parameters differ")
                    }

                    val reqMax = maxOf(
                        if (srcVideoFmt.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) srcVideoFmt.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0,
                        if (srcAudioFmt.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) srcAudioFmt.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0,
                        512 * 1024
                    )
                    if (buffer.capacity() < reqMax) {
                        buffer = ByteBuffer.allocateDirect(reqMax)
                    }

                    extractor.selectTrack(srcVideoTrack)
                    extractor.selectTrack(srcAudioTrack)

                    // Anchor both tracks of this part to a shared base timestamp so A/V never drifts across 100+ parts
                    val partBasePtsUs = maxOf(nextVideoStartUs, nextAudioStartUs)
                    var firstVideoRawUs = -1L
                    var firstAudioRawUs = -1L
                    var lastLocalVideoPtsUs = -1L
                    var lastLocalAudioPtsUs = -1L
                    var lastWrittenVideoPtsUs = partBasePtsUs - defaultVideoStepUs
                    var lastWrittenAudioPtsUs = partBasePtsUs - defaultAudioStepUs
                    var videoStepUs = defaultVideoStepUs
                    var audioStepUs = defaultAudioStepUs

                    while (true) {
                        val trackIdx = extractor.sampleTrackIndex
                        if (trackIdx < 0) break

                        buffer.clear()
                        val sampleSize = extractor.readSampleData(buffer, 0)
                        if (sampleSize < 0) break

                        val rawPtsUs = extractor.sampleTime.coerceAtLeast(0L)
                        val sampleFlags = extractor.sampleFlags
                        val outFlags = if ((sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else {
                            0
                        }

                        if (trackIdx == srcVideoTrack) {
                            if (firstVideoRawUs < 0L) firstVideoRawUs = rawPtsUs
                            val relPts = (rawPtsUs - firstVideoRawUs).coerceAtLeast(0L)
                            if (lastLocalVideoPtsUs >= 0L && relPts < lastLocalVideoPtsUs) {
                                // B-frame PTS reordering detected; fall back safely to Media3 Transformer
                                throw IllegalStateException("Out-of-order B-frames in Part #${partIdx + 1}")
                            }
                            if (lastLocalVideoPtsUs >= 0L && relPts > lastLocalVideoPtsUs) {
                                videoStepUs = (relPts - lastLocalVideoPtsUs).coerceIn(10_000L, 100_000L)
                            }
                            lastLocalVideoPtsUs = relPts
                            val outPtsUs = (partBasePtsUs + relPts).coerceAtLeast(lastWrittenVideoPtsUs + 1L)
                            lastWrittenVideoPtsUs = outPtsUs
                            bufferInfo.set(0, sampleSize, outPtsUs, outFlags)
                            buffer.limit(sampleSize)
                            muxer.writeSampleData(muxVideoTrack, buffer, bufferInfo)
                        } else if (trackIdx == srcAudioTrack) {
                            if (firstAudioRawUs < 0L) firstAudioRawUs = rawPtsUs
                            val relPts = (rawPtsUs - firstAudioRawUs).coerceAtLeast(0L)
                            if (lastLocalAudioPtsUs >= 0L && relPts > lastLocalAudioPtsUs) {
                                audioStepUs = (relPts - lastLocalAudioPtsUs).coerceIn(10_000L, 60_000L)
                            }
                            lastLocalAudioPtsUs = relPts
                            val outPtsUs = (partBasePtsUs + relPts).coerceAtLeast(lastWrittenAudioPtsUs + 1L)
                            lastWrittenAudioPtsUs = outPtsUs
                            bufferInfo.set(0, sampleSize, outPtsUs, outFlags)
                            buffer.limit(sampleSize)
                            muxer.writeSampleData(muxAudioTrack, buffer, bufferInfo)
                        }
                        extractor.advance()
                    }

                    nextVideoStartUs = lastWrittenVideoPtsUs + videoStepUs
                    nextAudioStartUs = lastWrittenAudioPtsUs + audioStepUs
                } finally {
                    try {
                        extractor.release()
                    } catch (_: Exception) {
                    }
                }
                onProgress((((partIdx + 1) * 100) / totalParts).coerceIn(1, 100))
            }

            muxer.stop()
            muxerStarted = false
            muxer.release()
            muxer = null

            if (outputFile.exists() && outputFile.length() > 1024L) {
                Result.success(outputFile)
            } else {
                Result.failure(IllegalStateException("Muxed MP4 output empty"))
            }
        } catch (e: Exception) {
            if (outputFile.exists()) outputFile.delete()
            Result.failure(e)
        } finally {
            if (muxer != null) {
                try {
                    if (muxerStarted) muxer.stop()
                } catch (_: Exception) {
                }
                try {
                    muxer.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private suspend fun concatenateSinglePassSuspend(
        context: Context,
        partFiles: List<File>,
        outputFile: File,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.Main) {
        if (partFiles.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No MP4 parts to combine."))
        }
        if (partFiles.size == 1) {
            withContext(Dispatchers.IO) {
                if (outputFile.exists()) outputFile.delete()
                outputFile.parentFile?.mkdirs()
                partFiles.first().copyTo(outputFile, overwrite = true)
            }
            onProgress(100)
            return@withContext Result.success(outputFile)
        }

        suspendCancellableCoroutine { cont ->
            if (outputFile.exists()) outputFile.delete()
            outputFile.parentFile?.mkdirs()

            val mainHandler = Handler(Looper.getMainLooper())
            val progressHolder = ProgressHolder()
            var isFinished = false

            val items = partFiles.map { file ->
                EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(file))).build()
            }
            val sequence = EditedMediaItemSequence.Builder(items).build()
            val composition = Composition.Builder(listOf(sequence)).build()

            val encoderFactory = DefaultEncoderFactory.Builder(context)
                .setRequestedAudioEncoderSettings(
                    AudioEncoderSettings.Builder()
                        .setBitrate(192_000)
                        .build()
                )
                .build()

            val transformer = Transformer.Builder(context)
                .setEncoderFactory(encoderFactory)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (isFinished) return
                        isFinished = true
                        onProgress(100)
                        if (cont.isActive) cont.resume(Result.success(outputFile))
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        if (isFinished) return
                        isFinished = true
                        Log.e(TAG, "Media3 Transformer concatenation error", exportException)
                        if (cont.isActive) {
                            cont.resume(
                                Result.failure(
                                    IllegalStateException(exportException.localizedMessage ?: "Combining MP4 parts failed.")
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
                }
            }

            transformer.start(composition, outputFile.absolutePath)

            mainHandler.post(object : Runnable {
                override fun run() {
                    if (isFinished) return
                    val state = transformer.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress(progressHolder.progress.coerceIn(0, 99))
                    }
                    if (state != Transformer.PROGRESS_STATE_NOT_STARTED && !isFinished) {
                        mainHandler.postDelayed(this, 250L)
                    }
                }
            })
        }
    }

    fun readMediaDurationMs(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun saveMp4ToMovies(
        context: Context,
        sourceFile: File,
        displayName: String
    ): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            if (!sourceFile.exists()) {
                return@withContext Result.failure(IllegalStateException("Rendered MP4 file not found."))
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/HMA Movie Recap")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val destUri = resolver.insert(collection, values)
                    ?: return@withContext Result.failure(IllegalStateException("Unable to create MediaStore video entry."))

                try {
                    val outStream = resolver.openOutputStream(destUri)
                        ?: throw IllegalStateException("Unable to open output stream for Movies.")
                    outStream.use { out ->
                        FileInputStream(sourceFile).use { input ->
                            input.copyTo(out)
                        }
                    }
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(destUri, values, null, null)
                    Result.success(destUri)
                } catch (e: Exception) {
                    try {
                        resolver.delete(destUri, null, null)
                    } catch (_: Exception) {
                    }
                    throw e
                }
            } else {
                val moviesDir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
                val targetDir = File(moviesDir, "HMA Movie Recap").apply { mkdirs() }
                val destFile = File(targetDir, displayName)
                sourceFile.copyTo(destFile, overwrite = true)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", destFile)
                Result.success(uri)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed saving MP4 to Movies", e)
            Result.failure(e)
        }
    }

    suspend fun createShareableSrtUri(
        context: Context,
        fileName: String,
        srtContent: String
    ): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            val dir = File(context.cacheDir, "subtitles").apply { mkdirs() }
            val outFile = File(dir, fileName)
            outFile.writeText(srtContent, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            Result.success(uri)
        } catch (e: Exception) {
            Log.e(TAG, "Failed writing SRT file", e)
            Result.failure(e)
        }
    }

    fun getShareableFileUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
}
