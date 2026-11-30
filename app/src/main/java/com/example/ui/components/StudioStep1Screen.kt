package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import com.example.R
import com.example.model.LocalizedLabels
import com.example.model.ScreenFitMode
import com.example.model.formatDurationMmSs
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanLight
import com.example.ui.theme.StudioPurple
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.viewmodel.StudioUiState

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun StudioStep1Screen(
    state: StudioUiState,
    labels: LocalizedLabels,
    player: Player,
    onPickVideo: () -> Unit,
    onRemoveVideo: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekRelative: (Long) -> Unit,
    onScrub: (Float) -> Unit,
    onOpenAspectModal: () -> Unit,
    onOpenBlurModal: () -> Unit,
    onOpenVoiceModal: () -> Unit,
    onNextStep2: () -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isWide = maxWidth >= 760.dp

        if (isWide) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top
            ) {
                VideoPreviewSectionCard(
                    state = state,
                    labels = labels,
                    player = player,
                    onPickVideo = onPickVideo,
                    onRemoveVideo = onRemoveVideo,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeekRelative = onSeekRelative,
                    onScrub = onScrub,
                    modifier = Modifier.weight(7f)
                )
                VideoSettingsSectionCard(
                    state = state,
                    labels = labels,
                    onOpenAspectModal = onOpenAspectModal,
                    onOpenBlurModal = onOpenBlurModal,
                    onOpenVoiceModal = onOpenVoiceModal,
                    onNextStep2 = onNextStep2,
                    modifier = Modifier.weight(5f)
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                VideoPreviewSectionCard(
                    state = state,
                    labels = labels,
                    player = player,
                    onPickVideo = onPickVideo,
                    onRemoveVideo = onRemoveVideo,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeekRelative = onSeekRelative,
                    onScrub = onScrub
                )
                VideoSettingsSectionCard(
                    state = state,
                    labels = labels,
                    onOpenAspectModal = onOpenAspectModal,
                    onOpenBlurModal = onOpenBlurModal,
                    onOpenVoiceModal = onOpenVoiceModal,
                    onNextStep2 = onNextStep2
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VideoPreviewSectionCard(
    state: StudioUiState,
    labels: LocalizedLabels,
    player: Player,
    onPickVideo: () -> Unit,
    onRemoveVideo: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekRelative: (Long) -> Unit,
    onScrub: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    StudioCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                SectionNumberBadge(number = "1", tint = StudioCyanLight)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = labels.sec1Title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (state.selectedVideoUri != null) {
                    Surface(
                        color = StudioBgDeep,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, StudioPurple.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "${formatDurationMmSs(state.videoDurationSec)} • ${state.scenes.size} Parts",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFE9D5FF),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
                Surface(
                    color = StudioBgDeep,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.25f))
                ) {
                    Text(
                        text = state.aspectPreset.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioCyanLight,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (state.selectedVideoUri == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 290.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(StudioBgDeep.copy(alpha = 0.8f))
                    .border(
                        width = 1.5.dp,
                        color = StudioCyan.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(18.dp)
                    )
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(StudioCyan.copy(alpha = 0.22f), StudioPurple.copy(alpha = 0.22f))
                                )
                            )
                            .border(1.dp, StudioCyanLight.copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CloudUpload,
                            contentDescription = stringResource(R.string.cd_select_video),
                            tint = StudioCyanLight,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = labels.dropzoneHeading,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = labels.dropzoneSub,
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }

                    GradientPrimaryButton(
                        text = labels.btnSelectVideo,
                        onClick = onPickVideo,
                        modifier = Modifier
                            .widthIn(max = 260.dp)
                            .testTag("select_video_button"),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.VideoLibrary,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(StudioBgDeep)
                        .border(1.dp, StudioBorder, RoundedCornerShape(18.dp))
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val rawRatio = if (state.aspectPreset == com.example.model.AspectPreset.ORIGINAL && state.videoWidth > 0 && state.videoHeight > 0) {
                        state.videoWidth.toFloat() / state.videoHeight.toFloat()
                    } else {
                        state.aspectPreset.widthRatio / state.aspectPreset.heightRatio
                    }
                    val ratio = rawRatio.coerceIn(0.4f, 2.2f)
                    val availW = maxWidth
                    val availH = maxHeight
                    val targetW = minOf(availW, availH * ratio)
                    val targetH = targetW / ratio
                    Box(
                        modifier = Modifier
                            .animateContentSize()
                            .size(width = targetW, height = targetH)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black)
                            .border(1.dp, StudioCyanLight.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        ContentFrame(
                            player = player,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = if (state.screenFitMode == ScreenFitMode.FILL) ContentScale.Crop else ContentScale.Fit
                        )
                        BlurShieldOverlayBox(blurConfig = state.blurConfig)
                    }
                }

                // Timeline Scrubber & -10s / Play / +10s Controls
                Surface(
                    color = StudioBgDeep,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, StudioBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val curStr = formatDurationMmSs(state.currentPlaybackMs / 1000L)
                            val totStr = formatDurationMmSs(state.totalPlaybackMs / 1000L)
                            Text(
                                text = curStr,
                                fontSize = 11.sp,
                                color = StudioCyanLight
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            val fraction = if (state.totalPlaybackMs > 0L) {
                                (state.currentPlaybackMs.toFloat() / state.totalPlaybackMs.toFloat()).coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            Slider(
                                value = fraction,
                                onValueChange = onScrub,
                                colors = SliderDefaults.colors(
                                    thumbColor = StudioCyanLight,
                                    activeTrackColor = StudioCyan,
                                    inactiveTrackColor = Color(0xFF1E293B)
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = totStr,
                                fontSize = 11.sp,
                                color = StudioTextSecondary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Surface(
                                onClick = onPickVideo,
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF1E293B),
                                border = BorderStroke(1.dp, StudioBorder),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                ) {
                                    Text(
                                        text = labels.btnChangeVideo,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = StudioCyanLight
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                IconButton(
                                    onClick = { onSeekRelative(-10_000L) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("seek_back_10_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Replay10,
                                        contentDescription = "Back 10s",
                                        tint = StudioTextSecondary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                IconButton(
                                    onClick = onTogglePlayPause,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("play_pause_button")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(StudioCyan.copy(alpha = 0.24f))
                                            .border(1.dp, StudioCyanLight.copy(alpha = 0.45f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                            contentDescription = stringResource(R.string.cd_play_pause),
                                            tint = StudioCyanLight,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onSeekRelative(10_000L) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("seek_forward_10_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Forward10,
                                        contentDescription = "Forward 10s",
                                        tint = StudioTextSecondary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            Surface(
                                onClick = onRemoveVideo,
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF3F1D2B),
                                border = BorderStroke(1.dp, Color(0xFFFB7185).copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("remove_video_button")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Remove video",
                                        tint = Color(0xFFFDA4AF),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Remove",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFFDA4AF)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoSettingsSectionCard(
    state: StudioUiState,
    labels: LocalizedLabels,
    onOpenAspectModal: () -> Unit,
    onOpenBlurModal: () -> Unit,
    onOpenVoiceModal: () -> Unit,
    onNextStep2: () -> Unit,
    modifier: Modifier = Modifier
) {
    StudioCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionNumberBadge(number = "2", tint = StudioPurple)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = labels.sec2Title,
                style = MaterialTheme.typography.titleSmall,
                color = Color.White
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingSummaryTile(
                icon = Icons.Filled.AspectRatio,
                accent = StudioCyanLight,
                title = labels.setAspectTitle,
                subtitle = "${state.aspectPreset.label} • ${state.screenFitMode.label}",
                actionLabel = labels.btnConfigure,
                testTag = "configure_aspect_button",
                onClick = onOpenAspectModal
            )

            SettingSummaryTile(
                icon = Icons.Filled.VisibilityOff,
                accent = StudioPurple,
                title = labels.setBlurTitle,
                subtitle = state.blurConfig.summaryText(),
                actionLabel = labels.btnAdjust,
                testTag = "adjust_blur_button",
                onClick = onOpenBlurModal
            )

            SettingSummaryTile(
                icon = Icons.Filled.RecordVoiceOver,
                accent = StudioCyan,
                title = labels.setVoiceTitle,
                subtitle = "${state.selectedVoice.label} • ${"%.2f".format(state.voiceRate)}x • ${state.audioMixSettings.summaryText()}",
                actionLabel = labels.btnSelect,
                testTag = "select_voice_button",
                onClick = onOpenVoiceModal
            )

            Spacer(modifier = Modifier.height(4.dp))

            GradientPrimaryButton(
                text = labels.ctaNextStep2,
                onClick = onNextStep2,
                modifier = Modifier.testTag("next_step2_button"),
                trailingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )
        }
    }
}

@Composable
private fun SettingSummaryTile(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    actionLabel: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = StudioBgDeep,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.16f))
                        .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                color = Color(0xFF1E293B),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, StudioBorder)
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}
