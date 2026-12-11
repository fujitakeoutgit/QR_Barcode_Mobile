package com.qrbarcode.mobile.scan

import android.graphics.RectF
import androidx.camera.core.ImageProxy
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min
import com.google.zxing.aztec.decoder.Decoder as AztecDecoder
import com.google.zxing.aztec.detector.Detector as AztecDetector
import com.google.zxing.datamatrix.decoder.Decoder as DataMatrixDecoder
import com.google.zxing.datamatrix.detector.Detector as DataMatrixDetector
import com.google.zxing.qrcode.decoder.Decoder as QrDecoder
import com.google.zxing.qrcode.detector.Detector as QrDetector

/**
 * Measures the module grid of 2D codes (e.g. "21×21 (v1)" for a version 1 QR code).
 * ML Kit doesn't report it, so the code's area of the frame is re-read with ZXing, and the
 * size is only trusted when ZXing decodes the same value. Results are cached per code.
 */
class GridSizer {
    private val cache = ConcurrentHashMap<String, String>()
    private val attempts = ConcurrentHashMap<String, Int>()
    private var luma = ByteArray(0)

    /** The cached size of a code, if it has been measured. */
    fun cached(format: String, value: String): String? = cache[key(format, value)]

    /**
     * Measures codes in [detections] that need it, at most [maxPerFrame] per frame.
     */
    fun measure(detections: List<Detection>, image: ImageProxy, rotation: Int, maxPerFrame: Int = 2): List<Detection> {
        var budget = maxPerFrame
        var loaded = false
        return detections.map { d ->
            if (d.format !in MEASURED) return@map d
            val k = key(d.format, d.value)
            cache[k]?.let { return@map d.copy(grid = it) }
            val box = d.box ?: return@map d
            if (budget <= 0 || (attempts[k] ?: 0) >= MAX_ATTEMPTS) return@map d
            budget--
            attempts[k] = (attempts[k] ?: 0) + 1
            if (!loaded) {
                load(image)
                loaded = true
            }
            val size = try {
                read(d, box, image.width, image.height, rowStride = image.planes[0].rowStride, rotation = rotation)
            } catch (t: Throwable) {
                null
            }
            if (size != null) {
                cache[k] = size
                d.copy(grid = size)
            } else {
                d
            }
        }
    }

    fun clear() {
        cache.clear()
        attempts.clear()
    }

    private fun load(image: ImageProxy) {
        val plane = image.planes[0]
        val buf = plane.buffer
        val need = plane.rowStride * image.height
        if (luma.size != need) luma = ByteArray(need)
        buf.rewind()
        buf.get(luma, 0, min(buf.remaining(), need))
        buf.rewind()
    }

    private fun read(d: Detection, upright: RectF, w: Int, h: Int, rowStride: Int, rotation: Int): String? {
        // Upright box -> raw sensor-frame box, with a margin for the quiet zone.
        val raw = toRaw(upright, w, h, rotation)
        val margin = max(raw.width(), raw.height()) * 0.12f
        val left = (raw.left - margin).toInt().coerceIn(0, w - 1)
        val top = (raw.top - margin).toInt().coerceIn(0, h - 1)
        val right = (raw.right + margin).toInt().coerceIn(left + 1, w)
        val bottom = (raw.bottom + margin).toInt().coerceIn(top + 1, h)
        if (right - left < 16 || bottom - top < 16) return null
        val source = PlanarYUVLuminanceSource(luma, rowStride, h, left, top, right - left, bottom - top, false)
        val matrix = BinaryBitmap(HybridBinarizer(source)).blackMatrix
        val hints = mapOf(DecodeHintType.TRY_HARDER to true)
        return when (d.format) {
            "QR_CODE" -> {
                val bits = QrDetector(matrix).detect(hints).bits
                if (!same(QrDecoder().decode(bits, hints).text, d.value)) return null
                val n = bits.width
                "$n×$n (v${(n - 17) / 4})"
            }
            "DATA_MATRIX" -> {
                val bits = DataMatrixDetector(matrix).detect().bits
                if (!same(DataMatrixDecoder().decode(bits).text, d.value)) return null
                dims(bits)
            }
            "AZTEC" -> {
                val r = AztecDetector(matrix).detect(false)
                if (!same(AztecDecoder().decode(r).text, d.value)) return null
                dims(r.bits)
            }
            else -> null
        }
    }

    private fun dims(bits: BitMatrix) = "${bits.height}×${bits.width}"

    private fun same(a: String?, b: String) = a != null && a.trim() == b.trim()

    private fun key(format: String, value: String) = "$format\n$value"

    private companion object {
        val MEASURED = setOf("QR_CODE", "DATA_MATRIX", "AZTEC")
        const val MAX_ATTEMPTS = 20

        /** Inverse of [FiducialDetector.rotate]: upright coordinates back to the raw frame. */
        fun toRaw(r: RectF, w: Int, h: Int, rotation: Int): RectF {
            val pts = listOf(r.left to r.top, r.right to r.top, r.right to r.bottom, r.left to r.bottom).map { (x, y) ->
                when (rotation) {
                    90 -> y to (h - x)
                    180 -> (w - x) to (h - y)
                    270 -> (w - y) to x
                    else -> x to y
                }
            }
            return RectF(pts.minOf { it.first }, pts.minOf { it.second }, pts.maxOf { it.first }, pts.maxOf { it.second })
        }
    }
}
