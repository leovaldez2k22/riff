package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.data.encore.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle as DayTextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 0.50.0 Phase 8 (T7.4): Encore without the year-in-review layer. The page opens on the interactive heap hero, then the
 * period and kind switches, the top lists, the biggest day, the interactive 24-hour clock, the calendar of covers, the
 * week heat map, the facts only this listener has, the milestones and coins, "On this day", the sources and Encore's own
 * settings. Every value is the same retained listening data the rest of the page reads.
 */
@Composable
internal fun EncorePage(summary: EncoreSummary?, range: EncoreRange, onRange: (EncoreRange) -> Unit,
    periodLabel: String, onPrevious: (() -> Unit)?, onNext: (() -> Unit)?, onExportCsv: () -> Unit,
    extra: @Composable (EncoreSummary) -> Unit = {}, modifier: Modifier = Modifier,
    onOpenHome: () -> Unit = {}, onOpenItem: (EncoreItem) -> Unit = {},
    goalHours: Int = 0, onGoalHours: (Int) -> Unit = {},
    genresOn: Boolean = false, genreProgress: String? = null) {
    val pageEnd = RiffSpace.screenEdge + RiffHome.pageEnd
    var settingsOpen by remember { mutableStateOf(false) }
    var chosenKind by remember { mutableStateOf(EncoreKind.ALBUM) }
    val keeper = remember { HeapKeeper() }
    val firstDay = remember { EncorePeriod.firstDayOfWeek() }
    EncoreSettingsSheet(goalHours, onGoalHours, genresOn, genreProgress, expanded = settingsOpen) { settingsOpen = false }
    RiffLazyColumn(modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = RiffSpace.screenEdge, end = pageEnd, top = RiffSpace.screenEdge,
            bottom = RiffPlayerBar.clearance),
        verticalArrangement = Arrangement.spacedBy(RiffDesktop.sectionGap)) {
        item(key = "encore-header") {
            // The title alone, Save CSV, Encore's own settings, the period's chips and the period in words.
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    RiffText("Encore", style = RiffPage.title, modifier = Modifier.weight(1f))
                    if (summary != null && !summary.empty) RiffSoftPill("Save CSV", RiffIcons.Download, onClick = onExportCsv)
                    RiffIconButton(RiffIcons.Settings, "Encore settings") { settingsOpen = true }
                }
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
            item { RiffEmptyState(RiffIcons.Encore, "Your Encore is quiet",
                "Play some music and this ${rangeWord(range)} fills in. Episodes aren't counted.", "Play something",
                onOpenHome, alignStart = true) }
            return@RiffLazyColumn
        }
        item(key = "encore-number") {
            val counted = animateCountUp(summary.listenedMs, summary.period.toString())
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                Column(Modifier.weight(RiffEncoreText.headlineWeight), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    RiffText("This ${rangeWord(range)} you listened for", style = RiffText.body.copy(fontSize = RiffEncoreText.sentence),
                        color = RiffColors.muted)
                    RiffText(encoreNumberText(counted.value), style = RiffPage.encoreNumber)
                    summary.personality?.let { personality ->
                        RiffText(personalitySentence(personality), style = RiffText.body.copy(fontSize = RiffEncoreText.sentence),
                            color = LocalAccent.current, maxLines = 2)
                    }
                    RiffText(factsLine(summary), style = RiffText.body, color = RiffColors.muted, maxLines = 2)
                }
                EncoreTile(summary.plays, "play", Modifier.weight(1f))
                EncoreTile(summary.songs, "song", Modifier.weight(1f))
                EncoreTile(summary.artists, "artist", Modifier.weight(1f))
            }
        }
        item(key = "encore-hero") {
            val available = encoreKinds(summary).ifEmpty { listOf(EncoreKind.SONG, EncoreKind.ALBUM, EncoreKind.ARTIST) }
            val kind = chosenKind.takeIf { it in available } ?: available.firstOrNull { it == EncoreKind.ALBUM } ?: available.first()
            val items = summary.top(kind).take(HEAP_COVERS)
            val heapId = remember(summary.period, kind, items) {
                "${summary.period}|$kind|${items.joinToString(",") { "${it.key}:${it.listenedMs}" }}"
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RiffChipGroup(available.map(::encoreKindLabel), available.indexOf(kind),
                    onSelect = { chosenKind = available[it] })
                EncoreHeap(keeper, heapId, items, kind, Riff050.EncorePage.heapHeight) { item -> onOpenItem(item) }
                EncoreLine(summary, goalHours)
            }
        }
        item(key = "encore-tops") {
            // The three lists side by side, each row playing or opening what it names.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffDesktop.sectionGap),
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
        item(key = "encore-biggest") { EncoreBiggest(summary, range, onOpenItem) }
        item(key = "encore-dial") { EncoreDial(summary, firstDay, onOpenItem) }
        item(key = "encore-lower") {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffDesktop.sectionGap)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffDesktop.sectionGap),
                    verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(RiffEncoreText.calendarWeight), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        RiffText("Listening habits", style = RiffSearch.sectionHeading)
                        if (summary.calendar.isNotEmpty()) EncoreCalendar(summary.calendar, summary.calendarCovers)
                        else RiffText("Listening history starts inside this period.", color = RiffColors.muted)
                    }
                    Box(Modifier.weight(1f)) { EncoreWeekBars(summary) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffDesktop.sectionGap),
                    verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        RiffText("Milestones", style = RiffSearch.sectionHeading)
                        if (summary.milestones.isEmpty()) RiffText("Keep listening to reach the first one.", color = RiffColors.muted)
                        else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                            summary.milestones.forEach { milestone -> EncoreBadge(milestoneLabel(milestone)) }
                        }
                        if (summary.coins.isNotEmpty()) RiffText("Coins", style = RiffText.subtitle, color = RiffColors.muted)
                        EncoreCoins(summary)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        RiffText("Where it played from", style = RiffSearch.sectionHeading)
                        SourceBars(summary.habits.sources)
                    }
                }
                extra(summary)
            }
        }
        item(key = "encore-facts") { EncoreFactCards(summary) }
        item(key = "encore-on-this-day") { EncoreOnThisDay(summary, onOpenItem) }
    }
}

/** How many rows each top list shows. */
internal const val ENCORE_TOP_ROWS = 5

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

/** A milestone reached, as a small soft badge. */
@Composable
private fun EncoreBadge(label: String) {
    Box(Modifier.riffGlass(RiffGlassRole.Pill, RoundedCornerShape(RiffRadius.pill), tint = RiffColors.white.copy(alpha = RiffHome.softFill))
        .padding(horizontal = RiffHome.morePad, vertical = RiffSpace.tight)) {
        RiffText(label, style = RiffText.subtitle.copy(fontWeight = FontWeight.SemiBold), color = RiffColors.white)
    }
}

/** One of the headline's number tiles: the count large, the word below. */
@Composable
private fun EncoreTile(count: Int, noun: String, modifier: Modifier = Modifier) {
    Column(modifier.riffGlass(RiffGlassRole.Card, RoundedCornerShape(RiffRadius.card))
        .padding(RiffEncoreText.tilePad).semantics { contentDescription = counted(count, noun) }) {
        RiffText("%,d".format(count), style = RiffText.sectionHeading.copy(fontSize = RiffEncoreText.tileNumber,
            fontWeight = FontWeight.Bold))
        RiffText(if (count == 1) noun else "${noun}s", style = RiffText.body, color = RiffColors.muted)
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

/** "42 plays, 1 h 20 min more than by now last week", and the week's goal once one is set. */
@Composable
private fun EncoreLine(summary: EncoreSummary, goalHours: Int) {
    val change = encoreChange(summary)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
        val plays = counted(summary.plays, "play")
        RiffText(if (change == null) plays else "$plays, ${change.first}",
            style = RiffText.subtitle, color = if (change?.second == true) LocalAccent.current else RiffColors.muted,
            maxLines = 2, modifier = Modifier.testTag("encore_change"))
        if (goalHours > 0 && summary.period.range == EncoreRange.Week) {
            val part = encoreGoalProgress(summary.listenedMs, goalHours)
            val words = if (part >= 1f) "Weekly goal reached · ${goalHours} h" else "${encoreNumberText(summary.listenedMs)} of ${goalHours} h this week"
            Column(Modifier.fillMaxWidth().padding(horizontal = RiffSpace.section).semantics { contentDescription = words }
                .testTag("encore_goal"), verticalArrangement = Arrangement.spacedBy(RiffDesktop.detailGap)) {
                Box(Modifier.fillMaxWidth().height(Riff050.EncorePage.goalTrack).clip(CircleShape).background(RiffColors.white.copy(alpha = RiffOpacity.quiet))) {
                    Box(Modifier.fillMaxWidth(part).fillMaxHeight().clip(CircleShape).background(LocalAccent.current))
                }
                RiffText(words, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
            }
        }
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

/** The period's biggest day, month or year, with the cover it was played from. */
@Composable
private fun EncoreBiggest(summary: EncoreSummary, range: EncoreRange, onOpen: (EncoreItem) -> Unit) {
    val bar = summary.bars.filter { it.listenedMs > 0 }.maxByOrNull { it.listenedMs }
    val word = when (summary.bars.firstOrNull()?.opens?.range) {
        EncoreRange.Day -> "day"
        EncoreRange.Month -> "month"
        EncoreRange.Year -> "year"
        else -> if (range == EncoreRange.Day) "hour" else "day"
    }
    val cover = bar?.let { summary.calendarCovers[it.start] } ?: summary.top(EncoreKind.SONG).firstOrNull()
    Column(Modifier.fillMaxWidth().testTag("encore_biggest"), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        RiffText("Biggest $word", style = RiffSearch.sectionHeading)
        if (bar == null) {
            RiffText("No ${word} stands out yet.", color = RiffColors.muted)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
            Box(Modifier.size(Riff050.EncorePage.biggestArt).clip(RoundedCornerShape(RiffRadius.artwork))
                .background(RiffColors.white.copy(alpha = RiffHome.placeholder))) {
                cover?.let { item ->
                    item.artwork?.let { url ->
                        Box(Modifier.matchParentSize().trackArtwork(encoreArtworkSong(item, url), requestPixels = 160))
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                RiffText(encoreBarName(bar, range), style = RiffText.rowTitle, maxLines = 1)
                RiffText(listOfNotNull(encoreNumberText(bar.listenedMs), cover?.title?.takeIf { it.isNotBlank() }).joinToString(" · "),
                    style = RiffText.body, color = RiffColors.muted, maxLines = 1)
            }
            cover?.let { item ->
                RiffSoftPill("Open", RiffIcons.Play) { onOpen(item) }
            }
        }
    }
}

/** The day as a clock, midnight at the top; a tap or drag on the ring chooses an hour. */
@Composable
private fun EncoreDial(summary: EncoreSummary, firstDay: DayOfWeek, onOpen: (EncoreItem) -> Unit) {
    val hours = summary.hours
    if (hours.isEmpty()) return
    val peak = hours.indices.maxByOrNull { hours[it] } ?: 0
    val top = hours.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    var chosen by remember(hours.toList()) { mutableIntStateOf(peak) }
    var weekShown by remember { mutableStateOf(false) }
    val measurer = rememberTextMeasurer()
    val tick = remember { TextStyle(fontSize = Riff050.EncorePage.dialTick, color = RiffColors.muted) }
    val accent = LocalAccent.current
    val cover = summary.top(EncoreKind.SONG).firstOrNull()
    Column(Modifier.fillMaxWidth().testTag("encore_dial"), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        RiffText("Peak at ${encoreHourLabel(peak)}", style = RiffSearch.sectionHeading)
        Box(Modifier.padding(top = RiffSpace.block).size(Riff050.EncorePage.dial)
            .pointerInput(hours) {
                fun turn(at: Offset) {
                    val r = size.width / 2f
                    val dx = at.x - r
                    val dy = at.y - r
                    if (hypot(dx, dy) / r !in .55f..1.1f) return
                    chosen = Math.floorMod((atan2(dx.toDouble(), -dy.toDouble()) / PI * 12).roundToInt(), 24)
                }
                detectTapGestures { turn(it) }
            }
            .pointerInput(hours) {
                fun turn(at: Offset) {
                    val r = size.width / 2f
                    val dx = at.x - r
                    val dy = at.y - r
                    if (hypot(dx, dy) / r !in .55f..1.1f) return
                    chosen = Math.floorMod((atan2(dx.toDouble(), -dy.toDouble()) / PI * 12).roundToInt(), 24)
                }
                detectDragGestures(onDragStart = { turn(it) }) { change, _ -> change.consume(); turn(change.position) }
            }
            .semantics {
                contentDescription = "Hour of day"
                stateDescription = "${encoreHourLabel(chosen)}, ${encoreNumberText(hours[chosen])}"
                progressBarRangeInfo = ProgressBarRangeInfo(chosen.toFloat(), 0f..23f, 22)
                setProgress { chosen = it.roundToInt().coerceIn(0, 23); true }
            }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val k = size.width / 340f
                for (hour in 0..23) {
                    val ms = hours[hour]
                    val long = if (ms > 0) 3f + 36f * sqrt(ms.toFloat() / top) else 5f
                    val r = (114f + long / 2) * k
                    drawArc(if (hour == chosen) accent else RiffColors.white.copy(alpha = if (ms > 0) Riff050.EncorePage.dialOn else Riff050.EncorePage.dialOff),
                        hour * 15f - 96f, 12f, false, Offset(center.x - r, center.y - r), Size(r * 2, r * 2),
                        style = Stroke(long * k))
                }
                for (mark in listOf(0, 6, 12, 18)) {
                    val text = measurer.measure(mark.toString(), tick)
                    val a = mark * PI / 12
                    drawText(text, topLeft = Offset(center.x + (164 * k * sin(a)).toFloat() - text.size.width / 2f,
                        center.y - (164 * k * cos(a)).toFloat() - text.size.height / 2f))
                }
            }
            Box(Modifier.fillMaxSize(.62f).clip(CircleShape).background(RiffColors.white.copy(alpha = RiffHome.softFill))
                .riffClickable(enabled = cover != null, role = Role.Button, label = cover?.title ?: "Hour") {
                    cover?.let(onOpen)
                }) {
                cover?.let { item ->
                    item.artwork?.let { url ->
                        Box(Modifier.fillMaxSize().clip(CircleShape).trackArtwork(encoreArtworkSong(item, url), requestPixels = 160))
                    }
                }
            }
        }
        RiffText(encoreHourLabel(chosen), style = RiffText.rowTitle)
        RiffText("${encoreNumberText(hours[chosen])} in this hour", style = RiffText.body, color = RiffColors.muted)
        summary.weekHours?.let { week ->
            RiffSoftPill(if (weekShown) "Hide week heat map" else "By weekday", null) { weekShown = !weekShown }
            if (weekShown) EncoreWeekHeat(week, firstDay)
        }
    }
}

/** Seven rows from the week's first day by twenty-four hours; a tap names its cell. */
@Composable
private fun EncoreWeekHeat(rows: List<LongArray>, firstDay: DayOfWeek) {
    val top = rows.maxOfOrNull { it.maxOrNull() ?: 0L }?.coerceAtLeast(1L) ?: 1L
    var chosen by remember(rows) { mutableStateOf<Pair<Int, Int>?>(null) }
    val accent = LocalAccent.current
    val days = List(7) { firstDay.plus(it.toLong()) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
        Canvas(Modifier.fillMaxWidth().height(Riff050.EncorePage.heatHeight).testTag("encore_heatmap").pointerInput(rows) {
            detectTapGestures { offset ->
                val column = (offset.x / size.width * 24).toInt().coerceIn(0, 23)
                val row = (offset.y / size.height * 7).toInt().coerceIn(0, 6)
                chosen = row to column
            }
        }) {
            val side = size.width / 24f
            val high = size.height / 7f
            val gap = Riff050.EncorePage.heatGap.toPx()
            val corner = CornerRadius(Riff050.EncorePage.heatCorner.toPx())
            rows.forEachIndexed { row, hours ->
                hours.forEachIndexed { hour, ms ->
                    val color = if (chosen == row to hour) accent
                    else if (ms > 0) RiffColors.white.copy(alpha = Riff050.EncorePage.heatFloor + Riff050.EncorePage.heatShare * (ms.toFloat() / top))
                    else RiffColors.white.copy(alpha = Riff050.EncorePage.heatNone)
                    drawRoundRect(color, Offset(hour * side + gap / 2, row * high + gap / 2),
                        Size(side - gap, high - gap), corner)
                }
            }
        }
        chosen?.let { (row, hour) ->
            RiffText("${days[row].getDisplayName(DayTextStyle.FULL, Locale.UK)} ${encoreHourLabel(hour)} · ${encoreNumberText(rows[row][hour])}",
                style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
        }
    }
}

/** "Only you did this": the facts the plays themselves tell, a row of cards. */
@Composable
private fun EncoreFactCards(summary: EncoreSummary) {
    val facts = encoreFactCards(summary)
    Column(Modifier.fillMaxWidth().testTag("encore_facts"), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        RiffText("Only you did this", style = RiffSearch.sectionHeading)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSpace.block),
            verticalAlignment = Alignment.Top) {
            facts.forEach { fact ->
                Column(Modifier.weight(1f).riffGlass(RiffGlassRole.Card, RoundedCornerShape(RiffRadius.card))
                    .padding(RiffSpace.block), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                    RiffText(fact.title, style = RiffText.rowTitle, maxLines = 1)
                    RiffText(fact.detail, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 3)
                }
            }
        }
    }
}

/** What was played a year ago today. */
@Composable
private fun EncoreOnThisDay(summary: EncoreSummary, onOpen: (EncoreItem) -> Unit) {
    if (summary.onThisDay.isEmpty()) return
    Column(Modifier.fillMaxWidth().testTag("encore_on_this_day"), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        RiffText("On this day", style = RiffSearch.sectionHeading)
        RiffText("A year ago today", style = RiffText.subtitle, color = RiffColors.muted)
        summary.onThisDay.take(5).forEach { item -> EncoreMemoryRow(item) { onOpen(item) } }
    }
}

@Composable
private fun EncoreMemoryRow(item: EncoreItem, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(RiffCollection.row).clip(RoundedCornerShape(RiffRadius.artwork))
        .riffClickable(role = Role.Button, label = item.title, onClick = onOpen).padding(horizontal = RiffSpace.tight),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        Box(Modifier.size(RiffEncoreText.topArt).clip(RoundedCornerShape(RiffRadius.artwork))
            .background(RiffColors.white.copy(alpha = RiffHome.placeholder))) {
            item.artwork?.let { url -> Box(Modifier.matchParentSize().trackArtwork(encoreArtworkSong(item, url), requestPixels = 128)) }
        }
        Column(Modifier.weight(1f)) {
            RiffText(item.title, style = RiffText.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            RiffText(listOfNotNull(item.subtitle.takeIf { it.isNotBlank() }, counted(item.plays, "play")).joinToString(" · "),
                style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
        }
    }
}

/** The lifetime coins, reached first and then the next of each kind. */
@Composable
private fun EncoreCoins(summary: EncoreSummary) {
    val coins = summary.coins
    if (coins.isEmpty()) return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("encore_coins"),
        horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        coins.forEach { coin ->
            Box(Modifier.riffGlass(RiffGlassRole.Pill, RoundedCornerShape(RiffRadius.pill),
                tint = RiffColors.white.copy(alpha = if (coin.reached) RiffHome.softFill else RiffHome.softFillOff))
                .padding(horizontal = RiffSpace.rowGap, vertical = RiffSpace.chipGap)
                .semantics { contentDescription = encoreCoinWords(coin) }) {
                RiffText(encoreCoinLabel(coin), style = RiffText.subtitle.copy(fontWeight = FontWeight.SemiBold),
                    color = if (coin.reached) RiffColors.white else RiffColors.muted, maxLines = 1)
            }
        }
    }
}

/** Sixteen weeks of listening across the section's width, each day the cover it was played from. */
@Composable
private fun EncoreCalendar(days: Map<LocalDate, Long>, covers: Map<LocalDate, EncoreItem>) {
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
                        start.month.getDisplayName(DayTextStyle.SHORT, Locale.US) else ""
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
                            if (day % 2 == 0) RiffText(name.getDisplayName(DayTextStyle.SHORT, Locale.UK),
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
                                val cover = covers[date]
                                val shape = RoundedCornerShape(RiffEncore.cellCorner)
                                Box(Modifier.size(cell).clip(shape).background(RiffColors.white.copy(alpha =
                                    if (value > 0) (RiffOpacity.hover + RiffOpacity.strong * value / top).coerceIn(0f, 1f)
                                    else RiffOpacity.border)).semantics { contentDescription = "$date" }) {
                                    cover?.let { item ->
                                        item.artwork?.let { url ->
                                            if (value > 0) Box(Modifier.matchParentSize().graphicsLayer {
                                                alpha = (.38f + .62f * (value.toFloat() / top)).coerceIn(0f, 1f)
                                            }.trackArtwork(encoreArtworkSong(item, url), requestPixels = 64))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Each hour's share, with the golden hour named, beside the calendar. */
@Composable
private fun EncoreWeekBars(summary: EncoreSummary) {
    val hours = summary.hours
    val peak = hours.indices.maxByOrNull { hours[it] } ?: return
    val motion = LocalMotionPolicy.current
    val growth = remember { androidx.compose.animation.core.Animatable(if (motion.reduced) 1f else 0f) }
    LaunchedEffect(summary.period) {
        if (!motion.reduced) {
            growth.snapTo(0f)
            growth.animateTo(1f, GlassMotion.timed(GlassMotion.ambientMs, motion))
        }
    }
    val most = hours.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    Column(verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        RiffText("By hour", style = RiffSearch.sectionHeading)
        RiffText("Most at ${encoreHourLabel(peak)}", style = RiffText.subtitle, color = RiffColors.muted)
        Row(Modifier.fillMaxWidth().height(RiffDesktop.chartHeight), verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(RiffDesktop.hairline)) {
            hours.forEachIndexed { hour, value ->
                val fraction = (value.toFloat() / most).coerceIn(0f, 1f) * growth.value
                Box(Modifier.weight(1f).fillMaxHeight(fraction.coerceAtLeast(.02f))
                    .clip(RoundedCornerShape(RiffDesktop.microInset))
                    .background(if (hour == peak) LocalAccent.current else RiffColors.white.copy(alpha = RiffOpacity.selected)))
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
                    Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(LocalAccent.current))
                }
            }
        }
    }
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
                else "Genres are off. Turn on Find genres in Settings → Privacy & data.",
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

/** One fact card's words, worked out from what the period already holds. */
internal data class EncoreFactCard(val title: String, val detail: String)

/** The facts only this listener has, most telling first. A fact with too little behind it is left out. */
internal fun encoreFactCards(summary: EncoreSummary): List<EncoreFactCard> = buildList {
    summary.habits.mostRepeatedTitle?.takeIf { summary.habits.mostRepeatedPlays > 1 }?.let { title ->
        add(EncoreFactCard("On repeat", "\u201c$title\u201d played ${summary.habits.mostRepeatedPlays} times."))
    }
    summary.personality?.let { personality ->
        add(EncoreFactCard(personalityName(personality), personalityDetail(personality)))
    }
    if (summary.habits.streakDays >= 2) {
        add(EncoreFactCard("${summary.habits.streakDays} day streak", "At least ten minutes of music, day after day."))
    }
    if (summary.habits.longestSessionPlays >= 5) {
        add(EncoreFactCard("Long session", "${summary.habits.longestSessionPlays} songs without a long pause."))
    }
    summary.habits.completion?.let { add(EncoreFactCard("Finished, not skipped", "${(it * 100).roundToInt()}% of songs heard to the end.")) }
    summary.habits.discovery?.let { add(EncoreFactCard("New to you", "${(it * 100).roundToInt()}% of your time went to artists first heard now.")) }
}.distinctBy { it.title }.take(4).ifEmpty { listOf(EncoreFactCard("Your listening", "The first plays of this period are here.")) }

private fun personalityName(personality: EncorePersonality) = when (personality) {
    EncorePersonality.NightOwl -> "Night owl"
    EncorePersonality.EarlyBird -> "Early bird"
    EncorePersonality.Loyal -> "Loyal"
    EncorePersonality.Explorer -> "Explorer"
}

private fun personalityDetail(personality: EncorePersonality) = when (personality) {
    EncorePersonality.NightOwl -> "Most of your listening was after 22:00."
    EncorePersonality.EarlyBird -> "Most of your listening was before 09:00."
    EncorePersonality.Loyal -> "A few artists, again and again."
    EncorePersonality.Explorer -> "Always finding artists you had not heard."
}

/** A coin's short label: "100 plays", "10,000 plays", "10 artists", "7 day streak", "10 hours listened". */
internal fun encoreCoinLabel(coin: EncoreCoin): String = when (coin.kind) {
    CoinKind.Hours -> when (coin.mark) {
        10 -> "10 hours listened"
        100 -> "100 hours listened"
        1000 -> "1,000 hours listened"
        else -> "%,d hours".format(coin.mark)
    }
    CoinKind.Plays -> "%,d plays".format(coin.mark)
    CoinKind.Artists -> "${coin.mark} artists"
    CoinKind.Days -> "${coin.mark} day streak"
}

internal fun encoreCoinWords(coin: EncoreCoin): String =
    if (coin.reached) "${encoreCoinLabel(coin)}, reached" else "${encoreCoinLabel(coin)}, ${"%,d".format(coin.value)} so far"

private fun encoreHourLabel(hour: Int) = "%02d:00".format(hour)

/** A bar's time in words: the weekday inside a week, the date inside a month, the month or year above that. */
internal fun encoreBarName(bar: EncoreBar, range: EncoreRange): String = when (bar.opens?.range) {
    EncoreRange.Day -> if (range == EncoreRange.Week) bar.start.dayOfWeek.getDisplayName(DayTextStyle.FULL, Locale.UK)
        else "${bar.start.dayOfMonth} ${bar.start.month.getDisplayName(DayTextStyle.SHORT, Locale.UK)}"
    EncoreRange.Month -> bar.start.month.getDisplayName(DayTextStyle.FULL, Locale.UK)
    else -> bar.start.year.toString()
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
