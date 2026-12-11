@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import java.awt.Rectangle

internal data class TitleBarState(
    val mini: Boolean,
    val maximized: Boolean,
)

internal enum class CaptionAction { RestoreMain, Minimize, Maximize, Close, Back, Forward, Refresh, Home }

/**
 * Redesign v2 (G2): transparent 32 dp top strip holding only Minimize, Maximize/Restore and Close (46 dp each = 138 dp
 * total) at the top right, plus Restore main in mini mode, and Refresh at the top left (owner, 11 December 2026). The empty area drags the window via [WindowsChrome] and
 * [dragArea]. Back/Forward live inside pages; Alt+Left, Alt+Right, mouse back/forward and F5 remain active.
 */
@Composable
internal fun TitleBar(
    state: TitleBarState,
    onCaption: (CaptionAction) -> Unit,
    onCaptionBounds: (Rectangle) -> Unit = {},
    onMaximizeBounds: (Rectangle) -> Unit = {},
    onControlsBounds: (Rectangle) -> Unit = {},
    dragArea: @Composable (Modifier, @Composable () -> Unit) -> Unit = { modifier, body -> Box(modifier) { body() } },
) {
    Row(
        Modifier.fillMaxWidth().height(RiffDesktop.captionRowHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Owner, 11 December 2026: a Refresh button at the window's top-left corner (F5 does the same).
        if (!state.mini) CaptionButton("Refresh", RiffIcons.Refresh) { onCaption(CaptionAction.Refresh) }
        dragArea(
            Modifier.weight(1f).fillMaxHeight().onGloballyPositioned { at ->
                val bounds = at.boundsInWindow()
                val left = bounds.left.toInt()
                val right = kotlin.math.ceil(bounds.right).toInt()
                val bottom = kotlin.math.ceil(bounds.bottom).toInt()
                onCaptionBounds(Rectangle(left, 0, (right - left).coerceAtLeast(0), bottom.coerceAtLeast(0)))
            },
        ) { Box(Modifier.fillMaxSize()) }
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
            if (!state.mini) CaptionButton(
                label = if (state.maximized) "Restore" else "Maximize",
                icon = if (state.maximized) RiffIcons.Restore else RiffIcons.Maximize,
                modifier = Modifier.onGloballyPositioned { at ->
                    val bounds = at.boundsInWindow()
                    val left = bounds.left.toInt()
                    val right = kotlin.math.ceil(bounds.right).toInt()
                    val bottom = kotlin.math.ceil(bounds.bottom).toInt()
                    onMaximizeBounds(Rectangle(left, 0, (right - left).coerceAtLeast(0), bottom.coerceAtLeast(0)))
                },
            ) { onCaption(CaptionAction.Maximize) }
            CaptionButton("Close", RiffIcons.Close, close = true) { onCaption(CaptionAction.Close) }
        }
    }
}

/** Account picture button placed in page title rows; opens Settings (whose account row opens Account). */
@Composable
internal fun AccountButton(
    account: AccountState,
    accountName: String?,
    accountColor: Color,
    avatarKey: String?,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp = RiffRedesignShell.avatarSize,
) {
    val picture = rememberArtworkBitmap(avatarKey, 96)
    val label = accountName ?: if (account == AccountState.SignedOut) "Sign in" else accountSummary(account)
    AccountPicture(
        account,
        label,
        accountColor,
        picture,
        Modifier.size(size).clip(CircleShape)
            .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Account and settings", onClick = onClick),
    )
}

/** The account's round picture, or its initial on the warm avatar gradient when there is none. Shared by page title rows. */
@Composable
internal fun AccountPicture(
    account: AccountState,
    label: String,
    color: Color,
    picture: androidx.compose.ui.graphics.ImageBitmap?,
    modifier: Modifier,
) {
    val bgModifier = if (account == AccountState.SignedOut) {
        Modifier.background(color)
    } else {
        Modifier.background(
            androidx.compose.ui.graphics.Brush.linearGradient(
                listOf(RiffRedesignColors.avatarStart, RiffRedesignColors.avatarEnd),
            ),
        )
    }
    Box(modifier.clip(CircleShape).then(bgModifier), contentAlignment = Alignment.Center) {
        if (account == AccountState.SignedOut) RiffIcon(RiffIcons.Account, tint = RiffColors.white)
        else if (picture != null) Image(picture, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else RiffText(label.take(1).uppercase(), style = RiffRedesignShell.avatarStyle, color = RiffColors.white, tracked = false)
    }
}

@Composable
private fun CaptionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    close: Boolean = false,
    onClick: () -> Unit,
) {
    var hovered by remember { mutableStateOf(false) }
    RiffTooltip(label) {
        Box(
            modifier.width(RiffDesktop.captionWidth).fillMaxHeight()
                .onPointerEvent(PointerEventType.Enter) { hovered = true }
                .onPointerEvent(PointerEventType.Exit) { hovered = false }
                .drawBehind { if (hovered && close) drawRect(RiffColors.captionClose) }
                .riffClickable(label = label, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { RiffIcon(icon) }
    }
}

/** Kept for legacy search width calculation tests until Track 3/T12.1 removes unused helpers. */
internal fun titleSearchWidth(region: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp =
    (region * RiffTopBar.searchShare).coerceIn(RiffTopBar.searchMin, RiffTopBar.searchMax).coerceAtMost(region)
