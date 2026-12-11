package com.qrbarcode.mobile.ui.scan

import android.graphics.PointF
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qrbarcode.mobile.data.ContentParser
import com.qrbarcode.mobile.data.FiducialFamily
import com.qrbarcode.mobile.data.UrlContent
import com.qrbarcode.mobile.scan.FrameResult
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

data class ViewTip(val axis: Int, val point: Offset, val depth: Float)
data class ViewPose(val origin: Offset, val originDepth: Float, val tips: List<ViewTip>)

data class TrackedCode(
    val id: Long,
    val value: String,
    val format: String,
    val rect: Rect,
    val corners: List<Offset>?,
    val pose: ViewPose?,
    val lastSeen: Long,
    val isUrl: Boolean,
    val isFiducial: Boolean,
) {
    val label: String get() = if (isFiducial) "ID $value" else value.replace(Regex("\\s+"), " ")
}

/** Keeps detections stable between frames: matches, smooths and briefly persists them. */
object Tracker {
    private var nextId = 1L
    private const val KEEP_MS = 400L
    private const val SMOOTH = 0.6f

    fun update(prev: List<TrackedCode>, frame: FrameResult, view: IntSize, now: Long): List<TrackedCode> {
        if (view.width == 0 || view.height == 0 || frame.imageWidth == 0 || frame.imageHeight == 0) return prev
        val mapper = ViewMapper(frame.imageWidth, frame.imageHeight, view.width.toFloat(), view.height.toFloat())
        val unmatched = prev.toMutableList()
        val out = mutableListOf<TrackedCode>()
        for (d in frame.detections) {
            val box = d.box ?: continue
            val rect = mapper.map(box)
            val corners = d.corners?.map { mapper.map(it) }
            val pose = d.pose?.let { p ->
                ViewPose(mapper.map(p.origin), p.originDepth, p.tips.map { ViewTip(it.axis, mapper.map(it.point), it.depth) })
            }
            val match = unmatched
                .filter { it.value == d.value && it.format == d.format }
                .minByOrNull { (it.rect.center - rect.center).getDistance() }
            if (match != null) {
                unmatched.remove(match)
                out += match.copy(
                    rect = lerp(match.rect, rect, SMOOTH),
                    corners = smooth(match.corners, corners),
                    pose = smooth(match.pose, pose),
                    lastSeen = now,
                )
            } else {
                out += TrackedCode(
                    id = nextId++,
                    value = d.value,
                    format = d.format,
                    rect = rect,
                    corners = corners,
                    pose = pose,
                    lastSeen = now,
                    isUrl = ContentParser.parse(d.value, d.format) is UrlContent,
                    isFiducial = FiducialFamily.fromFormat(d.format) != null,
                )
            }
        }
        unmatched.filterTo(out) { now - it.lastSeen < KEEP_MS }
        return out
    }

    private fun smooth(old: List<Offset>?, new: List<Offset>?): List<Offset>? =
        if (old == null || new == null || old.size != new.size) new
        else old.zip(new) { a, b -> lerp(a, b, SMOOTH) }

    private fun smooth(old: ViewPose?, new: ViewPose?): ViewPose? {
        if (old == null || new == null) return new
        return ViewPose(
            origin = lerp(old.origin, new.origin, SMOOTH),
            originDepth = new.originDepth,
            tips = new.tips.map { t ->
                val o = old.tips.firstOrNull { it.axis == t.axis }
                if (o == null) t else t.copy(point = lerp(o.point, t.point, SMOOTH))
            },
        )
    }

    /** The code under [p], preferring the smallest one when they overlap. */
    fun hit(list: List<TrackedCode>, p: Offset, slop: Float): TrackedCode? = list
        .filter { t ->
            val r = t.rect
            Rect(r.left - slop, r.top - slop * 3, max(r.right, r.left + slop * 8) + slop, r.bottom + slop * 2.5f).contains(p)
        }
        .minByOrNull { it.rect.width * it.rect.height }
}

// ---- VR overlay --------------------------------------------------------------------------

private val BoxColor = Color(0xFF00E676)
private val UrlBoxColor = Color(0xFF40C4FF)
private val TagBoxColor = Color(0xFFFFD740)
private val AxisColors = listOf(Color(0xFFE53935), Color(0xFF2EBD3A), Color(0xFF1E5BFF))

@Composable
fun VrOverlay(
    tracked: List<TrackedCode>,
    highlightId: Long?,
    showAxes: Boolean,
    onTap: (TrackedCode) -> Unit,
    onLongPress: (TrackedCode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val current by rememberUpdatedState(tracked)
    val tap by rememberUpdatedState(onTap)
    val longPress by rememberUpdatedState(onLongPress)

    Canvas(
        modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                val slop = 12.dp.toPx()
                detectTapGestures(
                    onTap = { p -> Tracker.hit(current, p, slop)?.let(tap) },
                    onLongPress = { p -> Tracker.hit(current, p, slop)?.let(longPress) },
                )
            }
    ) {
        val valueStyle = TextStyle(color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        val stroke = 3.dp.toPx()
        val pad = 4.dp.toPx()
        val gap = 4.dp.toPx()
        val radius = CornerRadius(6.dp.toPx())
        val minLabelWidth = 160.dp.toPx()

        for (t in tracked) {
            val color = when {
                t.isFiducial -> TagBoxColor
                t.isUrl -> UrlBoxColor
                else -> BoxColor
            }
            val r = t.rect

            // Box (quad that follows the code's perspective when corners are known).
            val corners = t.corners
            if (corners != null && corners.size == 4) {
                val path = Path().apply {
                    moveTo(corners[0].x, corners[0].y)
                    for (i in 1..3) lineTo(corners[i].x, corners[i].y)
                    close()
                }
                if (t.id == highlightId) drawPath(path, color.copy(alpha = 0.35f))
                drawPath(path, color, style = Stroke(stroke, join = StrokeJoin.Round))
            } else {
                if (t.id == highlightId) drawRoundRect(color.copy(alpha = 0.35f), r.topLeft, r.size, radius)
                drawRoundRect(color, r.topLeft, r.size, radius, style = Stroke(stroke))
            }

            // 3D axes for tags with a pose.
            if (showAxes && t.pose != null) drawAxes(t.pose, min(r.width, r.height))

            // Value above the box, left aligned, ellipsized.
            val labelWidth = max(r.width, minLabelWidth).coerceAtMost(size.width)
            val left = r.left.coerceIn(0f, max(0f, size.width - labelWidth))
            val valueLayout = measurer.measure(
                text = AnnotatedString(t.label),
                style = valueStyle,
                overflow = TextOverflow.Ellipsis,
                softWrap = true,
                maxLines = 1,
                constraints = Constraints(maxWidth = max(1, (labelWidth - pad * 2).toInt())),
            )
            val valueH = valueLayout.size.height + pad * 2
            val valueTop = (r.top - gap - valueH).coerceAtLeast(0f)
            drawRoundRect(
                Color.Black.copy(alpha = 0.65f),
                Offset(left, valueTop),
                Size(valueLayout.size.width + pad * 2, valueH),
                CornerRadius(4.dp.toPx()),
            )
            drawText(valueLayout, topLeft = Offset(left + pad, valueTop + pad))

            // Encoding type under the box, left aligned.
            val formatLayout = measurer.measure(
                text = AnnotatedString(t.format),
                style = TextStyle(color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                constraints = Constraints(maxWidth = max(1, (labelWidth - pad * 2).toInt())),
            )
            val formatTop = (r.bottom + gap).coerceAtMost(size.height - formatLayout.size.height - pad * 2)
            drawRoundRect(
                Color.Black.copy(alpha = 0.65f),
                Offset(left, formatTop),
                Size(formatLayout.size.width + pad * 2, formatLayout.size.height + pad * 2),
                CornerRadius(4.dp.toPx()),
            )
            drawText(formatLayout, topLeft = Offset(left + pad, formatTop + pad))
        }
    }
}

/** Draws red/green/blue X/Y/Z arrows from the tag center, back to front, with a gray hub. */
private fun DrawScope.drawAxes(pose: ViewPose, tagSize: Float) {
    val shaft = (tagSize * 0.07f).coerceIn(3.dp.toPx(), 14.dp.toPx())
    val hubRadius = shaft * 1.35f
    var hubDrawn = false
    for (tip in pose.tips.sortedByDescending { it.depth }) {
        if (!hubDrawn && tip.depth < pose.originDepth) {
            drawHub(pose.origin, hubRadius)
            hubDrawn = true
        }
        drawArrow(pose.origin, tip.point, AxisColors[tip.axis], shaft)
    }
    if (!hubDrawn) drawHub(pose.origin, hubRadius)
}

private fun DrawScope.drawHub(center: Offset, radius: Float) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFE0E0E0), Color(0xFF8A8A8A), Color(0xFF555555)),
            center = center - Offset(radius * 0.35f, radius * 0.35f),
            radius = radius * 1.5f,
        ),
        radius = radius,
        center = center,
    )
    drawCircle(Color(0xFF2A2A2A), radius, center, style = Stroke(1.5.dp.toPx()))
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
    val dark = lerpColor(color, Color.Black, 0.5f)
    val light = lerpColor(color, Color.White, 0.5f)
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
