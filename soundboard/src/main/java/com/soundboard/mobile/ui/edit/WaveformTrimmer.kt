package com.soundboard.mobile.ui.edit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max

/**
 * A waveform with two draggable trim handles. Positions are fractions (0..1) of the sound.
 * [playhead] is read while drawing, so a moving playhead doesn't recompose anything.
 */
@Composable
fun WaveformTrimmer(
    peaks: FloatArray,
    start: Float,
    end: Float,
    onChange: (start: Float, end: Float) -> Unit,
    playhead: () -> Float?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val wave = colors.primary
    val dimWave = colors.onSurfaceVariant.copy(alpha = 0.35f)
    val shade = colors.surface.copy(alpha = 0.55f)
    val handle = colors.secondary
    val head = colors.tertiary
    val track = colors.surfaceContainerHighest

    val curStart by rememberUpdatedState(start)
    val curEnd by rememberUpdatedState(end)
    val change by rememberUpdatedState(onChange)
    var dragging by remember { mutableStateOf(0) } // -1 start, 1 end, 0 none
    val minGap = 0.01f

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(140.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { pos ->
                        val x = pos.x / size.width
                        // Grab whichever handle is closer.
                        dragging = if (abs(x - curStart) <= abs(x - curEnd)) -1 else 1
                    },
                    onDrag = { ch, _ ->
                        ch.consume()
                        val x = (ch.position.x / size.width).coerceIn(0f, 1f)
                        if (dragging < 0) change(x.coerceAtMost(curEnd - minGap).coerceAtLeast(0f), curEnd)
                        else if (dragging > 0) change(curStart, x.coerceAtLeast(curStart + minGap).coerceAtMost(1f))
                    },
                    onDragEnd = { dragging = 0 },
                    onDragCancel = { dragging = 0 },
                )
            }
            .pointerInput(Unit) {
                // A tap moves the nearer handle there.
                detectTapGestures { pos ->
                    val x = (pos.x / size.width).coerceIn(0f, 1f)
                    if (abs(x - curStart) <= abs(x - curEnd)) change(x.coerceAtMost(curEnd - minGap), curEnd)
                    else change(curStart, x.coerceAtLeast(curStart + minGap))
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val mid = h / 2
        drawRoundRect(track, cornerRadius = CornerRadius(16.dp.toPx()))

        if (peaks.isNotEmpty()) {
            val barW = w / peaks.size
            val stroke = max(1f, barW * 0.6f)
            peaks.forEachIndexed { i, p ->
                val x = (i + 0.5f) * barW
                val frac = x / w
                val amp = max(1.5f, p * (h * 0.42f))
                drawLine(
                    color = if (frac in start..end) wave else dimWave,
                    start = Offset(x, mid - amp),
                    end = Offset(x, mid + amp),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }

        // Shade the parts that are cut off.
        val sx = start * w
        val ex = end * w
        if (sx > 0) drawRect(shade, topLeft = Offset.Zero, size = Size(sx, h))
        if (ex < w) drawRect(shade, topLeft = Offset(ex, 0f), size = Size(w - ex, h))

        // Handles: a line with a knob at top and bottom.
        val knob = 7.dp.toPx()
        for ((x, active) in listOf(sx to (dragging < 0), ex to (dragging > 0))) {
            val lineW = if (active) 4.dp.toPx() else 3.dp.toPx()
            drawLine(handle, Offset(x, 0f), Offset(x, h), strokeWidth = lineW)
            drawCircle(handle, radius = if (active) knob * 1.3f else knob, center = Offset(x, knob))
            drawCircle(handle, radius = if (active) knob * 1.3f else knob, center = Offset(x, h - knob))
        }

        playhead()?.let { p ->
            val x = p.coerceIn(0f, 1f) * w
            drawLine(head, Offset(x, 4.dp.toPx()), Offset(x, h - 4.dp.toPx()), strokeWidth = 2.5f.dp.toPx())
        }
    }
}
