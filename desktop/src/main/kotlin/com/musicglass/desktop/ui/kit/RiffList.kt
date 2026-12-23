@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.*
import kotlinx.coroutines.flow.first

/*
 * Owner, 20 November 2026: no scrollbars anywhere. Lists and pages scroll with the wheel, the touchpad and the keyboard;
 * nothing is drawn at their edge and no edge strip takes a press.
 */

private val RIFF_ROW_CACHE_WINDOW = LazyLayoutCacheWindow(ahead = RiffScrolling.rowCacheAhead, behind = RiffScrolling.rowCacheBehind)

/**
 * Lag audit (11 December 2026): a page's list builds nothing below the window until it is first scrolled; building
 * 400 dp of rows ahead on a page's first open added to the work of showing it. Once scrolled, it looks ahead as before.
 */
private class UntilScrolledCacheWindow : LazyLayoutCacheWindow {
    @Volatile var scrolled = false
    override fun androidx.compose.ui.unit.Density.calculateAheadWindow(viewport: Int): Int =
        if (scrolled) RiffScrolling.listCacheAhead.roundToPx() else 0
    override fun androidx.compose.ui.unit.Density.calculateBehindWindow(viewport: Int): Int =
        RiffScrolling.listCacheBehind.roundToPx()
}

@Composable internal fun rememberRiffLazyListState(
    initialFirstVisibleItemIndex: Int = 0,
    initialFirstVisibleItemScrollOffset: Int = 0,
): LazyListState {
    val window = androidx.compose.runtime.remember { UntilScrolledCacheWindow() }
    val state = rememberLazyListState(
        cacheWindow = window,
        initialFirstVisibleItemIndex = initialFirstVisibleItemIndex,
        initialFirstVisibleItemScrollOffset = initialFirstVisibleItemScrollOffset,
    )
    androidx.compose.runtime.LaunchedEffect(state) {
        androidx.compose.runtime.snapshotFlow { state.isScrollInProgress }.first { it }
        window.scrolled = true
    }
    return state
}

@Composable internal fun RiffLazyColumn(
    modifier:Modifier=Modifier,state:LazyListState=rememberRiffLazyListState(),contentPadding:PaddingValues=PaddingValues(RiffDesktop.zero),
    reverseLayout:Boolean=false,verticalArrangement:Arrangement.Vertical=Arrangement.Top,
    horizontalAlignment:Alignment.Horizontal=Alignment.Start,userScrollEnabled:Boolean=true,onUserScroll:(()->Unit)?=null,
    wrapHeight:Boolean=false,content:LazyListScope.()->Unit
) {
    // [wrapHeight]: the list is only as tall as its rows, up to the space it is given (the sidebar card, 21 November 2026).
    // Owner, 21 November 2026: a page's list ends at least the player bar's height above the window's bottom, so its last
    // rows can scroll clear of the bar. The lists inside it (and their pop-ups) get no clearance of their own.
    val clearance=LocalPageBottomClearance.current
    // Owner, 10 December 2026: on a page's first visit its rows are drawn one per frame (RevealStage.kt).
    val revealed=LocalRevealedRows.current.value
    val direction=androidx.compose.ui.platform.LocalLayoutDirection.current
    val padding=if(clearance>RiffDesktop.zero&&contentPadding.calculateBottomPadding()<clearance)PaddingValues(
        start=contentPadding.calculateStartPadding(direction),top=contentPadding.calculateTopPadding(),
        end=contentPadding.calculateEndPadding(direction),bottom=clearance) else contentPadding
    Box(modifier) {
        CompositionLocalProvider(LocalPageBottomClearance provides RiffDesktop.zero,LocalRevealedRows provides ALL_ROWS_REVEALED) {
        LazyColumn(
            (if(wrapHeight)Modifier.fillMaxWidth() else Modifier.fillMaxSize())
                .riffSmoothWheelScroll(
                    scrollable = state,
                    horizontal = false,
                    enabled = userScrollEnabled,
                    canScrollForward = { state.canScrollForward },
                    canScrollBackward = { state.canScrollBackward },
                    onUserScroll = onUserScroll,
                ),
            state,padding,reverseLayout,verticalArrangement,horizontalAlignment,userScrollEnabled=userScrollEnabled,content={RevealingListScope(this,revealed).content()})
        }
    }
}
@Composable internal fun RiffLazyRow(
    modifier:Modifier=Modifier,state:LazyListState=rememberLazyListState(cacheWindow = RIFF_ROW_CACHE_WINDOW),contentPadding:PaddingValues=PaddingValues(RiffDesktop.zero),
    reverseLayout:Boolean=false,horizontalArrangement:Arrangement.Horizontal=Arrangement.Start,
    verticalAlignment:Alignment.Vertical=Alignment.Top,userScrollEnabled:Boolean=true,scrollbar:Boolean=true,content:LazyListScope.()->Unit
) {
    Box(modifier) {
        LazyRow(
            Modifier.fillMaxSize().riffSmoothWheelScroll(
                scrollable = state,
                horizontal = true,
                enabled = userScrollEnabled,
                canScrollForward = { state.canScrollForward },
                canScrollBackward = { state.canScrollBackward },
            ),
            state,contentPadding,reverseLayout,horizontalArrangement,verticalAlignment,userScrollEnabled=userScrollEnabled,content=content)
    }
}

/** ScrollState surfaces: smooth wheel scrolling, with no scrollbar (owner, 20 November 2026). */
@Composable internal fun Modifier.riffVerticalScroll(state:ScrollState):Modifier=
    this.riffSmoothWheelScroll(
        scrollable = state,
        horizontal = false,
        canScrollForward = { state.value < state.maxValue },
        canScrollBackward = { state.value > 0 },
    ).verticalScroll(state)
@Composable internal fun Modifier.riffHorizontalScroll(state:ScrollState):Modifier=
    this.riffSmoothWheelScroll(
        scrollable = state,
        horizontal = true,
        canScrollForward = { state.value < state.maxValue },
        canScrollBackward = { state.value > 0 },
    ).horizontalScroll(state)
