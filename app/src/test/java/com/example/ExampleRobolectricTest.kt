package com.example

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import com.example.media.PreparedSegmentAudio
import com.example.media.SegmentAudioPrepService
import com.example.media.SilenceDetectionAudioProcessor
import com.example.media.VideoStudioEngine
import com.example.media.splitRangesInto20sChunks
import com.example.model.AppLanguage
import com.example.model.RenderedMp4Part
import com.example.model.ScenePart
import com.example.model.SourceAudioLanguage
import com.example.model.StudioStrings
import com.example.model.StudioVoiceCatalog
import com.example.model.TimeRangeMs
import com.example.model.VoiceGender
import com.example.ui.viewmodel.StudioViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("HMA Recap", appName)
  }

  @Test
  fun `step3 strings and srt generation work cleanly`() {
    val myLabels = StudioStrings.forLanguage(AppLanguage.MY)
    assertTrue(myLabels.btnExtractTranslate.contains("မူရင်းစာသား"))
    val srt = VideoStudioEngine.buildSrtContent(
      listOf(
        ScenePart(id = 1, startSec = 0L, endSec = 20L, originalText = "Hello", burmeseText = "မင်္ဂလာပါ")
      )
    )
    assertTrue(srt.contains("00:00:00,000 --> 00:00:20,000"))
    assertTrue(srt.contains("မင်္ဂလာပါ"))
  }

  @androidx.annotation.OptIn(UnstableApi::class)
  @Test
  fun `media3 silence processor detects 3s plus silence and splits active video into 20s chunks`() {
    val sampleRate = 8000
    val processor = SilenceDetectionAudioProcessor(
      totalDurationMs = 30_000L,
      bucketMs = 250L
    )
    val format = AudioProcessor.AudioFormat(sampleRate, 1, C.ENCODING_PCM_16BIT)
    processor.configure(format)
    processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

    // 12 seconds of loud PCM audio (0..12s)
    val loudBuf = buildPcm16Buffer(sampleRate * 12, amplitude = 8000.toShort())
    processor.queueInput(loudBuf)

    // 4 seconds of silence (12..16s, >= 3s silence threshold)
    val silentBuf = buildPcm16Buffer(sampleRate * 4, amplitude = 0)
    processor.queueInput(silentBuf)

    // 14 seconds of loud PCM audio (16..30s)
    val loudTailBuf = buildPcm16Buffer(sampleRate * 14, amplitude = 8000.toShort())
    processor.queueInput(loudTailBuf)

    val plan = processor.buildSilenceCutPlan(minSilenceMs = 3000L, chunkMs = 20_000L)
    assertTrue("Should detect at least one 3s+ silent gap", plan.removedSilenceCount >= 1)
    assertTrue("Should cut at least 3s of silence", plan.removedSilenceSec >= 3L)
    assertEquals("26s active video splits into 2 chunks (20s + 6s)", 2, plan.partChunks.size)
    assertEquals(20_000L, plan.partChunks[0].sumOf { it.durationMs })
    assertTrue(plan.partChunks[1].sumOf { it.durationMs } <= 20_000L)
  }

  @Test
  fun `splitRangesInto20sChunks caps each segment duration at 20s`() {
    val chunks = splitRangesInto20sChunks(
      ranges = listOf(
        TimeRangeMs(0L, 12_000L),
        TimeRangeMs(16_000L, 46_000L)
      ),
      chunkMs = 20_000L
    )
    assertEquals(3, chunks.size)
    assertEquals(20_000L, chunks[0].sumOf { it.durationMs })
    assertEquals(20_000L, chunks[1].sumOf { it.durationMs })
    assertEquals(2_000L, chunks[2].sumOf { it.durationMs })
  }

  @Test
  fun `segmentAudioPrepService batches clips respecting item count and inline byte limits`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val tempWav = File(context.cacheDir, "dummy_batch_test.wav").apply {
      writeBytes(ByteArray(128))
    }
    try {
      val scenes = (1..7).map { i ->
        ScenePart(id = i, startSec = (i - 1) * 20L, endSec = i * 20L)
      }
      // 4 MB per clip -> maxBatchAudioBytes = 10 MB caps each batch to 2 items
      val preparedBySize = scenes.indices.associateWith { idx ->
        PreparedSegmentAudio(
          partIndex = idx,
          partId = idx + 1,
          wavFile = tempWav,
          durationMs = 20_000L,
          fileSizeBytes = 4L * 1024L * 1024L,
          rmsEnergy = 0.08,
          hasSpeechSignal = true
        )
      }
      val byteLimitedBatches = SegmentAudioPrepService.buildGeminiTranslationBatches(
        scenes = scenes,
        preparedByPartIndex = preparedBySize,
        maxItemsPerBatch = 5,
        maxBatchAudioBytes = 10L * 1024L * 1024L
      )
      assertEquals(4, byteLimitedBatches.size)
      assertEquals(2, byteLimitedBatches[0].size)
      assertEquals(1, byteLimitedBatches.last().size)

      // Small clips (640 KB each) -> capped by maxItemsPerBatch = 5
      val preparedSmall = scenes.indices.associateWith { idx ->
        PreparedSegmentAudio(
          partIndex = idx,
          partId = idx + 1,
          wavFile = tempWav,
          durationMs = 20_000L,
          fileSizeBytes = 640L * 1024L,
          rmsEnergy = 0.08,
          hasSpeechSignal = true
        )
      }
      val countLimitedBatches = SegmentAudioPrepService.buildGeminiTranslationBatches(
        scenes = scenes,
        preparedByPartIndex = preparedSmall,
        maxItemsPerBatch = 5,
        maxBatchAudioBytes = 10L * 1024L * 1024L
      )
      assertEquals(2, countLimitedBatches.size)
      assertEquals(5, countLimitedBatches[0].size)
      assertEquals(2, countLimitedBatches[1].size)
    } finally {
      tempWav.delete()
    }
  }

  @Test
  fun `segmentAudioPrepService detects silence and safely boosts quiet speech wav for Gemini and dubbing`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val silentWav = File(context.cacheDir, "test_silent_16k.wav")
    val quietSpeechWav = File(context.cacheDir, "test_quiet_speech_16k.wav")
    try {
      // 1 second of near-silent 16kHz mono PCM (amplitude 50 -> rms ~ 0.0015)
      writeTestWav16kMono(silentWav, sampleCount = 16_000, amplitude = 50.toShort())
      val silentStats = SegmentAudioPrepService.analyzeAndConditionWavForAiAndDubbing(silentWav)
      assertEquals(1000L, silentStats.durationMs)
      assertFalse("Near-silent audio should not be flagged as speech", silentStats.hasSpeechSignal)

      // 2 seconds of quiet speech 16kHz mono PCM (amplitude 900 -> rms ~ 0.027)
      writeTestWav16kMono(quietSpeechWav, sampleCount = 32_000, amplitude = 900.toShort())
      val boostedStats = SegmentAudioPrepService.analyzeAndConditionWavForAiAndDubbing(quietSpeechWav)
      assertEquals(2000L, boostedStats.durationMs)
      assertTrue("Quiet speech should be detected", boostedStats.hasSpeechSignal)
      assertTrue("Quiet speech RMS should be gently boosted above 0.055", boostedStats.rmsEnergy > 0.055)

      val bytes = quietSpeechWav.readBytes()
      assertEquals("RIFF", String(bytes, 0, 4))
      assertEquals("WAVE", String(bytes, 8, 4))
      val samples = ByteBuffer.wrap(bytes, 44, bytes.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
      var maxPeak = 0
      for (i in 0 until samples.remaining()) {
        val v = abs(samples.get(i).toInt())
        if (v > maxPeak) maxPeak = v
      }
      assertTrue("Boosted peak should exceed original 900 amplitude", maxPeak > 900)
      assertTrue("Boosted peak must stay safely below clipping headroom (<= 28000)", maxPeak <= 28000)
    } finally {
      silentWav.delete()
      quietSpeechWav.delete()
    }
  }

  @Test
  fun `buildTranslationPromptPayload and parseBulkTranslationPayload sync parts 1-to-1`() {
    val scenes = listOf(
      ScenePart(id = 1, startSec = 0L, endSec = 20L, originalText = "They arrive at the gate."),
      ScenePart(id = 2, startSec = 20L, endSec = 40L, originalText = "The storm begins suddenly.")
    )
    val prompt = StudioViewModel.buildTranslationPromptPayload(scenes, SourceAudioLanguage.EN)
    assertTrue(prompt.contains("[INSTRUCTION FOR AI TRANSLATOR"))
    assertTrue(prompt.contains("(English)"))
    assertTrue(prompt.contains("[Part 1 • 00:00 - 00:20]"))
    assertTrue(prompt.contains("[Part 2 • 00:20 - 00:40]"))

    val pasted = """
      **[Part 1 • 00:00 - 00:20]**
      သူတို့ ဂိတ်တံခါးဆီ ရောက်လာကြတယ်။

      [Part 2 • 00:20 - 00:40]:
      မုန်တိုင်းက ရုတ်တရက် စတင်လာခဲ့တယ်။
    """.trimIndent()
    val (updated, matchedCount) = StudioViewModel.parseBulkTranslationPayload(pasted, scenes)
    assertEquals(2, matchedCount)
    assertEquals("", updated[0].originalText)
    assertEquals("", updated[1].originalText)
    assertEquals("သူတို့ ဂိတ်တံခါးဆီ ရောက်လာကြတယ်။", updated[0].burmeseText)
    assertEquals("မုန်တိုင်းက ရုတ်တရက် စတင်လာခဲ့တယ်။", updated[1].burmeseText)

    val unbracketed = """
      Part 1: ဂိတ်တံခါးဆီ ရောက်လာတယ်။
      Part 2: မုန်တိုင်း စတင်လာတယ်။
    """.trimIndent()
    val (updated2, matched2) = StudioViewModel.parseBulkTranslationPayload(unbracketed, scenes)
    assertEquals(2, matched2)
    assertEquals("", updated2[0].originalText)
    assertEquals("", updated2[1].originalText)
    assertEquals("ဂိတ်တံခါးဆီ ရောက်လာတယ်။", updated2[0].burmeseText)
    assertEquals("မုန်တိုင်း စတင်လာတယ်။", updated2[1].burmeseText)
  }

  @Test
  fun `voice catalog keeps distinct Gemini voice IDs and separated male vs female fallback pitches`() {
    val males = StudioVoiceCatalog.filter { it.gender == VoiceGender.MALE }
    val females = StudioVoiceCatalog.filter { it.gender == VoiceGender.FEMALE }
    assertEquals(6, males.size)
    assertEquals(3, females.size)
    assertEquals(9, StudioVoiceCatalog.map { it.id }.distinct().size)
    val maxMaleFallbackPitch = males.maxOf { it.fallbackPitch }
    val minFemaleFallbackPitch = females.minOf { it.fallbackPitch }
    assertTrue(
      "Male fallback pitch ($maxMaleFallbackPitch) should be noticeably lower than female ($minFemaleFallbackPitch)",
      maxMaleFallbackPitch <= 0.78f && minFemaleFallbackPitch >= 1.05f
    )
  }

  @Test
  fun `filterUnfinishedDubScenes keeps valid finished parts and queues missing or speed-changed parts`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val p1File = File(context.cacheDir, "resume_test_p1.mp4").apply { writeBytes(ByteArray(32)) }
    val p2File = File(context.cacheDir, "resume_test_p2.mp4").apply { writeBytes(ByteArray(32)) }
    try {
      val scenes = listOf(
        ScenePart(id = 1, startSec = 0L, endSec = 20L, burmeseText = "Part 1"),
        ScenePart(id = 2, startSec = 20L, endSec = 40L, burmeseText = "Part 2", manualVideoSpeed = 1.35f),
        ScenePart(id = 3, startSec = 40L, endSec = 60L, burmeseText = "Part 3")
      )
      val existing = listOf(
        RenderedMp4Part(
          partNumber = 1,
          durationSec = 20L,
          timeRangeLabel = "00:00-00:20",
          narrationText = "Part 1",
          outputUri = Uri.fromFile(p1File),
          filePath = p1File.absolutePath,
          fileName = p1File.name,
          fileSizeMb = "1.20 MB",
          videoSpeed = 1.0f,
          usedGeminiTts = true
        ),
        RenderedMp4Part(
          partNumber = 2,
          durationSec = 20L,
          timeRangeLabel = "00:20-00:40",
          narrationText = "Part 2",
          outputUri = Uri.fromFile(p2File),
          filePath = p2File.absolutePath,
          fileName = p2File.name,
          fileSizeMb = "1.10 MB",
          videoSpeed = 1.0f,
          usedGeminiTts = true
        )
      )
      val (kept, pending) = StudioViewModel.filterUnfinishedDubScenes(scenes, existing)
      assertEquals(listOf(1), kept.map { it.partNumber })
      assertEquals(listOf(2, 3), pending.map { it.id })
    } finally {
      p1File.delete()
      p2File.delete()
    }
  }

  private fun writeTestWav16kMono(file: File, sampleCount: Int, amplitude: Short) {
    val pcmBytes = sampleCount * 2
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
      put("RIFF".toByteArray())
      putInt(36 + pcmBytes)
      put("WAVE".toByteArray())
      put("fmt ".toByteArray())
      putInt(16)
      putShort(1)
      putShort(1)
      putInt(16000)
      putInt(32000)
      putShort(2)
      putShort(16)
      put("data".toByteArray())
      putInt(pcmBytes)
    }.array()
    val pcmBuf = ByteBuffer.allocate(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
    for (i in 0 until sampleCount) {
      val v = if (i % 2 == 0) amplitude else (-amplitude).toShort()
      pcmBuf.putShort(v)
    }
    FileOutputStream(file).use { out ->
      out.write(header)
      out.write(pcmBuf.array())
    }
  }

  private fun buildPcm16Buffer(sampleCount: Int, amplitude: Short): ByteBuffer {
    val buf = ByteBuffer.allocateDirect(sampleCount * 2).order(ByteOrder.LITTLE_ENDIAN)
    for (i in 0 until sampleCount) {
      val value = if (amplitude == 0.toShort()) 0 else if (i % 2 == 0) amplitude else (-amplitude).toShort()
      buf.putShort(value)
    }
    buf.flip()
    return buf
  }
}
