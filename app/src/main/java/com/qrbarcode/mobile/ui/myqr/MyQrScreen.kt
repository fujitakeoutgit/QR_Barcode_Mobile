package com.qrbarcode.mobile.ui.myqr

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qrbarcode.mobile.AppContainer
import com.qrbarcode.mobile.data.CodeBuilders
import com.qrbarcode.mobile.data.MyContact
import com.qrbarcode.mobile.ui.common.CodeImageCard
import com.qrbarcode.mobile.ui.common.MenuButton
import com.qrbarcode.mobile.ui.theme.appBarColors
import com.qrbarcode.mobile.util.Actions
import com.qrbarcode.mobile.util.CodeImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyQrScreen(container: AppContainer, onOpenDrawer: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.state.collectAsStateWithLifecycle()
    val saved = settings.myContact?.takeIf { !it.isEmpty() }

    var editing by rememberSaveable { mutableStateOf(saved == null) }
    var name by rememberSaveable { mutableStateOf(saved?.name.orEmpty()) }
    var org by rememberSaveable { mutableStateOf(saved?.organization.orEmpty()) }
    var address by rememberSaveable { mutableStateOf(saved?.address.orEmpty()) }
    var phone by rememberSaveable { mutableStateOf(saved?.phone.orEmpty()) }
    var email by rememberSaveable { mutableStateOf(saved?.email.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(saved?.notes.orEmpty()) }

    fun fill(c: MyContact) {
        if (c.name.isNotBlank()) name = c.name
        if (c.organization.isNotBlank()) org = c.organization
        if (c.address.isNotBlank()) address = c.address
        if (c.phone.isNotBlank()) phone = c.phone
        if (c.email.isNotBlank()) email = c.email
        if (c.notes.isNotBlank()) notes = c.notes
    }

    val pickContact = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        if (uri != null) scope.launch {
            val c = withContext(Dispatchers.IO) { loadContact(context, uri) }
            if (c != null) fill(c) else Actions.toast(context, "Couldn't read that contact")
        }
    }
    val contactsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pickContact.launch(null) else Actions.toast(context, "Contacts permission is needed to import")
    }

    val qr by produceState<Bitmap?>(null, saved) {
        value = saved?.let { c -> withContext(Dispatchers.Default) { CodeImage.encodeOrQr(CodeBuilders.vcard(c), "QR_CODE") } }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("My QR") },
                navigationIcon = { MenuButton(onOpenDrawer) },
                actions = {
                    if (editing) {
                        IconButton(onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                                pickContact.launch(null)
                            } else {
                                contactsPermission.launch(Manifest.permission.READ_CONTACTS)
                            }
                        }) { Icon(Icons.Outlined.PersonOutline, "Import from contacts") }
                        IconButton(onClick = {
                            val c = MyContact(name.trim(), org.trim(), address.trim(), phone.trim(), email.trim(), notes.trim())
                            if (c.isEmpty()) {
                                Actions.toast(context, "Enter at least one field")
                            } else {
                                container.settings.update { it.copy(myContact = c) }
                                editing = false
                            }
                        }) { Icon(Icons.Outlined.Check, "Save") }
                    } else {
                        qr?.let { bmp -> IconButton(onClick = { Actions.shareImage(context, bmp) }) { Icon(Icons.Outlined.Share, "Share") } }
                        IconButton(onClick = { editing = true }) { Icon(Icons.Outlined.Edit, "Edit") }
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
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (editing || saved == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Person, null, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(16.dp))
                    Text("My QR", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Text("Share your contact info via QR.", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Only enter data you want to share. When done click ✓. Next time you open My QR your contact QR will be displayed.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Input("Full name", name) { name = it }
                Input("Organization", org) { org = it }
                Input("Address", address) { address = it }
                Input("Phone", phone, KeyboardType.Phone) { phone = it }
                Input("Email", email, KeyboardType.Email) { email = it }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                    qr?.let { CodeImageCard(it, maxWidth = 360.dp) }
                }
                Text(
                    saved.name.ifBlank { saved.email.ifBlank { saved.phone } },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (saved.organization.isNotBlank()) {
                    Text(saved.organization, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
                Text(
                    "Let someone scan this to save your contact.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun Input(label: String, value: String, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun loadContact(context: Context, uri: Uri): MyContact? = try {
    val resolver = context.contentResolver
    var contactId: String? = null
    var displayName = ""
    resolver.query(uri, arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            contactId = c.getString(0)
            displayName = c.getString(1).orEmpty()
        }
    }
    val id = contactId
    if (id == null) null else {
        var phone = ""
        var email = ""
        var org = ""
        var address = ""
        var note = ""
        resolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data.MIMETYPE, ContactsContract.Data.DATA1),
            "${ContactsContract.Data.CONTACT_ID} = ?",
            arrayOf(id),
            null,
        )?.use { c ->
            while (c.moveToNext()) {
                val mime = c.getString(0)
                val data = c.getString(1).orEmpty()
                when (mime) {
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> if (phone.isEmpty()) phone = data
                    ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE -> if (email.isEmpty()) email = data
                    ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE -> if (org.isEmpty()) org = data
                    ContactsContract.CommonDataKinds.StructuredPostal.CONTENT_ITEM_TYPE -> if (address.isEmpty()) address = data
                    ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE -> if (note.isEmpty()) note = data
                }
            }
        }
        MyContact(displayName, org, address.replace('\n', ' '), phone, email, note)
    }
} catch (e: Exception) {
    null
}
