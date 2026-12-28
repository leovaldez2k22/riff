package com.musicglass.personal

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset
import kotlinx.coroutines.delay

/** Between two pictures of something small that moves without end: about thirty a second, where the screen could ask for 120. */
internal const val CALM_SLEEP_MS = 24L

/** Milliseconds that run on while [running], about thirty times a second. Read it while drawing. */
@Composable internal fun rememberCalmClock(running: Boolean = true): State<Long> {
    val now = remember { mutableLongStateOf(0L) }
    LaunchedEffect(running) { if (running) { var last = 0L; while (true) { withInfiniteAnimationFrameMillis { at -> if (last != 0L) now.longValue += at - last; last = at }; delay(CALM_SLEEP_MS) } } }
    return now
}

/** From [from] to [to] and back, [ms] each way, as an endless eased animation does it. */
internal fun toAndFro(nowMs: Long, ms: Int, from: Float, to: Float): Float {
    val part = (nowMs % (2L * ms)) / ms.toFloat()
    return from + (to - from) * FastOutSlowInEasing.transform(if (part <= 1f) part else 2f - part)
}

/** The count of one song. The row that shows it is drawn again for its own count, and not for each one that comes for others. */
@Composable internal fun PlayCountEnricher.shown(id: String?): String? { val count by remember(this, id) { derivedStateOf { id?.let { counts[it] } } }; return count }

/** As wide as [width] says while the page is laid out: a width that moves then needs nothing made anew. */
internal fun Modifier.movingWidth(width: () -> Dp): Modifier = layout { measurable, constraints ->
    val wide = constraints.constrainWidth(width().roundToPx()); val placed = measurable.measure(constraints.copy(minWidth = wide, maxWidth = wide))
    layout(wide, placed.height) { placed.place(0, 0) }
}
/** The same for a square. */
internal fun Modifier.movingSquare(side: () -> Dp): Modifier = layout { measurable, constraints ->
    val long = side().roundToPx(); val wide = long.coerceIn(constraints.minWidth, constraints.maxWidth); val high = long.coerceIn(constraints.minHeight, constraints.maxHeight)
    val placed = measurable.measure(constraints.copy(wide, wide, high, high)); layout(wide, high) { placed.place(0, 0) }
}
/** The same for the room at both ends. */
internal fun Modifier.movingEnds(start: () -> Dp, end: () -> Dp = { Dp.Hairline }): Modifier = layout { measurable, constraints ->
    val before = start().roundToPx(); val both = before + end().roundToPx(); val placed = measurable.measure(constraints.offset(horizontal = -both))
    layout(constraints.constrainWidth(placed.width + both), placed.height) { placed.placeRelative(before, 0) }
}
