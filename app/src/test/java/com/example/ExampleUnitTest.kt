package com.example

import com.example.data.ai.GeneratedSceneScript
import com.example.data.ai.RecapAiRepository
import com.example.media.VoiceoverManager
import com.example.model.AiUiState
import com.example.model.AppLanguage
import com.example.model.AppTab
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
import com.google.firebase.ai.type.ThinkingLevel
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
    val enLabels = StudioStrings.forLanguage(AppLanguage.EN)
    assertTrue(myLabels.btnAiStep2Recap.contains("မူရင်းစာသား"))
    assertTrue(enLabels.btnAiStep2Recap.contains("Original Text"))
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

    // Video selected -> Step 2 unlocked, Step 3 still locked even if initial placeholder scene has text
    val step2Initial = listOf(ScenePart(id = 1, startSec = 0L, endSec = 20L, burmeseText = "Draft"))
    assertEquals(
      2,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        scenes = step2Initial
      )
    )

    // While Step 2 is running OR failed (even with split clips present), Step 3 MUST stay locked
    val splitWithAudio = listOf(
      ScenePart(
        id = 1,
        startSec = 0L,
        endSec = 20L,
        splitVideoPath = "/tmp/p1.mp4",
        extractedAudioPath = "/tmp/a1.wav"
      )
    )
    assertEquals(
      2,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        aiState = AiUiState.Loading("Splitting..."),
        scenes = splitWithAudio
      )
    )
    assertEquals(
      2,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        aiState = AiUiState.Error("High demand"),
        scenes = splitWithAudio
      )
    )

    // Step 2 fully completed (Success + split clips) -> Step 3 unlocked; extractedAudioPath alone never unlocks Step 4
    assertEquals(
      3,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        aiState = AiUiState.Success("Split Ready", "1 Part", "Done"),
        scenes = splitWithAudio
      )
    )

    // Step 2 completed with extracted originalText (but blank burmeseText) unlocks Step 3 and keeps Step 4 locked
    val step2OriginalOnly = listOf(
      ScenePart(
        id = 1,
        startSec = 0L,
        endSec = 20L,
        originalText = "We need to run now!",
        burmeseText = "",
        splitVideoPath = "/tmp/p1.mp4",
        extractedAudioPath = "/tmp/a1.wav"
      )
    )
    assertEquals(
      3,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        aiState = AiUiState.Success("Split + Original Ready", "1 Part", "Done"),
        scenes = step2OriginalOnly
      )
    )
    assertEquals(
      3,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        aiState = AiUiState.Success("Split + Original Ready", "1 Part", "Done"),
        scenes = step2OriginalOnly,
        audioTranslateState = AudioTranslateUiState.Completed(partsCount = 1, extractedCount = 1)
      )
    )

    // step3ScriptConfirmed with blank script does NOT unlock Step 4
    assertEquals(
      3,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        aiState = AiUiState.Success("Split Ready", "1 Part", "Done"),
        scenes = splitWithAudio,
        step3ScriptConfirmed = true
      )
    )

    // Step 3 Processing or Error keeps Step 4 locked even if scenes contain script text
    val narratedSplitScenes = listOf(
      ScenePart(
        id = 1,
        startSec = 0L,
        endSec = 20L,
        originalText = "Hello",
        burmeseText = "မင်္ဂလာပါ",
        splitVideoPath = "/tmp/p1.mp4"
      )
    )
    assertEquals(
      3,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        aiState = AiUiState.Success("Split Ready", "1 Part", "Done"),
        scenes = narratedSplitScenes,
        step3ScriptConfirmed = true,
        audioTranslateState = AudioTranslateUiState.Processing(40, "Transcribing...")
      )
    )
    assertEquals(
      3,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        aiState = AiUiState.Success("Split Ready", "1 Part", "Done"),
        scenes = narratedSplitScenes,
        step3ScriptConfirmed = true,
        audioTranslateState = AudioTranslateUiState.Error("Timeout")
      )
    )

    // Step 3 completed with non-blank scripts unlocks Step 4
    assertEquals(
      4,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        aiState = AiUiState.Success("Split Ready", "1 Part", "Done"),
        scenes = narratedSplitScenes,
        step3ScriptConfirmed = true,
        audioTranslateState = AudioTranslateUiState.Completed(partsCount = 1, extractedCount = 1)
      )
    )

    // Step 4 Dubbing in progress or Error keeps Step 5 locked even if stale dubbedParts exist
    assertEquals(
      4,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        aiState = AiUiState.Success("Split Ready", "1 Part", "Done"),
        scenes = narratedSplitScenes,
        step3ScriptConfirmed = true,
        audioTranslateState = AudioTranslateUiState.Completed(partsCount = 1, extractedCount = 1),
        hasDubbedParts = true,
        dubbingState = DubbingUiState.Dubbing(50, "Dubbing...")
      )
    )
    assertEquals(
      4,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        aiState = AiUiState.Success("Split Ready", "1 Part", "Done"),
        scenes = narratedSplitScenes,
        step3ScriptConfirmed = true,
        audioTranslateState = AudioTranslateUiState.Completed(partsCount = 1, extractedCount = 1),
        hasDubbedParts = true,
        dubbingState = DubbingUiState.Error("TTS error")
      )
    )

    // Step 4 Completed + hasDubbedParts unlocks Step 5
    assertEquals(
      5,
      StudioViewModel.computeMaxUnlockedStep(
        hasSelectedVideo = true,
        aiState = AiUiState.Success("Split Ready", "1 Part", "Done"),
        scenes = narratedSplitScenes,
        step3ScriptConfirmed = true,
        audioTranslateState = AudioTranslateUiState.Completed(partsCount = 1, extractedCount = 1),
        hasDubbedParts = true,
        dubbingState = DubbingUiState.Completed(partsCount = 1)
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

    // Localized Burmese & English lock and busy messages
    assertTrue(StudioViewModel.stepLockMessage(2, AppLanguage.MY).contains("Step 1"))
    assertTrue(StudioViewModel.stepLockMessage(3, AppLanguage.MY).contains("Step 2"))
    assertTrue(StudioViewModel.stepLockMessage(4, AppLanguage.MY).contains("Step 3"))
    assertTrue(StudioViewModel.stepLockMessage(5, AppLanguage.MY).contains("Step 4"))
    assertTrue(StudioViewModel.stepLockMessage(2, AppLanguage.EN).contains("Step 1"))
    assertTrue(StudioViewModel.stepLockMessage(5, AppLanguage.EN).contains("Step 4"))
    assertTrue(StudioViewModel.activeJobBlockedMessage(AppLanguage.EN).contains("Cancel"))
    assertTrue(StudioViewModel.activeJobBlockedMessage(AppLanguage.MY).contains("Cancel"))
  }

  @Test
  fun backNavigationHandlesTabsSequentialStepsAndActiveJobs() {
    // Non-Studio tab returns to Studio keeping current step
    val historyOutcome = StudioViewModel.computeBackNavigation(
      StudioUiState(activeTab = AppTab.HISTORY, studioStep = 3)
    )
    assertTrue(historyOutcome.consumed)
    assertEquals(AppTab.STUDIO, historyOutcome.nextTab)
    assertEquals(3, historyOutcome.nextStep)
    assertFalse(historyOutcome.blockedByActiveJob)

    // Sequential 5 -> 4 -> 3 -> 2 -> 1 -> exit
    for (step in 5 downTo 2) {
      val outcome = StudioViewModel.computeBackNavigation(
        StudioUiState(activeTab = AppTab.STUDIO, studioStep = step)
      )
      assertTrue(outcome.consumed)
      assertEquals(step - 1, outcome.nextStep)
      assertFalse(outcome.blockedByActiveJob)
    }

    val exitOutcome = StudioViewModel.computeBackNavigation(
      StudioUiState(activeTab = AppTab.STUDIO, studioStep = 1)
    )
    assertFalse(exitOutcome.consumed)

    // Active jobs on any step block back navigation
    val busyStates = listOf(
      StudioUiState(studioStep = 2, aiState = AiUiState.Loading("Splitting")),
      StudioUiState(studioStep = 3, audioTranslateState = AudioTranslateUiState.Processing(20, "Extracting")),
      StudioUiState(studioStep = 3, retranscribingPartId = 2),
      StudioUiState(studioStep = 4, dubbingState = DubbingUiState.Dubbing(50, "Dubbing")),
      StudioUiState(studioStep = 5, renderState = RenderUiState.Rendering(75, "Combining"))
    )
    busyStates.forEach { busy ->
      assertTrue(busy.isActiveJobRunning)
      val outcome = StudioViewModel.computeBackNavigation(busy)
      assertTrue(outcome.consumed)
      assertTrue(outcome.blockedByActiveJob)
      assertEquals(busy.studioStep, outcome.nextStep)
    }
  }

  @Test
  fun geminiModelsUseBoundedThinkingSplitTimeoutsAndSafeFailoverRules() {
    assertEquals("gemini-4-hydrogen", RecapAiRepository.PRIMARY_MODEL)
    assertEquals("gemini-3.5-flash-lite", RecapAiRepository.FALLBACK_MODEL)
    assertEquals(ThinkingLevel.LOW, RecapAiRepository.thinkingLevelForModel(RecapAiRepository.PRIMARY_MODEL))
    assertEquals(ThinkingLevel.MINIMAL, RecapAiRepository.thinkingLevelForModel(RecapAiRepository.FALLBACK_MODEL))
    assertEquals("LOW", RecapAiRepository.thinkingLevelNameForModel("gemini-4-hydrogen"))
    assertEquals("MINIMAL", RecapAiRepository.thinkingLevelNameForModel("gemini-3.5-flash-lite"))
    assertEquals(60_000L, RecapAiRepository.PRIMARY_TIMEOUT_MS + RecapAiRepository.FALLBACK_TIMEOUT_MS)
    assertEquals(2, RecapAiRepository.AUDIO_BATCH_MAX_ITEMS)
    assertEquals(5, RecapAiRepository.TRANSLATION_BATCH_MAX_ITEMS)
    assertEquals(8192, RecapAiRepository.STRUCTURED_MAX_OUTPUT_TOKENS)

    // Batch 2+ partNumber normalization maps re-indexed 1..5 back to 6..10 while keeping valid IDs
    val batch2Ids = setOf(6, 7, 8, 9, 10)
    assertEquals(6, RecapAiRepository.resolveBatchPartNumber(rawPartNum = 1, validBatchPartIds = batch2Ids, positionalPartId = 6))
    assertEquals(9, RecapAiRepository.resolveBatchPartNumber(rawPartNum = 9, validBatchPartIds = batch2Ids, positionalPartId = 9))
    assertEquals(10, RecapAiRepository.resolveBatchPartNumber(rawPartNum = 5, validBatchPartIds = batch2Ids, positionalPartId = 10))

    // Transient overload/rate-limit/timeout/deprecated errors SHOULD trigger failover
    assertTrue(RecapAiRepository.isTransientBusyError(408, "Request timeout"))
    assertTrue(RecapAiRepository.isTransientBusyError(429, "Too many requests"))
    assertTrue(RecapAiRepository.isTransientBusyError(503, "This model is currently experiencing high demand"))
    assertTrue(RecapAiRepository.isTransientBusyError(-1, "RESOURCE_EXHAUSTED"))
    assertTrue(RecapAiRepository.isTransientBusyError(-1, "Read timed out"))
    assertTrue(RecapAiRepository.isTransientBusyError(-1, "Connection reset by peer"))
    assertTrue(RecapAiRepository.isModelUnavailableOrBusyError(404, "Model not found"))
    assertTrue(RecapAiRepository.isModelUnavailableOrBusyError(-1, "no longer available to new users"))

    // Non-transient client/auth/App Check errors MUST NEVER fail over silently
    assertTrue(RecapAiRepository.isNonTransientClientOrAuthError(400, "Invalid thinking level"))
    assertTrue(RecapAiRepository.isNonTransientClientOrAuthError(403, "App Check token is invalid"))
    assertTrue(RecapAiRepository.isNonTransientClientOrAuthError(-1, "HTTP 403 App Check unavailable"))
    assertFalse(RecapAiRepository.isTransientBusyError(400, "Invalid request"))
    assertFalse(RecapAiRepository.isTransientBusyError(403, "App Check failed: unavailable"))
    assertFalse(RecapAiRepository.isModelUnavailableOrBusyError(403, "HTTP 403 App Check error"))
    assertFalse(RecapAiRepository.isModelUnavailableOrBusyError(401, "API key not valid"))
  }

  @Test
  fun step3OriginalTranscriptionPreservesExistingBurmeseNarration() {
    val existing = listOf(
      ScenePart(
        id = 1,
        startSec = 0L,
        endSec = 20L,
        originalText = "Old EN 1",
        burmeseText = "အခန်း ၁ မြန်မာစာသား",
        splitVideoPath = "/tmp/p1.mp4"
      ),
      ScenePart(
        id = 2,
        startSec = 20L,
        endSec = 40L,
        originalText = "",
        burmeseText = "အခန်း ၂ မြန်မာစာသား",
        splitVideoPath = "/tmp/p2.mp4"
      )
    )

    // Batch update updates matched part without wiping either part's Burmese narration
    val afterBatch = StudioViewModel.mergeOriginalTranscriptionPreservingBurmese(
      existingScenes = existing,
      transcribedParts = listOf(
        GeneratedSceneScript(partNumber = 1, originalSummary = "Freeze! Drop the weapon.", burmeseNarration = "")
      ),
      fallbackByIndex = false
    )
    assertEquals("Freeze! Drop the weapon.", afterBatch[0].originalText)
    assertEquals("အခန်း ၁ မြန်မာစာသား", afterBatch[0].burmeseText)
    assertEquals("", afterBatch[1].originalText)
    assertEquals("အခန်း ၂ မြန်မာစာသား", afterBatch[1].burmeseText)

    // Full completion attaches audio paths and keeps existing Burmese text intact
    val afterComplete = StudioViewModel.mergeOriginalTranscriptionPreservingBurmese(
      existingScenes = afterBatch,
      transcribedParts = listOf(
        GeneratedSceneScript(partNumber = 1, originalSummary = "Freeze! Drop the weapon.", burmeseNarration = ""),
        GeneratedSceneScript(partNumber = 2, originalSummary = "Nobody moves!", burmeseNarration = "")
      ),
      extractedAudioPathsByIndex = mapOf(0 to "/tmp/a1.wav", 1 to "/tmp/a2.wav"),
      fallbackByIndex = true
    )
    assertEquals("Freeze! Drop the weapon.", afterComplete[0].originalText)
    assertEquals("အခန်း ၁ မြန်မာစာသား", afterComplete[0].burmeseText)
    assertEquals("/tmp/a1.wav", afterComplete[0].extractedAudioPath)
    assertEquals("Nobody moves!", afterComplete[1].originalText)
    assertEquals("အခန်း ၂ မြန်မာစာသား", afterComplete[1].burmeseText)
    assertEquals("/tmp/a2.wav", afterComplete[1].extractedAudioPath)
  }

  @Test
  fun step3BurmeseTranslationReplacesOriginalTextAndUpdatesStrings() {
    val step2Scenes = listOf(
      ScenePart(
        id = 1,
        startSec = 0L,
        endSec = 20L,
        originalText = "We need to get out before dawn.",
        burmeseText = "",
        splitVideoPath = "/tmp/p1.mp4",
        extractedAudioPath = "/tmp/a1.wav"
      ),
      ScenePart(
        id = 2,
        startSec = 20L,
        endSec = 40L,
        originalText = "Lock the back door immediately.",
        burmeseText = "",
        splitVideoPath = "/tmp/p2.mp4",
        extractedAudioPath = "/tmp/a2.wav"
      )
    )

    // Partial batch preserves unconverted Part 2's originalText while converting Part 1 to Burmese and clearing Part 1's originalText
    val afterPartialBatch = StudioViewModel.mergeBurmeseTranslationReplacingOriginal(
      existingScenes = step2Scenes,
      translatedParts = listOf(
        GeneratedSceneScript(
          partNumber = 1,
          originalSummary = "",
          burmeseNarration = "မိုးမလင်းခင် ငါတို့ ဒီနေရာက ထွက်သွားဖို့ လိုပြီ။"
        )
      ),
      fallbackByIndex = false
    )
    assertEquals("", afterPartialBatch[0].originalText)
    assertEquals("မိုးမလင်းခင် ငါတို့ ဒီနေရာက ထွက်သွားဖို့ လိုပြီ။", afterPartialBatch[0].burmeseText)
    assertEquals("Lock the back door immediately.", afterPartialBatch[1].originalText)
    assertEquals("", afterPartialBatch[1].burmeseText)

    // Completing Part 2 replaces its originalText with burmeseText while preserving media paths
    val afterAllConverted = StudioViewModel.mergeBurmeseTranslationReplacingOriginal(
      existingScenes = afterPartialBatch,
      translatedParts = listOf(
        GeneratedSceneScript(
          partNumber = 2,
          originalSummary = "",
          burmeseNarration = "နောက်တံခါးကို ချက်ချင်း သော့ခတ်လိုက်ပါ။"
        )
      ),
      fallbackByIndex = false
    )
    assertEquals("", afterAllConverted[0].originalText)
    assertEquals("", afterAllConverted[1].originalText)
    assertEquals("နောက်တံခါးကို ချက်ချင်း သော့ခတ်လိုက်ပါ။", afterAllConverted[1].burmeseText)
    assertEquals("/tmp/p2.mp4", afterAllConverted[1].splitVideoPath)
    assertEquals("/tmp/a2.wav", afterAllConverted[1].extractedAudioPath)

    val myLabels = StudioStrings.forLanguage(AppLanguage.MY)
    assertTrue(myLabels.sec3Title.contains("မြန်မာ"))
    assertTrue(myLabels.btnExtractTranslate.contains("မြန်မာအသံစာသား"))
  }

  @Test
  fun wsolaTimeCompressionAt48kHzProducesExactSmoothNonBuzzingWaveform() {
    val sampleRate = 48_000
    // Simulate a 2.4-second 160 Hz harmonic voiced speech tone at 48 kHz
    val inputLen = (sampleRate * 2.4).toInt()
    val input = FloatArray(inputLen) { i ->
      val phase = 2.0 * PI * 160.0 * i / sampleRate
      (0.45 * sin(phase) + 0.15 * sin(2.0 * phase)).toFloat()
    }

    // Single-pass ratio (~1.26x) and two-stage ratio (>1.42x)
    val targets = listOf((sampleRate * 1.9).toInt(), (sampleRate * 1.4).toInt())
    for (targetLen in targets) {
      val fitted = VoiceoverManager.fitNarrationDurationWsola(
        input = input,
        targetLength = targetLen,
        sampleRate = sampleRate
      )
      assertEquals(targetLen, fitted.size)

      var sumSq = 0.0
      var maxAbs = 0f
      var maxStepDiff = 0f
      val margin = (sampleRate * 0.05).toInt()
      for (i in margin until (fitted.size - margin)) {
        val v = fitted[i]
        assertFalse("Sample must be finite", v.isNaN() || v.isInfinite())
        val a = kotlin.math.abs(v)
        if (a > maxAbs) maxAbs = a
        sumSq += v * v
        val diff = kotlin.math.abs(v - fitted[i - 1])
        if (diff > maxStepDiff) maxStepDiff = diff
      }
      val rms = kotlin.math.sqrt(sumSq / (fitted.size - 2 * margin))
      assertTrue("Fitted RMS ($rms) should preserve voice energy without dropouts", rms > 0.25)
      assertTrue("Fitted peak ($maxAbs) must stay below clipping", maxAbs <= 0.85f)
      assertTrue(
        "Sample-to-sample step ($maxStepDiff) must remain smooth without OLA boundary clicks",
        maxStepDiff < 0.06f
      )
    }
  }

  @Test
  fun step4PartSyncPlanMatchesVoiceWithinBoundsAndRespectsManualOverride() {
    // 25s Burmese speech on 20s clip -> slows video cleanly (~0.79x -> ~25.18s)
    val slowPlan = VoiceoverManager.computePartSyncPlan(
      sourceVideoDurationMs = 20_000L,
      narrationDurationMs = 25_000L,
      autoSyncEnabled = true,
      manualSpeedOverride = null
    )
    assertTrue(slowPlan.isAutoSynced)
    assertTrue("Expected ~0.79x, got ${slowPlan.speedFactor}", slowPlan.speedFactor in 0.78f..0.81f)
    assertTrue("Output duration ${slowPlan.outputDurationMs} should match voice+margin", slowPlan.outputDurationMs in 24_900L..25_400L)

    // 13s Burmese speech on 20s clip -> speeds up video cleanly (~1.52x -> ~13.18s)
    val fastPlan = VoiceoverManager.computePartSyncPlan(
      sourceVideoDurationMs = 20_000L,
      narrationDurationMs = 13_000L,
      autoSyncEnabled = true,
      manualSpeedOverride = null
    )
    assertTrue(fastPlan.isAutoSynced)
    assertTrue("Expected ~1.52x, got ${fastPlan.speedFactor}", fastPlan.speedFactor in 1.49f..1.54f)
    assertTrue("Output duration ${fastPlan.outputDurationMs} should match short voice", fastPlan.outputDurationMs in 13_000L..13_400L)

    // Extreme narration durations clamp strictly to 0.65x..1.60x
    val minClamped = VoiceoverManager.computePartSyncPlan(20_000L, 45_000L, autoSyncEnabled = true, manualSpeedOverride = null)
    assertEquals(0.65f, minClamped.speedFactor, 0.001f)
    assertEquals(30_769L, minClamped.outputDurationMs)

    val maxClamped = VoiceoverManager.computePartSyncPlan(20_000L, 8_000L, autoSyncEnabled = true, manualSpeedOverride = null)
    assertEquals(1.60f, maxClamped.speedFactor, 0.001f)
    assertEquals(12_500L, maxClamped.outputDurationMs)

    // Manual override supersedes Auto Sync and clamps to 0.65x..1.60x
    val manualPlan = VoiceoverManager.computePartSyncPlan(20_000L, 25_000L, autoSyncEnabled = true, manualSpeedOverride = 1.25f)
    assertFalse(manualPlan.isAutoSynced)
    assertEquals(1.25f, manualPlan.speedFactor, 0.001f)
    assertEquals(16_000L, manualPlan.outputDurationMs)

    // Disabled auto-sync with no manual override returns 1.0x
    val disabledPlan = VoiceoverManager.computePartSyncPlan(20_000L, 25_000L, autoSyncEnabled = false, manualSpeedOverride = null)
    assertFalse(disabledPlan.isAutoSynced)
    assertEquals(1.0f, disabledPlan.speedFactor, 0.001f)
    assertEquals(20_000L, disabledPlan.outputDurationMs)

    // Single-part redub blocks back navigation / concurrent jobs
    assertTrue(StudioViewModel.isActiveJobRunning(redubbingPartId = 2))
  }

  @Test
  fun wsolaBgmTimeScalingStretchesAndCompressesCleanlyAt48kHz() {
    val sampleRate = 48_000
    val inputLen = (sampleRate * 1.5).toInt()
    val input = FloatArray(inputLen) { i ->
      (0.35 * sin(2.0 * PI * 220.0 * i / sampleRate)).toFloat()
    }

    // Stretch to 1.54x (0.65x video) and compress to 0.625x (1.60x video)
    val targets = listOf((inputLen * 1.54).toInt(), (inputLen * 0.625).toInt())
    for (targetLen in targets) {
      val scaled = VoiceoverManager.fitAudioDurationWsola(input, targetLen, sampleRate)
      assertEquals(targetLen, scaled.size)

      var sumSq = 0.0
      var maxAbs = 0f
      val margin = (sampleRate * 0.05).toInt()
      for (i in margin until (scaled.size - margin)) {
        val v = scaled[i]
        assertFalse(v.isNaN() || v.isInfinite())
        val a = kotlin.math.abs(v)
        if (a > maxAbs) maxAbs = a
        sumSq += v * v
      }
      val rms = kotlin.math.sqrt(sumSq / (scaled.size - 2 * margin))
      assertTrue("Scaled BGM RMS ($rms) should preserve energy", rms > 0.18)
      assertTrue("Scaled BGM peak ($maxAbs) must stay below 0.8", maxAbs <= 0.8f)
    }
  }

  @Test
  fun step4GeminiTtsTimeoutFailoverHandlesSocketTimeoutAndAuthErrorsCorrectly() {
    assertTrue(VoiceoverManager.TTS_REST_ENVELOPE_TIMEOUT_MS >= 120_000L)
    assertTrue(VoiceoverManager.isTransientTtsBusyError(408, "Request timeout"))
    assertTrue(VoiceoverManager.isTransientTtsBusyError(-1, "Read timed out"))
    assertTrue(VoiceoverManager.isTransientTtsBusyError(-1, "Connection reset by peer"))
    assertTrue(VoiceoverManager.isTtsModelUnavailableOrBusyError(404, "Model not found"))
    assertFalse(VoiceoverManager.isTransientTtsBusyError(401, "API key not valid"))
    assertFalse(VoiceoverManager.isTtsModelUnavailableOrBusyError(403, "App Check error"))
  }

  @Test
  fun aboutApkInstallGuideLabelsProvideBilingualSteps() {
    val en = StudioStrings.forLanguage(AppLanguage.EN)
    val my = StudioStrings.forLanguage(AppLanguage.MY)
    assertTrue(en.aboutApkInstallGuideSummary.contains("NO APK password"))
    assertTrue(my.aboutApkInstallGuideSummary.contains("စကားဝှက်"))
    assertEquals(4, en.aboutApkInstallSteps.size)
    assertEquals(4, my.aboutApkInstallSteps.size)
    assertTrue(en.aboutApkInstallSteps.all { it.first.isNotBlank() && it.second.isNotBlank() })
    assertTrue(my.aboutApkInstallSteps.all { it.first.isNotBlank() && it.second.isNotBlank() })
  }
}
