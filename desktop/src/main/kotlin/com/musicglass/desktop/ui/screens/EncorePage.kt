package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import com.musicglass.data.encore.*
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

/** The weekly goals the phone offers, in hours; 0 is off. */
internal val ENCORE_GOAL_HOURS = listOf(0, 2, 5, 10, 20)

/** How much of a [hours] goal [listenedMs] reaches, 0 to 1; 0 with no goal. */
internal fun encoreGoalProgress(listenedMs: Long, hours: Int): Float =
    if (hours <= 0) 0f else (listenedMs / (hours * 3_600_000f)).coerceIn(0f, 1f)

/** The period between Encore's arrows in words: "This week · 16–22 Nov", "October 2026", "2025". */
internal fun encorePeriodWords(period: EncorePeriod, today: LocalDate): String {
    val last = period.end.minusDays(1)
    fun day(d: LocalDate) = "${d.dayOfMonth} ${d.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US)}"
    val current = !today.isBefore(period.start) && today.isBefore(period.end)
    return when (period.range) {
        EncoreRange.All -> "All time"
        EncoreRange.Day -> when {
            current -> "Today"
            period.start == today.minusDays(1) -> "Yesterday"
            else -> day(period.start) + if (period.start.year != today.year) " ${period.start.year}" else ""
        }
        EncoreRange.Week -> {
            val span = if (period.start.month == last.month) "${period.start.dayOfMonth}–${day(last)}"
                else "${day(period.start)} – ${day(last)}"
            val name = when {
                current -> "This week"
                !today.isBefore(period.end) && today.isBefore(period.end.plusDays(7)) -> "Last week"
                else -> null
            }
            listOfNotNull(name, span + if (last.year != today.year) " ${last.year}" else "").joinToString(" · ")
        }
        EncoreRange.Month -> {
            val month = "${period.start.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.UK)} ${period.start.year}"
            if (current) "This month · $month" else month
        }
        EncoreRange.Year -> if (current) "This year · ${period.start.year}" else "${period.start.year}"
    }
}

/** The period against the one before, cut at the same elapsed share while this one still runs. */
internal fun encoreChange(summary: EncoreSummary): Pair<String, Boolean>? {
    val beforePeriod = summary.period.previous() ?: return null
    if (summary.historyStart?.isAfter(beforePeriod.start) == true) return null
    val before = summary.previousSoFarMs ?: return null
    val change = summary.listenedMs - before
    if (abs(change) < 60_000) return null
    val name = if (!summary.running) "the period before" else when (summary.period.range) {
        EncoreRange.Day -> "by now yesterday"
        EncoreRange.Week -> "by now last week"
        EncoreRange.Month -> "by now last month"
        else -> "by now last year"
    }
    return encoreNumberText(abs(change)) + (if (change > 0) " more than " else " less than ") + name to (change > 0)
}

/** Encore's own settings: the weekly goal, and where the optional genre lookup has got to. */
@Composable
internal fun EncoreSettingsSheet(goalHours: Int, onGoalHours: (Int) -> Unit, genresOn: Boolean, genreProgress: String?,
    onExportCsv: (() -> Unit)? = null, expanded: Boolean = true, onDismiss: () -> Unit) {
    RiffGlassPopup(expanded = expanded, onDismissRequest = onDismiss, anchor = null, veil = true,
        width = Riff050.EncorePage.settingsWidth, paneTitle = "Encore settings", clearPlayerBar = false) {
        Column(Modifier.fillMaxWidth().padding(horizontal = RiffDialog.pad, vertical = RiffSpace.block)
            .testTag("encore_settings_sheet"), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffText("Encore settings", style = RiffText.rowTitle)
            RiffSegmentedRow("Weekly goal", ENCORE_GOAL_HOURS.map { if (it == 0) "Off" else "$it h" },
                ENCORE_GOAL_HOURS.indexOf(goalHours).coerceAtLeast(0),
                onSelect = { onGoalHours(ENCORE_GOAL_HOURS[it]) }, tag = "encore_goal_setting")
            RiffText("Find genres", style = RiffText.body)
            RiffText(if (genresOn) (genreProgress ?: "Genres will be checked in the background.")
                else "Genres are off. Turn on Find genres in Settings → Library & privacy.",
                style = RiffText.subtitle, color = RiffColors.muted, maxLines = 3)
            Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                if (onExportCsv != null) {
                    RiffButton("Save CSV", onExportCsv, emphasis = ButtonEmphasis.Secondary)
                }
                RiffButton("Done", onDismiss)
            }
        }
    }
}

internal fun encoreNumberText(ms: Long): String {
    val mins = ms / 60000
    val h = mins / 60
    val m = mins % 60
    return when {
        h > 0 && m > 0 -> "$h h $m min"
        h > 0 -> "$h h"
        else -> "$m min"
    }
}
