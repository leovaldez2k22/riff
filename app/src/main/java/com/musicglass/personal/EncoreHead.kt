package com.musicglass.personal

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import java.time.LocalDate
import kotlin.math.abs

internal fun encoreKindCount(summary: EncoreSummary, kind: String) = when (kind) { EncoreKind.SONG -> summary.songs; EncoreKind.ALBUM -> summary.albums; EncoreKind.ARTIST -> summary.artists; else -> summary.top(ENCORE_GENRE_KIND).size }
/** The kinds there is something of. Encore opens on albums, or on songs when no album is known. */
internal fun encoreKinds(summary: EncoreSummary) = listOf(EncoreKind.SONG, EncoreKind.ALBUM, EncoreKind.ARTIST, ENCORE_GENRE_KIND).filter { summary.top(it).isNotEmpty() }

/** Against the period before: the same point of it while this one still runs. Null under a minute. */
internal fun encoreChange(summary: EncoreSummary): Pair<String, Boolean>? {
    // A period the history only began in says nothing about more or less.
    if (summary.historyStart?.isAfter(summary.period.previous()?.start ?: return null) == true) return null
    val before = summary.previousSoFarMs ?: return null; val change = summary.listenedMs - before; if (abs(change) < 60_000) return null
    val name = if (!summary.running) encorePreviousName(summary.period.range) else string(when (summary.period.range) { EncoreRange.Day -> R.string.encore_by_now_yesterday; EncoreRange.Week -> R.string.encore_by_now_last_week; EncoreRange.Month -> R.string.encore_by_now_last_month; else -> R.string.encore_by_now_last_year })
    return string(if (change > 0) R.string.encore_more_than else R.string.encore_less_than, encoreDuration(change), name) to (change > 0)
}

@Composable internal fun EncoreTitle(summary: EncoreSummary?, seen: Boolean, onBack: () -> Unit, onSettings: () -> Unit, onStory: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = RiffEncorePage.ring), Arrangement.spacedBy(RiffSpace.item), Alignment.CenterVertically) {
    Box(Modifier.size(RiffSpace.touch).clip(CircleShape).background(RiffEncorePage.chip).clickable(role = Role.Button) { uiHaptic(); onBack() }.testTag("back"), Alignment.Center) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, string(R.string.back_to_x, string(R.string.library)), tint = White) }
    Text(string(R.string.encore), color = White, style = RiffEncorePage.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() })
    Box(Modifier.size(RiffSpace.touch).clip(CircleShape).background(RiffEncorePage.chip).clickable(role = Role.Button) { uiHaptic(); onSettings() }.testTag("encore_settings"), Alignment.Center) { Icon(Icons.Rounded.Settings, string(R.string.encore_settings), tint = White) }
    if (summary != null && !summary.empty) StoryRing(summary, seen, onStory)
}

/** The ring around the top song's cover that opens the period's story; coloured until the story has been watched. */
@Composable private fun StoryRing(summary: EncoreSummary, seen: Boolean, onOpen: () -> Unit) {
    val cover = summary.top(EncoreKind.SONG).firstOrNull(); val label = string(R.string.encore_watch)
    Box(Modifier.size(RiffEncorePage.ring).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); onOpen() }.semantics { contentDescription = label }.testTag("encore_story_ring"), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { val line = RiffEncorePage.ringLine.toPx(); drawCircle(if (seen) SolidColor(White.copy(alpha = .3f)) else Brush.sweepGradient(listOf(Pink, AccentWarm, Pink)), size.minDimension / 2 - line / 2, style = Stroke(line)) }
        CatalogArtwork(cover?.artwork, cover?.key ?: "encore", Modifier.size(RiffEncorePage.ringCover).clip(CircleShape))
    }
}

/** Day, Week, Month, Year, All. Holding one opens its story. */
@Composable internal fun EncoreRanges(range: EncoreRange, onPick: (EncoreRange) -> Unit, onHold: (EncoreRange) -> Unit) = Row(Modifier.fillMaxWidth().clip(CircleShape).background(RiffEncorePage.chip)) {
    EncoreRange.entries.forEach { one -> val on = one == range
        Box(Modifier.weight(1f).heightIn(min = RiffEncorePage.segment).clip(CircleShape).background(if (on) White else Color.Transparent)
            .combinedClickable(role = Role.Tab, onClick = { uiHaptic(HapticCue.Selection); onPick(one) }, onLongClick = { uiHaptic(HapticCue.Threshold); onHold(one) }, onLongClickLabel = string(R.string.encore_watch)).semantics { selected = on }.testTag("encore_range_${one.ordinal}"), Alignment.Center) {
            Text(if (one == EncoreRange.All) string(R.string.all) else encoreRangeLabel(one), color = if (on) Color.Black else White, style = RiffEncorePage.segmentText.upTo(SHORT_WORDS), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) } }
}

/** A time with its numbers large and its units small. */
private fun bigTime(ms: Long): AnnotatedString = buildAnnotatedString { val small = SpanStyle(fontSize = RiffEncorePage.time.fontSize * RiffEncorePage.UNIT, letterSpacing = RiffEncorePage.UNIT_SPACE)
    encoreDuration(ms).forEach { c -> if (c.isDigit()) append(c) else withStyle(small) { append(c) } } }

/** Which period it is and how long was listened in it, between the steps to the ones beside it. A swipe steps too. */
@Composable internal fun EncoreTime(label: String, summary: EncoreSummary?, canBack: Boolean, canNext: Boolean, onStep: (Boolean) -> Unit) {
    val motion = LocalMotionPolicy.current; val ms = summary?.listenedMs ?: 0; val step by rememberUpdatedState(onStep)
    val shown = remember(summary?.period) { Animatable(if (motion.reduced) ms.toFloat() else 0f) }
    LaunchedEffect(summary?.period, ms) { if (motion.reduced) shown.snapTo(ms.toFloat()) else shown.animateTo(ms.toFloat(), GlassMotion.timed(GlassMotion.ambientMs, motion)) }
    Row(Modifier.fillMaxWidth().pointerInput(summary?.period) { var travel = 0f; detectHorizontalDragGestures(onDragStart = { travel = 0f }, onDragEnd = { if (abs(travel) > size.width / 5f) step(travel < 0) }) { change, by -> change.consume(); travel += by } }, verticalAlignment = Alignment.CenterVertically) {
        StepButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, string(R.string.encore_previous_period), "encore_previous", canBack) { onStep(false) }
        Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = White, style = RiffEncorePage.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("encore_period"))
            BoxWithConstraints(Modifier.fillMaxWidth(), Alignment.Center) {
                // As large as fits on one line: a thousand hours and large text are both made smaller.
                val measurer = rememberTextMeasurer(); val room = constraints.maxWidth; val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                val style = RiffEncorePage.time.copy(fontSize = RiffEncorePage.time.fontSize / scale, lineHeight = RiffEncorePage.time.lineHeight / scale); val whole = remember(ms, room, scale) { measurer.measure(bigTime(ms), RiffEncorePage.time, softWrap = false).size.width }
                val fit = minOf(1f / scale, room.toFloat() / whole.coerceAtLeast(1))
                if (summary == null) Quiet(RiffEncorePage.time.lineHeight) else Text(bigTime(shown.value.toLong()).mapAnnotated(fit), color = White, textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
                    style = style.copy(fontSize = RiffEncorePage.time.fontSize * fit, letterSpacing = RiffEncorePage.time.letterSpacing * fit), modifier = Modifier.testTag("encore_total").semantics { contentDescription = encoreDuration(ms) })
            }
        }
        StepButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, string(R.string.encore_next_period), "encore_next", canNext) { onStep(true) }
    }
}
private fun AnnotatedString.mapAnnotated(fit: Float): AnnotatedString = AnnotatedString(text, spanStyles.map { it.copy(item = it.item.copy(fontSize = it.item.fontSize * fit)) })

@Composable private fun StepButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String, on: Boolean, onClick: () -> Unit) =
    Box(Modifier.size(RiffSpace.touch).clip(CircleShape).clickable(on, role = Role.Button, onClick = onClick).testTag(tag), Alignment.Center) { Icon(icon, label, tint = White.copy(alpha = if (on) 1f else .28f)) }

/** A line that is still to come. */
@Composable private fun Quiet(high: androidx.compose.ui.unit.TextUnit) = Box(Modifier.height(with(LocalDensity.current) { (high / fontScale).toDp() }), Alignment.Center) { Box(Modifier.width(RiffEncorePage.quietWide).height(RiffEncorePage.quiet).clip(CircleShape).background(White.copy(alpha = .12f))) }

/** "15 songs, 13 albums, 13 artists": each is also the way to see them. */
@Composable internal fun EncoreKindChips(summary: EncoreSummary?, kind: String, onKind: (String) -> Unit) = Box(Modifier.fillMaxWidth().heightIn(min = RiffSpace.touch), Alignment.Center) {
    if (summary == null) Row(Modifier.clearAndSetSemantics {}, Arrangement.spacedBy(RiffSpace.item)) { repeat(3) { Box(Modifier.size(RiffEncorePage.chipWide, RiffSpace.touch).clip(CircleShape).background(RiffEncorePage.chip)) } }
    else Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = RiffEncorePage.edge), Arrangement.spacedBy(RiffSpace.item)) {
        encoreKinds(summary).forEach { one -> val n = encoreKindCount(summary, one)
            ChoiceChip(quantity(when (one) { EncoreKind.SONG -> R.plurals.encore_n_songs; EncoreKind.ALBUM -> R.plurals.encore_n_albums; EncoreKind.ARTIST -> R.plurals.encore_n_artists; else -> R.plurals.encore_n_genres }, n), one == kind, "encore_kind_$one", RiffEncorePage.chip) { uiHaptic(HapticCue.Selection); onKind(one) } } }
}

/** The place of [EncoreLine] until there is something to say. */
@Composable internal fun EncoreLineQuiet() = Box(Modifier.fillMaxWidth(), Alignment.Center) { Text("", style = RiffEncorePage.line); Quiet(RiffEncorePage.line.lineHeight) }

/** "23 plays, 53 m less than by now last week", and the goal of the week. */
@Composable internal fun EncoreLine(summary: EncoreSummary, goal: Int) = Column(Modifier.fillMaxWidth().padding(horizontal = RiffEncorePage.edge), horizontalAlignment = Alignment.CenterHorizontally) {
    val change = encoreChange(summary); val plays = quantity(R.plurals.encore_n_plays, summary.plays)
    Text(buildAnnotatedString { append(plays); if (change != null) { append(", "); withStyle(SpanStyle(color = if (change.second) RiffEncorePage.more else Color.Unspecified)) { append(change.first) } } }, color = RiffEncorePage.soft, style = RiffEncorePage.line, textAlign = TextAlign.Center, modifier = Modifier.testTag("encore_change"))
    if (goal > 0 && summary.period.range == EncoreRange.Week) { val part = encoreGoalProgress(summary.listenedMs, goal); val words = if (part >= 1f) string(R.string.encore_goal_reached, goal) else string(R.string.encore_goal_line, encoreDuration(summary.listenedMs), goal)
        Box(Modifier.padding(top = RiffSpace.item).padding(horizontal = RiffEncorePage.goalSide).fillMaxWidth().height(RiffEncorePage.goal).clip(CircleShape).background(Color.Black.copy(alpha = .28f)).semantics { contentDescription = words }.testTag("encore_goal")) {
            Box(Modifier.fillMaxWidth(part).fillMaxHeight().clip(CircleShape).background(Brush.horizontalGradient(listOf(Pink, AccentWarm)))) } }
}

internal val AccentWarm = Color(0xFFFFB86B)
