package com.qrbarcode.mobile.util

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.qrbarcode.mobile.data.FiducialFamily
import com.qrbarcode.mobile.data.TagEngine
import com.qrbarcode.mobile.scan.AprilTagNative
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.objdetect.Objdetect
import java.nio.charset.StandardCharsets

/** Renders codes (QR, 1D/2D barcodes and fiducial tags) to bitmaps. */
object CodeImage {
    private val zxingFormats = mapOf(
        "QR_CODE" to BarcodeFormat.QR_CODE,
        "AZTEC" to BarcodeFormat.AZTEC,
        "CODABAR" to BarcodeFormat.CODABAR,
        "CODE_39" to BarcodeFormat.CODE_39,
        "CODE_93" to BarcodeFormat.CODE_93,
        "CODE_128" to BarcodeFormat.CODE_128,
        "DATA_MATRIX" to BarcodeFormat.DATA_MATRIX,
        "EAN_8" to BarcodeFormat.EAN_8,
        "EAN_13" to BarcodeFormat.EAN_13,
        "ITF" to BarcodeFormat.ITF,
        "PDF417" to BarcodeFormat.PDF_417,
        "UPC_A" to BarcodeFormat.UPC_A,
        "UPC_E" to BarcodeFormat.UPC_E,
    )

    private val linear = setOf(
        BarcodeFormat.CODABAR, BarcodeFormat.CODE_39, BarcodeFormat.CODE_93, BarcodeFormat.CODE_128,
        BarcodeFormat.EAN_8, BarcodeFormat.EAN_13, BarcodeFormat.ITF, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E,
    )

    /** Encodes [content] in [format]. Throws if the content is not valid for that format. */
    fun encode(content: String, format: String): Bitmap {
        FiducialFamily.fromFormat(format)?.let { return fiducial(it, content.trim().toInt()) }
        val fmt = zxingFormats[format] ?: BarcodeFormat.QR_CODE
        val oneD = fmt in linear
        val (w, h) = when {
            oneD -> 1000 to 400
            fmt == BarcodeFormat.PDF_417 -> 1000 to 400
            else -> 800 to 800
        }
        val hints = mutableMapOf<EncodeHintType, Any>(EncodeHintType.MARGIN to if (oneD) 10 else 2)
        if (!StandardCharsets.ISO_8859_1.newEncoder().canEncode(content)) {
            hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
        }
        if (fmt == BarcodeFormat.QR_CODE) hints[EncodeHintType.ERROR_CORRECTION] = ErrorCorrectionLevel.M
        val matrix = MultiFormatWriter().encode(content, fmt, w, h, hints)
        val mw = matrix.width
        val mh = matrix.height
        val pixels = IntArray(mw * mh)
        for (y in 0 until mh) {
            val offset = y * mw
            for (x in 0 until mw) pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(pixels, mw, mh, Bitmap.Config.ARGB_8888)
    }

    /** Like [encode] but falls back to a QR code when the content can't be drawn in the original format. */
    fun encodeOrQr(content: String, format: String): Bitmap? = try {
        encode(content, format)
    } catch (e: Throwable) {
        try {
            encode(content, "QR_CODE")
        } catch (e2: Throwable) {
            null
        }
    }

    fun fiducial(family: FiducialFamily, id: Int): Bitmap {
        require(id in 0 until family.size) { "ID must be between 0 and ${family.size - 1}" }
        if (family.engine == TagEngine.APRILTAG) {
            // Drawn from the family's own code table, in the official orientation.
            return AprilTagNative.render(family.code, id, modulePx = 48)
                ?: error("AprilTag support is not available on this device")
        }
        check(OpenCvState.ready) { "OpenCV is not available" }
        val marker = Mat()
        val padded = Mat()
        try {
            Objdetect.generateImageMarker(Objdetect.getPredefinedDictionary(family.code), id, 480, marker, 1)
            val border = 60
            Core.copyMakeBorder(marker, padded, border, border, border, border, Core.BORDER_CONSTANT, Scalar(255.0))
            val bmp = Bitmap.createBitmap(padded.cols(), padded.rows(), Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(padded, bmp)
            return bmp
        } finally {
            marker.release()
            padded.release()
        }
    }
}
