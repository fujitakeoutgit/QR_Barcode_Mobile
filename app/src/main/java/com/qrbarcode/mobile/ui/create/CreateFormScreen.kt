package com.qrbarcode.mobile.ui.create

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.qrbarcode.mobile.AppContainer
import com.qrbarcode.mobile.data.CodeBuilders
import com.qrbarcode.mobile.data.FiducialFamily
import com.qrbarcode.mobile.data.MyContact
import com.qrbarcode.mobile.ui.common.BackButton
import com.qrbarcode.mobile.ui.theme.appBarColors
import com.qrbarcode.mobile.util.CodeImage
import com.qrbarcode.mobile.util.Formats
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private sealed class Field(val key: String, val label: String) {
    class Input(
        key: String,
        label: String,
        val keyboard: KeyboardType = KeyboardType.Text,
        val multiline: Boolean = false,
        val hint: String = "",
    ) : Field(key, label)

    class DateTime(key: String, label: String) : Field(key, label)
    class Choice(key: String, label: String, val options: List<Pair<String, String>>) : Field(key, label)
    class Check(key: String, label: String) : Field(key, label)
}

private fun fieldsFor(kind: CreateKind): List<Field> = when (kind) {
    CreateKind.CLIPBOARD -> listOf(Field.Input("text", "Content", multiline = true))
    CreateKind.URL -> listOf(Field.Input("url", "URL", KeyboardType.Uri))
    CreateKind.TEXT -> listOf(Field.Input("text", "Text", multiline = true))
    CreateKind.CONTACT -> listOf(
        Field.Input("name", "Full name"),
        Field.Input("org", "Organization"),
        Field.Input("address", "Address"),
        Field.Input("phone", "Phone", KeyboardType.Phone),
        Field.Input("email", "Email", KeyboardType.Email),
        Field.Input("notes", "Notes", multiline = true),
    )
    CreateKind.EMAIL -> listOf(
        Field.Input("to", "To", KeyboardType.Email),
        Field.Input("subject", "Subject"),
        Field.Input("body", "Message", multiline = true),
    )
    CreateKind.SMS -> listOf(
        Field.Input("phone", "Phone number", KeyboardType.Phone),
        Field.Input("message", "Message", multiline = true),
    )
    CreateKind.GEO -> listOf(
        Field.Input("lat", "Latitude", KeyboardType.Decimal, hint = "e.g. 44.9778"),
        Field.Input("lng", "Longitude", KeyboardType.Decimal, hint = "e.g. -93.2650"),
        Field.Input("query", "Label (optional)"),
    )
    CreateKind.PHONE -> listOf(Field.Input("phone", "Phone number", KeyboardType.Phone))
    CreateKind.CALENDAR -> listOf(
        Field.Input("title", "Event title"),
        Field.DateTime("start", "Starts"),
        Field.DateTime("end", "Ends"),
        Field.Input("location", "Location"),
        Field.Input("description", "Description", multiline = true),
    )
    CreateKind.WIFI -> listOf(
        Field.Input("ssid", "Network name (SSID)"),
        Field.Input("password", "Password", KeyboardType.Password),
        Field.Choice("security", "Security", listOf("WPA" to "WPA/WPA2/WPA3", "WEP" to "WEP", "None" to "None")),
        Field.Check("hidden", "Hidden network"),
    )
    CreateKind.FIDUCIAL -> listOf(
        Field.Choice("family", "Tag family", FiducialFamily.entries.map { it.name to it.label }),
        Field.Input("id", "Tag ID", KeyboardType.Number),
    )
    else -> listOf(
        Field.Input("content", "Content", if (kind.numeric) KeyboardType.Number else KeyboardType.Text, hint = kind.hint),
    )
}

private fun defaults(kind: CreateKind): Map<String, String> {
    val start = LocalDateTime.now().plusHours(1).truncatedTo(ChronoUnit.HOURS)
    val zone = ZoneId.systemDefault()
    return when (kind) {
        CreateKind.URL -> mapOf("url" to "https://")
        CreateKind.CALENDAR -> mapOf(
            "start" to start.atZone(zone).toInstant().toEpochMilli().toString(),
            "end" to start.plusHours(1).atZone(zone).toInstant().toEpochMilli().toString(),
        )
        CreateKind.WIFI -> mapOf("security" to "WPA", "hidden" to "false")
        CreateKind.FIDUCIAL -> mapOf("family" to FiducialFamily.APRILTAG_36H11.name, "id" to "0")
        else -> emptyMap()
    }
}

private data class Built(val content: String, val format: String)

private fun build(kind: CreateKind, v: Map<String, String>): Result<Built> = runCatching {
    fun f(key: String) = v[key].orEmpty()
    fun req(key: String, label: String): String = f(key).trim().ifEmpty { error("$label is required") }
    val zone = ZoneId.systemDefault()
    when (kind) {
        CreateKind.CLIPBOARD, CreateKind.TEXT -> Built(f("text").ifBlank { error("Enter some text") }, "QR_CODE")
        CreateKind.URL -> {
            val url = req("url", "URL")
            if (url == "https://" || url == "http://") error("URL is required")
            Built(if (Regex("^(?i)[a-z][a-z0-9+.-]*:").containsMatchIn(url)) url else "https://$url", "QR_CODE")
        }
        CreateKind.CONTACT -> {
            val c = MyContact(f("name"), f("org"), f("address"), f("phone"), f("email"), f("notes"))
            if (c.isEmpty()) error("Fill in at least one field")
            Built(CodeBuilders.vcard(c), "QR_CODE")
        }
        CreateKind.EMAIL -> Built(CodeBuilders.email(req("to", "Email address"), f("subject"), f("body")), "QR_CODE")
        CreateKind.SMS -> Built(CodeBuilders.sms(req("phone", "Phone number"), f("message")), "QR_CODE")
        CreateKind.PHONE -> Built(CodeBuilders.phone(req("phone", "Phone number")), "QR_CODE")
        CreateKind.GEO -> {
            val lat = f("lat").trim().toDoubleOrNull()?.takeIf { it in -90.0..90.0 } ?: error("Latitude must be between -90 and 90")
            val lng = f("lng").trim().toDoubleOrNull()?.takeIf { it in -180.0..180.0 } ?: error("Longitude must be between -180 and 180")
            Built(CodeBuilders.geo(lat, lng, f("query")), "QR_CODE")
        }
        CreateKind.CALENDAR -> {
            val start = LocalDateTime.ofInstant(Instant.ofEpochMilli(f("start").toLong()), zone)
            val end = LocalDateTime.ofInstant(Instant.ofEpochMilli(f("end").toLong()), zone)
            if (end.isBefore(start)) error("The event must end after it starts")
            Built(CodeBuilders.event(req("title", "Event title"), f("location"), f("description"), start, end), "QR_CODE")
        }
        CreateKind.WIFI -> {
            val sec = f("security").ifBlank { "WPA" }
            val ssid = req("ssid", "Network name")
            if (sec != "None" && f("password").isEmpty()) error("Password is required for $sec networks")
            Built(CodeBuilders.wifi(ssid, f("password"), sec, f("hidden") == "true"), "QR_CODE")
        }
        CreateKind.FIDUCIAL -> {
            val family = FiducialFamily.entries.firstOrNull { it.name == f("family") } ?: FiducialFamily.APRILTAG_36H11
            val id = f("id").trim().toIntOrNull()?.takeIf { it in 0 until family.size }
                ?: error("ID must be between 0 and ${family.size - 1} for ${family.label}")
            Built(id.toString(), family.formatName)
        }
        else -> {
            val content = req("content", "Content")
            val format = kind.barcodeFormat!!
            try {
                CodeImage.encode(content, format)
            } catch (e: Exception) {
                error("Can't encode that as ${kind.label}. ${kind.hint}.")
            }
            Built(content, format)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateFormScreen(container: AppContainer, kind: CreateKind, onBack: () -> Unit, onCreated: (Long) -> Unit) {
    val clipboard = LocalClipboardManager.current
    val fields = remember(kind) { fieldsFor(kind) }
    val values = remember(kind) { mutableStateMapOf<String, String>().apply { putAll(defaults(kind)) } }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    if (kind == CreateKind.CLIPBOARD) {
        LaunchedEffect(Unit) {
            // Clipboard can only be read once the window has focus.
            delay(300)
            clipboard.getText()?.text?.let { if (values["text"].isNullOrEmpty()) values["text"] = it }
        }
    }

    fun submit() {
        build(kind, values).fold(
            onSuccess = { b ->
                error = null
                val rec = container.record(b.content, b.format, "create")
                onCreated(rec.id)
            },
            onFailure = { error = it.message ?: "Invalid input" },
        )
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Create") },
                navigationIcon = { BackButton(onBack) },
                actions = { IconButton(onClick = { submit() }) { Icon(Icons.Outlined.Check, "Create") } },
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
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(kind.icon, null, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(16.dp))
                Text(kind.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            if (kind.hint.isNotBlank()) {
                Text(kind.hint, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            fields.forEach { field ->
                when (field) {
                    is Field.Input -> OutlinedTextField(
                        value = values[field.key].orEmpty(),
                        onValueChange = { values[field.key] = it; error = null },
                        label = { Text(field.label) },
                        placeholder = if (field.hint.isNotBlank() && kind.isQr) ({ Text(field.hint) }) else null,
                        singleLine = !field.multiline,
                        minLines = if (field.multiline) 4 else 1,
                        keyboardOptions = KeyboardOptions(keyboardType = field.keyboard),
                        trailingIcon = if (kind == CreateKind.CLIPBOARD) ({
                            IconButton(onClick = { clipboard.getText()?.text?.let { values[field.key] = it } }) {
                                Icon(Icons.Outlined.ContentPaste, "Paste")
                            }
                        }) else null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    is Field.DateTime -> DateTimeField(field.label, values[field.key]?.toLongOrNull() ?: System.currentTimeMillis()) {
                        values[field.key] = it.toString()
                        error = null
                    }
                    is Field.Choice -> Column {
                        Text(field.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            field.options.forEach { (value, label) ->
                                FilterChip(
                                    selected = values[field.key] == value,
                                    onClick = { values[field.key] = value; error = null },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                    is Field.Check -> Row(
                        Modifier.clickable { values[field.key] = (values[field.key] != "true").toString() },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = values[field.key] == "true", onCheckedChange = { values[field.key] = it.toString() })
                        Text(field.label)
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun DateTimeField(label: String, millis: Long, onChange: (Long) -> Unit) {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val current = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), zone)
    OutlinedTextField(
        value = Formats.dateTime(current),
        onValueChange = {},
        readOnly = true,
        enabled = false,
        label = { Text(label) },
        trailingIcon = { Icon(Icons.Outlined.Event, null) },
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            disabledTextColor = MaterialTheme.colorScheme.onSurface,
            disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            disabledBorderColor = MaterialTheme.colorScheme.outline,
            disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                DatePickerDialog(context, { _, y, m, d ->
                    TimePickerDialog(context, { _, h, min ->
                        val picked = LocalDateTime.of(y, m + 1, d, h, min)
                        onChange(picked.atZone(zone).toInstant().toEpochMilli())
                    }, current.hour, current.minute, DateFormat.is24HourFormat(context)).show()
                }, current.year, current.monthValue - 1, current.dayOfMonth).show()
            },
    )
}
