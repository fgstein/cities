package com.cities.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Palette sombre et sobre : gris chauds, un seul accent sauge, rouge et vert éteints. */
object Palette {
    val Background = Color(0xFF0F1012)
    val Surface = Color(0xFF17181B)
    val SurfaceHigh = Color(0xFF1F2124)
    val Line = Color(0xFF2A2C30)
    val Text = Color(0xFFE4E2DD)
    val Muted = Color(0xFF8E8C87)
    val Accent = Color(0xFFA9B8A6)
    val OnAccent = Color(0xFF15181A)
    val Good = Color(0xFF8DAF94)
    val Bad = Color(0xFFC48A7C)
    val Warm = Color(0xFFC8B48A)
}

private val colors = darkColorScheme(
    primary = Palette.Accent,
    onPrimary = Palette.OnAccent,
    secondary = Palette.Accent,
    background = Palette.Background,
    onBackground = Palette.Text,
    surface = Palette.Surface,
    onSurface = Palette.Text,
    surfaceVariant = Palette.SurfaceHigh,
    onSurfaceVariant = Palette.Muted,
    surfaceContainer = Palette.Surface,
    surfaceContainerHigh = Palette.SurfaceHigh,
    surfaceContainerHighest = Palette.SurfaceHigh,
    outline = Palette.Line,
    outlineVariant = Palette.Line,
    error = Palette.Bad,
)

@Composable
fun CitiesTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}
