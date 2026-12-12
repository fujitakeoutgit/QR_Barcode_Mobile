package com.qrbarcode.mobile.data

/**
 * A barcode format the app can read. [name] matches the format stored with scans.
 * [mlKit] formats are read by ML Kit (the main reader); the others only by zxing-cpp.
 */
data class BarcodeFormatInfo(
    val name: String,
    val label: String,
    val group: String,
    val defaultOn: Boolean = true,
    val note: String? = null,
    val mlKit: Boolean = true,
    /** Gives false reads easily: off by default and left out of Scan Image unless turned on. */
    val errorProne: Boolean = false,
)

object BarcodeFormats {
    const val GROUP_2D = "2D codes"
    const val GROUP_RETAIL = "Retail barcodes"
    const val GROUP_INDUSTRIAL = "Industrial barcodes"

    val all: List<BarcodeFormatInfo> = listOf(
        BarcodeFormatInfo("QR_CODE", "QR Code", GROUP_2D),
        BarcodeFormatInfo("MICRO_QR_CODE", "Micro QR", GROUP_2D, note = "Small QR with one corner square; parts and labels", mlKit = false),
        BarcodeFormatInfo("RMQR_CODE", "rMQR (rectangular QR)", GROUP_2D, note = "Long, thin QR for narrow spaces", mlKit = false),
        BarcodeFormatInfo("DATA_MATRIX", "Data Matrix", GROUP_2D),
        BarcodeFormatInfo("AZTEC", "Aztec", GROUP_2D, note = "Tickets and boarding passes"),
        BarcodeFormatInfo("PDF417", "PDF417", GROUP_2D, note = "IDs, boarding passes, shipping labels"),
        BarcodeFormatInfo(
            "MAXICODE", "MaxiCode", GROUP_2D, defaultOn = false, mlKit = false,
            note = "UPS labels. Only reads when the code is flat and fills much of the view",
        ),
        BarcodeFormatInfo("EAN_13", "EAN-13", GROUP_RETAIL),
        BarcodeFormatInfo("EAN_8", "EAN-8", GROUP_RETAIL),
        BarcodeFormatInfo("UPC_A", "UPC-A", GROUP_RETAIL),
        BarcodeFormatInfo("UPC_E", "UPC-E", GROUP_RETAIL),
        BarcodeFormatInfo("DATA_BAR", "GS1 DataBar", GROUP_RETAIL, note = "Produce, coupons, pharmacy", mlKit = false),
        BarcodeFormatInfo("DATA_BAR_EXPANDED", "GS1 DataBar Expanded", GROUP_RETAIL, note = "Weights, prices and dates on fresh food", mlKit = false),
        BarcodeFormatInfo(
            "DATA_BAR_LIMITED", "GS1 DataBar Limited", GROUP_RETAIL, defaultOn = false, mlKit = false, errorProne = true,
            note = "Small healthcare items. Can misread other barcodes",
        ),
        BarcodeFormatInfo("CODE_128", "Code 128", GROUP_INDUSTRIAL),
        BarcodeFormatInfo("CODE_39", "Code 39", GROUP_INDUSTRIAL),
        BarcodeFormatInfo("CODE_93", "Code 93", GROUP_INDUSTRIAL),
        BarcodeFormatInfo("CODABAR", "Codabar", GROUP_INDUSTRIAL, note = "Libraries, blood banks, shipping"),
        BarcodeFormatInfo(
            "ITF", "ITF (Interleaved 2 of 5)", GROUP_INDUSTRIAL, defaultOn = false, errorProne = true,
            note = "Cartons and logistics. Short reads often come from text, so it's off by default",
        ),
        BarcodeFormatInfo(
            "DX_FILM_EDGE", "DX film edge", GROUP_INDUSTRIAL, defaultOn = false, mlKit = false, errorProne = true,
            note = "Codes on the edge of 35 mm film",
        ),
    )

    val groups: List<String> = listOf(GROUP_2D, GROUP_RETAIL, GROUP_INDUSTRIAL)

    val defaults: Set<String> = all.filter { it.defaultOn }.map { it.name }.toSet()

    /** Formats turned on by default when the second reader was added (for existing installs). */
    val addedInV2: Set<String> = all.filter { it.defaultOn && !it.mlKit }.map { it.name }.toSet()

    fun info(name: String): BarcodeFormatInfo? = all.firstOrNull { it.name == name }

    /** Formats a single picture is scanned for: everything except error-prone ones not turned on. */
    fun forStillImage(enabled: Set<String>): Set<String> =
        all.filter { it.name in enabled || !it.errorProne }.map { it.name }.toSet()
}
