package com.qrbarcode.mobile.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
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
    /**
     * Returns the upright picture with every code found, in that picture's coordinates,
     * or null if the picture could not be opened.
     */
    suspend fun scan(context: Context, uri: Uri, formats: Set<String>, families: Collection<FiducialFamily>): MaxFrame? {
        val bitmap = withContext(Dispatchers.IO) { decodeUpright(context, uri) } ?: return null
        val image = InputImage.fromBitmap(bitmap, 0)

        val scanner = BarcodeScanning.getClient()
        val codes = try {
            scanner.process(image).await().mapNotNull { it.toDetection() }.filter { it.format in formats }
        } catch (e: Exception) {
            emptyList()
        } finally {
            scanner.close()
        }
        val (more, tags) = withContext<Pair<List<Detection>, List<Detection>>>(Dispatchers.Default) {
            ZxingReader.readStill(bitmap, formats).filter { it.format in formats } to
                if (families.isEmpty()) emptyList() else detectTags(bitmap, families)
        }
        val found = (codes + more).filter { it.plausible }.distinctBy { it.format to it.value } +
            tags.distinctBy { it.format to it.value }
        return MaxFrame(bitmap, bitmap.width, bitmap.height, found)
    }

    /** Decodes the picture at most [maxSide] pixels on its long side, turned upright per its EXIF data. */
    private fun decodeUpright(context: Context, uri: Uri, maxSide: Int = 2400): Bitmap? {
        val bitmap = decodeSampled(context, uri, maxSide) ?: return null
        val orientation = try {
            context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
            else -> return bitmap
        }
        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
        } catch (e: Exception) {
            bitmap
        }
    }

    private fun decodeSampled(context: Context, uri: Uri, maxSide: Int): Bitmap? = try {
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
