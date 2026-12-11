package com.qrbarcode.mobile.ui.scan

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import com.qrbarcode.mobile.data.ContentParser
import com.qrbarcode.mobile.data.FiducialFamily
import com.qrbarcode.mobile.data.UrlContent
import com.qrbarcode.mobile.scan.FrameResult
import kotlin.math.PI
import kotlin.math.abs

/**
 * One Euro filter (Casiez et al.): smooths heavily when a value moves slowly (no jitter)
 * and lightly when it moves fast (little lag). Also tracks the value's velocity.
 */
class OneEuroFilter(private val minCutoff: Double, private val beta: Double, private val dCutoff: Double = 1.0) {
    var value = 0.0
        private set

    /** Smoothed rate of change, in units per second. */
    var velocity = 0.0
        private set

    private var lastNanos = 0L
    private var initialized = false

    fun update(x: Double, nanos: Long): Double {
        if (!initialized) {
            value = x
            velocity = 0.0
            lastNanos = nanos
            initialized = true
            return x
        }
        val dt = ((nanos - lastNanos) / 1e9).coerceIn(1e-3, 0.5)
        lastNanos = nanos
        velocity += alpha(dCutoff, dt) * ((x - value) / dt - velocity)
        value += alpha(minCutoff + beta * abs(velocity), dt) * (x - value)
        return value
    }

    private fun alpha(cutoff: Double, dt: Double): Double {
        val tau = 1.0 / (2 * PI * cutoff)
        return 1.0 / (1.0 + tau / dt)
    }
}

/** Geometry of a tracked code at one instant, in view pixels. */
class TrackedGeometry(
    val corners: List<Offset>,
    val rect: Rect,
    val pose: ViewPose?,
)

data class ViewTip(val axis: Int, val point: Offset, val depth: Float)
data class ViewPose(val origin: Offset, val originDepth: Float, val tips: List<ViewTip>)

/** One code followed across frames. */
class Track(
    val id: Long,
    val value: String,
    val format: String,
    private val stabilize: Boolean,
) {
    val isFiducial = FiducialFamily.fromFormat(format) != null
    val isUrl = ContentParser.parse(value, format) is UrlContent
    val label: String get() = if (isFiducial) "ID $value" else value.replace(Regex("\\s+"), " ")

    /** Consecutive frames this code was seen in. */
    var hits = 0
        private set
    var lastSeenNanos = 0L
        private set

    /** Fiducials must be seen in a few frames in a row before they count; this removes most false positives. */
    val confirmed: Boolean get() = !isFiducial || hits >= CONFIRM_FRAMES

    private fun newFilter() = if (stabilize) OneEuroFilter(0.35, 0.002) else OneEuroFilter(1.2, 0.012)

    private val cornerFilters = Array(8) { newFilter() }
    private var poseFilters: Array<OneEuroFilter>? = null
    private var poseDepths: FloatArray? = null
    private var poseSeenNanos = 0L

    fun update(corners: List<Offset>, pose: ViewPose?, captureNanos: Long) {
        hits = if (captureNanos - lastSeenNanos < RESET_GAP_NANOS) hits + 1 else 1
        lastSeenNanos = captureNanos
        corners.forEachIndexed { i, p ->
            cornerFilters[i * 2].update(p.x.toDouble(), captureNanos)
            cornerFilters[i * 2 + 1].update(p.y.toDouble(), captureNanos)
        }
        if (pose != null && pose.tips.size == 3) {
            val filters = poseFilters ?: Array(8) { newFilter() }.also { poseFilters = it }
            val pts = listOf(pose.origin) + pose.tips.sortedBy { it.axis }.map { it.point }
            pts.forEachIndexed { i, p ->
                filters[i * 2].update(p.x.toDouble(), captureNanos)
                filters[i * 2 + 1].update(p.y.toDouble(), captureNanos)
            }
            poseDepths = floatArrayOf(pose.originDepth) + pose.tips.sortedBy { it.axis }.map { it.depth }
            poseSeenNanos = captureNanos
        }
    }

    /**
     * Where the code should be drawn at [nowNanos]. Frames are analyzed a little after they're
     * captured, so unless stabilizing, positions are pushed forward along their velocity to
     * keep up with what's on screen.
     */
    fun geometryAt(nowNanos: Long): TrackedGeometry {
        val lead = if (stabilize) 0.0 else ((nowNanos - lastSeenNanos) / 1e9).coerceIn(0.0, MAX_LEAD_SECONDS) * LEAD_GAIN
        fun at(f: Array<OneEuroFilter>, i: Int) = Offset(
            (f[i * 2].value + f[i * 2].velocity * lead).toFloat(),
            (f[i * 2 + 1].value + f[i * 2 + 1].velocity * lead).toFloat(),
        )
        val corners = (0 until 4).map { at(cornerFilters, it) }
        val rect = Rect(corners.minOf { it.x }, corners.minOf { it.y }, corners.maxOf { it.x }, corners.maxOf { it.y })
        val pf = poseFilters
        val depths = poseDepths
        val pose = if (pf != null && depths != null && lastSeenNanos - poseSeenNanos < RESET_GAP_NANOS) {
            ViewPose(
                origin = at(pf, 0),
                originDepth = depths[0],
                tips = (0 until 3).map { ViewTip(it, at(pf, it + 1), depths[it + 1]) },
            )
        } else {
            null
        }
        return TrackedGeometry(corners, rect, pose)
    }

    /** 1 while fresh, fading to 0 as the code goes unseen. */
    fun alphaAt(nowNanos: Long): Float {
        val age = nowNanos - lastSeenNanos
        return if (age <= FADE_START_NANOS) 1f
        else (1f - (age - FADE_START_NANOS).toFloat() / (KEEP_NANOS - FADE_START_NANOS)).coerceIn(0f, 1f)
    }

    companion object {
        const val CONFIRM_FRAMES = 3
        const val RESET_GAP_NANOS = 250_000_000L
        const val FADE_START_NANOS = 150_000_000L
        const val KEEP_NANOS = 500_000_000L
        const val MAX_LEAD_SECONDS = 0.12
        const val LEAD_GAIN = 0.85
    }
}

/** Matches detections to tracks frame by frame. Use from the main thread only. */
class Tracker {
    private var nextId = 1L
    val tracks = mutableListOf<Track>()
    var stabilize = false
        set(value) {
            if (field != value) tracks.clear()
            field = value
        }

    fun clear() = tracks.clear()

    /** Updates tracks from a frame and returns the tracks seen in it. */
    fun update(frame: FrameResult, view: IntSize): List<Track> {
        val now = frame.timestampNanos
        tracks.removeAll { now - it.lastSeenNanos > Track.KEEP_NANOS }
        if (view.width == 0 || view.height == 0 || frame.imageWidth == 0 || frame.imageHeight == 0) return emptyList()
        val mapper = ViewMapper(frame.imageWidth, frame.imageHeight, view.width.toFloat(), view.height.toFloat())

        val unmatched = tracks.toMutableList()
        val seen = mutableListOf<Track>()
        for (d in frame.detections) {
            val corners = d.corners?.takeIf { it.size == 4 }?.map { mapper.map(it) }
                ?: d.box?.let { mapper.map(it) }?.let { r -> listOf(r.topLeft, r.topRight, r.bottomRight, r.bottomLeft) }
                ?: continue
            val pose = d.pose?.let { p ->
                ViewPose(mapper.map(p.origin), p.originDepth, p.tips.map { ViewTip(it.axis, mapper.map(it.point), it.depth) })
            }
            val center = Offset(corners.sumOf { it.x.toDouble() }.toFloat() / 4f, corners.sumOf { it.y.toDouble() }.toFloat() / 4f)
            val track = unmatched
                .filter { it.value == d.value && it.format == d.format }
                .minByOrNull { (it.geometryAt(now).rect.center - center).getDistance() }
                ?.also { unmatched.remove(it) }
                ?: Track(nextId++, d.value, d.format, stabilize).also { tracks += it }
            track.update(corners, pose, now)
            seen += track
        }
        return seen
    }

    /** The confirmed code under [p] at [nowNanos], preferring the smallest when they overlap. */
    fun hit(p: Offset, nowNanos: Long, slop: Float): Track? = tracks
        .filter { it.confirmed }
        .map { it to it.geometryAt(nowNanos).rect }
        .filter { (_, r) ->
            Rect(r.left - slop, r.top - slop * 3, maxOf(r.right, r.left + slop * 8) + slop, r.bottom + slop * 2.5f).contains(p)
        }
        .minByOrNull { (_, r) -> r.width * r.height }
        ?.first
}
