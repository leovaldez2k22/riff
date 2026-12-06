package com.musicglass.personal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A part's name on the Encore page. */
@Composable internal fun EncoreHeading(text: String, modifier: Modifier = Modifier) =
    Text(text, color = White, style = RiffEncorePage.head, modifier = modifier.encoreColumn().semantics { heading() })

/** The width of words and lists, also on a wide screen. */
internal fun Modifier.encoreColumn() = fillMaxWidth().wrapContentWidth().widthIn(max = RiffEncorePage.listWidest).fillMaxWidth().padding(horizontal = RiffEncorePage.edge)

/** How far item [index] is from the middle of its row: 0 there, 1 for one place to the right. */
internal fun LazyListState.fromMiddle(index: Int): Float {
    val info = layoutInfo; val shown = info.visibleItemsInfo; val item = shown.firstOrNull { it.index == index } ?: return 2f
    val step = (if (shown.size > 1) abs(shown[1].offset - shown[0].offset) else item.size).coerceAtLeast(1)
    return (item.offset + item.size / 2f - (info.viewportStartOffset + info.viewportEndOffset) / 2f) / step
}
/** The item nearest the middle of its row. */
internal fun LazyListState.middle(): Int {
    val info = layoutInfo; val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2f
    return info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2f - middle) }?.index ?: firstVisibleItemIndex
}

/** "Tuesday", "Monday 12 October", "October", "2025": a bar's time by its full name. */
internal fun encoreBarName(bar: EncoreBar, range: EncoreRange, locale: Locale = Locale.getDefault()): String = when (bar.opens?.range) {
    EncoreRange.Day -> if (range == EncoreRange.Week) bar.start.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, locale)
        else bar.start.format(DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEEdMMM"), locale))
    EncoreRange.Month -> bar.start.month.getDisplayName(TextStyle.FULL_STANDALONE, locale)
    else -> bar.start.year.toString()
}

/** The days, months or years of the period as large covers; the bars underneath move through them, and a tap goes in. */
@Composable internal fun EncoreBiggest(summary: EncoreSummary, covers: Map<LocalDate, EncoreItem>, onOpen: (EncorePeriod) -> Unit) {
    val range = summary.period.range; val bars = summary.bars
    val played = remember(summary, covers) { bars.indices.filter { bars[it].listenedMs > 0 && bars[it].start in covers } }
    val best = played.maxByOrNull { bars[it].listenedMs } ?: return
    val scope = rememberCoroutineScope(); val motion = LocalMotionPolicy.current; val row = rememberLazyListState(played.indexOf(best))
    val at by remember(row, played) { derivedStateOf { played.getOrElse(row.middle()) { best } } }
    fun go(bar: Int, smooth: Boolean) {
        val to = played.indices.minBy { abs(played[it] - bar) }
        scope.launch { if (smooth && !motion.reduced) row.animateScrollToItem(to) else row.scrollToItem(to) }
    }
    Column(Modifier.fillMaxWidth().testTag("encore_biggest")) {
        EncoreHeading(string(when (bars[best].opens?.range) { EncoreRange.Day -> R.string.encore_biggest_day; EncoreRange.Month -> R.string.encore_biggest_month; else -> R.string.encore_biggest_year }, encoreBarName(bars[best], range)))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val size = minOf(RiffEncorePage.day, maxWidth * WIDEST_DAY)
            LazyRow(Modifier.fillMaxWidth().padding(top = RiffSpace.item).testTag("encore_days"), row, PaddingValues(horizontal = (maxWidth - size) / 2, vertical = RiffSpace.block),
                horizontalArrangement = Arrangement.spacedBy(RiffEncorePage.dayGap), flingBehavior = rememberSnapFlingBehavior(row, SnapPosition.Center)) {
                itemsIndexed(played, key = { _, it -> bars[it].start.toString() }) { i, index ->
                    val bar = bars[index]; val cover = covers.getValue(bar.start)
                    Column(Modifier.width(size).graphicsLayer { val k = abs(row.fromMiddle(i)).coerceAtMost(1f); scaleX = 1 - .16f * k; scaleY = scaleX; alpha = 1 - .45f * k; transformOrigin = TransformOrigin(.5f, .6f) }
                        .clickable(role = Role.Button) { if (at != index) { uiHaptic(HapticCue.Selection); go(index, true) } else bar.opens?.let { uiHaptic(); onOpen(it) } }.testTag("encore_day_$i"), horizontalAlignment = Alignment.CenterHorizontally) {
                        CatalogArtwork(cover.artwork, cover.key, Modifier.size(size).shadow(RiffSpace.section, RoundedCornerShape(RiffEncorePage.dayCorner)).background(RiffEncorePage.plain))
                        Text(encoreBarName(bar, range), color = White, style = RiffEncorePage.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = RiffSpace.block))
                        Text(string(R.string.encore_mostly, encoreDuration(bar.listenedMs), cover.title), color = RiffEncorePage.soft, style = RiffEncorePage.detail, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Bars(bars, range, at) { go(it, false) }
    }
}
private const val WIDEST_DAY = .72f

/** The whole period at a glance. A finger on it chooses, as on a slider. */
@Composable private fun Bars(bars: List<EncoreBar>, range: EncoreRange, at: Int, onPick: (Int) -> Unit) {
    val top = bars.maxOf { it.listenedMs }.coerceAtLeast(1).toFloat(); val pick by rememberUpdatedState(onPick); val now by rememberUpdatedState(at)
    val words = bars[at].let { encoreBarName(it, range) + ", " + encoreDuration(it.listenedMs) }
    fun choose(x: Float, width: Int) { val i = (x / width * bars.size).toInt().coerceIn(0, bars.lastIndex); if (i != now && bars[i].listenedMs > 0) { uiHaptic(HapticCue.Selection); pick(i) } }
    Column(Modifier.encoreColumn()
        .pointerInput(bars) { detectHorizontalDragGestures(onDragStart = { choose(it.x, size.width) }) { change, _ -> change.consume(); choose(change.position.x, size.width) } }
        .pointerInput(bars) { detectTapGestures { choose(it.x, size.width) } }
        .clearAndSetSemantics {
            contentDescription = string(R.string.encore_choose_bar); stateDescription = words
            progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), 0f..bars.lastIndex.toFloat(), (bars.size - 2).coerceAtLeast(0)); setProgress { pick(it.roundToInt().coerceIn(0, bars.lastIndex)); true }
        }.testTag("encore_bars")) {
        Canvas(Modifier.fillMaxWidth().height(RiffEncorePage.bars)) {
            val slot = size.width / bars.size; val wide = minOf(slot - RiffEncorePage.barGap.toPx(), RiffEncorePage.bar.toPx()).coerceAtLeast(1f); val corner = CornerRadius(RiffEncorePage.barCorner.toPx().coerceAtMost(wide / 2))
            bars.forEachIndexed { i, bar ->
                val high = if (bar.listenedMs > 0) (bar.listenedMs / top * size.height).coerceAtLeast(RiffEncorePage.barLeast.toPx()) else RiffEncorePage.barGap.toPx()
                drawRoundRect(if (i == at) Pink else White.copy(alpha = .4f), Offset(i * slot + (slot - wide) / 2, size.height - high), Size(wide, high), corner)
            }
        }
        val every = when { bars.size > 24 -> 7; bars.size > 14 -> 3; else -> 1 }
        Row(Modifier.fillMaxWidth().heightIn(min = RiffEncorePage.barWords), verticalAlignment = Alignment.Bottom) {
            bars.forEachIndexed { i, bar -> Box(Modifier.weight(1f), Alignment.Center) {
                if (i % every == 0) Text(encoreBarLabel(bar, range), color = if (i == at) White else RiffEncorePage.soft, style = RiffEncorePage.number.upTo(SHORT_WORDS), maxLines = 1, softWrap = false, modifier = Modifier.wrapContentWidth(unbounded = true)) } }
        }
    }
}

/** The months of the calendar, the latest first, at most a year of them. */
internal fun encoreMonths(period: EncorePeriod, start: LocalDate?, today: LocalDate): List<LocalDate> {
    val last = minOf(period.end.minusDays(1), today).withDayOfMonth(1); val first = maxOf(period.start, start ?: period.start).withDayOfMonth(1)
    return generateSequence(last) { it.minusMonths(1) }.takeWhile { !it.isBefore(first) }.take(ENCORE_CALENDAR_MONTHS.toInt()).toList()
}

@Composable internal fun EncoreWeekdays(firstDay: DayOfWeek) = Row(Modifier.encoreColumn().padding(top = RiffSpace.block).clearAndSetSemantics { }) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    repeat(7) { Text(firstDay.plus(it.toLong()).getDisplayName(TextStyle.NARROW_STANDALONE, locale), color = RiffEncorePage.soft, style = RiffEncorePage.mark, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
}

/** A month with the cover of each day, as large as the listening of that day. [most] is the longest day of all that is shown. */
@Composable internal fun EncoreMonth(month: LocalDate, named: Boolean, daily: Map<LocalDate, Long>, covers: Map<LocalDate, EncoreItem>, most: Long, firstDay: DayOfWeek, today: LocalDate, onOpen: (EncorePeriod) -> Unit) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]; val before = Math.floorMod(month.dayOfWeek.value - firstDay.value, 7)
    // This month ends with this week.
    val shown = if (month == today.withDayOfMonth(1)) minOf(month.lengthOfMonth(), today.dayOfMonth + 6 - Math.floorMod(today.dayOfWeek.value - firstDay.value, 7)) else month.lengthOfMonth()
    Column(Modifier.encoreColumn().testTag("encore_month")) {
        if (named) Text(if (month.year == today.year) month.month.getDisplayName(TextStyle.FULL_STANDALONE, locale) else month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)), color = White, style = RiffEncorePage.month,
            modifier = Modifier.padding(top = RiffSpace.icon, bottom = RiffSpace.tight).semantics { heading() })
        for (week in 0..(before + shown - 1) / 7) Row(Modifier.fillMaxWidth()) {
            for (column in 0..6) { val number = week * 7 + column - before + 1
                if (number !in 1..shown) Spacer(Modifier.weight(1f)) else { val day = month.withDayOfMonth(number); Day(day, daily[day] ?: 0, covers[day], most, today, onOpen) } }
        }
    }
}

@Composable private fun RowScope.Day(day: LocalDate, ms: Long, cover: EncoreItem?, most: Long, today: LocalDate, onOpen: (EncorePeriod) -> Unit) {
    val words = encoreShortDay(day, today) + ", " + encoreDuration(ms); val heard = cover != null && ms > 0
    Column(Modifier.weight(1f).heightIn(min = RiffEncorePage.cell).then(if (heard) Modifier.clickable(role = Role.Button) { uiHaptic(); onOpen(EncorePeriod(EncoreRange.Day, day, day.plusDays(1))) }.testTag("encore_calendar_day") else Modifier)
        .semantics(mergeDescendants = true) { contentDescription = words }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(RiffEncorePage.cellCover), Alignment.Center) {
            if (cover != null && ms > 0) {
                val size: Dp = (RiffEncorePage.cellCover.value * sqrt(ms.toFloat() / most.coerceAtLeast(1))).coerceIn(RiffEncorePage.cellLeast.value, RiffEncorePage.cellCover.value).dp
                CatalogArtwork(cover.artwork, cover.key, Modifier.size(size).clip(RoundedCornerShape(RiffEncorePage.cellCorner)).background(RiffEncorePage.plain))
            } else Box(Modifier.size(RiffEncorePage.dot).background(White.copy(alpha = .28f), CircleShape))
        }
        val now = day == today
        Text(day.dayOfMonth.toString(), color = if (now) Color.Black else RiffEncorePage.soft, style = RiffEncorePage.number, maxLines = 1,
            modifier = Modifier.clearAndSetSemantics { }.then(if (now) Modifier.background(Pink, CircleShape).padding(horizontal = RiffSpace.chipGap) else Modifier))
    }
}
