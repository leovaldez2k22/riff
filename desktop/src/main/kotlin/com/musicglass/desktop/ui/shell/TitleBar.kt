@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import java.awt.Rectangle

internal data class TitleBarState(val mini: Boolean, val maximized: Boolean, val canGoBack: Boolean = false,
    val canGoForward: Boolean = false)
internal enum class CaptionAction { RestoreMain, Minimize, Maximize, Close, Back, Forward }

/**
 * Recovery R4.5 (the vision's title bar): the Riff mark, Back and Forward, an empty drag area and the window buttons,
 * with **no glass, no border, no breadcrumb and no search box**. It sits over the page's black gradient; the darkness
 * behind it is drawn by the workspace, not here. Back and Forward dim at 38 % when there is nowhere to go, over
 * `pressMs` (M15). Search has moved: Ctrl+K still reaches the Search page.
 */
@Composable internal fun TitleBar(
    state: TitleBarState, onCaption: (CaptionAction) -> Unit,
    onCaptionBounds: (Rectangle) -> Unit = {}, onMaximizeBounds: (Rectangle) -> Unit = {},
    dragArea: @Composable (Modifier, @Composable () -> Unit) -> Unit = { modifier, body -> Box(modifier){ body() } }
) {
    Row(Modifier.fillMaxWidth().height(RiffDesktop.titleBarHeight), verticalAlignment = Alignment.CenterVertically) {
        if (!state.mini) {
            // The mark, then history: both outside the drag area, so a click never starts a drag (R3.10).
            RiffIcon(RiffIcons.Logo, tint = RiffColors.white,
                modifier = Modifier.padding(start = RiffSpace.screenEdge, end = RiffSpace.item).size(RiffDesktop.rowInset))
            HistoryButton(RiffIcons.Back, "Back", "Alt+Left", state.canGoBack) { onCaption(CaptionAction.Back) }
            HistoryButton(RiffIcons.Forward, "Forward", "Alt+Right", state.canGoForward) { onCaption(CaptionAction.Forward) }
        }
        dragArea(Modifier.weight(1f).fillMaxHeight().onGloballyPositioned { at ->
            val bounds = at.boundsInWindow()
            onCaptionBounds(Rectangle(bounds.left.toInt(), bounds.top.toInt(), bounds.width.toInt(), bounds.height.toInt()))
        }) { Box(Modifier.fillMaxSize()) }
        if (!state.mini) Row(Modifier.padding(horizontal = RiffSpace.item),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffDesktop.compactGap)) {
            RiffIcon(RiffIcons.Logo, tint = RiffColors.white, modifier = Modifier.size(RiffSidebar.rowIcon))
            RiffText("Riff", style = RiffText.sectionHeading, color = RiffColors.white)
        }
        if (state.mini) CaptionButton("Restore main", RiffIcons.Restore) { onCaption(CaptionAction.RestoreMain) }
        CaptionButton("Minimize", RiffIcons.Minimize) { onCaption(CaptionAction.Minimize) }
        if (!state.mini) CaptionButton(if (state.maximized) "Restore" else "Maximize",
            if (state.maximized) RiffIcons.Restore else RiffIcons.Maximize,
            Modifier.onGloballyPositioned { at ->
                val bounds = at.boundsInWindow()
                onMaximizeBounds(Rectangle(bounds.left.toInt(), bounds.top.toInt(), bounds.width.toInt(), bounds.height.toInt()))
            }) { onCaption(CaptionAction.Maximize) }
        CaptionButton("Close", RiffIcons.Close, close = true) { onCaption(CaptionAction.Close) }
    }
}

/** Back or Forward: dimmed to 38 % when it cannot go anywhere, back to full when it can (M15). */
@Composable private fun HistoryButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String,
    shortcut: String, enabled: Boolean, onClick: () -> Unit) {
    val motion = LocalMotionPolicy.current
    val alpha by animateFloatAsState(if (enabled) RiffOpacity.opaque else RiffOpacity.disabledIcon,
        GlassMotion.timed(GlassMotion.pressMs, motion), label = "history $label")
    RiffTooltip(label, shortcut) {
        Box(Modifier.graphicsLayer { this.alpha = alpha }) {
            RiffIconButton(icon, label, shortcut = shortcut, enabled = enabled, onClick = onClick)
        }
    }
}

@Composable private fun CaptionButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier, close: Boolean = false, onClick: () -> Unit) {
    var hovered by remember { mutableStateOf(false) }
    RiffTooltip(label) {
        Box(modifier.width(RiffDesktop.captionWidth).fillMaxHeight()
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .drawBehind { if (hovered) drawRect(if (close) RiffColors.captionClose else Color.White.copy(alpha = RiffDesktop.hoverIcon)) }
            .riffClickable(label = label, onClick = onClick), contentAlignment = Alignment.Center) { RiffIcon(icon) }
    }
}
