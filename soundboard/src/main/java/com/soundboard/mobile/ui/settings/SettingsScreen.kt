package com.soundboard.mobile.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundboard.mobile.BuildConfig
import com.soundboard.mobile.Container
import com.soundboard.mobile.data.Settings
import com.soundboard.mobile.data.ThemeMode
import com.soundboard.mobile.ui.theme.wallpaperColorsSupported
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: Container, snackbar: SnackbarHostState, onBack: () -> Unit) {
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var choosingTheme by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun set(transform: (Settings) -> Settings) = container.settings.update(transform)

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                val n = container.backup.export(uri)
                container.message("Backed up $n sounds")
            } catch (e: Exception) {
                container.message("Backup failed: ${e.message}")
            } finally {
                busy = false
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        container.engine.stopAll()
        scope.launch {
            try {
                val n = container.backup.restore(uri)
                container.message("Restored $n sounds")
            } catch (e: Exception) {
                container.message("Couldn't restore: ${e.message}")
            } finally {
                busy = false
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
        ) {
            Header("Look")
            Clickable("Theme", settings.theme.label) { choosingTheme = true }
            if (wallpaperColorsSupported) {
                Toggle("Wallpaper colors", "Use colors from your wallpaper for the app", settings.wallpaperColors) { v ->
                    set { it.copy(wallpaperColors = v) }
                }
            }
            ListItem(
                headlineContent = { Text("Pads per row") },
                supportingContent = {
                    val options = listOf(0 to "Auto", 2 to "2", 3 to "3", 4 to "4", 5 to "5")
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        options.forEachIndexed { i, (n, label) ->
                            SegmentedButton(
                                selected = settings.columns == n,
                                onClick = { set { it.copy(columns = n) } },
                                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                            ) { Text(label) }
                        }
                    }
                },
            )
            Toggle("Show names", "Turn off for big emoji-only pads", settings.showNames) { v -> set { it.copy(showNames = v) } }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Header("Playing")
            Toggle(
                "Play on touch",
                "Start the sound the moment your finger lands, instead of when you lift it. Best for drums.",
                settings.playOnTouchDown,
            ) { v -> set { it.copy(playOnTouchDown = v) } }
            Toggle("One sound at a time", "A new sound stops the ones already playing", settings.solo) { v ->
                set { it.copy(solo = v) }
            }
            Toggle("Lower other audio", "Music from other apps gets quieter while a sound plays", settings.duckOthers) { v ->
                set { it.copy(duckOthers = v) }
            }
            Toggle("Vibrate on tap", null, settings.haptics) { v -> set { it.copy(haptics = v) } }
            Toggle("Keep screen on", "While the soundboard is open", settings.keepScreenOn) { v -> set { it.copy(keepScreenOn = v) } }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Header("Your sounds")
            Clickable("Back up", "Save all groups, pads and recordings to a .zip file", enabled = !busy) {
                val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                exportLauncher.launch("soundboard-backup-$date.zip")
            }
            Clickable("Restore from backup", "Replaces everything here with a backup's contents", enabled = !busy) {
                confirmRestore = true
            }
            Clickable("Restore built-in sounds", "Bring back any built-in sounds you deleted") {
                val n = container.library.restoreBuiltIns()
                container.message(if (n == 0) "All built-in sounds are already here" else "Restored $n built-in sounds")
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Header("About")
            ListItem(
                headlineContent = { Text("Soundboard ${BuildConfig.VERSION_NAME}") },
                supportingContent = {
                    Text(
                        "Voice lines, jingles, game and impact sounds are by Kenney (kenney.nl), CC0. " +
                            "The other built-in sounds are synthesized by the app. " +
                            "Your recordings and imports stay on this phone unless you share or back them up."
                    )
                },
            )
        }
    }

    if (choosingTheme) {
        AlertDialog(
            onDismissRequest = { choosingTheme = false },
            title = { Text("Theme") },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        ListItem(
                            headlineContent = { Text(mode.label) },
                            leadingContent = { RadioButton(selected = settings.theme == mode, onClick = null) },
                            modifier = Modifier.selectable(
                                selected = settings.theme == mode,
                                role = Role.RadioButton,
                                onClick = { set { it.copy(theme = mode) }; choosingTheme = false },
                            ),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosingTheme = false }) { Text("Close") } },
        )
    }
    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("Restore from a backup?") },
            text = { Text("All groups, pads and recordings here are replaced by the ones in the backup.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = false
                    importLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                }) { Text("Choose backup") }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun Toggle(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (subtitle != null) {
            { Text(subtitle) }
        } else null,
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier = Modifier.selectable(selected = checked, role = Role.Switch, onClick = { onChange(!checked) }),
    )
}

@Composable
private fun Clickable(title: String, subtitle: String?, enabled: Boolean = true, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (subtitle != null) {
            { Text(subtitle) }
        } else null,
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
    )
}
