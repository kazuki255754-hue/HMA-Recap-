package com.example

import com.example.media.VoiceoverManager
import com.example.model.AiUiState
import com.example.model.AppLanguage
import com.example.model.AudioTranslateUiState
import com.example.model.DubbingUiState
import com.example.model.RenderUiState
import com.example.model.ScenePart
import com.example.model.SourceAudioLanguage
import com.example.model.StudioStrings
import com.example.model.StudioVoiceCatalog
import com.example.model.VoiceGender
import com.example.ui.viewmodel.StudioUiState
import com.example.ui.viewmodel.StudioViewModel
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun step3CopyAndPastePreserveOriginalTextOneToOne() {
    val scenes = listOf(
      ScenePart(id = 1, startSec = 0L, endSec = 20L, originalText = "We need to leave now."),
      ScenePart(id = 2, startSec = 20L, endSec = 40L, originalText = "Wait behind the door.")
    )
    val copied = StudioViewModel.buildTranslationPromptPayload(scenes, SourceAudioLanguage.EN)
    assertTrue(copied.contains("[Part 1 • 00:00 - 00:20]"))
    assertTrue(copied.contains("We need to leave now."))

    val pasted = """
      [Part 1 • 00:00 - 00:20]
      ငါတို့ အခု ထွက်သွားဖို့ လိုပြီ။

      Part 2: တံခါးနောက်မှာ စောင့်နေပါ။
    """.trimIndent()
    val (updated, count) = StudioViewModel.parseBulkTranslationPayload(pasted, scenes)
    assertEquals(2, count)
    assertEquals("", updated[0].originalText)
    assertEquals("", updated[1].originalText)
    assertEquals("ငါတို့ အခု ထွက်သွားဖို့ လိုပြီ။", updated[0].burmeseText)
    assertEquals("တံခါးနောက်မှာ စောင့်နေပါ။", updated[1].burmeseText)

    val myLabels = StudioStrings.forLanguage(AppLanguage.MY)
    assertTrue(myLabels.btnExtractTranslate.contains("မူရင်းစာသား"))
  }

  @Test
  fun voiceCatalogDefaultsToDeepMaleAndHasExpandedMaleVoices() {
    val defaultVoice = StudioVoiceCatalog.first()
    assertEquals(VoiceGender.MALE, defaultVoice.gender)
    assertEquals("Charon", defaultVoice.id)
    val males = StudioVoiceCatalog.filter { it.gender == VoiceGender.MALE }
    val females = StudioVoiceCatalog.filter { it.gender == VoiceGender.FEMALE }
    assertEquals(6, males.size)
    assertEquals(3, females.size)
    assertEquals(9, StudioVoiceCatalog.map { it.id }.distinct().size)
    assertTrue(males.maxOf { it.fallbackPitch } <= 0.78f)
    assertTrue(females.minOf { it.fallbackPitch } >= 1.05f)
  }

  @Test
  fun maleFormantPitchShifterLowersFrequencyWhilePreservingDuration() {
    val sampleRate = 24000
    val durationSamples = sampleRate // 1.0s
    val femaleF0 = 240.0
    val input = FloatArray(durationSamples) { i ->
      (0.5 * sin(2.0 * PI * femaleF0 * i / sampleRate)).toFloat()
    }

    val shifted = VoiceoverManager.shiftPitchAndFormantsMono(
      input = input,
      sampleRate = sampleRate,
      shiftFactor = 0.68f
    )
    assertEquals("Output duration must match input duration", durationSamples, shifted.size)

    // Measure positive-going zero crossings inside steady middle window (0.15s..0.85s)
    fun estimateFreqHz(samples: FloatArray): Double {
      val start = (sampleRate * 0.15).toInt()
      val end = (sampleRate * 0.85).toInt()
      var crossings = 0
      for (i in (start + 1) until end) {
        if (samples[i - 1] <= 0f && samples[i] > 0f) crossings++
      }
      return crossings / ((end - start).toDouble() / sampleRate)
    }

    val inFreq = estimateFreqHz(input)
    val outFreq = estimateFreqHz(shifted)
    assertTrue("Input should be ~240Hz ($inFreq)", inFreq in 230.0..250.0)
    assertTrue(
      "Male-shifted frequency ($outFreq Hz) should drop significantly into adult male baritone range (<185Hz)",
      outFreq in 140.0..185.0
    )
  }

  @Test
  fun studioStepperUnlocksSequentiallyAndProvidesLockMessages() {
    // No video selected -> locked at Step 1
    assertEquals(1, StudioViewModel.computeMaxUnlockedStep(StudioUiState()))

    // Video selected -> Step 2 unlocked, Step 3 still locked even if initial placeholder scene has burmeseText
    val step2Initial = listOf(ScenePart(id = 1, startSec = 0L, endSec = 20L, burmeseText = "Draft"))
    assertEquals(
      2,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        scenes = step2Initial
      )
    )

    // While Step 2 is still running, Step 3 stays locked
    assertEquals(
      2,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        aiState = AiUiState.Loading("Splitting..."),
        scenes = listOf(ScenePart(id = 1, startSec = 0L, endSec = 20L, splitVideoPath = "/tmp/p1.mp4"))
      )
    )

    // Step 2 completed (split video path or AI Success) -> Step 3 unlocked, Step 4 locked until confirmed
    val splitScenes = listOf(ScenePart(id = 1, startSec = 0L, endSec = 20L, splitVideoPath = "/tmp/p1.mp4"))
    assertEquals(
      3,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        aiState = AiUiState.Success("Split Ready", "1 Part", "Done"),
        scenes = splitScenes
      )
    )

    // Step 3 confirmed via transcription / copy / paste / edit -> Step 4 unlocked
    assertEquals(
      4,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        aiState = AiUiState.Success("Split Ready", "1 Part", "Done"),
        scenes = splitScenes,
        step3ScriptConfirmed = true
      )
    )
    assertEquals(
      4,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        scenes = splitScenes,
        audioTranslateState = AudioTranslateUiState.Completed(partsCount = 1, extractedCount = 1)
      )
    )

    // Step 4 completed (dubbedParts / Completed / Rendering) -> Step 5 unlocked
    assertEquals(
      5,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        scenes = splitScenes,
        step3ScriptConfirmed = true,
        hasDubbedParts = true,
        dubbingState = DubbingUiState.Completed(partsCount = 1)
      )
    )
    assertEquals(
      5,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        scenes = splitScenes,
        step3ScriptConfirmed = true,
        renderState = RenderUiState.Rendering(progressPercent = 40, statusText = "Combining...")
      )
    )

    // Removing video resets lock back to Step 1
    assertEquals(
      1,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = false,
        aiState = AiUiState.Success("Split Ready", "1 Part", "Done"),
        step3ScriptConfirmed = true,
        hasDubbedParts = true
      )
    )

    // Localized Burmese & English lock messages
    assertTrue(StudioViewModel.stepLockMessage(2, AppLanguage.MY).contains("Step 1"))
    assertTrue(StudioViewModel.stepLockMessage(3, AppLanguage.MY).contains("Step 2"))
    assertTrue(StudioViewModel.stepLockMessage(4, AppLanguage.MY).contains("Step 3"))
    assertTrue(StudioViewModel.stepLockMessage(5, AppLanguage.MY).contains("Step 4"))
    assertTrue(StudioViewModel.stepLockMessage(2, AppLanguage.EN).contains("Step 1"))
    assertTrue(StudioViewModel.stepLockMessage(5, AppLanguage.EN).contains("Step 4"))
  }
}
