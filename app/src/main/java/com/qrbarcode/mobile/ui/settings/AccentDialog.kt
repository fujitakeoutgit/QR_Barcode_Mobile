package com.qrbarcode.mobile.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.qrbarcode.mobile.data.AccentColor
import com.qrbarcode.mobile.data.AppSettings
import com.qrbarcode.mobile.ui.theme.contentColorOn
import com.qrbarcode.mobile.ui.theme.wallpaperColorsSupported

/** "#RRGGBB" for an opaque ARGB color. */
fun hexOf(argb: Long): String = "#%06X".format(argb and 0xFFFFFF)

/** Parses "RRGGBB" or "RGB", with or without "#", into opaque ARGB; null if it isn't one. */
fun parseHex(text: String): Long? {
    val t = text.trim().removePrefix("#")
    val full = when {
        t.length == 6 -> t
        t.length == 3 -> t.map { "$it$it" }.joinToString("")
        else -> return null
    }
    return full.toLongOrNull(16)?.let { 0xFF000000L or it }
}

/**
 * Accent color picker: preset swatches, the phone's wallpaper colors (Android 12+), and a
 * full color picker (saturation/brightness square plus hue bar) with a hex code field.
 * Nothing changes until Apply.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccentDialog(s: AppSettings, update: ((AppSettings) -> AppSettings) -> Unit, onDismiss: () -> Unit) {
    var choice by remember { mutableStateOf(s.accent) }
    val start = remember { hsvOf(if (s.accent == AccentColor.CUSTOM) s.accentCustom else s.accent.light) }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var sat by remember { mutableFloatStateOf(start[1]) }
    var value by remember { mutableFloatStateOf(start[2]) }
    val custom = argbOf(hue, sat, value)
    var hexText by remember { mutableStateOf(hexOf(custom)) }

    fun setCustom(h: Float, sa: Float, v: Float) {
        hue = h; sat = sa; value = v
        choice = AccentColor.CUSTOM
        hexText = hexOf(argbOf(h, sa, v))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Accent color") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AccentColor.entries
                        .filter { it != AccentColor.CUSTOM && (it != AccentColor.WALLPAPER || wallpaperColorsSupported) }
                        .forEach { a ->
                            Swatch(
                                fill = if (a == AccentColor.WALLPAPER) WallpaperBrush else SolidColor(Color(a.light)),
                                checkColor = if (a == AccentColor.WALLPAPER) Color.White else contentColorOn(Color(a.light)),
                                selected = choice == a,
                                label = a.label,
                            ) {
                                choice = a
                                if (a != AccentColor.WALLPAPER) {
                                    // Start the custom picker from this preset, for fine tuning.
                                    val hsv = hsvOf(a.light)
                                    hue = hsv[0]; sat = hsv[1]; value = hsv[2]
                                    hexText = hexOf(a.light)
                                }
                            }
                        }
                }

                Text("Custom", style = MaterialTheme.typography.titleSmall)
                SatValSquare(hue, sat, value) { sa, v -> setCustom(hue, sa, v) }
                HueBar(hue) { h -> setCustom(h, sat, value) }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .background(Color(custom), RoundedCornerShape(8.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
                    )
                    Spacer(Modifier.width(12.dp))
                    val valid = parseHex(hexText) != null
                    OutlinedTextField(
                        value = hexText,
                        onValueChange = { t ->
                            val cleaned = t.uppercase().filter { it == '#' || it in '0'..'9' || it in 'A'..'F' }.take(7)
                            hexText = cleaned
                            parseHex(cleaned)?.takeIf { cleaned.trim('#').length == 6 }?.let { argb ->
                                val hsv = hsvOf(argb)
                                hue = hsv[0]; sat = hsv[1]; value = hsv[2]
                                choice = AccentColor.CUSTOM
                            }
                        },
                        label = { Text("Hex code") },
                        placeholder = { Text("#0B7AF5") },
                        isError = !valid,
                        supportingText = { if (!valid) Text("Use #RRGGBB, e.g. #0B7AF5") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                // A typed 3-digit code (#F80) is applied as its 6-digit form.
                val typed = parseHex(hexText)
                val chosen = choice
                update {
                    if (chosen == AccentColor.CUSTOM) it.copy(accent = chosen, accentCustom = typed ?: custom) else it.copy(accent = chosen)
                }
                onDismiss()
            }) { Text("Apply") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private val WallpaperBrush = Brush.sweepGradient(
    listOf(Color(0xFFE53935), Color(0xFFFDD835), Color(0xFF43A047), Color(0xFF1E88E5), Color(0xFF8E24AA), Color(0xFFE53935))
)

@Composable
private fun Swatch(fill: Brush, checkColor: Color, selected: Boolean, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(fill)
            .border(
                if (selected) 3.dp else 1.dp,
                if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                CircleShape,
            )
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Icons.Filled.Check, contentDescription = label, tint = checkColor)
    }
}

/** Saturation left to right, brightness top to bottom, for the current hue. */
@Composable
private fun SatValSquare(hue: Float, sat: Float, value: Float, onChange: (Float, Float) -> Unit) {
    val change by rememberUpdatedState(onChange)
    Canvas(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1.6f)
            .clip(RoundedCornerShape(8.dp))
            .pointerInput(Unit) {
                dragAnywhere { p ->
                    if (size.width > 0 && size.height > 0) {
                        change((p.x / size.width).coerceIn(0f, 1f), (1f - p.y / size.height).coerceIn(0f, 1f))
                    }
                }
            },
    ) {
        val pure = Color(argbOf(hue, 1f, 1f))
        drawRect(Brush.horizontalGradient(listOf(Color.White, pure)))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        val c = Offset(sat * this.size.width, (1f - value) * this.size.height)
        drawCircle(Color.Black, radius = 11.dp.toPx(), center = c, style = Stroke(4.dp.toPx()))
        drawCircle(Color.White, radius = 11.dp.toPx(), center = c, style = Stroke(2.dp.toPx()))
    }
}

/** All hues, left to right. */
@Composable
private fun HueBar(hue: Float, onChange: (Float) -> Unit) {
    val change by rememberUpdatedState(onChange)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                dragAnywhere { p -> if (size.width > 0) change((p.x / size.width).coerceIn(0f, 1f) * 359.9f) }
            },
    ) {
        drawRect(Brush.horizontalGradient((0..6).map { Color(argbOf(it * 60f % 360f, 1f, 1f)) }))
        val x = (hue / 360f) * size.width
        val r = size.height / 2f
        drawCircle(Color(argbOf(hue, 1f, 1f)), radius = r - 3.dp.toPx(), center = Offset(x.coerceIn(r, size.width - r), r))
        drawCircle(Color.White, radius = r - 3.dp.toPx(), center = Offset(x.coerceIn(r, size.width - r), r), style = Stroke(3.dp.toPx()))
    }
}

/** Calls [onPoint] on touch down and on every move until the finger lifts. */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.dragAnywhere(onPoint: (Offset) -> Unit) {
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        onPoint(down.position)
        while (true) {
            val event = awaitPointerEvent()
            val change: PointerInputChange = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            change.consume()
            onPoint(change.position)
        }
    }
}

private fun hsvOf(argb: Long): FloatArray =
    FloatArray(3).also { android.graphics.Color.colorToHSV((argb and 0xFFFFFFFF).toInt(), it) }

private fun argbOf(h: Float, s: Float, v: Float): Long =
    android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)).toLong() and 0xFFFFFFFFL
