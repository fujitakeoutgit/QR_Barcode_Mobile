package com.qrbarcode.mobile.data

/** A barcode format the camera reader can look for. [name] matches the format stored with scans. */
data class BarcodeFormatInfo(
    val name: String,
    val label: String,
    val group: String,
    val defaultOn: Boolean = true,
    val note: String? = null,
)

object BarcodeFormats {
    const val GROUP_2D = "2D codes"
    const val GROUP_RETAIL = "Retail barcodes"
    const val GROUP_INDUSTRIAL = "Industrial barcodes"

    val all: List<BarcodeFormatInfo> = listOf(
        BarcodeFormatInfo("QR_CODE", "QR Code", GROUP_2D),
        BarcodeFormatInfo("DATA_MATRIX", "Data Matrix", GROUP_2D),
        BarcodeFormatInfo("AZTEC", "Aztec", GROUP_2D),
        BarcodeFormatInfo("PDF417", "PDF417", GROUP_2D, note = "IDs, boarding passes, shipping labels"),
        BarcodeFormatInfo("EAN_13", "EAN-13", GROUP_RETAIL),
        BarcodeFormatInfo("EAN_8", "EAN-8", GROUP_RETAIL),
        BarcodeFormatInfo("UPC_A", "UPC-A", GROUP_RETAIL),
        BarcodeFormatInfo("UPC_E", "UPC-E", GROUP_RETAIL),
        BarcodeFormatInfo("CODE_128", "Code 128", GROUP_INDUSTRIAL),
        BarcodeFormatInfo("CODE_39", "Code 39", GROUP_INDUSTRIAL),
        BarcodeFormatInfo("CODE_93", "Code 93", GROUP_INDUSTRIAL),
        BarcodeFormatInfo("CODABAR", "Codabar", GROUP_INDUSTRIAL, note = "Libraries, blood banks, shipping"),
        BarcodeFormatInfo(
            "ITF", "ITF (Interleaved 2 of 5)", GROUP_INDUSTRIAL, defaultOn = false,
            note = "Cartons and logistics. Short reads often come from text, so it's off by default",
        ),
    )

    val groups: List<String> = listOf(GROUP_2D, GROUP_RETAIL, GROUP_INDUSTRIAL)

    val defaults: Set<String> = all.filter { it.defaultOn }.map { it.name }.toSet()
}
