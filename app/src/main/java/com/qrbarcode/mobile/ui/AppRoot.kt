package com.qrbarcode.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBox
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.qrbarcode.mobile.AppContainer
import com.qrbarcode.mobile.data.ContentParser
import com.qrbarcode.mobile.data.BarcodeFormats
import com.qrbarcode.mobile.data.FiducialFamily
import com.qrbarcode.mobile.scan.Detection
import com.qrbarcode.mobile.scan.ImageScanner
import com.qrbarcode.mobile.ui.common.TypeIcon
import com.qrbarcode.mobile.ui.create.CreateFormScreen
import com.qrbarcode.mobile.ui.create.CreateKind
import com.qrbarcode.mobile.ui.create.CreateScreen
import com.qrbarcode.mobile.ui.history.HistoryScreen
import com.qrbarcode.mobile.ui.myqr.MyQrScreen
import com.qrbarcode.mobile.ui.result.ResultScreen
import com.qrbarcode.mobile.ui.scan.ScanScreen
import com.qrbarcode.mobile.ui.settings.SettingsScreen
import com.qrbarcode.mobile.ui.theme.LocalBarColor
import com.qrbarcode.mobile.util.Actions
import kotlinx.coroutines.launch

object Routes {
    const val SCAN = "scan"
    const val HISTORY = "history"
    const val FAVORITES = "favorites"
    const val MY_QR = "myqr"
    const val CREATE = "create"
    const val CREATE_FORM = "create/{kind}"
    const val RESULT = "result/{id}"
    const val SETTINGS = "settings"
    fun result(id: Long) = "result/$id"
    fun createForm(kind: CreateKind) = "create/${kind.name}"
}

private enum class DrawerItem(val label: String, val icon: ImageVector, val route: String?) {
    SCAN("Scan", Icons.Outlined.CropFree, Routes.SCAN),
    SCAN_IMAGE("Scan Image", Icons.Outlined.Image, null),
    FAVORITES("Favorites", Icons.Outlined.StarBorder, Routes.FAVORITES),
    HISTORY("History", Icons.Outlined.History, Routes.HISTORY),
    MY_QR("My QR", Icons.Outlined.AccountBox, Routes.MY_QR),
    CREATE("Create QR", Icons.Outlined.Edit, Routes.CREATE),
    SETTINGS("Settings", Icons.Outlined.Settings, Routes.SETTINGS),
}

@Composable
fun AppRoot(container: AppContainer) {
    val nav = rememberNavController()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route

    var scanningImage by remember { mutableStateOf(false) }
    var imageResults by remember { mutableStateOf<List<Detection>>(emptyList()) }

    val openResult: (Long) -> Unit = { id -> nav.navigate(Routes.result(id)) }
    val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }

    fun recordAndOpen(d: Detection) {
        val rec = container.record(d.value, d.format, "image")
        container.feedback.onScan(container.settings.state.value)
        openResult(rec.id)
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                scanningImage = true
                val s = container.settings.state.value
                // A single picture can afford every tag family, except error-prone ones not turned on.
                val families = if (s.fiducialsEnabled) {
                    FiducialFamily.entries.filter { it.name in s.fiducialFamilies || !it.errorProne }
                } else {
                    emptyList()
                }
                val found = ImageScanner.scan(context, uri, BarcodeFormats.forStillImage(s.barcodeFormats), families)
                scanningImage = false
                when (found.size) {
                    0 -> Actions.toast(context, "No QR code or barcode found in that image")
                    1 -> recordAndOpen(found.first())
                    else -> imageResults = found
                }
            }
        }
    }

    fun onDrawerItem(item: DrawerItem) {
        scope.launch { drawerState.close() }
        when {
            item == DrawerItem.SCAN_IMAGE ->
                pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            item.route == Routes.SCAN -> nav.popBackStack(Routes.SCAN, inclusive = false)
            item.route != null && item.route != route -> nav.navigate(item.route) {
                popUpTo(Routes.SCAN)
                launchSingleTop = true
            }
        }
    }

    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }

    ModalNavigationDrawer(
        drawerState = drawerState,
        // Swipe-to-open would fight with camera gestures; the menu button opens it.
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface,
                drawerShape = androidx.compose.ui.graphics.RectangleShape,
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(LocalBarColor.current)
                        .statusBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.QrCodeScanner, null, tint = Color.White, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(16.dp))
                    Text("QR Barcode Scanner", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                }
                DrawerItem.entries.forEach { item ->
                    val selected = item.route != null && item.route == route
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .background(if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
                            .clickable { onDrawerItem(item) }
                            .padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            item.icon,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(Modifier.width(24.dp))
                        Text(
                            item.label,
                            fontSize = 18.sp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    HorizontalDivider()
                }
            }
        },
    ) {
        NavHost(navController = nav, startDestination = Routes.SCAN) {
            composable(Routes.SCAN) {
                ScanScreen(
                    container = container,
                    onOpenDrawer = openDrawer,
                    onScanImage = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    onResult = openResult,
                )
            }
            composable(Routes.RESULT, arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                ResultScreen(container, id = e.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
            }
            composable(Routes.HISTORY) {
                HistoryScreen(container, favoritesOnly = false, onOpenDrawer = openDrawer, onOpen = openResult)
            }
            composable(Routes.FAVORITES) {
                HistoryScreen(container, favoritesOnly = true, onOpenDrawer = openDrawer, onOpen = openResult)
            }
            composable(Routes.MY_QR) {
                MyQrScreen(container, onOpenDrawer = openDrawer)
            }
            composable(Routes.CREATE) {
                CreateScreen(onOpenDrawer = openDrawer, onSelect = { nav.navigate(Routes.createForm(it)) })
            }
            composable(Routes.CREATE_FORM) { e ->
                val kind = CreateKind.entries.firstOrNull { it.name == e.arguments?.getString("kind") } ?: CreateKind.TEXT
                CreateFormScreen(
                    container = container,
                    kind = kind,
                    onBack = { nav.popBackStack() },
                    onCreated = { id -> nav.navigate(Routes.result(id)) { popUpTo(Routes.CREATE) } },
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(container, onOpenDrawer = openDrawer)
            }
        }
    }

    if (scanningImage) {
        Dialog(onDismissRequest = {}) {
            Box(
                Modifier
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.large)
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
        }
    }

    if (imageResults.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { imageResults = emptyList() },
            title = { Text("${imageResults.size} codes found") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(imageResults) { d ->
                        val parsed = remember(d) { ContentParser.parse(d.value, d.format) }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    imageResults = emptyList()
                                    recordAndOpen(d)
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TypeIcon(parsed.type, size = 24.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(d.format, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(parsed.displayText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val s = container.settings.state.value
                    imageResults.reversed().forEach { container.history.add(it.value, it.format, "image", persist = true, keepDuplicates = s.keepDuplicates) }
                    Actions.toast(context, "Saved ${imageResults.size} to history")
                    imageResults = emptyList()
                }) { Text("Save all") }
            },
            dismissButton = { TextButton(onClick = { imageResults = emptyList() }) { Text("Close") } },
        )
    }
}
