package com.musicglass.desktop

import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos

/**
 * Owner, 10 December 2026: "how about opening a template page and then loading all the stuff in the page?" The first
 * visit to a page drew every visible shelf in one frame, so the window froze for 100–600 ms after the click. Now the
 * page's frame (title, chips, background) shows at once and its list rows are filled in one per frame: [REVEAL_ROWS]
 * frames at most, each with one shelf's work. A later visit, and anything outside a page, shows everything at once.
 */
internal const val REVEAL_ROWS = 24

/** How many of a page's list rows may be drawn now; [Int.MAX_VALUE] when nothing is held back. */
internal val LocalRevealedRows = compositionLocalOf { Int.MAX_VALUE }

/**
 * True while the start-up logo covers the window. Lag audit (11 December 2026): a page first built beneath it shows all
 * its rows at once; filling it row by row only kept the logo waiting for frames nobody could see.
 */
@Volatile internal var startupCovering = false

/** The revealed-row count for a page being shown for the first time: 1, then one more each frame. */
@Composable internal fun rememberRevealedRows(firstVisit: Boolean): Int {
    if (!firstVisit) return Int.MAX_VALUE
    val shown = remember { mutableIntStateOf(1) }
    LaunchedEffect(Unit) {
        while (shown.intValue < REVEAL_ROWS) { withFrameNanos { }; shown.intValue++ }
        shown.intValue = Int.MAX_VALUE
    }
    return shown.intValue
}

/**
 * A [LazyListScope] whose rows wait their turn: row n of the list draws once [LocalRevealedRows] passes n. A row not yet
 * revealed takes no space, so the rows above it settle first and the page fills from the top.
 */
internal class RevealingListScope(private val scope: LazyListScope, private val revealed: Int) : LazyListScope by scope {
    private var next = 0
    private fun gate(index: Int, content: @Composable LazyItemScope.() -> Unit): @Composable LazyItemScope.() -> Unit {
        val limit = revealed
        return if (limit == Int.MAX_VALUE) content else ({ if (index < limit) content() })
    }
    override fun item(key: Any?, contentType: Any?, content: @Composable LazyItemScope.() -> Unit) {
        scope.item(key, contentType, gate(next++, content))
    }
    override fun items(count: Int, key: ((Int) -> Any)?, contentType: (Int) -> Any?, itemContent: @Composable LazyItemScope.(Int) -> Unit) {
        val base = next; next += count; val limit = revealed
        if (limit == Int.MAX_VALUE) { scope.items(count, key, contentType, itemContent); return }
        scope.items(count, key, contentType) { i -> if (base + i < limit) itemContent(i) }
    }
}
