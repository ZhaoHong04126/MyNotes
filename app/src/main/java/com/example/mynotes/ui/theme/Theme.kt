package com.example.mynotes.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = InkIndigo,
    onPrimary = Color.White,
    secondary = AccentTeal,
    onSecondary = Color.White,
    background = PaperCream,
    onBackground = SlateCharcoal,
    surface = PaperSurface,
    onSurface = SlateCharcoal,
    surfaceVariant = PaperSurfaceVariant,
    onSurfaceVariant = Color(0xFF494D57),
)

private val DarkColorScheme = darkColorScheme(
    primary = InkIndigoLight,
    onPrimary = SlateCharcoal,
    secondary = AccentTeal,
    onSecondary = Color.White,
    background = SlateSurfaceDark,
    onBackground = Color(0xFFECEFF4),
    surface = SlateSurfaceDark,
    onSurface = Color(0xFFECEFF4),
    surfaceVariant = SlateSurfaceVariantDark,
    onSurfaceVariant = Color(0xFFB5BDCB),
)

@Composable
fun MyNotesTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = MyNotesTypography,
        content = content,
    )
}
