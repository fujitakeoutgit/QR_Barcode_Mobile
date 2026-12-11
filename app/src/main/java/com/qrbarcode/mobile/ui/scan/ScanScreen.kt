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
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
fun ScanScreen(container: AppContainer, onOpenDrawer: () -> Unit, onResult: (Long) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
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

    val sheetState = rememberStandardBottomSheetState(
        initialValue = SheetValue.PartiallyExpanded,
        skipHiddenState = true,
    )
    val scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheetState)
    val trayExpanded = sheetState.currentValue == SheetValue.Expanded
    val showTray = isVr && hasPermission
    LaunchedEffect(showTray) { if (!showTray) sheetState.partialExpand() }
    BackHandler(enabled = showTray && trayExpanded) { scope.launch { sheetState.partialExpand() } }

    val families = remember(settings.fiducialsEnabled, settings.fiducialFamilies) {
        if (settings.fiducialsEnabled) FiducialFamily.entries.filter { it.name in settings.fiducialFamilies } else emptyList()
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        BottomSheetScaffold(
            modifier = Modifier.navigationBarsPadding(),
            scaffoldState = scaffoldState,
            sheetPeekHeight = if (showTray) TrayPeekHeight else 0.dp,
            sheetSwipeEnabled = showTray,
            sheetDragHandle = null,
            sheetContainerColor = MaterialTheme.colorScheme.surface,
            sheetShadowElevation = 8.dp,
            sheetContent = {
                if (showTray) {
                    FoundTray(
                        items = found,
                        expanded = trayExpanded,
                        onToggle = { scope.launch { if (trayExpanded) sheetState.partialExpand() else sheetState.expand() } },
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
                            scope.launch { sheetState.partialExpand() }
                        },
                    )
                } else {
                    Spacer(Modifier.height(1.dp))
                }
            },
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text("Scan") },
                    navigationIcon = { MenuButton(onOpenDrawer) },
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
                    .padding(padding)
                    .background(Color.Black)
            ) {
                if (hasPermission) {
                    ScannerArea(
                        container = container,
                        settings = settings,
                        families = families,
                        isVr = isVr,
                        torchOn = torchOn,
                        camera = camera,
                        onCamera = {
                            camera = it
                            if (it == null) torchOn = false
                        },
                        onResult = onResult,
                    )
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
}

@Composable
private fun ScannerArea(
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
    var tracked by remember { mutableStateOf<List<TrackedCode>>(emptyList()) }
    var handled by remember { mutableStateOf(false) }
    var highlightId by remember { mutableStateOf<Long?>(null) }
    val enterTime = remember { SystemClock.uptimeMillis() }
    val currentSettings by rememberUpdatedState(settings)
    val currentVr by rememberUpdatedState(isVr)
    val currentCamera by rememberUpdatedState(camera)

    LaunchedEffect(isVr) { tracked = emptyList() }
    LaunchedEffect(highlightId) {
        if (highlightId != null) {
            delay(350)
            highlightId = null
        }
    }

    fun handleFast(d: Detection) {
        val s = currentSettings
        val record = container.record(d.value, d.format, "camera")
        container.feedback.onScan(s)
        container.session.lastFastValue = d.value
        if (s.autoCopy) Actions.copy(context, d.value, quiet = true)
        onResult(record.id)
        if (s.autoOpenUrl) {
            val parsed = ContentParser.parse(d.value, d.format)
            if (parsed is UrlContent) Actions.openUrl(context, parsed.url)
        }
    }

    fun onFrame(frame: FrameResult) {
        val now = SystemClock.uptimeMillis()
        if (currentVr) {
            tracked = Tracker.update(tracked, frame, viewSize, now)
            for (d in frame.detections) {
                if (container.session.add(d.value, d.format) && currentSettings.vibrate) container.feedback.vibrate(25)
            }
        } else if (!handled) {
            val skip = container.session.lastFastValue
            val cx = frame.imageWidth / 2f
            val cy = frame.imageHeight / 2f
            val pick = frame.detections
                .filterNot { it.value == skip && now - enterTime < 2000 }
                .minByOrNull { d -> d.box?.let { (Offset(it.centerX(), it.centerY()) - Offset(cx, cy)).getDistance() } ?: Float.MAX_VALUE }
            if (pick != null) {
                handled = true
                handleFast(pick)
            }
        }
    }

    fun onCodeTapped(t: TrackedCode, longPress: Boolean) {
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
        Modifier
            .fillMaxSize()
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
            onCamera = onCamera,
            onFrame = { onFrame(it) },
        )
        if (isVr) {
            VrOverlay(
                tracked = tracked,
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
            modifier = Modifier.align(if (isVr) Alignment.TopCenter else Alignment.BottomCenter).padding(12.dp),
        )
    }
}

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
