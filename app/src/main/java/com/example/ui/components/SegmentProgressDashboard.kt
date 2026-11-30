package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MovieSegmentEntity
import com.example.data.local.SegmentDashboardSummary
import com.example.data.local.SegmentProcessingStatus
import com.example.model.formatDurationMmSs
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanLight
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioPurple
import com.example.ui.theme.StudioRose
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@Composable
fun SegmentProgressDashboardCard(
    segments: List<MovieSegmentEntity>,
    summary: SegmentDashboardSummary,
    hasSelectedVideo: Boolean,
    onNavigateToStep: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!hasSelectedVideo && segments.isEmpty()) return

    var isExpanded by remember { mutableStateOf(false) }
    var selectedFilter by remember { mutableStateOf<SegmentProcessingStatus?>(null) }

    val filteredSegments = remember(segments, selectedFilter) {
        if (selectedFilter == null) segments else segments.filter { it.status == selectedFilter }
    }

    StudioCard(
        borderColor = if (summary.activeCount > 0) {
            StudioCyanLight.copy(alpha = 0.45f)
        } else if (summary.totalCount > 0 && summary.completedCount == summary.totalCount) {
            StudioEmerald.copy(alpha = 0.45f)
        } else {
            StudioBorder
        },
        modifier = modifier.testTag("segment_progress_dashboard")
    ) {
        Surface(
            onClick = { isExpanded = !isExpanded },
            color = Color.Transparent,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("segment_dashboard_toggle")
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            StudioCyan.copy(alpha = 0.25f),
                                            StudioPurple.copy(alpha = 0.25f)
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Dashboard,
                                contentDescription = "Segment Progress Dashboard",
                                tint = StudioCyanLight,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Segment Progress Dashboard",
                                style = MaterialTheme.typography.labelLarge,
                                color = StudioTextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${summary.completedCount}/${summary.totalCount} completed • ${summary.overallProgressPercent}% overall",
                                fontSize = 11.sp,
                                color = StudioTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = if (summary.completedCount == summary.totalCount && summary.totalCount > 0) {
                                StudioEmerald.copy(alpha = 0.18f)
                            } else {
                                StudioCyan.copy(alpha = 0.18f)
                            },
                            shape = CircleShape,
                            border = BorderStroke(
                                1.dp,
                                if (summary.completedCount == summary.totalCount && summary.totalCount > 0) {
                                    StudioEmerald.copy(alpha = 0.45f)
                                } else {
                                    StudioCyanLight.copy(alpha = 0.4f)
                                }
                            )
                        ) {
                            Text(
                                text = "${summary.overallProgressPercent}%",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (summary.completedCount == summary.totalCount && summary.totalCount > 0) {
                                    StudioEmerald
                                } else {
                                    StudioCyanLight
                                },
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                        Icon(
                            imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (isExpanded) "Collapse Dashboard" else "Expand Dashboard",
                            tint = StudioTextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                LinearProgressIndicator(
                    progress = { (summary.overallProgressPercent / 100f).coerceIn(0f, 1f) },
                    color = if (summary.completedCount == summary.totalCount && summary.totalCount > 0) {
                        StudioEmerald
                    } else {
                        StudioCyanLight
                    },
                    trackColor = StudioBgDeep,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusMetricPill(
                        label = "Pending",
                        count = summary.pendingCount,
                        accent = StudioTextSecondary
                    )
                    StatusMetricPill(
                        label = "Extracting",
                        count = summary.extractingAudioCount,
                        accent = StudioGold
                    )
                    StatusMetricPill(
                        label = "Translating",
                        count = summary.translatingCount,
                        accent = StudioPurple
                    )
                    StatusMetricPill(
                        label = "Dubbing",
                        count = summary.dubbingCount,
                        accent = StudioCyanLight
                    )
                    StatusMetricPill(
                        label = "Done",
                        count = summary.completedCount,
                        accent = StudioEmerald
                    )
                    if (summary.failedCount > 0) {
                        StatusMetricPill(
                            label = "Failed",
                            count = summary.failedCount,
                            accent = StudioRose
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn() + expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                modifier = Modifier.padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChipButton(
                        label = "All (${segments.size})",
                        selected = selectedFilter == null,
                        accent = StudioCyanLight,
                        onClick = { selectedFilter = null },
                        tag = "dashboard_filter_all"
                    )
                    SegmentProcessingStatus.entries.forEach { status ->
                        val count = when (status) {
                            SegmentProcessingStatus.PENDING -> summary.pendingCount
                            SegmentProcessingStatus.EXTRACTING_AUDIO -> summary.extractingAudioCount
                            SegmentProcessingStatus.TRANSLATING -> summary.translatingCount
                            SegmentProcessingStatus.DUBBING -> summary.dubbingCount
                            SegmentProcessingStatus.COMPLETED -> summary.completedCount
                            SegmentProcessingStatus.FAILED -> summary.failedCount
                        }
                        if (status != SegmentProcessingStatus.FAILED || count > 0) {
                            FilterChipButton(
                                label = "${status.label} ($count)",
                                selected = selectedFilter == status,
                                accent = statusAccentColor(status),
                                onClick = {
                                    selectedFilter = if (selectedFilter == status) null else status
                                },
                                tag = "dashboard_filter_${status.name.lowercase()}"
                            )
                        }
                    }
                }

                if (filteredSegments.isEmpty()) {
                    Surface(
                        color = StudioBgDeep,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StudioBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.HourglassEmpty,
                                contentDescription = null,
                                tint = StudioTextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "No movie segments match this filter yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        filteredSegments.forEach { seg ->
                            SegmentDashboardRow(
                                segment = seg,
                                onClick = {
                                    val targetStep = when (seg.status) {
                                        SegmentProcessingStatus.PENDING -> 2
                                        SegmentProcessingStatus.EXTRACTING_AUDIO,
                                        SegmentProcessingStatus.TRANSLATING -> 3
                                        SegmentProcessingStatus.DUBBING,
                                        SegmentProcessingStatus.COMPLETED -> 4
                                        SegmentProcessingStatus.FAILED -> 3
                                    }
                                    onNavigateToStep(targetStep)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusMetricPill(
    label: String,
    count: Int,
    accent: Color
) {
    Surface(
        color = StudioBgDeep,
        shape = CircleShape,
        border = BorderStroke(1.dp, accent.copy(alpha = if (count > 0) 0.45f else 0.18f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (count > 0) accent else StudioTextMuted)
            )
            Text(
                text = "$label: $count",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (count > 0) StudioTextPrimary else StudioTextMuted
            )
        }
    }
}

@Composable
private fun FilterChipButton(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    tag: String
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) accent.copy(alpha = 0.22f) else StudioBgDeep,
        border = BorderStroke(1.dp, if (selected) accent else StudioBorder),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(tag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) accent else StudioTextSecondary
            )
        }
    }
}

@Composable
private fun SegmentDashboardRow(
    segment: MovieSegmentEntity,
    onClick: () -> Unit
) {
    val accent = statusAccentColor(segment.status)
    val icon = statusIcon(segment.status)
    val showProgress = segment.status == SegmentProcessingStatus.EXTRACTING_AUDIO ||
        segment.status == SegmentProcessingStatus.TRANSLATING ||
        segment.status == SegmentProcessingStatus.DUBBING

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = StudioBgDeep,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.30f)),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("dashboard_segment_${segment.partNumber}")
    ) {
        Column(
            modifier = Modifier
                .background(StudioCardElevated.copy(alpha = 0.35f))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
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
                        imageVector = icon,
                        contentDescription = segment.status.label,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Part #${segment.partNumber}",
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioTextPrimary
                    )
                    Text(
                        text = "${formatDurationMmSs(segment.startSec)}-${formatDurationMmSs(segment.endSec)}",
                        fontSize = 10.sp,
                        color = StudioTextSecondary
                    )
                }

                Surface(
                    color = accent.copy(alpha = 0.16f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.40f))
                ) {
                    Text(
                        text = if (showProgress && segment.progressPercent in 1..99) {
                            "${segment.status.label} ${segment.progressPercent}%"
                        } else {
                            segment.status.label
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            if (segment.stageMessage.isNotBlank()) {
                Text(
                    text = segment.stageMessage,
                    fontSize = 10.sp,
                    color = StudioTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (showProgress) {
                LinearProgressIndicator(
                    progress = { (segment.progressPercent / 100f).coerceIn(0.05f, 1f) },
                    color = accent,
                    trackColor = StudioCard,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                )
            }
        }
    }
}

private fun statusAccentColor(status: SegmentProcessingStatus): Color = when (status) {
    SegmentProcessingStatus.PENDING -> StudioTextSecondary
    SegmentProcessingStatus.EXTRACTING_AUDIO -> StudioGold
    SegmentProcessingStatus.TRANSLATING -> StudioPurple
    SegmentProcessingStatus.DUBBING -> StudioCyanLight
    SegmentProcessingStatus.COMPLETED -> StudioEmerald
    SegmentProcessingStatus.FAILED -> StudioRose
}

private fun statusIcon(status: SegmentProcessingStatus): ImageVector = when (status) {
    SegmentProcessingStatus.PENDING -> Icons.Filled.HourglassEmpty
    SegmentProcessingStatus.EXTRACTING_AUDIO -> Icons.Filled.AudioFile
    SegmentProcessingStatus.TRANSLATING -> Icons.Filled.Translate
    SegmentProcessingStatus.DUBBING -> Icons.Filled.RecordVoiceOver
    SegmentProcessingStatus.COMPLETED -> Icons.Filled.CheckCircle
    SegmentProcessingStatus.FAILED -> Icons.Filled.ErrorOutline
}
