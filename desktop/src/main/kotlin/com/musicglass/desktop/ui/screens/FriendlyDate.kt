package com.musicglass.desktop

import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Recovery R3.7 (finding F3): the Songs table's "Added" column reads like a person would say it. [now] is passed in so a
 * test can fix it; the app takes it once per composition.
 */
internal fun friendlyDate(epochMs: Long, now: ZonedDateTime): String {
    val date = Instant.ofEpochMilli(epochMs).atZone(now.zone).toLocalDate()
    val today = now.toLocalDate()
    val days = ChronoUnit.DAYS.between(date, today)
    return when {
        days == 0L -> "Today"
        days == 1L -> "Yesterday"
        days in 2L..6L -> date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        date.year == today.year -> "${date.dayOfMonth} ${date.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)}"
        else -> "${date.dayOfMonth} ${date.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)} ${date.year}"
    }
}
