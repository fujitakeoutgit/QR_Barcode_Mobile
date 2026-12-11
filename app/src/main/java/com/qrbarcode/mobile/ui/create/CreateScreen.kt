package com.qrbarcode.mobile.ui.create

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qrbarcode.mobile.ui.common.MenuButton
import com.qrbarcode.mobile.ui.theme.appBarColors

enum class CreateKind(
    val label: String,
    val icon: ImageVector,
    /** null = QR code content type; otherwise the barcode format to draw. */
    val barcodeFormat: String? = null,
    val hint: String = "",
    val numeric: Boolean = false,
) {
    CLIPBOARD("Content from clipboard", Icons.Outlined.ContentPaste),
    URL("URL", Icons.Outlined.Link),
    TEXT("Text", Icons.Outlined.Title),
    CONTACT("Contact", Icons.Outlined.Person),
    EMAIL("Email", Icons.Outlined.Email),
    SMS("SMS", Icons.Outlined.Sms),
    GEO("Geo", Icons.Outlined.Place),
    PHONE("Phone", Icons.Outlined.Phone),
    CALENDAR("Calendar", Icons.Outlined.CalendarMonth),
    WIFI("Wifi", Icons.Outlined.Wifi),

    EAN_13("EAN-13", Icons.Outlined.ViewWeek, "EAN_13", "12 or 13 digits", true),
    EAN_8("EAN-8", Icons.Outlined.ViewWeek, "EAN_8", "7 or 8 digits", true),
    UPC_A("UPC-A", Icons.Outlined.ViewWeek, "UPC_A", "11 or 12 digits", true),
    UPC_E("UPC-E", Icons.Outlined.ViewWeek, "UPC_E", "7 or 8 digits, starting with 0 or 1", true),
    CODE_128("Code 128", Icons.Outlined.ViewWeek, "CODE_128", "Letters, digits and symbols (ASCII)"),
    CODE_39("Code 39", Icons.Outlined.ViewWeek, "CODE_39", "A–Z, 0–9, space and - . \$ / + %"),
    CODE_93("Code 93", Icons.Outlined.ViewWeek, "CODE_93", "A–Z, 0–9, space and - . \$ / + %"),
    CODABAR("Codabar", Icons.Outlined.ViewWeek, "CODABAR", "Digits and - \$ : / . +", false),
    ITF("ITF", Icons.Outlined.ViewWeek, "ITF", "An even number of digits", true),
    DATA_MATRIX("Data Matrix", Icons.Outlined.QrCode2, "DATA_MATRIX", "Any text"),
    AZTEC("Aztec", Icons.Outlined.QrCode2, "AZTEC", "Any text"),
    PDF417("PDF417", Icons.Outlined.ViewWeek, "PDF417", "Any text"),

    FIDUCIAL("ArUco / AprilTag", Icons.Outlined.ViewInAr, "FIDUCIAL");

    val isQr get() = barcodeFormat == null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateScreen(onOpenDrawer: () -> Unit, onSelect: (CreateKind) -> Unit) {
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Create") },
                navigationIcon = { MenuButton(onOpenDrawer) },
                colors = appBarColors(),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp),
        ) {
            item { Section("Create QR", CreateKind.entries.filter { it.isQr }, onSelect) }
            item { Section("Create Barcode", CreateKind.entries.filter { !it.isQr && it != CreateKind.FIDUCIAL }, onSelect) }
            item { Section("Create Fiducial Tag", listOf(CreateKind.FIDUCIAL), onSelect) }
        }
    }
}

@Composable
private fun Section(title: String, kinds: List<CreateKind>, onSelect: (CreateKind) -> Unit) {
    Column {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 12.dp),
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.padding(horizontal = 10.dp),
        ) {
            Column {
                kinds.forEachIndexed { i, kind ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                            .clickable { onSelect(kind) }
                            .padding(horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(kind.icon, null, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(28.dp))
                        Text(kind.label, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    if (i != kinds.lastIndex) HorizontalDivider()
                }
            }
        }
    }
}
