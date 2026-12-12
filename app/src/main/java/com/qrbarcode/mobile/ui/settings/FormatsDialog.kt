package com.qrbarcode.mobile.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.qrbarcode.mobile.data.AppSettings
import com.qrbarcode.mobile.data.BarcodeFormats
import com.qrbarcode.mobile.data.FiducialFamily
import com.qrbarcode.mobile.data.TagEngine
import com.qrbarcode.mobile.scan.AprilTagNative
import com.qrbarcode.mobile.ui.theme.appBarColors
import com.qrbarcode.mobile.util.OpenCvState

private sealed interface FormatRow {
    data class Header(val title: String, val subtitle: String?, val key: String) : FormatRow
    data class Item(
        val key: String,
        val label: String,
        val note: String?,
        val checked: Boolean,
        val enabled: Boolean,
        val onToggle: () -> Unit,
    ) : FormatRow
}

/** Full-screen list of every barcode format and tag family, each with its own switch. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormatsDialog(
    s: AppSettings,
    tagsAvailable: Boolean,
    update: ((AppSettings) -> AppSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val tagsOn = s.fiducialsEnabled && tagsAvailable
    val rows = buildList {
        add(FormatRow.Header("Reading", null, "h-reading"))
        add(
            FormatRow.Item(
                "read-inverted",
                "Read inverted codes",
                "Light codes on a dark background. Uses the second reader, a little more work per frame",
                s.readInverted,
                enabled = true,
            ) { update { it.copy(readInverted = !it.readInverted) } },
        )
        for (group in BarcodeFormats.groups) {
            add(FormatRow.Header(group, null, "h-$group"))
            for (f in BarcodeFormats.all.filter { it.group == group }) {
                add(
                    FormatRow.Item("b-${f.name}", f.label, f.note, f.name in s.barcodeFormats, enabled = true) {
                        update { st ->
                            st.copy(barcodeFormats = if (f.name in st.barcodeFormats) st.barcodeFormats - f.name else st.barcodeFormats + f.name)
                        }
                    },
                )
            }
        }
        for (engine in TagEngine.entries) {
            val available = when (engine) {
                TagEngine.APRILTAG -> AprilTagNative.ready
                TagEngine.ARUCO -> OpenCvState.ready
            }
            val title = if (engine == TagEngine.APRILTAG) "AprilTag" else "ArUco"
            val subtitle = when {
                !available -> "Not available on this device"
                !s.fiducialsEnabled -> "Turn on \"Detect fiducial tags\" in Settings to use these"
                engine == TagEngine.ARUCO -> "When a 1000-tag set is on, it covers the smaller set with the same grid"
                else -> null
            }
            add(FormatRow.Header(title, subtitle, "h-$engine"))
            for (fam in FiducialFamily.entries.filter { it.engine == engine }) {
                val ids = if (fam.size == 1) "1 ID" else "%,d IDs".format(fam.size)
                add(
                    FormatRow.Item(
                        "t-${fam.name}",
                        fam.label.removePrefix("AprilTag ").removePrefix("ArUco "),
                        listOfNotNull(ids, fam.note).joinToString(" · "),
                        fam.name in s.fiducialFamilies,
                        enabled = tagsOn && available,
                    ) {
                        update { st ->
                            st.copy(fiducialFamilies = if (fam.name in st.fiducialFamilies) st.fiducialFamilies - fam.name else st.fiducialFamilies + fam.name)
                        }
                    },
                )
            }
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text("Code formats") },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Close") }
                    },
                    actions = {
                        TextButton(onClick = {
                            update {
                                it.copy(
                                    barcodeFormats = BarcodeFormats.defaults,
                                    fiducialFamilies = FiducialFamily.defaults,
                                    readInverted = AppSettings().readInverted,
                                )
                            }
                        }) { Text("Defaults") }
                    },
                    colors = appBarColors(),
                )
            },
        ) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                item(key = "intro") {
                    Text(
                        "Fewer formats scan faster and misread less. Error-prone formats are off by default.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp),
                    )
                }
                items(rows, key = { r -> if (r is FormatRow.Header) r.key else (r as FormatRow.Item).key }) { r ->
                    when (r) {
                        is FormatRow.Header -> Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp)) {
                            Text(
                                r.title,
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            r.subtitle?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        is FormatRow.Item -> {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = r.enabled, onClick = r.onToggle)
                                    .padding(start = 8.dp, end = 20.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = r.checked, onCheckedChange = { r.onToggle() }, enabled = r.enabled)
                                Column(Modifier.weight(1f)) {
                                    val alpha = if (r.enabled) 1f else 0.5f
                                    Text(r.label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
                                    r.note?.let {
                                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
                                    }
                                }
                            }
                            HorizontalDivider(Modifier.padding(start = 56.dp))
                        }
                    }
                }
            }
        }
    }
}
