package com.a3hhhhh.quietperiods.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Clean, minimalist, mostly-grayscaled palette.
 * Chrome is black/white/grays; the single accent kept is the DND red
 * used only for "DND will be ON" cells (semantic danger/active meaning),
 * free cells are light gray instead of green.
 */
private val GrayscaleScheme = lightColorScheme(
    primary = Color(0xFF212121),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0E0E0),
    onPrimaryContainer = Color(0xFF212121),
    secondary = Color(0xFF616161),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEEEEEE),
    onSecondaryContainer = Color(0xFF212121),
    tertiary = Color(0xFF757575),
    onTertiary = Color.White,
    background = Color(0xFFFAFAFA),
    onBackground = Color(0xFF212121),
    surface = Color.White,
    onSurface = Color(0xFF212121),
    surfaceVariant = Color(0xFFF5F5F5),
    onSurfaceVariant = Color(0xFF616161),
    outline = Color(0xFFBDBDBD),
    outlineVariant = Color(0xFFE0E0E0),
    error = Color(0xFFB71C1C),
    onError = Color.White
)

@Composable
fun QuietPeriodsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GrayscaleScheme,
        typography = Typography(),
        content = content
    )
}
