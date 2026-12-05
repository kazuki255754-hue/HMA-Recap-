package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import com.example.R
import com.example.model.AspectPreset
import com.example.model.DubbingUiState
import com.example.model.LocalizedLabels
import com.example.model.RenderUiState
import com.example.model.RenderedMp4Part
import com.example.model.ScenePart
import com.example.model.formatDurationMmSs
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanLight
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioPurple
import com.example.ui.theme.StudioRose
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.viewmodel.StudioUiState

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun StudioStep4Screen(
    state: StudioUiState,
    labels: LocalizedLabels,
    dubbedPreviewPlayer: Player,
    onBackToStep3: () -> Unit,
    onGoToStep1: () -> Unit,
    onToggleAutoVideoSpeedSync: (Boolean) -> Unit,
    onDubAllParts: () -> Unit,
    onResumeMissingDubParts: () -> Unit,
    onRedubSinglePart: (ScenePart) -> Unit,
    onCancelJob: () -> Unit,
    onSelectDubbedPart: (Int) -> Unit,
    onScrubDubbedPreview: (Float) -> Unit,
    onOpenPartSpeedModal: (ScenePart) -> Unit,
    onSaveDubbedPart: (RenderedMp4Part) -> Unit,
    onNextStep5: () -> Unit,
    onCombineFinalMp4: () -> Unit
) {
    var isDubbedPlaying by remember { mutableStateOf(dubbedPreviewPlayer.isPlaying) }

    DisposableEffect(dubbedPreviewPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isDubbedPlaying = isPlaying
            }
        }
        dubbedPreviewPlayer.addListener(listener)
        onDispose {
            dubbedPreviewPlayer.removeListener(listener)
        }
    }

    val isDubbing = state.dubbingState is DubbingUiState.Dubbing
    val isRendering = state.renderState is RenderUiState.Rendering
    val hasVideo = state.selectedVideoUri != null

    StudioCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudioStepBackButton(
                label = labels.btnBack,
                isBusy = state.isActiveJobRunning,
                testTag = "step4_back_button",
                onClick = onBackToStep3
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (!hasVideo) {
            NoVideoGuardCard(onGoToStep1 = onGoToStep1)
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Global Auto-Sync Video Speed Toggle Card (0.65x - 1.60x)
        Surface(
            color = StudioBgDeep,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(
                1.dp,
                if (state.autoVideoSpeedSyncEnabled) StudioCyanLight.copy(alpha = 0.45f) else StudioBorder
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (state.autoVideoSpeedSyncEnabled) StudioCyan.copy(alpha = 0.22f)
                            else Color(0xFF1E293B)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Speed,
                        contentDescription = null,
                        tint = if (state.autoVideoSpeedSyncEnabled) StudioCyanLight else StudioTextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = labels.step4SpeedSyncTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = labels.step4SpeedSyncDesc,
                        fontSize = 11.sp,
                        color = StudioTextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = state.autoVideoSpeedSyncEnabled,
                    onCheckedChange = onToggleAutoVideoSpeedSync,
                    enabled = !state.isActiveJobRunning,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = StudioCyan,
                        uncheckedThumbColor = StudioTextSecondary,
                        uncheckedTrackColor = Color(0xFF1E293B)
                    ),
                    modifier = Modifier.testTag("step4_auto_speed_switch")
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Primary CTA: Dub Burmese voice onto all 20s parts
        Surface(
            onClick = { if (hasVideo && !state.isActiveJobRunning) onDubAllParts() },
            enabled = hasVideo && !state.isActiveJobRunning,
            shape = RoundedCornerShape(14.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, StudioCyanLight.copy(alpha = if (hasVideo) 0.55f else 0.25f)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(StudioCyan.copy(alpha = 0.28f), StudioPurple.copy(alpha = 0.28f))
                    )
                )
                .testTag("dub_all_parts_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioCyan.copy(alpha = 0.28f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (isDubbing) {
                        CircularProgressIndicator(
                            color = StudioCyanLight,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.RecordVoiceOver,
                            contentDescription = null,
                            tint = StudioCyanLight,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = labels.btnDubAllParts,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Dubbing Progress / Status
        when (val dubStatus = state.dubbingState) {
            is DubbingUiState.Dubbing -> {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = StudioBgDeep,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioCyanLight.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = dubStatus.statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioCyanLight,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${dubStatus.progressPercent}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (dubStatus.progressPercent / 100f).coerceIn(0f, 1f) },
                            color = StudioCyanLight,
                            trackColor = Color(0xFF1E293B),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            OutlinedButton(
                                onClick = onCancelJob,
                                border = BorderStroke(1.dp, StudioRose.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFDA4AF)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("cancel_active_job_button")
                            ) {
                                Text("Cancel", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }

            is DubbingUiState.Completed -> {
                Spacer(modifier = Modifier.height(10.dp))
                val geminiAiCount = state.dubbedParts.count { it.usedGeminiTts }
                Surface(
                    color = StudioBgDeep,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioEmerald.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Burmese Dubbing Complete (${dubStatus.partsCount} × 20s Parts)",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioEmerald,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${state.selectedVoice.shortBadge} • $geminiAiCount/${dubStatus.partsCount} AI",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = StudioCyanLight
                        )
                    }
                }
            }

            is DubbingUiState.Error -> {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = StudioRose.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioRose.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = dubStatus.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFECDD3),
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            DubbingUiState.Idle -> Unit
        }

        val dubbedPartNums = state.dubbedParts.map { it.partNumber }.toSet()
        val unfinishedDubCount = state.scenes.count { it.id !in dubbedPartNums }
        if (hasVideo &&
            !state.isActiveJobRunning &&
            state.scenes.isNotEmpty() &&
            state.dubbedParts.isNotEmpty() &&
            unfinishedDubCount > 0
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onResumeMissingDubParts,
                border = BorderStroke(1.dp, StudioGold.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = StudioGold.copy(alpha = 0.12f),
                    contentColor = StudioGold
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("step4_resume_missing_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Resume Unfinished Parts",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Resume Unfinished Parts ($unfinishedDubCount remaining)",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        // Dubbed MP4 Preview Player (shown once at least 1 part finishes dubbing)
        if (state.dubbedParts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            val activePart = state.dubbedParts.getOrNull(state.activeDubbedPreviewIndex)
                ?: state.dubbedParts.first()
            val rawPreviewRatio = if (state.aspectPreset == AspectPreset.ORIGINAL && state.videoWidth > 0 && state.videoHeight > 0) {
                state.videoWidth.toFloat() / state.videoHeight.toFloat()
            } else {
                state.aspectPreset.widthRatio / state.aspectPreset.heightRatio
            }
            val previewRatio = rawPreviewRatio.coerceIn(0.45f, 1.85f)

            Surface(
                color = StudioBgDeep,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, StudioCyanLight.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Dubbed Preview • Part #${activePart.partNumber} (${activePart.timeRangeLabel}) • ${"%.2f".format(activePart.videoSpeed)}x",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioCyanLight,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${activePart.durationSec}s • ${activePart.fileSizeMb}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = StudioEmerald
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .widthIn(max = 280.dp)
                            .fillMaxWidth()
                            .aspectRatio(previewRatio)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black)
                            .border(1.dp, StudioBorder, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        ContentFrame(
                            player = dubbedPreviewPlayer,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                        IconButton(
                            onClick = {
                                if (dubbedPreviewPlayer.isPlaying) {
                                    dubbedPreviewPlayer.pause()
                                } else {
                                    dubbedPreviewPlayer.play()
                                }
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(StudioBgDeep.copy(alpha = 0.72f))
                                .testTag("dubbed_play_pause_button")
                        ) {
                            Icon(
                                imageVector = if (isDubbedPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_pause),
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    val dubFraction = if (state.dubbedPreviewDurationMs > 0L) {
                        (state.dubbedPreviewPositionMs.toFloat() / state.dubbedPreviewDurationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Slider(
                            value = dubFraction,
                            onValueChange = onScrubDubbedPreview,
                            colors = SliderDefaults.colors(
                                thumbColor = StudioCyanLight,
                                activeTrackColor = StudioCyan,
                                inactiveTrackColor = Color(0xFF1E293B)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dubbed_preview_scrubber")
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val curStr = formatDurationMmSs(state.dubbedPreviewPositionMs / 1000L)
                        val totStr = formatDurationMmSs(state.dubbedPreviewDurationMs / 1000L)
                        Text(
                            text = "$curStr / $totStr",
                            fontSize = 11.sp,
                            color = StudioTextSecondary
                        )
                    }
                }
            }
        }

        // 2-Column Live Synthesis & Dubbing Cards Grid (matches reference video 00:41-00:49)
        if (state.scenes.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            val pageSize = 12
            var currentPage by remember(state.selectedVideoUri) { mutableIntStateOf(0) }
            val totalPages = ((state.scenes.size + pageSize - 1) / pageSize).coerceAtLeast(1)
            val safePage = currentPage.coerceIn(0, totalPages - 1)
            val startIdx = safePage * pageSize
            val visibleScenes = state.scenes.subList(startIdx, (startIdx + pageSize).coerceAtMost(state.scenes.size))
            val dubbedByPartNum = state.dubbedParts.associateBy { it.partNumber }

            PartsPaginationBar(
                totalCount = state.scenes.size,
                currentPage = safePage,
                pageSize = pageSize,
                onPageChange = { currentPage = it }
            )
            if (state.scenes.size > pageSize) {
                Spacer(modifier = Modifier.height(8.dp))
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                visibleScenes.chunked(2).forEach { rowScenes ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowScenes.forEach { scenePart ->
                            val mp4Part = dubbedByPartNum[scenePart.id]
                            val dubIndex = state.dubbedParts.indexOfFirst { it.partNumber == scenePart.id }
                            val isSelected = dubIndex >= 0 && dubIndex == state.activeDubbedPreviewIndex
                            val partProgress = state.perPartRenderPercent[scenePart.id]
                            val isSingleRedubbing = state.redubbingPartId == scenePart.id
                            val isActiveSynthesis = isSingleRedubbing || (isDubbing && mp4Part == null && partProgress != null)

                            Surface(
                                color = StudioBgDeep,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = when {
                                        isSelected -> StudioCyanLight.copy(alpha = 0.7f)
                                        mp4Part != null -> StudioEmerald.copy(alpha = 0.42f)
                                        else -> StudioBorder
                                    }
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .background(StudioCard.copy(alpha = 0.35f))
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Part #${scenePart.id}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (isSelected) StudioCyanLight else Color.White
                                        )
                                        when {
                                            mp4Part != null -> {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.CheckCircle,
                                                        contentDescription = "Dubbed",
                                                        tint = StudioEmerald,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    IconButton(
                                                        onClick = { onSaveDubbedPart(mp4Part) },
                                                        modifier = Modifier
                                                            .size(48.dp)
                                                            .testTag("save_dubbed_part_${mp4Part.partNumber}")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.Download,
                                                            contentDescription = "Save Part",
                                                            tint = StudioEmerald,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            isActiveSynthesis -> {
                                                CircularProgressIndicator(
                                                    color = StudioCyanLight,
                                                    strokeWidth = 2.dp,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                            else -> {
                                                Text(
                                                    text = "${scenePart.durationSec}s",
                                                    fontSize = 10.sp,
                                                    color = StudioTextMuted
                                                )
                                            }
                                        }
                                    }

                                    Text(
                                        text = "${scenePart.startFormatted} - ${scenePart.endFormatted}",
                                        fontSize = 10.sp,
                                        color = StudioTextSecondary
                                    )

                                    Text(
                                        text = scenePart.burmeseText.ifBlank { scenePart.originalText }.ifBlank { "No narration text" },
                                        fontSize = 11.sp,
                                        color = Color(0xFFE2E8F0),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.heightIn(min = 30.dp)
                                    )

                                    val manualSpeed = scenePart.manualVideoSpeed
                                    val speedChipColor = when {
                                        manualSpeed != null -> StudioGold
                                        mp4Part != null || state.autoVideoSpeedSyncEnabled -> StudioCyanLight
                                        else -> StudioTextSecondary
                                    }
                                    val speedChipLabel = when {
                                        manualSpeed != null -> {
                                            val estSec = kotlin.math.round(scenePart.durationSec / manualSpeed).toLong().coerceAtLeast(1L)
                                            "Manual ${"%.2f".format(manualSpeed)}x • ${estSec}s"
                                        }
                                        mp4Part != null -> {
                                            val modeTag = if (mp4Part.isAutoSpeedSynced) "Auto" else "Sync"
                                            "$modeTag ${"%.2f".format(mp4Part.videoSpeed)}x • ${mp4Part.durationSec}s"
                                        }
                                        state.autoVideoSpeedSyncEnabled -> "Auto Sync Speed"
                                        else -> "Speed 1.00x"
                                    }

                                    Surface(
                                        onClick = { if (!state.isActiveJobRunning) onOpenPartSpeedModal(scenePart) },
                                        enabled = !state.isActiveJobRunning,
                                        color = speedChipColor.copy(alpha = 0.12f),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, speedChipColor.copy(alpha = 0.40f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("part_speed_pill_${scenePart.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Speed,
                                                contentDescription = "Adjust Part Speed",
                                                tint = speedChipColor,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text(
                                                text = speedChipLabel,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = speedChipColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    if (mp4Part != null && dubIndex >= 0 && !isSingleRedubbing) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            OutlinedButton(
                                                onClick = { onSelectDubbedPart(dubIndex) },
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (isSelected) StudioCyanLight else StudioCyan.copy(alpha = 0.45f)
                                                ),
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    containerColor = if (isSelected) StudioCyan.copy(alpha = 0.2f) else Color.Transparent
                                                ),
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .heightIn(min = 48.dp)
                                                    .testTag("play_dubbed_part_${mp4Part.partNumber}")
                                            ) {
                                                Icon(
                                                    imageVector = if (isSelected && isDubbedPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                                    contentDescription = null,
                                                    tint = StudioCyanLight,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = if (isSelected && isDubbedPlaying) "Playing" else "Play (${mp4Part.durationSec}s)",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = StudioCyanLight,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Surface(
                                                onClick = { if (!state.isActiveJobRunning) onRedubSinglePart(scenePart) },
                                                enabled = !state.isActiveJobRunning,
                                                shape = RoundedCornerShape(10.dp),
                                                color = Color(0xFF1E293B),
                                                border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.35f)),
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("redub_part_${scenePart.id}")
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Refresh,
                                                        contentDescription = "Re-dub Part #${scenePart.id}",
                                                        tint = StudioCyanLight,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    } else if (!isActiveSynthesis && (state.dubbedParts.isNotEmpty() || state.dubbingState is DubbingUiState.Error)) {
                                        OutlinedButton(
                                            onClick = { if (!state.isActiveJobRunning) onRedubSinglePart(scenePart) },
                                            enabled = !state.isActiveJobRunning,
                                            border = BorderStroke(1.dp, StudioGold.copy(alpha = 0.55f)),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = StudioGold.copy(alpha = 0.10f),
                                                contentColor = StudioGold
                                            ),
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("retry_dub_part_${scenePart.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Refresh,
                                                contentDescription = "Dub Part #${scenePart.id}",
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Dub Part #${scenePart.id}",
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    } else {
                                        Surface(
                                            color = Color(0xFF0B1220),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, StudioBorder),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(6.dp)) {
                                                Text(
                                                    text = if (isActiveSynthesis) "Syncing (${partProgress ?: 0}%)..." else "Ready to Dub",
                                                    fontSize = 11.sp,
                                                    color = if (isActiveSynthesis) StudioCyanLight else StudioTextMuted
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (rowScenes.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val step5Locked = state.maxUnlockedStep < 5 || state.isActiveJobRunning
            OutlinedButton(
                onClick = onNextStep5,
                border = BorderStroke(1.dp, if (step5Locked) Color(0xFF334155) else StudioBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 50.dp)
                    .testTag("step4_next_step5_button")
            ) {
                Text(
                    text = labels.ctaNextStep5,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (step5Locked) StudioTextSecondary else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = if (step5Locked) Icons.Filled.Lock else Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = if (step5Locked) StudioTextSecondary else Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }

            GradientPrimaryButton(
                text = labels.btnRenderCombine,
                onClick = onCombineFinalMp4,
                locked = step5Locked,
                modifier = Modifier
                    .weight(1.2f)
                    .testTag("step4_combine_mp4_button"),
                leadingIcon = {
                    Icon(
                        imageVector = if (step5Locked) Icons.Filled.Lock else Icons.Filled.MovieCreation,
                        contentDescription = null,
                        tint = if (step5Locked) StudioTextSecondary else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )
        }
    }
}
