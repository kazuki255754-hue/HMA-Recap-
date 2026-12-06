package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import androidx.core.net.toUri
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MovieCreation
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.AppTab
import com.example.model.RenderUiState
import com.example.model.StudioStrings
import com.example.ui.components.AboutScreen
import com.example.ui.components.AspectRatioDialog
import com.example.ui.components.BlurMaskDialog
import com.example.ui.components.EditPartScriptDialog
import com.example.ui.components.HistoryScreen
import com.example.ui.components.PartVideoSpeedDialog
import com.example.ui.components.PasteAllDialog
import com.example.ui.components.RecapCompletedModal
import com.example.ui.components.SegmentProgressDashboardCard
import com.example.ui.components.StudioStep1Screen
import com.example.ui.components.StudioStep2Screen
import com.example.ui.components.StudioStep3Screen
import com.example.ui.components.StudioStep4Screen
import com.example.ui.components.StudioStep5Screen
import com.example.ui.components.StudioStepperBar
import com.example.ui.components.StudioTopBar
import com.example.ui.components.VoiceSelectorDialog
import com.example.ui.theme.HmaRecapTheme
import com.example.ui.theme.StudioBg
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanLight
import com.example.ui.theme.StudioPurple
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.viewmodel.StudioViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before rendering UI or creating ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            HmaRecapTheme {
                HmaRecapApp()
            }
        }
    }
}

@Composable
fun HmaRecapApp(
    studioViewModel: StudioViewModel = viewModel()
) {
    val context = LocalContext.current
    val state by studioViewModel.uiState.collectAsStateWithLifecycle()
    val history by studioViewModel.exportHistory.collectAsStateWithLifecycle()
    val segmentRows by studioViewModel.segmentDashboardRows.collectAsStateWithLifecycle()
    val segmentSummary by studioViewModel.segmentDashboardSummary.collectAsStateWithLifecycle()
    val labels = remember(state.language) { StudioStrings.forLanguage(state.language) }
    val snackbarHostState = remember { SnackbarHostState() }

    var showAspectDialog by remember { mutableStateOf(false) }
    var showBlurDialog by remember { mutableStateOf(false) }
    var showVoiceDialog by remember { mutableStateOf(false) }
    var showPasteDialog by remember { mutableStateOf(false) }
    var pasteDialogInitial by remember { mutableStateOf("") }
    var editingPartId by remember { mutableStateOf<Int?>(null) }
    var speedEditingPartId by remember { mutableStateOf<Int?>(null) }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            studioViewModel.onVideoSelected(uri)
        }
    }

    LaunchedEffect(Unit) {
        studioViewModel.toastEvents.collect { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    val shouldInterceptBack = state.activeTab != AppTab.STUDIO || state.studioStep > 1 || state.isActiveJobRunning
    BackHandler(enabled = shouldInterceptBack) {
        studioViewModel.handleBackNavigation()
    }

    fun shareSrtFile(uri: Uri, fileName: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/x-subrip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Export .SRT Subtitles"))
    }

    fun shareMp4File(uri: Uri, fileName: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Recap MP4"))
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioBg)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(StudioCyan.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(size.width * 0.18f, size.height * 0.05f),
                        radius = size.maxDimension * 0.55f
                    ),
                    radius = size.maxDimension * 0.55f,
                    center = Offset(size.width * 0.18f, size.height * 0.05f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(StudioPurple.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.08f),
                        radius = size.maxDimension * 0.55f
                    ),
                    radius = size.maxDimension * 0.55f,
                    center = Offset(size.width * 0.85f, size.height * 0.08f)
                )
            }
    ) {
        val useNavigationRail = maxWidth >= 720.dp

        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                StudioTopBar(
                    labels = labels,
                    onLogoClick = {
                        studioViewModel.switchTab(AppTab.STUDIO)
                        studioViewModel.setStudioStep(1)
                    },
                    onToggleLanguage = { studioViewModel.toggleLanguage() }
                )
            },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar(
                        containerColor = StudioBg.copy(alpha = 0.96f),
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        NavigationBarItem(
                            selected = state.activeTab == AppTab.STUDIO,
                            onClick = { studioViewModel.switchTab(AppTab.STUDIO) },
                            icon = {
                                Icon(
                                    imageVector = if (state.activeTab == AppTab.STUDIO) Icons.Filled.MovieCreation else Icons.Outlined.MovieCreation,
                                    contentDescription = labels.navStudio
                                )
                            },
                            label = { Text(labels.navStudio) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = StudioCyanLight,
                                selectedTextColor = StudioCyanLight,
                                indicatorColor = StudioCyan.copy(alpha = 0.18f),
                                unselectedIconColor = StudioTextSecondary,
                                unselectedTextColor = StudioTextSecondary
                            ),
                            modifier = Modifier.testTag("nav_studio_tab")
                        )
                        NavigationBarItem(
                            selected = state.activeTab == AppTab.HISTORY,
                            onClick = { studioViewModel.switchTab(AppTab.HISTORY) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (history.isNotEmpty()) {
                                            Badge(containerColor = StudioPurple, contentColor = Color.White) {
                                                Text(history.size.toString())
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (state.activeTab == AppTab.HISTORY) Icons.Filled.History else Icons.Outlined.History,
                                        contentDescription = labels.navHistory
                                    )
                                }
                            },
                            label = { Text(labels.navHistory) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = StudioCyanLight,
                                selectedTextColor = StudioCyanLight,
                                indicatorColor = StudioCyan.copy(alpha = 0.18f),
                                unselectedIconColor = StudioTextSecondary,
                                unselectedTextColor = StudioTextSecondary
                            ),
                            modifier = Modifier.testTag("nav_history_tab")
                        )
                        NavigationBarItem(
                            selected = state.activeTab == AppTab.ABOUT,
                            onClick = { studioViewModel.switchTab(AppTab.ABOUT) },
                            icon = {
                                Icon(
                                    imageVector = if (state.activeTab == AppTab.ABOUT) Icons.Filled.Info else Icons.Outlined.Info,
                                    contentDescription = labels.navAbout
                                )
                            },
                            label = { Text(labels.navAbout) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = StudioCyanLight,
                                selectedTextColor = StudioCyanLight,
                                indicatorColor = StudioCyan.copy(alpha = 0.18f),
                                unselectedIconColor = StudioTextSecondary,
                                unselectedTextColor = StudioTextSecondary
                            ),
                            modifier = Modifier.testTag("nav_about_tab")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = StudioCard.copy(alpha = 0.85f),
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.height(16.dp))
                        NavigationRailItem(
                            selected = state.activeTab == AppTab.STUDIO,
                            onClick = { studioViewModel.switchTab(AppTab.STUDIO) },
                            icon = {
                                Icon(
                                    imageVector = if (state.activeTab == AppTab.STUDIO) Icons.Filled.MovieCreation else Icons.Outlined.MovieCreation,
                                    contentDescription = labels.navStudio
                                )
                            },
                            label = { Text(labels.navStudio) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = StudioCyanLight,
                                selectedTextColor = StudioCyanLight,
                                indicatorColor = StudioCyan.copy(alpha = 0.18f),
                                unselectedIconColor = StudioTextSecondary,
                                unselectedTextColor = StudioTextSecondary
                            ),
                            modifier = Modifier.testTag("nav_studio_tab")
                        )
                        NavigationRailItem(
                            selected = state.activeTab == AppTab.HISTORY,
                            onClick = { studioViewModel.switchTab(AppTab.HISTORY) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (history.isNotEmpty()) {
                                            Badge(containerColor = StudioPurple, contentColor = Color.White) {
                                                Text(history.size.toString())
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (state.activeTab == AppTab.HISTORY) Icons.Filled.History else Icons.Outlined.History,
                                        contentDescription = labels.navHistory
                                    )
                                }
                            },
                            label = { Text(labels.navHistory) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = StudioCyanLight,
                                selectedTextColor = StudioCyanLight,
                                indicatorColor = StudioCyan.copy(alpha = 0.18f),
                                unselectedIconColor = StudioTextSecondary,
                                unselectedTextColor = StudioTextSecondary
                            ),
                            modifier = Modifier.testTag("nav_history_tab")
                        )
                        NavigationRailItem(
                            selected = state.activeTab == AppTab.ABOUT,
                            onClick = { studioViewModel.switchTab(AppTab.ABOUT) },
                            icon = {
                                Icon(
                                    imageVector = if (state.activeTab == AppTab.ABOUT) Icons.Filled.Info else Icons.Outlined.Info,
                                    contentDescription = labels.navAbout
                                )
                            },
                            label = { Text(labels.navAbout) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = StudioCyanLight,
                                selectedTextColor = StudioCyanLight,
                                indicatorColor = StudioCyan.copy(alpha = 0.18f),
                                unselectedIconColor = StudioTextSecondary,
                                unselectedTextColor = StudioTextSecondary
                            ),
                            modifier = Modifier.testTag("nav_about_tab")
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .imePadding()
                        .verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 1040.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        when (state.activeTab) {
                            AppTab.STUDIO -> {
                                StudioStepperBar(
                                    currentStep = state.studioStep,
                                    maxUnlockedStep = state.maxUnlockedStep,
                                    isBusy = state.isActiveJobRunning,
                                    labels = labels,
                                    onStepSelected = { studioViewModel.setStudioStep(it) }
                                )

                                SegmentProgressDashboardCard(
                                    segments = segmentRows,
                                    summary = segmentSummary,
                                    hasSelectedVideo = state.selectedVideoUri != null,
                                    onNavigateToStep = { studioViewModel.setStudioStep(it) }
                                )

                                AnimatedContent(
                                    targetState = state.studioStep,
                                    label = "studio_step_transition"
                                ) { step ->
                                    when (step) {
                                        1 -> StudioStep1Screen(
                                            state = state,
                                            labels = labels,
                                            player = studioViewModel.previewPlayer,
                                            onPickVideo = {
                                                videoPickerLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                                )
                                            },
                                            onRemoveVideo = { studioViewModel.clearSelectedVideo() },
                                            onTogglePlayPause = { studioViewModel.togglePlayPause() },
                                            onSeekRelative = { studioViewModel.seekPreviewRelative(it) },
                                            onScrub = { studioViewModel.scrubToFraction(it) },
                                            onOpenAspectModal = { showAspectDialog = true },
                                            onOpenBlurModal = { showBlurDialog = true },
                                            onOpenVoiceModal = { showVoiceDialog = true },
                                            onNextStep2 = { studioViewModel.setStudioStep(2) }
                                        )

                                        2 -> StudioStep2Screen(
                                            state = state,
                                            labels = labels,
                                            splitPreviewPlayer = studioViewModel.splitPreviewPlayer,
                                            onBackToStep1 = { studioViewModel.setStudioStep(1) },
                                            onGoToStep1 = { studioViewModel.setStudioStep(1) },
                                            onSelectSourceLanguage = { studioViewModel.setSourceAudioLanguage(it) },
                                            onSelectParallelWorkers = { studioViewModel.setParallelWorkers(it) },
                                            onRunStep2CutAndNarrate = { studioViewModel.runStep2SilenceCutSplitAndNarration() },
                                            onRetryMissingParts = { studioViewModel.retryMissingOriginalTextInStep2() },
                                            onRetrySinglePart = { studioViewModel.retrySinglePartOriginalTextInStep2(it) },
                                            onPreviewSplitPart = { studioViewModel.previewSplitSegmentInStep2(it) },
                                            onScrubSplitPreview = { studioViewModel.scrubSplitPreview(it) },
                                            onCancelJob = { studioViewModel.cancelActiveJob() },
                                            onNextStep3 = { studioViewModel.setStudioStep(3) }
                                        )

                                        3 -> StudioStep3Screen(
                                            state = state,
                                            labels = labels,
                                            onBackToStep2 = { studioViewModel.setStudioStep(2) },
                                            onGoToStep1 = { studioViewModel.setStudioStep(1) },
                                            onSelectSourceLanguage = { studioViewModel.setSourceAudioLanguage(it) },
                                            onSelectParallelWorkers = { studioViewModel.setParallelWorkers(it) },
                                            onExtractAndTranslate = { studioViewModel.runStep3ExtractAudioAndTranslate() },
                                            onRetryMissingBurmese = { studioViewModel.retryMissingBurmeseTranslationInStep3() },
                                            onCancelJob = { studioViewModel.cancelActiveJob() },
                                            onCopyAll = {
                                                val payload = studioViewModel.buildCopyAllPayload()
                                                try {
                                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    clipboard.setPrimaryClip(ClipData.newPlainText("HMA Movie Recap Parts", payload))
                                                    studioViewModel.emitToast("Copied ${state.scenes.size} parts + AI rules to clipboard!")
                                                } catch (_: Exception) {
                                                    studioViewModel.emitToast("Script too large for clipboard; export .SRT in Step 5.")
                                                }
                                            },
                                            onOpenPasteAll = {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                val clipText = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                                val isSourcePrompt = clipText.contains("[INSTRUCTION FOR AI TRANSLATOR", ignoreCase = true)
                                                if (!isSourcePrompt && clipText.contains("[Part", ignoreCase = true)) {
                                                    studioViewModel.applyBulkPastedTranslations(clipText)
                                                } else {
                                                    if (isSourcePrompt) {
                                                        studioViewModel.emitToast("Translate with Gemini/ChatGPT first, then paste the [Part N] Burmese output")
                                                    }
                                                    pasteDialogInitial = if (isSourcePrompt) "" else clipText
                                                    showPasteDialog = true
                                                }
                                            },
                                            onCopySinglePart = { part ->
                                                val payload = studioViewModel.buildSinglePartCopyPayload(part)
                                                try {
                                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    clipboard.setPrimaryClip(ClipData.newPlainText("Part ${part.id}", payload))
                                                    studioViewModel.emitToast("Copied Part #${part.id} script")
                                                } catch (_: Exception) {
                                                    studioViewModel.emitToast("Unable to copy Part #${part.id}")
                                                }
                                            },
                                            onPlayOriginalAudio = { studioViewModel.playExtractedOriginalAudio(it) },
                                            onRetranscribeSinglePart = { studioViewModel.retranscribeSinglePartInStep3(it) },
                                            onEditPart = { editingPartId = it.id },
                                            onNextStep4 = { studioViewModel.setStudioStep(4) }
                                        )

                                        4 -> StudioStep4Screen(
                                            state = state,
                                            labels = labels,
                                            dubbedPreviewPlayer = studioViewModel.dubbedPreviewPlayer,
                                            onBackToStep3 = { studioViewModel.setStudioStep(3) },
                                            onGoToStep1 = { studioViewModel.setStudioStep(1) },
                                            onToggleAutoVideoSpeedSync = { studioViewModel.toggleAutoVideoSpeedSync(it) },
                                            onDubAllParts = { studioViewModel.runStep4DubAllParts(resumeMissingOnly = false) },
                                            onResumeMissingDubParts = { studioViewModel.runStep4DubAllParts(resumeMissingOnly = true) },
                                            onRedubSinglePart = { part ->
                                                studioViewModel.applySpeedAndRedubSinglePart(part.id, part.manualVideoSpeed)
                                            },
                                            onCancelJob = { studioViewModel.cancelActiveJob() },
                                            onSelectDubbedPart = { studioViewModel.selectDubbedPartInStep4(it) },
                                            onScrubDubbedPreview = { studioViewModel.scrubDubbedPreview(it) },
                                            onOpenPartSpeedModal = { speedEditingPartId = it.id },
                                            onSaveDubbedPart = { studioViewModel.saveDubbedPartToMovies(it) },
                                            onNextStep5 = { studioViewModel.setStudioStep(5) },
                                            onCombineFinalMp4 = { studioViewModel.startRenderMp4() }
                                        )

                                        else -> StudioStep5Screen(
                                            state = state,
                                            labels = labels,
                                            renderedPlayer = studioViewModel.renderedPlayer,
                                            onBackToStep4 = { studioViewModel.setStudioStep(4) },
                                            onGoToStep1 = { studioViewModel.setStudioStep(1) },
                                            onRenderMp4 = { studioViewModel.startRenderMp4() },
                                            onCancelJob = { studioViewModel.cancelActiveJob() },
                                            onPreviewDubbedPart = { studioViewModel.previewDubbedPartOnStep5(it) },
                                            onPlayFullCombinedMovie = { studioViewModel.playFullCombinedMovieOnStep5() },
                                            onScrubRenderedVideo = { studioViewModel.scrubRenderedVideo(it) },
                                            onSaveCombinedMp4 = { studioViewModel.saveCombinedMp4ToMovies() },
                                            onShareCombinedMp4 = {
                                                studioViewModel.shareCombinedMp4 { uri, name ->
                                                    shareMp4File(uri, name)
                                                }
                                            },
                                            onExportSrt = {
                                                studioViewModel.exportSrtAndShare { uri, name ->
                                                    shareSrtFile(uri, name)
                                                }
                                            },
                                            onSaveToHistory = { studioViewModel.saveCurrentProjectToHistory() }
                                        )
                                    }
                                }
                            }

                            AppTab.HISTORY -> {
                                HistoryScreen(
                                    history = history,
                                    labels = labels,
                                    onShareSrt = { item ->
                                        studioViewModel.shareHistorySrt(item) { uri, name ->
                                            shareSrtFile(uri, name)
                                        }
                                    },
                                    onDeleteItem = { id -> studioViewModel.deleteHistoryItem(id) },
                                    onClearAll = { studioViewModel.clearAllHistory() }
                                )
                            }

                            AppTab.ABOUT -> {
                                AboutScreen(
                                    labels = labels,
                                    geminiApiKeyInput = state.geminiApiKeyInput,
                                    savedGeminiApiKey = state.savedGeminiApiKey,
                                    onUpdateGeminiKeyInput = { studioViewModel.updateGeminiApiKeyInput(it) },
                                    onSaveGeminiKey = { studioViewModel.saveGeminiApiKey() },
                                    onClearGeminiKey = { studioViewModel.clearGeminiApiKey() },
                                    onOpenUrl = { targetUrl ->
                                        try {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, targetUrl.toUri())
                                            )
                                        } catch (_: Exception) {
                                            studioViewModel.emitToast("No app found to open $targetUrl")
                                        }
                                    }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }
        }
    }

    if (showAspectDialog) {
        AspectRatioDialog(
            hasVideo = state.selectedVideoUri != null,
            player = studioViewModel.previewPlayer,
            selectedAspect = state.aspectPreset,
            selectedFit = state.screenFitMode,
            onSelectAspect = { studioViewModel.setAspectPreset(it) },
            onSelectFit = { studioViewModel.setScreenFitMode(it) },
            onDismiss = { showAspectDialog = false }
        )
    }

    if (showBlurDialog) {
        BlurMaskDialog(
            hasVideo = state.selectedVideoUri != null,
            player = studioViewModel.previewPlayer,
            fitMode = state.screenFitMode,
            blurConfig = state.blurConfig,
            onToggleEnabled = { studioViewModel.setBlurEnabled(it) },
            onSelectStyle = { studioViewModel.setBlurStyle(it) },
            onUpdateAxis = { y, h, w, s -> studioViewModel.updateBlurAxis(y, h, w, s) },
            onResetZero = { studioViewModel.resetBlurToZero() },
            onDismiss = { showBlurDialog = false }
        )
    }

    if (showVoiceDialog) {
        VoiceSelectorDialog(
            selectedVoice = state.selectedVoice,
            voiceRate = state.voiceRate,
            audioMixSettings = state.audioMixSettings,
            isPreviewLoading = state.isAudioPreviewLoading,
            onSelectVoice = { studioViewModel.selectVoicePersona(it) },
            onUpdateRate = { studioViewModel.updateVoiceRate(it) },
            onUpdateAudioMix = { g, b, d -> studioViewModel.updateAudioMixSettings(g, b, d) },
            onTestVoice = { studioViewModel.testSelectedVoiceSample() },
            onDismiss = { showVoiceDialog = false }
        )
    }

    if (showPasteDialog) {
        PasteAllDialog(
            initialText = pasteDialogInitial,
            onApply = { studioViewModel.applyBulkPastedTranslations(it) },
            onDismiss = { showPasteDialog = false }
        )
    }

    val activeEditingPart = editingPartId?.let { id -> state.scenes.firstOrNull { it.id == id } }
    if (activeEditingPart != null) {
        EditPartScriptDialog(
            part = activeEditingPart,
            isAudioPreviewLoading = state.isAudioPreviewLoading,
            onPlayOriginalAudio = { studioViewModel.playExtractedOriginalAudio(activeEditingPart) },
            onPreviewBurmeseVoice = { scriptDraft ->
                studioViewModel.saveUnifiedPartScript(activeEditingPart.id, scriptDraft)
                studioViewModel.previewPartBurmeseVoice(
                    activeEditingPart.copy(
                        originalText = "",
                        burmeseText = scriptDraft
                    )
                )
            },
            onSave = { scriptDraft ->
                studioViewModel.saveUnifiedPartScript(activeEditingPart.id, scriptDraft)
                studioViewModel.emitToast("Saved Part #${activeEditingPart.id} script")
            },
            onDismiss = { editingPartId = null }
        )
    }

    val activeSpeedPart = speedEditingPartId?.let { id -> state.scenes.firstOrNull { it.id == id } }
    if (activeSpeedPart != null) {
        PartVideoSpeedDialog(
            part = activeSpeedPart,
            autoSyncEnabled = state.autoVideoSpeedSyncEnabled,
            isBusy = state.isActiveJobRunning,
            onSaveSpeedOnly = { manualSpeed ->
                studioViewModel.setPartManualVideoSpeed(activeSpeedPart.id, manualSpeed)
                val msg = if (manualSpeed != null) {
                    "Part #${activeSpeedPart.id} speed set to ${"%.2f".format(manualSpeed)}x"
                } else {
                    "Part #${activeSpeedPart.id} set to Auto Sync"
                }
                studioViewModel.emitToast(msg)
            },
            onApplyAndRedub = { manualSpeed ->
                studioViewModel.applySpeedAndRedubSinglePart(activeSpeedPart.id, manualSpeed)
            },
            onDismiss = { speedEditingPartId = null }
        )
    }

    val completedRender = state.renderState as? RenderUiState.Completed
    if (state.showRenderCompletedModal && completedRender != null) {
        RecapCompletedModal(
            state = state,
            completed = completedRender,
            renderedPlayer = studioViewModel.renderedPlayer,
            onSeekRelative = { studioViewModel.seekRenderedRelative(it) },
            onScrub = { studioViewModel.scrubRenderedVideo(it) },
            onToggleMute = { studioViewModel.toggleRenderedMute() },
            onSaveToMovies = { studioViewModel.saveCombinedMp4ToMovies() },
            onShareMp4 = {
                studioViewModel.shareCombinedMp4 { uri, name ->
                    shareMp4File(uri, name)
                }
            },
            onExportSrt = {
                studioViewModel.exportSrtAndShare { uri, name ->
                    shareSrtFile(uri, name)
                }
            },
            onDoneReturnHome = {
                studioViewModel.dismissRenderCompletedModal()
                studioViewModel.setStudioStep(1)
            },
            onDismiss = { studioViewModel.dismissRenderCompletedModal() }
        )
    }
}
