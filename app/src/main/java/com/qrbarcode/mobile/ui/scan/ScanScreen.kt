package com.qrbarcode.mobile.ui.scan

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.ZoomState
import androidx.lifecycle.Observer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.StrokeCap
import com.qrbarcode.mobile.ui.common.StabilizeIcons
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qrbarcode.mobile.AppContainer
import com.qrbarcode.mobile.data.AppSettings
import com.qrbarcode.mobile.data.ContentParser
import com.qrbarcode.mobile.data.FiducialFamily
import com.qrbarcode.mobile.data.ScanMode
import com.qrbarcode.mobile.data.UrlContent
import com.qrbarcode.mobile.scan.Detection
import com.qrbarcode.mobile.scan.FrameResult
import com.qrbarcode.mobile.ui.common.MenuButton
import com.qrbarcode.mobile.ui.theme.appBarColors
import com.qrbarcode.mobile.util.Actions
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun cameraGranted(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    container: AppContainer,
    onOpenDrawer: () -> Unit,
    onScanImage: () -> Unit,
    onResult: (Long) -> Unit,
) {
    val context = LocalContext.current
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val found by container.session.items.collectAsStateWithLifecycle()
    val isVr = settings.scanMode == ScanMode.VR

    // Camera permission, re-checked whenever we come back (e.g. from system settings).
    var hasPermission by remember { mutableStateOf(cameraGranted(context)) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasPermission = it
    }
    LaunchedEffect(Unit) {
        if (!hasPermission && !asked) {
            asked = true
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) hasPermission = cameraGranted(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var camera by remember { mutableStateOf<Camera?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    val hasFlash = camera?.cameraInfo?.hasFlashUnit() == true

    var trayExpanded by rememberSaveable { mutableStateOf(false) }
    val showTray = isVr && hasPermission
    LaunchedEffect(showTray) { if (!showTray) trayExpanded = false }
    BackHandler(enabled = showTray && trayExpanded) { trayExpanded = false }

    val families = remember(settings.fiducialsEnabled, settings.fiducialFamilies) {
        if (settings.fiducialsEnabled) FiducialFamily.entries.filter { it.name in settings.fiducialFamilies } else emptyList()
    }
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Scaffold(
        // Insets are handled below so the tray can sit right above the navigation bar.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = Color.Black,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Scan") },
                navigationIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MenuButton(onOpenDrawer)
                        IconButton(onClick = onScanImage) {
                            Icon(Icons.Outlined.Image, contentDescription = "Scan an image")
                        }
                    }
                },
                actions = {
                    if (hasFlash) {
                        IconButton(onClick = { torchOn = !torchOn }) {
                            Icon(
                                if (torchOn) Icons.Outlined.FlashOn else Icons.Outlined.FlashOff,
                                contentDescription = "Flashlight",
                            )
                        }
                    }
                    ModeToggle(settings.scanMode) {
                        container.settings.update {
                            it.copy(scanMode = if (it.scanMode == ScanMode.FAST) ScanMode.VR else ScanMode.FAST)
                        }
                    }
                },
                colors = appBarColors(),
            )
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .background(Color.Black)
        ) {
            if (hasPermission) {
                ScannerArea(
                    modifier = Modifier
                        .fillMaxSize()
                        // Leave room for the tray handle (VR) and the system navigation bar.
                        .padding(bottom = navBarBottom + if (showTray) TrayPeekHeight else 0.dp),
                    container = container,
                    settings = settings,
                    families = families,
                    isVr = isVr,
                    torchOn = torchOn,
                    camera = camera,
                    // The camera is rebound when the mode changes; the torch is re-applied to the new one.
                    onCamera = { camera = it },
                    onResult = onResult,
                )
                if (showTray) {
                    FoundTray(
                        modifier = Modifier.align(Alignment.BottomCenter),
                        items = found,
                        expanded = trayExpanded,
                        onExpandedChange = { trayExpanded = it },
                        onOpen = { code ->
                            val rec = container.history.addTransient(code.value, code.format, "vr")
                            onResult(rec.id)
                        },
                        onCopy = { code -> Actions.copy(context, code.value) },
                        onCopyAll = { Actions.copy(context, found.joinToString("\n") { it.value }) },
                        onSaveAll = {
                            val s = container.settings.state.value
                            found.reversed().forEach {
                                container.history.add(it.value, it.format, "vr", persist = true, keepDuplicates = s.keepDuplicates)
                            }
                            Actions.toast(context, "Saved ${found.size} to history")
                        },
                        onClear = {
                            container.session.clear()
                            trayExpanded = false
                        },
                    )
                }
            } else {
                PermissionPrompt(
                    onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    onOpenSettings = {
                        Actions.start(
                            context,
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun ScannerArea(
    modifier: Modifier,
    container: AppContainer,
    settings: AppSettings,
    families: List<FiducialFamily>,
    isVr: Boolean,
    torchOn: Boolean,
    camera: Camera?,
    onCamera: (Camera?) -> Unit,
    onResult: (Long) -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val tracker = remember { Tracker() }
    SideEffect { tracker.stabilize = settings.stabilize }
    var handled by remember { mutableStateOf(false) }
    var highlightId by remember { mutableStateOf<Long?>(null) }
    val enterTime = remember { SystemClock.uptimeMillis() }
    val currentSettings by rememberUpdatedState(settings)
    val currentVr by rememberUpdatedState(isVr)
    val currentCamera by rememberUpdatedState(camera)

    // Keep the slider in sync with pinch-zoom and camera changes.
    var linearZoom by remember { mutableFloatStateOf(0f) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(camera, lifecycleOwner) {
        // Carry the zoom over when the camera is rebound (it starts at 1x).
        camera?.cameraControl?.setLinearZoom(linearZoom)
        val live = camera?.cameraInfo?.zoomState
        val observer = Observer<ZoomState> { linearZoom = it.linearZoom }
        live?.observe(lifecycleOwner, observer)
        onDispose { live?.removeObserver(observer) }
    }
    fun setZoom(value: Float) {
        val v = value.coerceIn(0f, 1f)
        linearZoom = v
        currentCamera?.cameraControl?.setLinearZoom(v)
    }

    LaunchedEffect(isVr) { tracker.clear() }
    LaunchedEffect(highlightId) {
        if (highlightId != null) {
            delay(350)
            highlightId = null
        }
    }

    fun handleFast(value: String, format: String) {
        val s = currentSettings
        val record = container.record(value, format, "camera")
        container.feedback.onScan(s)
        container.session.lastFastValue = value
        if (s.autoCopy) Actions.copy(context, value, quiet = true)
        onResult(record.id)
        if (s.autoOpenUrl) {
            val parsed = ContentParser.parse(value, format)
            if (parsed is UrlContent) Actions.openUrl(context, parsed.url)
        }
    }

    fun onFrame(frame: FrameResult) {
        // Both modes track codes so that fiducial tags must be seen in a few frames in a row
        // before they count, which filters out false detections.
        val seen = tracker.update(frame, viewSize).filter { it.confirmed }
        if (currentVr) {
            // Only VR mode fills the session "found" tray. Fast mode goes straight to History.
            for (t in seen) {
                if (container.session.add(t.value, t.format) && currentSettings.vibrate) container.feedback.vibrate(25)
            }
        } else if (!handled) {
            val skip = container.session.lastFastValue
            val recentlyEntered = SystemClock.uptimeMillis() - enterTime < 2000
            val center = Offset(viewSize.width / 2f, viewSize.height / 2f)
            val pick = seen
                .filterNot { it.value == skip && recentlyEntered }
                .minByOrNull { (it.geometryAt(frame.timestampNanos).rect.center - center).getDistance() }
            if (pick != null) {
                handled = true
                handleFast(pick.value, pick.format)
            }
        }
    }

    fun onCodeTapped(t: Track, longPress: Boolean) {
        highlightId = t.id
        val s = currentSettings
        if (longPress) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        val parsed = ContentParser.parse(t.value, t.format)
        if (!longPress && parsed is UrlContent) {
            Actions.openUrl(context, parsed.url)
        } else {
            Actions.copy(context, t.value)
        }
        if (s.saveVrTaps) container.record(t.value, t.format, "vr")
    }

    Box(
        modifier
            .onSizeChanged { viewSize = it }
            .pointerInput(Unit) {
                // Pinch to zoom.
                detectTransformGestures { _, _, zoom, _ ->
                    val cam = currentCamera ?: return@detectTransformGestures
                    val state = cam.cameraInfo.zoomState.value ?: return@detectTransformGestures
                    if (zoom != 1f) {
                        cam.cameraControl.setZoomRatio(
                            (state.zoomRatio * zoom).coerceIn(state.minZoomRatio, state.maxZoomRatio)
                        )
                    }
                }
            }
    ) {
        CameraPreview(
            modifier = Modifier.fillMaxSize(),
            torchOn = torchOn,
            fiducialFamilies = families,
            // Fast mode reads one code, so it can afford more detail for small or dense codes;
            // VR keeps a lower resolution for a higher frame rate and smoother tracking.
            highRes = !isVr,
            onCamera = onCamera,
            onFrame = { onFrame(it) },
        )
        if (isVr) {
            VrOverlay(
                tracker = tracker,
                highlightId = highlightId,
                showAxes = settings.showAxes,
                onTap = { onCodeTapped(it, longPress = false) },
                onLongPress = { onCodeTapped(it, longPress = true) },
            )
        } else {
            FastOverlay()
        }
        HintPill(
            text = if (isVr) "Tap a code to open / copy · long-press to copy" else "Point the camera at a QR code or barcode",
            modifier = Modifier.align(Alignment.TopCenter).padding(12.dp),
        )
        ZoomBar(
            value = linearZoom,
            onChange = { setZoom(it) },
            stabilize = settings.stabilize,
            onStabilizeChange = { on ->
                container.settings.update { it.copy(stabilize = on) }
                Actions.toast(context, if (on) "Stabilize on: steadier boxes, slower to follow" else "Stabilize off: boxes follow motion closely")
            },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun ZoomBar(
    value: Float,
    onChange: (Float) -> Unit,
    stabilize: Boolean,
    onStabilizeChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { onChange(value - 0.1f) }) {
            Icon(Icons.Outlined.ZoomOut, contentDescription = "Zoom out", tint = Color.White)
        }
        ThinSlider(value = value, onChange = onChange, modifier = Modifier.weight(1f))
        IconButton(onClick = { onChange(value + 0.1f) }) {
            Icon(Icons.Outlined.ZoomIn, contentDescription = "Zoom in", tint = Color.White)
        }
        IconToggleButton(
            checked = stabilize,
            onCheckedChange = onStabilizeChange,
            colors = IconButtonDefaults.iconToggleButtonColors(
                contentColor = Color.White,
                checkedContentColor = Color.White,
            ),
        ) {
            Icon(
                if (stabilize) StabilizeIcons.On else StabilizeIcons.Off,
                contentDescription = if (stabilize) "Stabilize on" else "Stabilize off",
            )
        }
    }
}

/** A thin line slider with a small round thumb. */
@Composable
private fun ThinSlider(value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    val change by rememberUpdatedState(onChange)
    Canvas(
        modifier
            .height(36.dp)
            .pointerInput(Unit) {
                val pad = ThumbRadius.toPx()
                detectTapGestures { p -> change(((p.x - pad) / (size.width - pad * 2)).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                val pad = ThumbRadius.toPx()
                fun toValue(x: Float) = ((x - pad) / (size.width - pad * 2)).coerceIn(0f, 1f)
                detectHorizontalDragGestures(
                    onDragStart = { p -> change(toValue(p.x)) },
                ) { input, _ ->
                    input.consume()
                    change(toValue(input.position.x))
                }
            }
    ) {
        val pad = ThumbRadius.toPx()
        val y = size.height / 2f
        val x = pad + (size.width - pad * 2) * value.coerceIn(0f, 1f)
        val track = 2.dp.toPx()
        drawLine(Color.White.copy(alpha = 0.4f), Offset(pad, y), Offset(size.width - pad, y), track, StrokeCap.Round)
        drawLine(Color.White, Offset(pad, y), Offset(x, y), track, StrokeCap.Round)
        drawCircle(Color.Black.copy(alpha = 0.25f), pad + 1.dp.toPx(), Offset(x, y))
        drawCircle(Color.White, pad, Offset(x, y))
    }
}

private val ThumbRadius = 7.dp

@Composable
private fun HintPill(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = Color.Black.copy(alpha = 0.55f),
        contentColor = Color.White,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

/** Upper-right switch between Fast and VR mode. */
@Composable
private fun ModeToggle(mode: ScanMode, onToggle: () -> Unit) {
    val fast = mode == ScanMode.FAST
    Surface(
        onClick = onToggle,
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = 0.2f),
        contentColor = Color.White,
        modifier = Modifier.padding(end = 8.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (fast) Icons.Outlined.Bolt else Icons.Outlined.ViewInAr,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(if (fast) "Fast" else "VR", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun PermissionPrompt(onRequest: () -> Unit, onOpenSettings: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Outlined.CameraAlt, null, tint = Color.White, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text(
            "Camera access is needed to scan QR codes and barcodes.",
            color = Color.White,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRequest) { Text("Allow camera") }
        TextButton(onClick = onOpenSettings) { Text("Open app settings") }
    }
}
