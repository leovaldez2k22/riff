package com.musicglass.personal.watch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalMotionPolicy

/**
 * What takes the place of something else comes in out of the black: from the side when [at] says which of several beside each
 * other it is, otherwise from a little below. What stands above [from] stays as it is. The first one is just there.
 */
@Composable internal fun Modifier.comesIn(key: Any?, at: Int? = null, from: () -> Float = { 0f }): Modifier { val motion = LocalMotionPolicy.current; val come = remember { Animatable(1f) }; val was = remember { Came(key, at) }
    if (was.key != key) { was.way = if (at == null || was.at == null || at == was.at) 0 else if (at > was.at!!) 1 else -1; was.key = key; was.at = at; was.turn++ }; val turn = was.turn
    LaunchedEffect(turn) { if (turn > 0 && !motion.reduced) { come.snapTo(0f); come.animateTo(1f, GlassMotion.timed(GlassMotion.screenMs, motion)) } }
    return drawWithContent { val much = come.value; if (much >= 1f) { drawContent(); return@drawWithContent }; val top = from().coerceIn(0f, size.height); val left = 1f - much; val way = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) -was.way else was.way
        if (top > 0f) clipRect(bottom = top) { this@drawWithContent.drawContent() }
        clipRect(top = top) { translate(way * size.width * SIDE * left, if (way == 0) WatchLook.under.toPx() * left else 0f) { this@drawWithContent.drawContent() }; drawRect(WatchLook.ground, Offset(0f, top), Size(size.width, size.height - top), alpha = left) } } }
private class Came(var key: Any?, var at: Int?) { var way = 0; var turn = 0 }
private const val SIDE = .14f
/** The lower edge of the item [key] of a list, below which its content changes; 0 while it is not to be seen. */
internal fun LazyListState.under(key: Any): Float = layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.let { (it.offset + it.size).toFloat() } ?: 0f

/** A colour that goes over into the next one, as a choice moves on. */
@Composable internal fun shade(to: Color): Color { val now by animateColorAsState(to, GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "watch shade"); return now }

/** A small thing that is there or not: it grows out of its middle, and goes back into it. */
@Composable internal fun Pops(shown: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) { val motion = LocalMotionPolicy.current
    AnimatedVisibility(shown, modifier, enter = fadeIn(GlassMotion.timed(GlassMotion.pressMs, motion)) + scaleIn(GlassMotion.settle(motion), .4f), exit = fadeOut(GlassMotion.exit(GlassMotion.pressMs, motion)) + scaleOut(GlassMotion.exit(GlassMotion.pressMs, motion), .4f)) { content() } }
