package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.example.data.ai.RecapAiRepository
import com.example.data.local.AppDatabase
import com.example.data.local.ExportHistoryEntity
import com.example.data.local.ExportHistoryRepository
import com.example.data.local.MovieSegmentEntity
import com.example.data.local.MovieSegmentRepository
import com.example.data.local.SegmentDashboardSummary
import com.example.data.local.SegmentProcessingStatus
import com.example.data.local.UserPreferencesRepository
import com.example.media.Media3TransformerPipeline
import com.example.media.SegmentAudioPrepService
import com.example.media.VideoStudioEngine
import com.example.media.VoiceoverManager
import com.example.model.AiUiState
import com.example.model.AppLanguage
import com.example.model.AppTab
import com.example.model.AspectPreset
import com.example.model.AudioMixSettings
import com.example.model.AudioTranslateUiState
import com.example.model.BlurMaskConfig
import com.example.model.BlurMaskStyle
import com.example.model.DubbingUiState
import com.example.model.MAX_VIDEO_SPEED
import com.example.model.MIN_VIDEO_SPEED
import com.example.model.RenderUiState
import com.example.model.RenderedMp4Part
import com.example.model.ScenePart
import com.example.model.ScreenFitMode
import com.example.model.SourceAudioLanguage
import com.example.model.StudioVoiceCatalog
import com.example.model.TimeRangeMs
import com.example.model.VoiceGender
import com.example.model.VoicePersona
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "StudioViewModel"
private const val DEFAULT_SCENE_CHUNK_SEC = 20

data class StudioUiState(
    val activeTab: AppTab = AppTab.STUDIO,
    val studioStep: Int = 1,
    val language: AppLanguage = AppLanguage.EN,
    val selectedVideoUri: Uri? = null,
    val videoName: String = "Untitled_Movie_Recap.mp4",
    val videoDurationSec: Long = 20L,
    val videoWidth: Int = 1080,
    val videoHeight: Int = 1920,
    val currentPlaybackMs: Long = 0L,
    val totalPlaybackMs: Long = 0L,
    val isPlaying: Boolean = false,
    val aspectPreset: AspectPreset = AspectPreset.RATIO_9_16,
    val screenFitMode: ScreenFitMode = ScreenFitMode.FIT,
    val blurConfig: BlurMaskConfig = BlurMaskConfig(),
    val selectedVoice: VoicePersona = StudioVoiceCatalog.first(),
    val voiceRate: Float = 1.05f,
    val audioMixSettings: AudioMixSettings = AudioMixSettings(),
    val isAudioPreviewLoading: Boolean = false,
    val scenes: List<ScenePart> = listOf(
        ScenePart(
            id = 1,
            startSec = 0L,
            endSec = 20L
        )
    ),
    val aiState: AiUiState = AiUiState.Idle,
    val activeSplitPreviewPartId: Int? = null,
    val splitPreviewPositionMs: Long = 0L,
    val splitPreviewDurationMs: Long = 0L,
    val sourceAudioLanguage: SourceAudioLanguage = SourceAudioLanguage.AUTO,
    val parallelWorkers: Int = 3,
    val copyPromptSynced: Boolean = false,
    val pasteTranslationSynced: Boolean = false,
    val step3ScriptConfirmed: Boolean = false,
    val retranscribingPartId: Int? = null,
    val audioTranslateState: AudioTranslateUiState = AudioTranslateUiState.Idle,
    val autoVideoSpeedSyncEnabled: Boolean = true,
    val redubbingPartId: Int? = null,
    val dubbingState: DubbingUiState = DubbingUiState.Idle,
    val dubbedParts: List<RenderedMp4Part> = emptyList(),
    val perPartRenderPercent: Map<Int, Int> = emptyMap(),
    val activeDubbedPreviewIndex: Int = 0,
    val dubbedPreviewPositionMs: Long = 0L,
    val dubbedPreviewDurationMs: Long = 0L,
    val renderState: RenderUiState = RenderUiState.Idle,
    val renderedPositionMs: Long = 0L,
    val renderedDurationMs: Long = 0L,
    val isRenderedMuted: Boolean = false,
    val activeStep5PreviewPartNum: Int? = null,
    val showRenderCompletedModal: Boolean = false,
    val lastSavedMoviesUri: String = "",
    val geminiApiKeyInput: String = "",
    val savedGeminiApiKey: String = ""
) {
    val maxUnlockedStep: Int
        get() = StudioViewModel.computeMaxUnlockedStep(this)

    val isActiveJobRunning: Boolean
        get() = StudioViewModel.isActiveJobRunning(
            aiState = aiState,
            audioTranslateState = audioTranslateState,
            retranscribingPartId = retranscribingPartId,
            dubbingState = dubbingState,
            renderState = renderState,
            redubbingPartId = redubbingPartId
        )
}

data class BackNavigationOutcome(
    val consumed: Boolean,
    val nextTab: AppTab,
    val nextStep: Int,
    val blockedByActiveJob: Boolean = false
)

@androidx.annotation.OptIn(UnstableApi::class)
class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefsRepo = UserPreferencesRepository(appContext)
    private val db = AppDatabase.getInstance(appContext)
    private val historyRepo = ExportHistoryRepository(db.exportHistoryDao())
    private val segmentRepo = MovieSegmentRepository(db.movieSegmentDao())
    private val aiRepo = RecapAiRepository(appContext)
    private val voiceoverManager = VoiceoverManager(appContext)

    val previewPlayer: ExoPlayer = ExoPlayer.Builder(appContext).build()
    val splitPreviewPlayer: ExoPlayer = ExoPlayer.Builder(appContext).build()
    val dubbedPreviewPlayer: ExoPlayer = ExoPlayer.Builder(appContext).build()
    val renderedPlayer: ExoPlayer = ExoPlayer.Builder(appContext).build()

    private var activeRenderJob: Job? = null
    private var audioPreviewJob: Job? = null

    private val _currentProjectKey = MutableStateFlow<String?>(null)
    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    val exportHistory: StateFlow<List<ExportHistoryEntity>> = historyRepo.allExports
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val segmentDashboardRows: StateFlow<List<MovieSegmentEntity>> = _currentProjectKey
        .flatMapLatest { key ->
            if (key.isNullOrBlank()) flowOf(emptyList()) else segmentRepo.observeSegments(key)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val segmentDashboardSummary: StateFlow<SegmentDashboardSummary> = _currentProjectKey
        .flatMapLatest { key ->
            if (key.isNullOrBlank()) flowOf(SegmentDashboardSummary()) else segmentRepo.observeDashboardSummary(key)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), SegmentDashboardSummary())

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    init {
        viewModelScope.launch {
            prefsRepo.languageFlow.collect { lang ->
                _uiState.update { it.copy(language = lang) }
            }
        }
        viewModelScope.launch {
            prefsRepo.geminiApiKeyFlow.collect { key ->
                val cleanKey = key.trim()
                aiRepo.setCustomApiKey(cleanKey)
                voiceoverManager.setCustomApiKey(cleanKey)
                _uiState.update { current ->
                    current.copy(
                        savedGeminiApiKey = cleanKey,
                        geminiApiKeyInput = if (current.geminiApiKeyInput.isBlank() || current.geminiApiKeyInput == current.savedGeminiApiKey) {
                            cleanKey
                        } else {
                            current.geminiApiKeyInput
                        }
                    )
                }
            }
        }
        viewModelScope.launch {
            prefsRepo.selectedVoiceIdFlow.collect { voiceId ->
                if (voiceId.isNotBlank()) {
                    StudioVoiceCatalog.firstOrNull { it.id == voiceId }?.let { matched ->
                        _uiState.update { it.copy(selectedVoice = matched) }
                    }
                }
            }
        }

        previewPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _uiState.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    val dur = previewPlayer.duration.coerceAtLeast(0L)
                    _uiState.update { it.copy(totalPlaybackMs = dur) }
                } else if (playbackState == Player.STATE_ENDED) {
                    previewPlayer.pause()
                    previewPlayer.seekTo(0L)
                    _uiState.update { it.copy(isPlaying = false, currentPlaybackMs = 0L) }
                }
            }
        })

        splitPreviewPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    val dur = splitPreviewPlayer.duration.coerceAtLeast(0L)
                    _uiState.update { it.copy(splitPreviewDurationMs = dur) }
                } else if (playbackState == Player.STATE_ENDED) {
                    splitPreviewPlayer.pause()
                    splitPreviewPlayer.seekTo(0L)
                    _uiState.update { it.copy(splitPreviewPositionMs = 0L) }
                }
            }
        })

        dubbedPreviewPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    val dur = dubbedPreviewPlayer.duration.coerceAtLeast(0L)
                    _uiState.update { it.copy(dubbedPreviewDurationMs = dur) }
                } else if (playbackState == Player.STATE_ENDED) {
                    dubbedPreviewPlayer.pause()
                    dubbedPreviewPlayer.seekTo(0L)
                    _uiState.update { it.copy(dubbedPreviewPositionMs = 0L) }
                }
            }
        })

        renderedPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    val dur = renderedPlayer.duration.coerceAtLeast(0L)
                    _uiState.update { it.copy(renderedDurationMs = dur) }
                } else if (playbackState == Player.STATE_ENDED) {
                    renderedPlayer.pause()
                    renderedPlayer.seekTo(0L)
                    _uiState.update { it.copy(renderedPositionMs = 0L) }
                }
            }
        })

        viewModelScope.launch {
            while (isActive) {
                if (previewPlayer.isPlaying) {
                    _uiState.update {
                        it.copy(
                            currentPlaybackMs = previewPlayer.currentPosition.coerceAtLeast(0L),
                            totalPlaybackMs = previewPlayer.duration.coerceAtLeast(it.totalPlaybackMs)
                        )
                    }
                }
                if (splitPreviewPlayer.isPlaying) {
                    _uiState.update {
                        it.copy(
                            splitPreviewPositionMs = splitPreviewPlayer.currentPosition.coerceAtLeast(0L),
                            splitPreviewDurationMs = splitPreviewPlayer.duration.coerceAtLeast(it.splitPreviewDurationMs)
                        )
                    }
                }
                if (dubbedPreviewPlayer.isPlaying) {
                    _uiState.update {
                        it.copy(
                            dubbedPreviewPositionMs = dubbedPreviewPlayer.currentPosition.coerceAtLeast(0L),
                            dubbedPreviewDurationMs = dubbedPreviewPlayer.duration.coerceAtLeast(it.dubbedPreviewDurationMs)
                        )
                    }
                }
                if (renderedPlayer.isPlaying) {
                    _uiState.update {
                        it.copy(
                            renderedPositionMs = renderedPlayer.currentPosition.coerceAtLeast(0L),
                            renderedDurationMs = renderedPlayer.duration.coerceAtLeast(it.renderedDurationMs)
                        )
                    }
                }
                delay(200L)
            }
        }
    }

    fun switchTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun setStudioStep(step: Int) {
        val clamped = step.coerceIn(1, 5)
        val state = _uiState.value
        if (clamped == state.studioStep) return
        if (state.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(state.language))
            return
        }
        val maxUnlocked = state.maxUnlockedStep
        if (clamped > maxUnlocked) {
            emitToast(stepLockMessage(maxUnlocked + 1, state.language))
            return
        }
        pauseAllStepPlayersForStep(clamped)
        _uiState.update { it.copy(studioStep = clamped) }
    }

    fun handleBackNavigation(): Boolean {
        val state = _uiState.value
        val outcome = computeBackNavigation(state)
        if (!outcome.consumed) return false
        if (outcome.blockedByActiveJob) {
            emitToast(activeJobBlockedMessage(state.language))
            return true
        }
        if (outcome.nextTab != state.activeTab) {
            _uiState.update { it.copy(activeTab = outcome.nextTab) }
            return true
        }
        if (outcome.nextStep != state.studioStep) {
            pauseAllStepPlayersForStep(outcome.nextStep)
            _uiState.update { it.copy(studioStep = outcome.nextStep) }
        }
        return true
    }

    private fun pauseAllStepPlayersForStep(targetStep: Int) {
        if (targetStep != 1 && previewPlayer.isPlaying) {
            previewPlayer.pause()
        }
        if (targetStep != 2 && splitPreviewPlayer.isPlaying) {
            splitPreviewPlayer.pause()
        }
        if (targetStep != 4 && dubbedPreviewPlayer.isPlaying) {
            dubbedPreviewPlayer.pause()
        }
        if (targetStep != 5 && renderedPlayer.isPlaying) {
            renderedPlayer.pause()
        }
        voiceoverManager.stop()
    }

    private inline fun updateStateAndClampStep(crossinline transform: (StudioUiState) -> StudioUiState) {
        _uiState.update { current ->
            val updated = transform(current)
            val clampedStep = updated.studioStep.coerceIn(1, computeMaxUnlockedStep(updated))
            if (clampedStep != updated.studioStep) {
                pauseAllStepPlayersForStep(clampedStep)
                updated.copy(studioStep = clampedStep)
            } else {
                updated
            }
        }
    }

    private fun invalidateDubbingAndRender(state: StudioUiState): StudioUiState =
        state.copy(
            dubbedParts = emptyList(),
            perPartRenderPercent = emptyMap(),
            activeDubbedPreviewIndex = 0,
            dubbedPreviewPositionMs = 0L,
            dubbedPreviewDurationMs = 0L,
            dubbingState = DubbingUiState.Idle,
            renderState = RenderUiState.Idle,
            activeStep5PreviewPartNum = null,
            showRenderCompletedModal = false,
            lastSavedMoviesUri = ""
        )

    fun toggleLanguage() {
        val next = if (_uiState.value.language == AppLanguage.EN) AppLanguage.MY else AppLanguage.EN
        _uiState.update { it.copy(language = next) }
        viewModelScope.launch {
            prefsRepo.setLanguage(next)
        }
    }

    fun onVideoSelected(uri: Uri) {
        activeRenderJob?.cancel()
        activeRenderJob = null
        audioPreviewJob?.cancel()
        audioPreviewJob = null
        voiceoverManager.stop()

        viewModelScope.launch {
            val meta = VideoStudioEngine.inspectVideoMetadata(appContext, uri)

            previewPlayer.setMediaItem(MediaItem.fromUri(uri))
            previewPlayer.prepare()
            splitPreviewPlayer.stop()
            splitPreviewPlayer.clearMediaItems()
            dubbedPreviewPlayer.stop()
            dubbedPreviewPlayer.clearMediaItems()
            renderedPlayer.stop()
            renderedPlayer.clearMediaItems()

            val initialScenes = buildScenesForDuration(meta.durationSeconds, DEFAULT_SCENE_CHUNK_SEC)
            val projectKey = uri.toString()
            _currentProjectKey.value = projectKey
            segmentRepo.syncProjectSegments(
                projectKey = projectKey,
                movieTitle = meta.displayName,
                scenes = initialScenes,
                resetExistingStatus = true
            )

            _uiState.update {
                it.copy(
                    studioStep = 1,
                    selectedVideoUri = uri,
                    videoName = meta.displayName,
                    videoDurationSec = meta.durationSeconds,
                    videoWidth = meta.width,
                    videoHeight = meta.height,
                    totalPlaybackMs = meta.durationSeconds * 1000L,
                    currentPlaybackMs = 0L,
                    scenes = initialScenes,
                    aiState = AiUiState.Idle,
                    activeSplitPreviewPartId = null,
                    splitPreviewPositionMs = 0L,
                    splitPreviewDurationMs = 0L,
                    copyPromptSynced = false,
                    pasteTranslationSynced = false,
                    step3ScriptConfirmed = false,
                    retranscribingPartId = null,
                    redubbingPartId = null,
                    audioTranslateState = AudioTranslateUiState.Idle,
                    dubbingState = DubbingUiState.Idle,
                    dubbedParts = emptyList(),
                    perPartRenderPercent = emptyMap(),
                    activeDubbedPreviewIndex = 0,
                    dubbedPreviewPositionMs = 0L,
                    dubbedPreviewDurationMs = 0L,
                    renderState = RenderUiState.Idle,
                    renderedPositionMs = 0L,
                    renderedDurationMs = 0L,
                    isRenderedMuted = false,
                    activeStep5PreviewPartNum = null,
                    showRenderCompletedModal = false,
                    lastSavedMoviesUri = ""
                )
            }
            renderedPlayer.volume = 1f
            emitToast("Video loaded: ${meta.displayName}")
        }
    }

    fun clearSelectedVideo() {
        activeRenderJob?.cancel()
        activeRenderJob = null
        audioPreviewJob?.cancel()
        audioPreviewJob = null
        voiceoverManager.stop()
        previewPlayer.stop()
        previewPlayer.clearMediaItems()
        splitPreviewPlayer.stop()
        splitPreviewPlayer.clearMediaItems()
        dubbedPreviewPlayer.stop()
        dubbedPreviewPlayer.clearMediaItems()
        renderedPlayer.stop()
        renderedPlayer.clearMediaItems()
        renderedPlayer.volume = 1f
        _currentProjectKey.value = null
        _uiState.update {
            it.copy(
                studioStep = 1,
                selectedVideoUri = null,
                videoName = "Untitled_Movie_Recap.mp4",
                videoDurationSec = 20L,
                currentPlaybackMs = 0L,
                totalPlaybackMs = 0L,
                isPlaying = false,
                scenes = listOf(ScenePart(id = 1, startSec = 0L, endSec = 20L)),
                aiState = AiUiState.Idle,
                activeSplitPreviewPartId = null,
                copyPromptSynced = false,
                pasteTranslationSynced = false,
                step3ScriptConfirmed = false,
                retranscribingPartId = null,
                redubbingPartId = null,
                audioTranslateState = AudioTranslateUiState.Idle,
                dubbingState = DubbingUiState.Idle,
                dubbedParts = emptyList(),
                perPartRenderPercent = emptyMap(),
                renderState = RenderUiState.Idle,
                isRenderedMuted = false,
                activeStep5PreviewPartNum = null,
                showRenderCompletedModal = false,
                lastSavedMoviesUri = ""
            )
        }
        emitToast("Removed current video")
    }

    private fun buildScenesForDuration(durationSec: Long, chunkSec: Int): List<ScenePart> {
        val safeDur = durationSec.coerceAtLeast(10L)
        val safeChunk = chunkSec.coerceAtLeast(5).toLong()
        val count = ((safeDur + safeChunk - 1) / safeChunk).toInt().coerceIn(1, 720)
        return (0 until count).map { i ->
            val start = i * safeChunk
            val end = ((i + 1) * safeChunk).coerceAtMost(safeDur)
            ScenePart(
                id = i + 1,
                startSec = start,
                endSec = end.coerceAtLeast(start + 1L)
            )
        }
    }

    fun togglePlayPause() {
        if (_uiState.value.selectedVideoUri == null) {
            emitToast("Please select a movie video first")
            return
        }
        if (previewPlayer.isPlaying) {
            previewPlayer.pause()
        } else {
            previewPlayer.play()
        }
    }

    fun seekPreviewRelative(deltaMs: Long) {
        if (_uiState.value.selectedVideoUri == null) return
        val dur = previewPlayer.duration.coerceAtLeast(_uiState.value.totalPlaybackMs)
        val current = previewPlayer.currentPosition.coerceAtLeast(0L)
        val target = (current + deltaMs).coerceIn(0L, dur.coerceAtLeast(0L))
        previewPlayer.seekTo(target)
        _uiState.update { it.copy(currentPlaybackMs = target) }
    }

    fun scrubToFraction(fraction: Float) {
        val dur = previewPlayer.duration.coerceAtLeast(_uiState.value.totalPlaybackMs)
        if (dur > 0L) {
            val targetMs = (fraction.coerceIn(0f, 1f) * dur).toLong()
            previewPlayer.seekTo(targetMs)
            _uiState.update { it.copy(currentPlaybackMs = targetMs) }
        }
    }

    fun setAspectPreset(preset: AspectPreset) {
        if (_uiState.value.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(_uiState.value.language))
            return
        }
        updateStateAndClampStep { invalidateDubbingAndRender(it.copy(aspectPreset = preset)) }
    }

    fun setScreenFitMode(mode: ScreenFitMode) {
        if (_uiState.value.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(_uiState.value.language))
            return
        }
        updateStateAndClampStep { invalidateDubbingAndRender(it.copy(screenFitMode = mode)) }
    }

    fun setBlurStyle(style: BlurMaskStyle) {
        if (_uiState.value.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(_uiState.value.language))
            return
        }
        updateStateAndClampStep {
            invalidateDubbingAndRender(it.copy(blurConfig = it.blurConfig.copy(style = style)))
        }
    }

    fun updateBlurAxis(y: Int? = null, height: Int? = null, width: Int? = null, strength: Int? = null) {
        if (_uiState.value.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(_uiState.value.language))
            return
        }
        updateStateAndClampStep { state ->
            val current = state.blurConfig
            invalidateDubbingAndRender(
                state.copy(
                    blurConfig = current.copy(
                        yPercent = y?.coerceIn(-50, 50) ?: current.yPercent,
                        heightPercent = height?.coerceIn(-50, 50) ?: current.heightPercent,
                        widthPercent = width?.coerceIn(-50, 50) ?: current.widthPercent,
                        strengthPercent = strength?.coerceIn(-50, 50) ?: current.strengthPercent
                    )
                )
            )
        }
    }

    fun resetBlurToZero() {
        if (_uiState.value.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(_uiState.value.language))
            return
        }
        updateStateAndClampStep {
            invalidateDubbingAndRender(
                it.copy(
                    blurConfig = it.blurConfig.copy(enabled = true, yPercent = 0, heightPercent = 0, widthPercent = 0, strengthPercent = 0)
                )
            )
        }
        emitToast("Reset Blur Mask to 0% center")
    }

    fun setBlurEnabled(enabled: Boolean) {
        if (_uiState.value.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(_uiState.value.language))
            return
        }
        updateStateAndClampStep {
            invalidateDubbingAndRender(it.copy(blurConfig = it.blurConfig.copy(enabled = enabled)))
        }
    }

    fun selectVoicePersona(persona: VoicePersona) {
        if (_uiState.value.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(_uiState.value.language))
            return
        }
        updateStateAndClampStep {
            invalidateDubbingAndRender(it.copy(selectedVoice = persona))
        }
        viewModelScope.launch {
            prefsRepo.setSelectedVoiceId(persona.id)
        }
    }

    fun updateVoiceRate(rate: Float) {
        if (_uiState.value.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(_uiState.value.language))
            return
        }
        updateStateAndClampStep {
            invalidateDubbingAndRender(it.copy(voiceRate = rate.coerceIn(0.75f, 1.50f)))
        }
    }

    fun updateAudioMixSettings(
        narrationGain: Int? = null,
        originalBgm: Int? = null,
        autoDuck: Boolean? = null
    ) {
        if (_uiState.value.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(_uiState.value.language))
            return
        }
        updateStateAndClampStep { state ->
            val current = state.audioMixSettings
            invalidateDubbingAndRender(
                state.copy(
                    audioMixSettings = current.copy(
                        narrationGainPercent = narrationGain?.coerceIn(70, 150) ?: current.narrationGainPercent,
                        originalBgmPercent = originalBgm?.coerceIn(0, 60) ?: current.originalBgmPercent,
                        autoDuckingEnabled = autoDuck ?: current.autoDuckingEnabled
                    )
                )
            )
        }
    }

    fun testSelectedVoiceSample() {
        val state = _uiState.value
        val defaultSample = if (state.selectedVoice.gender == VoiceGender.MALE) {
            "မင်္ဂလာပါ၊ ဒီနေ့ ဇာတ်ကားအကျဉ်းချုပ်ကို ကျွန်တော်က ပြောပြပေးသွားမှာ ဖြစ်ပါတယ်။"
        } else {
            "မင်္ဂလာပါ၊ ဒီနေ့ ဇာတ်ကားအကျဉ်းချုပ်ကို ကျွန်မက ပြောပြပေးသွားမှာ ဖြစ်ပါတယ်။"
        }
        val sample = state.scenes.firstOrNull()?.burmeseText?.takeIf { it.isNotBlank() } ?: defaultSample
        audioPreviewJob?.cancel()
        audioPreviewJob = viewModelScope.launch {
            _uiState.update { it.copy(isAudioPreviewLoading = true) }
            try {
                val res = voiceoverManager.previewVoiceWithAi(sample, state.selectedVoice, state.voiceRate)
                when {
                    res.played && res.usedGeminiAi ->
                        emitToast("Playing Gemini AI Voice: ${state.selectedVoice.label}")
                    res.played && res.usedMaleDspShift ->
                        emitToast("Device TTS Male Shifted (${state.selectedVoice.shortBadge}): ${res.failureReason ?: "Offline"}")
                    res.played ->
                        emitToast("Device TTS Fallback (${state.selectedVoice.shortBadge}): ${res.failureReason ?: "Offline"}")
                    else ->
                        emitToast("Voice preview unavailable (${res.failureReason ?: "Offline"}); preset saved")
                }
            } finally {
                _uiState.update { it.copy(isAudioPreviewLoading = false) }
            }
        }
    }

    fun playExtractedOriginalAudio(part: ScenePart) {
        val path = part.extractedAudioPath
        if (path.isNullOrBlank()) {
            emitToast("Extract original audio first in Step 3")
            return
        }
        val file = File(path)
        if (!file.exists()) {
            emitToast("Original audio clip not found; tap Extract Audio again")
            return
        }
        audioPreviewJob?.cancel()
        audioPreviewJob = viewModelScope.launch {
            val played = voiceoverManager.playAudioFile(file)
            if (played) {
                emitToast("Playing Original Audio • Part #${part.id}")
            } else {
                emitToast("Unable to play Part #${part.id} audio clip")
            }
        }
    }

    fun previewPartBurmeseVoice(part: ScenePart) {
        val state = _uiState.value
        val text = part.burmeseText.ifBlank { part.originalText }.trim()
        if (text.isEmpty()) {
            emitToast("Enter or translate Burmese text for Part #${part.id} first")
            return
        }
        audioPreviewJob?.cancel()
        audioPreviewJob = viewModelScope.launch {
            _uiState.update { it.copy(isAudioPreviewLoading = true) }
            try {
                val res = voiceoverManager.previewVoiceWithAi(text, state.selectedVoice, state.voiceRate)
                when {
                    res.played && res.usedGeminiAi ->
                        emitToast("Previewing Part #${part.id} • Gemini AI (${state.selectedVoice.shortBadge})")
                    res.played && res.usedMaleDspShift ->
                        emitToast("Previewing Part #${part.id} • Device TTS Male Shifted (${state.selectedVoice.shortBadge})")
                    res.played ->
                        emitToast("Previewing Part #${part.id} • Device TTS Fallback (${state.selectedVoice.shortBadge})")
                    else ->
                        emitToast("Unable to preview Burmese voice right now")
                }
            } finally {
                _uiState.update { it.copy(isAudioPreviewLoading = false) }
            }
        }
    }

    fun scrubDubbedPreview(fraction: Float) {
        val dur = dubbedPreviewPlayer.duration.coerceAtLeast(_uiState.value.dubbedPreviewDurationMs)
        if (dur > 0L) {
            val targetMs = (fraction.coerceIn(0f, 1f) * dur).toLong()
            dubbedPreviewPlayer.seekTo(targetMs)
            _uiState.update { it.copy(dubbedPreviewPositionMs = targetMs) }
        }
    }

    fun scrubRenderedVideo(fraction: Float) {
        val dur = renderedPlayer.duration.coerceAtLeast(_uiState.value.renderedDurationMs)
        if (dur > 0L) {
            val targetMs = (fraction.coerceIn(0f, 1f) * dur).toLong()
            renderedPlayer.seekTo(targetMs)
            _uiState.update { it.copy(renderedPositionMs = targetMs) }
        }
    }

    fun seekRenderedRelative(deltaMs: Long) {
        val dur = renderedPlayer.duration.coerceAtLeast(_uiState.value.renderedDurationMs)
        val current = renderedPlayer.currentPosition.coerceAtLeast(0L)
        val target = (current + deltaMs).coerceIn(0L, dur.coerceAtLeast(0L))
        renderedPlayer.seekTo(target)
        _uiState.update { it.copy(renderedPositionMs = target) }
    }

    fun toggleRenderedMute() {
        val nextMute = !_uiState.value.isRenderedMuted
        renderedPlayer.volume = if (nextMute) 0f else 1f
        _uiState.update { it.copy(isRenderedMuted = nextMute) }
    }

    fun dismissRenderCompletedModal() {
        _uiState.update { it.copy(showRenderCompletedModal = false) }
    }

    fun setSourceAudioLanguage(language: SourceAudioLanguage) {
        val current = _uiState.value
        if (current.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(current.language))
            return
        }
        if (current.sourceAudioLanguage == language) return
        updateStateAndClampStep { state ->
            invalidateDubbingAndRender(
                state.copy(
                    sourceAudioLanguage = language,
                    copyPromptSynced = false,
                    pasteTranslationSynced = false,
                    step3ScriptConfirmed = false,
                    audioTranslateState = AudioTranslateUiState.Idle
                )
            )
        }
    }

    fun setParallelWorkers(workers: Int) {
        _uiState.update { it.copy(parallelWorkers = workers.coerceIn(1, 5)) }
    }

    fun cancelActiveJob() {
        activeRenderJob?.cancel()
        activeRenderJob = null
        voiceoverManager.stop()
        _uiState.update { state ->
            state.copy(
                aiState = if (state.aiState is AiUiState.Loading) AiUiState.Idle else state.aiState,
                retranscribingPartId = null,
                redubbingPartId = null,
                audioTranslateState = if (state.audioTranslateState is AudioTranslateUiState.Processing) AudioTranslateUiState.Idle else state.audioTranslateState,
                dubbingState = if (state.dubbingState is DubbingUiState.Dubbing) DubbingUiState.Idle else state.dubbingState,
                renderState = if (state.renderState is RenderUiState.Rendering) RenderUiState.Idle else state.renderState
            )
        }
        emitToast("Operation cancelled")
    }

    fun saveUnifiedPartScript(partId: Int, scriptText: String) {
        if (_uiState.value.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(_uiState.value.language))
            return
        }
        val clean = scriptText.trim()
        updateStateAndClampStep { state ->
            val updated = state.scenes.map { part ->
                if (part.id == partId) {
                    part.copy(
                        originalText = "",
                        burmeseText = clean
                    )
                } else {
                    part
                }
            }
            val hasBurmese = updated.any { it.burmeseText.isNotBlank() }
            invalidateDubbingAndRender(
                state.copy(
                    scenes = updated,
                    step3ScriptConfirmed = hasBurmese,
                    pasteTranslationSynced = if (hasBurmese) state.pasteTranslationSynced else false
                )
            )
        }
    }

    fun buildCopyAllPayload(): String {
        val state = _uiState.value
        _uiState.update { it.copy(copyPromptSynced = true) }
        return buildTranslationPromptPayload(state.scenes, state.sourceAudioLanguage)
    }

    fun buildSinglePartCopyPayload(part: ScenePart): String {
        val text = part.burmeseText.ifBlank { part.originalText }.ifBlank { "Scene dialogue" }.trim()
        return "[Part ${part.id} • ${part.startFormatted} - ${part.endFormatted}]\n$text"
    }

    fun applyBulkPastedTranslations(rawText: String) {
        if (_uiState.value.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(_uiState.value.language))
            return
        }
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) {
            emitToast("Please paste translated text first")
            return
        }

        val (updated, matchedCount) = parseBulkTranslationPayload(
            rawText = trimmed,
            existingScenes = _uiState.value.scenes,
            chunkSec = DEFAULT_SCENE_CHUNK_SEC.toLong()
        )
        val hasScripts = matchedCount > 0 && updated.any { it.burmeseText.isNotBlank() || it.originalText.isNotBlank() }
        if (!hasScripts) {
            emitToast("No matching [Part N] lines found in pasted text")
            return
        }

        updateStateAndClampStep { state ->
            invalidateDubbingAndRender(
                state.copy(
                    scenes = updated,
                    pasteTranslationSynced = true,
                    step3ScriptConfirmed = true,
                    audioTranslateState = AudioTranslateUiState.Completed(
                        partsCount = updated.size,
                        extractedCount = updated.count { p -> !p.extractedAudioPath.isNullOrBlank() }
                    )
                )
            )
        }
        emitToast("Successfully matched $matchedCount translated parts 1-to-1")
    }

    // STEP 2: Media3 Transformer pipeline -> Detect >=3s silence + split into 20s MP4 segments + WAV extraction + Original speech transcription
    fun runStep2SilenceCutSplitAndNarration() {
        val state = _uiState.value
        if (state.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(state.language))
            return
        }
        val sourceUri = state.selectedVideoUri
        if (sourceUri == null) {
            emitToast("Select a movie video in Step (1) first")
            _uiState.update { it.copy(studioStep = 1) }
            return
        }

        activeRenderJob?.cancel()
        voiceoverManager.stop()
        if (splitPreviewPlayer.isPlaying) {
            splitPreviewPlayer.pause()
        }

        activeRenderJob = viewModelScope.launch {
            try {
                updateStateAndClampStep {
                    invalidateDubbingAndRender(
                        it.copy(
                            aiState = AiUiState.Loading("1/4 Media3 Transformer scanning audio for ≥3s silent gaps..."),
                            activeSplitPreviewPartId = null,
                            copyPromptSynced = false,
                            pasteTranslationSynced = false,
                            step3ScriptConfirmed = false,
                            audioTranslateState = AudioTranslateUiState.Idle
                        )
                    )
                }

                val durationMs = state.totalPlaybackMs.takeIf { it > 0L }
                    ?: (state.videoDurationSec.coerceAtLeast(10L) * 1000L)

                val plan = Media3TransformerPipeline.detectSilenceAndPlan20sSegments(
                    context = appContext,
                    uri = sourceUri,
                    durationMs = durationMs,
                    minSilenceMs = 3000L,
                    chunkMs = DEFAULT_SCENE_CHUNK_SEC * 1000L,
                    onProgress = { pct ->
                        _uiState.update { current ->
                            if (current.aiState is AiUiState.Loading) {
                                current.copy(
                                    aiState = AiUiState.Loading("1/4 Media3 detecting ≥3s silent gaps ($pct%)...")
                                )
                            } else {
                                current
                            }
                        }
                    }
                )

                val splitScenes = plan.partChunks.mapIndexed { idx, segs ->
                    val startSec = (segs.firstOrNull()?.startMs ?: 0L) / 1000L
                    val endSec = ((segs.lastOrNull()?.endMs ?: ((startSec + 1L) * 1000L)) / 1000L)
                        .coerceAtLeast(startSec + 1L)
                    ScenePart(
                        id = idx + 1,
                        startSec = startSec,
                        endSec = endSec,
                        originalText = "",
                        burmeseText = "",
                        sourceSegments = segs,
                        splitVideoPath = null,
                        extractedAudioPath = null
                    )
                }

                _uiState.update {
                    it.copy(
                        scenes = splitScenes,
                        aiState = AiUiState.Loading(
                            "2/4 Media3 Transformer splitting into ${splitScenes.size} × 20s MP4 segments (0%)..."
                        )
                    )
                }
                val projectKey = sourceUri.toString()
                _currentProjectKey.value = projectKey
                segmentRepo.syncProjectSegments(
                    projectKey = projectKey,
                    movieTitle = state.videoName,
                    scenes = splitScenes,
                    resetExistingStatus = true
                )

                val splitDir = File(appContext.cacheDir, "split_parts")
                val splitResult = Media3TransformerPipeline.splitVideoInto20sSegments(
                    context = appContext,
                    sourceUri = sourceUri,
                    partChunks = plan.partChunks,
                    outputDir = splitDir,
                    onPartReady = { partIdx, splitFile ->
                        _uiState.update { current ->
                            val updated = current.scenes.mapIndexed { idx, part ->
                                if (idx == partIdx) part.copy(splitVideoPath = splitFile.absolutePath) else part
                            }
                            current.copy(scenes = updated)
                        }
                        viewModelScope.launch {
                            segmentRepo.updateSegmentStatus(
                                projectKey = projectKey,
                                partNumber = partIdx + 1,
                                status = SegmentProcessingStatus.PENDING,
                                progressPercent = 100,
                                stageMessage = "20s MP4 clip split & ready"
                            )
                        }
                    },
                    onProgress = { pct, curPart, totParts ->
                        _uiState.update { current ->
                            if (current.aiState is AiUiState.Loading) {
                                current.copy(
                                    aiState = AiUiState.Loading(
                                        "2/4 Media3 splitting 20s MP4 segment $curPart/$totParts ($pct%)..."
                                    )
                                )
                            } else {
                                current
                            }
                        }
                    }
                )

                splitResult.onFailure { err ->
                    Log.e(TAG, "Media3 20s segment splitting failed", err)
                    _uiState.update {
                        it.copy(
                            aiState = AiUiState.Error(
                                err.localizedMessage ?: "Media3 failed splitting video into 20s segments."
                            )
                        )
                    }
                    return@launch
                }

                val currentScenesAfterSplit = _uiState.value.scenes
                _uiState.update {
                    it.copy(
                        aiState = AiUiState.Loading(
                            "3/4 Extracting 16kHz WAV audio from ${currentScenesAfterSplit.size} × 20s MP4s (0%)..."
                        )
                    )
                }
                segmentRepo.updateBatchStatus(
                    projectKey = projectKey,
                    partNumbers = currentScenesAfterSplit.map { it.id },
                    status = SegmentProcessingStatus.EXTRACTING_AUDIO,
                    progressPercent = 20,
                    stageMessage = "Extracting 16kHz WAV audio..."
                )

                val audioDir = File(appContext.cacheDir, "extracted_audio")
                val prepResult = SegmentAudioPrepService.extractAndPrepareAll(
                    context = appContext,
                    sourceUri = sourceUri,
                    scenes = currentScenesAfterSplit,
                    outputDir = audioDir,
                    onProgress = { _, statusDesc ->
                        _uiState.update { current ->
                            if (current.aiState is AiUiState.Loading) {
                                current.copy(
                                    aiState = AiUiState.Loading("3/4 $statusDesc")
                                )
                            } else {
                                current
                            }
                        }
                    }
                )

                val extractedMap = prepResult.extractedFilesByPartIndex
                val scenesWithAudioPaths = prepResult.updatedScenes
                val latestConfig = _uiState.value

                segmentRepo.updateBatchStatus(
                    projectKey = projectKey,
                    partNumbers = scenesWithAudioPaths.map { it.id },
                    status = SegmentProcessingStatus.EXTRACTING_AUDIO,
                    progressPercent = 55,
                    stageMessage = "Extracting original dialogue per 20s clip..."
                )

                _uiState.update {
                    it.copy(
                        scenes = scenesWithAudioPaths,
                        aiState = AiUiState.Loading(
                            "4/4 Extracting original text (${latestConfig.parallelWorkers} Workers • ${latestConfig.sourceAudioLanguage.label}) for ${scenesWithAudioPaths.size} × 20s parts..."
                        )
                    )
                }

                val outcome = aiRepo.transcribeOriginalAudioPartsResilient(
                    videoTitle = latestConfig.videoName,
                    scenes = scenesWithAudioPaths,
                    audioFilesByPartIndex = extractedMap,
                    preparedAudioByPartIndex = prepResult.preparedByPartIndex,
                    sourceLanguage = latestConfig.sourceAudioLanguage,
                    parallelWorkers = latestConfig.parallelWorkers,
                    onBatchCompleted = { batchScripts, batchPct ->
                        _uiState.update { current ->
                            val updatedScenes = mergeOriginalTranscriptionPreservingBurmese(
                                existingScenes = current.scenes,
                                transcribedParts = batchScripts,
                                fallbackByIndex = false
                            )
                            current.copy(
                                scenes = updatedScenes,
                                aiState = if (current.aiState is AiUiState.Loading) {
                                    AiUiState.Loading(
                                        "4/4 Extracting original text per 20s MP4 ($batchPct%)..."
                                    )
                                } else {
                                    current.aiState
                                }
                            )
                        }
                        viewModelScope.launch {
                            segmentRepo.updateBatchStatus(
                                projectKey = projectKey,
                                partNumbers = batchScripts.map { it.partNumber },
                                status = SegmentProcessingStatus.TRANSLATING,
                                progressPercent = 100,
                                stageMessage = "Original dialogue extracted (ready for Step 3)"
                            )
                        }
                    }
                )

                val audioPathsByIndex = extractedMap.mapValues { (_, file) -> file.absolutePath }
                val transcribedScenes = mergeOriginalTranscriptionPreservingBurmese(
                    existingScenes = _uiState.value.scenes,
                    transcribedParts = outcome.scripts,
                    extractedAudioPathsByIndex = audioPathsByIndex,
                    fallbackByIndex = false
                )

                if (outcome.scripts.isEmpty() && outcome.failedPartIds.isNotEmpty()) {
                    val errMsg = outcome.errorMessage ?: "Gemini original text extraction timed out or failed. Tap Retry in Step 2."
                    Log.e(TAG, "Step 2 AI original transcription failed on all parts: $errMsg")
                    segmentRepo.updateBatchStatus(
                        projectKey = projectKey,
                        partNumbers = transcribedScenes.map { it.id },
                        status = SegmentProcessingStatus.FAILED,
                        progressPercent = 0,
                        stageMessage = errMsg
                    )
                    _uiState.update {
                        it.copy(
                            scenes = transcribedScenes,
                            aiState = AiUiState.Error(errMsg)
                        )
                    }
                } else {
                    val failedSet = outcome.failedPartIds.toSet()
                    val succeededPartNums = transcribedScenes.filter { it.id !in failedSet }.map { it.id }
                    val failedPartNums = transcribedScenes.filter { it.id in failedSet }.map { it.id }
                    if (succeededPartNums.isNotEmpty()) {
                        segmentRepo.updateBatchStatus(
                            projectKey = projectKey,
                            partNumbers = succeededPartNums,
                            status = SegmentProcessingStatus.TRANSLATING,
                            progressPercent = 100,
                            stageMessage = "Original text & WAV ready — open Step 3 to translate"
                        )
                    }
                    if (failedPartNums.isNotEmpty()) {
                        segmentRepo.updateBatchStatus(
                            projectKey = projectKey,
                            partNumbers = failedPartNums,
                            status = SegmentProcessingStatus.FAILED,
                            progressPercent = 0,
                            stageMessage = outcome.errorMessage ?: "Timed out — tap Retry in Step 2"
                        )
                    }

                    val textCount = transcribedScenes.count { it.originalText.isNotBlank() }
                    val firstSnippet = transcribedScenes.firstOrNull { it.originalText.isNotBlank() }?.originalText
                    val outputPreview = buildString {
                        if (plan.removedSilenceCount > 0) {
                            appendLine("Media3 cut ${plan.removedSilenceCount} silent gap(s) ≥3s (${plan.removedSilenceSec}s cut), split ${transcribedScenes.size} × 20s MP4s & extracted text for $textCount/${transcribedScenes.size} parts.")
                        } else {
                            appendLine("Media3 scanned audio (0 silent gaps ≥3s), split ${transcribedScenes.size} × 20s MP4s & extracted text for $textCount/${transcribedScenes.size} parts.")
                        }
                        if (failedPartNums.isNotEmpty()) {
                            appendLine("Missed Part(s): ${failedPartNums.joinToString(", ") { "#$it" }} — tap Retry Missing Text below.")
                        } else if (!firstSnippet.isNullOrBlank()) {
                            appendLine("Part #1: $firstSnippet")
                        }
                    }.trim()

                    val badgeText = if (failedPartNums.isEmpty()) {
                        "Media3 Split + Original Text Ready"
                    } else {
                        "Partial Original Text ($textCount/${transcribedScenes.size})"
                    }
                    val metaText = if (failedPartNums.isEmpty()) {
                        "Cut ${plan.removedSilenceCount} gaps • ${transcribedScenes.size} × 20s MP4s • ${extractedMap.size} WAVs"
                    } else {
                        "${failedPartNums.size} missed • Tap Retry Missing"
                    }

                    _uiState.update {
                        it.copy(
                            scenes = transcribedScenes,
                            step3ScriptConfirmed = false,
                            aiState = AiUiState.Success(
                                badgeText = badgeText,
                                metaText = metaText,
                                outputText = outputPreview
                            )
                        )
                    }
                    if (failedPartNums.isEmpty()) {
                        emitToast("Media3 split ${transcribedScenes.size} × 20s MP4s & extracted original text!")
                    } else {
                        emitToast("Extracted $textCount/${transcribedScenes.size} parts; tap Retry Missing Text for remaining ${failedPartNums.size}.")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected error in Step 2", e)
                _uiState.update {
                    it.copy(aiState = AiUiState.Error(e.localizedMessage ?: "Unexpected AI error"))
                }
            }
        }
    }

    fun retryMissingOriginalTextInStep2() {
        val state = _uiState.value
        if (state.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(state.language))
            return
        }
        val sourceUri = state.selectedVideoUri ?: run {
            emitToast("Select a movie video in Step (1) first")
            return
        }
        val missingIndices = state.scenes.indices.filter { idx ->
            val p = state.scenes[idx]
            p.originalText.isBlank() && p.burmeseText.isBlank()
        }
        if (missingIndices.isEmpty()) {
            emitToast("All parts already have extracted text")
            return
        }

        activeRenderJob?.cancel()
        voiceoverManager.stop()

        activeRenderJob = viewModelScope.launch {
            val projectKey = sourceUri.toString()
            _currentProjectKey.value = projectKey
            try {
                _uiState.update {
                    it.copy(
                        aiState = AiUiState.Loading(
                            "Retrying original text for ${missingIndices.size} missing part(s)..."
                        )
                    )
                }

                val audioDir = File(appContext.cacheDir, "extracted_audio")
                val targetScenes = missingIndices.map { state.scenes[it] }
                val audioFilesByTargetIdx = mutableMapOf<Int, File>()
                val extractedPathsBySceneId = mutableMapOf<Int, String>()

                targetScenes.forEachIndexed { targetIdx, part ->
                    val existingWav = part.extractedAudioPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 44L }
                    val wavFile = existingWav ?: SegmentAudioPrepService.extractSinglePartAudioSafe(
                        context = appContext,
                        sourceUri = sourceUri,
                        part = part,
                        outputDir = audioDir
                    )
                    if (wavFile != null && wavFile.exists() && wavFile.length() > 44L) {
                        audioFilesByTargetIdx[targetIdx] = wavFile
                        extractedPathsBySceneId[part.id] = wavFile.absolutePath
                    }
                }

                if (extractedPathsBySceneId.isNotEmpty()) {
                    _uiState.update { current ->
                        current.copy(
                            scenes = current.scenes.map { sc ->
                                val newPath = extractedPathsBySceneId[sc.id]
                                if (newPath != null) sc.copy(extractedAudioPath = newPath) else sc
                            }
                        )
                    }
                }

                val latest = _uiState.value
                val outcome = aiRepo.transcribeOriginalAudioPartsResilient(
                    videoTitle = latest.videoName,
                    scenes = targetScenes,
                    audioFilesByPartIndex = audioFilesByTargetIdx,
                    sourceLanguage = latest.sourceAudioLanguage,
                    parallelWorkers = latest.parallelWorkers,
                    onBatchCompleted = { batchScripts, batchPct ->
                        _uiState.update { current ->
                            val updatedScenes = mergeOriginalTranscriptionPreservingBurmese(
                                existingScenes = current.scenes,
                                transcribedParts = batchScripts,
                                fallbackByIndex = false
                            )
                            current.copy(
                                scenes = updatedScenes,
                                aiState = if (current.aiState is AiUiState.Loading) {
                                    AiUiState.Loading("Retrying missing original text ($batchPct%)...")
                                } else {
                                    current.aiState
                                }
                            )
                        }
                        viewModelScope.launch {
                            segmentRepo.updateBatchStatus(
                                projectKey = projectKey,
                                partNumbers = batchScripts.map { it.partNumber },
                                status = SegmentProcessingStatus.TRANSLATING,
                                progressPercent = 100,
                                stageMessage = "Original dialogue extracted (ready for Step 3)"
                            )
                        }
                    }
                )

                val finalScenes = mergeOriginalTranscriptionPreservingBurmese(
                    existingScenes = _uiState.value.scenes,
                    transcribedParts = outcome.scripts,
                    fallbackByIndex = false
                )
                val stillMissing = finalScenes.filter { it.originalText.isBlank() && it.burmeseText.isBlank() }
                val textReadyCount = finalScenes.count { it.originalText.isNotBlank() || it.burmeseText.isNotBlank() }

                if (outcome.scripts.isEmpty() && textReadyCount == 0) {
                    val errMsg = outcome.errorMessage ?: "Retry failed. Check network or Gemini API Key."
                    segmentRepo.updateBatchStatus(
                        projectKey = projectKey,
                        partNumbers = targetScenes.map { it.id },
                        status = SegmentProcessingStatus.FAILED,
                        progressPercent = 0,
                        stageMessage = errMsg
                    )
                    _uiState.update { it.copy(scenes = finalScenes, aiState = AiUiState.Error(errMsg)) }
                    emitToast(errMsg)
                } else {
                    if (outcome.scripts.isNotEmpty()) {
                        segmentRepo.updateBatchStatus(
                            projectKey = projectKey,
                            partNumbers = outcome.scripts.map { it.partNumber },
                            status = SegmentProcessingStatus.TRANSLATING,
                            progressPercent = 100,
                            stageMessage = "Original text & WAV ready — open Step 3 to translate"
                        )
                    }
                    if (stillMissing.isNotEmpty()) {
                        segmentRepo.updateBatchStatus(
                            projectKey = projectKey,
                            partNumbers = stillMissing.map { it.id },
                            status = SegmentProcessingStatus.FAILED,
                            progressPercent = 0,
                            stageMessage = outcome.errorMessage ?: "Timed out — tap Retry"
                        )
                    }
                    val firstSnippet = finalScenes.firstOrNull { it.originalText.isNotBlank() }?.originalText
                    _uiState.update {
                        it.copy(
                            scenes = finalScenes,
                            aiState = AiUiState.Success(
                                badgeText = if (stillMissing.isEmpty()) {
                                    "Media3 Split + Original Text Ready"
                                } else {
                                    "Partial Original Text ($textReadyCount/${finalScenes.size})"
                                },
                                metaText = if (stillMissing.isEmpty()) {
                                    "$textReadyCount/${finalScenes.size} Text Ready"
                                } else {
                                    "${stillMissing.size} missed • Tap Retry Missing"
                                },
                                outputText = if (stillMissing.isEmpty()) {
                                    firstSnippet?.let { snippet -> "Part #1: $snippet" } ?: "All parts extracted cleanly."
                                } else {
                                    "Extracted $textReadyCount/${finalScenes.size} parts. Still missing: ${stillMissing.joinToString(", ") { "#${it.id}" }}."
                                }
                            )
                        )
                    }
                    if (stillMissing.isEmpty()) {
                        emitToast("Successfully extracted original text for all ${finalScenes.size} parts!")
                    } else {
                        emitToast("Recovered ${outcome.scripts.size} part(s); ${stillMissing.size} still missing.")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Retry missing Step 2 parts error", e)
                val msg = e.localizedMessage ?: "Retry failed"
                _uiState.update { it.copy(aiState = AiUiState.Error(msg)) }
                emitToast(msg)
            }
        }
    }

    fun retrySinglePartOriginalTextInStep2(part: ScenePart) {
        val state = _uiState.value
        if (state.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(state.language))
            return
        }
        val sourceUri = state.selectedVideoUri ?: run {
            emitToast("Select a movie video in Step (1) first")
            return
        }
        val projectKey = sourceUri.toString()
        _currentProjectKey.value = projectKey

        viewModelScope.launch {
            _uiState.update { it.copy(retranscribingPartId = part.id) }
            try {
                var audioFile = part.extractedAudioPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 44L }
                if (audioFile == null) {
                    segmentRepo.updateSegmentStatus(
                        projectKey = projectKey,
                        partNumber = part.id,
                        status = SegmentProcessingStatus.EXTRACTING_AUDIO,
                        progressPercent = 35,
                        stageMessage = "Extracting audio clip for Part #${part.id}..."
                    )
                    val audioDir = File(appContext.cacheDir, "extracted_audio")
                    audioFile = SegmentAudioPrepService.extractSinglePartAudioSafe(
                        context = appContext,
                        sourceUri = sourceUri,
                        part = part,
                        outputDir = audioDir
                    )
                }

                segmentRepo.updateSegmentStatus(
                    projectKey = projectKey,
                    partNumber = part.id,
                    status = SegmentProcessingStatus.TRANSLATING,
                    progressPercent = 65,
                    stageMessage = "Extracting original text for Part #${part.id}..."
                )

                val outcome = aiRepo.transcribeOriginalAudioPartsResilient(
                    videoTitle = state.videoName,
                    scenes = listOf(part),
                    audioFilesByPartIndex = audioFile?.let { mapOf(0 to it) }.orEmpty(),
                    sourceLanguage = state.sourceAudioLanguage,
                    parallelWorkers = 1
                )

                val extracted = outcome.scripts.firstOrNull { it.originalSummary.isNotBlank() }
                if (extracted != null) {
                    segmentRepo.updateSegmentStatus(
                        projectKey = projectKey,
                        partNumber = part.id,
                        status = SegmentProcessingStatus.TRANSLATING,
                        progressPercent = 100,
                        stageMessage = "Original dialogue extracted (ready for Step 3)"
                    )
                    _uiState.update { current ->
                        val updatedScenes = current.scenes.map { existing ->
                            if (existing.id == part.id) {
                                existing.copy(
                                    originalText = extracted.originalSummary,
                                    extractedAudioPath = audioFile?.absolutePath ?: existing.extractedAudioPath
                                )
                            } else {
                                existing
                            }
                        }
                        val textReadyCount = updatedScenes.count { it.originalText.isNotBlank() || it.burmeseText.isNotBlank() }
                        val missingCount = updatedScenes.size - textReadyCount
                        val refreshedAiState = if (current.aiState is AiUiState.Error ||
                            (current.aiState is AiUiState.Success && current.scenes.any { it.splitVideoPath != null })
                        ) {
                            AiUiState.Success(
                                badgeText = if (missingCount == 0) {
                                    "Media3 Split + Original Text Ready"
                                } else {
                                    "Partial Original Text ($textReadyCount/${updatedScenes.size})"
                                },
                                metaText = if (missingCount == 0) {
                                    "$textReadyCount/${updatedScenes.size} Text Ready"
                                } else {
                                    "$missingCount missed • Tap Retry Missing"
                                },
                                outputText = "Part #${part.id}: ${extracted.originalSummary}"
                            )
                        } else {
                            current.aiState
                        }
                        current.copy(
                            scenes = updatedScenes,
                            retranscribingPartId = null,
                            aiState = refreshedAiState
                        )
                    }
                    emitToast("Extracted original text for Part #${part.id}!")
                } else {
                    val errMsg = outcome.errorMessage ?: "Unable to transcribe Part #${part.id}"
                    segmentRepo.updateSegmentStatus(
                        projectKey = projectKey,
                        partNumber = part.id,
                        status = SegmentProcessingStatus.FAILED,
                        progressPercent = 0,
                        stageMessage = errMsg
                    )
                    _uiState.update { it.copy(retranscribingPartId = null) }
                    emitToast("Part #${part.id} failed: $errMsg")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(retranscribingPartId = null) }
                emitToast("Part #${part.id} failed: ${e.localizedMessage ?: "Error"}")
            }
        }
    }

    fun previewSplitSegmentInStep2(part: ScenePart) {
        if (_uiState.value.activeSplitPreviewPartId == part.id &&
            splitPreviewPlayer.playbackState != Player.STATE_IDLE
        ) {
            if (splitPreviewPlayer.isPlaying) {
                splitPreviewPlayer.pause()
            } else {
                splitPreviewPlayer.play()
            }
            return
        }
        val splitFile = part.splitVideoPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
        val sourceUri = _uiState.value.selectedVideoUri
        if (splitFile != null) {
            val uri = VideoStudioEngine.getShareableFileUri(appContext, splitFile)
            splitPreviewPlayer.setMediaItem(MediaItem.fromUri(uri))
        } else if (sourceUri != null) {
            val seg = part.sourceSegments.firstOrNull()
            val startMs = seg?.startMs ?: (part.startSec * 1000L)
            val endMs = (part.sourceSegments.lastOrNull()?.endMs ?: (part.endSec * 1000L))
                .coerceAtLeast(startMs + 500L)
            val clipped = MediaItem.Builder()
                .setUri(sourceUri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(startMs)
                        .setEndPositionMs(endMs)
                        .build()
                )
                .build()
            splitPreviewPlayer.setMediaItem(clipped)
        } else {
            emitToast("Select a movie video in Step (1) first")
            return
        }
        splitPreviewPlayer.prepare()
        splitPreviewPlayer.play()
        _uiState.update {
            it.copy(
                activeSplitPreviewPartId = part.id,
                splitPreviewPositionMs = 0L
            )
        }
    }

    fun scrubSplitPreview(fraction: Float) {
        val dur = splitPreviewPlayer.duration.coerceAtLeast(_uiState.value.splitPreviewDurationMs)
        if (dur > 0L) {
            val targetMs = (fraction.coerceIn(0f, 1f) * dur).toLong()
            splitPreviewPlayer.seekTo(targetMs)
            _uiState.update { it.copy(splitPreviewPositionMs = targetMs) }
        }
    }

    // STEP 3: Convert Step 2's preserved originalText into Burmese voiceover scripts (replacing originalText with Burmese)
    fun runStep3ExtractAudioAndTranslate() {
        val state = _uiState.value
        if (state.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(state.language))
            return
        }
        val sourceUri = state.selectedVideoUri
        if (sourceUri == null) {
            emitToast("Select a movie video in Step (1) first")
            _uiState.update { it.copy(studioStep = 1) }
            return
        }
        if (state.maxUnlockedStep < 3) {
            emitToast(stepLockMessage(3, state.language))
            return
        }

        activeRenderJob?.cancel()
        voiceoverManager.stop()

        activeRenderJob = viewModelScope.launch {
            try {
                updateStateAndClampStep {
                    invalidateDubbingAndRender(
                        it.copy(
                            copyPromptSynced = false,
                            pasteTranslationSynced = false,
                            step3ScriptConfirmed = it.scenes.any { s -> s.burmeseText.isNotBlank() },
                            audioTranslateState = AudioTranslateUiState.Processing(
                                progressPercent = 5,
                                statusText = "Preparing Step 2 scripts for Burmese voiceover conversion..."
                            )
                        )
                    )
                }

                var scenesToTranslate = ensureSegmentedScenes(sourceUri, state) { splitMsg ->
                    _uiState.update { current ->
                        if (current.audioTranslateState is AudioTranslateUiState.Processing) {
                            current.copy(
                                audioTranslateState = AudioTranslateUiState.Processing(
                                    progressPercent = 4,
                                    statusText = splitMsg
                                )
                            )
                        } else {
                            current
                        }
                    }
                }
                val projectKey = sourceUri.toString()
                _currentProjectKey.value = projectKey

                // Fallback only if Step 2 left scenes completely devoid of any text (keeps existing Step 2 originalText untouched otherwise)
                val needsInitialTranscription = scenesToTranslate.none {
                    it.originalText.isNotBlank() || it.burmeseText.isNotBlank()
                }
                if (needsInitialTranscription) {
                    val audioDir = File(appContext.cacheDir, "extracted_audio")
                    val prepResult = SegmentAudioPrepService.extractAndPrepareAll(
                        context = appContext,
                        sourceUri = sourceUri,
                        scenes = scenesToTranslate,
                        outputDir = audioDir,
                        onProgress = { pct, statusDesc ->
                            val scaled = (5 + pct * 0.25f).toInt().coerceIn(5, 30)
                            _uiState.update { current ->
                                if (current.audioTranslateState is AudioTranslateUiState.Processing) {
                                    current.copy(
                                        audioTranslateState = AudioTranslateUiState.Processing(
                                            progressPercent = scaled,
                                            statusText = "1/2 $statusDesc"
                                        )
                                    )
                                } else {
                                    current
                                }
                            }
                        }
                    )
                    val extractedMap = prepResult.extractedFilesByPartIndex
                    scenesToTranslate = prepResult.updatedScenes
                    _uiState.update {
                        it.copy(
                            scenes = scenesToTranslate,
                            audioTranslateState = AudioTranslateUiState.Processing(
                                progressPercent = 32,
                                statusText = "1/2 Transcribing missing original dialogue before Burmese conversion..."
                            )
                        )
                    }
                    val preOutcome = aiRepo.transcribeOriginalAudioPartsResilient(
                        videoTitle = state.videoName,
                        scenes = scenesToTranslate,
                        audioFilesByPartIndex = extractedMap,
                        preparedAudioByPartIndex = prepResult.preparedByPartIndex,
                        sourceLanguage = state.sourceAudioLanguage,
                        parallelWorkers = state.parallelWorkers
                    )
                    if (preOutcome.scripts.isEmpty() && preOutcome.failedPartIds.isNotEmpty()) {
                        val errMsg = preOutcome.errorMessage ?: "Original dialogue extraction failed."
                        segmentRepo.updateBatchStatus(
                            projectKey = projectKey,
                            partNumbers = scenesToTranslate.map { it.id },
                            status = SegmentProcessingStatus.FAILED,
                            progressPercent = 0,
                            stageMessage = errMsg
                        )
                        _uiState.update { it.copy(audioTranslateState = AudioTranslateUiState.Error(errMsg)) }
                        return@launch
                    } else {
                        val audioPathsByIndex = extractedMap.mapValues { (_, file) -> file.absolutePath }
                        scenesToTranslate = mergeOriginalTranscriptionPreservingBurmese(
                            existingScenes = scenesToTranslate,
                            transcribedParts = preOutcome.scripts,
                            extractedAudioPathsByIndex = audioPathsByIndex,
                            fallbackByIndex = false
                        )
                        _uiState.update { it.copy(scenes = scenesToTranslate) }
                    }
                }

                segmentRepo.updateBatchStatus(
                    projectKey = projectKey,
                    partNumbers = scenesToTranslate.map { it.id },
                    status = SegmentProcessingStatus.TRANSLATING,
                    progressPercent = 40,
                    stageMessage = "Converting scripts into Burmese voiceover..."
                )

                val latestState = _uiState.value
                _uiState.update {
                    it.copy(
                        audioTranslateState = AudioTranslateUiState.Processing(
                            progressPercent = if (needsInitialTranscription) 55 else 15,
                            statusText = "Converting to Burmese voiceover (${latestState.parallelWorkers} Workers • ${latestState.sourceAudioLanguage.label})..."
                        )
                    )
                }

                val basePct = if (needsInitialTranscription) 55 else 15
                val translateOutcome = aiRepo.translatePartsToBurmeseVoiceoverResilient(
                    videoTitle = latestState.videoName,
                    scenes = scenesToTranslate,
                    allScenesForContext = scenesToTranslate,
                    sourceLanguage = latestState.sourceAudioLanguage,
                    parallelWorkers = latestState.parallelWorkers,
                    onBatchCompleted = { batchScripts, batchPct ->
                        val scaled = (basePct + (batchPct * ((99 - basePct) / 100f))).toInt().coerceIn(basePct, 99)
                        _uiState.update { current ->
                            val updatedScenes = mergeBurmeseTranslationReplacingOriginal(
                                existingScenes = current.scenes,
                                translatedParts = batchScripts,
                                fallbackByIndex = false
                            )
                            current.copy(
                                scenes = updatedScenes,
                                audioTranslateState = if (current.audioTranslateState is AudioTranslateUiState.Processing) {
                                    AudioTranslateUiState.Processing(
                                        progressPercent = scaled,
                                        statusText = "Converting Step 2 scripts to Burmese voiceover ($batchPct%)..."
                                    )
                                } else {
                                    current.audioTranslateState
                                }
                            )
                        }
                        viewModelScope.launch {
                            segmentRepo.updateBatchStatus(
                                projectKey = projectKey,
                                partNumbers = batchScripts.map { it.partNumber },
                                status = SegmentProcessingStatus.TRANSLATING,
                                progressPercent = 100,
                                stageMessage = "Burmese voiceover script ready"
                            )
                        }
                    }
                )

                val updatedScenes = mergeBurmeseTranslationReplacingOriginal(
                    existingScenes = _uiState.value.scenes,
                    translatedParts = translateOutcome.scripts,
                    fallbackByIndex = false
                )
                val burmeseCount = updatedScenes.count { it.burmeseText.isNotBlank() }
                val stillMissing = updatedScenes.filter { it.burmeseText.isBlank() }

                if (burmeseCount == 0 && translateOutcome.failedPartIds.isNotEmpty()) {
                    val errMsg = translateOutcome.errorMessage ?: "Burmese voiceover conversion timed out or failed."
                    Log.e(TAG, "Step 3 Burmese conversion error: $errMsg")
                    segmentRepo.updateBatchStatus(
                        projectKey = projectKey,
                        partNumbers = scenesToTranslate.map { it.id },
                        status = SegmentProcessingStatus.FAILED,
                        progressPercent = 0,
                        stageMessage = errMsg
                    )
                    _uiState.update {
                        it.copy(
                            scenes = updatedScenes,
                            audioTranslateState = AudioTranslateUiState.Error(errMsg)
                        )
                    }
                } else {
                    val readyNums = updatedScenes.filter { it.burmeseText.isNotBlank() }.map { it.id }
                    val missingNums = stillMissing.map { it.id }
                    if (readyNums.isNotEmpty()) {
                        segmentRepo.updateBatchStatus(
                            projectKey = projectKey,
                            partNumbers = readyNums,
                            status = SegmentProcessingStatus.TRANSLATING,
                            progressPercent = 100,
                            stageMessage = "Burmese voiceover script ready"
                        )
                    }
                    if (missingNums.isNotEmpty()) {
                        segmentRepo.updateBatchStatus(
                            projectKey = projectKey,
                            partNumbers = missingNums,
                            status = SegmentProcessingStatus.FAILED,
                            progressPercent = 0,
                            stageMessage = translateOutcome.errorMessage ?: "Timed out — tap Retry Missing"
                        )
                    }

                    _uiState.update {
                        it.copy(
                            scenes = updatedScenes,
                            step3ScriptConfirmed = burmeseCount > 0,
                            audioTranslateState = AudioTranslateUiState.Completed(
                                partsCount = updatedScenes.size,
                                extractedCount = updatedScenes.count { p -> !p.extractedAudioPath.isNullOrBlank() }
                            )
                        )
                    }
                    if (missingNums.isEmpty()) {
                        emitToast("Converted all $burmeseCount/${updatedScenes.size} parts into Burmese voiceover!")
                    } else {
                        emitToast("Converted $burmeseCount/${updatedScenes.size} parts; tap Retry Missing Burmese Text for ${missingNums.size} remaining.")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected error in Step 3", e)
                _uiState.update {
                    it.copy(audioTranslateState = AudioTranslateUiState.Error(e.localizedMessage ?: "Unexpected Step 3 error"))
                }
            }
        }
    }

    fun retryMissingBurmeseTranslationInStep3() {
        val state = _uiState.value
        if (state.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(state.language))
            return
        }
        val sourceUri = state.selectedVideoUri ?: run {
            emitToast("Select a movie video in Step (1) first")
            return
        }
        if (state.maxUnlockedStep < 3) {
            emitToast(stepLockMessage(3, state.language))
            return
        }
        val missingScenes = state.scenes.filter { it.burmeseText.isBlank() }
        if (missingScenes.isEmpty()) {
            emitToast("All parts already have Burmese voiceover text")
            return
        }

        activeRenderJob?.cancel()
        voiceoverManager.stop()

        activeRenderJob = viewModelScope.launch {
            val projectKey = sourceUri.toString()
            _currentProjectKey.value = projectKey
            try {
                updateStateAndClampStep {
                    invalidateDubbingAndRender(
                        it.copy(
                            audioTranslateState = AudioTranslateUiState.Processing(
                                progressPercent = 8,
                                statusText = "Retrying Burmese translation for ${missingScenes.size} missing part(s)..."
                            )
                        )
                    )
                }

                val outcome = aiRepo.translatePartsToBurmeseVoiceoverResilient(
                    videoTitle = state.videoName,
                    scenes = missingScenes,
                    allScenesForContext = state.scenes,
                    sourceLanguage = state.sourceAudioLanguage,
                    parallelWorkers = state.parallelWorkers,
                    onBatchCompleted = { batchScripts, batchPct ->
                        val scaled = (10 + (batchPct * 0.89f)).toInt().coerceIn(10, 99)
                        _uiState.update { current ->
                            val updatedScenes = mergeBurmeseTranslationReplacingOriginal(
                                existingScenes = current.scenes,
                                translatedParts = batchScripts,
                                fallbackByIndex = false
                            )
                            current.copy(
                                scenes = updatedScenes,
                                audioTranslateState = if (current.audioTranslateState is AudioTranslateUiState.Processing) {
                                    AudioTranslateUiState.Processing(
                                        progressPercent = scaled,
                                        statusText = "Retrying missing Burmese scripts ($batchPct%)..."
                                    )
                                } else {
                                    current.audioTranslateState
                                }
                            )
                        }
                        viewModelScope.launch {
                            segmentRepo.updateBatchStatus(
                                projectKey = projectKey,
                                partNumbers = batchScripts.map { it.partNumber },
                                status = SegmentProcessingStatus.TRANSLATING,
                                progressPercent = 100,
                                stageMessage = "Burmese voiceover script ready"
                            )
                        }
                    }
                )

                val finalScenes = mergeBurmeseTranslationReplacingOriginal(
                    existingScenes = _uiState.value.scenes,
                    translatedParts = outcome.scripts,
                    fallbackByIndex = false
                )
                val burmeseCount = finalScenes.count { it.burmeseText.isNotBlank() }
                val stillMissing = finalScenes.filter { it.burmeseText.isBlank() }

                if (burmeseCount == 0) {
                    val errMsg = outcome.errorMessage ?: "Retry failed. Check network or Gemini API Key."
                    segmentRepo.updateBatchStatus(
                        projectKey = projectKey,
                        partNumbers = missingScenes.map { it.id },
                        status = SegmentProcessingStatus.FAILED,
                        progressPercent = 0,
                        stageMessage = errMsg
                    )
                    _uiState.update {
                        it.copy(
                            scenes = finalScenes,
                            audioTranslateState = AudioTranslateUiState.Error(errMsg)
                        )
                    }
                    emitToast(errMsg)
                } else {
                    if (outcome.scripts.isNotEmpty()) {
                        segmentRepo.updateBatchStatus(
                            projectKey = projectKey,
                            partNumbers = outcome.scripts.map { it.partNumber },
                            status = SegmentProcessingStatus.TRANSLATING,
                            progressPercent = 100,
                            stageMessage = "Burmese voiceover script ready"
                        )
                    }
                    if (stillMissing.isNotEmpty()) {
                        segmentRepo.updateBatchStatus(
                            projectKey = projectKey,
                            partNumbers = stillMissing.map { it.id },
                            status = SegmentProcessingStatus.FAILED,
                            progressPercent = 0,
                            stageMessage = outcome.errorMessage ?: "Timed out — tap Retry Missing"
                        )
                    }
                    _uiState.update {
                        it.copy(
                            scenes = finalScenes,
                            step3ScriptConfirmed = true,
                            audioTranslateState = AudioTranslateUiState.Completed(
                                partsCount = finalScenes.size,
                                extractedCount = finalScenes.count { p -> !p.extractedAudioPath.isNullOrBlank() }
                            )
                        )
                    }
                    if (stillMissing.isEmpty()) {
                        emitToast("All ${finalScenes.size} parts now have Burmese voiceover text!")
                    } else {
                        emitToast("Recovered ${outcome.scripts.size} part(s); ${stillMissing.size} still missing.")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Retry missing Step 3 Burmese error", e)
                val msg = e.localizedMessage ?: "Retry failed"
                _uiState.update { it.copy(audioTranslateState = AudioTranslateUiState.Error(msg)) }
                emitToast(msg)
            }
        }
    }

    fun retranscribeSinglePartInStep3(part: ScenePart) {
        val state = _uiState.value
        if (state.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(state.language))
            return
        }
        val sourceUri = state.selectedVideoUri ?: run {
            emitToast("Select a movie video in Step (1) first")
            return
        }
        if (state.maxUnlockedStep < 3) {
            emitToast(stepLockMessage(3, state.language))
            return
        }
        val projectKey = sourceUri.toString()
        val idx = state.scenes.indexOfFirst { it.id == part.id }
        val prevText = state.scenes.getOrNull(idx - 1)?.let { it.burmeseText.ifBlank { it.originalText } }.orEmpty()
        val nextText = state.scenes.getOrNull(idx + 1)?.let { it.burmeseText.ifBlank { it.originalText } }.orEmpty()

        viewModelScope.launch {
            _uiState.update { it.copy(retranscribingPartId = part.id) }
            try {
                var audioFile: File? = part.extractedAudioPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 44L }
                if (part.originalText.isBlank() && part.burmeseText.isBlank() && audioFile == null) {
                    segmentRepo.updateSegmentStatus(
                        projectKey = projectKey,
                        partNumber = part.id,
                        status = SegmentProcessingStatus.EXTRACTING_AUDIO,
                        progressPercent = 35,
                        stageMessage = "Extracting audio clip..."
                    )
                    val audioDir = File(appContext.cacheDir, "extracted_audio")
                    audioFile = SegmentAudioPrepService.extractSinglePartAudioSafe(
                        context = appContext,
                        sourceUri = sourceUri,
                        part = part,
                        outputDir = audioDir
                    )
                }
                segmentRepo.updateSegmentStatus(
                    projectKey = projectKey,
                    partNumber = part.id,
                    status = SegmentProcessingStatus.TRANSLATING,
                    progressPercent = 65,
                    stageMessage = "Converting Part #${part.id} to Burmese voiceover..."
                )
                val result = aiRepo.translateSinglePartToBurmeseVoiceover(
                    videoTitle = state.videoName,
                    part = part,
                    previousPartText = prevText,
                    nextPartText = nextText,
                    audioFile = audioFile,
                    sourceLanguage = state.sourceAudioLanguage
                )
                result.onSuccess { script ->
                    segmentRepo.updateSegmentStatus(
                        projectKey = projectKey,
                        partNumber = part.id,
                        status = SegmentProcessingStatus.TRANSLATING,
                        progressPercent = 100,
                        stageMessage = "Burmese voiceover script ready"
                    )
                    updateStateAndClampStep { current ->
                        val updated = current.scenes.map { existing ->
                            if (existing.id == part.id) {
                                existing.copy(
                                    originalText = "",
                                    burmeseText = script.burmeseNarration.ifBlank { existing.burmeseText },
                                    extractedAudioPath = audioFile?.absolutePath ?: existing.extractedAudioPath
                                )
                            } else {
                                existing
                            }
                        }
                        val hasBurmese = updated.any { it.burmeseText.isNotBlank() }
                        invalidateDubbingAndRender(
                            current.copy(
                                scenes = updated,
                                step3ScriptConfirmed = hasBurmese,
                                retranscribingPartId = null
                            )
                        )
                    }
                    emitToast("Converted Part #${part.id} to Burmese voiceover!")
                }.onFailure { err ->
                    val errMsg = err.localizedMessage ?: "Error"
                    segmentRepo.updateSegmentStatus(
                        projectKey = projectKey,
                        partNumber = part.id,
                        status = SegmentProcessingStatus.FAILED,
                        progressPercent = 0,
                        stageMessage = errMsg
                    )
                    _uiState.update { it.copy(retranscribingPartId = null) }
                    emitToast("Part #${part.id} failed: $errMsg")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(retranscribingPartId = null) }
                emitToast("Conversion failed: ${e.localizedMessage ?: "Error"}")
            }
        }
    }

    fun toggleAutoVideoSpeedSync(enabled: Boolean) {
        val state = _uiState.value
        if (state.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(state.language))
            return
        }
        _uiState.update { it.copy(autoVideoSpeedSyncEnabled = enabled) }
    }

    fun setPartManualVideoSpeed(partId: Int, manualSpeed: Float?) {
        val state = _uiState.value
        if (state.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(state.language))
            return
        }
        val clamped = manualSpeed?.coerceIn(MIN_VIDEO_SPEED, MAX_VIDEO_SPEED)
        _uiState.update { current ->
            current.copy(
                scenes = current.scenes.map { part ->
                    if (part.id == partId) part.copy(manualVideoSpeed = clamped) else part
                }
            )
        }
    }

    fun applySpeedAndRedubSinglePart(partId: Int, manualSpeed: Float?) {
        val state = _uiState.value
        if (state.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(state.language))
            return
        }
        val sourceUri = state.selectedVideoUri
        if (sourceUri == null) {
            emitToast("Select a movie video in Step (1) first")
            return
        }
        val targetIndex = state.scenes.indexOfFirst { it.id == partId }
        if (targetIndex < 0) return

        val clampedManual = manualSpeed?.coerceIn(MIN_VIDEO_SPEED, MAX_VIDEO_SPEED)
        activeRenderJob?.cancel()
        voiceoverManager.stop()
        if (dubbedPreviewPlayer.isPlaying) {
            dubbedPreviewPlayer.pause()
        }

        activeRenderJob = viewModelScope.launch {
            var rawWavTarget: File? = null
            var masteredWavTarget: File? = null
            try {
                _uiState.update { current ->
                    current.copy(
                        redubbingPartId = partId,
                        perPartRenderPercent = current.perPartRenderPercent + (partId to 5),
                        scenes = current.scenes.map { p ->
                            if (p.id == partId) p.copy(manualVideoSpeed = clampedManual) else p
                        }
                    )
                }

                val workingPart = _uiState.value.scenes[targetIndex]
                val workingWithBgm = if (state.audioMixSettings.originalBgmPercent > 0 &&
                    (workingPart.extractedAudioPath.isNullOrBlank() || !File(workingPart.extractedAudioPath).exists())
                ) {
                    val bgmDir = File(appContext.cacheDir, "extracted_audio")
                    val prepped = SegmentAudioPrepService.ensureAudioForPerPartDubbing(
                        context = appContext,
                        sourceUri = sourceUri,
                        scenes = _uiState.value.scenes,
                        outputDir = bgmDir
                    )
                    _uiState.update { it.copy(scenes = prepped) }
                    prepped[targetIndex]
                } else {
                    workingPart
                }

                val script = workingWithBgm.burmeseText.ifBlank { workingWithBgm.originalText }.trim()
                val segments = workingWithBgm.sourceSegments.ifEmpty {
                    listOf(TimeRangeMs(workingWithBgm.startSec * 1000L, workingWithBgm.endSec * 1000L))
                }
                val partTotalMs = segments.sumOf { it.durationMs }.coerceAtLeast(1000L)
                val timestamp = System.currentTimeMillis()
                rawWavTarget = File(appContext.cacheDir, "exports/narration_p${partId}_$timestamp.wav").apply {
                    parentFile?.mkdirs()
                }
                val synthRes = if (script.isNotEmpty()) {
                    voiceoverManager.synthesizeToWavDetailed(
                        text = script,
                        persona = state.selectedVoice,
                        rate = state.voiceRate,
                        outputFile = rawWavTarget
                    )
                } else {
                    null
                }
                val synthesizedWav = synthRes?.file
                val speechMs = voiceoverManager.measureTrimmedSpeechDurationMs(synthesizedWav)

                val preSplitFile = workingWithBgm.splitVideoPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
                val renderSourceUri = if (preSplitFile != null) Uri.fromFile(preSplitFile) else sourceUri
                val renderSegments = if (preSplitFile != null) emptyList() else segments
                val measuredSplitMs = if (preSplitFile != null) {
                    VideoStudioEngine.readMediaDurationMs(appContext, renderSourceUri)
                } else {
                    0L
                }
                val basePartMs = if (measuredSplitMs >= 500L) measuredSplitMs else partTotalMs
                val syncPlan = VoiceoverManager.computePartSyncPlan(
                    sourceVideoDurationMs = basePartMs,
                    narrationDurationMs = speechMs,
                    autoSyncEnabled = _uiState.value.autoVideoSpeedSyncEnabled,
                    manualSpeedOverride = clampedManual
                )

                val origAudioFile = workingWithBgm.extractedAudioPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 44L }
                masteredWavTarget = File(appContext.cacheDir, "exports/master_p${partId}_$timestamp.wav")
                val syncedAudioWav = voiceoverManager.masterPartAudioWav(
                    narrationWavFile = synthesizedWav,
                    originalAudioWavFile = origAudioFile,
                    targetDurationMs = syncPlan.outputDurationMs,
                    mixSettings = state.audioMixSettings,
                    outputFile = masteredWavTarget
                )

                val baseName = state.videoName.substringBeforeLast('.').ifBlank { "HMA_Movie_Recap" }
                val outFileName = "${baseName}_Part${partId}_Dubbed_${timestamp}.mp4"
                val outputFile = File(appContext.cacheDir, "exports/$outFileName")

                val renderResult = VideoStudioEngine.renderMp4PartSuspend(
                    context = appContext,
                    sourceUri = renderSourceUri,
                    segments = renderSegments,
                    aspectPreset = state.aspectPreset,
                    fitMode = state.screenFitMode,
                    blurConfig = state.blurConfig,
                    narrationWavFile = syncedAudioWav,
                    outputFile = outputFile,
                    targetDurationMs = syncPlan.outputDurationMs,
                    videoSpeedFactor = syncPlan.speedFactor,
                    onProgress = { pct ->
                        _uiState.update { current ->
                            current.copy(perPartRenderPercent = current.perPartRenderPercent + (partId to pct))
                        }
                    }
                )

                val file = renderResult.getOrElse { err ->
                    val msg = err.localizedMessage ?: "Failed re-dubbing Part $partId"
                    _uiState.update { it.copy(redubbingPartId = null) }
                    emitToast(msg)
                    return@launch
                }

                val mb = String.format(Locale.US, "%.2f MB", file.length() / (1024.0 * 1024.0))
                val shareUri = VideoStudioEngine.getShareableFileUri(appContext, file)
                val activeDurationSec = kotlin.math.round(syncPlan.outputDurationMs / 1000.0).toLong().coerceAtLeast(1L)
                val newPart = RenderedMp4Part(
                    partNumber = partId,
                    durationSec = activeDurationSec,
                    timeRangeLabel = "${workingWithBgm.startFormatted}-${workingWithBgm.endFormatted}",
                    narrationText = script.ifBlank { "Part #$partId" },
                    outputUri = shareUri,
                    filePath = file.absolutePath,
                    fileName = outFileName,
                    fileSizeMb = mb,
                    videoSpeed = syncPlan.speedFactor,
                    isAutoSpeedSynced = syncPlan.isAutoSynced,
                    usedGeminiTts = synthRes?.usedGeminiAi ?: true
                )

                val updatedDubbed = (_uiState.value.dubbedParts.filterNot { it.partNumber == partId } + newPart)
                    .sortedBy { it.partNumber }
                val newIdx = updatedDubbed.indexOfFirst { it.partNumber == partId }.coerceAtLeast(0)

                dubbedPreviewPlayer.setMediaItem(MediaItem.fromUri(newPart.outputUri))
                dubbedPreviewPlayer.prepare()
                dubbedPreviewPlayer.play()

                _uiState.update { current ->
                    current.copy(
                        redubbingPartId = null,
                        scenes = current.scenes.map { p ->
                            if (p.id == partId) {
                                p.copy(
                                    manualVideoSpeed = clampedManual,
                                    appliedVideoSpeed = syncPlan.speedFactor,
                                    narrationDurationMs = speechMs
                                )
                            } else {
                                p
                            }
                        },
                        dubbedParts = updatedDubbed,
                        activeDubbedPreviewIndex = newIdx,
                        perPartRenderPercent = current.perPartRenderPercent + (partId to 100),
                        dubbingState = DubbingUiState.Completed(updatedDubbed.size),
                        renderState = RenderUiState.Idle,
                        showRenderCompletedModal = false
                    )
                }
                emitToast("Part #$partId synced at ${"%.2f".format(syncPlan.speedFactor)}x (${activeDurationSec}s)")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(redubbingPartId = null) }
                emitToast(e.localizedMessage ?: "Failed updating speed for Part #$partId")
            } finally {
                rawWavTarget?.delete()
                masteredWavTarget?.delete()
            }
        }
    }

    // STEP 4: Dub Burmese voiceover onto all 20s parts (or resume unfinished parts only) for preview & saving
    fun runStep4DubAllParts(resumeMissingOnly: Boolean = false) {
        val state = _uiState.value
        if (state.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(state.language))
            return
        }
        val sourceUri = state.selectedVideoUri
        if (sourceUri == null) {
            emitToast("Select a movie video in Step (1) first")
            _uiState.update { it.copy(studioStep = 1) }
            return
        }
        if (state.maxUnlockedStep < 4) {
            emitToast(stepLockMessage(4, state.language))
            return
        }

        activeRenderJob?.cancel()
        voiceoverManager.stop()

        activeRenderJob = viewModelScope.launch {
            try {
                updateStateAndClampStep {
                    val base = if (resumeMissingOnly) {
                        it.copy(
                            renderState = RenderUiState.Idle,
                            activeStep5PreviewPartNum = null,
                            showRenderCompletedModal = false,
                            lastSavedMoviesUri = ""
                        )
                    } else {
                        invalidateDubbingAndRender(it)
                    }
                    base.copy(
                        dubbingState = DubbingUiState.Dubbing(
                            progressPercent = 2,
                            statusText = if (resumeMissingOnly) {
                                "Checking unfinished parts to resume dubbing..."
                            } else {
                                "Preparing Burmese voiceover dubbing..."
                            }
                        )
                    )
                }

                val scenesToDub = ensureSegmentedScenes(sourceUri, state) { splitMsg ->
                    _uiState.update { current ->
                        if (current.dubbingState is DubbingUiState.Dubbing) {
                            current.copy(
                                dubbingState = DubbingUiState.Dubbing(
                                    progressPercent = 2,
                                    statusText = splitMsg
                                )
                            )
                        } else {
                            current
                        }
                    }
                }
                val dubbed = dubAllPartsSuspend(
                    sourceUri = sourceUri,
                    scenes = scenesToDub,
                    progressMode = DubProgressMode.STEP4,
                    preserveExistingDubbed = resumeMissingOnly
                ) ?: return@launch

                dubbed.firstOrNull()?.let { firstPart ->
                    dubbedPreviewPlayer.setMediaItem(MediaItem.fromUri(firstPart.outputUri))
                    dubbedPreviewPlayer.prepare()
                }

                _uiState.update {
                    it.copy(
                        dubbedParts = dubbed,
                        activeDubbedPreviewIndex = 0,
                        dubbingState = DubbingUiState.Completed(dubbed.size)
                    )
                }
                emitToast(
                    if (resumeMissingOnly) {
                        "Completed remaining parts — ${dubbed.size} dubbed parts ready!"
                    } else {
                        "Dubbed all ${dubbed.size} × 20s parts! Preview or save in Step 4."
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected error in Step 4", e)
                _uiState.update {
                    it.copy(dubbingState = DubbingUiState.Error(e.localizedMessage ?: "Unexpected dubbing error"))
                }
            }
        }
    }

    fun selectDubbedPartInStep4(index: Int) {
        val parts = _uiState.value.dubbedParts
        if (parts.isEmpty()) return
        val safeIdx = index.coerceIn(0, parts.size - 1)
        if (safeIdx == _uiState.value.activeDubbedPreviewIndex &&
            dubbedPreviewPlayer.playbackState != Player.STATE_IDLE
        ) {
            if (dubbedPreviewPlayer.isPlaying) {
                dubbedPreviewPlayer.pause()
            } else {
                dubbedPreviewPlayer.play()
            }
            return
        }
        val target = parts[safeIdx]
        dubbedPreviewPlayer.setMediaItem(MediaItem.fromUri(target.outputUri))
        dubbedPreviewPlayer.prepare()
        dubbedPreviewPlayer.play()
        _uiState.update { it.copy(activeDubbedPreviewIndex = safeIdx) }
    }

    fun previewDubbedPartOnStep5(index: Int) {
        val parts = _uiState.value.dubbedParts
        if (parts.isEmpty()) return
        val safeIdx = index.coerceIn(0, parts.size - 1)
        val target = parts[safeIdx]
        renderedPlayer.setMediaItem(MediaItem.fromUri(target.outputUri))
        renderedPlayer.prepare()
        renderedPlayer.play()
        _uiState.update { it.copy(activeStep5PreviewPartNum = target.partNumber) }
        emitToast("Previewing Part #${target.partNumber}")
    }

    fun playFullCombinedMovieOnStep5() {
        val completed = _uiState.value.renderState as? RenderUiState.Completed ?: return
        renderedPlayer.setMediaItem(MediaItem.fromUri(completed.outputUri))
        renderedPlayer.prepare()
        renderedPlayer.play()
        _uiState.update { it.copy(activeStep5PreviewPartNum = null) }
    }

    fun saveDubbedPartToMovies(part: RenderedMp4Part) {
        viewModelScope.launch {
            val result = VideoStudioEngine.saveMp4ToMovies(
                context = appContext,
                sourceFile = File(part.filePath),
                displayName = part.fileName
            )
            result.onSuccess {
                emitToast("Saved Part #${part.partNumber} to Movies/HMA Movie Recap/${part.fileName}")
            }.onFailure { err ->
                emitToast("Save failed: ${err.localizedMessage ?: "Error"}")
            }
        }
    }

    // STEP 5: Combine all Burmese-dubbed 20s parts into 1 single final MP4
    fun startRenderMp4() {
        val state = _uiState.value
        if (state.isActiveJobRunning) {
            emitToast(activeJobBlockedMessage(state.language))
            return
        }
        val sourceUri = state.selectedVideoUri
        if (sourceUri == null) {
            emitToast("Select a movie video in Step (1) first")
            _uiState.update { it.copy(studioStep = 1) }
            return
        }
        if (state.maxUnlockedStep < 5) {
            emitToast(stepLockMessage(5, state.language))
            return
        }

        activeRenderJob?.cancel()
        voiceoverManager.stop()
        if (dubbedPreviewPlayer.isPlaying) {
            dubbedPreviewPlayer.pause()
        }

        activeRenderJob = viewModelScope.launch {
            try {
                _uiState.update {
                    it.copy(
                        studioStep = 5,
                        renderState = RenderUiState.Rendering(
                            progressPercent = 2,
                            statusText = "Preparing Burmese-dubbed parts to combine..."
                        )
                    )
                }

                val scenesToRender = ensureSegmentedScenes(sourceUri, state) { splitMsg ->
                    _uiState.update { current ->
                        if (current.renderState is RenderUiState.Rendering) {
                            current.copy(
                                renderState = RenderUiState.Rendering(
                                    progressPercent = 2,
                                    statusText = splitMsg
                                )
                            )
                        } else {
                            current
                        }
                    }
                }
                val currentDubbed = _uiState.value.dubbedParts
                val hasValidDubbedParts = currentDubbed.isNotEmpty() &&
                    currentDubbed.size == scenesToRender.size &&
                    currentDubbed.all { File(it.filePath).exists() }

                val partsToCombine = if (hasValidDubbedParts) {
                    currentDubbed
                } else {
                    val freshDubbed = dubAllPartsSuspend(
                        sourceUri = sourceUri,
                        scenes = scenesToRender,
                        progressMode = DubProgressMode.STEP5,
                        preserveExistingDubbed = currentDubbed.isNotEmpty()
                    ) ?: return@launch
                    _uiState.update {
                        it.copy(
                            dubbedParts = freshDubbed,
                            dubbingState = DubbingUiState.Completed(freshDubbed.size)
                        )
                    }
                    freshDubbed
                }

                val baseName = state.videoName.substringBeforeLast('.').ifBlank { "HMA_Movie_Recap" }
                val combinedFileName = "${baseName}_Burmese_Recap_${System.currentTimeMillis()}.mp4"
                val combinedOutputFile = File(appContext.cacheDir, "exports/$combinedFileName")
                val partFiles = partsToCombine.map { File(it.filePath) }
                val progressFloor = if (hasValidDubbedParts) 5 else 70

                _uiState.update {
                    it.copy(
                        renderState = RenderUiState.Rendering(
                            progressPercent = progressFloor,
                            statusText = "Combining ${partFiles.size} dubbed part(s) into 1 final MP4..."
                        )
                    )
                }

                val concatResult = VideoStudioEngine.concatenateMp4PartsSuspend(
                    context = appContext,
                    partFiles = partFiles,
                    outputFile = combinedOutputFile,
                    onProgress = { pct ->
                        val scaled = progressFloor + ((pct / 100f) * (99 - progressFloor)).toInt()
                        _uiState.update { current ->
                            if (current.renderState is RenderUiState.Rendering) {
                                current.copy(
                                    renderState = RenderUiState.Rendering(
                                        progressPercent = scaled.coerceIn(progressFloor, 99),
                                        statusText = "Combining ${partFiles.size} dubbed part(s) into 1 final MP4 ($pct%)..."
                                    )
                                )
                            } else {
                                current
                            }
                        }
                    }
                )

                val finalFile = concatResult.getOrElse { err ->
                    val msg = err.localizedMessage ?: "Failed combining dubbed MP4 parts"
                    _uiState.update { it.copy(renderState = RenderUiState.Error(msg)) }
                    emitToast("Combine failed: $msg")
                    return@launch
                }

                val mb = String.format(Locale.US, "%.2f MB", finalFile.length() / (1024.0 * 1024.0))
                val shareUri = VideoStudioEngine.getShareableFileUri(appContext, finalFile)
                val totalDurationSec = partsToCombine.sumOf { it.durationSec }.coerceAtLeast(1L)

                renderedPlayer.volume = 1f
                renderedPlayer.setMediaItem(MediaItem.fromUri(shareUri))
                renderedPlayer.prepare()

                _uiState.update {
                    it.copy(
                        renderState = RenderUiState.Completed(
                            outputUri = shareUri,
                            filePath = finalFile.absolutePath,
                            fileName = combinedFileName,
                            fileSizeMb = mb,
                            partsCount = partsToCombine.size,
                            totalDurationSec = totalDurationSec
                        ),
                        isRenderedMuted = false,
                        activeStep5PreviewPartNum = null,
                        showRenderCompletedModal = true
                    )
                }
                emitToast("Combined ${partsToCombine.size} Burmese-dubbed parts into 1 final MP4!")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected error during combine MP4", e)
                val msg = e.localizedMessage ?: "Unexpected render error"
                _uiState.update { it.copy(renderState = RenderUiState.Error(msg)) }
            }
        }
    }

    private suspend fun ensureSegmentedScenes(
        sourceUri: Uri,
        state: StudioUiState,
        onStatus: (String) -> Unit = {}
    ): List<ScenePart> {
        val alreadySplit = state.scenes.isNotEmpty() &&
            state.scenes.none { it.sourceSegments.isEmpty() } &&
            state.scenes.all { !it.splitVideoPath.isNullOrBlank() && File(it.splitVideoPath).exists() }
        if (alreadySplit) {
            return state.scenes
        }
        onStatus("Scanning ≥3s silent gaps...")
        val durationMs = state.totalPlaybackMs.takeIf { it > 0L }
            ?: (state.videoDurationSec.coerceAtLeast(10L) * 1000L)
        val plan = Media3TransformerPipeline.detectSilenceAndPlan20sSegments(
            context = appContext,
            uri = sourceUri,
            durationMs = durationMs,
            minSilenceMs = 3000L,
            chunkMs = DEFAULT_SCENE_CHUNK_SEC * 1000L,
            onProgress = { pct -> onStatus("Scanning ≥3s silent gaps ($pct%)...") }
        )
        val splitDir = File(appContext.cacheDir, "split_parts")
        val splitResult = Media3TransformerPipeline.splitVideoInto20sSegments(
            context = appContext,
            sourceUri = sourceUri,
            partChunks = plan.partChunks,
            outputDir = splitDir,
            onProgress = { pct, cur, tot -> onStatus("Splitting 20s clip $cur/$tot ($pct%)...") }
        )
        val splitFiles = splitResult.getOrNull().orEmpty()
        return plan.partChunks.mapIndexed { idx, segs ->
            val existing = state.scenes.getOrNull(idx)
            val startSec = (segs.firstOrNull()?.startMs ?: 0L) / 1000L
            val endSec = ((segs.lastOrNull()?.endMs ?: ((startSec + 1L) * 1000L)) / 1000L)
                .coerceAtLeast(startSec + 1L)
            ScenePart(
                id = idx + 1,
                startSec = startSec,
                endSec = endSec,
                originalText = existing?.originalText.orEmpty(),
                burmeseText = existing?.burmeseText.orEmpty(),
                sourceSegments = segs,
                splitVideoPath = splitFiles.getOrNull(idx)?.absolutePath,
                extractedAudioPath = existing?.extractedAudioPath
            )
        }.also { updated ->
            _uiState.update { it.copy(scenes = updated) }
            val projectKey = sourceUri.toString()
            _currentProjectKey.value = projectKey
            segmentRepo.syncProjectSegments(
                projectKey = projectKey,
                movieTitle = state.videoName,
                scenes = updated,
                resetExistingStatus = true
            )
        }
    }

    private enum class DubProgressMode { STEP4, STEP5 }

    private suspend fun dubAllPartsSuspend(
        sourceUri: Uri,
        scenes: List<ScenePart>,
        progressMode: DubProgressMode,
        preserveExistingDubbed: Boolean = false
    ): List<RenderedMp4Part>? {
        val state = _uiState.value
        val baseName = state.videoName.substringBeforeLast('.').ifBlank { "HMA_Movie_Recap" }
        val (keptDubbedParts, pendingScenes) = if (preserveExistingDubbed) {
            filterUnfinishedDubScenes(scenes, state.dubbedParts)
        } else {
            emptyList<RenderedMp4Part>() to scenes
        }
        val preservedPaths = keptDubbedParts.map { it.filePath }.toSet()
        val dubbedMap = keptDubbedParts.associateBy { it.partNumber }.toMutableMap()

        if (pendingScenes.isEmpty() && dubbedMap.size == scenes.size) {
            return dubbedMap.values.sortedBy { it.partNumber }
        }

        val totalParts = pendingScenes.size.coerceAtLeast(1)
        val timestamp = System.currentTimeMillis()
        val exportsDir = File(appContext.cacheDir, "exports").apply { mkdirs() }
        exportsDir.listFiles()?.forEach { old ->
            if (old.isFile &&
                old.absolutePath !in preservedPaths &&
                (old.name.endsWith(".wav") || old.name.contains("_Dubbed_") || old.name.startsWith("concat_stage"))
            ) {
                old.delete()
            }
        }

        // Ensure original audio clips exist if Auto-Ducking / Original BGM bed is enabled
        val workingPendingScenes = if (state.audioMixSettings.originalBgmPercent > 0 &&
            pendingScenes.any { it.extractedAudioPath.isNullOrBlank() || !File(it.extractedAudioPath).exists() }
        ) {
            if (progressMode == DubProgressMode.STEP5) {
                _uiState.update {
                    it.copy(renderState = RenderUiState.Rendering(2, "Extracting movie BGM/SFX tracks for Auto-Ducking mix..."))
                }
            } else {
                _uiState.update {
                    it.copy(dubbingState = DubbingUiState.Dubbing(2, "Extracting movie BGM/SFX tracks for Auto-Ducking mix..."))
                }
            }
            val bgmDir = File(appContext.cacheDir, "extracted_audio")
            val preppedAll = SegmentAudioPrepService.ensureAudioForPerPartDubbing(
                context = appContext,
                sourceUri = sourceUri,
                scenes = scenes,
                outputDir = bgmDir
            )
            _uiState.update { it.copy(scenes = preppedAll) }
            val byId = preppedAll.associateBy { it.id }
            pendingScenes.map { p -> byId[p.id] ?: p }
        } else {
            pendingScenes
        }

        val projectKey = sourceUri.toString()
        _currentProjectKey.value = projectKey
        var notifiedFallback = false
        var lastDubProgressPct = -1
        for ((index, part) in workingPendingScenes.withIndex()) {
            val partNum = part.id
            val script = part.burmeseText.ifBlank { part.originalText }.trim()
            val segments = part.sourceSegments.ifEmpty {
                listOf(TimeRangeMs(part.startSec * 1000L, part.endSec * 1000L))
            }
            val partTotalMs = segments.sumOf { it.durationMs }.coerceAtLeast(1000L)

            segmentRepo.updateSegmentStatus(
                projectKey = projectKey,
                partNumber = partNum,
                status = SegmentProcessingStatus.DUBBING,
                progressPercent = 10,
                stageMessage = "Synthesizing Burmese voiceover..."
            )
            lastDubProgressPct = 10

            if (progressMode == DubProgressMode.STEP5) {
                val pct = ((index.toFloat() / totalParts) * 68f).toInt().coerceIn(3, 68)
                _uiState.update {
                    it.copy(
                        renderState = RenderUiState.Rendering(
                            progressPercent = pct,
                            statusText = "Synthesizing & mastering Burmese audio for Part #$partNum (${index + 1}/$totalParts)..."
                        )
                    )
                }
            } else {
                val pct = ((index.toFloat() / totalParts) * 100f).toInt().coerceIn(2, 95)
                _uiState.update {
                    it.copy(
                        dubbingState = DubbingUiState.Dubbing(
                            progressPercent = pct,
                            statusText = "Synthesizing & mastering Burmese audio for Part #$partNum (${index + 1}/$totalParts)..."
                        )
                    )
                }
            }

            val rawWavTarget = File(appContext.cacheDir, "exports/narration_p${partNum}_$timestamp.wav")
            rawWavTarget.parentFile?.mkdirs()
            if (index > 0 && script.isNotEmpty()) {
                delay(180L)
            }
            val synthRes = if (script.isNotEmpty()) {
                voiceoverManager.synthesizeToWavDetailed(
                    text = script,
                    persona = state.selectedVoice,
                    rate = state.voiceRate,
                    outputFile = rawWavTarget
                )
            } else {
                null
            }
            if (synthRes != null && !synthRes.usedGeminiAi && synthRes.file != null && !notifiedFallback) {
                notifiedFallback = true
                val modeNote = if (synthRes.usedMaleDspShift) "Device TTS Male Shifted" else "Device TTS fallback"
                emitToast("Gemini AI voice unavailable (${synthRes.failureReason ?: "Offline"}); using $modeNote")
            }
            val synthesizedWav = synthRes?.file
            val speechMs = voiceoverManager.measureTrimmedSpeechDurationMs(synthesizedWav)

            val preSplitFile = part.splitVideoPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
            val renderSourceUri = if (preSplitFile != null) Uri.fromFile(preSplitFile) else sourceUri
            val renderSegments = if (preSplitFile != null) emptyList() else segments
            val measuredSplitMs = if (preSplitFile != null) {
                VideoStudioEngine.readMediaDurationMs(appContext, renderSourceUri)
            } else {
                0L
            }
            val basePartMs = if (measuredSplitMs >= 500L) measuredSplitMs else partTotalMs
            val syncPlan = VoiceoverManager.computePartSyncPlan(
                sourceVideoDurationMs = basePartMs,
                narrationDurationMs = speechMs,
                autoSyncEnabled = _uiState.value.autoVideoSpeedSyncEnabled,
                manualSpeedOverride = part.manualVideoSpeed
            )

            _uiState.update { current ->
                current.copy(
                    scenes = current.scenes.map { sc ->
                        if (sc.id == part.id) {
                            sc.copy(
                                appliedVideoSpeed = syncPlan.speedFactor,
                                narrationDurationMs = speechMs
                            )
                        } else {
                            sc
                        }
                    }
                )
            }

            val origAudioFile = part.extractedAudioPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 44L }
            val masteredWavTarget = File(appContext.cacheDir, "exports/master_p${partNum}_$timestamp.wav")
            val syncedAudioWav = voiceoverManager.masterPartAudioWav(
                narrationWavFile = synthesizedWav,
                originalAudioWavFile = origAudioFile,
                targetDurationMs = syncPlan.outputDurationMs,
                mixSettings = state.audioMixSettings,
                outputFile = masteredWavTarget
            )

            val outFileName = "${baseName}_Part${partNum}_Dubbed_${timestamp}.mp4"
            val outputFile = File(appContext.cacheDir, "exports/$outFileName")

            val renderResult = VideoStudioEngine.renderMp4PartSuspend(
                context = appContext,
                sourceUri = renderSourceUri,
                segments = renderSegments,
                aspectPreset = state.aspectPreset,
                fitMode = state.screenFitMode,
                blurConfig = state.blurConfig,
                narrationWavFile = syncedAudioWav,
                outputFile = outputFile,
                targetDurationMs = syncPlan.outputDurationMs,
                videoSpeedFactor = syncPlan.speedFactor,
                onProgress = { partPct ->
                    if (partPct >= lastDubProgressPct + 20) {
                        lastDubProgressPct = partPct
                        viewModelScope.launch {
                            segmentRepo.updateSegmentStatus(
                                projectKey = projectKey,
                                partNumber = partNum,
                                status = SegmentProcessingStatus.DUBBING,
                                progressPercent = partPct,
                                stageMessage = "Rendering dubbed MP4 ($partPct%)..."
                            )
                        }
                    }
                    if (progressMode == DubProgressMode.STEP5) {
                        val overall = (((index + partPct / 100f) / totalParts) * 68f).toInt().coerceIn(3, 68)
                        _uiState.update { current ->
                            if (current.renderState is RenderUiState.Rendering) {
                                current.copy(
                                    perPartRenderPercent = current.perPartRenderPercent + (partNum to partPct),
                                    renderState = RenderUiState.Rendering(
                                        progressPercent = overall,
                                        statusText = "Rendering Part #$partNum ($partPct%)..."
                                    )
                                )
                            } else {
                                current
                            }
                        }
                    } else {
                        val overall = (((index + partPct / 100f) / totalParts) * 100f).toInt().coerceIn(3, 99)
                        _uiState.update { current ->
                            if (current.dubbingState is DubbingUiState.Dubbing) {
                                current.copy(
                                    perPartRenderPercent = current.perPartRenderPercent + (partNum to partPct),
                                    dubbingState = DubbingUiState.Dubbing(
                                        progressPercent = overall,
                                        statusText = "Syncing Video (${"%.2f".format(syncPlan.speedFactor)}x) Part #$partNum (${index + 1}/$totalParts)..."
                                    )
                                )
                            } else {
                                current
                            }
                        }
                    }
                }
            )

            val file = renderResult.getOrElse { err ->
                rawWavTarget.delete()
                masteredWavTarget.delete()
                val msg = err.localizedMessage ?: "Failed dubbing Part #$partNum"
                segmentRepo.updateSegmentStatus(
                    projectKey = projectKey,
                    partNumber = partNum,
                    status = SegmentProcessingStatus.FAILED,
                    progressPercent = 0,
                    stageMessage = msg
                )
                if (progressMode == DubProgressMode.STEP5) {
                    _uiState.update { it.copy(renderState = RenderUiState.Error(msg)) }
                } else {
                    _uiState.update { it.copy(dubbingState = DubbingUiState.Error(msg)) }
                }
                emitToast("Dubbing stopped on Part #$partNum ($msg). Tap Resume Missing Parts to continue.")
                return null
            }

            rawWavTarget.delete()
            masteredWavTarget.delete()

            val mb = String.format(Locale.US, "%.2f MB", file.length() / (1024.0 * 1024.0))
            segmentRepo.updateSegmentStatus(
                projectKey = projectKey,
                partNumber = partNum,
                status = SegmentProcessingStatus.COMPLETED,
                progressPercent = 100,
                stageMessage = "Dubbed MP4 ready (${"%.2f".format(syncPlan.speedFactor)}x • $mb)"
            )
            val shareUri = VideoStudioEngine.getShareableFileUri(appContext, file)
            val activeDurationSec = kotlin.math.round(syncPlan.outputDurationMs / 1000.0).toLong().coerceAtLeast(1L)

            val renderedPart = RenderedMp4Part(
                partNumber = partNum,
                durationSec = activeDurationSec,
                timeRangeLabel = "${part.startFormatted}-${part.endFormatted}",
                narrationText = script.ifBlank { "Part #$partNum" },
                outputUri = shareUri,
                filePath = file.absolutePath,
                fileName = outFileName,
                fileSizeMb = mb,
                videoSpeed = syncPlan.speedFactor,
                isAutoSpeedSynced = syncPlan.isAutoSynced,
                usedGeminiTts = synthRes?.usedGeminiAi ?: true
            )
            dubbedMap[partNum] = renderedPart
            _uiState.update { current ->
                current.copy(
                    dubbedParts = dubbedMap.values.sortedBy { it.partNumber },
                    perPartRenderPercent = current.perPartRenderPercent + (partNum to 100)
                )
            }
        }
        return dubbedMap.values.sortedBy { it.partNumber }
    }

    fun shareCombinedMp4(onShareUri: (Uri, String) -> Unit) {
        val completed = _uiState.value.renderState as? RenderUiState.Completed
        if (completed == null) {
            emitToast("Assemble the final MP4 first")
            return
        }
        onShareUri(completed.outputUri, completed.fileName)
    }

    fun saveCombinedMp4ToMovies() {
        val completed = _uiState.value.renderState as? RenderUiState.Completed
        if (completed == null) {
            emitToast("Combine dubbed parts into MP4 first")
            return
        }
        viewModelScope.launch {
            val result = VideoStudioEngine.saveMp4ToMovies(
                context = appContext,
                sourceFile = File(completed.filePath),
                displayName = completed.fileName
            )
            result.onSuccess { savedUri ->
                _uiState.update { it.copy(lastSavedMoviesUri = savedUri.toString()) }
                emitToast("Saved combined MP4 to Movies/HMA Movie Recap/${completed.fileName}")
            }.onFailure { err ->
                emitToast("Save failed: ${err.localizedMessage ?: "Error"}")
            }
        }
    }

    fun saveCurrentProjectToHistory() {
        val state = _uiState.value
        val completed = state.renderState as? RenderUiState.Completed
        val baseName = state.videoName.substringBeforeLast('.').ifBlank { "Movie_Recap" }
        val title = completed?.fileName ?: "${baseName}_Burmese_Recap.mp4"
        val dateStr = SimpleDateFormat("MMM dd, yyyy • hh:mm a", Locale.getDefault()).format(Date())
        val srt = VideoStudioEngine.buildSrtContent(state.scenes)
        val uriString = state.lastSavedMoviesUri.ifBlank { completed?.outputUri?.toString().orEmpty() }

        viewModelScope.launch {
            historyRepo.saveExport(
                ExportHistoryEntity(
                    title = title,
                    aspectLabel = state.aspectPreset.label,
                    voiceLabel = state.selectedVoice.label,
                    partsCount = completed?.partsCount ?: state.scenes.size,
                    fileSizeLabel = completed?.fileSizeMb ?: "Preset",
                    outputUriString = uriString,
                    srtContent = srt,
                    createdAtFormatted = dateStr
                )
            )
            emitToast("Saved project to History")
            switchTab(AppTab.HISTORY)
        }
    }

    fun exportSrtAndShare(onShareUri: (Uri, String) -> Unit) {
        val state = _uiState.value
        val baseName = state.videoName.substringBeforeLast('.').ifBlank { "HMA_Movie_Recap" }
        val fileName = "${baseName}_subtitles.srt"
        val srtContent = VideoStudioEngine.buildSrtContent(state.scenes)
        viewModelScope.launch {
            val result = VideoStudioEngine.createShareableSrtUri(appContext, fileName, srtContent)
            result.onSuccess { uri ->
                onShareUri(uri, fileName)
            }.onFailure { err ->
                emitToast("SRT export failed: ${err.localizedMessage}")
            }
        }
    }

    fun shareHistorySrt(item: ExportHistoryEntity, onShareUri: (Uri, String) -> Unit) {
        val safeTitle = item.title.substringBeforeLast('.').ifBlank { "recap" }
        val fileName = "${safeTitle}.srt"
        viewModelScope.launch {
            val result = VideoStudioEngine.createShareableSrtUri(appContext, fileName, item.srtContent)
            result.onSuccess { uri ->
                onShareUri(uri, fileName)
            }.onFailure { err ->
                emitToast("Unable to share SRT: ${err.localizedMessage}")
            }
        }
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch {
            historyRepo.deleteExport(id)
            emitToast("Deleted from History")
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            historyRepo.clearAllExports()
            emitToast("History cleared")
        }
    }

    fun updateGeminiApiKeyInput(rawInput: String) {
        _uiState.update { it.copy(geminiApiKeyInput = rawInput) }
    }

    fun saveGeminiApiKey() {
        val cleanKey = _uiState.value.geminiApiKeyInput.trim()
        viewModelScope.launch {
            prefsRepo.setGeminiApiKey(cleanKey)
            aiRepo.setCustomApiKey(cleanKey)
            voiceoverManager.setCustomApiKey(cleanKey)
            _uiState.update { it.copy(geminiApiKeyInput = cleanKey, savedGeminiApiKey = cleanKey) }
            emitToast(
                if (cleanKey.isNotEmpty()) {
                    "Gemini API Key saved for app workflow"
                } else {
                    "Cleared custom key; using default Firebase AI"
                }
            )
        }
    }

    fun clearGeminiApiKey() {
        viewModelScope.launch {
            prefsRepo.setGeminiApiKey("")
            aiRepo.setCustomApiKey("")
            voiceoverManager.setCustomApiKey("")
            _uiState.update { it.copy(geminiApiKeyInput = "", savedGeminiApiKey = "") }
            emitToast("Gemini API Key cleared")
        }
    }

    fun emitToast(message: String) {
        _toastEvents.tryEmit(message)
    }

    override fun onCleared() {
        super.onCleared()
        activeRenderJob?.cancel()
        previewPlayer.release()
        splitPreviewPlayer.release()
        dubbedPreviewPlayer.release()
        renderedPlayer.release()
        voiceoverManager.release()
    }

    companion object {
        fun filterUnfinishedDubScenes(
            scenes: List<ScenePart>,
            existingDubbedParts: List<RenderedMp4Part>,
            fileExists: (String) -> Boolean = { path -> File(path).exists() }
        ): Pair<List<RenderedMp4Part>, List<ScenePart>> {
            val validByPartNum = existingDubbedParts
                .filter { it.filePath.isNotBlank() && fileExists(it.filePath) }
                .associateBy { it.partNumber }
            val kept = mutableListOf<RenderedMp4Part>()
            val pending = mutableListOf<ScenePart>()
            scenes.forEach { part ->
                val existing = validByPartNum[part.id]
                val manualSpeedMismatch = part.manualVideoSpeed != null && existing != null &&
                    kotlin.math.abs(part.manualVideoSpeed - existing.videoSpeed) >= 0.02f
                if (existing != null && !manualSpeedMismatch) {
                    kept.add(existing)
                } else {
                    pending.add(part)
                }
            }
            return kept.sortedBy { it.partNumber } to pending
        }

        fun buildTranslationPromptPayload(
            scenes: List<ScenePart>,
            sourceLanguage: SourceAudioLanguage = SourceAudioLanguage.AUTO
        ): String {
            val header = buildString {
                appendLine("[INSTRUCTION FOR AI TRANSLATOR / GEMINI / CHATGPT]")
                appendLine("Please translate each of the following ${scenes.size} movie recap dialogue parts (${sourceLanguage.promptHint}) into natural, smooth, engaging Burmese (မြန်မာ) suitable for voiceover dubbing.")
                appendLine("Keep the EXACT [Part N • MM:SS - MM:SS] header markers before each part so the app can auto-split and sync 1-to-1.")
                appendLine()
            }
            val body = scenes.mapIndexed { idx, part ->
                val text = part.originalText.ifBlank { part.burmeseText }.ifBlank { "Scene dialogue" }.trim()
                "[Part ${idx + 1} • ${part.startFormatted} - ${part.endFormatted}]\n$text"
            }.joinToString("\n\n")
            return header + body
        }

        fun parseBulkTranslationPayload(
            rawText: String,
            existingScenes: List<ScenePart>,
            chunkSec: Long = 20L
        ): Pair<List<ScenePart>, Int> {
            val trimmed = rawText.trim()
            if (trimmed.isEmpty()) return existingScenes to 0

            val regex = Regex(
                """(?:^|\n)\s*(?:\*\*|__)?(?:\[Part\s*(\d+)[^\]]*\]|Part\s*#?(\d+)(?:\s*[•\-–|]\s*[\d:.\-–\s]+)?)(?:\*\*|__)?\s*:?[ \t]*([\s\S]*?)(?=(?:\n\s*(?:\*\*|__)?(?:\[Part\s*\d+|Part\s*#?\d+\b))|$)""",
                RegexOption.IGNORE_CASE
            )
            val matches = regex.findAll(trimmed).toList()
            val updated = existingScenes.toMutableList()
            var matchedCount = 0

            if (matches.isNotEmpty()) {
                matches.forEachIndexed { idx, match ->
                    val partNum = (match.groupValues[1].ifBlank { match.groupValues[2] }).toIntOrNull() ?: (idx + 1)
                    val content = match.groupValues[3]
                        .trim()
                        .removePrefix("**")
                        .removePrefix(":")
                        .removeSuffix("---")
                        .removeSuffix("**")
                        .trim()
                    if (content.isNotEmpty()) {
                        while (updated.size < partNum) {
                            val nextId = updated.size + 1
                            updated.add(
                                ScenePart(
                                    id = nextId,
                                    startSec = (nextId - 1) * chunkSec,
                                    endSec = nextId * chunkSec
                                )
                            )
                        }
                        updated[partNum - 1] = updated[partNum - 1].copy(
                            originalText = "",
                            burmeseText = content
                        )
                        matchedCount++
                    }
                }
            } else {
                val lines = trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
                lines.forEachIndexed { idx, line ->
                    while (updated.size <= idx) {
                        val nextId = updated.size + 1
                        updated.add(
                            ScenePart(
                                id = nextId,
                                startSec = (nextId - 1) * chunkSec,
                                endSec = nextId * chunkSec
                            )
                        )
                    }
                    updated[idx] = updated[idx].copy(
                        originalText = "",
                        burmeseText = line
                    )
                    matchedCount++
                }
            }
            return updated to matchedCount
        }

        fun mergeOriginalTranscriptionPreservingBurmese(
            existingScenes: List<ScenePart>,
            transcribedParts: List<com.example.data.ai.GeneratedSceneScript>,
            extractedAudioPathsByIndex: Map<Int, String> = emptyMap(),
            fallbackByIndex: Boolean = true
        ): List<ScenePart> {
            val byPartNum = transcribedParts.associateBy { it.partNumber }
            return existingScenes.mapIndexed { idx, existing ->
                val matched = byPartNum[existing.id] ?: if (fallbackByIndex) transcribedParts.getOrNull(idx) else null
                val audioPath = extractedAudioPathsByIndex[idx]
                if (matched != null || audioPath != null) {
                    existing.copy(
                        originalText = matched?.originalSummary?.takeIf { it.isNotBlank() } ?: existing.originalText,
                        burmeseText = existing.burmeseText,
                        extractedAudioPath = audioPath ?: existing.extractedAudioPath
                    )
                } else {
                    existing
                }
            }
        }

        fun mergeBurmeseTranslationReplacingOriginal(
            existingScenes: List<ScenePart>,
            translatedParts: List<com.example.data.ai.GeneratedSceneScript>,
            fallbackByIndex: Boolean = true
        ): List<ScenePart> {
            val byPartNum = translatedParts.associateBy { it.partNumber }
            return existingScenes.mapIndexed { idx, existing ->
                val matched = byPartNum[existing.id] ?: if (fallbackByIndex) translatedParts.getOrNull(idx) else null
                val newBurmese = matched?.burmeseNarration?.trim().orEmpty()
                if (newBurmese.isNotEmpty()) {
                    existing.copy(
                        originalText = "",
                        burmeseText = newBurmese
                    )
                } else {
                    existing
                }
            }
        }

        fun isActiveJobRunning(
            aiState: AiUiState = AiUiState.Idle,
            audioTranslateState: AudioTranslateUiState = AudioTranslateUiState.Idle,
            retranscribingPartId: Int? = null,
            dubbingState: DubbingUiState = DubbingUiState.Idle,
            renderState: RenderUiState = RenderUiState.Idle,
            redubbingPartId: Int? = null
        ): Boolean =
            aiState is AiUiState.Loading ||
                audioTranslateState is AudioTranslateUiState.Processing ||
                retranscribingPartId != null ||
                redubbingPartId != null ||
                dubbingState is DubbingUiState.Dubbing ||
                renderState is RenderUiState.Rendering

        fun computeBackNavigation(state: StudioUiState): BackNavigationOutcome {
            if (state.activeTab != AppTab.STUDIO) {
                return BackNavigationOutcome(
                    consumed = true,
                    nextTab = AppTab.STUDIO,
                    nextStep = state.studioStep
                )
            }
            if (state.isActiveJobRunning) {
                return BackNavigationOutcome(
                    consumed = true,
                    nextTab = AppTab.STUDIO,
                    nextStep = state.studioStep,
                    blockedByActiveJob = true
                )
            }
            if (state.studioStep > 1) {
                return BackNavigationOutcome(
                    consumed = true,
                    nextTab = AppTab.STUDIO,
                    nextStep = state.studioStep - 1
                )
            }
            return BackNavigationOutcome(
                consumed = false,
                nextTab = AppTab.STUDIO,
                nextStep = 1
            )
        }

        fun computeMaxUnlockedStep(state: StudioUiState): Int =
            computeMaxUnlockedStep(
                hasSelectedVideo = state.selectedVideoUri != null,
                aiState = state.aiState,
                scenes = state.scenes,
                step3ScriptConfirmed = state.step3ScriptConfirmed,
                audioTranslateState = state.audioTranslateState,
                pasteTranslationSynced = state.pasteTranslationSynced,
                hasDubbedParts = state.dubbedParts.isNotEmpty(),
                dubbingState = state.dubbingState,
                renderState = state.renderState
            )

        fun computeMaxUnlockedStep(
            hasSelectedVideo: Boolean,
            aiState: AiUiState = AiUiState.Idle,
            scenes: List<ScenePart> = emptyList(),
            step3ScriptConfirmed: Boolean = false,
            audioTranslateState: AudioTranslateUiState = AudioTranslateUiState.Idle,
            pasteTranslationSynced: Boolean = false,
            hasDubbedParts: Boolean = false,
            dubbingState: DubbingUiState = DubbingUiState.Idle,
            renderState: RenderUiState = RenderUiState.Idle
        ): Int {
            if (!hasSelectedVideo) return 1

            val step2Done = aiState is AiUiState.Success &&
                scenes.any { !it.splitVideoPath.isNullOrBlank() }
            if (!step2Done) return 2

            val hasBurmeseScripts = scenes.any { it.burmeseText.isNotBlank() }
            val step3Done = audioTranslateState !is AudioTranslateUiState.Processing &&
                audioTranslateState !is AudioTranslateUiState.Error &&
                hasBurmeseScripts &&
                (audioTranslateState is AudioTranslateUiState.Completed ||
                    pasteTranslationSynced ||
                    step3ScriptConfirmed)
            if (!step3Done) return 3

            val step4Done = dubbingState !is DubbingUiState.Dubbing &&
                dubbingState !is DubbingUiState.Error &&
                ((dubbingState is DubbingUiState.Completed && hasDubbedParts) ||
                    renderState is RenderUiState.Completed)
            return if (step4Done) 5 else 4
        }

        fun activeJobBlockedMessage(language: AppLanguage): String =
            if (language == AppLanguage.MY) {
                "လုပ်ဆောင်နေဆဲဖြစ်ပါသည် — နောက်သို့ပြန်သွားရန် ခဏစောင့်ပါ သို့မဟုတ် Cancel နှိပ်ပါ။"
            } else {
                "Processing in progress — please wait or tap Cancel before navigating."
            }

        fun stepLockMessage(requiredNextStep: Int, language: AppLanguage): String {
            return when (requiredNextStep) {
                2 -> if (language == AppLanguage.MY) {
                    "Step 1 တွင် ဗီဒီယို အရင်ရွေးချယ်ထည့်သွင်းပါ။"
                } else {
                    "Select a movie video in Step 1 first."
                }
                3 -> if (language == AppLanguage.MY) {
                    "Step 2 တွင် 20s ဗီဒီယိုပိုင်းခြားခြင်းနှင့် မူရင်းစာသားထုတ်ခြင်း အရင်ပြီးဆုံးအောင်လုပ်ဆောင်ပါ။"
                } else {
                    "Complete 20s video splitting and original text extraction in Step 2 first."
                }
                4 -> if (language == AppLanguage.MY) {
                    "Step 3 တွင် မြန်မာဘာသာပြန် (Paste All သို့မဟုတ် Edit Script) အရင်ပြီးစီးအောင်လုပ်ဆောင်ပါ။"
                } else {
                    "Complete Burmese translation (Paste All or Edit Script) in Step 3 first."
                }
                else -> if (language == AppLanguage.MY) {
                    "Step 4 တွင် မြန်မာအသံထပ်ခြင်း (Dub All Parts) အရင်ပြီးဆုံးအောင်လုပ်ဆောင်ပါ။"
                } else {
                    "Complete Burmese Dubbing in Step 4 first."
                }
            }
        }
    }
}
