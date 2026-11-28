package com.musicglass.desktop

/**
 * Overnight audit (21 November 2026): a count with its noun, singular for one ("1 song", "3 songs"). The album page
 * read "Album · 1 songs"; every count shown in the window goes through this.
 */
internal fun counted(count: Number, noun: String): String = if (count.toLong() == 1L) "1 $noun" else "$count ${noun}s"
