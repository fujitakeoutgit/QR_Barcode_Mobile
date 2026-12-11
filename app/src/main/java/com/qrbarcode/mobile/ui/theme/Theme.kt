package com.qrbarcode.mobile.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.qrbarcode.mobile.data.ThemeMode

val AppBlue = Color(0xFF0B7AF5)
val StarColor = Color(0xFFFFC107)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF3D8EF7),
    onPrimary = Color.White,
    secondary = Color(0xFF3D8EF7),
    background = Color(0xFF232323),
    onBackground = Color(0xFFECECEC),
    surface = Color(0xFF232323),
    onSurface = Color(0xFFECECEC),
    surfaceVariant = Color(0xFF2C2C2C),
    onSurfaceVariant = Color(0xFFA8A8A8),
    surfaceContainerLowest = Color(0xFF181818),
    surfaceContainerLow = Color(0xFF1C1C1C),
    surfaceContainer = Color(0xFF262626),
    surfaceContainerHigh = Color(0xFF2C2C2C),
    surfaceContainerHighest = Color(0xFF333333),
    outlineVariant = Color(0xFF383838),
    outline = Color(0xFF5A5A5A),
)

private val LightColors = lightColorScheme(
    primary = AppBlue,
    onPrimary = Color.White,
    secondary = AppBlue,
    background = Color(0xFFF3F4F6),
    surface = Color(0xFFF3F4F6),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFEDEEF0),
    surfaceContainerHigh = Color(0xFFE6E7EA),
    outlineVariant = Color(0xFFDDDDDD),
)

@Composable
fun QrTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun appBarColors(): TopAppBarColors = TopAppBarDefaults.centerAlignedTopAppBarColors(
    containerColor = AppBlue,
    scrolledContainerColor = AppBlue,
    navigationIconContentColor = Color.White,
    titleContentColor = Color.White,
    actionIconContentColor = Color.White,
)
