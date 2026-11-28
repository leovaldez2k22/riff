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
 * A short page of cards in a balanced 2-column row-aligned grid (or centered single column at narrow widths), in one
 * plain scroll. Replaces the jagged masonry layout and eliminates blank trailing columns: an odd trailing card spans
 * the full row width.
 */
@Composable internal fun RiffCardColumns(minColumn: Dp, modifier: Modifier = Modifier, gap: Dp = RiffSpace.block,
    maxColumns: Int = 2, content: RiffCardColumnsScope.() -> Unit) {
    val clearance = LocalPageBottomClearance.current
    val entries = RiffCardColumnsScope().apply(content).entries
    // Runs of one-column cards between the wide ones.
    val runs = mutableListOf<List<RiffCardColumnsScope.Entry>>()
    entries.forEach { entry ->
        if (entry.wide || runs.isEmpty() || runs.last().first().wide) runs += listOf(entry) else runs[runs.lastIndex] = runs.last() + entry
    }
    BoxWithConstraints(modifier) {
        val columns = cardColumnCount(maxWidth.value, minColumn.value, gap.value).coerceAtMost(maxColumns)
        CompositionLocalProvider(LocalPageBottomClearance provides RiffDesktop.zero) {
            Column(Modifier.fillMaxSize().riffEdgeFade().riffVerticalScroll(rememberScrollState()).padding(bottom = clearance)) {
                runs.forEachIndexed { index, run ->
                    if (index > 0) Spacer(Modifier.height(gap))
                    if (run.first().wide) key(run.first().key ?: "wide:$index") { Box(Modifier.fillMaxWidth()) { run.first().content() } }
                    else BalancedCardGrid(run, columns, gap)
                }
            }
        }
    }
}

@Composable private fun BalancedCardGrid(run: List<RiffCardColumnsScope.Entry>, columns: Int, gap: Dp) {
    Layout(content = { run.forEachIndexed { index, entry -> key(entry.key ?: "card:$index") { Box { entry.content() } } } },
        modifier = Modifier.fillMaxWidth()) { measurables, constraints ->
        val gapPx = gap.roundToPx()
        val width = constraints.maxWidth
        val placed = mutableListOf<Triple<androidx.compose.ui.layout.Placeable, Int, Int>>()
        var y = 0
        var i = 0
        while (i < measurables.size) {
            val remaining = measurables.size - i
            val rowCount = if (columns == 1 || remaining == 1) 1 else columns
            val colWidth = ((width - gapPx * (rowCount - 1)) / rowCount).coerceAtLeast(0)
            var rowHeight = 0
            for (col in 0 until rowCount) {
                val placeable = measurables[i + col].measure(Constraints.fixedWidth(colWidth))
                placed += Triple(placeable, col * (colWidth + gapPx), y)
                if (placeable.height > rowHeight) rowHeight = placeable.height
            }
            y += rowHeight + gapPx
            i += rowCount
        }
        val totalHeight = (y - gapPx).coerceAtLeast(0)
        layout(width, totalHeight) { placed.forEach { (placeable, x, py) -> placeable.place(x, py) } }
    }
}
