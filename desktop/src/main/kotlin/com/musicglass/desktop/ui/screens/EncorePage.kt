package com.musicglass.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicglass.data.encore.*
import java.time.LocalDate

/** Recovery R4.18 (vision 4.1, G37-G39, M6/M35/M39): Encore, calm and one thing at a time. */
@Composable
internal fun EncorePage(summary: EncoreSummary?, range: EncoreRange, onRange: (EncoreRange) -> Unit,
    periodLabel: String, onPrevious: (() -> Unit)?, onNext: (() -> Unit)?, onExportCsv: () -> Unit,
    extra: @Composable (EncoreSummary) -> Unit = {}, modifier: Modifier = Modifier,
    onOpenHome: () -> Unit = {}) {
    val motion = LocalMotionPolicy.current
    var kind by remember { mutableStateOf("song") }
    var menu by remember { mutableStateOf(false) }
    RiffLazyColumn(modifier.fillMaxSize().padding(horizontal = RiffSpace.screenEdge, vertical = RiffSpace.screenEdge),
        verticalArrangement = Arrangement.spacedBy(RiffDesktop.sectionGap)) {
        item(key = "encore-header") {
            Row(Modifier.fillMaxWidth().riseIn(0), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    RiffText("Encore", style = RiffPage.title)
                    RiffText("Your listening, kept on this computer", style = RiffText.body, color = RiffColors.muted)
                }
                Box {
                    RiffIconButton(RiffIcons.More, "Encore options") { menu = true }
                    RiffMenuPopup(listOf(
                        MenuAction("csv", "Save CSV", RiffIcons.Download) { onExportCsv(); menu = false }
                    ), expanded = menu, onDismiss = { menu = false })
                }
            }
        }
        item(key = "encore-period") {
            Row(Modifier.fillMaxWidth().riseIn(1), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RiffTabs(listOf("Day", "Week", "Month", "Year", "All time"), range.ordinal,
                    { onRange(EncoreRange.entries[it]) }, "encore-range",
                    modifier = Modifier.widthIn(max = RiffDesktop.dialogWidth))
                RiffIconButton(RiffIcons.ChevronLeft, "Previous period", enabled = onPrevious != null) { onPrevious?.invoke() }
                RiffText(periodLabel, style = RiffText.body, color = RiffColors.muted)
                RiffIconButton(RiffIcons.ChevronRight, "Next period", enabled = onNext != null) { onNext?.invoke() }
            }
        }
        if (summary == null) {
            item { EncoreSkeleton() }
            return@RiffLazyColumn
        }
        if (summary.empty) {
            item { RiffEmptyState(RiffIcons.Encore, "Your Encore is quiet",
                "Play music to build your Encore. Episodes are not included.", "Open Home", onOpenHome) }
            return@RiffLazyColumn
        }
        item(key = "encore-number") {
            val counted = animateCountUp(summary.listenedMs, summary.period.toString())
            Column(Modifier.riseIn(0), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RiffText("This ${rangeWord(range)} you listened for", style = RiffText.body.copy(fontSize = RiffEncoreText.sentence),
                    color = RiffColors.muted)
                RiffText(encoreNumberText(counted.value), style = RiffPage.encoreNumber)
                RiffText("${counted(summary.plays, "play")} across ${counted(summary.songs, "song")} and ${counted(summary.artists, "artist")}.",
                    style = RiffText.body.copy(fontSize = RiffEncoreText.sentence), maxLines = 3)
                summary.personality?.let { personality ->
                    RiffText(personalitySentence(personality), style = RiffText.body.copy(fontSize = RiffEncoreText.sentence),
                        color = RiffColors.pink, maxLines = 2)
                }
                RiffText(factsLine(summary), style = RiffText.body, color = RiffColors.muted, maxLines = 2)
            }
        }
        item(key = "encore-side") {
            Row(Modifier.fillMaxWidth().riseIn(2), horizontalArrangement = Arrangement.spacedBy(RiffDesktop.sectionGap),
                verticalAlignment = Alignment.Top) {
                Box(Modifier.weight(1f).clip(RoundedCornerShape(RiffRadius.card))
                    .riffGlass(RiffGlassRole.Card, RoundedCornerShape(RiffRadius.card)).padding(RiffSpace.block)) {
                    Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        RiffTabs(listOf("Songs", "Artists", "Albums"),
                            listOf("song", "artist", "album").indexOf(kind), { kind = listOf("song", "artist", "album")[it] },
                            "encore-top-kind")
                        AnimatedContent(targetState = kind, label = "encore top",
                            transitionSpec = {
                                fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) togetherWith
                                    fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))
                            }) { selected ->
                            Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                                summary.top(selected).take(5).forEachIndexed { index, item ->
                                    Row(Modifier.fillMaxWidth().height(RiffSpace.listRow), verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                                        RiffText("${index + 1}", style = RiffText.subtitle, color = RiffColors.muted)
                                        item.artwork?.let { url ->
                                            Box(Modifier.size(RiffSpace.listArtwork)
                                                .clip(RoundedCornerShape(RiffRadius.artwork))
                                                .trackArtwork(encoreArtworkSong(item, url), requestPixels = 128))
                                        }
                                        Column(Modifier.weight(1f)) {
                                            RiffText(item.title, style = RiffText.body)
                                            RiffText("${counted(item.plays, "play")}", style = RiffText.subtitle, color = RiffColors.muted)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Box(Modifier.weight(1f).clip(RoundedCornerShape(RiffRadius.card))
                    .riffGlass(RiffGlassRole.Card, RoundedCornerShape(RiffRadius.card)).padding(RiffSpace.block)) {
                    PeakHours(summary)
                }
            }
        }
        item(key = "encore-lower") {
            Column(Modifier.fillMaxWidth().riseIn(3), verticalArrangement = Arrangement.spacedBy(RiffDesktop.sectionGap)) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(RiffRadius.card))
                    .riffGlass(RiffGlassRole.Card, RoundedCornerShape(RiffRadius.card)).padding(RiffSpace.block)) {
                    RiffText("Listening habits", style = RiffText.sectionHeading.copy(fontSize = RiffHome.shelfTitle))
                    Spacer(Modifier.height(RiffSpace.item))
                    if (summary.calendar.isNotEmpty()) EncoreCalendar(summary.calendar)
                    else RiffText("Listening history starts inside this period.", color = RiffColors.muted)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffDesktop.sectionGap),
                    verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(RiffRadius.card))
                        .riffGlass(RiffGlassRole.Card, RoundedCornerShape(RiffRadius.card)).padding(RiffSpace.block),
                        verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        RiffText("Milestones", style = RiffText.sectionHeading.copy(fontSize = RiffHome.shelfTitle))
                        summary.milestones.forEach { milestone ->
                            RiffText(milestoneLabel(milestone), style = RiffText.body, color = RiffColors.muted)
                        }
                        if (summary.milestones.isEmpty()) RiffText("Keep listening to reach the first one.", color = RiffColors.muted)
                    }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(RiffRadius.card))
                        .riffGlass(RiffGlassRole.Card, RoundedCornerShape(RiffRadius.card)).padding(RiffSpace.block),
                        verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        RiffText("Where it played from", style = RiffText.sectionHeading.copy(fontSize = RiffHome.shelfTitle))
                        SourceBars(summary.habits.sources)
                    }
                }
                extra(summary)
            }
        }
    }
}

@Composable
private fun EncoreCalendar(days: Map<java.time.LocalDate, Long>) {
    val last = days.keys.maxOrNull() ?: return
    val first = last.minusDays(111)
    val top = days.values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    Column(verticalArrangement = Arrangement.spacedBy(RiffDesktop.detailGap)) {
        RiffText(first.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US),
            style = RiffText.subtitle, color = RiffColors.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(RiffEncoreText.calendarGap)) {
            (0 until 16).forEach { week ->
                Column(verticalArrangement = Arrangement.spacedBy(RiffEncoreText.calendarGap)) {
                    repeat(7) { day ->
                        val date = first.plusDays((week * 7 + day).toLong())
                        val value = days[date] ?: 0L
                        val alpha = if (value > 0) (RiffOpacity.hover + RiffOpacity.strong * value / top).coerceIn(0f, 1f)
                        else RiffOpacity.border
                        Box(Modifier.size(RiffEncoreText.calendarCell).clip(RoundedCornerShape(RiffEncore.cellCorner))
                            .background(RiffColors.white.copy(alpha = alpha))
                            .semantics { contentDescription = "$date" })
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
        RiffText("Peak at ${"%02d".format(peak)}:00", style = RiffText.sectionHeading.copy(fontSize = RiffHome.shelfTitle))
        Row(Modifier.fillMaxWidth().height(RiffDesktop.chartHeight), verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(RiffDesktop.hairline)) {
            hours.forEachIndexed { hour, value ->
                val fraction = (value.toFloat() / most).coerceIn(0f, 1f) * growth.value
                Box(Modifier.weight(1f).fillMaxHeight(fraction.coerceAtLeast(.02f))
                    .clip(RoundedCornerShape(RiffDesktop.microInset))
                    .background(if (hour == peak) RiffColors.pink else RiffColors.white.copy(alpha = RiffOpacity.selected)))
            }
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
                    RiffText(name, style = RiffText.subtitle, color = RiffColors.muted)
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
