package com.qrbarcode.mobile.scan

import android.graphics.PointF
import android.graphics.RectF
import androidx.camera.core.ImageProxy
import com.qrbarcode.mobile.data.FiducialFamily
import com.qrbarcode.mobile.data.TagEngine
import com.qrbarcode.mobile.util.OpenCvState
import org.opencv.calib3d.Calib3d
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfPoint2f
import org.opencv.core.MatOfPoint3f
import org.opencv.core.Point
import org.opencv.core.Point3
import org.opencv.core.Size
import org.opencv.core.TermCriteria
import org.opencv.imgproc.Imgproc
import org.opencv.objdetect.ArucoDetector
import org.opencv.objdetect.DetectorParameters
import org.opencv.objdetect.Objdetect
import kotlin.math.hypot

/**
 * Detects fiducial markers and estimates each tag's pose so a 3D axis can be drawn on top of it.
 * AprilTag families use the AprilTag 3 library; ArUco families use OpenCV. Pose estimation uses
 * OpenCV when it is available. Not thread safe: use from one thread only.
 */
class FiducialDetector {
    private val detectors = HashMap<FiducialFamily, ArucoDetector>()
    private var bytes = ByteArray(0)
    private var gray: Mat? = null
    private var grayStale = true
    private var small: Mat? = null
    private var frameW = 0
    private var frameH = 0
    private var aprilHandle = 0L
    private var aprilFamilies: List<FiducialFamily> = emptyList()

    /** Copies the luminance plane of the frame. Must be called before the frame is closed. */
    fun loadFrame(plane: ImageProxy.PlaneProxy, width: Int, height: Int) {
        val buf = plane.buffer
        val rowStride = plane.rowStride
        if (bytes.size != width * height) bytes = ByteArray(width * height)
        buf.rewind()
        if (rowStride == width && buf.remaining() >= width * height) {
            buf.get(bytes, 0, width * height)
        } else {
            for (row in 0 until height) {
                buf.position(row * rowStride)
                buf.get(bytes, row * width, width)
            }
        }
        buf.rewind()
        frameW = width
        frameH = height
        grayStale = true
    }

    /** Uses an 8-bit grayscale image of [width] x [height] (row after row, no padding). */
    fun loadGray(data: ByteArray, width: Int, height: Int) {
        require(data.size == width * height)
        bytes = data
        frameW = width
        frameH = height
        grayStale = true
    }

    /** The frame as an OpenCV matrix, or null without OpenCV. */
    private fun grayMat(): Mat? {
        if (!OpenCvState.ready) return null
        if (!grayStale) return gray
        val m = gray?.takeIf { it.rows() == frameH && it.cols() == frameW }
            ?: Mat(frameH, frameW, CvType.CV_8UC1).also { gray?.release(); gray = it }
        m.put(0, 0, bytes)
        grayStale = false
        return m
    }

    /** A tag found in the raw frame. Corners are top-left, top-right, bottom-right, bottom-left. */
    private class Found(val family: FiducialFamily, val id: Int, val corners: FloatArray, val hamming: Int, val margin: Float) {
        val cx: Float get() = (corners[0] + corners[2] + corners[4] + corners[6]) / 4f
        val cy: Float get() = (corners[1] + corners[3] + corners[5] + corners[7]) / 4f
        val side: Float
            get() = (0 until 4).minOf { k ->
                val n = (k + 1) % 4
                hypot(corners[n * 2] - corners[k * 2], corners[n * 2 + 1] - corners[k * 2 + 1])
            }
    }

    /**
     * @param rotation degrees (clockwise) needed to make the frame upright.
     * @param focalRatio focal length divided by the sensor's long side (both in the same units).
     */
    fun detect(families: Collection<FiducialFamily>, rotation: Int, focalRatio: Double): List<Detection> {
        if (frameW == 0 || frameH == 0 || families.isEmpty()) return emptyList()
        val w = frameW
        val h = frameH
        val found = ArrayList<Found>()
        val april = families.filter { it.engine == TagEngine.APRILTAG }
        if (april.isNotEmpty() && AprilTagNative.ready) found += detectAprilTags(april, w, h)
        val aruco = families.filter { it.engine == TagEngine.ARUCO }
        if (aruco.isNotEmpty() && OpenCvState.ready) found += detectAruco(withoutSubsets(aruco), w, h)
        if (found.isEmpty()) return emptyList()

        val upW = if (rotation % 180 == 0) w else h
        val upH = if (rotation % 180 == 0) h else w
        val fx = focalRatio * maxOf(w, h)
        val cameraMatrix = if (OpenCvState.ready) {
            Mat(3, 3, CvType.CV_64F).also { it.put(0, 0, fx, 0.0, upW / 2.0, 0.0, fx, upH / 2.0, 0.0, 0.0, 1.0) }
        } else {
            null
        }
        try {
            return bestPerSpot(found).map { f ->
                val pts = (0 until 4).map { k -> rotate(f.corners[k * 2], f.corners[k * 2 + 1], w, h, rotation) }
                Detection(
                    value = f.id.toString(),
                    format = f.family.formatName,
                    box = RectF(pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y }),
                    corners = pts,
                    pose = cameraMatrix?.let { estimatePose(pts, it, fx, upW / 2.0, upH / 2.0) },
                )
            }
        } finally {
            cameraMatrix?.release()
        }
    }

    private fun detectAprilTags(families: List<FiducialFamily>, w: Int, h: Int): List<Found> {
        if (families != aprilFamilies) {
            AprilTagNative.destroy(aprilHandle)
            aprilHandle = AprilTagNative.create(
                families.map { it.code }.toIntArray(),
                families.map { it.bitsCorrected }.toIntArray(),
            )
            aprilFamilies = families
        }
        if (aprilHandle == 0L) return emptyList()
        val d = AprilTagNative.detect(aprilHandle, bytes, w, h)
        val out = ArrayList<Found>()
        var i = 0
        while (i + AprilTagNative.STRIDE <= d.size) {
            val family = FiducialFamily.fromAprilCode(d[i].toInt())
            val margin = d[i + 3]
            if (family != null && family in families && margin >= family.minMargin) {
                // AprilTag lists corners bottom-left, bottom-right, top-right, top-left.
                val c = FloatArray(8)
                for (k in 0 until 4) {
                    val src = 3 - k
                    c[k * 2] = d[i + 6 + src * 2]
                    c[k * 2 + 1] = d[i + 7 + src * 2]
                }
                val tag = Found(family, d[i + 1].toInt(), c, d[i + 2].toInt(), margin)
                if (tag.side >= MIN_TAG_PX) out += tag
            }
            i += AprilTagNative.STRIDE
        }
        return out
    }

    private fun detectAruco(families: List<FiducialFamily>, w: Int, h: Int): List<Found> {
        val img = grayMat() ?: return emptyList()
        // Detect on a half-size image (about 4x faster), then refine corners at full size.
        val downscale = maxOf(w, h) >= 1000
        val search = if (downscale) {
            val m = small ?: Mat().also { small = it }
            Imgproc.pyrDown(img, m)
            m
        } else {
            img
        }
        val scale = if (downscale) 2f else 1f

        val out = ArrayList<Found>()
        for (family in families) {
            val detector = detectors.getOrPut(family) {
                val params = DetectorParameters()
                // Corners are refined on the full-resolution frame below instead.
                params.set_cornerRefinementMethod(Objdetect.CORNER_REFINE_NONE)
                // Stricter than the defaults: printed text can otherwise decode as small tags.
                params.set_errorCorrectionRate(0.3)
                params.set_maxErroneousBitsInBorderRate(0.2)
                params.set_minOtsuStdDev(8.0)
                params.set_minMarkerPerimeterRate(0.04)
                ArucoDetector(Objdetect.getPredefinedDictionary(family.code), params)
            }
            val corners = ArrayList<Mat>()
            val ids = Mat()
            try {
                detector.detectMarkers(search, corners, ids)
                for (i in corners.indices) {
                    val id = ids.get(i, 0)?.get(0)?.toInt() ?: continue
                    val tag = Found(family, id, refineCorners(img, corners[i], scale), 0, ARUCO_MARGIN)
                    if (tag.side >= MIN_TAG_PX) out += tag
                }
            } finally {
                corners.forEach { it.release() }
                ids.release()
            }
        }
        return out
    }

    /** Where a larger ArUco set contains a smaller one (e.g. 4x4 1000 and 4x4 50), runs only the larger. */
    private fun withoutSubsets(families: List<FiducialFamily>): List<FiducialFamily> = families.filter { f ->
        f.arucoGroup == 0 || families.none { o -> o.arucoGroup == f.arucoGroup && o.size > f.size }
    }

    /** One tag per spot: when reads overlap (e.g. one tag matching two families), keeps the best. */
    private fun bestPerSpot(found: List<Found>): List<Found> {
        val kept = ArrayList<Found>()
        for (f in found.sortedWith(compareBy<Found> { it.hamming }.thenByDescending { it.margin })) {
            val clash = kept.any { k -> hypot(k.cx - f.cx, k.cy - f.cy) < 0.5f * minOf(k.side, f.side) }
            if (!clash) kept += f
        }
        return kept
    }

    /** Scales a detected corner set back to full size and refines it to sub-pixel accuracy. */
    private fun refineCorners(full: Mat, corners: Mat, scale: Float): FloatArray {
        val pts = FloatArray(8)
        for (k in 0 until 4) {
            val d = corners.get(0, k)
            pts[k * 2] = d[0].toFloat() * scale
            pts[k * 2 + 1] = d[1].toFloat() * scale
        }
        val m = Mat(4, 1, CvType.CV_32FC2)
        try {
            m.put(0, 0, pts)
            Imgproc.cornerSubPix(full, m, Size(5.0, 5.0), Size(-1.0, -1.0), TermCriteria(TermCriteria.EPS + TermCriteria.COUNT, 20, 0.05))
            for (k in 0 until 4) {
                val d = m.get(k, 0)
                pts[k * 2] = d[0].toFloat()
                pts[k * 2 + 1] = d[1].toFloat()
            }
        } catch (e: Exception) {
            // keep the scaled corners
        } finally {
            m.release()
        }
        return pts
    }

    private fun estimatePose(pts: List<PointF>, cameraMatrix: Mat, f: Double, cx: Double, cy: Double): Pose? {
        // Corner order expected by SOLVEPNP_IPPE_SQUARE (matches ArUco's corner order).
        val objectPoints = MatOfPoint3f(
            Point3(-0.5, 0.5, 0.0),
            Point3(0.5, 0.5, 0.0),
            Point3(0.5, -0.5, 0.0),
            Point3(-0.5, -0.5, 0.0),
        )
        val imagePoints = MatOfPoint2f(*pts.map { Point(it.x.toDouble(), it.y.toDouble()) }.toTypedArray())
        val dist = MatOfDouble()
        val rvec = Mat()
        val tvec = Mat()
        val rot = Mat()
        try {
            val ok = Calib3d.solvePnP(objectPoints, imagePoints, cameraMatrix, dist, rvec, tvec, false, Calib3d.SOLVEPNP_IPPE_SQUARE)
            if (!ok) return null
            Calib3d.Rodrigues(rvec, rot)
            val r = Array(3) { row -> DoubleArray(3) { col -> rot.get(row, col)[0] } }
            val t = DoubleArray(3) { tvec.get(it, 0)[0] }

            fun project(x: Double, y: Double, z: Double): Pair<PointF, Float>? {
                val cxp = r[0][0] * x + r[0][1] * y + r[0][2] * z + t[0]
                val cyp = r[1][0] * x + r[1][1] * y + r[1][2] * z + t[1]
                val czp = r[2][0] * x + r[2][1] * y + r[2][2] * z + t[2]
                if (czp <= 1e-6) return null
                return PointF((f * cxp / czp + cx).toFloat(), (f * cyp / czp + cy).toFloat()) to czp.toFloat()
            }

            val (origin, originDepth) = project(0.0, 0.0, 0.0) ?: return null
            val len = 0.8
            val axes = listOf(
                doubleArrayOf(len, 0.0, 0.0),
                doubleArrayOf(0.0, len, 0.0),
                doubleArrayOf(0.0, 0.0, len),
            )
            val tips = axes.mapIndexedNotNull { axis, v ->
                project(v[0], v[1], v[2])?.let { (p, d) -> AxisTip(axis, p, d) }
            }
            if (tips.size != 3) return null
            return Pose(origin, originDepth, tips)
        } catch (e: Exception) {
            return null
        } finally {
            objectPoints.release()
            imagePoints.release()
            dist.release()
            rvec.release()
            tvec.release()
            rot.release()
        }
    }

    fun release() {
        AprilTagNative.destroy(aprilHandle)
        aprilHandle = 0L
        aprilFamilies = emptyList()
        gray?.release()
        gray = null
        small?.release()
        small = null
    }

    companion object {
        /** Tags smaller than this (shortest side, in frame pixels) are ignored. */
        private const val MIN_TAG_PX = 12f

        /** ArUco reports no confidence; ranks its reads below clean AprilTag reads. */
        private const val ARUCO_MARGIN = 100f

        /** Assumes a ~66° horizontal field of view when the real focal length isn't known. */
        const val DEFAULT_FOCAL_RATIO = 0.77

        /** Maps a point in the raw (sensor-oriented) frame to the upright frame. */
        fun rotate(x: Float, y: Float, w: Int, h: Int, rotation: Int): PointF = when (rotation) {
            90 -> PointF(h - y, x)
            180 -> PointF(w - x, h - y)
            270 -> PointF(y, w - x)
            else -> PointF(x, y)
        }
    }
}
