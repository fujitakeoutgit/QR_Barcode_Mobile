package com.soundboard.mobile.ui.boards

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundboard.mobile.Container
import com.soundboard.mobile.data.Board

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageBoardsScreen(container: Container, snackbar: SnackbarHostState, onBack: () -> Unit) {
    val library = container.library
    val lib by library.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Board?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Board?>(null) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Groups") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("New group") },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(bottom = 96.dp),
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            itemsIndexed(lib.boards, key = { _, b -> b.id }) { i, board ->
                val count = lib.pads.count { it.boardId == board.id }
                ListItem(
                    leadingContent = { Text(board.emoji, fontSize = 28.sp) },
                    headlineContent = { Text(board.name) },
                    supportingContent = { Text(if (count == 1) "1 sound" else "$count sounds") },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { library.moveBoard(board.id, -1) }, enabled = i > 0) {
                                Icon(Icons.Filled.KeyboardArrowUp, "Move up")
                            }
                            IconButton(onClick = { library.moveBoard(board.id, 1) }, enabled = i < lib.boards.size - 1) {
                                Icon(Icons.Filled.KeyboardArrowDown, "Move down")
                            }
                            IconButton(onClick = { editing = board }) { Icon(Icons.Filled.Edit, "Rename") }
                            IconButton(onClick = { deleting = board }, enabled = lib.boards.size > 1) {
                                Icon(Icons.Filled.Delete, "Delete")
                            }
                        }
                    },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }

    if (adding) {
        BoardDialog("New group", null, onDismiss = { adding = false }) { name, emoji ->
            adding = false
            library.addBoard(name, emoji)
        }
    }
    editing?.let { board ->
        BoardDialog("Rename group", board, onDismiss = { editing = null }) { name, emoji ->
            editing = null
            library.updateBoard(board.copy(name = name.ifBlank { board.name }, emoji = emoji.ifBlank { board.emoji }))
        }
    }
    deleting?.let { board ->
        val count = lib.pads.count { it.boardId == board.id }
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${board.emoji} ${board.name}?") },
            text = {
                Text(
                    if (count == 0) "The group is empty."
                    else "Its $count ${if (count == 1) "sound" else "sounds"} will be deleted too. " +
                        "To keep them, move them to another group first."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    lib.padsOf(board.id).forEach { container.engine.stop(it.id) }
                    library.deleteBoard(board.id)
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

/** Name + emoji for a new or existing board. */
@Composable
fun BoardDialog(title: String, initial: Board?, onDismiss: () -> Unit, onSave: (name: String, emoji: String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial?.name ?: "") }
    var emoji by rememberSaveable { mutableStateOf(initial?.emoji ?: "🎵") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = emoji,
                        onValueChange = { emoji = it.take(8) },
                        label = { Text("Icon") },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 22.sp, textAlign = TextAlign.Center),
                        modifier = Modifier.width(80.dp),
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(30) },
                        label = { Text("Name") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("🎵", "🎭", "😂", "🎮", "🥁", "🎙️", "🎬", "⚽", "🐶").forEach { e ->
                        TextButton(onClick = { emoji = e }, contentPadding = PaddingValues(0.dp), modifier = Modifier.width(32.dp)) {
                            Text(e, fontSize = 20.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim(), emoji.trim()) }, enabled = name.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
