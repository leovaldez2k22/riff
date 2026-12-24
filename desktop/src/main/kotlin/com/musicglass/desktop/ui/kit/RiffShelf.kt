@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch

/**
 * Owner's bug round, 10 December 2026 (PC4): a plain scrolled row (a Podcasts category) ran off the window's edge with no
 * way to reach its last tiles. These are the shelf's own arrows for such a row: they page by the row's visible width,
 * are disabled at each end and disappear when the row fits.
 */
@Composable internal fun ScrollRowArrows(state:androidx.compose.foundation.ScrollState,title:String) {
    val scope=rememberCoroutineScope()
    val reduced=LocalMotionPolicy.current.reduced
    if(!(state.canScrollBackward||state.canScrollForward))return
    fun paged(next:Boolean) {
        scope.launch {
            val step=state.viewportSize.coerceAtLeast(1)
            val target=(state.value+(if(next)step else -step)).coerceIn(0,state.maxValue)
            if(reduced)state.scrollTo(target) else state.animateScrollTo(target)
        }
    }
    Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        ShelfArrow(RiffIcons.ChevronLeft,"Previous page of $title",state.canScrollBackward){paged(false)}
        ShelfArrow(RiffIcons.ChevronRight,"Next page of $title",state.canScrollForward){paged(true)}
    }
}

/** [ScrollRowArrows] for a lazy row: pages by the row's visible width (lag audit, 11 December 2026). */
@Composable internal fun ScrollRowArrows(state:androidx.compose.foundation.lazy.LazyListState,title:String) {
    val scope=rememberCoroutineScope()
    val reduced=LocalMotionPolicy.current.reduced
    if(!(state.canScrollBackward||state.canScrollForward))return
    fun paged(next:Boolean) {
        scope.launch {
            val step=state.layoutInfo.viewportSize.width.coerceAtLeast(1).toFloat()*(if(next)1f else -1f)
            if(reduced)state.scrollBy(step) else state.animateScrollBy(step)
        }
    }
    Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        ShelfArrow(RiffIcons.ChevronLeft,"Previous page of $title",state.canScrollBackward){paged(false)}
        ShelfArrow(RiffIcons.ChevronRight,"Next page of $title",state.canScrollForward){paged(true)}
    }
}

/** The shelf's round arrow on its own, for a cover flow that steps one item at a time (owner's bug round, PC3). */
@Composable internal fun RiffPageArrow(next:Boolean,label:String,enabled:Boolean=true,onClick:() -> Unit) =
    ShelfArrow(if(next)RiffIcons.ChevronRight else RiffIcons.ChevronLeft,label,enabled,onClick)

/** Owner's markups (21 November 2026): a liquid-glass pill with an icon - Change folder, Save CSV, Manage account. */
@Composable internal fun RiffSoftPill(label:String,icon:androidx.compose.ui.graphics.vector.ImageVector?,modifier:Modifier=Modifier,onClick:() -> Unit) {
    val shape=androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.pill)
    Row(modifier.height(RiffHome.arrow).riffGlass(RiffGlassRole.Pill,shape,tint=RiffColors.white.copy(alpha=RiffHome.softFill))
        .riffClickable(focusShape=shape,role=androidx.compose.ui.semantics.Role.Button,label=label,onClick=onClick)
        .semantics{contentDescription=label}.padding(horizontal=RiffHome.morePad),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
        icon?.let{RiffIcon(it,tint=RiffColors.white,modifier=Modifier.size(RiffLibrary.playGlyph))}
        RiffText(label,style=RiffText.subtitle.copy(fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold),color=RiffColors.white)
    }
}

/** A round liquid-glass page arrow, dimmed at the shelf's end, as in the owner's Home picture. */
@Composable private fun ShelfArrow(icon:androidx.compose.ui.graphics.vector.ImageVector,label:String,enabled:Boolean,onClick:() -> Unit) {
    RiffTooltip(label) {
        Box(Modifier.size(RiffHome.arrow).riffGlass(RiffGlassRole.Pill,CircleShape,tint=RiffColors.white.copy(alpha=if(enabled)RiffHome.softFill else RiffHome.softFillOff))
            .riffClickable(focusShape=CircleShape,enabled=enabled,role=androidx.compose.ui.semantics.Role.Button,label=label,onClick=onClick)
            .semantics{if(!enabled)disabled()},contentAlignment=Alignment.Center) {
            RiffIcon(icon,label,tint=if(enabled)RiffColors.white else RiffColors.muted.copy(alpha=RiffOpacity.quiet))
        }
    }
}

/**
 * Problem 16: a shelf shows as many whole cards as fit. The rest are one press away: the heading's two arrows turn to the
 * next cards and back, and are left out when everything fits.
 */
@androidx.compose.runtime.Stable
internal class ShelfPages {
    var first by mutableIntStateOf(0)
        private set
    var across by mutableIntStateOf(0)
        private set
    fun fits(count: Int, total: Int) { across = count; first = first.coerceIn(0, (total - count).coerceAtLeast(0)) }
    fun turn(next: Boolean, total: Int) { first = (if (next) first + across else first - across).coerceIn(0, (total - across).coerceAtLeast(0)) }
}

@Composable
internal fun ShelfPageArrows(pages: ShelfPages, total: Int, title: String) {
    if (pages.across == 0 || total <= pages.across) return
    @Composable fun arrow(next: Boolean, on: Boolean) = Box(
        Modifier.size(RiffHome.arrow).clip(CircleShape).background(RiffColors.white.copy(alpha = if (on) RiffHome.softFill else RiffHome.softFillOff))
            .riffClickable(focusShape = CircleShape, enabled = on, role = androidx.compose.ui.semantics.Role.Button,
                label = if (next) "More of $title" else "Back in $title") { pages.turn(next, total) }
            .semantics { if (!on) disabled() }.testTag(if (next) "shelf_next:$title" else "shelf_back:$title"),
        contentAlignment = Alignment.Center,
    ) { RiffIcon(if (next) RiffIcons.ChevronRight else RiffIcons.ChevronLeft, tint = if (on) RiffColors.white else RiffColors.muted.copy(alpha = RiffOpacity.quiet)) }
    Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        arrow(false, pages.first > 0)
        arrow(true, pages.first + pages.across < total)
    }
}

/** The [count] of [items] the shelf stands at; a turned page fades over the one before it. */
@Composable
internal fun <T> ShelfPageOf(pages: ShelfPages, items: List<T>, count: Int, content: @Composable (List<T>) -> Unit) {
    androidx.compose.runtime.SideEffect { pages.fits(count, items.size) }
    val motion = LocalMotionPolicy.current
    if (motion.reduced || items.size <= count) content(items.drop(pages.first.coerceAtMost((items.size - count).coerceAtLeast(0))).take(count))
    else androidx.compose.animation.Crossfade(pages.first, animationSpec = GlassMotion.timed(GlassMotion.selectionMs, motion), label = "shelf page") { first ->
        content(items.drop(first).take(count))
    }
}

/**
 * Lag audit (11 December 2026): the width of the list a page's shelves sit in, measured once by the page, so each shelf
 * need not open a subcomposition (BoxWithConstraints) of its own to learn it. Unspecified outside such a page.
 */
internal val LocalStageWidth = androidx.compose.runtime.compositionLocalOf { androidx.compose.ui.unit.Dp.Unspecified }

/** A shelf's box with the width it is laid out at: the page's measured width when known, else its own constraints. */
@androidx.compose.runtime.Composable
internal fun ShelfWidthBox(
    modifier: androidx.compose.ui.Modifier,
    content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.BoxScope.(maxWidth: androidx.compose.ui.unit.Dp) -> Unit,
) {
    val known = LocalStageWidth.current
    if (known != androidx.compose.ui.unit.Dp.Unspecified) androidx.compose.foundation.layout.Box(modifier) { content(known) }
    else androidx.compose.foundation.layout.BoxWithConstraints(modifier) { content(maxWidth) }
}
