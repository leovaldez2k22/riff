package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The sections of one [RiffCardColumns] page: [item] and [wideItem] flow in a clean single-column settings list
 * separated by hairline dividers, eliminating jagged 2-column voids and oversized rectangular card boxes.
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

private val SETTINGS_LIST_MAX_WIDTH = 820.dp

/**
 * Clean, borderless single-column settings scroll with hairline dividers between sections so short and tall groups
 * never leave empty column voids beside each other.
 */
@Composable internal fun RiffCardColumns(minColumn: Dp, modifier: Modifier = Modifier, gap: Dp = RiffSpace.block,
    maxColumns: Int = 2, content: RiffCardColumnsScope.() -> Unit) {
    val clearance = LocalPageBottomClearance.current
    val entries = RiffCardColumnsScope().apply(content).entries
    CompositionLocalProvider(LocalPageBottomClearance provides RiffDesktop.zero) {
        Column(modifier.fillMaxSize().riffEdgeFade().riffVerticalScroll(rememberScrollState()).padding(bottom = clearance)) {
            Column(Modifier.fillMaxWidth().widthIn(max = SETTINGS_LIST_MAX_WIDTH)) {
                entries.forEachIndexed { index, entry ->
                    if (index > 0) {
                        Spacer(Modifier.height(RiffSpace.item))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(RiffColors.white.copy(alpha = 0.08f)))
                        Spacer(Modifier.height(RiffSpace.item))
                    }
                    key(entry.key ?: "section:$index") {
                        Box(Modifier.fillMaxWidth()) { entry.content() }
                    }
                }
            }
        }
    }
}
