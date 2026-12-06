package com.musicglass.personal

import android.content.Context

/*
 * Feature 12 extras: the weekly goal. Hours a week the owner aims for, or off; a ring on the headline card of any week
 * shows how far that week got. Kept on the phone with Encore's other settings.
 */

/**
 * The day whose week a Sunday recap names: today, unless the locale's week starts on Sunday, when today begins a new
 * week and the recap is of the week that just ended.
 */
internal fun encoreRecapDay(today: java.time.LocalDate, firstDay: java.time.DayOfWeek = EncorePeriod.firstDayOfWeek()): java.time.LocalDate =
    if (today.dayOfWeek == java.time.DayOfWeek.SUNDAY && firstDay == java.time.DayOfWeek.SUNDAY) today.minusDays(1) else today

/** Home's Encore row and the weekly recap are on Sundays. */
internal fun encoreRecapToday(today: java.time.LocalDate) = today.dayOfWeek == java.time.DayOfWeek.SUNDAY

/** The goals offered, in hours a week; 0 is off. */
internal val ENCORE_GOAL_HOURS = listOf(0, 2, 5, 10, 20)
private const val GOAL_KEY = "encore_goal_hours"

private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("music_collections", Context.MODE_PRIVATE)
internal fun encoreGoalHours(context: Context) = prefs(context).getInt(GOAL_KEY, 0).takeIf { it in ENCORE_GOAL_HOURS } ?: 0
internal fun setEncoreGoalHours(context: Context, hours: Int) { prefs(context).edit().putInt(GOAL_KEY, hours.takeIf { it in ENCORE_GOAL_HOURS } ?: 0).apply() }

/** How much of a [hours] goal [listenedMs] reaches, 0 to 1; 0 with no goal. */
internal fun encoreGoalProgress(listenedMs: Long, hours: Int): Float =
    if (hours <= 0) 0f else (listenedMs / (hours * 3_600_000f)).coerceIn(0f, 1f)
