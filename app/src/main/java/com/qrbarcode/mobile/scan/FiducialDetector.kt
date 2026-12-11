package com.qrbarcode.mobile.scan

import android.graphics.PointF
import android.graphics.RectF
import androidx.camera.core.ImageProxy
import com.qrbarcode.mobile.data.FiducialFamily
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

/**
 * Detects ArUco / AprilTag markers with OpenCV and estimates each tag's pose so a 3D axis
 * can be drawn on top of it. Not thread safe: use from the analysis thread only.
 */
class FiducialDetector {
    private val detectors = HashMap<FiducialFamily, ArucoDetector>()
    private var bytes = ByteArray(0)
    private var gray: Mat? = null
    private val small = Mat()
    private var frameW = 0
    private var frameH = 0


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
        val m = gray?.takeIf { it.rows() == height && it.cols() == width }
            ?: Mat(height, width, CvType.CV_8UC1).also { gray?.release(); gray = it }
        m.put(0, 0, bytes)
        frameW = width
        frameH = height
    }

    /**
     * @param rotation degrees (clockwise) needed to make the frame upright.
     * @param focalRatio focal length divided by the sensor's long side (both in the same units).
     */
    fun detect(families: Collection<FiducialFamily>, rotation: Int, focalRatio: Double): List<Detection> {
        val img = gray ?: return emptyList()
        val w = frameW
        val h = frameH
        val upW = if (rotation % 180 == 0) w else h
        val upH = if (rotation % 180 == 0) h else w
        val fx = focalRatio * maxOf(w, h)
        val cameraMatrix = Mat(3, 3, CvType.CV_64F)
        cameraMatrix.put(0, 0, fx, 0.0, upW / 2.0, 0.0, fx, upH / 2.0, 0.0, 0.0, 1.0)

        // Detect on a half-size image (about 4x faster), then refine corners at full size.
        val downscale = maxOf(w, h) >= 1000
        val search = if (downscale) {
            Imgproc.pyrDown(img, small)
            small
        } else {
            img
        }
        val scale = if (downscale) 2f else 1f

        val out = mutableListOf<Detection>()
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
                ArucoDetector(Objdetect.getPredefinedDictionary(family.dictionaryId), params)
            }
            val corners = ArrayList<Mat>()
            val ids = Mat()
            try {
                detector.detectMarkers(search, corners, ids)
                for (i in corners.indices) {
                    val c = corners[i]
                    val id = ids.get(i, 0)?.get(0)?.toInt() ?: continue
                    val raw = refineCorners(img, c, scale)
                    val pts = (0 until 4).map { k -> rotate(raw[k * 2], raw[k * 2 + 1], w, h, rotation) }
                    val box = RectF(
                        pts.minOf { it.x }, pts.minOf { it.y },
                        pts.maxOf { it.x }, pts.maxOf { it.y },
                    )
                    out += Detection(
                        value = id.toString(),
                        format = family.formatName,
                        box = box,
                        corners = pts,
                        pose = estimatePose(pts, cameraMatrix, fx, upW / 2.0, upH / 2.0),
                    )
                }
            } finally {
                corners.forEach { it.release() }
                ids.release()
            }
        }
        cameraMatrix.release()
        return out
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
            m.put(0, 0, *pts)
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
        gray?.release()
        gray = null
        small.release()
    }

    companion object {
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
