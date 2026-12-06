package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.local.ExportHistoryEntity
import com.example.model.LocalizedLabels
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanLight
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioRose
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextSecondary

@Composable
fun HistoryScreen(
    history: List<ExportHistoryEntity>,
    labels: LocalizedLabels,
    onShareSrt: (ExportHistoryEntity) -> Unit,
    onDeleteItem: (Long) -> Unit,
    onClearAll: () -> Unit
) {
    StudioCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = labels.historyHeading,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White
                )
                Text(
                    text = labels.historyDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary
                )
            }
            if (history.isNotEmpty()) {
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onClearAll,
                    border = BorderStroke(1.dp, StudioRose.copy(alpha = 0.4f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFDA4AF)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("clear_history_button")
                ) {
                    Text("Clear All", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (history.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = null,
                        tint = StudioTextMuted,
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "No exported projects yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StudioTextSecondary
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                history.forEach { item ->
                    Surface(
                        color = StudioBgDeep,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, StudioBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${item.aspectLabel} • ${item.voiceLabel} • ${item.partsCount} Parts",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${item.createdAtFormatted} • ${item.fileSizeLabel}",
                                    fontSize = 10.sp,
                                    color = StudioTextMuted
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onShareSrt(item) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Share,
                                        contentDescription = "Share SRT",
                                        tint = StudioCyanLight,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteItem(item.id) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "Delete History Item",
                                        tint = StudioRose,
                                        modifier = Modifier.size(18.dp)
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
fun AboutScreen(
    labels: LocalizedLabels,
    geminiApiKeyInput: String,
    savedGeminiApiKey: String,
    onUpdateGeminiKeyInput: (String) -> Unit,
    onSaveGeminiKey: () -> Unit,
    onClearGeminiKey: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    var showKeyPlaintext by remember { mutableStateOf(false) }
    var showInstallGuide by remember { mutableStateOf(false) }
    val hasSavedKey = savedGeminiApiKey.isNotBlank()

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Brand Profile Card matching reference layout with FB, YouTube, Messenger
        StudioCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(id = R.drawable.hma_recap_icon_1795890154857),
                    contentDescription = "HMA Movie Recap",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(80.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .border(1.dp, StudioBorder, RoundedCornerShape(22.dp))
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "HMA Movie Recap",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary
                )

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    color = StudioCyan.copy(alpha = 0.12f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, StudioCyanLight.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Verified,
                            contentDescription = null,
                            tint = StudioCyanLight,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "HMA Digital Studio",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioCyanLight
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SocialCircleButton(
                        contentDescription = "Facebook",
                        testTag = "about_facebook_button",
                        onClick = { onOpenUrl("https://www.facebook.com/share/1MeAzJzgmN/") }
                    ) {
                        FacebookBrandIcon(modifier = Modifier.size(24.dp))
                    }

                    SocialCircleButton(
                        contentDescription = "YouTube",
                        testTag = "about_youtube_button",
                        onClick = { onOpenUrl("https://www.youtube.com/@HMA-2.0") }
                    ) {
                        YouTubeBrandIcon(modifier = Modifier.size(26.dp))
                    }

                    SocialCircleButton(
                        contentDescription = "Messenger",
                        testTag = "about_messenger_button",
                        onClick = { onOpenUrl("https://m.me/hlaingminaung2551") }
                    ) {
                        MessengerBrandIcon(modifier = Modifier.size(24.dp))
                    }
                }
            }
        }

        // Gemini API Key Card for App Workflow
        StudioCard(borderColor = StudioCyanLight.copy(alpha = 0.35f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Key,
                        contentDescription = null,
                        tint = StudioCyanLight,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Gemini API Key",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White
                    )
                }
                Surface(
                    color = if (hasSavedKey) StudioEmerald.copy(alpha = 0.18f) else StudioCyan.copy(alpha = 0.16f),
                    shape = CircleShape,
                    border = BorderStroke(
                        1.dp,
                        if (hasSavedKey) StudioEmerald.copy(alpha = 0.45f) else StudioCyanLight.copy(alpha = 0.35f)
                    )
                ) {
                    Text(
                        text = if (hasSavedKey) "Key Active" else "Default AI",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (hasSavedKey) StudioEmerald else StudioCyanLight,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = geminiApiKeyInput,
                onValueChange = onUpdateGeminiKeyInput,
                label = { Text("Gemini API Key (AIza...)") },
                placeholder = { Text("Paste Gemini API Key", color = StudioTextMuted) },
                singleLine = true,
                visualTransformation = if (showKeyPlaintext) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(
                        onClick = { showKeyPlaintext = !showKeyPlaintext },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (showKeyPlaintext) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (showKeyPlaintext) "Hide key" else "Show key",
                            tint = StudioTextSecondary
                        )
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = StudioCyanLight,
                    unfocusedBorderColor = StudioBorder,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedLabelColor = StudioCyanLight,
                    unfocusedLabelColor = StudioTextSecondary,
                    focusedContainerColor = StudioBgDeep,
                    unfocusedContainerColor = StudioBgDeep
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("gemini_api_key_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GradientPrimaryButton(
                    text = "Save Key",
                    onClick = onSaveGeminiKey,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("save_gemini_key_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
                if (hasSavedKey || geminiApiKeyInput.isNotBlank()) {
                    OutlinedButton(
                        onClick = onClearGeminiKey,
                        border = BorderStroke(1.dp, StudioRose.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFDA4AF)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .heightIn(min = 50.dp)
                            .testTag("clear_gemini_key_button")
                    ) {
                        Text("Clear", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Collapsible Phone APK Install Troubleshooting Guide Card
        StudioCard(
            borderColor = StudioGold.copy(alpha = 0.32f),
            contentPadding = PaddingValues(12.dp)
        ) {
            Surface(
                onClick = { showInstallGuide = !showInstallGuide },
                color = Color.Transparent,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("apk_install_guide_toggle")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.InstallMobile,
                            contentDescription = null,
                            tint = StudioGold,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = labels.aboutApkInstallGuideTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White
                            )
                            Text(
                                text = labels.aboutApkInstallGuideSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary
                            )
                        }
                    }
                    Icon(
                        imageVector = if (showInstallGuide) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (showInstallGuide) "Collapse APK guide" else "Expand APK guide",
                        tint = StudioCyanLight,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = showInstallGuide,
                enter = fadeIn(spring()) + expandVertically(spring()),
                exit = fadeOut(spring()) + shrinkVertically(spring())
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = StudioGold.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StudioGold.copy(alpha = 0.40f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = labels.aboutApkInstallGuideSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFEF3C7),
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    labels.aboutApkInstallSteps.forEachIndexed { idx, (stepTitle, stepBody) ->
                        Surface(
                            color = StudioBgDeep,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, StudioBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                SectionNumberBadge(
                                    number = "${idx + 1}",
                                    tint = StudioCyanLight
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stepTitle,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White
                                    )
                                    Text(
                                        text = stepBody,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StudioTextSecondary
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
private fun SocialCircleButton(
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = StudioBgDeep,
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier
            .size(54.dp)
            .semantics { this.contentDescription = contentDescription }
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun FacebookBrandIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawCircle(color = Color(0xFF1877F2))
        val fPath = Path().apply {
            moveTo(w * 0.58f, h * 0.88f)
            lineTo(w * 0.58f, h * 0.54f)
            lineTo(w * 0.70f, h * 0.54f)
            lineTo(w * 0.72f, h * 0.40f)
            lineTo(w * 0.58f, h * 0.40f)
            lineTo(w * 0.58f, h * 0.32f)
            cubicTo(w * 0.58f, h * 0.27f, w * 0.60f, h * 0.24f, w * 0.66f, h * 0.24f)
            lineTo(w * 0.73f, h * 0.24f)
            lineTo(w * 0.73f, h * 0.13f)
            cubicTo(w * 0.69f, h * 0.12f, w * 0.64f, h * 0.12f, w * 0.59f, h * 0.12f)
            cubicTo(w * 0.47f, h * 0.12f, w * 0.43f, h * 0.19f, w * 0.43f, h * 0.30f)
            lineTo(w * 0.43f, h * 0.40f)
            lineTo(w * 0.32f, h * 0.40f)
            lineTo(w * 0.32f, h * 0.54f)
            lineTo(w * 0.43f, h * 0.54f)
            lineTo(w * 0.43f, h * 0.88f)
            close()
        }
        drawPath(path = fPath, color = Color.White)
    }
}

@Composable
private fun YouTubeBrandIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val boxTop = h * 0.16f
        val boxHeight = h * 0.68f
        drawRoundRect(
            color = Color(0xFFFF0000),
            topLeft = Offset(0f, boxTop),
            size = Size(w, boxHeight),
            cornerRadius = CornerRadius(w * 0.22f, w * 0.22f)
        )
        val playPath = Path().apply {
            moveTo(w * 0.40f, h * 0.34f)
            lineTo(w * 0.40f, h * 0.66f)
            lineTo(w * 0.68f, h * 0.50f)
            close()
        }
        drawPath(path = playPath, color = Color.White)
    }
}

@Composable
private fun MessengerBrandIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawOval(
            color = Color(0xFF0084FF),
            topLeft = Offset(w * 0.04f, h * 0.04f),
            size = Size(w * 0.92f, h * 0.84f)
        )
        val tail = Path().apply {
            moveTo(w * 0.22f, h * 0.74f)
            lineTo(w * 0.18f, h * 0.96f)
            lineTo(w * 0.38f, h * 0.84f)
            close()
        }
        drawPath(path = tail, color = Color(0xFF0084FF))
        val bolt = Path().apply {
            moveTo(w * 0.23f, h * 0.56f)
            lineTo(w * 0.46f, h * 0.34f)
            lineTo(w * 0.57f, h * 0.46f)
            lineTo(w * 0.77f, h * 0.34f)
            lineTo(w * 0.54f, h * 0.56f)
            lineTo(w * 0.43f, h * 0.44f)
            close()
        }
        drawPath(path = bolt, color = Color.White)
    }
}
