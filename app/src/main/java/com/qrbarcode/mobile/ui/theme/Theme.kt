package com.qrbarcode.mobile.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import android.app.Activity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.qrbarcode.mobile.data.AccentColor
import com.qrbarcode.mobile.data.ThemeMode

val StarColor = Color(0xFFFFC107)

/** Top bar and drawer header color: the accent's darker shade, in both themes. */
val LocalBarColor = staticCompositionLocalOf { Color(AccentColor.BLUE.light) }

/** Text and icon color on [LocalBarColor]: white, or black on light accents. */
val LocalOnBarColor = staticCompositionLocalOf { Color.White }

/** White or black, whichever reads better on [c]. */
fun contentColorOn(c: Color): Color = if (c.luminance() > 0.45f) Color.Black else Color.White

/** Whether the phone can provide wallpaper-based colors (Android 12+). */
val wallpaperColorsSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

private val DarkColors = darkColorScheme(
    onPrimary = Color.White,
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
    onPrimary = Color.White,
    background = Color(0xFFF3F4F6),
    surface = Color(0xFFF3F4F6),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFEDEEF0),
    surfaceContainerHigh = Color(0xFFE6E7EA),
    outlineVariant = Color(0xFFDDDDDD),
)

@Composable
fun QrTheme(mode: ThemeMode, accent: AccentColor, customAccent: Long, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val base = if (dark) DarkColors else LightColors
    val scheme: androidx.compose.material3.ColorScheme
    val bar: Color
    if (accent == AccentColor.WALLPAPER && wallpaperColorsSupported) {
        val context = LocalContext.current
        val wallLight = dynamicLightColorScheme(context)
        val wall = if (dark) dynamicDarkColorScheme(context) else wallLight
        // Only the accent roles come from the wallpaper; the neutral surfaces stay ours.
        scheme = base.copy(
            primary = wall.primary,
            onPrimary = wall.onPrimary,
            primaryContainer = wall.primaryContainer,
            onPrimaryContainer = wall.onPrimaryContainer,
            secondary = wall.primary,
            onSecondary = wall.onPrimary,
            secondaryContainer = wall.secondaryContainer,
            onSecondaryContainer = wall.onSecondaryContainer,
            tertiary = wall.tertiary,
        )
        bar = wallLight.primary
    } else if (accent == AccentColor.CUSTOM) {
        // The exact color picked, in both themes, with readable text on it.
        val c = Color(customAccent)
        val on = contentColorOn(c)
        scheme = base.copy(primary = c, onPrimary = on, secondary = c, onSecondary = on)
        bar = c
    } else {
        val c = Color(if (dark) accent.dark else accent.light)
        scheme = base.copy(primary = c, secondary = c)
        bar = Color(accent.light)
    }
    val onBar = contentColorOn(bar)
    // Status bar icons sit on the top bar, so they follow its text color.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = onBar == Color.Black
        }
    }
    CompositionLocalProvider(LocalBarColor provides bar, LocalOnBarColor provides onBar) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun appBarColors(): TopAppBarColors {
    val bar = LocalBarColor.current
    val on = LocalOnBarColor.current
    return TopAppBarDefaults.centerAlignedTopAppBarColors(
        containerColor = bar,
        scrolledContainerColor = bar,
        navigationIconContentColor = on,
        titleContentColor = on,
        actionIconContentColor = on,
    )
}
