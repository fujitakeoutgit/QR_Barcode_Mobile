package com.qrbarcode.mobile.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.qrbarcode.mobile.data.FiducialFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}

/** Scans a still image picked from the gallery: every barcode format, plus the given tag families. */
object ImageScanner {
    /**
     * @param formats barcode format names to accept (see BarcodeFormats.forStillImage).
     * @param families tag families to look for.
     */
    suspend fun scan(context: Context, uri: Uri, formats: Set<String>, families: Collection<FiducialFamily>): List<Detection> {
        val image = withContext(Dispatchers.IO) {
            try {
                InputImage.fromFilePath(context, uri)
            } catch (e: Exception) {
                null
            }
        } ?: return emptyList()

        val scanner = BarcodeScanning.getClient()
        val codes = try {
            scanner.process(image).await().mapNotNull { it.toDetection() }.filter { it.format in formats }
        } catch (e: Exception) {
            emptyList()
        } finally {
            scanner.close()
        }
        // The second reader and the tag detector work on a decoded copy of the picture.
        val (more, tags) = withContext<Pair<List<Detection>, List<Detection>>>(Dispatchers.Default) {
            val bitmap = decodeSampled(context, uri) ?: return@withContext emptyList<Detection>() to emptyList()
            ZxingReader.readStill(bitmap, formats).filter { it.format in formats } to
                if (families.isEmpty()) emptyList() else detectTags(bitmap, families)
        }
        return (codes + more).filter { it.plausible }.distinctBy { it.format to it.value } + tags.distinctBy { it.format to it.value }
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
        if (families.isEmpty()) return emptyList()
        val w = bitmap.width
        val h = bitmap.height
        val argb = IntArray(w * h)
        bitmap.getPixels(argb, 0, w, 0, 0, w, h)
        val gray = ByteArray(w * h) { i ->
            val p = argb[i]
            (((p shr 16 and 0xFF) * 299 + (p shr 8 and 0xFF) * 587 + (p and 0xFF) * 114) / 1000).toByte()
        }
        val detector = FiducialDetector()
        return try {
            detector.loadGray(gray, w, h)
            detector.detect(families, 0, FiducialDetector.DEFAULT_FOCAL_RATIO)
        } catch (t: Throwable) {
            emptyList()
        } finally {
            detector.release()
        }
    }
}
