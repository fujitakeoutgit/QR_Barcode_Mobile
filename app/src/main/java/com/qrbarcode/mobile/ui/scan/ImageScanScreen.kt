package com.qrbarcode.mobile.ui.scan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qrbarcode.mobile.AppContainer
import com.qrbarcode.mobile.data.ContentParser
import com.qrbarcode.mobile.data.UrlContent
import com.qrbarcode.mobile.scan.MaxFrame
import com.qrbarcode.mobile.ui.common.BackButton
import com.qrbarcode.mobile.ui.theme.appBarColors
import com.qrbarcode.mobile.util.Actions

/**
 * A scanned picture shown like the MAX layer: the whole image with every code's box and
 * labels. Tap a code to select it (tap again or empty space to clear); a long press opens
 * or copies it. The bar at the bottom has actions for the selected code.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageScanScreen(
    container: AppContainer,
    frame: MaxFrame,
    onBack: () -> Unit,
    onPickAnother: () -> Unit,
    onDetails: (Long) -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val settings by container.settings.state.collectAsStateWithLifecycle()
    var selected by remember(frame) { mutableStateOf<Track?>(null) }

    fun record(t: Track) = container.record(t.value, t.format, "image")
    fun openOrCopy(t: Track) {
        val parsed = ContentParser.parse(t.value, t.format)
        if (parsed is UrlContent) Actions.openUrl(context, parsed.url) else Actions.copy(context, t.value)
        record(t)
    }

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        when (val n = frame.codes.size) {
                            0 -> "No codes found"
                            1 -> "1 code found"
                            else -> "$n codes found"
                        }
                    )
                },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    IconButton(onClick = onPickAnother) {
                        Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = "Scan another image")
                    }
                    if (frame.codes.isNotEmpty()) {
                        IconButton(onClick = {
                            frame.codes.reversed().forEach {
                                container.history.add(it.value, it.format, "image", persist = true, keepDuplicates = settings.keepDuplicates)
                            }
                            Actions.toast(context, "Saved ${frame.codes.size} to history")
                        }) {
                            Icon(Icons.Outlined.SaveAlt, contentDescription = "Save all to history")
                        }
                    }
                },
                colors = appBarColors(),
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            MaxOverlay(
                frame = frame,
                opacity = 1f,
                highlightId = null,
                showAxes = settings.showAxes,
                onOpen = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    openOrCopy(it)
                },
                fit = true,
                onSelectionChange = { selected = it },
                emptyMessage = null,
            )
            val t = selected
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                color = Color.Black.copy(alpha = 0.75f),
                contentColor = Color.White,
            ) {
                Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (t == null) {
                        Text(
                            if (frame.codes.isEmpty()) {
                                "No QR code, barcode or tag found in this image."
                            } else {
                                "Tap a code to select it. Long press to open or copy it."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        Text(t.formatLabel, style = MaterialTheme.typography.labelMedium, color = SelectedBoxColor)
                        Text(t.value, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.padding(top = 8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val parsed = remember(t) { ContentParser.parse(t.value, t.format) }
                            if (parsed is UrlContent) {
                                FilledTonalButton(onClick = { Actions.openUrl(context, parsed.url); record(t) }) {
                                    Icon(Icons.Outlined.OpenInBrowser, null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open")
                                }
                            }
                            FilledTonalButton(onClick = { Actions.copy(context, t.value); record(t) }) {
                                Icon(Icons.Outlined.ContentCopy, null)
                                Spacer(Modifier.width(6.dp))
                                Text("Copy")
                            }
                            FilledTonalButton(onClick = { onDetails(record(t).id) }) {
                                Icon(Icons.Outlined.Info, null)
                                Spacer(Modifier.width(6.dp))
                                Text("Details")
                            }
                        }
                    }
                }
            }
        }
    }
}
