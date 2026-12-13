package com.soundboard.mobile.ui.board

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.soundboard.mobile.data.Board
import com.soundboard.mobile.data.Pad
import com.soundboard.mobile.ui.theme.StarColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PadMenuSheet(
    pad: Pad,
    boards: List<Board>,
    playing: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onStop: () -> Unit,
    onEdit: () -> Unit,
    onFavorite: () -> Unit,
    onDuplicate: () -> Unit,
    onMoveTo: (Board) -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    var showBoards by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val board = boards.firstOrNull { it.id == pad.boardId }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            ) {
                PadTile(pad = pad, showName = false, interactive = false, modifier = Modifier.size(64.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(pad.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(board?.let { "${it.emoji} ${it.name}" }, formatDuration(pad.playMs)).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalIconButton(onClick = if (playing) onStop else onPlay, modifier = Modifier.size(52.dp)) {
                    Icon(if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow, if (playing) "Stop" else "Play")
                }
            }
            Spacer(Modifier.padding(4.dp))
            HorizontalDivider()
            MenuItem("Edit", Icons.Filled.Edit, onClick = onEdit)
            MenuItem(
                if (pad.favorite) "Remove from favorites" else "Add to favorites",
                if (pad.favorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                tint = if (pad.favorite) StarColor else null,
                onClick = onFavorite,
            )
            MenuItem("Duplicate", Icons.Filled.ContentCopy, onClick = onDuplicate)
            if (boards.size > 1) {
                MenuItem("Move to group…", Icons.Filled.DriveFileMove, onClick = { showBoards = !showBoards })
                if (showBoards) {
                    boards.filter { it.id != pad.boardId }.forEach { b ->
                        ListItem(
                            headlineContent = { Text("${b.emoji}  ${b.name}") },
                            modifier = Modifier.clickable { onMoveTo(b) }.padding(start = 40.dp),
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        )
                    }
                }
            }
            MenuItem("Share", Icons.Filled.Share, onClick = onShare)
            MenuItem("Delete", Icons.Filled.Delete, tint = MaterialTheme.colorScheme.error, onClick = { confirmDelete = true })
        }
    }

    if (confirmDelete) {
        val builtIn = pad.sound.startsWith("asset:")
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete \"${pad.name}\"?") },
            text = {
                Text(
                    if (builtIn) "You can bring built-in sounds back later with \"Restore built-in sounds\" in the menu."
                    else "The recording is deleted too, unless another pad uses it."
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun MenuItem(label: String, icon: ImageVector, tint: Color? = null, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label, color = if (tint != null && tint == MaterialTheme.colorScheme.error) tint else Color.Unspecified) },
        leadingContent = { Icon(icon, null, tint = tint ?: MaterialTheme.colorScheme.onSurfaceVariant) },
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

fun formatDuration(ms: Int): String {
    if (ms < 10_000) return "%.1f s".format(ms / 1000f)
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}
