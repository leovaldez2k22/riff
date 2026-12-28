package com.musicglass.personal

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay

/*
 * How things come, change and go on Listen's pages, in one place: rows, states, buttons and notices. All of it moves
 * in the drawing or by GlassMotion's own times, and none of it moves under reduced motion.
 */

/** A row that comes in, takes its new place and leaves with the rest of the list. A row scrolled into view is simply there. */
@Composable internal fun LazyItemScope.lively(): Modifier {
    val motion = LocalMotionPolicy.current
    return if (motion.reduced) Modifier else Modifier.animateItem(GlassMotion.timed(GlassMotion.selectionMs, motion),
        GlassMotion.settle(motion), GlassMotion.exit(GlassMotion.pressMs, motion))
}
/** The same for a part of a list that takes no modifier of its own. */
@Composable internal fun LazyItemScope.Lively(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().then(lively()), content = content)

/** An icon that has become another one (play and pause, a star filled in) springs to its size instead of only being swapped. */
internal fun Modifier.popsWith(key: Any?): Modifier = composed {
    val motion = LocalMotionPolicy.current
    val seen = remember { booleanArrayOf(false) }
    // Small from the first frame it is drawn in, so the new icon is never seen whole, then small, then whole.
    val size = remember(key) { Animatable(if (seen[0] && !motion.reduced) POP_FROM else 1f) }
    LaunchedEffect(size) { if (size.value != 1f) size.animateTo(1f, GlassMotion.pop(motion)) }
    SideEffect { seen[0] = true }
    graphicsLayer { scaleX = size.value; scaleY = size.value }
}
private const val POP_FROM = .62f

/** False while a page is first put together, true from then on: what it opens with is simply there, what follows [arrives]. */
@Composable internal fun rememberOpened(): () -> Boolean {
    val opened = remember { booleanArrayOf(false) }
    SideEffect { opened[0] = true }
    return remember { { opened[0] } }
}
/** What takes the place of something else (songs after a wait, an empty page) comes up into it rather than in one frame. */
internal fun Modifier.arrives(moving: Boolean = true): Modifier = composed {
    val motion = LocalMotionPolicy.current
    val shown = remember { Animatable(if (moving && !motion.reduced) 0f else 1f) }
    LaunchedEffect(shown) { if (shown.value != 1f) shown.animateTo(1f, GlassMotion.timed(GlassMotion.selectionMs, motion)) }
    graphicsLayer { alpha = shown.value; translationY = (1f - shown.value) * RiffSpace.rowGap.toPx() }
}

/** Opens a place in a column for what is shown now, and closes it again. */
@Composable internal fun unfolds(): EnterTransition { val motion = LocalMotionPolicy.current
    return if (motion.reduced) EnterTransition.None else expandVertically(GlassMotion.settle(motion)) + fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) }
@Composable internal fun folds(): ExitTransition { val motion = LocalMotionPolicy.current
    return if (motion.reduced) ExitTransition.None else shrinkVertically(GlassMotion.exit(GlassMotion.selectionMs, motion)) + fadeOut(GlassMotion.exit(GlassMotion.pressMs, motion)) }
/** A small thing in a row (a tick, a clear button): it springs in and is quickly gone. */
@Composable internal fun popsIn(): EnterTransition { val motion = LocalMotionPolicy.current
    return if (motion.reduced) EnterTransition.None else scaleIn(GlassMotion.pop(motion), POP_FROM) + fadeIn(GlassMotion.timed(GlassMotion.pressMs, motion)) }
@Composable internal fun popsOut(): ExitTransition { val motion = LocalMotionPolicy.current
    return if (motion.reduced) ExitTransition.None else scaleOut(GlassMotion.exit(GlassMotion.pressMs, motion), POP_FROM) + fadeOut(GlassMotion.exit(GlassMotion.pressMs, motion)) }

/** [what] in a place that opens for it and closes after it; on its way out it still says what it said. */
@Composable internal fun <T : Any> Unfolding(what: T?, modifier: Modifier = Modifier, content: @Composable ColumnScope.(T) -> Unit) {
    val last = remember { arrayOfNulls<Any>(1) }
    if (what != null) last[0] = what
    AnimatedVisibility(what != null, modifier, unfolds(), folds()) {
        @Suppress("UNCHECKED_CAST") val shown = what ?: last[0] as T?
        Column { if (shown != null) content(shown) }
    }
}

/** 0 to 1 as something is chosen, read where it is drawn. */
@Composable internal fun rememberChosen(chosen: Boolean): State<Float> =
    animateFloatAsState(if (chosen) 1f else 0f, GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "chosen")

/** How far something has got, which comes in jumps, as a bar that glides from one to the next. */
@Composable internal fun rememberSteady(part: Float): State<Float> =
    animateFloatAsState(part.coerceIn(0f, 1f), GlassMotion.settle(LocalMotionPolicy.current), label = "progress")

/** How long a cover that had to be fetched takes to come in. One that is in memory is simply there. */
@Composable internal fun coverFadeMs(): Int = LocalMotionPolicy.current.let { if (it.reduced) 0 else (GlassMotion.selectionMs * it.scale).toInt() }

/**
 * The notices at the top of the screen. Material's own host blinks them in and out; these come down from the edge, and
 * the next one takes the place of the one before it. How long each stays is as Material has it.
 */
@Composable internal fun NoticeHost(state: SnackbarHostState, modifier: Modifier = Modifier, notice: @Composable (SnackbarData) -> Unit) {
    val now = state.currentSnackbarData; val access = LocalAccessibilityManager.current; val motion = LocalMotionPolicy.current
    LaunchedEffect(now) {
        if (now == null) return@LaunchedEffect
        val ms = when (now.visuals.duration) { SnackbarDuration.Indefinite -> Long.MAX_VALUE; SnackbarDuration.Long -> NOTICE_LONG_MS; SnackbarDuration.Short -> NOTICE_SHORT_MS }
        delay(access?.calculateRecommendedTimeoutMillis(ms, containsIcons = true, containsText = true, containsControls = now.visuals.actionLabel != null) ?: ms)
        now.dismiss()
    }
    AnimatedContent(now, modifier, transitionSpec = {
        if (motion.reduced) EnterTransition.None togetherWith ExitTransition.None else
            (slideInVertically(GlassMotion.settle(motion)) { -it } + fadeIn(GlassMotion.timed(GlassMotion.pressMs, motion))) togetherWith
                (slideOutVertically(GlassMotion.exit(GlassMotion.selectionMs, motion)) { -it } + fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))) using SizeTransform(clip = false)
    }, label = "notice") { data ->
        if (data != null) Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite; dismiss { data.dismiss(); true } }) { notice(data) }
    }
}
private const val NOTICE_LONG_MS = 10_000L
private const val NOTICE_SHORT_MS = 4_000L
