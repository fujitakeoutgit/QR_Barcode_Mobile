package com.qrbarcode.mobile.scan

import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.RectF
import com.google.mlkit.vision.barcode.common.Barcode

/** One projected axis of a tag's 3D pose. axis: 0 = X (red), 1 = Y (green), 2 = Z (blue). */
data class AxisTip(val axis: Int, val point: PointF, val depth: Float)

/** A tag's pose projected into (upright) image coordinates. */
data class Pose(val origin: PointF, val originDepth: Float, val tips: List<AxisTip>)

/** A code found in a frame. Geometry is in upright image coordinates. */
data class Detection(
    val value: String,
    val format: String,
    val box: RectF?,
    val corners: List<PointF>? = null,
    val pose: Pose? = null,
    /** Module grid size for 2D codes, e.g. "21×21 (v1)", when it could be measured. */
    val grid: String? = null,
    /** Other reads of the same code (value, format), e.g. from the second reader; used as votes. */
    val alternates: List<Pair<String, String>> = emptyList(),
) {
    /**
     * Filters out reads that are too short to trust for formats that easily read noise or text
     * as a valid code.
     */
    val plausible: Boolean
        get() = when (format) {
            "ITF" -> value.length >= 6
            "CODABAR" -> value.length >= 5
            "CODE_39", "CODE_93" -> value.length >= 3
            else -> true
        }
}

/**
 * @param timestampNanos when the frame was captured, in [android.os.SystemClock.elapsedRealtimeNanos] time.
 */
data class FrameResult(
    val detections: List<Detection>,
    val imageWidth: Int,
    val imageHeight: Int,
    val timestampNanos: Long,
    /** An upright copy of the frame, when it may beat the session's MAX frame. */
    val snapshot: Bitmap? = null,
)

fun barcodeFormatName(format: Int): String = when (format) {
    Barcode.FORMAT_QR_CODE -> "QR_CODE"
    Barcode.FORMAT_AZTEC -> "AZTEC"
    Barcode.FORMAT_CODABAR -> "CODABAR"
    Barcode.FORMAT_CODE_39 -> "CODE_39"
    Barcode.FORMAT_CODE_93 -> "CODE_93"
    Barcode.FORMAT_CODE_128 -> "CODE_128"
    Barcode.FORMAT_DATA_MATRIX -> "DATA_MATRIX"
    Barcode.FORMAT_EAN_8 -> "EAN_8"
    Barcode.FORMAT_EAN_13 -> "EAN_13"
    Barcode.FORMAT_ITF -> "ITF"
    Barcode.FORMAT_PDF417 -> "PDF417"
    Barcode.FORMAT_UPC_A -> "UPC_A"
    Barcode.FORMAT_UPC_E -> "UPC_E"
    else -> "UNKNOWN"
}

/** ML Kit's constant for a format name, or null if ML Kit can't read it. */
fun mlKitFormat(name: String): Int? = when (name) {
    "QR_CODE" -> Barcode.FORMAT_QR_CODE
    "AZTEC" -> Barcode.FORMAT_AZTEC
    "CODABAR" -> Barcode.FORMAT_CODABAR
    "CODE_39" -> Barcode.FORMAT_CODE_39
    "CODE_93" -> Barcode.FORMAT_CODE_93
    "CODE_128" -> Barcode.FORMAT_CODE_128
    "DATA_MATRIX" -> Barcode.FORMAT_DATA_MATRIX
    "EAN_8" -> Barcode.FORMAT_EAN_8
    "EAN_13" -> Barcode.FORMAT_EAN_13
    "ITF" -> Barcode.FORMAT_ITF
    "PDF417" -> Barcode.FORMAT_PDF417
    "UPC_A" -> Barcode.FORMAT_UPC_A
    "UPC_E" -> Barcode.FORMAT_UPC_E
    else -> null
}

/** An ML Kit reader for [formats] (format names), or null when none of them is readable. */
fun barcodeScannerFor(formats: Collection<String>): com.google.mlkit.vision.barcode.BarcodeScanner? {
    val ids = formats.mapNotNull { mlKitFormat(it) }.distinct()
    if (ids.isEmpty()) return null
    val options = com.google.mlkit.vision.barcode.BarcodeScannerOptions.Builder()
        .setBarcodeFormats(ids.first(), *ids.drop(1).toIntArray())
        .build()
    return com.google.mlkit.vision.barcode.BarcodeScanning.getClient(options)
}

fun Barcode.toDetection(): Detection? {
    val v = rawValue ?: displayValue ?: return null
    if (v.isEmpty()) return null
    return Detection(
        value = v,
        format = barcodeFormatName(format),
        box = boundingBox?.let { RectF(it) },
        corners = cornerPoints?.takeIf { it.size == 4 }?.map { PointF(it.x.toFloat(), it.y.toFloat()) },
    )
}
