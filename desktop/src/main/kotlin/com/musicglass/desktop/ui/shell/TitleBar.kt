@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import java.awt.Rectangle

internal data class TitleBarState(val mini: Boolean, val maximized: Boolean, val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    /** Owner, 19 November 2026: with the full player open, the bar keeps only the window's own buttons. */
    val playerOpen: Boolean = false,
    /**
     * Owner, 20 November: on album, playlist and artist pages only the back and forward arrows and the window's buttons
     * stay; the mark, search, account picture and Refresh (F5 still works) go, and the page runs under them.
     */
    val pageUnder: Boolean = false)
internal enum class CaptionAction { RestoreMain, Minimize, Maximize, Close, Back, Forward, Refresh, Home }

/**
 * Recovery R4.5 (the vision's title bar), two rows since the owner's list of 20 November 2026: Back, Forward, Refresh and
 * the window buttons on top; the Riff mark, the search field and the account picture below. Previously: the Riff mark,
 * Back and Forward, an empty drag area and the window buttons,
 * with no glass, no border and no breadcrumb. Owner, 19 November 2026: the search field is back in the bar, centred
 * between two drag areas. It sits over the page's black gradient; the darkness
 * behind it is drawn by the workspace, not here. Back and Forward dim at 38 % when there is nowhere to go, over
 * `pressMs` (M15). Ctrl+K focuses the bar's search field.
 */
@Composable internal fun TitleBar(
    state: TitleBarState, onCaption: (CaptionAction) -> Unit,
    onCaptionBounds: (Rectangle) -> Unit = {}, onMaximizeBounds: (Rectangle) -> Unit = {},
    onControlsBounds: (Rectangle) -> Unit = {},
    dragArea: @Composable (Modifier, @Composable () -> Unit) -> Unit = { modifier, body -> Box(modifier){ body() } },
    account: AccountState = AccountState.SignedOut, accountName: String? = null,
    accountColor: Color = LocalAccent.current, avatarKey: String? = null, onAccount: () -> Unit = {},
    /** Owner, 19 November 2026: the search field sits in the top bar. It is kept out of the native caption rectangle,
     * so a click in it never starts a window drag. */
    search: (@Composable (Modifier) -> Unit)? = null,
) {
    val full = !state.mini && !state.playerOpen
    val captionArea: @Composable (Modifier) -> Unit = { modifier ->
        dragArea(modifier.fillMaxHeight().onGloballyPositioned { at ->
            val bounds = at.boundsInWindow()
            val left = bounds.left.toInt()
            val right = kotlin.math.ceil(bounds.right).toInt()
            val bottom = kotlin.math.ceil(bounds.bottom).toInt()
            onCaptionBounds(Rectangle(left, 0, (right - left).coerceAtLeast(0), bottom.coerceAtLeast(0)))
        }) { Box(Modifier.fillMaxSize()) }
    }
    Column(Modifier.fillMaxWidth()) {
        // Owner, 20 November 2026: row one is history and Refresh on the left, the window's buttons on the right.
        Row(Modifier.fillMaxWidth().height(RiffDesktop.captionRowHeight), verticalAlignment = Alignment.CenterVertically) {
            if (full) Row(Modifier.padding(start = RiffTopBar.historyStart, top = RiffDesktop.captionResizeInset),
                verticalAlignment = Alignment.CenterVertically) {
                HistoryButton(RiffIcons.Back, "Back", "Alt+Left", state.canGoBack) { onCaption(CaptionAction.Back) }
                HistoryButton(RiffIcons.Forward, "Forward", "Alt+Right", state.canGoForward) { onCaption(CaptionAction.Forward) }
                if (!state.pageUnder) RiffIconButton(RiffIcons.Refresh, "Refresh", shortcut = "F5") { onCaption(CaptionAction.Refresh) }
            }
            captionArea(Modifier.weight(1f))
            Row(
                Modifier.fillMaxHeight().onGloballyPositioned { at ->
                    val bounds = at.boundsInWindow()
                    val left = bounds.left.toInt()
                    val right = kotlin.math.ceil(bounds.right).toInt() + 1
                    val bottom = kotlin.math.ceil(bounds.bottom).toInt()
                    // Extend to y = 0 and right + 1 so top-right resize borders never steal hover/clicks above the 3 buttons.
                    onControlsBounds(Rectangle(left, 0, (right - left).coerceAtLeast(0), bottom.coerceAtLeast(0)))
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.mini) CaptionButton("Restore main", RiffIcons.Restore) { onCaption(CaptionAction.RestoreMain) }
                CaptionButton("Minimize", RiffIcons.Minimize) { onCaption(CaptionAction.Minimize) }
                if (!state.mini) CaptionButton(if (state.maximized) "Restore" else "Maximize",
                    if (state.maximized) RiffIcons.Restore else RiffIcons.Maximize,
                    Modifier.onGloballyPositioned { at ->
                        val bounds = at.boundsInWindow()
                        val left = bounds.left.toInt()
                        val right = kotlin.math.ceil(bounds.right).toInt()
                        val bottom = kotlin.math.ceil(bounds.bottom).toInt()
                        onMaximizeBounds(Rectangle(left, 0, (right - left).coerceAtLeast(0), bottom.coerceAtLeast(0)))
                    }) { onCaption(CaptionAction.Maximize) }
                CaptionButton("Close", RiffIcons.Close, close = true) { onCaption(CaptionAction.Close) }
            }
        }
        // Row two: the mark, the search field centred between two drag areas, and the account picture.
        if (full && !state.pageUnder) Row(Modifier.fillMaxWidth().height(RiffDesktop.brandRowHeight), verticalAlignment = Alignment.CenterVertically) {
            // The launcher ribbon's original rose is brand colour, independent of the control accent.
            // Owner, 21 November 2026: the mark and the name take you Home.
            Row(Modifier.padding(start = RiffTopBar.brandStart, end = RiffTopBar.nameToHistory)
                .riffClickable(role = Role.Button, label = "Home", hover = HoverKind.None) { onCaption(CaptionAction.Home) }
                .semantics { contentDescription = "Riff, go to Home" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffTopBar.markToName)) {
                RiffIcon(RiffIcons.LogoMark, tint = RiffColors.brandRose, modifier = Modifier.size(RiffTopBar.brandMark))
                RiffText("Riff", style = RiffText.sectionHeading.copy(fontSize = RiffDesktop.brandName), color = RiffColors.brandRose)
            }
            if (search != null) {
                // Audit S9: the field's width is worked out first, so the two drag areas split what is left evenly and
                // the field stays centred however wide the window is.
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                    val width = titleSearchWidth(maxWidth)
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        dragArea(Modifier.weight(1f).fillMaxHeight()) { Box(Modifier.fillMaxSize()) }
                        search(Modifier.width(width))
                        dragArea(Modifier.weight(1f).fillMaxHeight()) { Box(Modifier.fillMaxSize()) }
                    }
                }
            } else dragArea(Modifier.weight(1f).fillMaxHeight()) { Box(Modifier.fillMaxSize()) }
            Box(Modifier.padding(horizontal = RiffTopBar.accountEnd)) {
                AccountButton(account, accountName, accountColor, avatarKey, onAccount)
            }
        }
    }
}

/** The top-right account picture: pressing it opens Settings, whose account row opens the Account page. */
@Composable private fun AccountButton(account: AccountState, accountName: String?, accountColor: Color,
    avatarKey: String?, onClick: () -> Unit) {
    val picture = rememberArtworkBitmap(avatarKey, 64)
    val label = accountName ?: if (account == AccountState.SignedOut) "Sign in" else accountSummary(account)
    AccountPicture(account, label, accountColor, picture, Modifier.size(RiffSidebar.accountPicture).clip(CircleShape)
        .riffClickable(focusShape=CircleShape,role = androidx.compose.ui.semantics.Role.Button, label = "Account and settings", onClick = onClick))
}

/** The account's round picture, or its initial on [color] when there is none. Shared by the top bar and Home. */
@Composable internal fun AccountPicture(account: AccountState, label: String, color: Color,
    picture: androidx.compose.ui.graphics.ImageBitmap?, modifier: Modifier) {
    Box(modifier.clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
        if (account == AccountState.SignedOut) RiffIcon(RiffIcons.Account, tint = RiffColors.white)
        else if (picture != null) Image(picture, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else RiffText(label.take(1).uppercase(), style = RiffText.subtitle, color = RiffColors.white)
    }
}

/** Back or Forward: dimmed to 38 % when it cannot go anywhere, back to full when it can (M15). */
@Composable private fun HistoryButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String,
    shortcut: String, enabled: Boolean, onClick: () -> Unit) {
    val motion = LocalMotionPolicy.current
    val alpha by animateFloatAsState(if (enabled) RiffOpacity.opaque else RiffOpacity.disabledIcon,
        GlassMotion.timed(GlassMotion.pressMs, motion), label = "history $label")
    // Audit T4: this layer alone dims a disabled arrow; the button keeps its normal tint, so the fade is 38 %, not 15 %.
    Box(Modifier.graphicsLayer { this.alpha = alpha }) {
        RiffIconButton(icon, label, shortcut = shortcut, enabled = enabled, fadeDisabled = false, onClick = onClick)
    }
}

@Composable private fun CaptionButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier, close: Boolean = false, onClick: () -> Unit) {
    var hovered by remember { mutableStateOf(false) }
    RiffTooltip(label) {
        Box(modifier.width(RiffDesktop.captionWidth).fillMaxHeight()
            .onPointerEvent(PointerEventType.Enter) { hovered = true }
            .onPointerEvent(PointerEventType.Exit) { hovered = false }
            .drawBehind { if (hovered && close) drawRect(RiffColors.captionClose) }
            .riffClickable(label = label, onClick = onClick), contentAlignment = Alignment.Center) { RiffIcon(icon) }
    }
}

/** Audit S9: the search field's width in the region between the history arrows and the account picture. */
internal fun titleSearchWidth(region: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp =
    (region * RiffTopBar.searchShare).coerceIn(RiffTopBar.searchMin, RiffTopBar.searchMax).coerceAtMost(region)
