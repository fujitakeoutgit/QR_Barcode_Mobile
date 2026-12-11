package com.qrbarcode.mobile.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Anchor
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CopyAll
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qrbarcode.mobile.AppContainer
import com.qrbarcode.mobile.BuildConfig
import com.qrbarcode.mobile.data.FiducialFamily
import com.qrbarcode.mobile.data.ThemeMode
import com.qrbarcode.mobile.ui.common.MenuButton
import com.qrbarcode.mobile.ui.theme.appBarColors
import com.qrbarcode.mobile.util.Actions
import com.qrbarcode.mobile.util.OpenCvState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, onOpenDrawer: () -> Unit) {
    val context = LocalContext.current
    val s by container.settings.state.collectAsStateWithLifecycle()
    val found by container.session.items.collectAsStateWithLifecycle()
    val update = container.settings::update
    var themeDialog by remember { mutableStateOf(false) }
    var familiesDialog by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Settings") },
                navigationIcon = { MenuButton(onOpenDrawer) },
                colors = appBarColors(),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            Header("Scanning")
            SwitchRow(Icons.Outlined.NotificationsActive, "Beep", "Play a sound when a code is scanned", s.beep) { v -> update { it.copy(beep = v) } }
            SwitchRow(Icons.Outlined.Vibration, "Vibrate", "Vibrate when a code is scanned", s.vibrate) { v -> update { it.copy(vibrate = v) } }
            SwitchRow(Icons.Outlined.ContentCopy, "Copy to clipboard", "Fast mode: copy every scan automatically", s.autoCopy) { v -> update { it.copy(autoCopy = v) } }
            SwitchRow(Icons.Outlined.OpenInBrowser, "Open websites automatically", "Fast mode: open scanned URLs right away", s.autoOpenUrl) { v -> update { it.copy(autoOpenUrl = v) } }

            Header("VR mode")
            SwitchRow(Icons.Outlined.Anchor, "Stabilize boxes", "Steadier AR boxes that follow motion more slowly. Also on the scan screen.", s.stabilize) { v ->
                update { it.copy(stabilize = v) }
            }
            SwitchRow(Icons.Outlined.TouchApp, "Save tapped codes to history", "Codes you tap or long-press are added to History", s.saveVrTaps) { v -> update { it.copy(saveVrTaps = v) } }
            ActionRow(
                Icons.Outlined.DeleteSweep,
                "Clear found codes",
                if (found.isEmpty()) "The found tray is empty" else "${found.size} codes in the found tray",
                enabled = found.isNotEmpty(),
            ) {
                container.session.clear()
                Actions.toast(context, "Found codes cleared")
            }

            Header("Fiducial tags")
            SwitchRow(
                Icons.Outlined.ViewInAr,
                "Detect ArUco / AprilTag",
                if (OpenCvState.ready) "Scan fiducial markers alongside QR codes and barcodes" else "Not available on this device",
                s.fiducialsEnabled && OpenCvState.ready,
                enabled = OpenCvState.ready,
            ) { v -> update { it.copy(fiducialsEnabled = v) } }
            ActionRow(
                Icons.Outlined.Layers,
                "Tag families",
                FiducialFamily.entries.filter { it.name in s.fiducialFamilies }.joinToString { it.label }.ifEmpty { "None selected" },
                enabled = s.fiducialsEnabled && OpenCvState.ready,
            ) { familiesDialog = true }
            SwitchRow(Icons.Outlined.ViewInAr, "Show 3D axes", "Draw the tag's orientation as red/green/blue arrows", s.showAxes, enabled = s.fiducialsEnabled) { v ->
                update { it.copy(showAxes = v) }
            }

            Header("History")
            SwitchRow(Icons.Outlined.History, "Save scans to history", null, s.saveHistory) { v -> update { it.copy(saveHistory = v) } }
            SwitchRow(Icons.Outlined.CopyAll, "Keep duplicates", "Off: a repeat scan moves the existing entry to the top", s.keepDuplicates) { v ->
                update { it.copy(keepDuplicates = v) }
            }
            ActionRow(Icons.Outlined.DeleteSweep, "Clear history", null) { confirmClear = true }

            Header("Appearance")
            ActionRow(Icons.Outlined.Palette, "Theme", s.theme.label) { themeDialog = true }

            Header("About")
            ActionRow(Icons.Outlined.Info, "Version", BuildConfig.VERSION_NAME, enabled = false) {}
        }
    }

    if (themeDialog) {
        AlertDialog(
            onDismissRequest = { themeDialog = false },
            title = { Text("Theme") },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { update { it.copy(theme = mode) }; themeDialog = false }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = s.theme == mode, onClick = { update { it.copy(theme = mode) }; themeDialog = false })
                            Text(mode.label)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { themeDialog = false }) { Text("Close") } },
        )
    }

    if (familiesDialog) {
        AlertDialog(
            onDismissRequest = { familiesDialog = false },
            title = { Text("Tag families") },
            text = {
                Column {
                    Text(
                        "Each extra family costs a little scanning speed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FiducialFamily.entries.forEach { fam ->
                        val checked = fam.name in s.fiducialFamilies
                        val toggle = {
                            update { st -> st.copy(fiducialFamilies = if (checked) st.fiducialFamilies - fam.name else st.fiducialFamilies + fam.name) }
                        }
                        Row(
                            Modifier.fillMaxWidth().clickable { toggle() },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { toggle() })
                            Text(fam.label)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { familiesDialog = false }) { Text("Done") } },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear history?") },
            text = { Text("This deletes every saved scan, including favorites.") },
            confirmButton = {
                TextButton(onClick = {
                    container.history.clear()
                    confirmClear = false
                    Actions.toast(context, "History cleared")
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 4.dp),
    )
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
    HorizontalDivider(Modifier.padding(start = 64.dp))
}

@Composable
private fun ActionRow(icon: ImageVector, title: String, subtitle: String?, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    HorizontalDivider(Modifier.padding(start = 64.dp))
}
