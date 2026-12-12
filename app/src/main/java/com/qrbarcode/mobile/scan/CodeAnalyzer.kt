package com.qrbarcode.mobile.scan

import android.graphics.Bitmap
import android.graphics.Matrix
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
    private val onResult: (FrameResult) -> Unit,
) : ImageAnalysis.Analyzer {
    /** The barcode reader for the enabled formats; null when no barcode format is enabled. */
    @Volatile
    var scanner: BarcodeScanner? = null

    @Volatile
    var families: List<FiducialFamily> = emptyList()

    /** Formats for the second reader (see [ZxingReader.cameraFormats]); empty: it doesn't run. */
    @Volatile
    var secondReaderFormats: Set<String> = emptySet()

    @Volatile
    var readInverted: Boolean = true

    @Volatile
    var focalRatio: Double = FiducialDetector.DEFAULT_FOCAL_RATIO

    @Volatile
    var closed = false

    /** Snapshot frames with more codes than this (the MAX frame's count). MAX_VALUE: never. */
    @Volatile
    var snapshotAbove: Int = Int.MAX_VALUE

    private var lastSnapshotNanos = 0L

    private val fiducials = FiducialDetector()
    private val gridSizer = GridSizer()
    private val zxing = ZxingReader()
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
        val useFiducials = fams.isNotEmpty() && (OpenCvState.ready || AprilTagNative.ready)
        if (useFiducials) {
            try {
                fiducials.loadFrame(imageProxy.planes[0], imageProxy.width, imageProxy.height)
            } catch (t: Throwable) {
                // ignore; this frame just won't have tags
            }
        }

        // ML Kit works asynchronously while tags are detected on this thread.
        val task = try {
            scanner?.process(InputImage.fromMediaImage(media, rotation))
        } catch (t: Throwable) {
            null // e.g. the reader was just closed for a format change
        }

        val tags = if (useFiducials) {
            try {
                fiducials.detect(fams, rotation, focalRatio)
            } catch (t: Throwable) {
                emptyList()
            }
        } else {
            emptyList()
        }

        // Wait here (the analysis thread) so the frame is still open for measuring code grids
        // and taking a snapshot.
        var snapshot: Bitmap? = null
        val codes = try {
            // The second reader runs while ML Kit is still working, within its time budget.
            val zxFormats = secondReaderFormats
            val second = if (zxFormats.isNotEmpty() && zxing.due(SystemClock.elapsedRealtimeNanos())) {
                zxing.read(imageProxy, zxFormats, readInverted)
            } else {
                emptyList()
            }
            val primary = try {
                if (task == null) emptyList() else Tasks.await(task).mapNotNull { it.toDetection() }
            } catch (t: Throwable) {
                emptyList()
            }
            val found = try {
                gridSizer.measure(mergeReads(primary, second).filter { it.plausible }, imageProxy, rotation)
            } catch (t: Throwable) {
                emptyList()
            }
            if (found.size + tags.size > snapshotAbove && now - lastSnapshotNanos > SNAPSHOT_INTERVAL_NANOS) {
                lastSnapshotNanos = now
                snapshot = try {
                    upright(imageProxy.toBitmap(), rotation)
                } catch (t: Throwable) {
                    null
                }
            }
            found
        } finally {
            imageProxy.close()
        }
        val result = FrameResult(codes + tags, upW, upH, captured, snapshot)
        main.post { if (!closed) onResult(result) }
    }

    private fun upright(bitmap: Bitmap, rotation: Int): Bitmap =
        if (rotation % 360 == 0) bitmap
        else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)

    private companion object {
        const val SNAPSHOT_INTERVAL_NANOS = 300_000_000L
    }

    fun release() {
        closed = true
    }

    /** Frees native buffers. Call on the analysis thread once no more frames will arrive. */
    fun releaseNative() {
        fiducials.release()
    }
}
