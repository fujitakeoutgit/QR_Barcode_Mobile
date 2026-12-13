package com.soundboard.mobile.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import com.soundboard.mobile.data.ThemeMode

val StarColor = Color(0xFFFFC107)

val wallpaperColorsSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S


private val DarkColors = darkColorScheme(
    primary = Color(0xFFB4A4FF),
    onPrimary = Color(0xFF250C7A),
    primaryContainer = Color(0xFF3D2A9E),
    onPrimaryContainer = Color(0xFFE6DEFF),
    secondary = Color(0xFFFF8FB1),
    secondaryContainer = Color(0xFF5A2440),
    onSecondaryContainer = Color(0xFFFFD9E3),
    tertiary = Color(0xFF6FE0C4),
    background = Color(0xFF15131C),
    onBackground = Color(0xFFE7E1F0),
    surface = Color(0xFF15131C),
    onSurface = Color(0xFFE7E1F0),
    surfaceVariant = Color(0xFF2A2734),
    onSurfaceVariant = Color(0xFFC9C3D6),
    surfaceContainerLowest = Color(0xFF100E16),
    surfaceContainerLow = Color(0xFF1C1A24),
    surfaceContainer = Color(0xFF211E2A),
    surfaceContainerHigh = Color(0xFF2B2835),
    surfaceContainerHighest = Color(0xFF363240),
    outline = Color(0xFF928BA1),
    outlineVariant = Color(0xFF3A3645),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF5B3FE0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6DEFF),
    onPrimaryContainer = Color(0xFF1C0062),
    secondary = Color(0xFFB0306A),
    secondaryContainer = Color(0xFFFFD9E3),
    onSecondaryContainer = Color(0xFF3E001F),
    tertiary = Color(0xFF006B58),
    background = Color(0xFFF7F4FC),
    surface = Color(0xFFF7F4FC),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF2EEF9),
    surfaceContainer = Color(0xFFEDE8F5),
    surfaceContainerHigh = Color(0xFFE7E2F0),
    surfaceContainerHighest = Color(0xFFE1DCEA),
)

@Composable
fun SoundboardTheme(mode: ThemeMode, wallpaper: Boolean, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val scheme = if (wallpaper && wallpaperColorsSupported) {
        val context = LocalContext.current
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (dark) DarkColors else LightColors
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Black or white, whichever reads better on [background]. */
fun contentColorOn(background: Color): Color = if (background.luminance() > 0.55f) Color(0xFF1A1A1A) else Color.White

