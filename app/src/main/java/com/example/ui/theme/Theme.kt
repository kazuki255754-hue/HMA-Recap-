package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val HmaDarkColorScheme = darkColorScheme(
    primary = StudioCyan,
    onPrimary = Color(0xFF04131E),
    primaryContainer = Color(0xFF0C2D48),
    onPrimaryContainer = StudioCyanLight,
    secondary = StudioPurple,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF281B4B),
    onSecondaryContainer = Color(0xFFDDD6FE),
    tertiary = StudioGold,
    onTertiary = Color(0xFF1A1400),
    background = StudioBg,
    onBackground = StudioTextPrimary,
    surface = StudioCard,
    onSurface = StudioTextPrimary,
    surfaceVariant = StudioCardElevated,
    onSurfaceVariant = StudioTextSecondary,
    outline = StudioBorder,
    outlineVariant = Color(0xFF1E293B),
    error = StudioRose,
    onError = Color.White
)

private val HmaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun HmaRecapTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = HmaDarkColorScheme,
        typography = StudioTypography,
        shapes = HmaShapes,
        content = content
    )
}
