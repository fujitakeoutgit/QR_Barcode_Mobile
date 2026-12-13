package com.soundboard.mobile.ui.board

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundboard.mobile.Container
import com.soundboard.mobile.data.Board
import com.soundboard.mobile.data.LibraryState
import com.soundboard.mobile.data.Pad
import com.soundboard.mobile.ui.boards.BoardDialog
import kotlinx.coroutines.launch

/**
 * The main screen: the current group's pads fill the screen. Everything else lives in the side
 * tray (swipe right, or tap the handle on the left edge). The app always opens on Favorites.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoardScreen(
    container: Container,
    snackbar: SnackbarHostState,
    onEdit: (String) -> Unit,
    onRecord: (boardId: String, favorite: Boolean) -> Unit,
    onSettings: () -> Unit,
    onManageBoards: () -> Unit,
) {
    val library = container.library
    val lib by library.state.collectAsStateWithLifecycle()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val playingState = container.engine.playing.collectAsStateWithLifecycle()
    val importStatus by container.importStatus.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val drawer = rememberDrawerState(DrawerValue.Closed)

    // null = Favorites. Not persisted across launches on purpose: the app opens on Favorites.
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected: Board? = selectedId?.let { lib.board(it) }
    LaunchedEffect(selected, selectedId) {
        if (selectedId != null && selected == null) selectedId = null // the group was deleted
    }

    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var arranging by rememberSaveable { mutableStateOf(false) }
    var menuPadId by remember { mutableStateOf<String?>(null) }
    var addingBoard by remember { mutableStateOf(false) }

    val pads: List<Pad> = when {
        searching && query.isNotBlank() -> search(lib.pads, query)
        selected != null -> lib.padsOf(selected.id)
        else -> lib.favorites
    }

    // Where new recordings and files go: the open group, or (on Favorites) the last group you
    // opened, starring them so they show up here.
    fun addTarget(): Pair<String, Boolean>? {
        selected?.let { return it.id to false }
        val id = container.settings.state.value.lastBoardId?.takeIf { lib.board(it) != null }
            ?: lib.boards.firstOrNull { it.name == "My sounds" }?.id
            ?: lib.boards.lastOrNull()?.id
            ?: return null
        return id to true
    }

    LaunchedEffect(selectedId) {
        selectedId?.let { id -> container.settings.update { it.copy(lastBoardId = id) } }
        library.preload(pads)
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val (board, favorite) = addTarget() ?: return@rememberLauncherForActivityResult
        container.importSounds(uris, board, favorite)
    }

    BackHandler(enabled = drawer.isOpen || searching || arranging) {
        when {
            drawer.isOpen -> scope.launch { drawer.close() }
            arranging -> arranging = false
            else -> {
                searching = false
                query = ""
            }
        }
    }

    // Read in the draw phase only, so playback progress redraws pads without recomposing the screen.
    val progressOf: (String) -> Float? = remember(playingState) { { id -> playingState.value[id] } }
    val playingKeys by remember(playingState) {
        derivedStateOf(structuralEqualityPolicy()) { playingState.value.keys.toSet() }
    }

    fun closeTrayThen(action: () -> Unit) {
        scope.launch {
            drawer.close()
            action()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = !arranging,
        drawerContent = {
            SideTray(
                lib = lib,
                selectedId = selectedId,
                onSelect = { id ->
                    closeTrayThen {
                        selectedId = id
                        searching = false
                        query = ""
                    }
                },
                onSearch = { closeTrayThen { searching = true } },
                onNewGroup = { addingBoard = true },
                onRecord = { closeTrayThen { addTarget()?.let { (b, fav) -> onRecord(b, fav) } } },
                onImport = { closeTrayThen { importLauncher.launch(arrayOf("audio/*")) } },
                onArrange = { closeTrayThen { arranging = true; searching = false } },
                onManageGroups = { closeTrayThen(onManageBoards) },
                onRestore = {
                    val n = library.restoreBuiltIns()
                    container.message(if (n == 0) "All built-in sounds are already here" else "Restored $n built-in sounds")
                },
                onSettings = { closeTrayThen(onSettings) },
            )
        },
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                PlayerBar(
                    volume = settings.masterVolume,
                    onVolume = { v -> container.settings.update { it.copy(masterVolume = v) } },
                    playingCount = playingKeys.size,
                    anyPlaying = playingKeys.isNotEmpty(),
                    onRandom = { pads.randomOrNull()?.let { container.play(it) } },
                    onStopAll = { container.engine.stopAll() },
                )
            },
            floatingActionButton = {
                if (arranging) {
                    ExtendedFloatingActionButton(
                        onClick = { arranging = false },
                        icon = { Icon(Icons.Filled.Check, null) },
                        text = { Text("Done arranging") },
                    )
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    if (searching) SearchBar(query, onQuery = { query = it }, onClose = { searching = false; query = "" })
                    if (importStatus != null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(
                            importStatus.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    when {
                        searching && query.isBlank() -> EmptyMessage("Type to search every group")
                        searching && pads.isEmpty() -> EmptyMessage("No sounds match \"$query\"")
                        pads.isEmpty() && selected == null -> EmptyMessage(
                            "No favorites yet.\n\nSwipe right for the side tray to open a group, " +
                                "then long-press a pad and choose \"Add to favorites\"."
                        )
                        pads.isEmpty() -> EmptyMessage("${selected?.emoji} ${selected?.name} is empty.\n\nSwipe right and choose Record or Add audio files.")
                        else -> PadGrid(
                            pads = pads, columns = settings.columns, showNames = settings.showNames,
                            arranging = arranging && !searching, playOnTouchDown = settings.playOnTouchDown, haptics = settings.haptics,
                            progressOf = progressOf, onPlay = container::play, onMenu = { menuPadId = it.id },
                            onMove = library::movePad,
                            contentPadding = PaddingValues(start = 14.dp, end = 10.dp, top = 10.dp, bottom = if (arranging) 88.dp else 10.dp),
                        )
                    }
                }
                // A handle on the left edge hints at the tray (tap it to open), and keeps Android's
                // back gesture from taking a swipe that starts there.
                if (!arranging) {
                    Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .width(18.dp)
                            .height(160.dp)
                            .systemGestureExclusion()
                            .clickable { scope.launch { drawer.open() } },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Box(
                            Modifier
                                .padding(start = 3.dp)
                                .width(4.dp)
                                .height(56.dp)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f), RoundedCornerShape(2.dp))
                        )
                    }
                }
            }
        }
    }

    val menuPad = menuPadId?.let { lib.pad(it) }
    if (menuPad != null) {
        PadMenuSheet(
            pad = menuPad,
            boards = lib.boards,
            playing = menuPad.id in playingKeys,
            onDismiss = { menuPadId = null },
            onPlay = { container.play(menuPad) },
            onStop = { container.engine.stop(menuPad.id) },
            onEdit = { menuPadId = null; onEdit(menuPad.id) },
            onFavorite = { library.toggleFavorite(menuPad.id) },
            onDuplicate = {
                menuPadId = null
                library.duplicatePad(menuPad.id)?.let { container.message("Duplicated \"${menuPad.name}\"", editPadId = it.id) }
            },
            onMoveTo = { board ->
                menuPadId = null
                library.movePadToBoard(menuPad.id, board.id)
                container.message("Moved to ${board.emoji} ${board.name}")
            },
            onShare = {
                menuPadId = null
                scope.launch {
                    try {
                        val intent = library.shareIntent(menuPad)
                        context.startActivity(Intent.createChooser(intent, "Share \"${menuPad.name}\""))
                    } catch (e: Exception) {
                        container.message("Couldn't share: ${e.message}")
                    }
                }
            },
            onDelete = {
                menuPadId = null
                container.engine.stop(menuPad.id)
                library.deletePad(menuPad.id)
                container.message("Deleted \"${menuPad.name}\"")
            },
        )
    }

    if (addingBoard) {
        BoardDialog(
            title = "New group",
            initial = null,
            onDismiss = { addingBoard = false },
            onSave = { name, emoji ->
                addingBoard = false
                val board = library.addBoard(name, emoji)
                selectedId = board.id
                scope.launch { drawer.close() }
            },
        )
    }
}

@Composable
private fun SideTray(
    lib: LibraryState,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onSearch: () -> Unit,
    onNewGroup: () -> Unit,
    onRecord: () -> Unit,
    onImport: () -> Unit,
    onArrange: () -> Unit,
    onManageGroups: () -> Unit,
    onRestore: () -> Unit,
    onSettings: () -> Unit,
) {
    ModalDrawerSheet(Modifier.width(300.dp)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                "Soundboard",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp),
            )
            TrayItem("Search sounds", Icons.Filled.Search, onClick = onSearch)

            TrayHeader("Groups")
            GroupItem("⭐", "Favorites", lib.favorites.size, selectedId == null) { onSelect(null) }
            lib.boards.forEach { b ->
                GroupItem(b.emoji, b.name, lib.pads.count { it.boardId == b.id }, selectedId == b.id) { onSelect(b.id) }
            }
            TrayItem("New group", Icons.Filled.Add, onClick = onNewGroup)

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            TrayHeader("Add sounds")
            TrayItem("Record", Icons.Filled.Mic, onClick = onRecord)
            TrayItem("Add audio files", Icons.Filled.AudioFile, onClick = onImport)

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            TrayItem("Rearrange pads", Icons.Filled.OpenWith, onClick = onArrange)
            TrayItem("Manage groups", Icons.Filled.Dashboard, onClick = onManageGroups)
            TrayItem("Restore built-in sounds", Icons.Filled.Restore, onClick = onRestore)
            TrayItem("Settings", Icons.Filled.Settings, onClick = onSettings)
        }
    }
}

@Composable
private fun TrayHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 6.dp),
    )
}

@Composable
private fun TrayItem(label: String, icon: ImageVector, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(label) },
        icon = { Icon(icon, null) },
        selected = false,
        onClick = onClick,
        colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent),
    )
}

@Composable
private fun GroupItem(emoji: String, name: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(name, maxLines = 1) },
        icon = { Text(emoji, fontSize = 20.sp) },
        badge = { Text("$count", style = MaterialTheme.typography.labelMedium) },
        selected = selected,
        onClick = onClick,
    )
}

@Composable
private fun SearchBar(query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
    ) {
        Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        TextField(
            value = query,
            onValueChange = onQuery,
            placeholder = { Text("Search sounds") },
            singleLine = true,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier.weight(1f).focusRequester(focus),
        )
        IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close search") }
    }
}

fun search(pads: List<Pad>, query: String): List<Pad> {
    val q = query.trim()
    return pads.filter { it.name.contains(q, ignoreCase = true) || it.emoji.contains(q) }
}

@Composable
private fun EmptyMessage(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PlayerBar(
    volume: Float,
    onVolume: (Float) -> Unit,
    playingCount: Int,
    anyPlaying: Boolean,
    onRandom: () -> Unit,
    onStopAll: () -> Unit,
) {
    Surface(tonalElevation = 3.dp, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Volume", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = volume,
                onValueChange = onVolume,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            IconButton(onClick = onRandom) { Icon(Icons.Filled.Shuffle, "Play a random sound") }
            FilledTonalButton(onClick = onStopAll, enabled = anyPlaying) {
                Icon(Icons.Filled.Stop, null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (playingCount > 1) "Stop ($playingCount)" else "Stop")
            }
        }
    }
}
