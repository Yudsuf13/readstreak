package dev.nitika.readstreak.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColors = lightColorScheme(
    primary = Leather,
    onPrimary = PaperLight,
    primaryContainer = PaperVariant,
    onPrimaryContainer = Ink,
    secondary = Oak,
    onSecondary = PaperLight,
    tertiary = Rust,
    onTertiary = PaperLight,
    background = Paper,
    onBackground = Ink,
    surface = PaperLight,
    onSurface = Ink,
    surfaceVariant = PaperVariant,
    onSurfaceVariant = InkSoft,
    error = ErrorRed,
    onError = PaperLight
)

private val DarkColors = darkColorScheme(
    primary = DarkAccent,
    onPrimary = Color2E2A22Hex(),
    secondary = Oak,
    onSecondary = DarkInk,
    tertiary = Rust,
    onTertiary = DarkInk,
    background = DarkPaper,
    onBackground = DarkInk,
    surface = DarkSurface,
    onSurface = DarkInk,
    surfaceVariant = DarkSurface,
    onSurfaceVariant = DarkInk,
    error = ErrorRed,
    onError = DarkInk
)

@Composable
fun ReadStreakTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = ReadStreakTypography,
        content = content
    )
}

@Suppress("FunctionName")
private fun Color2E2A22Hex() = androidx.compose.ui.graphics.Color(0xFF2A2018)