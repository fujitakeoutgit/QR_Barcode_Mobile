package com.qrbarcode.mobile.ui.scan

import android.graphics.PointF
import android.os.SystemClock
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min
import androidx.compose.ui.graphics.lerp as lerpColor

// ---- Geometry: image -> view -------------------------------------------------------------

/** Maps upright analysis-image coordinates onto a FILL_CENTER preview of size view. */
class ViewMapper(imageWidth: Int, imageHeight: Int, viewWidth: Float, viewHeight: Float) {
    private val scale = max(viewWidth / imageWidth, viewHeight / imageHeight)
    private val dx = (viewWidth - imageWidth * scale) / 2f
    private val dy = (viewHeight - imageHeight * scale) / 2f

    fun map(p: PointF) = Offset(p.x * scale + dx, p.y * scale + dy)
    fun map(r: RectF) = Rect(r.left * scale + dx, r.top * scale + dy, r.right * scale + dx, r.bottom * scale + dy)
}

// ---- VR overlay --------------------------------------------------------------------------

private val BoxColor = Color(0xFF00E676)
private val UrlBoxColor = Color(0xFF40C4FF)
private val TagBoxColor = Color(0xFFFFD740)
private val AxisColors = listOf(Color(0xFFE53935), Color(0xFF2EBD3A), Color(0xFF1E5BFF))

@Composable
fun VrOverlay(
    tracker: Tracker,
    highlightId: Long?,
    showAxes: Boolean,
    onTap: (Track) -> Unit,
    onLongPress: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val tap by rememberUpdatedState(onTap)
    val longPress by rememberUpdatedState(onLongPress)

    // Redraw on every display frame so boxes glide between analyzed camera frames.
    var frameTick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { frameTick = it }
    }

    Canvas(
        modifier
            .fillMaxSize()
            .pointerInput(tracker) {
                val slop = 12.dp.toPx()
                detectTapGestures(
                    onTap = { p -> tracker.hit(p, SystemClock.elapsedRealtimeNanos(), slop)?.let(tap) },
                    onLongPress = { p -> tracker.hit(p, SystemClock.elapsedRealtimeNanos(), slop)?.let(longPress) },
                )
            }
    ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = frameTick // subscribe to frame updates
        val now = SystemClock.elapsedRealtimeNanos()
        val stroke = 3.dp.toPx()
        val pad = 4.dp.toPx()
        val gap = 4.dp.toPx()
        val minLabelWidth = 160.dp.toPx()
        val placed = mutableListOf<Rect>()

        // Larger codes first so their labels get the natural spot.
        val visible = tracker.tracks
            .filter { it.confirmed }
            .map { Triple(it, it.geometryAt(now), it.alphaAt(now)) }
            .filter { it.third > 0f }
            .sortedByDescending { it.second.rect.width * it.second.rect.height }

        for ((t, g, alpha) in visible) {
            val color = when {
                t.isFiducial -> TagBoxColor
                t.isUrl -> UrlBoxColor
                else -> BoxColor
            }
            val r = g.rect
            val line = g.line
            if (line != null) {
                // 1D barcode: a line through the bars instead of a box.
                val (a, b) = line
                if (t.id == highlightId) {
                    drawLine(color.copy(alpha = 0.35f * alpha), a, b, strokeWidth = stroke * 5, cap = StrokeCap.Round)
                }
                drawLine(Color.Black.copy(alpha = 0.45f * alpha), a, b, strokeWidth = stroke + 2.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color, a, b, strokeWidth = stroke, cap = StrokeCap.Round, alpha = alpha)
            } else {
                val path = Path().apply {
                    moveTo(g.corners[0].x, g.corners[0].y)
                    for (i in 1..3) lineTo(g.corners[i].x, g.corners[i].y)
                    close()
                }
                if (t.id == highlightId) drawPath(path, color.copy(alpha = 0.35f * alpha))
                drawPath(path, color, alpha = alpha, style = Stroke(stroke, join = StrokeJoin.Round))
            }

            if (showAxes && g.pose != null) drawAxes(g.pose, min(r.width, r.height), alpha)

            val labelWidth = max(r.width, minLabelWidth).coerceAtMost(size.width)
            val left = r.left.coerceIn(0f, max(0f, size.width - labelWidth))
            val maxTextWidth = max(1, (labelWidth - pad * 2).toInt())

            // Value above the box, left aligned, ellipsized; nudged up if it would overlap another label.
            val valueLayout = measurer.measure(
                text = AnnotatedString(t.label),
                style = TextStyle(color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                overflow = TextOverflow.Ellipsis,
                softWrap = true,
                maxLines = 1,
                constraints = Constraints(maxWidth = maxTextWidth),
            )
            val valueSize = Size(valueLayout.size.width + pad * 2, valueLayout.size.height + pad * 2)
            var valueTop = r.top - gap - valueSize.height
            repeat(4) {
                val candidate = Rect(Offset(left, valueTop), valueSize)
                if (placed.none { it.overlaps(candidate) }) return@repeat
                valueTop -= valueSize.height + gap
            }
            valueTop = valueTop.coerceAtLeast(0f)
            val valueRect = Rect(Offset(left, valueTop), valueSize)
            placed += valueRect
            drawRoundRect(Color.Black.copy(alpha = 0.65f * alpha), valueRect.topLeft, valueSize, CornerRadius(4.dp.toPx()))
            drawText(valueLayout, topLeft = Offset(left + pad, valueTop + pad), alpha = alpha)

            // Encoding type under the box, left aligned; nudged down on overlap.
            val formatLayout = measurer.measure(
                text = AnnotatedString(t.format),
                style = TextStyle(color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                constraints = Constraints(maxWidth = maxTextWidth),
            )
            val formatSize = Size(formatLayout.size.width + pad * 2, formatLayout.size.height + pad * 2)
            var formatTop = r.bottom + gap
            repeat(4) {
                val candidate = Rect(Offset(left, formatTop), formatSize)
                if (placed.none { it.overlaps(candidate) }) return@repeat
                formatTop += formatSize.height + gap
            }
            formatTop = formatTop.coerceAtMost(size.height - formatSize.height)
            val formatRect = Rect(Offset(left, formatTop), formatSize)
            placed += formatRect
            drawRoundRect(Color.Black.copy(alpha = 0.65f * alpha), formatRect.topLeft, formatSize, CornerRadius(4.dp.toPx()))
            drawText(formatLayout, topLeft = Offset(left + pad, formatTop + pad), alpha = alpha)
        }
    }
}

/** Draws red/green/blue X/Y/Z arrows from the tag center, back to front, with a gray hub. */
private fun DrawScope.drawAxes(pose: ViewPose, tagSize: Float, alpha: Float) {
    val shaft = (tagSize * 0.07f).coerceIn(3.dp.toPx(), 14.dp.toPx())
    val hubRadius = shaft * 1.35f
    var hubDrawn = false
    for (tip in pose.tips.sortedByDescending { it.depth }) {
        if (!hubDrawn && tip.depth < pose.originDepth) {
            drawHub(pose.origin, hubRadius, alpha)
            hubDrawn = true
        }
        drawArrow(pose.origin, tip.point, AxisColors[tip.axis].copy(alpha = alpha), shaft)
    }
    if (!hubDrawn) drawHub(pose.origin, hubRadius, alpha)
}

private fun DrawScope.drawHub(center: Offset, radius: Float, alpha: Float) {
    drawCircle(
        alpha = alpha,
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFE0E0E0), Color(0xFF8A8A8A), Color(0xFF555555)),
            center = center - Offset(radius * 0.35f, radius * 0.35f),
            radius = radius * 1.5f,
        ),
        radius = radius,
        center = center,
    )
    drawCircle(Color(0xFF2A2A2A), radius, center, alpha = alpha, style = Stroke(1.5.dp.toPx()))
}

private fun DrawScope.drawArrow(from: Offset, to: Offset, color: Color, width: Float) {
    val dir = to - from
    val len = dir.getDistance()
    if (len < 2f) return
    val u = dir / len
    val n = Offset(-u.y, u.x)
    val headLen = min(len * 0.38f, width * 4.2f)
    val headHalf = width * 1.7f
    val base = to - u * headLen
    val dark = lerpColor(color, Color.Black.copy(alpha = color.alpha), 0.5f)
    val light = lerpColor(color, Color.White.copy(alpha = color.alpha), 0.5f)
    val outline = 1.5.dp.toPx()

    // Shaft: dark outline, body, highlight stripe for a rounded look.
    drawLine(dark, from, base, strokeWidth = width + outline * 2, cap = StrokeCap.Round)
    drawLine(color, from, base, strokeWidth = width, cap = StrokeCap.Round)
    drawLine(light.copy(alpha = 0.8f), from + n * (width * 0.22f), base + n * (width * 0.22f), strokeWidth = width * 0.25f, cap = StrokeCap.Round)

    // Cone head with a lit half.
    val head = Path().apply {
        moveTo(to.x, to.y)
        lineTo(base.x + n.x * headHalf, base.y + n.y * headHalf)
        lineTo(base.x - n.x * headHalf, base.y - n.y * headHalf)
        close()
    }
    val litHalf = Path().apply {
        moveTo(to.x, to.y)
        lineTo(base.x + n.x * headHalf, base.y + n.y * headHalf)
        lineTo(base.x, base.y)
        close()
    }
    drawPath(head, color)
    drawPath(litHalf, light.copy(alpha = 0.45f))
    drawPath(head, dark, style = Stroke(outline, join = StrokeJoin.Round))
}

// ---- Fast mode overlay -------------------------------------------------------------------

@Composable
fun FastOverlay(modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxSize()) {
        val side = min(size.width, size.height) * 0.65f
        val left = (size.width - side) / 2f
        val top = (size.height - side) / 2f
        val arm = side * 0.14f
        val w = 4.dp.toPx()
        val c = Color.White.copy(alpha = 0.9f)
        val pts = listOf(
            Triple(Offset(left, top), 1f, 1f),
            Triple(Offset(left + side, top), -1f, 1f),
            Triple(Offset(left, top + side), 1f, -1f),
            Triple(Offset(left + side, top + side), -1f, -1f),
        )
        for ((p, sx, sy) in pts) {
            drawLine(c, p, p + Offset(arm * sx, 0f), strokeWidth = w, cap = StrokeCap.Round)
            drawLine(c, p, p + Offset(0f, arm * sy), strokeWidth = w, cap = StrokeCap.Round)
        }
    }
}
