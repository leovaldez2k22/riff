@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.musicglass.desktop
import androidx.compose.foundation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.PopupPositionProvider
import kotlin.math.roundToInt

/**
 * Places a tooltip centred above its control when there is room, and flips cleanly below it when the control sits
 * near the top edge of the window (e.g. TitleBar Back/Forward/Minimize/Maximize/Close) so the tooltip never covers
 * or blocks clicks on the control itself.
 */
internal fun tooltipPosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    popupContentSize: IntSize,
    gapPx: Int,
    edgePx: Int,
): IntOffset {
    val maxX = (windowSize.width - popupContentSize.width - edgePx).coerceAtLeast(edgePx)
    val x = (anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2).coerceIn(edgePx, maxX)
    val aboveY = anchorBounds.top - popupContentSize.height - gapPx
    val belowY = anchorBounds.bottom + gapPx
    val maxY = (windowSize.height - popupContentSize.height - edgePx).coerceAtLeast(edgePx)
    val y = when {
        aboveY >= edgePx -> aboveY
        belowY + popupContentSize.height <= windowSize.height - edgePx -> belowY
        else -> belowY.coerceIn(edgePx, maxY)
    }
    return IntOffset(x, y)
}

private class ClearAnchorTooltipPlacement(private val gapPx: Int, private val edgePx: Int) : TooltipPlacement {
    @Composable
    override fun positionProvider(cursorPosition: Offset): PopupPositionProvider = object : PopupPositionProvider {
        override fun calculatePosition(
            anchorBounds: IntRect,
            windowSize: IntSize,
            layoutDirection: LayoutDirection,
            popupContentSize: IntSize,
        ): IntOffset = tooltipPosition(anchorBounds, windowSize, popupContentSize, gapPx, edgePx)
    }
}

@Composable internal fun RiffTooltip(text:String,shortcut:String?=null,enabled:Boolean=true,content:@Composable ()->Unit) {
    if(!enabled){content();return}
    val id=when {
        text.startsWith("Previous",true)->"previous"
        text.startsWith("Next",true)->"next"
        text.startsWith("Repeat",true)->"repeat"
        text=="Queue"->"queue"
        text=="Lyrics"->"lyrics"
        text=="Shuffle"->"shuffle"
        text in listOf("Play","Pause","Play or pause")->"play"
        text in listOf("Save locally","Remove local save")->"save"
        text in listOf("Open Mini-Player","Restore Main Workspace")->"mini"
        else->null
    }
    val chord=shortcut?:ShortcutRegistry.all.firstOrNull{it.id==id||it.label.equals(text,true)}?.let(ShortcutRegistry::describe)
    val density = LocalDensity.current
    val gapPx = with(density) { RiffSpace.tight.toPx().roundToInt() }
    val edgePx = with(density) { RiffSpace.tight.toPx().roundToInt() }
    // Owner, 22 & 23 November 2026: sit centred above the control when clear, and flip below on top-edge TitleBar
    // buttons (Back, Forward, Minimize, Maximize, Close) so the tooltip never drops over and blocks clicks.
    TooltipArea(delayMillis=RiffDesktop.tooltipDelayMs,
        tooltipPlacement=ClearAnchorTooltipPlacement(gapPx, edgePx),tooltip={
        Box(Modifier.riffGlass(RiffGlassRole.Popup,androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)).padding(horizontal=RiffSpace.rowGap,vertical=RiffSpace.item)) {
            Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.rowGap),verticalAlignment=Alignment.CenterVertically){
                RiffText(text,style=RiffText.subtitle)
                chord?.let {key->Box(Modifier.background(RiffColors.white.copy(alpha=RiffOpacity.selectionWash),androidx.compose.foundation.shape.RoundedCornerShape(RiffDesktop.microInset)).padding(horizontal=RiffSpace.tight,vertical=RiffDesktop.hairline)){RiffText(key,style=RiffText.subtitle,color=RiffColors.muted)}}
            }
        }
    },content=content)
}
