package com.qrbarcode.mobile.ui.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qrbarcode.mobile.AppContainer
import com.qrbarcode.mobile.data.ContentParser
import com.qrbarcode.mobile.data.ContentType
import com.qrbarcode.mobile.data.ParsedContent
import com.qrbarcode.mobile.data.ScanRecord
import com.qrbarcode.mobile.ui.common.MenuButton
import com.qrbarcode.mobile.ui.common.TypeIcon
import com.qrbarcode.mobile.ui.theme.StarColor
import com.qrbarcode.mobile.ui.theme.appBarColors
import com.qrbarcode.mobile.util.Actions
import com.qrbarcode.mobile.util.Formats

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    container: AppContainer,
    favoritesOnly: Boolean,
    onOpenDrawer: () -> Unit,
    onOpen: (Long) -> Unit,
) {
    val context = LocalContext.current
    val all by container.history.records.collectAsStateWithLifecycle()
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var filterName by rememberSaveable { mutableStateOf<String?>(null) }
    val filter = ContentType.entries.firstOrNull { it.name == filterName }
    var filterMenu by remember { mutableStateOf(false) }
    var overflowMenu by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    val parsedAll = remember(all) { all.map { it to ContentParser.parse(it.value, it.format) } }
    val visible = remember(parsedAll, favoritesOnly, query, filter) {
        parsedAll.filter { (r, p) ->
            (!favoritesOnly || r.favorite) &&
                (filter == null || p.type == filter) &&
                (query.isBlank() || r.value.contains(query, true) || r.note.contains(query, true) || r.format.contains(query, true))
        }
    }
    val groups = remember(visible) { visible.groupBy { Formats.localDate(it.first.timestamp) } }
    val title = if (favoritesOnly) "Favorites" else "History"

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    if (searching) {
                        TextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("Search", color = Color.White.copy(alpha = 0.7f)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                cursorColor = Color.White,
                                focusedIndicatorColor = Color.White,
                                unfocusedIndicatorColor = Color.White.copy(alpha = 0.6f),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text(title)
                    }
                },
                navigationIcon = { MenuButton(onOpenDrawer) },
                actions = {
                    IconButton(onClick = {
                        if (searching) query = ""
                        searching = !searching
                    }) {
                        Icon(if (searching) Icons.Outlined.Close else Icons.Outlined.Search, "Search")
                    }
                    Box {
                        IconButton(onClick = { filterMenu = true }) {
                            Icon(
                                Icons.Outlined.FilterList,
                                "Filter",
                                tint = if (filter != null) StarColor else Color.White,
                            )
                        }
                        DropdownMenu(expanded = filterMenu, onDismissRequest = { filterMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("All types", fontWeight = if (filter == null) FontWeight.Bold else null) },
                                onClick = { filterName = null; filterMenu = false },
                            )
                            ContentType.entries.forEach { t ->
                                DropdownMenuItem(
                                    text = { Text(t.label, fontWeight = if (filter == t) FontWeight.Bold else null) },
                                    leadingIcon = { TypeIcon(t, size = 20.dp) },
                                    onClick = { filterName = t.name; filterMenu = false },
                                )
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { overflowMenu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                        DropdownMenu(expanded = overflowMenu, onDismissRequest = { overflowMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Export CSV") },
                                leadingIcon = { Icon(Icons.Outlined.FileDownload, null) },
                                enabled = visible.isNotEmpty(),
                                onClick = {
                                    overflowMenu = false
                                    val csv = container.history.exportCsv(visible.map { it.first })
                                    Actions.shareTextFile(context, "${title.lowercase()}.csv", csv, "text/csv")
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(if (favoritesOnly) "Remove all favorites" else "Clear history") },
                                leadingIcon = { Icon(Icons.Outlined.DeleteSweep, null) },
                                enabled = visible.isNotEmpty(),
                                onClick = { overflowMenu = false; confirmClear = true },
                            )
                        }
                    }
                },
                colors = appBarColors(),
            )
        },
    ) { padding ->
        if (visible.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    when {
                        query.isNotBlank() || filter != null -> "Nothing matches."
                        favoritesOnly -> "No favorites yet.\nTap ☆ on a scan to add it here."
                        else -> "No scans yet."
                    },
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 16.dp,
                ),
            ) {
                groups.forEach { (date, rows) ->
                    item(key = "header-$date") {
                        GroupHeader(Formats.day(date)) { container.history.delete(rows.map { it.first.id }) }
                    }
                    itemsIndexed(rows, key = { _, it -> it.first.id }) { i, (record, parsed) ->
                        val last = rows.size - 1
                        val shape: Shape = when {
                            rows.size == 1 -> RoundedCornerShape(16.dp)
                            i == 0 -> RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                            i == last -> RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
                            else -> RectangleShape
                        }
                        Surface(
                            shape = shape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.padding(horizontal = 10.dp),
                        ) {
                            Column {
                                HistoryRow(container, record, parsed, onOpen)
                                if (i != last) HorizontalDivider()
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(if (favoritesOnly) "Remove all favorites?" else "Clear history?") },
            text = { Text(if (favoritesOnly) "Scans stay in your history." else "This deletes every saved scan.") },
            confirmButton = {
                TextButton(onClick = {
                    if (favoritesOnly) container.history.clearFavorites() else container.history.clear()
                    confirmClear = false
                }) { Text(if (favoritesOnly) "Remove" else "Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun GroupHeader(label: String, onDeleteDay: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Filled.MoreVert, "Day options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Delete this day") },
                    leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                    onClick = { menu = false; onDeleteDay() },
                )
            }
        }
    }
}

@Composable
private fun HistoryRow(container: AppContainer, record: ScanRecord, parsed: ParsedContent, onOpen: (Long) -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onOpen(record.id) }
            .padding(start = 20.dp, top = 14.dp, bottom = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TypeIcon(parsed.type)
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(parsed.type.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "${Formats.shortDateTime(record.timestamp)}, ${record.format}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (record.note.isNotBlank()) {
                Text(record.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                parsed.displayText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = { container.history.setFavorite(record.id, !record.favorite) }) {
            if (record.favorite) Icon(Icons.Filled.Star, "Unfavorite", tint = StarColor)
            else Icon(Icons.Outlined.StarBorder, "Favorite")
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Copy") },
                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) },
                    onClick = { menu = false; Actions.copy(context, record.value) },
                )
                DropdownMenuItem(
                    text = { Text("Share") },
                    leadingIcon = { Icon(Icons.Outlined.Share, null) },
                    onClick = { menu = false; Actions.shareText(context, record.value) },
                )
                DropdownMenuItem(
                    text = { Text("Delete") },
                    leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                    onClick = { menu = false; container.history.delete(record.id) },
                )
            }
        }
    }
}
