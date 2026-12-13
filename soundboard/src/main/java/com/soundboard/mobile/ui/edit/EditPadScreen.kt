package com.soundboard.mobile.ui.edit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundboard.mobile.Container
import com.soundboard.mobile.audio.PlayMode
import com.soundboard.mobile.audio.PlayRequest
import com.soundboard.mobile.audio.Sample
import com.soundboard.mobile.audio.Waveform
import com.soundboard.mobile.data.PadColors
import com.soundboard.mobile.ui.board.PadTile
import com.soundboard.mobile.ui.board.formatDuration
import com.soundboard.mobile.ui.theme.StarColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditPadScreen(container: Container, padId: String, snackbar: SnackbarHostState, onDone: () -> Unit) {
    val library = container.library
    val lib by library.state.collectAsStateWithLifecycle()
    val original = lib.pad(padId)
    if (original == null) {
        LaunchedEffect(Unit) { onDone() }
        return
    }
    var draft by remember(padId) { mutableStateOf<com.soundboard.mobile.data.Pad>(original) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pickingEmoji by remember { mutableStateOf(false) }

    val previewKey = "preview:$padId"
    val playingState = container.engine.playing.collectAsStateWithLifecycle()
    val previewing by remember { derivedStateOf { playingState.value.containsKey(previewKey) } }
    DisposableEffect(previewKey) { onDispose { container.engine.stop(previewKey) } }

    val sample by produceState<Sample?>(null, original.sound) {
        value = withContext(Dispatchers.IO) { runCatching { library.loadSample(original.sound) }.getOrNull() }
    }
    val peaks by produceState(FloatArray(0), sample) {
        val s = sample ?: return@produceState
        value = withContext(Dispatchers.Default) { Waveform.peaks(s, 140) }
    }
    // Older pads may not know their length yet.
    LaunchedEffect(sample) {
        val s = sample ?: return@LaunchedEffect
        if (draft.durationMs != s.durationMs) draft = draft.copy(durationMs = s.durationMs)
    }

    val duration = (sample?.durationMs ?: draft.durationMs).coerceAtLeast(1)
    val trimEnd = if (draft.trimEndMs <= 0) duration else draft.trimEndMs.coerceAtMost(duration)
    val changed = draft.copy(durationMs = original.durationMs) != original

    fun preview() {
        val s = sample ?: return
        if (previewing) {
            container.engine.stop(previewKey)
            return
        }
        container.engine.play(
            PlayRequest(
                key = previewKey, sample = s,
                startMs = draft.trimStartMs, endMs = draft.trimEndMs,
                volume = draft.volume, speed = draft.speed, loop = draft.loop, mode = PlayMode.RESTART,
            )
        )
    }

    fun save() {
        container.engine.stop(previewKey)
        // A loop that's currently playing picks up its new settings on the next tap.
        library.updatePad(draft)
        onDone()
    }

    fun leave() {
        if (changed) confirmDiscard = true else onDone()
    }
    BackHandler { leave() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Edit sound") },
                navigationIcon = { IconButton(onClick = ::leave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = { draft = draft.copy(favorite = !draft.favorite) }) {
                        if (draft.favorite) Icon(Icons.Filled.Star, "Remove from favorites", tint = StarColor)
                        else Icon(Icons.Filled.StarBorder, "Add to favorites")
                    }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete") }
                    TextButton(onClick = ::save) {
                        Icon(Icons.Filled.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .navigationBarsPadding(),
        ) {
            // Preview tile + name.
            Row(verticalAlignment = Alignment.CenterVertically) {
                PadTile(
                    pad = draft,
                    showName = true,
                    progress = { playingState.value[previewKey] },
                    onPlay = ::preview,
                    modifier = Modifier.size(112.dp),
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft.name,
                        onValueChange = { draft = draft.copy(name = it.take(40)) },
                        label = { Text("Name") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(onClick = { pickingEmoji = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(draft.emoji, fontSize = 20.sp)
                        Spacer(Modifier.width(8.dp))
                        Text("Change icon")
                    }
                }
            }

            // Colors.
            Section("Color") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PadColors.forEach { c ->
                        val selected = c == draft.color
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(c))
                                .then(
                                    if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    else Modifier
                                )
                                .clickable { draft = draft.copy(color = c) },
                        ) {
                            if (selected) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Trim.
            Section("Trim") {
                if (sample == null) {
                    Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else {
                    WaveformTrimmer(
                        peaks = peaks,
                        start = draft.trimStartMs.toFloat() / duration,
                        end = trimEnd.toFloat() / duration,
                        onChange = { a, b ->
                            val s = (a * duration).roundToInt()
                            val e = (b * duration).roundToInt()
                            draft = draft.copy(trimStartMs = s, trimEndMs = if (e >= duration - 5) 0 else e)
                        },
                        playhead = {
                            playingState.value[previewKey]?.let { p ->
                                (draft.trimStartMs + p * (trimEnd - draft.trimStartMs)) / duration
                            }
                        },
                    )
                    Text(
                        "${formatMs(draft.trimStartMs)} – ${formatMs(trimEnd)}   ·   plays ${formatDuration(draft.playMs)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = ::preview) {
                            Icon(if (previewing) Icons.Filled.Stop else Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (previewing) "Stop" else "Play")
                        }
                        OutlinedButton(onClick = {
                            val s = sample ?: return@OutlinedButton
                            val (a, b) = Waveform.detectSilence(s)
                            draft = draft.copy(trimStartMs = a, trimEndMs = if (b >= duration - 5) 0 else b)
                        }) {
                            Icon(Icons.Filled.AutoFixHigh, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Cut silence")
                        }
                        TextButton(
                            onClick = { draft = draft.copy(trimStartMs = 0, trimEndMs = 0) },
                            enabled = draft.trimStartMs > 0 || draft.trimEndMs > 0,
                        ) {
                            Icon(Icons.Filled.UnfoldMore, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Full")
                        }
                    }
                }
            }

            // Volume and speed.
            Section("Volume  ${(draft.volume * 100).roundToInt()}%") {
                Slider(
                    value = draft.volume,
                    onValueChange = { draft = draft.copy(volume = snap(it, 1f, 0.04f)) },
                    valueRange = 0f..2f,
                )
                Hint("Above 100% boosts quiet recordings.")
            }
            Section("Speed & pitch  ${"%.2f".format(draft.speed)}×") {
                // Logarithmic, so 0.5× and 2× are equally far from the middle.
                Slider(
                    value = log2(draft.speed),
                    onValueChange = { draft = draft.copy(speed = snap(2f.pow(it), 1f, 0.03f)) },
                    valueRange = -1f..1f,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Deep" to 0.6f, "Normal" to 1f, "Chipmunk" to 1.8f).forEach { (label, v) ->
                        FilterChip(
                            selected = draft.speed == v,
                            onClick = { draft = draft.copy(speed = v) },
                            label = { Text(label) },
                        )
                    }
                }
            }

            // Playback behaviour.
            Section("When tapped while playing") {
                val modes = listOf(PlayMode.OVERLAP to "Layer", PlayMode.RESTART to "Restart", PlayMode.TOGGLE to "Stop")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { i, (mode, label) ->
                        SegmentedButton(
                            selected = draft.mode == mode,
                            onClick = { draft = draft.copy(mode = mode) },
                            shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                        ) { Text(label) }
                    }
                }
                Hint(
                    when (draft.mode) {
                        PlayMode.OVERLAP -> "Each tap plays another copy on top."
                        PlayMode.RESTART -> "Starts again from the beginning."
                        PlayMode.TOGGLE -> "A second tap stops it."
                    }
                )
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Loop", style = MaterialTheme.typography.titleMedium)
                        Hint("Repeats until you tap the pad again.")
                    }
                    Switch(checked = draft.loop, onCheckedChange = { draft = draft.copy(loop = it) })
                }
            }

            // Board.
            if (lib.boards.size > 1) {
                Section("Board") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        lib.boards.forEach { b ->
                            FilterChip(
                                selected = draft.boardId == b.id,
                                onClick = { draft = draft.copy(boardId = b.id) },
                                label = { Text("${b.emoji} ${b.name}") },
                            )
                        }
                    }
                }
            }

            Button(
                onClick = ::save,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(),
            ) { Text("Save", fontWeight = FontWeight.SemiBold) }
        }
    }

    if (pickingEmoji) {
        EmojiPickerDialog(
            current = draft.emoji,
            onDismiss = { pickingEmoji = false },
            onPick = { draft = draft.copy(emoji = it); pickingEmoji = false },
        )
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; save() }) { Text("Save") } },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false; onDone() }) { Text("Discard") }
            },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete \"${original.name}\"?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    container.engine.stop(padId)
                    container.engine.stop(previewKey)
                    onDone()
                    library.deletePad(padId)
                    container.message("Deleted \"${original.name}\"")
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        content()
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun formatMs(ms: Int): String = "%d:%02d.%d".format(ms / 60000, (ms / 1000) % 60, (ms / 100) % 10)

private fun log2(x: Float): Float = (ln(x.toDouble()) / ln(2.0)).toFloat()

/** Sticks to [target] when within [range], so "100%" and "1×" are easy to hit. */
private fun snap(v: Float, target: Float, range: Float): Float = if (kotlin.math.abs(v - target) < range) target else v
