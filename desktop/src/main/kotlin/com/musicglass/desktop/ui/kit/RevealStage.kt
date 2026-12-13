package com.musicglass.desktop

import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.first

/**
 * Owner, 10 December 2026: "how about opening a template page and then loading all the stuff in the page?" The first
 * visit to a page drew every visible shelf in one frame, so the window froze for 100–600 ms after the click. Now the
 * page's frame (title, chips, background) shows at once and its list rows are filled in one per frame: [REVEAL_ROWS]
 * frames at most, each with one shelf's work. A later visit, and anything outside a page, shows everything at once.
 */
internal const val REVEAL_ROWS = 24

/**
 * How many of a page's list rows may be drawn now; [Int.MAX_VALUE] when nothing is held back.
 *
 * State split (11 December 2026): provided as a [State] that keeps its identity while its count rises. Provided as the
 * count itself it changed every frame of the ramp, and a changed provided value turns off skipping for everything below
 * the provider: each kept page was rebuilt whole on each of its first 24 frames. Only the lists read the count now.
 */
internal val LocalRevealedRows = compositionLocalOf<androidx.compose.runtime.State<Int>> { ALL_ROWS_REVEALED }
internal val ALL_ROWS_REVEALED: androidx.compose.runtime.State<Int> = object : androidx.compose.runtime.State<Int> { override val value = Int.MAX_VALUE }

/**
 * True while the start-up logo covers the window. While covered, Home composes only its above-the-fold rows
 * ([STARTUP_ABOVE_FOLD_ROWS]: header, top band, Quick picks) so initial composition and Direct3D pipeline creation
 * stay lean; below-the-fold shelves attach right after the dissolve finishes.
 */
internal const val STARTUP_ABOVE_FOLD_ROWS = 4
@Volatile internal var startupCovering = false
internal val startupCoveringState = mutableStateOf(false)
internal fun updateStartupCovering(covering: Boolean) {
    startupCovering = covering
    startupCoveringState.value = covering
}

/** The revealed-row count for a page being shown for the first time, stepping by [step] rows per frame. */
@Composable internal fun rememberRevealedRows(firstVisit: Boolean, step: Int = 1): androidx.compose.runtime.State<Int> {
    val startedUnderLogo = remember { !firstVisit && startupCovering }
    if (!firstVisit && !startedUnderLogo) return ALL_ROWS_REVEALED
    if (startedUnderLogo) {
        val shown = remember { mutableIntStateOf(STARTUP_ABOVE_FOLD_ROWS) }
        LaunchedEffect(Unit) {
            snapshotFlow { startupCoveringState.value }.first { !it }
            withFrameNanos { }
            shown.intValue = Int.MAX_VALUE
        }
        return shown
    }
    val stride = step.coerceAtLeast(1)
    val shown = remember { mutableIntStateOf(stride) }
    LaunchedEffect(Unit) {
        while (shown.intValue < REVEAL_ROWS) { withFrameNanos { }; shown.intValue += stride }
        shown.intValue = Int.MAX_VALUE
    }
    return shown
}

/**
 * A [LazyListScope] whose rows wait their turn: row n of the list draws once [LocalRevealedRows] passes n. A row not yet
 * revealed takes no space, so the rows above it settle first and the page fills from the top.
 */
internal class RevealingListScope(private val scope: LazyListScope, private val revealed: Int) : LazyListScope by scope {
    private var next = 0
    private fun gate(index: Int, content: @Composable LazyItemScope.() -> Unit): @Composable LazyItemScope.() -> Unit {
        val limit = revealed
        // Keep the same wrapper lambda shape when limit reaches Int.MAX_VALUE so Compose never changes
        // the item's slot-table group key and tears down/rebuilds already-revealed rows (losing focus/state).
        return { if (index < limit) content() }
    }
    override fun item(key: Any?, contentType: Any?, content: @Composable LazyItemScope.() -> Unit) {
        scope.item(key, contentType, gate(next++, content))
    }
    override fun items(count: Int, key: ((Int) -> Any)?, contentType: (Int) -> Any?, itemContent: @Composable LazyItemScope.(Int) -> Unit) {
        val base = next; next += count; val limit = revealed
        scope.items(count, key, contentType) { i -> if (base + i < limit) itemContent(i) }
    }
}
