package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.BlurMaskConfig
import com.example.model.BlurMaskStyle
import com.example.model.LocalizedLabels
import com.example.model.SourceAudioLanguage
import com.example.ui.theme.StudioBg
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanLight
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioIndigo
import com.example.ui.theme.StudioPurple
import com.example.ui.theme.StudioTextSecondary

@Composable
fun HmaLogoEmblem(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(StudioCyanLight, StudioIndigo, StudioPurple)
                )
            )
            .padding(2.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(StudioBgDeep)
        ) {
            val w = size.width
            val h = size.height
            val cx = w / 2f

            // Inner cyan ring
            drawCircle(
                color = StudioCyanLight.copy(alpha = 0.45f),
                radius = w * 0.44f,
                style = Stroke(width = 1.5f)
            )

            // Film strip arc
            val arcPath = Path().apply {
                moveTo(w * 0.14f, h * 0.64f)
                quadraticTo(cx, h * 0.52f, w * 0.86f, h * 0.62f)
            }
            drawPath(
                path = arcPath,
                color = Color(0xFF1D4ED8).copy(alpha = 0.75f),
                style = Stroke(width = w * 0.08f, cap = StrokeCap.Round)
            )

            // White audio waveform
            val wavePath = Path().apply {
                moveTo(w * 0.22f, h * 0.40f)
                lineTo(w * 0.31f, h * 0.40f)
                lineTo(w * 0.37f, h * 0.24f)
                lineTo(w * 0.45f, h * 0.50f)
                lineTo(w * 0.53f, h * 0.27f)
                lineTo(w * 0.60f, h * 0.45f)
                lineTo(w * 0.67f, h * 0.29f)
                lineTo(w * 0.73f, h * 0.40f)
                lineTo(w * 0.80f, h * 0.40f)
            }
            drawPath(
                path = wavePath,
                color = Color.White,
                style = Stroke(
                    width = w * 0.055f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            // Gold accent bar representing "RECAP" badge
            drawRoundRect(
                color = StudioGold,
                topLeft = Offset(w * 0.28f, h * 0.72f),
                size = Size(w * 0.44f, h * 0.11f),
                cornerRadius = CornerRadius(6f, 6f)
            )
        }
    }
}

@Composable
fun StudioTopBar(
    labels: LocalizedLabels,
    onLogoClick: () -> Unit,
    onToggleLanguage: () -> Unit
) {
    Surface(
        color = StudioBg.copy(alpha = 0.95f),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onLogoClick)
                        .padding(vertical = 2.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HmaLogoEmblem()
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.ExtraBold)) {
                                        append("HMA ")
                                    }
                                    withStyle(SpanStyle(color = StudioCyanLight, fontWeight = FontWeight.ExtraBold)) {
                                        append("Movie ")
                                    }
                                    withStyle(SpanStyle(color = StudioPurple, fontWeight = FontWeight.ExtraBold)) {
                                        append("Recap")
                                    }
                                },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                color = StudioCyan.copy(alpha = 0.16f),
                                shape = CircleShape,
                                border = BorderStroke(1.dp, StudioCyanLight.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = "AI STUDIO",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioCyanLight,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = labels.appTagline,
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    onClick = onToggleLanguage,
                    shape = RoundedCornerShape(12.dp),
                    color = StudioCard,
                    border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("language_toggle_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Translate,
                            contentDescription = stringResource(R.string.cd_language_toggle),
                            tint = StudioCyanLight,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = labels.langToggleLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioCyanLight
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFF1E293B))
            )
        }
    }
}

@Composable
fun StudioCard(
    modifier: Modifier = Modifier,
    borderColor: Color = StudioCyanLight.copy(alpha = 0.16f),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = StudioCard,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        colors = listOf(StudioCard, Color(0xFF101829))
                    )
                )
                .padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun GradientPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    locked: Boolean = false,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null
) {
    val gradientBrush = Brush.linearGradient(
        colors = listOf(StudioCyan, StudioIndigo, StudioPurple)
    )
    val useActiveVisual = enabled && !locked
    Button(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            contentColor = if (locked) StudioTextSecondary else Color.White,
            disabledContentColor = Color.White.copy(alpha = 0.6f)
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                brush = if (useActiveVisual) gradientBrush else Brush.linearGradient(
                    listOf(Color(0xFF1E293B), Color(0xFF1E293B))
                )
            )
            .then(
                if (locked) Modifier.border(1.dp, Color(0xFF334155), RoundedCornerShape(16.dp)) else Modifier
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (leadingIcon != null) {
                leadingIcon()
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = if (locked) StudioTextSecondary else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (trailingIcon != null) {
                Spacer(modifier = Modifier.width(8.dp))
                trailingIcon()
            }
        }
    }
}

@Composable
fun StudioStepBackButton(
    label: String,
    isBusy: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentColor = if (isBusy) StudioTextSecondary else Color.White
    val borderColor = if (isBusy) Color(0xFF334155) else StudioBorder
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, borderColor),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = if (isBusy) Icons.Filled.Lock else Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = contentColor)
    }
}

@Composable
fun StudioStepperBar(
    currentStep: Int,
    maxUnlockedStep: Int = 5,
    isBusy: Boolean = false,
    labels: LocalizedLabels,
    onStepSelected: (Int) -> Unit
) {
    val steps = listOf(
        1 to labels.step1Short,
        2 to labels.step2Short,
        3 to labels.step3Short,
        4 to labels.step4Short,
        5 to labels.step5Short
    )
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = StudioCard,
        border = BorderStroke(1.dp, Color(0xFF1E293B)),
        shadowElevation = 4.dp,
        modifier = Modifier
            .widthIn(max = 760.dp)
            .fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            steps.forEachIndexed { idx, (stepNum, shortLabel) ->
                val isLocked = stepNum > maxUnlockedStep
                val isCurrent = currentStep == stepNum
                val isBlockedByBusy = isBusy && !isCurrent
                val isActiveOrDone = !isLocked && (currentStep >= stepNum || stepNum <= maxUnlockedStep)
                StepperNode(
                    stepNumber = stepNum,
                    label = shortLabel,
                    isActiveOrDone = isActiveOrDone,
                    isCurrent = isCurrent,
                    isLocked = isLocked,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("stepper_$stepNum"),
                    isDimmed = isBlockedByBusy,
                    onClick = { onStepSelected(stepNum) }
                )
                if (idx < steps.lastIndex) {
                    val connectorUnlocked = stepNum < maxUnlockedStep
                    val connectorColor = when {
                        !connectorUnlocked -> Color(0xFF334155)
                        isBusy -> Color(0xFF334155)
                        currentStep > stepNum && stepNum >= 3 -> StudioPurple
                        currentStep > stepNum -> StudioCyanLight
                        else -> StudioCyan.copy(alpha = 0.45f)
                    }
                    Box(
                        modifier = Modifier
                            .width(12.dp)
                            .height(2.dp)
                            .background(connectorColor, CircleShape)
                    )
                }
            }
        }
    }
}

@Composable
private fun StepperNode(
    stepNumber: Int,
    label: String,
    isActiveOrDone: Boolean,
    isCurrent: Boolean,
    isLocked: Boolean,
    modifier: Modifier = Modifier,
    isDimmed: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(if (isCurrent) 26.dp else 22.dp)
                .clip(CircleShape)
                .background(
                    when {
                        isLocked -> Brush.linearGradient(listOf(Color(0xFF1E293B), Color(0xFF1E293B)))
                        isDimmed -> Brush.linearGradient(listOf(Color(0xFF1E293B), Color(0xFF1E293B)))
                        isActiveOrDone -> Brush.linearGradient(listOf(StudioCyanLight, StudioPurple))
                        else -> Brush.linearGradient(listOf(StudioCardElevated, StudioCardElevated))
                    }
                )
                .then(
                    when {
                        isCurrent -> Modifier.border(1.5.dp, Color.White.copy(alpha = 0.75f), CircleShape)
                        isLocked || isDimmed -> Modifier.border(1.dp, Color(0xFF334155), CircleShape)
                        else -> Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            if (isLocked) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = "Step $stepNumber Locked",
                    tint = Color(0xFF64748B),
                    modifier = Modifier.size(12.dp)
                )
            } else {
                Text(
                    text = stepNumber.toString(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = when {
                        isDimmed -> StudioTextSecondary
                        isActiveOrDone -> StudioBgDeep
                        else -> StudioTextSecondary
                    }
                )
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
            color = when {
                isLocked -> Color(0xFF64748B)
                isCurrent -> Color.White
                isDimmed -> Color(0xFF64748B)
                isActiveOrDone -> StudioCyanLight
                else -> StudioTextSecondary
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun BoxScope.BlurShieldOverlayBox(
    blurConfig: BlurMaskConfig,
    badgeLabel: String = "Blur Shield"
) {
    if (!blurConfig.enabled) return
    val widthFrac = blurConfig.normalizedWidth()
    val heightFrac = blurConfig.normalizedHeight()
    val centerYFrac = blurConfig.normalizedCenterY()
    val alpha = (0.45f + ((blurConfig.strengthPercent + 50) / 100f) * 0.45f).coerceIn(0.35f, 0.90f)
    val shape = if (blurConfig.style == BlurMaskStyle.FILM_STRIP) RoundedCornerShape(0.dp) else RoundedCornerShape(10.dp)

    // Position the blur shield vertically around centerYFrac
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val topSpaceWeight = (centerYFrac - heightFrac / 2f).coerceIn(0.01f, 0.90f)
        val bottomSpaceWeight = (1f - centerYFrac - heightFrac / 2f).coerceIn(0.01f, 0.90f)

        Spacer(modifier = Modifier.weight(topSpaceWeight))
        Box(
            modifier = Modifier
                .fillMaxWidth(widthFrac)
                .weight(heightFrac.coerceAtLeast(0.08f))
                .clip(shape)
                .background(StudioBg.copy(alpha = alpha))
                .border(1.dp, StudioCyanLight.copy(alpha = 0.65f), shape),
            contentAlignment = Alignment.Center
        ) {
            if (blurConfig.style == BlurMaskStyle.FILM_STRIP) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val holeW = 14f
                    val holeH = 6f
                    var x = 10f
                    while (x + holeW < size.width) {
                        drawRect(
                            color = Color.White.copy(alpha = 0.28f),
                            topLeft = Offset(x, 6f),
                            size = Size(holeW, holeH)
                        )
                        drawRect(
                            color = Color.White.copy(alpha = 0.28f),
                            topLeft = Offset(x, size.height - 12f),
                            size = Size(holeW, holeH)
                        )
                        x += 28f
                    }
                }
            }
            Surface(
                color = StudioBgDeep.copy(alpha = 0.72f),
                shape = CircleShape
            ) {
                Text(
                    text = badgeLabel,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = StudioCyanLight,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(modifier = Modifier.weight(bottomSpaceWeight))
    }
}

@Composable
fun SectionNumberBadge(number: String, tint: Color) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(tint.copy(alpha = 0.16f))
            .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = number,
            style = MaterialTheme.typography.labelMedium,
            color = tint
        )
    }
}

@Composable
fun PartsPaginationBar(
    totalCount: Int,
    currentPage: Int,
    modifier: Modifier = Modifier,
    pageSize: Int = 10,
    onPageChange: (Int) -> Unit
) {
    if (totalCount <= pageSize) return
    val totalPages = ((totalCount + pageSize - 1) / pageSize).coerceAtLeast(1)
    val safePage = currentPage.coerceIn(0, totalPages - 1)
    val startItem = safePage * pageSize + 1
    val endItem = ((safePage + 1) * pageSize).coerceAtMost(totalCount)

    Surface(
        color = StudioBgDeep,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.28f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = { if (safePage > 0) onPageChange(safePage - 1) },
                enabled = safePage > 0,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("pagination_prev_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Previous page",
                    tint = if (safePage > 0) StudioCyanLight else StudioTextSecondary.copy(alpha = 0.4f)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Parts $startItem–$endItem / $totalCount",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White
                )
                Text(
                    text = "Page ${safePage + 1} of $totalPages",
                    fontSize = 10.sp,
                    color = StudioCyanLight
                )
            }

            IconButton(
                onClick = { if (safePage < totalPages - 1) onPageChange(safePage + 1) },
                enabled = safePage < totalPages - 1,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("pagination_next_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Next page",
                    tint = if (safePage < totalPages - 1) StudioCyanLight else StudioTextSecondary.copy(alpha = 0.4f)
                )
            }
        }
    }
}

@Composable
fun NoVideoGuardCard(
    onGoToStep1: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = StudioGold.copy(alpha = 0.12f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, StudioGold.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "No movie video loaded yet",
                    style = MaterialTheme.typography.labelLarge,
                    color = StudioGold
                )
                Text(
                    text = "Select a movie clip in Step 1 first to run audio & AI tools.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFFEF3C7)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onGoToStep1,
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudioGold,
                    contentColor = StudioBgDeep
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("go_to_step1_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.VideoLibrary,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Step 1", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
fun SourceLanguageAndWorkersCard(
    selectedLanguage: SourceAudioLanguage,
    parallelWorkers: Int,
    onSelectSourceLanguage: (SourceAudioLanguage) -> Unit,
    onSelectParallelWorkers: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = StudioBgDeep,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, StudioBorder),
        modifier = modifier.fillMaxWidth()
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
                    val active = selectedLanguage == lang
                    Surface(
                        onClick = { onSelectSourceLanguage(lang) },
                        shape = CircleShape,
                        color = if (active) StudioPurple.copy(alpha = 0.28f) else Color(0xFF1E293B),
                        border = BorderStroke(1.dp, if (active) StudioPurple else StudioBorder),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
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
                    val active = parallelWorkers == workers
                    Surface(
                        onClick = { onSelectParallelWorkers(workers) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) StudioCyan.copy(alpha = 0.22f) else Color(0xFF1E293B),
                        border = BorderStroke(1.dp, if (active) StudioCyanLight else StudioBorder),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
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
}

