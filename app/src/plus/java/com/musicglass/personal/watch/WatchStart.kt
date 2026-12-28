package com.musicglass.personal.watch

import android.text.format.DateFormat
import com.musicglass.personal.R
import com.musicglass.personal.string
import java.text.SimpleDateFormat
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Date
import java.util.Locale

/*
 * When a video begins that has not begun yet. Some cards bring that moment as a number, others only within a sentence that
 * is meant for people: "Scheduled for 12/25/26, 3:00 AM". Nobody tells YouTube where the phone is, so it counts there as at
 * its own seat in California.
 */
private val MOMENT = Regex("(\\d{1,4})[./-](\\d{1,2})[./-](\\d{2,4})\\D{1,4}?(\\d{1,2})[:.](\\d{2})(?:[\\s\\u00a0\\u202f]*([AaPp])\\.?[Mm])?")
private val SEAT = ZoneId.of("America/Los_Angeles")

/** The moment named in [words], in milliseconds since 1970, or 0. [locale] is the one YouTube was asked in: it says whether the day or the month comes first. */
internal fun startIn(words: String, locale: Locale = Locale.getDefault()): Long {
    val (a, b, c, hour, minute, half) = MOMENT.find(words)?.destructured ?: return 0L
    val one = a.toInt(); val two = b.toInt(); val three = c.toInt()
    val order = DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.SHORT, null, IsoChronology.INSTANCE, locale)
    val yearFirst = one > 31 || order.indexOf('y') < order.indexOf('d') && order.indexOf('y') < order.indexOf('M')
    // A number past twelve is a day, whatever the phone's habit.
    val dayFirst = if (one > 12) true else if (two > 12) false else order.indexOf('d') < order.indexOf('M')
    val year = if (yearFirst) one else three; val month = if (yearFirst || dayFirst) two else one; val day = if (yearFirst) three else if (dayFirst) one else two
    val hours = when (half.lowercase()) { "a" -> hour.toInt() % 12; "p" -> hour.toInt() % 12 + 12; else -> hour.toInt() }
    return try { LocalDateTime.of(if (year < 100) 2000 + year else year, month, day, hours, minute.toInt()).atZone(SEAT).toInstant().toEpochMilli() } catch (_: DateTimeException) { 0L }
}
/** It was made before and is shown to all at once then; anything else that is planned is live. */
internal fun premieres(words: String): Boolean = words.trimStart().startsWith("Premieres")

/** "25 Dec, 18:00", as the phone's language writes it and where the phone is; with the year when it is another one. [day]: 24 hours to the day, null for the language's habit. */
internal fun momentWords(at: Long, day: Boolean? = null, now: Long = System.currentTimeMillis(), locale: Locale = Locale.getDefault()): String {
    fun year(of: Long) = Instant.ofEpochMilli(of).atZone(ZoneId.systemDefault()).year
    val parts = (if (year(at) != year(now)) "y" else "") + "dMMM" + when (day) { true -> "Hmm"; false -> "hmma"; null -> "jmm" }
    return SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, parts), locale).format(Date(at))
}
/** What stands on a card where others tell their age: when it begins, or YouTube's own words for that. */
internal fun ageOrStart(video: WatchVideo, day: Boolean? = null): String = if (video.startsAt <= 0L) video.age else string(if (video.premiere) R.string.watch_premieres else R.string.watch_scheduled, momentWords(video.startsAt, day))
