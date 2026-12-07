package com.seekerguard.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val SeekerDarkColorScheme = darkColorScheme(
    primary = SolanaEmerald,
    onPrimary = Color(0xFF03140C),
    secondary = SolanaPurple,
    onSecondary = Color.White,
    tertiary = AccentIndigo,
    background = BgObsidian,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextMuted,
    outline = BorderSlate,
    error = StatusDanger,
    onError = Color.White,
)

@Composable
fun SeekerguardTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = SeekerDarkColorScheme,
        typography = Typography,
        content = content,
    )
}
