package com.qrbarcode.mobile.scan

import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.RectF
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import com.qrbarcode.mobile.data.BarcodeFormats
import com.qrbarcode.mobile.data.Formats1D
import zxingcpp.BarcodeReader
import kotlin.math.hypot
import kotlin.math.max

/**
 * The second barcode reader (zxing-cpp). It reads the formats ML Kit can't (Micro QR, rMQR,
 * DataBar, MaxiCode, DX film edge), light-on-dark codes, and re-reads 1D barcodes as a check.
 *
 * Camera frames are read on a time budget: after a read that took t, the next one waits at
 * least [BUDGET_FACTOR] x t, so it never takes more than about a quarter of the analysis time.
 * Not thread safe: use from the analysis thread only.
 */
class ZxingReader {
    private var reader: BarcodeReader? = null
    private var unavailable = false
    private var configured: Pair<Set<String>, Boolean>? = null
    private var lastEndNanos = 0L
    private var lastDurationNanos = 0L
    private var runs = 0

    /** Whether the time budget allows a read now. */
    fun due(nowNanos: Long): Boolean = nowNanos - lastEndNanos >= lastDurationNanos * BUDGET_FACTOR

    /** Reads a camera frame for [formats] (format names). Results are in upright frame coordinates. */
    fun read(image: ImageProxy, formats: Set<String>, inverted: Boolean): List<Detection> {
        val r = readerFor(formats, inverted) ?: return emptyList()
        // Looking for rotated (vertical) 1D barcodes triples the cost, so only every other read does.
        r.options.tryRotate = runs % 2 == 1
        val start = SystemClock.elapsedRealtimeNanos()
        val results = try {
            r.read(image)
        } catch (t: Throwable) {
            emptyList()
        }
        val end = SystemClock.elapsedRealtimeNanos()
        lastDurationNanos = end - start
        lastEndNanos = end
        runs++
        return results.mapNotNull { it.toDetection() }
    }

    private fun readerFor(formats: Set<String>, inverted: Boolean): BarcodeReader? {
        if (unavailable || formats.isEmpty()) return null
        val key = formats to inverted
        reader?.let { if (configured == key) return it }
        val zxFormats = formats.mapNotNull { zxingFormat(it) }.toSet()
        if (zxFormats.isEmpty()) return null
        return try {
            val r = reader ?: BarcodeReader().also { reader = it }
            r.options = BarcodeReader.Options(
                formats = zxFormats,
                tryHarder = false,
                tryRotate = false,
                tryInvert = inverted,
                tryDownscale = true,
                textMode = BarcodeReader.TextMode.HRI,
            )
            configured = key
            r
        } catch (t: Throwable) {
            Log.e("ZxingReader", "zxing-cpp unavailable", t)
            unavailable = true
            null
        }
    }

    companion object {
        private const val BUDGET_FACTOR = 3

        /**
         * Formats the second reader looks for in camera frames: those only it can read, the enabled
         * 1D formats (as a cross-check against misreads), and, when [inverted] is on, the enabled
         * 2D formats (ML Kit often misses light-on-dark codes).
         */
        fun cameraFormats(enabled: Set<String>, inverted: Boolean): Set<String> = enabled.filter { name ->
            val info = BarcodeFormats.info(name) ?: return@filter false
            !info.mlKit || name in Formats1D.ONE_D || inverted
        }.toSet()

        /** Reads a still image as thoroughly as possible: rotated, inverted and downscaled tries. */
        fun readStill(bitmap: Bitmap, formats: Set<String>): List<Detection> {
            val zxFormats = formats.mapNotNull { zxingFormat(it) }.toSet()
            if (zxFormats.isEmpty()) return emptyList()
            return try {
                val r = BarcodeReader(
                    BarcodeReader.Options(
                        formats = zxFormats,
                        tryHarder = true,
                        tryRotate = true,
                        tryInvert = true,
                        tryDownscale = true,
                        textMode = BarcodeReader.TextMode.HRI,
                    )
                )
                r.read(bitmap).mapNotNull { it.toDetection() }
            } catch (t: Throwable) {
                emptyList()
            }
        }

        private fun zxingFormat(name: String): BarcodeReader.Format? = when (name) {
            "PDF417" -> BarcodeReader.Format.PDF_417
            else -> BarcodeReader.Format.entries.firstOrNull { it.name == name && it != BarcodeReader.Format.NONE }
        }

        private fun formatName(f: BarcodeReader.Format): String = when (f) {
            BarcodeReader.Format.PDF_417 -> "PDF417"
            else -> f.name
        }

        private fun BarcodeReader.Result.toDetection(): Detection? {
            val v = text ?: return null
            if (v.isEmpty() || error != null || format == BarcodeReader.Format.NONE) return null
            val p = position
            val corners = listOf(p.topLeft, p.topRight, p.bottomRight, p.bottomLeft).map { PointF(it.x.toFloat(), it.y.toFloat()) }
            val box = RectF(corners.minOf { it.x }, corners.minOf { it.y }, corners.maxOf { it.x }, corners.maxOf { it.y })
            return Detection(value = v, format = formatName(format), box = box, corners = corners)
        }
    }
}

/**
 * Combines the main reader's results with the second reader's. A second-reader result on the
 * same spot as a main one is dropped; for 1D barcodes it is kept as a vote instead, so agreement
 * confirms the code sooner and disagreement holds it back. Others are added as new codes.
 */
fun mergeReads(primary: List<Detection>, secondary: List<Detection>): List<Detection> {
    if (secondary.isEmpty()) return primary
    val out = primary.toMutableList()
    for (z in secondary) {
        val zb = z.box ?: continue
        val i = out.indexOfFirst { m -> m.box?.let { sameSpot(it, zb) } == true }
        if (i < 0) {
            out += z
            continue
        }
        val m = out[i]
        if (m.format in Formats1D.ONE_D || z.format in Formats1D.ONE_D) {
            out[i] = m.copy(alternates = m.alternates + (z.value to z.format))
        }
    }
    return out
}

private fun sameSpot(a: RectF, b: RectF): Boolean {
    val size = max(max(a.width(), a.height()), max(b.width(), b.height()))
    return hypot(a.centerX() - b.centerX(), a.centerY() - b.centerY()) < size * 0.5f
}
