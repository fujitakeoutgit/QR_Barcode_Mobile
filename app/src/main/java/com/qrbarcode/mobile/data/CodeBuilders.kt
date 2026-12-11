package com.qrbarcode.mobile.data

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Builds the text payloads encoded by the Create screens. */
object CodeBuilders {
    private fun meEscape(s: String) = s
        .replace("\\", "\\\\").replace(";", "\\;").replace(":", "\\:").replace(",", "\\,").replace("\"", "\\\"")

    private fun vEscape(s: String) = s
        .replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r\n", "\\n").replace("\n", "\\n")

    fun vcard(c: MyContact): String = buildString {
        append("BEGIN:VCARD\nVERSION:3.0\n")
        val name = c.name.trim()
        if (name.isNotEmpty()) {
            val parts = name.split(Regex("\\s+"))
            val last = if (parts.size > 1) parts.last() else ""
            val first = if (parts.size > 1) parts.dropLast(1).joinToString(" ") else name
            append("N:").append(vEscape(last)).append(';').append(vEscape(first)).append(";;;\n")
            append("FN:").append(vEscape(name)).append('\n')
        }
        if (c.organization.isNotBlank()) append("ORG:").append(vEscape(c.organization.trim())).append('\n')
        if (c.address.isNotBlank()) append("ADR:;;").append(vEscape(c.address.trim())).append(";;;;\n")
        if (c.phone.isNotBlank()) append("TEL:").append(c.phone.trim()).append('\n')
        if (c.email.isNotBlank()) append("EMAIL:").append(c.email.trim()).append('\n')
        if (c.notes.isNotBlank()) append("NOTE:").append(vEscape(c.notes.trim())).append('\n')
        append("END:VCARD")
    }

    /** security: WPA, WEP or None */
    fun wifi(ssid: String, password: String, security: String, hidden: Boolean): String = buildString {
        val t = if (security.equals("None", true)) "nopass" else security
        append("WIFI:T:").append(t).append(";S:").append(meEscape(ssid)).append(';')
        if (t != "nopass") append("P:").append(meEscape(password)).append(';')
        if (hidden) append("H:true;")
        append(';')
    }

    fun email(to: String, subject: String, body: String) =
        "MATMSG:TO:${meEscape(to.trim())};SUB:${meEscape(subject)};BODY:${meEscape(body)};;"

    fun sms(number: String, message: String) = "SMSTO:${number.trim()}:$message"

    fun phone(number: String) = "tel:${number.trim()}"

    fun geo(lat: Double, lng: Double, query: String): String =
        "geo:$lat,$lng" + if (query.isNotBlank()) "?q=" + java.net.URLEncoder.encode(query.trim(), "UTF-8") else ""

    fun event(title: String, location: String, description: String, start: LocalDateTime, end: LocalDateTime): String {
        val fmt = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
        return buildString {
            append("BEGIN:VEVENT\n")
            append("SUMMARY:").append(vEscape(title.trim())).append('\n')
            append("DTSTART:").append(fmt.format(start)).append('\n')
            append("DTEND:").append(fmt.format(end)).append('\n')
            if (location.isNotBlank()) append("LOCATION:").append(vEscape(location.trim())).append('\n')
            if (description.isNotBlank()) append("DESCRIPTION:").append(vEscape(description.trim())).append('\n')
            append("END:VEVENT")
        }
    }
}
