package com.soundboard.mobile.ui.board

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundboard.mobile.Container
import com.soundboard.mobile.data.Board
import com.soundboard.mobile.data.Pad
import com.soundboard.mobile.ui.boards.BoardDialog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** A tab: one of the boards, or the Favorites tab (board == null). */
private data class Page(val board: Board?) {
    val key: String get() = board?.id ?: "favorites"
    val title: String get() = board?.let { "${it.emoji} ${it.name}" } ?: "⭐ Favorites"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoardScreen(
    container: Container,
    snackbar: SnackbarHostState,
    onEdit: (String) -> Unit,
    onRecord: (String) -> Unit,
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

    val pages = remember(lib.boards) { listOf(Page(null)) + lib.boards.map { Page(it) } }
    val initialPage = remember {
        pages.indexOfFirst { it.board?.id == settings.lastBoardId }.takeIf { it >= 0 } ?: if (pages.size > 1) 1 else 0
    }
    val pagerState = rememberPagerState(initialPage = initialPage) { pages.size }
    val currentPage = pages.getOrNull(pagerState.currentPage)
    val currentBoardId: String? = currentPage?.board?.id

    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var arranging by rememberSaveable { mutableStateOf(false) }
    var fabOpen by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var menuPadId by remember { mutableStateOf<String?>(null) }
    var addingBoard by remember { mutableStateOf(false) }

    // Remember the board and load its sounds into memory, so the first tap is instant.
    LaunchedEffect(pagerState, pages) {
        snapshotFlow { pagerState.currentPage }.collect { i ->
            val page = pages.getOrNull(i) ?: return@collect
            page.board?.let { b -> if (b.id != container.settings.state.value.lastBoardId) container.settings.update { it.copy(lastBoardId = b.id) } }
            val lib0 = library.state.value
            val pads = page.board?.let { lib0.padsOf(it.id) } ?: lib0.favorites
            library.preload(pads)
            // Neighbours too, for swiping.
            pages.getOrNull(i + 1)?.board?.let { library.preload(lib0.padsOf(it.id)) }
            pages.getOrNull(i - 1)?.board?.let { library.preload(lib0.padsOf(it.id)) }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val board = currentBoardId ?: lib.boards.firstOrNull()?.id
        if (uris.isNotEmpty() && board != null) container.importSounds(uris, board)
    }

    BackHandler(enabled = searching || arranging || fabOpen) {
        when {
            fabOpen -> fabOpen = false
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
    val anyPlaying = playingKeys.isNotEmpty()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            when {
                arranging -> TopAppBar(
                    title = { Text("Drag pads to move them") },
                    navigationIcon = {
                        IconButton(onClick = { arranging = false }) { Icon(Icons.Filled.Close, "Stop arranging") }
                    },
                    actions = {
                        IconButton(onClick = { arranging = false }) { Icon(Icons.Filled.Check, "Done") }
                    },
                )
                searching -> {
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { focus.requestFocus() }
                    TopAppBar(
                        title = {
                            TextField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = { Text("Search sounds") },
                                singleLine = true,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                ),
                                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = { searching = false; query = "" }) { Icon(Icons.Filled.Close, "Close search") }
                        },
                    )
                }
                else -> TopAppBar(
                    title = { Text("Soundboard") },
                    actions = {
                        IconButton(onClick = { searching = true }) { Icon(Icons.Filled.Search, "Search") }
                        IconButton(onClick = { arranging = true; fabOpen = false }) { Icon(Icons.Filled.OpenWith, "Rearrange pads") }
                        Box {
                            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "More") }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("New board") },
                                    leadingIcon = { Icon(Icons.Filled.Add, null) },
                                    onClick = { menuOpen = false; addingBoard = true },
                                )
                                DropdownMenuItem(
                                    text = { Text("Manage boards") },
                                    leadingIcon = { Icon(Icons.Filled.Dashboard, null) },
                                    onClick = { menuOpen = false; onManageBoards() },
                                )
                                DropdownMenuItem(
                                    text = { Text("Restore built-in sounds") },
                                    leadingIcon = { Icon(Icons.Filled.Restore, null) },
                                    onClick = {
                                        menuOpen = false
                                        val n = library.restoreBuiltIns()
                                        container.message(if (n == 0) "All built-in sounds are already here" else "Restored $n built-in sounds")
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Settings") },
                                    leadingIcon = { Icon(Icons.Filled.Settings, null) },
                                    onClick = { menuOpen = false; onSettings() },
                                )
                            }
                        }
                    },
                )
            }
        },
        bottomBar = {
            PlayerBar(
                volume = settings.masterVolume,
                onVolume = { v -> container.settings.update { it.copy(masterVolume = v) } },
                playingCount = playingKeys.size,
                onRandom = {
                    val pool = if (searching && query.isNotBlank()) search(lib.pads, query)
                    else currentPage?.board?.let { lib.padsOf(it.id) } ?: lib.favorites
                    pool.randomOrNull()?.let { container.play(it) }
                },
                onStopAll = { container.engine.stopAll() },
                anyPlaying = anyPlaying,
            )
        },
        floatingActionButton = {
            if (!arranging && !searching && currentBoardId != null) {
                AddFab(
                    open = fabOpen,
                    onToggle = { fabOpen = !fabOpen },
                    onRecord = { fabOpen = false; onRecord(currentBoardId) },
                    onImport = { fabOpen = false; importLauncher.launch(arrayOf("audio/*")) },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (importStatus != null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    importStatus.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            val gridPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 96.dp)
            if (searching && query.isNotBlank()) {
                val results = search(lib.pads, query)
                if (results.isEmpty()) {
                    EmptyMessage("No sounds match \"$query\"")
                } else {
                    PadGrid(
                        pads = results, columns = settings.columns, showNames = settings.showNames,
                        arranging = false, playOnTouchDown = settings.playOnTouchDown, haptics = settings.haptics,
                        progressOf = progressOf, onPlay = container::play, onMenu = { menuPadId = it.id },
                        onMove = { _, _ -> }, contentPadding = gridPadding,
                    )
                }
            } else {
                ScrollableTabRow(
                    selectedTabIndex = pagerState.currentPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
                    edgePadding = 8.dp,
                    divider = {},
                ) {
                    pages.forEachIndexed { i, page ->
                        Tab(
                            selected = pagerState.currentPage == i,
                            onClick = { scope.launch { pagerState.animateScrollToPage(i) } },
                            text = { Text(page.title, maxLines = 1) },
                        )
                    }
                    Tab(
                        selected = false,
                        onClick = { addingBoard = true },
                        icon = { Icon(Icons.Filled.Add, "New board") },
                    )
                }
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !arranging,
                    key = { pages.getOrNull(it)?.key ?: it },
                    modifier = Modifier.fillMaxSize(),
                ) { i ->
                    val page = pages.getOrNull(i) ?: return@HorizontalPager
                    val pads = page.board?.let { lib.padsOf(it.id) } ?: lib.favorites
                    if (pads.isEmpty()) {
                        EmptyMessage(
                            if (page.board == null) "No favorites yet.\nLong-press a pad and choose \"Add to favorites\"."
                            else "No sounds on this board yet.\nTap + to record one or add audio files."
                        )
                    } else {
                        PadGrid(
                            pads = pads, columns = settings.columns, showNames = settings.showNames,
                            arranging = arranging, playOnTouchDown = settings.playOnTouchDown, haptics = settings.haptics,
                            progressOf = progressOf, onPlay = container::play, onMenu = { menuPadId = it.id },
                            onMove = library::movePad, contentPadding = gridPadding,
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
            title = "New board",
            initial = null,
            onDismiss = { addingBoard = false },
            onSave = { name, emoji ->
                addingBoard = false
                val board = library.addBoard(name, emoji)
                val idx = library.state.value.boards.indexOfFirst { it.id == board.id } + 1
                scope.launch {
                    // Wait for the new tab to exist, then go to it.
                    snapshotFlow { pagerState.pageCount }.first { it > idx }
                    pagerState.animateScrollToPage(idx)
                }
            },
        )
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

@Composable
private fun AddFab(open: Boolean, onToggle: () -> Unit, onRecord: () -> Unit, onImport: () -> Unit) {
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AnimatedVisibility(visible = open, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FabOption("Add audio files", Icons.Filled.AudioFile, onImport)
                FabOption("Record", Icons.Filled.Mic, onRecord)
            }
        }
        FloatingActionButton(onClick = onToggle) {
            Icon(if (open) Icons.Filled.Close else Icons.Filled.Add, contentDescription = if (open) "Close" else "Add a sound")
        }
    }
}

@Composable
private fun FabOption(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            tonalElevation = 2.dp,
            shadowElevation = 2.dp,
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
        }
        Spacer(Modifier.width(10.dp))
        SmallFloatingActionButton(onClick = onClick, modifier = Modifier.padding(end = 4.dp)) { Icon(icon, contentDescription = label) }
    }
}
