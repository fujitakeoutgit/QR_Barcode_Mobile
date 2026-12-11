package com.qrbarcode.mobile.ui.scan

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.qrbarcode.mobile.data.ContentParser
import com.qrbarcode.mobile.data.FoundCode
import com.qrbarcode.mobile.ui.common.TypeIcon
import com.qrbarcode.mobile.util.Formats

val TrayPeekHeight = 64.dp

/**
 * Bottom tray listing every unique code found in VR mode this session.
 * Collapsed it shows only the chevron handle; swipe the handle up (or tap it) to open.
 */
@Composable
fun FoundTray(
    items: List<FoundCode>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onOpen: (FoundCode) -> Unit,
    onCopy: (FoundCode) -> Unit,
    onCopyAll: () -> Unit,
    onSaveAll: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.5f).dp
    val currentExpanded by rememberUpdatedState(expanded)
    val currentOnExpandedChange by rememberUpdatedState(onExpandedChange)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 8.dp,
    ) {
        // Padding for the system navigation bar is inside the surface, so the tray's
        // background runs behind the bar while its content stays above it.
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(TrayPeekHeight)
                    .pointerInput(Unit) {
                        val threshold = 24.dp.toPx()
                        var total = 0f
                        detectVerticalDragGestures(
                            onDragStart = { total = 0f },
                            onDragEnd = {
                                if (total < -threshold && !currentExpanded) currentOnExpandedChange(true)
                                if (total > threshold && currentExpanded) currentOnExpandedChange(false)
                            },
                        ) { change, dragAmount ->
                            change.consume()
                            total += dragAmount
                        }
                    }
                    .clickable { onExpandedChange(!expanded) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    if (expanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                    contentDescription = if (expanded) "Hide found codes" else "Show found codes",
                    modifier = Modifier.size(30.dp),
                )
                Text(
                    when (items.size) {
                        0 -> "No codes found yet"
                        1 -> "1 code found"
                        else -> "${items.size} codes found"
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    HorizontalDivider()
                    if (items.isEmpty()) {
                        Text(
                            "Point the camera at QR codes, barcodes or fiducial tags. Every unique code is collected here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                        )
                    } else {
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = maxListHeight)) {
                            items(items, key = { it.key }) { code ->
                                FoundRow(code, onClick = { onOpen(code) }, onLongClick = { onCopy(code) }, onCopy = { onCopy(code) })
                                HorizontalDivider(Modifier.padding(start = 60.dp))
                            }
                        }
                    }

                    HorizontalDivider()
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = onCopyAll, enabled = items.isNotEmpty(), modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy all", maxLines = 1)
                        }
                        OutlinedButton(onClick = onSaveAll, enabled = items.isNotEmpty(), modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.Save, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save all", maxLines = 1)
                        }
                        Button(
                            onClick = onClear,
                            enabled = items.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Outlined.DeleteSweep, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Clear", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FoundRow(code: FoundCode, onClick: () -> Unit, onLongClick: () -> Unit, onCopy: () -> Unit) {
    val parsed = remember(code.value, code.format) { ContentParser.parse(code.value, code.format) }
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TypeIcon(parsed.type)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(parsed.type.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "${Formats.time(code.firstSeen)}, ${code.format}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                parsed.displayText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onCopy) { Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy") }
    }
}
