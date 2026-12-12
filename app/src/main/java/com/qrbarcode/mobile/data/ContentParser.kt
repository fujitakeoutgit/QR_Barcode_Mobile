package com.qrbarcode.mobile.data

import java.net.URLDecoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

enum class ContentType(val label: String) {
    URL("URL"),
    TEXT("Text"),
    CONTACT("Contact"),
    EMAIL("Email"),
    PHONE("Phone"),
    SMS("SMS"),
    GEO("Geo"),
    CALENDAR("Calendar"),
    WIFI("Wifi"),
    PRODUCT("Product"),
    BARCODE("Barcode"),
    FIDUCIAL("Fiducial tag"),
}

sealed interface ParsedContent {
    val type: ContentType
    val displayText: String
}

data class UrlContent(val url: String) : ParsedContent {
    override val type get() = ContentType.URL
    override val displayText get() = url
}

data class TextContent(val text: String) : ParsedContent {
    override val type get() = ContentType.TEXT
    override val displayText get() = text
}

data class ProductContent(val code: String) : ParsedContent {
    override val type get() = ContentType.PRODUCT
    override val displayText get() = code
}

data class BarcodeContent(val text: String) : ParsedContent {
    override val type get() = ContentType.BARCODE
    override val displayText get() = text
}

data class FiducialContent(val family: FiducialFamily?, val id: String) : ParsedContent {
    override val type get() = ContentType.FIDUCIAL
    override val displayText get() = "${family?.label ?: "Tag"} · ID $id"
}

data class ContactContent(
    val name: String,
    val organization: String,
    val title: String,
    val phones: List<String>,
    val emails: List<String>,
    val addresses: List<String>,
    val urls: List<String>,
    val note: String,
) : ParsedContent {
    override val type get() = ContentType.CONTACT
    override val displayText
        get() = (listOf(name, title, organization) + phones + emails + addresses + urls + listOf(note))
            .filter { it.isNotBlank() }
            .joinToString("\n")
}

data class EmailContent(val to: String, val subject: String, val body: String) : ParsedContent {
    override val type get() = ContentType.EMAIL
    override val displayText
        get() = buildString {
            append(to)
            if (subject.isNotBlank()) append("\nSubject: ").append(subject)
            if (body.isNotBlank()) append("\n\n").append(body)
        }
}

data class PhoneContent(val number: String) : ParsedContent {
    override val type get() = ContentType.PHONE
    override val displayText get() = number
}

data class SmsContent(val number: String, val message: String) : ParsedContent {
    override val type get() = ContentType.SMS
    override val displayText
        get() = if (message.isBlank()) number else "$number\n\n$message"
}

data class GeoContent(val latitude: Double, val longitude: Double, val query: String?) : ParsedContent {
    override val type get() = ContentType.GEO
    override val displayText
        get() = "$latitude, $longitude" + (query?.takeIf { it.isNotBlank() }?.let { "\n$it" } ?: "")
}

data class CalendarContent(
    val summary: String,
    val location: String,
    val description: String,
    val start: LocalDateTime?,
    val end: LocalDateTime?,
    val allDay: Boolean,
) : ParsedContent {
    override val type get() = ContentType.CALENDAR
    override val displayText
        get() = buildList {
            if (summary.isNotBlank()) add(summary)
            val fmt = if (allDay) DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")
            else DateTimeFormatter.ofPattern("EEE, MMM d, yyyy h:mm a")
            start?.let { s -> add(fmt.format(s) + (end?.let { " – " + fmt.format(it) } ?: "")) }
            if (location.isNotBlank()) add(location)
            if (description.isNotBlank()) add(description)
        }.joinToString("\n")
}

data class WifiContent(
    val ssid: String,
    val password: String,
    val security: String,
    val hidden: Boolean,
) : ParsedContent {
    override val type get() = ContentType.WIFI
    override val displayText
        get() = buildString {
            append("Network: ").append(ssid)
            if (password.isNotEmpty()) append("\nPassword: ").append(password)
            append("\nSecurity: ").append(security.ifBlank { "None" })
            if (hidden) append("\nHidden network")
        }
}

object Formats1D {
    val PRODUCT = setOf("EAN_13", "EAN_8", "UPC_A", "UPC_E")
    val ONE_D = PRODUCT + setOf(
        "CODE_128", "CODE_39", "CODE_93", "CODABAR", "ITF",
        "DATA_BAR", "DATA_BAR_EXPANDED", "DATA_BAR_LIMITED", "DX_FILM_EDGE",
    )
}

object ContentParser {
    private val urlRegex = Regex("^(?i)(https?|ftp)://\\S+$")
    private val wwwRegex = Regex("^(?i)www\\.[^\\s.]+\\.\\S+$")
    private val emailRegex = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun parse(raw: String, format: String): ParsedContent {
        val t = raw.trim()
        val upper = t.uppercase()
        return try {
            when {
                FiducialFamily.fromFormat(format) != null -> FiducialContent(FiducialFamily.fromFormat(format), t)
                format in Formats1D.PRODUCT && t.isNotEmpty() && t.all { it.isDigit() } -> ProductContent(t)
                upper.startsWith("WIFI:") -> parseWifi(t.substring(5))
                upper.startsWith("MECARD:") -> parseMecard(t.substring(7))
                upper.startsWith("BEGIN:VCARD") -> parseVcard(t)
                upper.startsWith("BEGIN:VEVENT") || upper.startsWith("BEGIN:VCALENDAR") -> parseEvent(t)
                upper.startsWith("MATMSG:") -> parseMatmsg(t.substring(7))
                upper.startsWith("MAILTO:") -> parseMailto(t.substring(7))
                upper.startsWith("TEL:") -> PhoneContent(t.substring(4))
                upper.startsWith("SMSTO:") || upper.startsWith("MMSTO:") -> parseSmsTo(t.substring(6))
                upper.startsWith("SMS:") -> parseSmsUri(t.substring(4))
                upper.startsWith("GEO:") -> parseGeo(t.substring(4)) ?: TextContent(raw)
                upper.startsWith("MEBKM:") -> keyValues(t.substring(6))["URL"]?.firstOrNull()
                    ?.let { UrlContent(normalizeUrl(it)) } ?: TextContent(raw)
                upper.startsWith("URLTO:") -> UrlContent(normalizeUrl(t.substring(6)))
                urlRegex.matches(t) -> UrlContent(t)
                wwwRegex.matches(t) -> UrlContent("http://$t")
                emailRegex.matches(t) -> EmailContent(t, "", "")
                format in Formats1D.ONE_D -> BarcodeContent(t)
                else -> TextContent(raw)
            }
        } catch (e: Exception) {
            if (format in Formats1D.ONE_D) BarcodeContent(raw) else TextContent(raw)
        }
    }

    fun normalizeUrl(s: String): String {
        val t = s.trim()
        return if (Regex("^(?i)[a-z][a-z0-9+.-]*://").containsMatchIn(t)) t else "http://$t"
    }

    // ---- helpers -------------------------------------------------------------------------

    /** Splits on [sep] where it is not escaped with a backslash. Escapes are kept. */
    private fun splitUnescaped(s: String, sep: Char): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                sb.append(c).append(s[i + 1])
                i += 2
                continue
            }
            if (c == sep) {
                out += sb.toString()
                sb.clear()
            } else {
                sb.append(c)
            }
            i++
        }
        out += sb.toString()
        return out
    }

    private fun unescape(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                val n = s[i + 1]
                sb.append(if (n == 'n' || n == 'N') '\n' else n)
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    /** Parses `KEY:value;KEY:value;;` (MECARD / WIFI / MATMSG style). */
    private fun keyValues(body: String): Map<String, List<String>> {
        val map = LinkedHashMap<String, MutableList<String>>()
        for (part in splitUnescaped(body, ';')) {
            val idx = part.indexOf(':')
            if (idx <= 0) continue
            val key = part.substring(0, idx).trim().uppercase()
            map.getOrPut(key) { mutableListOf() } += unescape(part.substring(idx + 1))
        }
        return map
    }

    private fun parseWifi(body: String): ParsedContent {
        val kv = keyValues(body)
        val type = kv["T"]?.firstOrNull().orEmpty()
        return WifiContent(
            ssid = kv["S"]?.firstOrNull().orEmpty(),
            password = kv["P"]?.firstOrNull().orEmpty(),
            security = if (type.equals("nopass", true)) "None" else type,
            hidden = kv["H"]?.firstOrNull().equals("true", ignoreCase = true),
        )
    }

    private fun parseMecard(body: String): ParsedContent {
        val kv = keyValues(body)
        val rawName = kv["N"]?.firstOrNull().orEmpty()
        val name = if (rawName.contains(',')) rawName.split(',', limit = 2).let { "${it[1].trim()} ${it[0].trim()}".trim() } else rawName
        return ContactContent(
            name = name,
            organization = kv["ORG"]?.firstOrNull().orEmpty(),
            title = kv["TITLE"]?.firstOrNull().orEmpty(),
            phones = kv["TEL"].orEmpty(),
            emails = kv["EMAIL"].orEmpty(),
            addresses = kv["ADR"].orEmpty(),
            urls = kv["URL"].orEmpty(),
            note = kv["NOTE"]?.firstOrNull().orEmpty(),
        )
    }

    /** Unfolds RFC 5545 / vCard continuation lines and returns (NAME, rawValue) pairs. */
    private fun contentLines(text: String): List<Pair<String, String>> {
        val unfolded = mutableListOf<String>()
        text.replace("\r\n", "\n").replace('\r', '\n').split('\n').forEach { line ->
            if ((line.startsWith(" ") || line.startsWith("\t")) && unfolded.isNotEmpty()) {
                unfolded[unfolded.size - 1] = unfolded.last() + line.substring(1)
            } else if (line.isNotBlank()) {
                unfolded += line
            }
        }
        return unfolded.mapNotNull { line ->
            val idx = line.indexOf(':')
            if (idx <= 0) return@mapNotNull null
            val name = line.substring(0, idx).substringBefore(';').substringAfter('.').trim().uppercase()
            name to line.substring(idx + 1)
        }
    }

    private fun parseVcard(text: String): ParsedContent {
        var fn = ""
        var n = ""
        var org = ""
        var title = ""
        var note = ""
        val phones = mutableListOf<String>()
        val emails = mutableListOf<String>()
        val addresses = mutableListOf<String>()
        val urls = mutableListOf<String>()
        for ((name, value) in contentLines(text)) {
            when (name) {
                "FN" -> fn = unescape(value)
                "N" -> {
                    val p = splitUnescaped(value, ';').map { unescape(it).trim() }
                    // Last;First;Middle;Prefix;Suffix
                    n = listOf(p.getOrNull(3), p.getOrNull(1), p.getOrNull(2), p.getOrNull(0), p.getOrNull(4))
                        .filterNot { it.isNullOrBlank() }.joinToString(" ")
                }
                "ORG" -> org = splitUnescaped(value, ';').map { unescape(it).trim() }.filter { it.isNotEmpty() }.joinToString(", ")
                "TITLE" -> title = unescape(value)
                "NOTE" -> note = unescape(value)
                "TEL" -> phones += unescape(value).removePrefix("tel:")
                "EMAIL" -> emails += unescape(value)
                "URL" -> urls += unescape(value)
                "ADR" -> addresses += splitUnescaped(value, ';').map { unescape(it).trim() }.filter { it.isNotEmpty() }.joinToString(", ")
            }
        }
        return ContactContent(fn.ifBlank { n }, org, title, phones, emails, addresses.filter { it.isNotBlank() }, urls, note)
    }

    private fun parseEvent(text: String): ParsedContent {
        var summary = ""
        var location = ""
        var description = ""
        var start: Pair<LocalDateTime, Boolean>? = null
        var end: Pair<LocalDateTime, Boolean>? = null
        var inEvent = !text.trim().uppercase().startsWith("BEGIN:VCALENDAR")
        for ((name, value) in contentLines(text)) {
            if (name == "BEGIN" && value.trim().equals("VEVENT", true)) inEvent = true
            if (!inEvent) continue
            when (name) {
                "SUMMARY" -> summary = unescape(value)
                "LOCATION" -> location = unescape(value)
                "DESCRIPTION" -> description = unescape(value)
                "DTSTART" -> start = parseIcsDate(value)
                "DTEND" -> end = parseIcsDate(value)
            }
        }
        return CalendarContent(summary, location, description, start?.first, end?.first, start?.second ?: false)
    }

    /** Returns the local date-time and whether it was a date-only (all day) value. */
    private fun parseIcsDate(value: String): Pair<LocalDateTime, Boolean>? {
        val v = value.trim()
        return try {
            if (v.length == 8) {
                LocalDate.parse(v, DateTimeFormatter.BASIC_ISO_DATE).atStartOfDay() to true
            } else {
                val utc = v.endsWith("Z", ignoreCase = true)
                val core = v.trimEnd('Z', 'z')
                val pattern = if (core.length >= 15) "yyyyMMdd'T'HHmmss" else "yyyyMMdd'T'HHmm"
                var dt = LocalDateTime.parse(core.take(if (core.length >= 15) 15 else 13), DateTimeFormatter.ofPattern(pattern))
                if (utc) dt = dt.atOffset(ZoneOffset.UTC).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()
                dt to false
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun parseMatmsg(body: String): ParsedContent {
        val kv = keyValues(body)
        return EmailContent(
            to = kv["TO"]?.firstOrNull().orEmpty(),
            subject = kv["SUB"]?.firstOrNull().orEmpty(),
            body = kv["BODY"]?.firstOrNull().orEmpty(),
        )
    }

    private fun decode(s: String): String = try { URLDecoder.decode(s, "UTF-8") } catch (e: Exception) { s }

    private fun query(q: String): Map<String, String> = q.split('&').mapNotNull {
        val idx = it.indexOf('=')
        if (idx <= 0) null else it.substring(0, idx).lowercase() to decode(it.substring(idx + 1))
    }.toMap()

    private fun parseMailto(rest: String): ParsedContent {
        val to = decode(rest.substringBefore('?'))
        val q = if (rest.contains('?')) query(rest.substringAfter('?')) else emptyMap()
        return EmailContent(to, q["subject"].orEmpty(), q["body"].orEmpty())
    }

    private fun parseSmsTo(rest: String): ParsedContent {
        val idx = rest.indexOf(':')
        return if (idx >= 0) SmsContent(rest.substring(0, idx), rest.substring(idx + 1)) else SmsContent(rest, "")
    }

    private fun parseSmsUri(rest: String): ParsedContent {
        val number = decode(rest.substringBefore('?'))
        val q = if (rest.contains('?')) query(rest.substringAfter('?')) else emptyMap()
        return SmsContent(number, q["body"].orEmpty())
    }

    private fun parseGeo(rest: String): ParsedContent? {
        val coords = rest.substringBefore('?').split(',')
        val lat = coords.getOrNull(0)?.trim()?.toDoubleOrNull() ?: return null
        val lng = coords.getOrNull(1)?.trim()?.toDoubleOrNull() ?: return null
        val q = if (rest.contains('?')) query(rest.substringAfter('?'))["q"] else null
        return GeoContent(lat, lng, q)
    }
}
