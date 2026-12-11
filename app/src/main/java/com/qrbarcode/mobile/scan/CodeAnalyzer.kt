package com.qrbarcode.mobile.scan

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.common.InputImage
import com.qrbarcode.mobile.data.FiducialFamily
import com.qrbarcode.mobile.util.OpenCvState
import kotlin.math.abs

/**
 * Runs ML Kit (QR + barcodes) and OpenCV (fiducial tags) on each camera frame.
 * [onResult] is invoked on the main thread.
 */
class CodeAnalyzer(
    private val scanner: BarcodeScanner,
    private val onResult: (FrameResult) -> Unit,
) : ImageAnalysis.Analyzer {
    @Volatile
    var families: List<FiducialFamily> = emptyList()

    @Volatile
    var focalRatio: Double = FiducialDetector.DEFAULT_FOCAL_RATIO

    @Volatile
    var closed = false

    private val fiducials = FiducialDetector()
    private val gridSizer = GridSizer()
    private val main = Handler(Looper.getMainLooper())

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val media = imageProxy.image
        if (closed || media == null) {
            imageProxy.close()
            return
        }
        // Sensor timestamps normally share the elapsedRealtime clock; fall back to "now" if not.
        val now = SystemClock.elapsedRealtimeNanos()
        val sensorTs = imageProxy.imageInfo.timestamp
        val captured = if (abs(now - sensorTs) < 1_000_000_000L && sensorTs <= now) sensorTs else now
        val rotation = imageProxy.imageInfo.rotationDegrees
        val upW = if (rotation % 180 == 0) imageProxy.width else imageProxy.height
        val upH = if (rotation % 180 == 0) imageProxy.height else imageProxy.width

        val fams = families
        val useFiducials = fams.isNotEmpty() && OpenCvState.ready
        if (useFiducials) {
            try {
                fiducials.loadFrame(imageProxy.planes[0], imageProxy.width, imageProxy.height)
            } catch (t: Throwable) {
                // ignore; this frame just won't have tags
            }
        }

        // ML Kit works asynchronously while OpenCV runs on this thread.
        val task = scanner.process(InputImage.fromMediaImage(media, rotation))

        val tags = if (useFiducials) {
            try {
                fiducials.detect(fams, rotation, focalRatio)
            } catch (t: Throwable) {
                emptyList()
            }
        } else {
            emptyList()
        }

        // Wait here (the analysis thread) so the frame is still open for measuring code grids.
        val codes = try {
            val found = Tasks.await(task).mapNotNull { it.toDetection() }
            gridSizer.measure(found, imageProxy, rotation)
        } catch (t: Throwable) {
            emptyList()
        } finally {
            imageProxy.close()
        }
        val result = FrameResult(codes + tags, upW, upH, captured)
        main.post { if (!closed) onResult(result) }
    }

    fun release() {
        closed = true
    }

    /** Frees native buffers. Call on the analysis thread once no more frames will arrive. */
    fun releaseNative() {
        fiducials.release()
    }
}
