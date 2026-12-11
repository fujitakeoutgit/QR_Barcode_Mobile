package com.qrbarcode.mobile.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.qrbarcode.mobile.data.FiducialFamily
import com.qrbarcode.mobile.util.OpenCvState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import org.opencv.objdetect.ArucoDetector
import org.opencv.objdetect.Objdetect
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}

/** Scans a still image picked from the gallery. */
object ImageScanner {
    suspend fun scan(context: Context, uri: Uri, families: Collection<FiducialFamily>): List<Detection> {
        val image = withContext(Dispatchers.IO) {
            try {
                InputImage.fromFilePath(context, uri)
            } catch (e: Exception) {
                null
            }
        } ?: return emptyList()

        val scanner = BarcodeScanning.getClient()
        val codes = try {
            scanner.process(image).await().mapNotNull { it.toDetection() }
        } catch (e: Exception) {
            emptyList()
        } finally {
            scanner.close()
        }
        val tags = if (families.isEmpty() || !OpenCvState.ready) emptyList() else withContext(Dispatchers.IO) {
            decodeSampled(context, uri)?.let { detectTags(it, families) }.orEmpty()
        }
        return (codes + tags).distinctBy { it.format to it.value }
    }

    private fun decodeSampled(context: Context, uri: Uri, maxSide: Int = 2400): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    } catch (e: Exception) {
        null
    }

    private fun detectTags(bitmap: Bitmap, families: Collection<FiducialFamily>): List<Detection> {
        if (!OpenCvState.ready || families.isEmpty()) return emptyList()
        val rgba = Mat()
        val gray = Mat()
        return try {
            val argb = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false)
            Utils.bitmapToMat(argb, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            families.flatMap { family ->
                val corners = ArrayList<Mat>()
                val ids = Mat()
                try {
                    ArucoDetector(Objdetect.getPredefinedDictionary(family.dictionaryId)).detectMarkers(gray, corners, ids)
                    (0 until ids.rows()).map { i -> Detection(ids.get(i, 0)[0].toInt().toString(), family.formatName, null) }
                } finally {
                    corners.forEach { it.release() }
                    ids.release()
                }
            }
        } catch (t: Throwable) {
            emptyList()
        } finally {
            rgba.release()
            gray.release()
        }
    }
}
