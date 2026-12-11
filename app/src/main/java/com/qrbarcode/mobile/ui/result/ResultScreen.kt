package com.qrbarcode.mobile.ui.result

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qrbarcode.mobile.AppContainer
import com.qrbarcode.mobile.data.BarcodeContent
import com.qrbarcode.mobile.data.CalendarContent
import com.qrbarcode.mobile.data.ContactContent
import com.qrbarcode.mobile.data.ContentParser
import com.qrbarcode.mobile.data.EmailContent
import com.qrbarcode.mobile.data.FiducialContent
import com.qrbarcode.mobile.data.GeoContent
import com.qrbarcode.mobile.data.ParsedContent
import com.qrbarcode.mobile.data.PhoneContent
import com.qrbarcode.mobile.data.ProductContent
import com.qrbarcode.mobile.data.SmsContent
import com.qrbarcode.mobile.data.TextContent
import com.qrbarcode.mobile.data.UrlContent
import com.qrbarcode.mobile.data.WifiContent
import com.qrbarcode.mobile.ui.common.BackButton
import com.qrbarcode.mobile.ui.common.CodeImageCard
import com.qrbarcode.mobile.ui.common.TypeIcon
import com.qrbarcode.mobile.ui.theme.StarColor
import com.qrbarcode.mobile.ui.theme.appBarColors
import com.qrbarcode.mobile.util.Actions
import com.qrbarcode.mobile.util.CodeImage
import com.qrbarcode.mobile.util.Formats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId

private data class ResultAction(val label: String, val icon: ImageVector, val onClick: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultScreen(container: AppContainer, id: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val record by container.history.observe(id).collectAsStateWithLifecycle(initialValue = container.history.get(id))
    val r = record
    if (r == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val parsed = remember(r.value, r.format) { ContentParser.parse(r.value, r.format) }
    val bitmap by produceState<Bitmap?>(null, r.value, r.format) {
        value = withContext(Dispatchers.Default) { CodeImage.encodeOrQr(r.value, r.format) }
    }
    val saved = container.history.isSaved(r.id)
    var menuOpen by remember { mutableStateOf(false) }
    var editingNote by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(if (r.source == "create") "Create" else "Scan") },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "More") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            bitmap?.let { bmp ->
                                DropdownMenuItem(
                                    text = { Text("Share image") },
                                    leadingIcon = { Icon(Icons.Outlined.Image, null) },
                                    onClick = { menuOpen = false; Actions.shareImage(context, bmp) },
                                )
                            }
                            if (!saved) {
                                DropdownMenuItem(
                                    text = { Text("Save to history") },
                                    leadingIcon = { Icon(Icons.Outlined.BookmarkAdd, null) },
                                    onClick = { menuOpen = false; container.history.saveTransient(r.id) },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Delete") },
                                leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                                onClick = { menuOpen = false; container.history.delete(r.id) },
                            )
                        }
                    }
                },
                colors = appBarColors(),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            // Header: type, date, format, note + favorite.
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TypeIcon(parsed.type, size = 30.dp)
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(parsed.type.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "${Formats.dateTime(r.timestamp)}, ${r.format}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { editingNote = true }) { Icon(Icons.Outlined.EditNote, "Note") }
                IconButton(onClick = { container.history.setFavorite(r.id, !r.favorite) }) {
                    if (r.favorite) Icon(Icons.Filled.Star, "Unfavorite", tint = StarColor)
                    else Icon(Icons.Outlined.StarBorder, "Favorite")
                }
            }
            HorizontalDivider()

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                if (r.note.isNotBlank()) {
                    Text(r.note, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(8.dp))
                }
                if (parsed is UrlContent) {
                    Text(
                        parsed.url,
                        fontSize = 22.sp,
                        lineHeight = 28.sp,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier.clickable { Actions.openUrl(context, parsed.url) },
                    )
                } else {
                    SelectionContainer {
                        Text(parsed.displayText, fontSize = 20.sp, lineHeight = 27.sp)
                    }
                }
                if (!saved) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Not saved in history",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider()

            val actions = remember(parsed, r.value) { buildActions(context, parsed, r.value) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 12.dp),
            ) {
                actions.forEach { a -> ActionButton(a) }
            }
            HorizontalDivider()

            bitmap?.let { bmp ->
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CodeImageCard(bmp)
                }
            }
        }
    }

    if (editingNote) {
        var text by rememberSaveable { mutableStateOf(r.note) }
        AlertDialog(
            onDismissRequest = { editingNote = false },
            title = { Text("Note") },
            text = {
                OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("Add a note") }, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TextButton(onClick = {
                    container.history.setNote(r.id, text.trim())
                    editingNote = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingNote = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ActionButton(action: ResultAction) {
    Column(
        Modifier
            .width(96.dp)
            .clickable(onClick = action.onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(action.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(8.dp))
        Text(action.label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun buildActions(context: android.content.Context, p: ParsedContent, raw: String): List<ResultAction> {
    val list = mutableListOf<ResultAction>()
    when (p) {
        is UrlContent -> list += ResultAction("Open", Icons.Outlined.OpenInBrowser) { Actions.openUrl(context, p.url) }
        is ContactContent -> {
            list += ResultAction("Add", Icons.Outlined.PersonAdd) {
                val intent = Intent(ContactsContract.Intents.Insert.ACTION)
                    .setType(ContactsContract.RawContacts.CONTENT_TYPE)
                    .putExtra(ContactsContract.Intents.Insert.NAME, p.name)
                    .putExtra(ContactsContract.Intents.Insert.COMPANY, p.organization)
                    .putExtra(ContactsContract.Intents.Insert.JOB_TITLE, p.title)
                    .putExtra(ContactsContract.Intents.Insert.NOTES, p.note)
                p.phones.getOrNull(0)?.let { intent.putExtra(ContactsContract.Intents.Insert.PHONE, it) }
                p.phones.getOrNull(1)?.let { intent.putExtra(ContactsContract.Intents.Insert.SECONDARY_PHONE, it) }
                p.emails.getOrNull(0)?.let { intent.putExtra(ContactsContract.Intents.Insert.EMAIL, it) }
                p.emails.getOrNull(1)?.let { intent.putExtra(ContactsContract.Intents.Insert.SECONDARY_EMAIL, it) }
                p.addresses.firstOrNull()?.let { intent.putExtra(ContactsContract.Intents.Insert.POSTAL, it) }
                Actions.start(context, intent)
            }
            p.phones.firstOrNull()?.let { n ->
                list += ResultAction("Call", Icons.Outlined.Call) { Actions.start(context, Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null))) }
            }
            p.emails.firstOrNull()?.let { e ->
                list += ResultAction("Email", Icons.Outlined.Email) { Actions.start(context, Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", e, null))) }
            }
        }
        is EmailContent -> list += ResultAction("Send", Icons.AutoMirrored.Filled.Send) {
            Actions.start(
                context,
                Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
                    .putExtra(Intent.EXTRA_EMAIL, arrayOf(p.to))
                    .putExtra(Intent.EXTRA_SUBJECT, p.subject)
                    .putExtra(Intent.EXTRA_TEXT, p.body),
            )
        }
        is PhoneContent -> list += ResultAction("Call", Icons.Outlined.Call) {
            Actions.start(context, Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", p.number, null)))
        }
        is SmsContent -> list += ResultAction("Send", Icons.AutoMirrored.Filled.Send) {
            Actions.start(context, Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", p.number, null)).putExtra("sms_body", p.message))
        }
        is GeoContent -> list += ResultAction("Map", Icons.Outlined.Map) {
            val label = p.query?.takeIf { it.isNotBlank() }?.let { "(" + Uri.encode(it) + ")" } ?: ""
            Actions.start(context, Intent(Intent.ACTION_VIEW, Uri.parse("geo:${p.latitude},${p.longitude}?q=${p.latitude},${p.longitude}$label")))
        }
        is CalendarContent -> list += ResultAction("Add event", Icons.Outlined.Event) {
            val zone = ZoneId.systemDefault()
            val intent = Intent(Intent.ACTION_INSERT)
                .setData(CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE, p.summary)
                .putExtra(CalendarContract.Events.EVENT_LOCATION, p.location)
                .putExtra(CalendarContract.Events.DESCRIPTION, p.description)
                .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, p.allDay)
            p.start?.let { intent.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, it.atZone(zone).toInstant().toEpochMilli()) }
            p.end?.let { intent.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, it.atZone(zone).toInstant().toEpochMilli()) }
            Actions.start(context, intent)
        }
        is WifiContent -> {
            list += ResultAction("Connect", Icons.Outlined.Wifi) { connectWifi(context, p) }
            if (p.password.isNotEmpty()) {
                list += ResultAction("Password", Icons.Outlined.Key) { Actions.copy(context, p.password) }
            }
        }
        is ProductContent -> list += ResultAction("Search", Icons.Outlined.Search) { Actions.webSearch(context, p.code) }
        is BarcodeContent -> list += ResultAction("Search", Icons.Outlined.Search) { Actions.webSearch(context, p.text) }
        is TextContent -> list += ResultAction("Search", Icons.Outlined.Search) { Actions.webSearch(context, p.text) }
        is FiducialContent -> Unit
    }
    list += ResultAction("Share", Icons.Outlined.Share) { Actions.shareText(context, raw) }
    list += ResultAction("Copy", Icons.Outlined.ContentCopy) {
        Actions.copy(context, if (p is UrlContent) p.url else raw)
    }
    return list
}

private fun connectWifi(context: android.content.Context, w: WifiContent) {
    val sec = w.security.uppercase()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && (sec.startsWith("WPA") || sec.isBlank() || sec == "NONE" || sec == "NOPASS")) {
        val builder = WifiNetworkSuggestion.Builder().setSsid(w.ssid).setIsHiddenSsid(w.hidden)
        if (sec.startsWith("WPA") && w.password.isNotEmpty()) builder.setWpa2Passphrase(w.password)
        val intent = Intent(Settings.ACTION_WIFI_ADD_NETWORKS)
            .putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, arrayListOf(builder.build()))
        if (Actions.start(context, intent)) return
    }
    // Older Android or WEP: copy the password and open Wi-Fi settings.
    if (w.password.isNotEmpty()) Actions.copy(context, w.password, quiet = true)
    Actions.toast(context, "Password copied. Choose \"${w.ssid}\" in Wi-Fi settings.")
    Actions.start(context, Intent(Settings.ACTION_WIFI_SETTINGS))
}
