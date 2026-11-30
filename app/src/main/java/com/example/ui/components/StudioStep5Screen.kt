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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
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
import com.example.model.LocalizedLabels
import com.example.model.RenderUiState
import com.example.model.formatDurationMmSs
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanLight
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioPurple
import com.example.ui.theme.StudioRose
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.viewmodel.StudioUiState

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun StudioStep5Screen(
    state: StudioUiState,
    labels: LocalizedLabels,
    renderedPlayer: Player,
    onBackToStep4: () -> Unit,
    onGoToStep1: () -> Unit,
    onRenderMp4: () -> Unit,
    onCancelJob: () -> Unit,
    onPreviewDubbedPart: (Int) -> Unit,
    onPlayFullCombinedMovie: () -> Unit,
    onScrubRenderedVideo: (Float) -> Unit,
    onSaveCombinedMp4: () -> Unit,
    onShareCombinedMp4: () -> Unit,
    onExportSrt: () -> Unit,
    onSaveToHistory: () -> Unit
) {
    var isRenderedPlaying by remember { mutableStateOf(renderedPlayer.isPlaying) }

    DisposableEffect(renderedPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isRenderedPlaying = isPlaying
            }
        }
        renderedPlayer.addListener(listener)
        onDispose {
            renderedPlayer.removeListener(listener)
        }
    }

    StudioCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = labels.step5Heading,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        color = StudioEmerald.copy(alpha = 0.16f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, StudioEmerald.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "${state.dubbedParts.size}/${state.scenes.size}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = StudioEmerald,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${state.aspectPreset.label} • ${if (state.blurConfig.enabled) "Blur Active" else "Clean Video"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioCyanLight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = onBackToStep4,
                border = BorderStroke(1.dp, StudioBorder),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("step5_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(labels.btnBack, style = MaterialTheme.typography.labelMedium, color = Color.White)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        val hasVideo = state.selectedVideoUri != null
        if (!hasVideo) {
            NoVideoGuardCard(onGoToStep1 = onGoToStep1)
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Overview Metrics Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OverviewStatBox(
                label = "Aspect & Framing",
                value = "${state.aspectPreset.key} (${state.screenFitMode.label})",
                tint = StudioCyanLight,
                modifier = Modifier.weight(1f)
            )
            OverviewStatBox(
                label = "Burmese AI Voice",
                value = "${state.selectedVoice.shortBadge} • ${String.format("%.2fx", state.voiceRate)}",
                tint = Color(0xFFD8B4FE),
                modifier = Modifier.weight(1f)
            )
            OverviewStatBox(
                label = "Audio Mix",
                value = if (state.audioMixSettings.originalBgmPercent > 0) "BGM ${state.audioMixSettings.originalBgmPercent}%" else "Clean Voice",
                tint = StudioEmerald,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 2-Column Chunk Status Grid (live render % + Preview Clip buttons matching reference video)
        if (state.scenes.isNotEmpty()) {
            val pageSize = 12
            var currentPage by remember(state.selectedVideoUri, state.scenes.size) { mutableIntStateOf(0) }
            val totalPages = ((state.scenes.size + pageSize - 1) / pageSize).coerceAtLeast(1)
            val safePage = currentPage.coerceIn(0, totalPages - 1)
            val startIdx = safePage * pageSize
            val visibleScenes = state.scenes.subList(startIdx, (startIdx + pageSize).coerceAtMost(state.scenes.size))
            val dubbedByPartNum = state.dubbedParts.associateBy { it.partNumber }
            val isRenderingNow = state.renderState is RenderUiState.Rendering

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
                        rowScenes.forEach { part ->
                            val dubbed = dubbedByPartNum[part.id]
                            val pct = state.perPartRenderPercent[part.id] ?: if (dubbed != null) 100 else 0
                            val isActiveChunk = isRenderingNow && dubbed == null && pct > 0

                            Surface(
                                color = StudioBgDeep,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (dubbed != null) StudioEmerald.copy(alpha = 0.45f) else StudioBorder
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
                                            color = Color.White
                                        )
                                        when {
                                            dubbed != null -> {
                                                Icon(
                                                    imageVector = Icons.Filled.CheckCircle,
                                                    contentDescription = "Rendered",
                                                    tint = StudioEmerald,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            isActiveChunk -> {
                                                Text(
                                                    text = "${pct}%",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = StudioCyanLight
                                                )
                                            }
                                            else -> {
                                                Text(
                                                    text = "0%",
                                                    fontSize = 11.sp,
                                                    color = StudioTextMuted
                                                )
                                            }
                                        }
                                    }

                                    Text(
                                        text = "${part.startFormatted} - ${part.endFormatted}",
                                        fontSize = 10.sp,
                                        color = StudioTextSecondary
                                    )

                                    if (dubbed != null) {
                                        val dubbedIdx = state.dubbedParts.indexOfFirst { it.partNumber == part.id }
                                        OutlinedButton(
                                            onClick = { if (dubbedIdx >= 0) onPreviewDubbedPart(dubbedIdx) },
                                            border = BorderStroke(1.dp, StudioCyanLight.copy(alpha = 0.45f)),
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.PlayArrow,
                                                contentDescription = null,
                                                tint = StudioCyanLight,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Preview Clip",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = StudioCyanLight
                                            )
                                        }
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            LinearProgressIndicator(
                                                progress = { (pct / 100f).coerceIn(0f, 1f) },
                                                color = if (isActiveChunk) StudioCyanLight else Color(0xFF334155),
                                                trackColor = Color(0xFF1E293B),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(5.dp)
                                                    .clip(CircleShape)
                                            )
                                            Text(
                                                text = if (isActiveChunk) "Rendering ($pct%)..." else "Ready to Render",
                                                fontSize = 10.sp,
                                                color = if (isActiveChunk) StudioCyanLight else StudioTextMuted
                                            )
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
            Spacer(modifier = Modifier.height(12.dp))
        }

        GradientPrimaryButton(
            text = "${labels.btnRenderCombine} (${state.scenes.size} Parts)",
            onClick = onRenderMp4,
            enabled = hasVideo && state.renderState !is RenderUiState.Rendering,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("render_combine_mp4_button"),
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.MovieCreation,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        )

        Spacer(modifier = Modifier.height(12.dp))

        when (val render = state.renderState) {
            is RenderUiState.Rendering -> {
                Surface(
                    color = StudioBgDeep,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, StudioCyanLight.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = render.statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioCyanLight,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${render.progressPercent}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (render.progressPercent / 100f).coerceIn(0f, 1f) },
                            color = StudioCyanLight,
                            trackColor = Color(0xFF1E293B),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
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

            is RenderUiState.Completed -> {
                Surface(
                    color = StudioBgDeep,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, StudioEmerald.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val activePartNum = state.activeStep5PreviewPartNum
                            Text(
                                text = if (activePartNum != null) {
                                    "Previewing Chunk Part #$activePartNum"
                                } else {
                                    "Recap Movie Ready • ${render.partsCount} Parts (${render.totalDurationSec}s)"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = if (activePartNum != null) StudioCyanLight else StudioEmerald,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            if (activePartNum != null) {
                                Surface(
                                    onClick = onPlayFullCombinedMovie,
                                    shape = RoundedCornerShape(8.dp),
                                    color = StudioEmerald.copy(alpha = 0.18f),
                                    border = BorderStroke(1.dp, StudioEmerald.copy(alpha = 0.45f)),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                        Text(
                                            text = "Full Movie",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = StudioEmerald
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = render.fileSizeMb,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StudioCyanLight
                                )
                            }
                        }

                        val rawAspectRatio = if (state.aspectPreset == AspectPreset.ORIGINAL && state.videoWidth > 0 && state.videoHeight > 0) {
                            state.videoWidth.toFloat() / state.videoHeight.toFloat()
                        } else {
                            state.aspectPreset.widthRatio / state.aspectPreset.heightRatio
                        }
                        val aspectRatio = rawAspectRatio.coerceIn(0.45f, 1.85f)
                        Box(
                            modifier = Modifier
                                .widthIn(max = 320.dp)
                                .fillMaxWidth()
                                .aspectRatio(aspectRatio)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black)
                                .border(1.dp, StudioBorder, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            ContentFrame(
                                player = renderedPlayer,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit
                            )
                            IconButton(
                                onClick = {
                                    if (renderedPlayer.isPlaying) {
                                        renderedPlayer.pause()
                                    } else {
                                        renderedPlayer.play()
                                    }
                                },
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(StudioBgDeep.copy(alpha = 0.72f))
                                    .testTag("rendered_play_pause_button")
                            ) {
                                Icon(
                                    imageVector = if (isRenderedPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = stringResource(R.string.cd_play_pause),
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }

                        val renderedFraction = if (state.renderedDurationMs > 0L) {
                            (state.renderedPositionMs.toFloat() / state.renderedDurationMs.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Slider(
                                value = renderedFraction,
                                onValueChange = onScrubRenderedVideo,
                                colors = SliderDefaults.colors(
                                    thumbColor = StudioCyanLight,
                                    activeTrackColor = StudioCyan,
                                    inactiveTrackColor = Color(0xFF1E293B)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("rendered_video_scrubber")
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            val curStr = formatDurationMmSs(state.renderedPositionMs / 1000L)
                            val totStr = formatDurationMmSs(state.renderedDurationMs / 1000L)
                            Text(
                                text = "$curStr / $totStr",
                                fontSize = 11.sp,
                                color = StudioTextSecondary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GradientPrimaryButton(
                                text = labels.btnDownloadMp4,
                                onClick = onSaveCombinedMp4,
                                modifier = Modifier
                                    .weight(1.3f)
                                    .testTag("save_combined_mp4_button"),
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Download,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            )
                            OutlinedButton(
                                onClick = onShareCombinedMp4,
                                border = BorderStroke(1.dp, StudioCyanLight.copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(0.8f)
                                    .heightIn(min = 50.dp)
                                    .testTag("share_combined_mp4_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = null,
                                    tint = StudioCyanLight,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Share", style = MaterialTheme.typography.labelMedium, color = StudioCyanLight)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onExportSrt,
                                border = BorderStroke(1.dp, StudioBorder),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("export_srt_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Subtitles,
                                    contentDescription = null,
                                    tint = StudioCyanLight,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = labels.btnExportSrt,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            OutlinedButton(
                                onClick = onSaveToHistory,
                                border = BorderStroke(1.dp, StudioPurple.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = StudioPurple.copy(alpha = 0.14f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("save_history_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.BookmarkAdd,
                                    contentDescription = null,
                                    tint = Color(0xFFE9D5FF),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = labels.btnSaveHistory,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFE9D5FF),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            is RenderUiState.Error -> {
                Surface(
                    color = StudioRose.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, StudioRose.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = render.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFECDD3),
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            RenderUiState.Idle -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onExportSrt,
                        border = BorderStroke(1.dp, StudioBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("export_srt_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Subtitles,
                            contentDescription = null,
                            tint = StudioCyanLight,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = labels.btnExportSrt,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = onSaveToHistory,
                        border = BorderStroke(1.dp, StudioPurple.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("save_history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.BookmarkAdd,
                            contentDescription = null,
                            tint = Color(0xFFE9D5FF),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = labels.btnSaveHistory,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE9D5FF),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OverviewStatBox(
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = StudioBgDeep,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, StudioBorder),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = label,
                fontSize = 10.sp,
                color = StudioTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
