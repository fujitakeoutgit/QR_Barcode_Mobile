package com.soundboard.mobile.ui.record

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundboard.mobile.Container
import com.soundboard.mobile.audio.PhoneAudioCaptureService
import com.soundboard.mobile.audio.PlayMode
import com.soundboard.mobile.audio.PlayRequest
import com.soundboard.mobile.audio.Sample
import com.soundboard.mobile.audio.Waveform
import com.soundboard.mobile.data.Pad
import com.soundboard.mobile.data.PadColors
import com.soundboard.mobile.data.newId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

private val RecordRed = Color(0xFFE53935)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordScreen(
    container: Container,
    boardId: String,
    /** Star the new pad (recording from Favorites). */
    favorite: Boolean,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onSaved: (padId: String) -> Unit,
) {
    val context = LocalContext.current
    val recorder = container.recorder
    val live by recorder.live.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var recorded by remember { mutableStateOf<Sample?>(null) }
    var recordedPeaks by remember { mutableStateOf(FloatArray(0)) }
    var saving by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var permission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    var asked by remember { mutableStateOf(false) }
    // Record what other apps are playing instead of the microphone.
    var phoneAudio by rememberSaveable { mutableStateOf(false) }
    var lastWasPhone by rememberSaveable { mutableStateOf(false) }
    val previewKey = "record-preview"
    val playingState = container.engine.playing.collectAsStateWithLifecycle()
    val previewing by remember { derivedStateOf { playingState.value.containsKey(previewKey) } }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permission = granted
        asked = true
    }
    LaunchedEffect(Unit) {
        if (!permission) permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
    DisposableEffect(Unit) {
        onDispose {
            if (recorder.live.value.recording) recorder.cancel()
            container.engine.stop(previewKey)
        }
    }

    var stopping by remember { mutableStateOf(false) }
    fun finish() {
        if (stopping) return
        stopping = true
        scope.launch {
            val s = withContext(Dispatchers.IO) { runCatching { recorder.stop() } }
            stopping = false
            s.onSuccess { sample ->
                if (sample.durationMs < 150) {
                    container.message("That was too short. Hold on a little longer.")
                    recorded = null
                } else {
                    recorded = sample
                    recordedPeaks = withContext(Dispatchers.Default) { Waveform.peaks(sample, 120) }
                }
            }.onFailure { container.message("Recording failed: ${it.message}") }
        }
    }

    val captureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            PhoneAudioCaptureService.start(context, result.resultCode, data)
        }
    }

    fun start() {
        container.engine.stopAll() // Don't record the soundboard itself.
        container.engine.stop(previewKey)
        recorded = null
        lastWasPhone = phoneAudio
        if (phoneAudio) {
            // Android asks to "start recording or casting"; only the sound is kept.
            try {
                captureLauncher.launch(PhoneAudioCaptureService.consentIntent(context))
            } catch (e: Exception) {
                container.message("This phone can't capture audio from other apps")
            }
            return
        }
        try {
            recorder.start()
        } catch (e: Exception) {
            container.message(e.message ?: "Couldn't start recording")
        }
    }

    // The recorder stops by itself at its time limit.
    var wasRecording by remember { mutableStateOf(false) }
    LaunchedEffect(live.recording) {
        if (wasRecording && !live.recording && recorded == null && !stopping) finish()
        wasRecording = live.recording
    }

    fun save() {
        val sample = recorded ?: return
        saving = true
        scope.launch {
            try {
                val (trimStart, trimEnd) = withContext(Dispatchers.Default) { Waveform.detectSilence(sample) }
                val ref = withContext(Dispatchers.IO) { container.library.saveSound(sample) }
                val count = container.library.state.value.pads.count { it.sound.startsWith("file:") } + 1
                val pad = Pad(
                    id = newId(),
                    boardId = boardId,
                    name = if (lastWasPhone) "Sample $count" else "Recording $count",
                    emoji = if (lastWasPhone) "📱" else "🎙️",
                    color = PadColors.random(),
                    sound = ref,
                    durationMs = sample.durationMs,
                    favorite = favorite,
                    // Leading and trailing silence is cut off for you; adjust it in the editor.
                    trimStartMs = trimStart,
                    trimEndMs = if (trimEnd >= sample.durationMs - 5) 0 else trimEnd,
                )
                container.library.addPad(pad)
                onSaved(pad.id)
            } catch (e: Exception) {
                saving = false
                container.message("Couldn't save: ${e.message}")
            }
        }
    }

    fun leave() {
        if (live.recording || recorded != null) confirmLeave = true else onBack()
    }
    BackHandler { leave() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Record a sound") },
                navigationIcon = { IconButton(onClick = ::leave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(padding).fillMaxSize().navigationBarsPadding().padding(20.dp),
        ) {
            if (!permission) {
                Spacer(Modifier.weight(1f))
                Icon(Icons.Filled.Mic, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(16.dp))
                Text(
                    "Recording needs the microphone permission. Android asks for it for capturing other apps' sound too. Nothing is recorded until you tap the record button.",
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Allow microphone") }
                if (asked) {
                    Text(
                        "If nothing happens, allow it in the system settings for this app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
            } else {

            if (PhoneAudioCaptureService.supported) {
                val sources = listOf(false to "🎙️  Microphone", true to "📱  Phone audio")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                    sources.forEachIndexed { i, (phone, label) ->
                        SegmentedButton(
                            selected = phoneAudio == phone,
                            onClick = { phoneAudio = phone },
                            enabled = !live.recording && !saving,
                            shape = SegmentedButtonDefaults.itemShape(i, sources.size),
                        ) { Text(label) }
                    }
                }
            }

            // Waveform: live while recording, the whole take afterwards.
            val showing = recorded
            val livePeaks = live.peaks
            val previewHead = { playingState.value[previewKey] }
            val waveColor = if (live.recording) RecordRed else MaterialTheme.colorScheme.primary
            val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            val headColor = MaterialTheme.colorScheme.tertiary
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(trackColor),
            ) {
                val mid = size.height / 2
                if (showing != null && !live.recording) {
                    val n = recordedPeaks.size
                    if (n > 0) {
                        val barW = size.width / n
                        recordedPeaks.forEachIndexed { i, p ->
                            val x = (i + 0.5f) * barW
                            val a = max(1.5f, p * size.height * 0.42f)
                            drawLine(waveColor, Offset(x, mid - a), Offset(x, mid + a), strokeWidth = max(1f, barW * 0.6f), cap = StrokeCap.Round)
                        }
                    }
                    previewHead()?.let { p ->
                        val x = p * size.width
                        drawLine(headColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 3.dp.toPx())
                    }
                } else {
                    // Newest on the right, scrolling left.
                    val barW = 5.dp.toPx()
                    val visible = (size.width / barW).toInt()
                    val shown = livePeaks.takeLast(visible)
                    val offset = size.width - shown.size * barW
                    shown.forEachIndexed { i, p ->
                        val x = offset + (i + 0.5f) * barW
                        val a = max(1.5f, minOf(1f, p * 1.6f) * size.height * 0.45f)
                        drawLine(waveColor, Offset(x, mid - a), Offset(x, mid + a), strokeWidth = barW * 0.6f, cap = StrokeCap.Round)
                    }
                    if (shown.isEmpty()) {
                        drawRoundRect(waveColor.copy(alpha = 0.3f), Offset(0f, mid - 1), androidx.compose.ui.geometry.Size(size.width, 2f), CornerRadius(1f))
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            val ms = if (recorded != null && !live.recording) recorded!!.durationMs.toLong() else live.elapsedMs
            Text(
                "%d:%02d.%d".format(ms / 60000, (ms / 1000) % 60, (ms / 100) % 10),
                fontSize = 48.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Light,
            )
            Text(
                when {
                    live.recording && lastWasPhone -> "Capturing phone audio… play something in another app, then come back and tap to stop"
                    live.recording -> "Recording… tap to stop"
                    recorded != null -> "Listen back, then save it as a pad"
                    phoneAudio -> "Tap to start, then play the sound you want in any app"
                    else -> "Tap to start recording"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            val silent = live.recording && lastWasPhone && live.elapsedMs > 4000 && (live.peaks.maxOrNull() ?: 0f) < 0.004f
            if (silent || (phoneAudio && !live.recording && recorded == null)) {
                Text(
                    if (silent) "Hearing nothing? Start playback in the other app. Some apps (many streaming and " +
                        "call apps) block recording, and their sound comes through as silence."
                    else "Captures media and game sound from apps that allow it. Calls and notifications aren't included.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (silent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp, start = 8.dp, end = 8.dp),
                )
            }

            Spacer(Modifier.weight(1f))

            // The big button.
            val pulse = rememberInfiniteTransition(label = "pulse")
            val ring by pulse.animateFloat(1f, 1.25f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "ring")
            val levelScale by animateFloatAsState(1f + live.level * 0.35f, label = "level")
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(150.dp)) {
                if (live.recording) {
                    Box(
                        Modifier
                            .size(110.dp)
                            .scale(max(ring, levelScale))
                            .clip(CircleShape)
                            .background(RecordRed.copy(alpha = 0.25f))
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(96.dp)
                        .clip(CircleShape)
                        .background(RecordRed)
                        .border(4.dp, Color.White.copy(alpha = 0.8f), CircleShape)
                        .clickable(enabled = !saving) { if (live.recording) finish() else start() },
                ) {
                    if (live.recording) {
                        Box(Modifier.size(34.dp).clip(RoundedCornerShape(6.dp)).background(Color.White))
                    } else {
                        Icon(Icons.Filled.Mic, "Record", tint = Color.White, modifier = Modifier.size(44.dp))
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            if (recorded != null && !live.recording) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = {
                        val s = recorded ?: return@OutlinedButton
                        if (previewing) container.engine.stop(previewKey)
                        else container.engine.play(PlayRequest(previewKey, s, mode = PlayMode.RESTART))
                    }) {
                        Icon(if (previewing) Icons.Filled.Stop else Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (previewing) "Stop" else "Play")
                    }
                    OutlinedButton(onClick = { container.engine.stop(previewKey); start() }) {
                        Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Redo")
                    }
                    Button(onClick = ::save, enabled = !saving) {
                        Icon(Icons.Filled.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save")
                    }
                }
            } else {
                Spacer(Modifier.height(40.dp))
            }
            Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Throw away this recording?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    recorder.cancel()
                    onBack()
                }) { Text("Throw away", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Keep") } },
        )
    }
}
