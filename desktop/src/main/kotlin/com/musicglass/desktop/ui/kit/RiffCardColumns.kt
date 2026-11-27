package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

/**
 * The cards of one [RiffCardColumns] page: [item] takes one column, [wideItem] the whole width. The calls match the
 * lazy staggered grid's, so a page moves between the two without changing its cards.
 */
internal class RiffCardColumnsScope {
    internal class Entry(val wide: Boolean, val key: Any?, val content: @Composable () -> Unit)
    internal val entries = mutableListOf<Entry>()
    fun item(key: Any? = null, content: @Composable () -> Unit) { entries += Entry(false, key, content) }
    fun wideItem(key: Any? = null, content: @Composable () -> Unit) { entries += Entry(true, key, content) }
    fun <T> items(list: List<T>, key: ((T) -> Any)? = null, span: ((T) -> StaggeredGridItemSpan)? = null, content: @Composable (T) -> Unit) {
        list.forEach { value -> entries += Entry(span?.invoke(value) == StaggeredGridItemSpan.FullLine, key?.invoke(value)) { content(value) } }
    }
}

/** As the staggered grid's adaptive cells: as many columns of at least [minColumn] as fit, never fewer than one. */
internal fun cardColumnCount(width: Float, minColumn: Float, gap: Float): Int =
    ((width + gap) / (minColumn + gap)).toInt().coerceAtLeast(1)

/**
 * A short page of cards side by side and under each other, in one plain scroll. Settings used a lazy staggered grid;
 * at 150 % scale scrolling Downloads & data to its end emptied it until the page was opened again (owner pass,
 * 27 November 2026). A settings page holds a few dozen cards at most, so nothing here needs to be lazy.
 */
@Composable internal fun RiffCardColumns(minColumn: Dp, modifier: Modifier = Modifier, gap: Dp = RiffSpace.block,
    content: RiffCardColumnsScope.() -> Unit) {
    val clearance = LocalPageBottomClearance.current
    val entries = RiffCardColumnsScope().apply(content).entries
    // Runs of one-column cards between the wide ones.
    val runs = mutableListOf<List<RiffCardColumnsScope.Entry>>()
    entries.forEach { entry ->
        if (entry.wide || runs.isEmpty() || runs.last().first().wide) runs += listOf(entry) else runs[runs.lastIndex] = runs.last() + entry
    }
    BoxWithConstraints(modifier) {
        val columns = cardColumnCount(maxWidth.value, minColumn.value, gap.value)
        CompositionLocalProvider(LocalPageBottomClearance provides RiffDesktop.zero) {
            Column(Modifier.fillMaxSize().riffEdgeFade().riffVerticalScroll(rememberScrollState()).padding(bottom = clearance)) {
                runs.forEachIndexed { index, run ->
                    if (index > 0) Spacer(Modifier.height(gap))
                    if (run.first().wide) key(run.first().key ?: "wide:$index") { Box(Modifier.fillMaxWidth()) { run.first().content() } }
                    else CardMasonry(run, columns, gap)
                }
            }
        }
    }
}

@Composable private fun CardMasonry(run: List<RiffCardColumnsScope.Entry>, columns: Int, gap: Dp) {
    Layout(content = { run.forEachIndexed { index, entry -> key(entry.key ?: "card:$index") { Box { entry.content() } } } },
        modifier = Modifier.fillMaxWidth()) { measurables, constraints ->
        val gapPx = gap.roundToPx()
        val width = constraints.maxWidth
        val columnWidth = ((width - gapPx * (columns - 1)) / columns).coerceAtLeast(0)
        val heights = IntArray(columns)
        val placed = measurables.map { measurable ->
            // Each card goes under the shortest column, as the staggered grid placed them.
            val column = heights.indices.minBy { heights[it] }
            val placeable = measurable.measure(Constraints.fixedWidth(columnWidth))
            val y = heights[column]
            heights[column] += placeable.height + gapPx
            Triple(placeable, column * (columnWidth + gapPx), y)
        }
        val height = ((heights.maxOrNull() ?: 0) - gapPx).coerceAtLeast(0)
        layout(width, height) { placed.forEach { (placeable, x, y) -> placeable.place(x, y) } }
    }
}
