package com.qrbarcode.mobile.ui.scan

import android.hardware.camera2.CameraCharacteristics
import android.util.Log
import android.util.Size
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.qrbarcode.mobile.scan.ZxingReader
import com.qrbarcode.mobile.scan.barcodeScannerFor
import com.qrbarcode.mobile.data.FiducialFamily
import com.qrbarcode.mobile.scan.CodeAnalyzer
import com.qrbarcode.mobile.scan.FiducialDetector
import com.qrbarcode.mobile.scan.FrameResult
import java.util.concurrent.Executors

/**
 * Camera preview + frame analysis. The camera is bound to the current navigation entry's
 * lifecycle, so it closes as soon as another screen is shown.
 */
@Composable
fun CameraPreview(
    modifier: Modifier,
    torchOn: Boolean,
    fiducialFamilies: List<FiducialFamily>,
    /** Barcode format names to read (see BarcodeFormats). */
    barcodeFormats: Set<String>,
    /** Also look for light-on-dark codes with the second reader. */
    readInverted: Boolean,
    /** Analyze frames at a higher resolution: reads smaller codes, at a lower frame rate. */
    highRes: Boolean,
    /** Ask for a frame snapshot when a frame has more codes than this (MAX_VALUE: never). */
    snapshotAbove: Int,
    onCamera: (Camera?) -> Unit,
    onFrame: (FrameResult) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnFrame by rememberUpdatedState(onFrame)
    val latestOnCamera by rememberUpdatedState(onCamera)
    var camera by remember { mutableStateOf<Camera?>(null) }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val analyzer = remember { CodeAnalyzer { latestOnFrame(it) } }

    SideEffect {
        analyzer.families = fiducialFamilies
        analyzer.snapshotAbove = snapshotAbove
        analyzer.readInverted = readInverted
        analyzer.secondReaderFormats = ZxingReader.cameraFormats(barcodeFormats, readInverted)
    }

    // One analysis thread for the life of the preview, so rebinding (e.g. for a resolution
    // change) never has two threads using the analyzer's native buffers.
    val executor = remember { Executors.newSingleThreadExecutor() }
    // Registered before the binding effect so it is disposed after it.
    DisposableEffect(Unit) {
        onDispose {
            analyzer.release()
            executor.execute { analyzer.releaseNative() }
            executor.shutdown()
        }
    }

    // A barcode reader for just the enabled formats: fewer formats read faster and misread less.
    DisposableEffect(barcodeFormats) {
        val scanner = barcodeScannerFor(barcodeFormats)
        analyzer.scanner = scanner
        onDispose {
            if (analyzer.scanner === scanner) analyzer.scanner = null
            // Closed on the analysis thread, after any frame still using it.
            if (scanner != null) {
                try {
                    executor.execute { scanner.close() }
                } catch (e: Exception) {
                    scanner.close()
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner, highRes) {
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var disposed = false

        future.addListener({
            if (disposed) return@addListener
            val p = try {
                future.get()
            } catch (e: Exception) {
                Log.e("CameraPreview", "Camera provider unavailable", e)
                return@addListener
            }
            provider = p
            val aspect = AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
            val preview = Preview.Builder()
                .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(aspect).build())
                .build()
            preview.setSurfaceProvider(previewView.surfaceProvider)
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setAspectRatioStrategy(aspect)
                        .setResolutionStrategy(
                            ResolutionStrategy(
                                if (highRes) Size(1920, 1440) else Size(1280, 960),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                        )
                        .build()
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(executor, analyzer)
            try {
                p.unbindAll()
                val cam = p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                analyzer.focalRatio = focalRatio(cam) ?: FiducialDetector.DEFAULT_FOCAL_RATIO
                camera = cam
                latestOnCamera(cam)
            } catch (e: Exception) {
                Log.e("CameraPreview", "Could not bind camera", e)
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed = true
            provider?.unbindAll()
            camera = null
            latestOnCamera(null)
        }
    }

    LaunchedEffect(camera, torchOn) {
        camera?.let { if (it.cameraInfo.hasFlashUnit()) it.cameraControl.enableTorch(torchOn) }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

/** Focal length divided by the sensor's long side, used for tag pose estimation. */
@androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
private fun focalRatio(camera: Camera): Double? = try {
    val info = Camera2CameraInfo.from(camera.cameraInfo)
    val focal = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
    val size = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
    if (focal == null || size == null || focal <= 0f) null
    else (focal / maxOf(size.width, size.height)).toDouble().takeIf { it in 0.3..3.0 }
} catch (e: Exception) {
    null
}
