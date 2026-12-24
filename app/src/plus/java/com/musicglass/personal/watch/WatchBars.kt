package com.musicglass.personal.watch

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import com.musicglass.personal.FullScreenAudioControls
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.MotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.string

/** The bars over a list: on the way down they leave with it, on the way up they come back at once, over it. */
internal class TopBars(private val list: LazyListState) : NestedScrollConnection {
    var high = 0f; var motion: MotionPolicy? = null; private var gone by mutableFloatStateOf(0f)
    /** How many pixels of them are out of sight; at the top of the list never more than it has moved, or a hole would show. */
    val away: Float get() = if (list.firstVisibleItemIndex == 0) minOf(gone, list.firstVisibleItemScrollOffset.toFloat()) else gone
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { gone = (gone - consumed.y).coerceIn(0f, high); return Offset.Zero }
    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity { val to = if (gone > high / 2) high else 0f; val with = motion
        if (with == null || with.reduced) gone = to else if (gone != to) animate(gone, to, animationSpec = GlassMotion.timed(GlassMotion.selectionMs, with)) { at, _ -> gone = at }
        return Velocity.Zero }
}

/** A page with [bars] of the height [high] over its [list], on black up to the top of the screen. [stays]: they do not go with it. */
@Composable internal fun UnderBars(list: LazyListState, padding: PaddingValues, high: Dp = WatchLook.bar, stays: Boolean = false, bars: @Composable ColumnScope.() -> Unit, content: @Composable (PaddingValues) -> Unit) {
    val state = remember(list) { TopBars(list) }; val tall = with(LocalDensity.current) { high.toPx() }; val motion = LocalMotionPolicy.current; SideEffect { state.high = tall; state.motion = motion }
    WatchGround { Box(Modifier.fillMaxSize().then(if (stays) Modifier else Modifier.nestedScroll(state))) {
        content(PaddingValues(top = padding.calculateTopPadding() + high, bottom = padding.calculateBottomPadding()))
        Column(Modifier.fillMaxWidth().graphicsLayer { translationY = if (stays) 0f else -state.away }.background(WatchLook.ground).statusBarsPadding(), content = bars)
        // Nothing of the page passes behind the clock.
        Box(Modifier.fillMaxWidth().background(WatchLook.ground).height(padding.calculateTopPadding()))
    } }
}

/** The bar of Home and Subscriptions: Riff's own name, and on the right where to play, the way to Listen and the search. */
@Composable internal fun WatchMainBar(model: WatchModel, nav: WatchNav, tag: String, onListen: () -> Unit) = Row(Modifier.fillMaxWidth().height(WatchLook.bar).padding(start = WatchLook.edge, end = WatchLook.badgePadV), verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }.testTag(tag), Arrangement.spacedBy(WatchLook.headingTop), Alignment.CenterVertically) {
        Icon(rememberVectorPainter(WatchSigns.Riff), null, tint = WatchLook.accent, modifier = Modifier.size(WatchLook.markWide, WatchLook.menuIcon).clipToBounds()); Text(string(R.string.watch_name), color = White, style = WatchLook.mark, maxLines = 1) }
    WatchCast(model); WatchToListen("watch_listen", onListen); WatchRound(WatchSigns.Seek, string(R.string.search), "watch_bar_search") { nav.choose(WatchRoot.Search) }
}
/** Where the sound and the picture go. */
@Composable internal fun WatchCast(model: WatchModel) = Box(Modifier.size(WatchLook.touch), contentAlignment = Alignment.Center) { FullScreenAudioControls(model.notice, { model.playback.state.playing }, brief = true, sign = WatchSigns.Cast, ground = Modifier) }
/** A page below a bar with the way back and its name, which stays while the page scrolls. */
@Composable internal fun UnderTop(title: String, tag: String, nav: WatchNav, padding: PaddingValues, page: String, actions: @Composable () -> Unit = {}, content: LazyListScope.() -> Unit) { val list = rememberLazyListState()
    UnderBars(list, padding, stays = true, bars = { WatchTop(title, tag, nav::back, actions) }) { under -> LazyColumn(Modifier.fillMaxSize().testTag(page), list, under, content = content) } }
