@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch

/**
 * Recovery R3.9 (finding F5): a shelf is a heading with paging arrows over a horizontal row, not a touch carousel.
 * The arrows page by one screenful of tiles, animated or instant under reduced motion, are disabled at each end, and
 * disappear when the row fits. [state] and [height] have defaults so a test can read the row's index.
 */
@Composable internal fun RiffShelf(title:String, modifier:Modifier=Modifier, state:LazyListState=rememberLazyListState(),
    height:Dp=RiffDesktop.homeShelfHeight, large:Boolean=false, picture:(@Composable () -> Unit)?=null, overline:String?=null, more:(() -> Unit)?=null,
    trailing:@Composable RowScope.() -> Unit = {}, endPad:Dp=RiffDesktop.zero, labels:Boolean=true, titleStyle:androidx.compose.ui.text.TextStyle?=null, content:LazyListScope.() -> Unit) {
    val scope=rememberCoroutineScope()
    val reduced=LocalMotionPolicy.current.reduced
    Column(modifier,verticalArrangement=Arrangement.spacedBy(if(large)RiffHome.headerGap else RiffSpace.item)) {
        Row(Modifier.fillMaxWidth().padding(end=endPad),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffHome.eyebrowGap)) {
                picture?.let{Box{it()}}
                Column {
                    overline?.let{RiffText(it.uppercase(),style=RiffHome.eyebrowName,color=RiffColors.muted)}
                    RiffText(title,style=titleStyle?:if(large)RiffHome.shelfHeading else RiffText.sectionHeading.copy(fontSize=RiffHome.shelfTitle,
                        fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold))
                }
            }
            trailing()
            more?.let{RiffMorePill(title,it)}
            val page={state.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)}
            fun paged(next:Boolean) {
                scope.launch {
                    val target=(state.firstVisibleItemIndex+(if(next)page() else -page()))
                        .coerceIn(0,(state.layoutInfo.totalItemsCount-1).coerceAtLeast(0))
                    if(reduced)state.scrollToItem(target) else state.animateScrollToItem(target)
                }
            }
            if(state.canScrollBackward||state.canScrollForward){
                ShelfArrow(RiffIcons.ChevronLeft,"Previous page of $title",state.canScrollBackward){paged(false)}
                ShelfArrow(RiffIcons.ChevronRight,"Next page of $title",state.canScrollForward){paged(true)}
            }
        }
        // Owner, 21 November 2026 (Home markup, change 4): with [endPad] the row runs on to the window's edge and fades
        // out there while more tiles follow; the heading and arrows keep the page's margin.
        val fade=endPad>RiffDesktop.zero&&state.canScrollForward
        RiffLazyRow(Modifier.fillMaxWidth().height(height + if(!labels)RiffDesktop.zero else if(large||titleStyle!=null)RiffHome.tileLabelBlockLarge else RiffHome.tileLabelBlock)
            .then(if(fade)Modifier.railFade() else Modifier),state=state,contentPadding=PaddingValues(end=endPad),horizontalArrangement=Arrangement.spacedBy(if(large)RiffHome.tileGap else RiffSpace.block),
            scrollbar=false,content=content)
    }
}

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

/** Owner's Home picture (19 November): a soft filled "More" pill beside a shelf's arrows. */
@Composable internal fun RiffMorePill(title:String,onClick:() -> Unit) {
    val shape=androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.pill)
    Box(Modifier.height(RiffHome.arrow).riffGlass(RiffGlassRole.Pill,shape,tint=RiffColors.white.copy(alpha=RiffHome.softFill))
        .riffClickable(focusShape=shape,role=androidx.compose.ui.semantics.Role.Button,label="More $title",onClick=onClick)
        .semantics{contentDescription="More $title"}
        .padding(horizontal=RiffHome.morePad),contentAlignment=Alignment.Center) {
        RiffText("More",style=RiffText.subtitle.copy(fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold),color=RiffColors.white)
    }
}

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

/** The rail's last [RiffHome.railFade] fades to nothing, so tiles that run on past the window's edge melt away. */
@Composable private fun Modifier.railFade():Modifier {
    // Drop the D3D12 offscreen FBO whenever the parent kept page is hidden so inactive tabs hold zero shelf FBOs.
    if (LocalPageHidden.current) return this
    return graphicsLayer{compositingStrategy=CompositingStrategy.Offscreen}.drawWithContent{
        drawContent()
        val width=RiffHome.railFade.toPx().coerceAtMost(size.width)
        drawRect(Brush.horizontalGradient(listOf(Color.Black,Color.Transparent),startX=size.width-width,endX=size.width),
            topLeft=Offset(size.width-width,0f),size=Size(width,size.height),blendMode=BlendMode.DstIn)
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
