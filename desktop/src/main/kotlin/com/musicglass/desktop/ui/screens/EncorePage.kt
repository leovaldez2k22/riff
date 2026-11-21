package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.data.encore.*
import java.time.LocalDate

/**
 * Recovery R4.18 (vision 4.1, G37-G39, M6/M35/M39): Encore, rebuilt on the owner's Encore markup of 21 November 2026.
 * The window's full width with the title alone and a Save CSV pill; soft period chips with a friendly period between the
 * arrows; the listening time with the personality line beside three number tiles; Top songs, artists and albums side by
 * side, each row playing or opening what it names; open sections with 28 sp headings (the calendar across the page
 * beside Peak hours, milestones as badges, where it played from); and, when quiet, the shared card at the left.
 */
@Composable
internal fun EncorePage(summary: EncoreSummary?, range: EncoreRange, onRange: (EncoreRange) -> Unit,
    periodLabel: String, onPrevious: (() -> Unit)?, onNext: (() -> Unit)?, onExportCsv: () -> Unit,
    extra: @Composable (EncoreSummary) -> Unit = {}, modifier: Modifier = Modifier,
    onOpenHome: () -> Unit = {}, onOpenItem: (EncoreItem) -> Unit = {}) {
    val pageEnd = RiffSpace.screenEdge + RiffHome.pageEnd
    RiffLazyColumn(modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = RiffSpace.screenEdge, end = pageEnd, top = RiffSpace.screenEdge,
            bottom = RiffPlayerBar.clearance),
        verticalArrangement = Arrangement.spacedBy(RiffDesktop.sectionGap)) {
        item(key = "encore-header") {
            // Change 1: the title alone, and Save CSV out of the ⋮ menu.
            Column(Modifier.fillMaxWidth().riseIn(0), verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    RiffText("Encore", style = RiffPage.title, modifier = Modifier.weight(1f))
                    if (summary != null && !summary.empty) EncorePill("Save CSV", RiffIcons.Download, onExportCsv)
                }
                // Change 2: soft chips, and the period in words between its arrows.
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    RiffChipGroup(listOf("Day", "Week", "Month", "Year", "All time"), range.ordinal,
                        onSelect = { onRange(EncoreRange.entries[it]) }, soft = true)
                    Box(Modifier.weight(1f))
                    RiffIconButton(RiffIcons.ChevronLeft, "Previous period", enabled = onPrevious != null) { onPrevious?.invoke() }
                    RiffText(periodLabel, style = RiffText.body.copy(fontWeight = FontWeight.SemiBold))
                    RiffIconButton(RiffIcons.ChevronRight, "Next period", enabled = onNext != null) { onNext?.invoke() }
                }
            }
        }
        if (summary == null) {
            item { EncoreSkeleton() }
            return@RiffLazyColumn
        }
        if (summary.empty) {
            // Change 6: the chips above stay; the shared card lines up at the left.
            item { RiffEmptyState(RiffIcons.Encore, "Your Encore is quiet",
                "Play some music and this ${rangeWord(range)} fills in. Episodes aren't counted.", "Play something",
                onOpenHome, alignStart = true) }
            return@RiffLazyColumn
        }
        item(key = "encore-number") {
            // Change 3: the time and who you were, beside three number tiles.
            val counted = animateCountUp(summary.listenedMs, summary.period.toString())
            Row(Modifier.fillMaxWidth().riseIn(1), verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                Column(Modifier.weight(RiffEncoreText.headlineWeight), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    RiffText("This ${rangeWord(range)} you listened for", style = RiffText.body.copy(fontSize = RiffEncoreText.sentence),
                        color = RiffColors.muted)
                    RiffText(encoreNumberText(counted.value), style = RiffPage.encoreNumber)
                    summary.personality?.let { personality ->
                        RiffText(personalitySentence(personality), style = RiffText.body.copy(fontSize = RiffEncoreText.sentence),
                            color = RiffColors.pink, maxLines = 2)
                    }
                    RiffText(factsLine(summary), style = RiffText.body, color = RiffColors.muted, maxLines = 2)
                }
                EncoreTile(summary.plays, "play", Modifier.weight(1f))
                EncoreTile(summary.songs, "song", Modifier.weight(1f))
                EncoreTile(summary.artists, "artist", Modifier.weight(1f))
            }
        }
        item(key = "encore-tops") {
            // Change 4: the three lists side by side, each row playing or opening what it names.
            Row(Modifier.fillMaxWidth().riseIn(2), horizontalArrangement = Arrangement.spacedBy(RiffDesktop.sectionGap),
                verticalAlignment = Alignment.Top) {
                listOf("song" to "Top songs", "artist" to "Top artists", "album" to "Top albums").forEach { (kind, title) ->
                    Column(Modifier.weight(1f).testTag("encore_top:$kind"), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        RiffText(title, style = RiffSearch.sectionHeading)
                        val items = summary.top(kind).take(ENCORE_TOP_ROWS)
                        if (items.isEmpty()) RiffText("Nothing yet.", color = RiffColors.muted)
                        items.forEachIndexed { index, item -> EncoreTopRow(index, item) { onOpenItem(item) } }
                    }
                }
            }
        }
        item(key = "encore-lower") {
            // Change 5: open sections with Search's headings instead of glass cards.
            Column(Modifier.fillMaxWidth().riseIn(3), verticalArrangement = Arrangement.spacedBy(RiffDesktop.sectionGap)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffDesktop.sectionGap),
                    verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(RiffEncoreText.calendarWeight), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        RiffText("Listening habits", style = RiffSearch.sectionHeading)
                        if (summary.calendar.isNotEmpty()) EncoreCalendar(summary.calendar)
                        else RiffText("Listening history starts inside this period.", color = RiffColors.muted)
                    }
                    Box(Modifier.weight(1f)) { PeakHours(summary) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffDesktop.sectionGap),
                    verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        RiffText("Milestones", style = RiffSearch.sectionHeading)
                        if (summary.milestones.isEmpty()) RiffText("Keep listening to reach the first one.", color = RiffColors.muted)
                        else Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                            summary.milestones.forEach { milestone -> EncoreBadge(milestoneLabel(milestone)) }
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        RiffText("Where it played from", style = RiffSearch.sectionHeading)
                        SourceBars(summary.habits.sources)
                    }
                }
                extra(summary)
            }
        }
    }
}

/** How many rows each top list shows. */
internal const val ENCORE_TOP_ROWS = 5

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

/** A soft filled pill with an icon, like the shelves' More. */
@Composable
private fun EncorePill(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(Modifier.height(RiffHome.arrow).clip(RoundedCornerShape(RiffRadius.pill))
        .background(RiffColors.white.copy(alpha = RiffHome.softFill))
        .riffClickable(focusShape = RoundedCornerShape(RiffRadius.pill), role = Role.Button, label = label, onClick = onClick)
        .semantics { contentDescription = label }.padding(horizontal = RiffHome.morePad),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
        RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(RiffLibrary.playGlyph))
        RiffText(label, style = RiffText.subtitle.copy(fontWeight = FontWeight.SemiBold), color = RiffColors.white)
    }
}

/** A milestone reached, as a small soft badge. */
@Composable
private fun EncoreBadge(label: String) {
    Box(Modifier.clip(RoundedCornerShape(RiffRadius.pill)).background(RiffColors.white.copy(alpha = RiffHome.softFill))
        .padding(horizontal = RiffHome.morePad, vertical = RiffSpace.tight)) {
        RiffText(label, style = RiffText.subtitle.copy(fontWeight = FontWeight.SemiBold), color = RiffColors.white)
    }
}

/** One of the headline's number tiles: the count large, the word below. */
@Composable
private fun EncoreTile(count: Int, noun: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(RiffRadius.card)).background(RiffColors.white.copy(alpha = RiffHome.softFill))
        .padding(RiffEncoreText.tilePad).semantics { contentDescription = counted(count, noun) }) {
        RiffText("%,d".format(count), style = RiffText.sectionHeading.copy(fontSize = RiffEncoreText.tileNumber,
            fontWeight = FontWeight.Bold))
        RiffText(if (count == 1) noun else "${noun}s", style = RiffText.body, color = RiffColors.muted)
    }
}

/** A top-list row: its rank, picture (round for an artist), name and plays. A click plays or opens it. */
@Composable
private fun EncoreTopRow(index: Int, item: EncoreItem, onOpen: () -> Unit) {
    val shape = if (item.kind == EncoreKind.ARTIST) CircleShape else RoundedCornerShape(RiffRadius.artwork)
    Row(Modifier.fillMaxWidth().height(RiffCollection.row).clip(RoundedCornerShape(RiffRadius.artwork))
        .riffClickable(role = Role.Button, label = item.title, onClick = onOpen).padding(horizontal = RiffSpace.tight),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        RiffText("${index + 1}", style = RiffText.subtitle.copy(fontFeatureSettings = RiffText.TABULAR), color = RiffColors.muted,
            modifier = Modifier.width(RiffSpace.block))
        Box(Modifier.size(RiffEncoreText.topArt).clip(shape).background(RiffColors.white.copy(alpha = RiffHome.placeholder))) {
            item.artwork?.let { url -> Box(Modifier.matchParentSize().trackArtwork(encoreArtworkSong(item, url), requestPixels = 128)) }
        }
        Column(Modifier.weight(1f)) {
            RiffText(item.title, style = RiffText.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            RiffText(listOfNotNull(item.subtitle.takeIf { item.kind != EncoreKind.ARTIST && it.isNotBlank() },
                counted(item.plays, "play")).joinToString(" · "), style = RiffText.subtitle, color = RiffColors.muted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Sixteen weeks of listening across the section's width, with weekday labels and a month label where one starts. */
@Composable
private fun EncoreCalendar(days: Map<java.time.LocalDate, Long>) {
    val last = days.keys.maxOrNull() ?: return
    val first = last.minusDays(111)
    val top = days.values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = RiffEncoreText.calendarGap
        val cell = ((maxWidth - RiffEncoreText.weekdayWidth) / 16 - gap)
            .coerceIn(RiffEncoreText.calendarCell, RiffEncoreText.calendarMaxCell)
        Column(verticalArrangement = Arrangement.spacedBy(RiffDesktop.detailGap)) {
            Row {
                Spacer(Modifier.width(RiffEncoreText.weekdayWidth))
                (0 until 16).forEach { week ->
                    val start = first.plusDays(week * 7L)
                    val label = if (week == 0 || start.month != start.minusDays(7).month)
                        start.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US) else ""
                    Box(Modifier.width(cell + gap)) {
                        if (label.isNotEmpty()) RiffText(label, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1,
                            modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true))
                    }
                }
            }
            Row {
                Column(Modifier.width(RiffEncoreText.weekdayWidth), verticalArrangement = Arrangement.spacedBy(gap)) {
                    repeat(7) { day ->
                        val name = first.plusDays(day.toLong()).dayOfWeek
                        Box(Modifier.height(cell), contentAlignment = Alignment.CenterStart) {
                            if (day % 2 == 0) RiffText(name.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.UK),
                                style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    (0 until 16).forEach { week ->
                        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                            repeat(7) { day ->
                                val date = first.plusDays((week * 7 + day).toLong())
                                val value = days[date] ?: 0L
                                val alpha = if (value > 0) (RiffOpacity.hover + RiffOpacity.strong * value / top).coerceIn(0f, 1f)
                                else RiffOpacity.border
                                Box(Modifier.size(cell).clip(RoundedCornerShape(RiffEncore.cellCorner))
                                    .background(RiffColors.white.copy(alpha = alpha))
                                    .semantics { contentDescription = "$date" })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PeakHours(summary: EncoreSummary) {
    val hours = summary.hours
    val peak = hours.indices.maxByOrNull { hours[it] } ?: return
    val motion = LocalMotionPolicy.current
    val growth = remember { androidx.compose.animation.core.Animatable(if (motion.reduced) 1f else 0f) }
    LaunchedEffect(summary.period) {
        if (!motion.reduced) { growth.snapTo(0f); growth.animateTo(1f, GlassMotion.timed(GlassMotion.ambientMs, motion)) }
    }
    val most = hours.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        RiffText("Peak at ${"%02d".format(peak)}:00", style = RiffSearch.sectionHeading)
        Row(Modifier.fillMaxWidth().height(RiffDesktop.chartHeight), verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(RiffDesktop.hairline)) {
            hours.forEachIndexed { hour, value ->
                val fraction = (value.toFloat() / most).coerceIn(0f, 1f) * growth.value
                Box(Modifier.weight(1f).fillMaxHeight(fraction.coerceAtLeast(.02f))
                    .clip(RoundedCornerShape(RiffDesktop.microInset))
                    .background(if (hour == peak) RiffColors.pink else RiffColors.white.copy(alpha = RiffOpacity.selected)))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("00", "06", "12", "18", "23").forEach { RiffText(it, style = RiffText.subtitle, color = RiffColors.muted) }
        }
    }
}

@Composable
private fun SourceBars(sources: Map<String, Int>) {
    val total = sources.values.sum().coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        if (sources.isEmpty()) RiffText("No source is recorded for this period.", color = RiffColors.muted)
        sources.entries.sortedByDescending { it.value }.take(5).forEach { (name, count) ->
            val fraction = animateFloatAsState(count.toFloat() / total, GlassMotion.timed(GlassMotion.artworkMs, LocalMotionPolicy.current),
                label = "source bar").value
            Column(verticalArrangement = Arrangement.spacedBy(RiffDesktop.detailGap)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    RiffText(name, style = RiffText.body)
                    RiffText("${(count * 100 / total)}%", style = RiffText.subtitle, color = RiffColors.muted)
                }
                Box(Modifier.fillMaxWidth().height(RiffDesktop.hairline)
                    .background(RiffColors.white.copy(alpha = RiffOpacity.quiet))) {
                    Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(RiffColors.pink))
                }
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

internal fun rangeWord(range: EncoreRange) = when (range) {
    EncoreRange.Day -> "day"
    EncoreRange.Week -> "week"
    EncoreRange.Month -> "month"
    EncoreRange.Year -> "year"
    EncoreRange.All -> "all time"
}

internal fun personalitySentence(personality: EncorePersonality) = when (personality) {
    EncorePersonality.NightOwl -> "Listening personality: Night owl, mostly after 22:00."
    EncorePersonality.EarlyBird -> "Listening personality: Early bird, mostly before 09:00."
    EncorePersonality.Loyal -> "Listening personality: Loyal, a few artists again and again."
    EncorePersonality.Explorer -> "Listening personality: Explorer, always finding new artists."
}

internal fun factsLine(summary: EncoreSummary): String {
    val facts = mutableListOf("${summary.habits.streakDays} day streak")
    summary.habits.discovery?.let { facts += "${(it * 100).toInt()}% new to you" }
    summary.habits.completion?.let { facts += "${(it * 100).toInt()}% finished, not skipped" }
    return facts.joinToString(" \u00b7 ")
}

internal fun milestoneLabel(milestone: EncoreMilestone) = when (milestone) {
    EncoreMilestone.Hours10 -> "10 hours listened"
    EncoreMilestone.Hours100 -> "100 hours listened"
    EncoreMilestone.Hours1000 -> "1,000 hours listened"
    EncoreMilestone.Play1000 -> "1,000 plays"
    EncoreMilestone.Streak30 -> "30 day streak"
    EncoreMilestone.Artists100 -> "100 artists heard"
}
