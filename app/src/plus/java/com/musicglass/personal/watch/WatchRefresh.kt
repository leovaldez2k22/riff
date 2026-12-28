package com.musicglass.personal.watch

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * Pulled down at its top, a page loads anew, as Home does; the ring comes out below the bars that take up [under]. [busy] is true
 * while anything loads, more of the same list as well, so the ring turns only from a pull until nothing loads any more, and where [turns] says that the page is loaded anew without one.
 * What came is shown from the top of [list]: else it would hold on to what was there before and leave the new above it, out of sight.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun WatchRefresh(busy: Boolean, onFresh: () -> Unit, under: PaddingValues, modifier: Modifier = Modifier.fillMaxSize(), list: LazyListState? = null, turns: Boolean = false, content: @Composable BoxScope.() -> Unit) {
    val turning = rememberPullToRefreshState(); var pulled by remember { mutableStateOf(false) }
    // Also when nothing came of the pull: a ring that is never told to go stays where it was let go.
    LaunchedEffect(busy, pulled) { if (!busy) pulled = false }; SideEffect { if (pulled && !busy) list?.requestScrollToItem(0) }
    val on = pulled || turns
    PullToRefreshBox(on, { pulled = true; onFresh() }, modifier, turning, indicator = { PullToRefreshDefaults.Indicator(turning, on, Modifier.align(Alignment.TopCenter).padding(top = under.calculateTopPadding()), containerColor = WatchLook.raised, color = WatchLook.accent) }, content = content)
}
