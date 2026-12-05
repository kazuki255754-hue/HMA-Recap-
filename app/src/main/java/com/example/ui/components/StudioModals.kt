package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import com.example.R
import com.example.model.AspectPreset
import com.example.model.AudioMixSettings
import com.example.model.BlurMaskConfig
import com.example.model.BlurMaskStyle
import com.example.model.MAX_VIDEO_SPEED
import com.example.model.MIN_VIDEO_SPEED
import com.example.model.RenderUiState
import com.example.model.ScenePart
import com.example.model.ScreenFitMode
import com.example.model.StudioVoiceCatalog
import com.example.model.VoiceGender
import com.example.model.VoicePersona
import com.example.model.formatDurationMmSs
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanLight
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioPurple
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.viewmodel.StudioUiState
import kotlin.math.roundToInt

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun AspectRatioDialog(
    hasVideo: Boolean,
    player: Player,
    selectedAspect: AspectPreset,
    selectedFit: ScreenFitMode,
    onSelectAspect: (AspectPreset) -> Unit,
    onSelectFit: (ScreenFitMode) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        StudioCard(
            borderColor = StudioCyanLight.copy(alpha = 0.28f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Video Aspect Ratio & Canvas",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cd_close_modal),
                            tint = StudioTextSecondary
                        )
                    }
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioBgDeep)
                        .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val ratio = (selectedAspect.widthRatio / selectedAspect.heightRatio).coerceIn(0.4f, 2.2f)
                    val targetW = minOf(maxWidth, maxHeight * ratio)
                    val targetH = targetW / ratio
                    Box(
                        modifier = Modifier
                            .size(width = targetW, height = targetH)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black)
                            .border(1.dp, StudioCyanLight.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (hasVideo) {
                            ContentFrame(
                                player = player,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = if (selectedFit == ScreenFitMode.FILL) ContentScale.Crop else ContentScale.Fit
                            )
                        } else {
                            Text(
                                text = "Upload a video to preview framing",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                }

                val presets = AspectPreset.entries
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.chunked(3).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { preset ->
                                val active = preset == selectedAspect
                                Surface(
                                    onClick = { onSelectAspect(preset) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (active) StudioCyan.copy(alpha = 0.22f) else StudioBgDeep,
                                    border = BorderStroke(1.dp, if (active) StudioCyanLight else StudioBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(6.dp)) {
                                        Text(
                                            text = preset.label,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (active) Color.White else StudioTextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ScreenFitMode.entries.forEach { mode ->
                        val active = mode == selectedFit
                        Surface(
                            onClick = { onSelectFit(mode) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) StudioCyan.copy(alpha = 0.2f) else StudioBgDeep,
                            border = BorderStroke(1.dp, if (active) StudioCyanLight else StudioBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(8.dp)) {
                                Text(
                                    text = if (mode == ScreenFitMode.FIT) "Fit (Black Bars)" else "Fill Screen",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) StudioCyanLight else StudioTextSecondary
                                )
                            }
                        }
                    }
                }

                GradientPrimaryButton(
                    text = "Apply Aspect Ratio",
                    onClick = onDismiss,
                    modifier = Modifier.testTag("apply_aspect_button")
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun BlurMaskDialog(
    hasVideo: Boolean,
    player: Player,
    fitMode: ScreenFitMode,
    blurConfig: BlurMaskConfig,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectStyle: (BlurMaskStyle) -> Unit,
    onUpdateAxis: (y: Int?, height: Int?, width: Int?, strength: Int?) -> Unit,
    onResetZero: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        StudioCard(
            borderColor = StudioPurple.copy(alpha = 0.35f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Blur Overlay Mask",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White
                        )
                        Text(
                            text = "Center calibrated at 0% (-50% to +50%)",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary
                        )
                    }
                    Surface(
                        onClick = onResetZero,
                        shape = RoundedCornerShape(10.dp),
                        color = StudioBgDeep,
                        border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.35f)),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                            Text(
                                text = "Reset 0%",
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioCyanLight
                            )
                        }
                    }
                }

                Surface(
                    color = StudioBgDeep,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Enable Subtitle Blur Shield",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White
                            )
                            Text(
                                text = if (blurConfig.enabled) "Active during render" else "Bypassed (clean original video)",
                                fontSize = 11.sp,
                                color = StudioTextSecondary
                            )
                        }
                        Switch(
                            checked = blurConfig.enabled,
                            onCheckedChange = onToggleEnabled,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = StudioPurple,
                                uncheckedThumbColor = StudioTextSecondary,
                                uncheckedTrackColor = Color(0xFF1E293B)
                            ),
                            modifier = Modifier.testTag("toggle_blur_enabled_switch")
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(165.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioBgDeep)
                        .border(1.dp, StudioBorder, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (hasVideo) {
                        ContentFrame(
                            player = player,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = if (fitMode == ScreenFitMode.FILL) ContentScale.Crop else ContentScale.Fit
                        )
                    } else {
                        Text(
                            text = "No uploaded video selected",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextMuted
                        )
                    }
                    BlurShieldOverlayBox(blurConfig = blurConfig, badgeLabel = "0% Center")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        BlurMaskStyle.BOX to "Box Blur",
                        BlurMaskStyle.FILM_STRIP to "Film Strip"
                    ).forEach { (style, title) ->
                        val active = blurConfig.style == style
                        Surface(
                            onClick = { if (blurConfig.enabled) onSelectStyle(style) },
                            enabled = blurConfig.enabled,
                            shape = RoundedCornerShape(12.dp),
                            color = if (active && blurConfig.enabled) StudioPurple.copy(alpha = 0.22f) else StudioBgDeep,
                            border = BorderStroke(1.dp, if (active && blurConfig.enabled) StudioPurple else StudioBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(8.dp)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active && blurConfig.enabled) Color(0xFFE9D5FF) else StudioTextSecondary
                                )
                            }
                        }
                    }
                }

                ZeroCenterBlurSlider(
                    title = "Vertical Position (Y)",
                    value = blurConfig.yPercent,
                    formatted = blurConfig.formatValue(blurConfig.yPercent),
                    enabled = blurConfig.enabled,
                    onValueChange = { onUpdateAxis(it, null, null, null) }
                )
                ZeroCenterBlurSlider(
                    title = "Mask Height",
                    value = blurConfig.heightPercent,
                    formatted = blurConfig.formatValue(blurConfig.heightPercent),
                    enabled = blurConfig.enabled,
                    onValueChange = { onUpdateAxis(null, it, null, null) }
                )
                ZeroCenterBlurSlider(
                    title = "Mask Width",
                    value = blurConfig.widthPercent,
                    formatted = blurConfig.formatValue(blurConfig.widthPercent),
                    enabled = blurConfig.enabled,
                    onValueChange = { onUpdateAxis(null, null, it, null) }
                )
                ZeroCenterBlurSlider(
                    title = "Blur Strength / Density",
                    value = blurConfig.strengthPercent,
                    formatted = blurConfig.formatValue(blurConfig.strengthPercent),
                    enabled = blurConfig.enabled,
                    onValueChange = { onUpdateAxis(null, null, null, it) }
                )

                GradientPrimaryButton(
                    text = "Apply Blur Mask",
                    onClick = onDismiss,
                    modifier = Modifier.testTag("apply_blur_button")
                )
            }
        }
    }
}

@Composable
private fun ZeroCenterBlurSlider(
    title: String,
    value: Int,
    formatted: String,
    enabled: Boolean,
    onValueChange: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = if (enabled) Color.White else StudioTextMuted,
                fontWeight = FontWeight.SemiBold
            )
            Surface(
                color = StudioBgDeep,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, StudioBorder)
            ) {
                Text(
                    text = formatted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (enabled) StudioCyanLight else StudioTextMuted,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt()) },
            enabled = enabled,
            valueRange = -50f..50f,
            colors = SliderDefaults.colors(
                thumbColor = StudioCyanLight,
                activeTrackColor = StudioPurple,
                inactiveTrackColor = Color(0xFF1E293B)
            )
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("-50%", fontSize = 10.sp, color = StudioTextMuted)
            Text("0%", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = StudioCyanLight)
            Text("+50%", fontSize = 10.sp, color = StudioTextMuted)
        }
    }
}

@Composable
fun VoiceSelectorDialog(
    selectedVoice: VoicePersona,
    voiceRate: Float,
    audioMixSettings: AudioMixSettings,
    isPreviewLoading: Boolean,
    onSelectVoice: (VoicePersona) -> Unit,
    onUpdateRate: (Float) -> Unit,
    onUpdateAudioMix: (gainPercent: Int?, bgmPercent: Int?, autoDuck: Boolean?) -> Unit,
    onTestVoice: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        StudioCard(
            borderColor = StudioCyanLight.copy(alpha = 0.28f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AI Studio Voices & Audio Mix",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White
                        )
                        Text(
                            text = "Gemini Neural Voices (M6 / F3) + Male Shifter",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cd_close_modal),
                            tint = StudioTextSecondary
                        )
                    }
                }

                VoiceGroupGrid(
                    header = "ယောက်ျားလေး အသံ ၆ မျိုး (Male Voices)",
                    headerColor = StudioCyanLight,
                    voices = StudioVoiceCatalog.filter { it.gender == VoiceGender.MALE },
                    selectedVoice = selectedVoice,
                    accentColor = StudioCyanLight,
                    onSelectVoice = onSelectVoice
                )

                VoiceGroupGrid(
                    header = "မိန်းကလေး အသံ ၃ မျိုး (Female Voices)",
                    headerColor = StudioPurple,
                    voices = StudioVoiceCatalog.filter { it.gender == VoiceGender.FEMALE },
                    selectedVoice = selectedVoice,
                    accentColor = StudioPurple,
                    onSelectVoice = onSelectVoice
                )

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Narration Speed", style = MaterialTheme.typography.bodySmall, color = Color.White)
                        Text(
                            text = "${"%.2f".format(voiceRate)}x",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioCyanLight
                        )
                    }
                    Slider(
                        value = voiceRate,
                        onValueChange = onUpdateRate,
                        valueRange = 0.75f..1.50f,
                        colors = SliderDefaults.colors(
                            thumbColor = StudioCyanLight,
                            activeTrackColor = StudioCyan,
                            inactiveTrackColor = Color(0xFF1E293B)
                        )
                    )
                }

                Surface(
                    color = StudioBgDeep,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Pro Audio Mixing & Auto-Ducking",
                            style = MaterialTheme.typography.labelLarge,
                            color = StudioCyanLight
                        )

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Narration Voice Boost", style = MaterialTheme.typography.bodySmall, color = Color.White)
                                Text(
                                    text = "${audioMixSettings.narrationGainPercent}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StudioCyanLight
                                )
                            }
                            Slider(
                                value = audioMixSettings.narrationGainPercent.toFloat(),
                                onValueChange = { onUpdateAudioMix(it.roundToInt(), null, null) },
                                valueRange = 70f..150f,
                                colors = SliderDefaults.colors(
                                    thumbColor = StudioCyanLight,
                                    activeTrackColor = StudioCyan,
                                    inactiveTrackColor = Color(0xFF1E293B)
                                )
                            )
                        }

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Original Movie Audio / SFX", style = MaterialTheme.typography.bodySmall, color = Color.White)
                                Text(
                                    text = if (audioMixSettings.originalBgmPercent <= 0) "Mute (0%)" else "${audioMixSettings.originalBgmPercent}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StudioPurple
                                )
                            }
                            Slider(
                                value = audioMixSettings.originalBgmPercent.toFloat(),
                                onValueChange = { onUpdateAudioMix(null, it.roundToInt(), null) },
                                valueRange = 0f..60f,
                                colors = SliderDefaults.colors(
                                    thumbColor = StudioPurple,
                                    activeTrackColor = StudioPurple,
                                    inactiveTrackColor = Color(0xFF1E293B)
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-Duck Movie Audio Under Voice",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (audioMixSettings.originalBgmPercent > 0) Color.White else StudioTextMuted
                                )
                                Text(
                                    text = "Lowers movie SFX smoothly when narrator speaks",
                                    fontSize = 10.sp,
                                    color = StudioTextSecondary
                                )
                            }
                            Switch(
                                checked = audioMixSettings.autoDuckingEnabled,
                                onCheckedChange = { onUpdateAudioMix(null, null, it) },
                                enabled = audioMixSettings.originalBgmPercent > 0,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = StudioCyan,
                                    uncheckedThumbColor = StudioTextSecondary,
                                    uncheckedTrackColor = Color(0xFF1E293B)
                                ),
                                modifier = Modifier.testTag("auto_duck_switch")
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onTestVoice,
                        enabled = !isPreviewLoading,
                        border = BorderStroke(1.dp, StudioBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = StudioCyanLight),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                            .testTag("test_voice_button")
                    ) {
                        if (isPreviewLoading) {
                            CircularProgressIndicator(
                                color = StudioCyanLight,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = stringResource(R.string.cd_listen_voice),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isPreviewLoading) "Loading AI..." else "Test Voice",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    GradientPrimaryButton(
                        text = "Apply Voice",
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("apply_voice_button")
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceGroupGrid(
    header: String,
    headerColor: Color,
    voices: List<VoicePersona>,
    selectedVoice: VoicePersona,
    accentColor: Color,
    onSelectVoice: (VoicePersona) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = header,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            color = headerColor
        )
        voices.forEach { persona ->
            val active = persona.id == selectedVoice.id
            Surface(
                onClick = { onSelectVoice(persona) },
                shape = RoundedCornerShape(12.dp),
                color = if (active) accentColor.copy(alpha = 0.18f) else StudioBgDeep,
                border = BorderStroke(1.dp, if (active) accentColor else StudioBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("voice_option_${persona.id.lowercase()}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = persona.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                        Text(
                            text = persona.burmeseTagline,
                            fontSize = 11.sp,
                            color = if (active) Color(0xFFE2E8F0) else StudioTextSecondary
                        )
                    }
                    Surface(
                        color = accentColor.copy(alpha = 0.25f),
                        shape = CircleShape
                    ) {
                        Text(
                            text = persona.shortBadge,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PasteAllDialog(
    initialText: String,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(initialText) { mutableStateOf(initialText) }
    Dialog(onDismissRequest = onDismiss) {
        StudioCard(
            borderColor = StudioPurple.copy(alpha = 0.35f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Paste All Translated Parts",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White
                )
                Text(
                    text = "Paste [Part 1] ... [Part 2] ... translations below:",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text("[Part 1] ...\n[Part 2] ...", color = StudioTextMuted) },
                    minLines = 5,
                    maxLines = 9,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = StudioCyanLight,
                        unfocusedBorderColor = StudioPurple.copy(alpha = 0.4f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = StudioBgDeep,
                        unfocusedContainerColor = StudioBgDeep
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        border = BorderStroke(1.dp, StudioBorder),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Cancel", color = StudioTextSecondary)
                    }
                    GradientPrimaryButton(
                        text = "Apply All",
                        onClick = {
                            onApply(text)
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
fun EditPartScriptDialog(
    part: ScenePart,
    isAudioPreviewLoading: Boolean,
    onPlayOriginalAudio: () -> Unit,
    onPreviewBurmeseVoice: (scriptText: String) -> Unit,
    onSave: (scriptText: String) -> Unit,
    onDismiss: () -> Unit
) {
    val isCurrentlyBurmese = part.burmeseText.isNotBlank()
    var scriptDraft by remember(part.id, part.burmeseText, part.originalText) {
        mutableStateOf(part.burmeseText.ifBlank { part.originalText })
    }
    val hasExtractedAudio = !part.extractedAudioPath.isNullOrBlank()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        StudioCard(
            borderColor = StudioCyanLight.copy(alpha = 0.35f),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .widthIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Edit Part #${part.id} Script",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White
                        )
                        Text(
                            text = "${part.startFormatted} - ${part.endFormatted} (${part.durationSec}s) • ${if (isCurrentlyBurmese) "Burmese Voiceover" else "Original (Step 2)"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isCurrentlyBurmese) StudioEmerald else StudioCyanLight
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cd_close_modal),
                            tint = StudioTextSecondary
                        )
                    }
                }

                OutlinedTextField(
                    value = scriptDraft,
                    onValueChange = { scriptDraft = it },
                    label = {
                        Text(
                            text = "Voiceover Script (မြန်မာအသံစာသား)",
                            color = if (isCurrentlyBurmese) StudioEmerald else StudioCyanLight
                        )
                    },
                    placeholder = { Text("မြန်မာအသံစာသား ရိုက်ထည့်ပါ...", color = StudioTextMuted) },
                    minLines = 4,
                    maxLines = 8,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = StudioPurple,
                        unfocusedBorderColor = StudioPurple.copy(alpha = 0.45f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = StudioBgDeep,
                        unfocusedContainerColor = StudioBgDeep
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("part_script_editor")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onPlayOriginalAudio,
                        enabled = hasExtractedAudio,
                        border = BorderStroke(
                            1.dp,
                            if (hasExtractedAudio) StudioEmerald.copy(alpha = 0.45f) else StudioBorder
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("dialog_orig_audio_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = null,
                            tint = if (hasExtractedAudio) StudioEmerald else StudioTextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Orig Audio",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hasExtractedAudio) StudioEmerald else StudioTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = { onPreviewBurmeseVoice(scriptDraft) },
                        enabled = !isAudioPreviewLoading && scriptDraft.isNotBlank(),
                        border = BorderStroke(1.dp, StudioCyanLight.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("dialog_voice_preview_button")
                    ) {
                        if (isAudioPreviewLoading) {
                            CircularProgressIndicator(
                                color = StudioCyanLight,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(15.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.RecordVoiceOver,
                                contentDescription = null,
                                tint = StudioCyanLight,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isAudioPreviewLoading) "Loading..." else "Voice Preview",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioCyanLight,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        border = BorderStroke(1.dp, StudioBorder),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Cancel", color = StudioTextSecondary)
                    }
                    GradientPrimaryButton(
                        text = "Save Script",
                        onClick = {
                            onSave(scriptDraft)
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("save_part_script_button")
                    )
                }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun RecapCompletedModal(
    state: StudioUiState,
    completed: RenderUiState.Completed,
    renderedPlayer: Player,
    onSeekRelative: (Long) -> Unit,
    onScrub: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onSaveToMovies: () -> Unit,
    onShareMp4: () -> Unit,
    onExportSrt: () -> Unit,
    onDoneReturnHome: () -> Unit,
    onDismiss: () -> Unit
) {
    var isPlaying by remember { mutableStateOf(renderedPlayer.isPlaying) }

    DisposableEffect(renderedPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
        }
        renderedPlayer.addListener(listener)
        onDispose {
            renderedPlayer.removeListener(listener)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        StudioCard(
            borderColor = StudioEmerald.copy(alpha = 0.5f),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .widthIn(max = 540.dp)
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(StudioEmerald.copy(alpha = 0.2f))
                                .border(1.dp, StudioEmerald.copy(alpha = 0.55f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = StudioEmerald,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Recap Movie Rendered!",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White
                            )
                            Text(
                                text = "${completed.partsCount} Parts • ${completed.totalDurationSec}s • ${completed.fileSizeMb} • ${state.aspectPreset.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioCyanLight,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("modal_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cd_close_modal),
                            tint = StudioTextSecondary
                        )
                    }
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioBgDeep)
                        .border(1.dp, StudioBorder, RoundedCornerShape(14.dp))
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val rawRatio = if (state.aspectPreset == AspectPreset.ORIGINAL && state.videoWidth > 0 && state.videoHeight > 0) {
                        state.videoWidth.toFloat() / state.videoHeight.toFloat()
                    } else {
                        state.aspectPreset.widthRatio / state.aspectPreset.heightRatio
                    }
                    val ratio = rawRatio.coerceIn(0.45f, 2.0f)
                    val targetW = minOf(maxWidth, maxHeight * ratio)
                    val targetH = targetW / ratio

                    Box(
                        modifier = Modifier
                            .size(width = targetW, height = targetH)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black)
                            .border(1.dp, StudioEmerald.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        ContentFrame(
                            player = renderedPlayer,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    }
                }

                val fraction = if (state.renderedDurationMs > 0L) {
                    (state.renderedPositionMs.toFloat() / state.renderedDurationMs.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatDurationMmSs(state.renderedPositionMs / 1000L),
                        fontSize = 11.sp,
                        color = StudioCyanLight
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Slider(
                        value = fraction,
                        onValueChange = onScrub,
                        colors = SliderDefaults.colors(
                            thumbColor = StudioEmerald,
                            activeTrackColor = StudioCyan,
                            inactiveTrackColor = Color(0xFF1E293B)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("modal_video_scrubber")
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = formatDurationMmSs(state.renderedDurationMs / 1000L),
                        fontSize = 11.sp,
                        color = StudioTextSecondary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { onSeekRelative(-10_000L) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("modal_seek_back_10")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Replay10,
                            contentDescription = "Back 10s",
                            tint = StudioTextSecondary
                        )
                    }

                    IconButton(
                        onClick = {
                            if (renderedPlayer.isPlaying) renderedPlayer.pause() else renderedPlayer.play()
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("modal_play_pause")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(StudioEmerald.copy(alpha = 0.25f))
                                .border(1.dp, StudioEmerald.copy(alpha = 0.6f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = stringResource(R.string.cd_play_pause),
                                tint = StudioEmerald
                            )
                        }
                    }

                    IconButton(
                        onClick = { onSeekRelative(10_000L) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("modal_seek_forward_10")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Forward10,
                            contentDescription = "Forward 10s",
                            tint = StudioTextSecondary
                        )
                    }

                    IconButton(
                        onClick = onToggleMute,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("modal_mute_toggle")
                    ) {
                        Icon(
                            imageVector = if (state.isRenderedMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (state.isRenderedMuted) "Unmute" else "Mute",
                            tint = if (state.isRenderedMuted) StudioTextMuted else StudioCyanLight
                        )
                    }
                }

                GradientPrimaryButton(
                    text = "Save to Movies / Photos",
                    onClick = onSaveToMovies,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("modal_save_movies_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onShareMp4,
                        border = BorderStroke(1.dp, StudioCyanLight.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("modal_share_mp4_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = null,
                            tint = StudioCyanLight,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share MP4", style = MaterialTheme.typography.labelMedium, color = StudioCyanLight)
                    }

                    OutlinedButton(
                        onClick = onExportSrt,
                        border = BorderStroke(1.dp, StudioBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("modal_export_srt_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Subtitles,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export .SRT", style = MaterialTheme.typography.labelMedium, color = Color.White)
                    }
                }

                OutlinedButton(
                    onClick = onDoneReturnHome,
                    border = BorderStroke(1.dp, StudioPurple.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("modal_done_home_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Home,
                        contentDescription = null,
                        tint = Color(0xFFE9D5FF),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Done • Return to Home", style = MaterialTheme.typography.labelMedium, color = Color(0xFFE9D5FF))
                }
            }
        }
    }
}

@Composable
fun PartVideoSpeedDialog(
    part: ScenePart,
    autoSyncEnabled: Boolean,
    isBusy: Boolean,
    onSaveSpeedOnly: (Float?) -> Unit,
    onApplyAndRedub: (Float?) -> Unit,
    onDismiss: () -> Unit
) {
    var isManualMode by remember(part.id, part.manualVideoSpeed) {
        mutableStateOf(part.manualVideoSpeed != null)
    }
    var manualSliderSpeed by remember(part.id, part.manualVideoSpeed, part.appliedVideoSpeed) {
        val initial = part.manualVideoSpeed ?: part.appliedVideoSpeed
        mutableFloatStateOf(initial.coerceIn(MIN_VIDEO_SPEED, MAX_VIDEO_SPEED))
    }

    val previewSpeed = if (isManualMode) {
        manualSliderSpeed
    } else if (autoSyncEnabled && part.narrationDurationMs >= 800L) {
        ((part.durationSec * 1000f) / (part.narrationDurationMs + 180f)).coerceIn(MIN_VIDEO_SPEED, MAX_VIDEO_SPEED)
    } else if (autoSyncEnabled) {
        part.appliedVideoSpeed.coerceIn(MIN_VIDEO_SPEED, MAX_VIDEO_SPEED)
    } else {
        1.0f
    }
    val projectedClipSec = (part.durationSec.toFloat() / previewSpeed.coerceAtLeast(MIN_VIDEO_SPEED))

    Dialog(onDismissRequest = onDismiss) {
        StudioCard(
            borderColor = if (isManualMode) StudioGold.copy(alpha = 0.45f) else StudioCyanLight.copy(alpha = 0.35f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Speed,
                            contentDescription = null,
                            tint = if (isManualMode) StudioGold else StudioCyanLight,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = "Part #${part.id} Video Speed Sync",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White
                            )
                            Text(
                                text = "${part.startFormatted} - ${part.endFormatted} (${part.durationSec}s source)",
                                fontSize = 11.sp,
                                color = StudioTextSecondary
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cd_close_modal),
                            tint = StudioTextSecondary
                        )
                    }
                }

                // Mode Switcher: Auto (Match Voice) vs Manual (0.65x - 1.60x)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = { isManualMode = false },
                        shape = RoundedCornerShape(12.dp),
                        color = if (!isManualMode) StudioCyan.copy(alpha = 0.22f) else StudioBgDeep,
                        border = BorderStroke(
                            1.dp,
                            if (!isManualMode) StudioCyanLight else StudioBorder
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("speed_mode_auto_chip")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Text(
                                text = "Auto (Match Voice)",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (!isManualMode) StudioCyanLight else StudioTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        onClick = { isManualMode = true },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isManualMode) StudioGold.copy(alpha = 0.20f) else StudioBgDeep,
                        border = BorderStroke(
                            1.dp,
                            if (isManualMode) StudioGold else StudioBorder
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("speed_mode_manual_chip")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Text(
                                text = "Manual Override",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isManualMode) StudioGold else StudioTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (isManualMode) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Target Video Speed", style = MaterialTheme.typography.bodySmall, color = Color.White)
                            Text(
                                text = "${"%.2f".format(manualSliderSpeed)}x",
                                style = MaterialTheme.typography.labelLarge,
                                color = StudioGold
                            )
                        }
                        Slider(
                            value = manualSliderSpeed,
                            onValueChange = { raw ->
                                manualSliderSpeed = ((raw * 20f).roundToInt() / 20f).coerceIn(MIN_VIDEO_SPEED, MAX_VIDEO_SPEED)
                            },
                            valueRange = MIN_VIDEO_SPEED..MAX_VIDEO_SPEED,
                            colors = SliderDefaults.colors(
                                thumbColor = StudioGold,
                                activeTrackColor = StudioGold,
                                inactiveTrackColor = Color(0xFF1E293B)
                            ),
                            modifier = Modifier.testTag("part_speed_slider")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(0.75f, 0.85f, 1.00f, 1.25f, 1.50f).forEach { preset ->
                                val selected = kotlin.math.abs(manualSliderSpeed - preset) < 0.03f
                                Surface(
                                    onClick = { manualSliderSpeed = preset },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) StudioGold.copy(alpha = 0.22f) else StudioBgDeep,
                                    border = BorderStroke(1.dp, if (selected) StudioGold else StudioBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "${"%.2f".format(preset)}x",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) StudioGold else StudioTextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Surface(
                        color = StudioBgDeep,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StudioCyanLight.copy(alpha = 0.28f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (autoSyncEnabled) {
                                "Automatically measures Part #${part.id}'s Burmese narration duration and fits video speed cleanly between 0.65x and 1.60x with pitch-safe BGM."
                            } else {
                                "Global Auto-Sync is OFF — part renders at 1.00x unless Manual Override is chosen."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Surface(
                    color = StudioBgDeep,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Synced Video Duration", fontSize = 11.sp, color = StudioTextSecondary)
                            Text(
                                text = "${part.durationSec}s → ${"%.1f".format(projectedClipSec)}s (${"%.2f".format(previewSpeed)}x)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isManualMode) StudioGold else StudioCyanLight
                            )
                        }
                        if (part.narrationDurationMs > 0L) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Measured Burmese Speech", fontSize = 11.sp, color = StudioTextSecondary)
                                Text(
                                    text = "${"%.1f".format(part.narrationDurationMs / 1000f)}s",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = StudioEmerald
                                )
                            }
                        }
                    }
                }

                val selectedOverride = if (isManualMode) manualSliderSpeed else null
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onSaveSpeedOnly(selectedOverride)
                            onDismiss()
                        },
                        enabled = !isBusy,
                        border = BorderStroke(1.dp, StudioBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(0.9f)
                            .heightIn(min = 48.dp)
                            .testTag("speed_save_only_button")
                    ) {
                        Text(
                            text = "Save Only",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    GradientPrimaryButton(
                        text = "Apply & Re-dub",
                        onClick = {
                            onApplyAndRedub(selectedOverride)
                            onDismiss()
                        },
                        locked = isBusy,
                        modifier = Modifier
                            .weight(1.3f)
                            .testTag("speed_apply_redub_button")
                    )
                }
            }
        }
    }
}
