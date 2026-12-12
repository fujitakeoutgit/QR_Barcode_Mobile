package com.qrbarcode.mobile.ui.scan

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import com.qrbarcode.mobile.data.ContentParser
import com.qrbarcode.mobile.data.FiducialFamily
import com.qrbarcode.mobile.data.Formats1D
import com.qrbarcode.mobile.data.UrlContent
import com.qrbarcode.mobile.scan.Detection
import com.qrbarcode.mobile.scan.FrameResult
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max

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
    /** Bounds of what is drawn: the box, or the scan line for 1D barcodes. */
    val rect: Rect,
    val pose: ViewPose?,
    /** For 1D barcodes, a line through the middle of the bars, along the reading direction. */
    val line: Pair<Offset, Offset>? = null,
)

data class ViewTip(val axis: Int, val point: Offset, val depth: Float)
data class ViewPose(val origin: Offset, val originDepth: Float, val tips: List<ViewTip>)

/** One code followed across frames. */
class Track(
    val id: Long,
    value: String,
    format: String,
    private val stabilize: Boolean,
) {
    /** The value read most often at this spot so far. */
    var value = value
        private set
    var format = format
        private set
    val isFiducial = FiducialFamily.fromFormat(format) != null
    val isLinear = format in Formats1D.ONE_D
    var isUrl = ContentParser.parse(value, format) is UrlContent
        private set
    var label: String = makeLabel()
        private set

    /** Measured module grid of a 2D code, e.g. "21×21 (v1)". */
    private var grid: String? = null

    /** Size shown under the code: module grid for 2D codes and tags, length for 1D barcodes. */
    val sizeLabel: String?
        get() = when {
            isFiducial -> FiducialFamily.fromFormat(format)?.grid
            isLinear -> if (value.all { it.isDigit() }) "${value.length} digits" else "${value.length} chars"
            else -> grid
        }

    /** The type and size line under the code, e.g. "QR_CODE · 21×21 (v1)". */
    val formatLabel: String get() = sizeLabel?.let { "$format · $it" } ?: format

    private fun makeLabel() = if (isFiducial) "ID $value" else value.replace(Regex("\\s+"), " ")

    /**
     * How often each (value, format) was read here. 1D barcodes are sometimes misread as a
     * different, still valid, number when blurry or at an angle, so the track shows the
     * most-read value and only counts once that value clearly leads.
     */
    private val votes = HashMap<Pair<String, String>, Int>()
    private var topVotes = 0
    private var runnerUpVotes = 0

    /** Consecutive frames this code was seen in. */
    var hits = 0
        private set
    var lastSeenNanos = 0L
        private set

    /**
     * Whether the code counts (is drawn, added to the tray, opened in Fast mode).
     * Fiducials must be seen in a few frames in a row, which removes most false positives.
     * 1D barcodes need the same value read a few times and clearly more than any other read.
     */
    val confirmed: Boolean
        get() = when {
            isFiducial -> hits >= CONFIRM_FRAMES
            isLinear -> topVotes >= requiredVotes(format) && topVotes >= runnerUpVotes * 2
            else -> true
        }

    private fun newFilter() = if (stabilize) OneEuroFilter(0.35, 0.002) else OneEuroFilter(1.2, 0.012)

    private val cornerFilters = Array(8) { newFilter() }
    private var poseFilters: Array<OneEuroFilter>? = null
    private var poseDepths: FloatArray? = null
    private var poseSeenNanos = 0L

    fun update(
        readValue: String,
        readFormat: String,
        readGrid: String?,
        alternates: List<Pair<String, String>>,
        corners: List<Offset>, pose: ViewPose?, captureNanos: Long) {
        hits = if (captureNanos - lastSeenNanos < RESET_GAP_NANOS) hits + 1 else 1
        lastSeenNanos = captureNanos
        vote(readValue, readFormat)
        for ((v, f) in alternates) vote(v, f)
        if (readGrid != null && readValue == value && readFormat == format) grid = readGrid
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

    private fun vote(readValue: String, readFormat: String) {
        val key = readValue to readFormat
        votes[key] = (votes[key] ?: 0) + 1
        val ranked = votes.entries.sortedByDescending { it.value }
        topVotes = ranked[0].value
        runnerUpVotes = ranked.getOrNull(1)?.value ?: 0
        val (bestValue, bestFormat) = ranked[0].key
        if (bestValue != value || bestFormat != format) {
            value = bestValue
            format = bestFormat
            grid = null
            isUrl = ContentParser.parse(value, format) is UrlContent
            label = makeLabel()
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
        val line = if (isLinear) scanLine(corners) else null
        val pts = line?.toList() ?: corners
        val rect = Rect(pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y })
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
        return TrackedGeometry(corners, rect, pose, line)
    }

    /** The longer of the two center lines of the quad: for a 1D barcode, that runs across the bars. */
    private fun scanLine(c: List<Offset>): Pair<Offset, Offset> {
        fun mid(a: Offset, b: Offset) = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
        val across = mid(c[0], c[3]) to mid(c[1], c[2])
        val down = mid(c[0], c[1]) to mid(c[3], c[2])
        val acrossLen = (across.second - across.first).getDistance()
        val downLen = (down.second - down.first).getDistance()
        return if (acrossLen >= downLen) across else down
    }

    /** 1 while fresh, fading to 0 as the code goes unseen. */
    fun alphaAt(nowNanos: Long): Float {
        val age = nowNanos - lastSeenNanos
        return if (age <= FADE_START_NANOS) 1f
        else (1f - (age - FADE_START_NANOS).toFloat() / (KEEP_NANOS - FADE_START_NANOS)).coerceIn(0f, 1f)
    }

    companion object {
        const val CONFIRM_FRAMES = 3

        /** Formats that read noise as valid codes more easily need more matching reads. */
        fun requiredVotes(format: String): Int = when (format) {
            "ITF", "CODABAR", "CODE_39", "DATA_BAR_LIMITED", "DX_FILM_EDGE" -> 5
            else -> CONFIRM_FRAMES
        }
        const val RESET_GAP_NANOS = 250_000_000L
        const val FADE_START_NANOS = 150_000_000L
        const val KEEP_NANOS = 500_000_000L
        const val MAX_LEAD_SECONDS = 0.12
        const val LEAD_GAIN = 0.85
    }
}

/** Matches detections to tracks frame by frame. Use from the main thread only. */
class Tracker {
    private companion object {
        const val MIN_MATCH_PX = 48f
    }

    private var nextId = 1L
    val tracks = mutableListOf<Track>()
    var stabilize = false
        set(value) {
            if (field != value) tracks.clear()
            field = value
        }

    fun clear() = tracks.clear()

    /** Each detection of the last [update] with the track it was matched to. */
    var lastMatches: List<Pair<Detection, Track>> = emptyList()
        private set

    /** Updates tracks from a frame and returns the tracks seen in it. */
    fun update(frame: FrameResult, view: IntSize): List<Track> {
        val now = frame.timestampNanos
        tracks.removeAll { now - it.lastSeenNanos > Track.KEEP_NANOS }
        if (view.width == 0 || view.height == 0 || frame.imageWidth == 0 || frame.imageHeight == 0) return emptyList()
        val mapper = ViewMapper(frame.imageWidth, frame.imageHeight, view.width.toFloat(), view.height.toFloat())

        class Mapped(val d: Detection, val corners: List<Offset>, val pose: ViewPose?, val center: Offset) {
            var track: Track? = null
        }
        val mapped = frame.detections.mapNotNull { d ->
            val corners = d.corners?.takeIf { it.size == 4 }?.map { mapper.map(it) }
                ?: d.box?.let { mapper.map(it) }?.let { r -> listOf(r.topLeft, r.topRight, r.bottomRight, r.bottomLeft) }
                ?: return@mapNotNull null
            val pose = d.pose?.let { p ->
                ViewPose(mapper.map(p.origin), p.originDepth, p.tips.map { ViewTip(it.axis, mapper.map(it.point), it.depth) })
            }
            val center = Offset(corners.sumOf { it.x.toDouble() }.toFloat() / 4f, corners.sumOf { it.y.toDouble() }.toFloat() / 4f)
            Mapped(d, corners, pose, center)
        }

        val unmatched = tracks.toMutableList()
        fun distance(t: Track, m: Mapped) = (t.geometryAt(now).rect.center - m.center).getDistance()

        // 1) Same value as a track: the nearest such track.
        for (m in mapped) {
            m.track = unmatched
                .filter { it.value == m.d.value && it.format == m.d.format }
                .minByOrNull { distance(it, m) }
                ?.also { unmatched.remove(it) }
        }
        // 2) A 1D barcode read with a different value where a 1D track already is: most likely a
        //    misread of that barcode, so it counts as a vote there instead of a new code.
        for (m in mapped) {
            if (m.track != null || m.d.format !in Formats1D.ONE_D) continue
            m.track = unmatched
                .filter { it.isLinear }
                .map { it to distance(it, m) }
                .filter { (t, dist) ->
                    val r = t.geometryAt(now).rect
                    dist < max(MIN_MATCH_PX, max(r.width, r.height) * 0.5f)
                }
                .minByOrNull { it.second }
                ?.first
                ?.also { unmatched.remove(it) }
        }

        lastMatches = mapped.map { m ->
            val track = m.track ?: Track(nextId++, m.d.value, m.d.format, stabilize).also { tracks += it }
            track.update(m.d.value, m.d.format, m.d.grid, m.d.alternates, m.corners, m.pose, now)
            m.d to track
        }
        return lastMatches.map { it.second }
    }

    /** The confirmed code under [p] at [nowNanos], preferring the smallest when they overlap. */
    fun hit(p: Offset, nowNanos: Long, slop: Float): Track? = tracks
        .filter { it.confirmed }
        .map { it to it.geometryAt(nowNanos).rect }
        .filter { (_, r) -> hitArea(r, slop).contains(p) }
        .minByOrNull { (_, r) -> r.width * r.height }
        ?.first
}

/** Where a tap counts for a code drawn in [r]: the code plus its labels above and below. */
fun hitArea(r: Rect, slop: Float) =
    Rect(r.left - slop, r.top - slop * 3, maxOf(r.right, r.left + slop * 8) + slop, r.bottom + slop * 2.5f)
