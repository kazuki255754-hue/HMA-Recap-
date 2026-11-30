package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.model.AudioTranslateUiState
import com.example.model.LocalizedLabels
import com.example.model.ScenePart
import com.example.model.SourceAudioLanguage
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

@Composable
fun StudioStep3Screen(
    state: StudioUiState,
    labels: LocalizedLabels,
    onBackToStep2: () -> Unit,
    onGoToStep1: () -> Unit,
    onSelectSourceLanguage: (SourceAudioLanguage) -> Unit,
    onSelectParallelWorkers: (Int) -> Unit,
    onExtractAndTranslate: () -> Unit,
    onCancelJob: () -> Unit,
    onCopyAll: () -> Unit,
    onOpenPasteAll: () -> Unit,
    onCopySinglePart: (ScenePart) -> Unit,
    onPlayOriginalAudio: (ScenePart) -> Unit,
    onRetranscribeSinglePart: (ScenePart) -> Unit,
    onEditPart: (ScenePart) -> Unit,
    onNextStep4: () -> Unit
) {
    val isProcessing = state.audioTranslateState is AudioTranslateUiState.Processing
    val hasVideo = state.selectedVideoUri != null
    val hasAnyScripts = state.scenes.any { it.originalText.isNotBlank() || it.burmeseText.isNotBlank() }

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
                        text = labels.step3Heading,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        color = StudioCyan.copy(alpha = 0.16f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, StudioCyanLight.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = "${state.scenes.size} Parts",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = StudioCyanLight,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = labels.step3Desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = onBackToStep2,
                border = BorderStroke(1.dp, StudioBorder),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.heightIn(min = 48.dp)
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

        if (!hasVideo) {
            NoVideoGuardCard(onGoToStep1 = onGoToStep1)
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Source Audio Language selector + Parallel Workers speed selector (like reference video)
        Surface(
            color = StudioBgDeep,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, StudioBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Source Audio Language",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = StudioTextSecondary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SourceAudioLanguage.entries.forEach { lang ->
                        val active = state.sourceAudioLanguage == lang
                        Surface(
                            onClick = { onSelectSourceLanguage(lang) },
                            shape = CircleShape,
                            color = if (active) StudioPurple.copy(alpha = 0.28f) else Color(0xFF1E293B),
                            border = BorderStroke(1.dp, if (active) StudioPurple else StudioBorder),
                            modifier = Modifier
                                .heightIn(min = 38.dp)
                                .testTag("source_lang_${lang.code}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = lang.label,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) Color.White else StudioTextSecondary
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        1 to "1 Worker",
                        3 to "3 Workers • 3x",
                        5 to "5 Workers • Fast"
                    ).forEach { (workers, label) ->
                        val active = state.parallelWorkers == workers
                        Surface(
                            onClick = { onSelectParallelWorkers(workers) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) StudioCyan.copy(alpha = 0.22f) else Color(0xFF1E293B),
                            border = BorderStroke(1.dp, if (active) StudioCyanLight else StudioBorder),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 42.dp)
                                .testTag("worker_count_$workers")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) StudioCyanLight else StudioTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Primary Start / Re-Transcribe / Stop Button
        Surface(
            onClick = {
                if (isProcessing) {
                    onCancelJob()
                } else if (hasVideo) {
                    onExtractAndTranslate()
                }
            },
            enabled = hasVideo || isProcessing,
            shape = RoundedCornerShape(14.dp),
            color = Color.Transparent,
            border = BorderStroke(
                1.dp,
                when {
                    isProcessing -> StudioRose.copy(alpha = 0.65f)
                    hasVideo -> StudioCyanLight.copy(alpha = 0.55f)
                    else -> StudioBorder
                }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    if (isProcessing) {
                        Brush.horizontalGradient(listOf(StudioRose.copy(alpha = 0.30f), StudioPurple.copy(alpha = 0.24f)))
                    } else {
                        Brush.horizontalGradient(listOf(StudioCyan.copy(alpha = 0.28f), StudioPurple.copy(alpha = 0.28f)))
                    }
                )
                .testTag("extract_audio_translate_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isProcessing) StudioRose.copy(alpha = 0.28f) else StudioCyan.copy(alpha = 0.28f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (isProcessing) {
                        Icon(
                            imageVector = Icons.Filled.Stop,
                            contentDescription = "Stop",
                            tint = Color(0xFFFDA4AF),
                            modifier = Modifier.size(20.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Translate,
                            contentDescription = null,
                            tint = StudioCyanLight,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val runningState = state.audioTranslateState as? AudioTranslateUiState.Processing
                    Text(
                        text = when {
                            runningState != null -> "Transcribing (${runningState.progressPercent}%) • Tap to Stop"
                            hasAnyScripts -> "Re-Transcribe & Translate All (${state.parallelWorkers} Workers)"
                            else -> "${labels.btnExtractTranslate} (${state.parallelWorkers} Workers)"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (runningState != null) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = runningState.statusText,
                            fontSize = 11.sp,
                            color = Color(0xFFFDA4AF),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Copy All (+AI Rules) & Paste All (Auto Split) Workflow Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                onClick = onCopyAll,
                shape = RoundedCornerShape(10.dp),
                color = if (state.copyPromptSynced) StudioEmerald.copy(alpha = 0.20f) else StudioCyan.copy(alpha = 0.18f),
                border = BorderStroke(
                    1.dp,
                    if (state.copyPromptSynced) StudioEmerald.copy(alpha = 0.55f) else StudioCyanLight.copy(alpha = 0.4f)
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("copy_all_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (state.copyPromptSynced) Icons.Filled.CheckCircle else Icons.Filled.ContentCopy,
                        contentDescription = null,
                        tint = if (state.copyPromptSynced) StudioEmerald else StudioCyanLight,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (state.copyPromptSynced) "Prompt Copied" else labels.btnCopyAll,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (state.copyPromptSynced) StudioEmerald else Color(0xFFBAE6FD),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                onClick = onOpenPasteAll,
                shape = RoundedCornerShape(10.dp),
                color = if (state.pasteTranslationSynced) StudioEmerald.copy(alpha = 0.20f) else StudioPurple.copy(alpha = 0.18f),
                border = BorderStroke(
                    1.dp,
                    if (state.pasteTranslationSynced) StudioEmerald.copy(alpha = 0.55f) else StudioPurple.copy(alpha = 0.4f)
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("paste_all_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (state.pasteTranslationSynced) Icons.Filled.CheckCircle else Icons.Filled.ContentPaste,
                        contentDescription = null,
                        tint = if (state.pasteTranslationSynced) StudioEmerald else Color(0xFFD8B4FE),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (state.pasteTranslationSynced) "Translations Synced" else labels.btnPasteAll,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (state.pasteTranslationSynced) StudioEmerald else Color(0xFFE9D5FF),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Progress / Status Banner
        when (val status = state.audioTranslateState) {
            is AudioTranslateUiState.Processing -> {
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { (status.progressPercent / 100f).coerceIn(0f, 1f) },
                    color = StudioCyanLight,
                    trackColor = Color(0xFF1E293B),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                )
            }

            is AudioTranslateUiState.Completed -> {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = StudioBgDeep,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioEmerald.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Matched & Ready (${status.partsCount} Parts)",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioEmerald
                        )
                        Text(
                            text = "${status.extractedCount} WAV Clips",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = StudioCyanLight
                        )
                    }
                }
            }

            is AudioTranslateUiState.Error -> {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = StudioRose.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StudioRose.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = status.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFECDD3),
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            AudioTranslateUiState.Idle -> Unit
        }

        // 2-Column Compact Part Cards Grid (with Copy, Orig Audio Play, Re-Transcribe, & Edit -> Modal)
        if (state.scenes.isNotEmpty()) {
            val pageSize = 12
            var currentPage by remember(state.selectedVideoUri, state.scenes.size) { mutableIntStateOf(0) }
            val totalPages = ((state.scenes.size + pageSize - 1) / pageSize).coerceAtLeast(1)
            val safePage = currentPage.coerceIn(0, totalPages - 1)
            val startIdx = safePage * pageSize
            val visibleParts = state.scenes.subList(startIdx, (startIdx + pageSize).coerceAtMost(state.scenes.size))

            Spacer(modifier = Modifier.height(12.dp))
            PartsPaginationBar(
                totalCount = state.scenes.size,
                currentPage = safePage,
                pageSize = pageSize,
                onPageChange = { currentPage = it }
            )
            if (state.scenes.size > pageSize) {
                Spacer(modifier = Modifier.height(10.dp))
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                visibleParts.chunked(2).forEach { rowParts ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowParts.forEach { part ->
                            val hasAudio = !part.extractedAudioPath.isNullOrBlank()
                            val hasBurmese = part.burmeseText.isNotBlank()
                            val isRetranscribing = state.retranscribingPartId == part.id
                            val displayScript = part.burmeseText.ifBlank { part.originalText }

                            Surface(
                                color = StudioBgDeep,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (hasBurmese) StudioEmerald.copy(alpha = 0.42f) else StudioBorder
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
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(
                                                text = "Part #${part.id}",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = Color.White,
                                                maxLines = 1
                                            )
                                            Surface(
                                                color = if (hasAudio) StudioEmerald.copy(alpha = 0.16f) else StudioPurple.copy(alpha = 0.16f),
                                                shape = CircleShape
                                            ) {
                                                Text(
                                                    text = "${part.durationSec}s",
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (hasAudio) StudioEmerald else Color(0xFFE9D5FF),
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = { onCopySinglePart(part) },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("copy_part_${part.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ContentCopy,
                                                contentDescription = "Copy Part #${part.id}",
                                                tint = StudioTextSecondary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }

                                    Text(
                                        text = "${part.startFormatted} - ${part.endFormatted}",
                                        fontSize = 10.sp,
                                        color = StudioCyanLight
                                    )

                                    Surface(
                                        onClick = { onEditPart(part) },
                                        color = Color(0xFF0B1220),
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, StudioBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 64.dp)
                                            .testTag("edit_part_script_${part.id}")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            if (part.originalText.isNotBlank() && hasBurmese) {
                                                Text(
                                                    text = part.originalText,
                                                    fontSize = 10.sp,
                                                    color = StudioTextMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = displayScript.ifBlank { "(Ready • Tap Start or Edit)" },
                                                fontSize = 11.sp,
                                                color = if (hasBurmese) Color.White else if (part.originalText.isNotBlank()) Color(0xFFCBD5E1) else StudioTextMuted,
                                                maxLines = 3,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(
                                                onClick = { if (hasAudio) onPlayOriginalAudio(part) },
                                                enabled = hasAudio,
                                                shape = CircleShape,
                                                color = Color(0xFF1E293B),
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (hasAudio) StudioEmerald.copy(alpha = 0.45f) else StudioBorder
                                                ),
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("play_orig_audio_${part.id}")
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = if (hasAudio) Icons.Filled.GraphicEq else Icons.Filled.PlayArrow,
                                                        contentDescription = "Original Audio",
                                                        tint = if (hasAudio) StudioEmerald else StudioTextMuted,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }

                                            Surface(
                                                onClick = { if (hasVideo && !isRetranscribing) onRetranscribeSinglePart(part) },
                                                enabled = hasVideo && !isRetranscribing,
                                                shape = CircleShape,
                                                color = Color(0xFF1E293B),
                                                border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.35f)),
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("retranscribe_part_${part.id}")
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    if (isRetranscribing) {
                                                        CircularProgressIndicator(
                                                            color = StudioCyanLight,
                                                            strokeWidth = 2.dp,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    } else {
                                                        Icon(
                                                            imageVector = Icons.Filled.Refresh,
                                                            contentDescription = "Re-transcribe Part",
                                                            tint = StudioCyanLight,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        Surface(
                                            onClick = { onEditPart(part) },
                                            shape = RoundedCornerShape(8.dp),
                                            color = StudioCyan.copy(alpha = 0.14f),
                                            border = BorderStroke(1.dp, StudioCyanLight.copy(alpha = 0.35f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("edit_part_button_${part.id}")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Edit,
                                                    contentDescription = "Edit Part #${part.id}",
                                                    tint = StudioCyanLight,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    text = "Edit Script",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = StudioCyanLight,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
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

        GradientPrimaryButton(
            text = labels.ctaNextStep4,
            onClick = onNextStep4,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("step3_next_step4_button"),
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
