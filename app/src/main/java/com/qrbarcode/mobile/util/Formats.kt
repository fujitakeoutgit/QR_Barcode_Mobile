package com.qrbarcode.mobile.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

object Formats {
    private fun zoned(ts: Long) = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault())

    /** e.g. "Dec 2, 2026, 8:42 AM" */
    fun dateTime(ts: Long): String =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).format(zoned(ts))

    /** e.g. "12/2/26, 8:42:17 AM" */
    fun shortDateTime(ts: Long): String =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT, FormatStyle.MEDIUM).format(zoned(ts))

    fun time(ts: Long): String = DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).format(zoned(ts))

    fun localDate(ts: Long): LocalDate = zoned(ts).toLocalDate()

    /** e.g. "Dec 2, 2026" */
    fun day(date: LocalDate): String = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(date)

    fun dateTime(dt: LocalDateTime): String =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).format(dt)

    /** Friendly name for a stored format string. */
    fun formatLabel(format: String): String = format
}
