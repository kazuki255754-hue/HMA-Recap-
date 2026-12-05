package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import com.example.R
import com.example.model.AiUiState
import com.example.model.AspectPreset
import com.example.model.LocalizedLabels
import com.example.model.ScenePart
import com.example.model.SourceAudioLanguage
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
fun StudioStep2Screen(
    state: StudioUiState,
    labels: LocalizedLabels,
    splitPreviewPlayer: Player,
    onBackToStep1: () -> Unit,
    onGoToStep1: () -> Unit,
    onSelectSourceLanguage: (SourceAudioLanguage) -> Unit,
    onSelectParallelWorkers: (Int) -> Unit,
    onRunStep2CutAndNarrate: () -> Unit,
    onRetryMissingParts: () -> Unit,
    onRetrySinglePart: (ScenePart) -> Unit,
    onPreviewSplitPart: (ScenePart) -> Unit,
    onScrubSplitPreview: (Float) -> Unit,
    onCancelJob: () -> Unit,
    onNextStep3: () -> Unit
) {
    var isSplitPlaying by remember { mutableStateOf(splitPreviewPlayer.isPlaying) }

    DisposableEffect(splitPreviewPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isSplitPlaying = isPlaying
            }
        }
        splitPreviewPlayer.addListener(listener)
        onDispose {
            splitPreviewPlayer.removeListener(listener)
        }
    }
    StudioCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudioStepBackButton(
                label = labels.btnBack,
                isBusy = state.isActiveJobRunning,
                testTag = "step2_back_button",
                onClick = onBackToStep1
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (state.selectedVideoUri == null) {
            NoVideoGuardCard(onGoToStep1 = onGoToStep1)
            Spacer(modifier = Modifier.height(12.dp))
        }

        SourceLanguageAndWorkersCard(
            selectedLanguage = state.sourceAudioLanguage,
            parallelWorkers = state.parallelWorkers,
            onSelectSourceLanguage = onSelectSourceLanguage,
            onSelectParallelWorkers = onSelectParallelWorkers
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Step 2 AI Button: >=3s Silence Cut + 20s Split + WAV Extract + Original Text Transcription
        val isAiLoading = state.aiState is AiUiState.Loading
        val hasVideo = state.selectedVideoUri != null
        Surface(
            onClick = { if (hasVideo && !isAiLoading) onRunStep2CutAndNarrate() },
            enabled = hasVideo && !isAiLoading,
            shape = RoundedCornerShape(14.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, StudioCyanLight.copy(alpha = if (hasVideo) 0.55f else 0.25f)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(StudioCyan.copy(alpha = 0.28f), StudioPurple.copy(alpha = 0.28f))
                    )
                )
                .testTag("run_ai_step2_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioCyan.copy(alpha = 0.28f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (isAiLoading) {
                        CircularProgressIndicator(
                            color = StudioCyanLight,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = StudioCyanLight,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = labels.btnAiStep2Recap,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${state.sourceAudioLanguage.label} • ${state.parallelWorkers} Workers • 20s MP4 → WAV → Text",
                        fontSize = 11.sp,
                        color = StudioCyanLight,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        when (val ai = state.aiState) {
            is AiUiState.Loading -> {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = StudioBgDeep,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            CircularProgressIndicator(
                                color = StudioCyanLight,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = ai.statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioCyanLight
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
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

            is AiUiState.Success -> {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = StudioBgDeep,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioEmerald.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = ai.badgeText,
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioEmerald
                            )
                            Text(
                                text = ai.metaText,
                                fontSize = 10.sp,
                                color = StudioPurple
                            )
                        }
                        if (ai.outputText.isNotBlank()) {
                            Text(
                                text = ai.outputText,
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            is AiUiState.Error -> {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = StudioRose.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioRose.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = ai.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFECDD3),
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            AiUiState.Idle -> Unit
        }

        // Media3-Split 20s Segment Video Preview Card (shown when user previews a split part)
        val activeSplitId = state.activeSplitPreviewPartId
        if (activeSplitId != null) {
            val activePart = state.scenes.firstOrNull { it.id == activeSplitId }
            val rawRatio = if (state.videoWidth > 0 && state.videoHeight > 0) {
                state.videoWidth.toFloat() / state.videoHeight.toFloat()
            } else {
                AspectPreset.RATIO_16_9.widthRatio / AspectPreset.RATIO_16_9.heightRatio
            }
            val safeRatio = rawRatio.coerceIn(0.45f, 1.85f)

            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                color = StudioBgDeep,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, StudioCyanLight.copy(alpha = 0.4f)),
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
                            text = "Media3 Split Clip • Part #$activeSplitId (${activePart?.startFormatted ?: "00:00"}-${activePart?.endFormatted ?: "00:20"})",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioCyanLight,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${activePart?.durationSec ?: 20}s MP4",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = StudioEmerald
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .widthIn(max = 300.dp)
                            .fillMaxWidth()
                            .aspectRatio(safeRatio)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black)
                            .border(1.dp, StudioBorder, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        ContentFrame(
                            player = splitPreviewPlayer,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                        IconButton(
                            onClick = {
                                if (splitPreviewPlayer.isPlaying) {
                                    splitPreviewPlayer.pause()
                                } else {
                                    splitPreviewPlayer.play()
                                }
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(StudioBgDeep.copy(alpha = 0.72f))
                                .testTag("split_preview_play_pause_button")
                        ) {
                            Icon(
                                imageVector = if (isSplitPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_pause),
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    val splitFraction = if (state.splitPreviewDurationMs > 0L) {
                        (state.splitPreviewPositionMs.toFloat() / state.splitPreviewDurationMs.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Slider(
                            value = splitFraction,
                            onValueChange = onScrubSplitPreview,
                            colors = SliderDefaults.colors(
                                thumbColor = StudioCyanLight,
                                activeTrackColor = StudioCyan,
                                inactiveTrackColor = Color(0xFF1E293B)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("split_preview_scrubber")
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val curStr = formatDurationMmSs(state.splitPreviewPositionMs / 1000L)
                        val totStr = formatDurationMmSs(state.splitPreviewDurationMs / 1000L)
                        Text(
                            text = "$curStr / $totStr",
                            fontSize = 11.sp,
                            color = StudioTextSecondary
                        )
                    }
                }
            }
        }

        // 20-Second Parts 2-Column Compact Grid (matches reference workflow, paginated for long movies)
        if (state.scenes.isNotEmpty()) {
            val pageSize = 12
            var currentPage by remember(state.selectedVideoUri) { mutableIntStateOf(0) }
            val totalPages = ((state.scenes.size + pageSize - 1) / pageSize).coerceAtLeast(1)
            val safePage = currentPage.coerceIn(0, totalPages - 1)
            val startIdx = safePage * pageSize
            val visibleParts = state.scenes.subList(startIdx, (startIdx + pageSize).coerceAtMost(state.scenes.size))

            Spacer(modifier = Modifier.height(12.dp))
            val splitReadyCount = state.scenes.count { !it.splitVideoPath.isNullOrBlank() }
            val wavReadyCount = state.scenes.count { !it.extractedAudioPath.isNullOrBlank() }
            val textReadyCount = state.scenes.count { it.originalText.isNotBlank() || it.burmeseText.isNotBlank() }
            val missingTextCount = (state.scenes.size - textReadyCount).coerceAtLeast(0)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "20s Split Parts",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudioCyanLight
                )
                Surface(
                    color = if (splitReadyCount > 0) StudioEmerald.copy(alpha = 0.16f) else StudioCyan.copy(alpha = 0.14f),
                    shape = CircleShape,
                    border = BorderStroke(
                        1.dp,
                        if (splitReadyCount > 0) StudioEmerald.copy(alpha = 0.4f) else StudioCyan.copy(alpha = 0.35f)
                    )
                ) {
                    Text(
                        text = when {
                            wavReadyCount > 0 -> "$splitReadyCount/${state.scenes.size} MP4 • $textReadyCount Text"
                            splitReadyCount > 0 -> "$splitReadyCount/${state.scenes.size} Split MP4"
                            else -> "${state.scenes.size} Parts"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (splitReadyCount > 0) StudioEmerald else StudioCyanLight,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }
            if (hasVideo && splitReadyCount > 0 && missingTextCount > 0 && !state.isActiveJobRunning) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onRetryMissingParts,
                    border = BorderStroke(1.dp, StudioGold.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = StudioGold.copy(alpha = 0.12f),
                        contentColor = Color(0xFFFDE68A)
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("step2_retry_missing_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = StudioGold,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Retry Missing Original Text ($missingTextCount)",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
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
                visibleParts.chunked(2).forEach { rowParts ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowParts.forEach { part ->
                            val isSplitReady = !part.splitVideoPath.isNullOrBlank()
                            val isSelectedSplit = activeSplitId == part.id
                            Surface(
                                color = StudioBgDeep,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelectedSplit) StudioCyanLight.copy(alpha = 0.7f) else StudioBorder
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
                                            text = "Part #${part.id}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = Color.White,
                                            maxLines = 1
                                        )
                                        Surface(
                                            color = if (isSplitReady) StudioEmerald.copy(alpha = 0.16f) else StudioPurple.copy(alpha = 0.18f),
                                            shape = CircleShape
                                        ) {
                                            Text(
                                                text = "${part.durationSec}s",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSplitReady) StudioEmerald else Color(0xFFE9D5FF),
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }

                                    val hasAudio = !part.extractedAudioPath.isNullOrBlank()
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${part.startFormatted} - ${part.endFormatted}",
                                            fontSize = 11.sp,
                                            color = StudioTextSecondary
                                        )
                                        if (hasAudio) {
                                            Text(
                                                text = "WAV",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = StudioEmerald
                                            )
                                        }
                                    }

                                    val snippet = part.originalText.ifBlank { part.burmeseText }
                                    val isRetryingThisPart = state.retranscribingPartId == part.id
                                    if (snippet.isNotBlank()) {
                                        Text(
                                            text = snippet,
                                            fontSize = 11.sp,
                                            color = Color(0xFFE2E8F0),
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    } else if (isSplitReady || hasAudio) {
                                        Text(
                                            text = if (isRetryingThisPart) "Extracting text..." else "No original text yet",
                                            fontSize = 11.sp,
                                            color = if (isRetryingThisPart) StudioCyanLight else StudioTextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedButton(
                                            onClick = { onPreviewSplitPart(part) },
                                            enabled = hasVideo,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isSelectedSplit) StudioCyanLight else StudioCyan.copy(alpha = 0.45f)
                                            ),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = if (isSelectedSplit) StudioCyan.copy(alpha = 0.18f) else Color.Transparent
                                            ),
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("preview_split_part_${part.id}")
                                        ) {
                                            Icon(
                                                imageVector = if (isSelectedSplit && isSplitPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                                contentDescription = null,
                                                tint = StudioCyanLight,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = if (isSelectedSplit && isSplitPlaying) "Playing" else "Preview",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = StudioCyanLight,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Surface(
                                            onClick = { if (hasVideo && !state.isActiveJobRunning) onRetrySinglePart(part) },
                                            enabled = hasVideo && !state.isActiveJobRunning,
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (snippet.isBlank() && (isSplitReady || hasAudio)) {
                                                StudioGold.copy(alpha = 0.14f)
                                            } else {
                                                StudioBgDeep
                                            },
                                            border = BorderStroke(
                                                1.dp,
                                                if (snippet.isBlank() && (isSplitReady || hasAudio)) {
                                                    StudioGold.copy(alpha = 0.50f)
                                                } else {
                                                    StudioBorder
                                                }
                                            ),
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("step2_retry_part_${part.id}")
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                if (isRetryingThisPart) {
                                                    CircularProgressIndicator(
                                                        color = StudioCyanLight,
                                                        strokeWidth = 2.dp,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Filled.Refresh,
                                                        contentDescription = "Retry Part #${part.id} Text",
                                                        tint = if (snippet.isBlank() && (isSplitReady || hasAudio)) StudioGold else StudioCyanLight,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (rowParts.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        val step3Locked = state.maxUnlockedStep < 3 || state.isActiveJobRunning
        GradientPrimaryButton(
            text = labels.ctaNextStep3,
            onClick = onNextStep3,
            locked = step3Locked,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("step2_next_step3_button"),
            trailingIcon = {
                Icon(
                    imageVector = if (step3Locked) Icons.Filled.Lock else Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = if (step3Locked) StudioTextSecondary else Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        )
    }
}
