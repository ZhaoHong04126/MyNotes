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
    primaryContainer = OneUiLightPrimaryContainer,
    onPrimaryContainer = OneUiLightOnPrimaryContainer,
    secondary = AccentTeal,
    onSecondary = Color.White,
    secondaryContainer = OneUiLightSelectedPill,
    onSecondaryContainer = OneUiLightTextPrimary,
    background = OneUiLightBackground,
    onBackground = OneUiLightTextPrimary,
    surface = OneUiLightSurface,
    onSurface = OneUiLightTextPrimary,
    surfaceVariant = OneUiLightSurfaceContainer,
    onSurfaceVariant = OneUiLightTextSecondary,
    surfaceContainerLowest = OneUiLightSurface,
    surfaceContainerLow = OneUiLightSidebar,
    surfaceContainer = OneUiLightSurfaceContainer,
    surfaceContainerHigh = OneUiLightSurfaceContainerHigh,
    surfaceContainerHighest = OneUiLightSurfaceContainerHighest,
    outline = OneUiLightOutline,
    outlineVariant = OneUiLightOutlineVariant,
)

private val DarkColorScheme = darkColorScheme(
    primary = InkIndigoLight,
    onPrimary = Color(0xFF0E1B2E),
    primaryContainer = OneUiDarkPrimaryContainer,
    onPrimaryContainer = OneUiDarkOnPrimaryContainer,
    secondary = AccentTeal,
    onSecondary = Color.White,
    secondaryContainer = OneUiDarkSelectedPill,
    onSecondaryContainer = OneUiDarkTextPrimary,
    background = OneUiDarkBackground,
    onBackground = OneUiDarkTextPrimary,
    surface = OneUiDarkSurface,
    onSurface = OneUiDarkTextPrimary,
    surfaceVariant = OneUiDarkSurfaceContainerHigh,
    onSurfaceVariant = OneUiDarkTextSecondary,
    surfaceContainerLowest = Color(0xFF101114),
    surfaceContainerLow = OneUiDarkSidebar,
    surfaceContainer = OneUiDarkSurfaceContainer,
    surfaceContainerHigh = OneUiDarkSurfaceContainerHigh,
    surfaceContainerHighest = OneUiDarkSurfaceContainerHighest,
    outline = OneUiDarkOutline,
    outlineVariant = OneUiDarkOutlineVariant,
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
