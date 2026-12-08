package com.musicglass.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp

internal enum class RoundPillVariant { Default, White, Pink }

/**
 * Redesign v2 §10 `RoundPillButton` (`shell.css .playall`, `.pillbtn`):
 * 40 dp high, 20 dp corners, optional 22 dp icon + 15 / 600 label.
 * Variants: Default (black 20% + 1 px white 8% rim), White (solid white, dark ink), Pink (accent fill, white text).
 */
@Composable
internal fun RoundPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    variant: RoundPillVariant = RoundPillVariant.Default,
    contentColorOverride: Color? = null,
    enabled: Boolean = true,
) {
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(RiffRedesignShell.pillButtonCorner)
    val fill = when (variant) {
        RoundPillVariant.Default -> RiffPageColour.button
        RoundPillVariant.White -> RiffColors.white
        RoundPillVariant.Pink -> accent
    }
    val fg = contentColorOverride ?: when (variant) {
        RoundPillVariant.Default -> RiffColors.white
        RoundPillVariant.White -> RiffColors.ink
        RoundPillVariant.Pink -> RiffColors.white
    }
    val startPad = if (icon != null) RiffRedesignShell.pillButtonStartPad else RiffRedesignShell.pillButtonPlainPad
    val endPad = if (icon != null) RiffRedesignShell.pillButtonEndPad else RiffRedesignShell.pillButtonPlainPad
    Row(
        modifier = modifier
            .height(RiffRedesignShell.pillButtonHeight)
            .then(
                if (variant == RoundPillVariant.Default) {
                    Modifier
                        .riffGlass(RiffGlassRole.Pill, shape, tint = fill)
                        .border(
                            RiffRedesignShell.hairline,
                            RiffColors.white.copy(alpha = RiffRedesignShell.pillRimAlpha),
                            shape,
                        )
                } else {
                    Modifier.clip(shape).background(fill)
                },
            )
            .riffClickable(focusShape = shape, role = Role.Button, label = label, enabled = enabled, onClick = onClick)
            .padding(start = startPad, end = endPad)
            .testTag("redesign_round_pill_button"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.pillButtonGap),
    ) {
        if (icon != null) {
            RiffIcon(
                icon = icon,
                tint = fg,
                modifier = Modifier.size(RiffRedesignShell.pillButtonIcon),
            )
        }
        RiffText(
            text = label,
            style = RiffRedesignShell.pillLabelStyle,
            color = fg,
            tracked = false,
        )
    }
}

/**
 * Redesign v2 §10 `RoundIconButton` (`06-album.html .circ` / `.round`):
 * 48 dp (default) or 56 dp (collection) round icon button with black 20% (or translucent white) fill.
 */
@Composable
internal fun RoundIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = RiffRedesignShell.roundIconSize,
    iconSize: Dp = RiffRedesignShell.roundIconGlyph,
    translucentFill: Boolean = false,
    tint: Color = RiffColors.white,
    enabled: Boolean = true,
) {
    val shape = CircleShape
    val fill = if (translucentFill) {
        RiffColors.white.copy(alpha = RiffRedesignShell.collectionRoundFillAlpha)
    } else {
        RiffPageColour.button
    }
    Box(
        modifier = modifier
            .size(size)
            .riffGlass(RiffGlassRole.Control, shape, tint = fill)
            .border(
                RiffRedesignShell.hairline,
                RiffColors.white.copy(alpha = RiffRedesignShell.pillRimAlpha),
                shape,
            )
            .riffClickable(focusShape = shape, role = Role.Button, label = label, enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label }
            .testTag("redesign_round_icon_button"),
        contentAlignment = Alignment.Center,
    ) {
        RiffIcon(icon = icon, tint = tint, modifier = Modifier.size(iconSize))
    }
}

internal data class KindPillOption(
    val id: String,
    val label: String,
    val count: Int? = null,
    val icon: ImageVector? = null,
)

/**
 * Redesign v2 §10 `KindPills` (`05-library.html .pills`, `13-downloads.html .pill`):
 * Row of filter pills with optional tabular counts; selected pill is solid white with ink text.
 */
@Composable
internal fun KindPills(
    options: List<KindPillOption>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val height = if (compact) RiffRedesignShell.compactPillHeight else RiffRedesignShell.kindPillHeight
    val corner = if (compact) RiffRedesignShell.compactPillCorner else RiffRedesignShell.kindPillCorner
    val gap = if (compact) RiffRedesignShell.compactPillGap else RiffRedesignShell.kindPillGap
    val padX = if (compact) RiffRedesignShell.compactPillPadX else RiffRedesignShell.kindPillPadX
    val shape = RoundedCornerShape(corner)
    Row(
        modifier = modifier.testTag("redesign_kind_pills"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        for (option in options) {
            val active = option.id == selectedId
            val fill = if (active) RiffColors.white else RiffPageColour.button
            val fg = if (active) RiffColors.ink else RiffColors.white
            val countColor = if (active) {
                RiffColors.ink.copy(alpha = RiffRedesignShell.kindPillSelectedCountAlpha)
            } else {
                RiffColors.muted
            }
            Row(
                Modifier
                    .height(height)
                    .then(
                        if (!active) {
                            Modifier
                                .riffGlass(RiffGlassRole.Chip, shape, tint = fill)
                                .border(
                                    RiffRedesignShell.hairline,
                                    RiffColors.white.copy(alpha = RiffRedesignShell.pillRimAlpha),
                                    shape,
                                )
                        } else {
                            Modifier.clip(shape).background(fill)
                        },
                    )
                    .riffClickable(focusShape = shape, role = Role.Tab, label = option.label) { onSelect(option.id) }
                    .semantics { selected = active }
                    .padding(horizontal = padX),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.kindPillCountGap),
            ) {
                if (option.icon != null) {
                    RiffIcon(
                        icon = option.icon,
                        tint = fg,
                        modifier = Modifier.size(RiffRedesignShell.sortChipIcon),
                    )
                }
                RiffText(
                    text = option.label,
                    style = if (compact) RiffRedesignShell.sortLabelStyle else RiffRedesignShell.pillLabelStyle,
                    color = fg,
                    tracked = false,
                )
                if (option.count != null) {
                    RiffText(
                        text = option.count.toString(),
                        style = RiffRedesignShell.pillCountStyle,
                        color = countColor,
                        tracked = false,
                    )
                }
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(RiffRedesignShell.kindPillGap))
            trailing()
        }
    }
}

/**
 * Redesign v2 §10 `SortChip` (`06-album.html / 07-playlist.html .sort`):
 * 36 dp high, 10 dp corners, white 14% fill, 16 dp Sort icon and 13 / 600 label.
 */
@Composable
internal fun SortChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onAnchorBounds: ((Rect) -> Unit)? = null,
) {
    val shape = RoundedCornerShape(RiffRedesignShell.sortChipCorner)
    Row(
        modifier = modifier
            .height(RiffRedesignShell.sortChipHeight)
            .riffGlass(RiffGlassRole.Chip, shape, tint = RiffColors.white.copy(alpha = RiffRedesignShell.sortChipFillAlpha))
            .then(
                if (onAnchorBounds != null) {
                    Modifier.onGloballyPositioned { onAnchorBounds(it.boundsInWindow()) }
                } else Modifier,
            )
            .riffClickable(focusShape = shape, role = Role.Button, label = "Sort: $label", onClick = onClick)
            .padding(start = RiffRedesignShell.sortChipStartPad, end = RiffRedesignShell.sortChipEndPad)
            .testTag("redesign_sort_chip"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.sortChipGap),
    ) {
        RiffIcon(
            icon = RiffIcons.Sort,
            tint = RiffColors.white,
            modifier = Modifier.size(RiffRedesignShell.sortChipIcon),
        )
        RiffText(
            text = label,
            style = RiffRedesignShell.sortLabelStyle,
            color = RiffColors.white,
            tracked = false,
        )
    }
}

internal sealed interface PopOutMenuEntry {
    data class Action(
        val label: String,
        val icon: ImageVector? = null,
        val value: String? = null,
        val subtitle: String? = null,
        val selected: Boolean = false,
        val destructive: Boolean = false,
        val hasSubmenu: Boolean = false,
        val enabled: Boolean = true,
        val onClick: () -> Unit = {},
    ) : PopOutMenuEntry

    data object Divider : PopOutMenuEntry
}

/**
 * Redesign v2 §10 `PopOutMenu` (`06-album.html / 07-playlist.html / 10-player.html .menu`):
 * Grey pop-out glass built on [RiffGlassPopup], 28 dp corners, 300 dp wide, 48 dp rows, 20 dp icons.
 */
@Composable
internal fun PopOutMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    anchor: Rect?,
    entries: List<PopOutMenuEntry>,
    paneTitle: String,
    placement: PopupPlacement = PopupPlacement.Below,
    width: Dp = RiffRedesignShell.popOutWidth,
    parent: String? = null,
) {
    RiffGlassPopup(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        anchor = anchor,
        placement = placement,
        width = width,
        paneTitle = paneTitle,
        parent = parent,
    ) {
        PopOutMenuRows(entries = entries, onActionDone = onDismissRequest)
    }
}

/** Inline visual panel of [PopOutMenu] (used by the kit sheet and anchored menus rendered inside a page). */
@Composable
internal fun PopOutMenuPanel(
    entries: List<PopOutMenuEntry>,
    modifier: Modifier = Modifier,
    width: Dp = RiffRedesignShell.popOutWidth,
    onDismiss: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(RiffRedesignShell.popOutCorner)
    Column(
        modifier = modifier
            .width(width)
            .riffGlass(
                RiffGlassRole.Popup,
                shape,
                tint = RiffRedesignColors.popupGlass.copy(alpha = RiffRedesignShell.popOutTintAlpha),
                readPage = true,
            )
            .border(
                RiffRedesignShell.hairline,
                RiffColors.white.copy(alpha = RiffRedesignShell.popOutBorderAlpha),
                shape,
            )
            .padding(vertical = RiffRedesignShell.popOutVerticalPad)
            .testTag("redesign_pop_out_menu"),
    ) {
        PopOutMenuRows(entries = entries, onActionDone = onDismiss)
    }
}

@Composable
private fun PopOutMenuRows(
    entries: List<PopOutMenuEntry>,
    onActionDone: (() -> Unit)?,
) {
    val accent = LocalAccent.current
    for (entry in entries) {
        when (entry) {
            PopOutMenuEntry.Divider -> Box(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = RiffRedesignShell.dividerHorizontalPad,
                        vertical = RiffRedesignShell.popOutDividerMargin,
                    )
                    .height(RiffRedesignShell.hairline)
                    .background(RiffColors.white.copy(alpha = RiffRedesignShell.popOutDividerAlpha)),
            )

            is PopOutMenuEntry.Action -> {
                val wash = remember { MutableInteractionSource() }
                val hoverAlpha by rememberHoverWash(wash)
                val labelColor = when {
                    !entry.enabled -> RiffColors.muted.copy(alpha = RiffRedesignShell.popOutDisabledAlpha)
                    entry.destructive -> RiffRedesignColors.danger
                    entry.selected -> accent
                    else -> RiffColors.white
                }
                val iconTint = when {
                    !entry.enabled -> RiffColors.muted.copy(alpha = RiffRedesignShell.popOutDisabledAlpha)
                    entry.destructive -> RiffRedesignColors.danger
                    entry.selected -> accent
                    else -> RiffColors.white.copy(alpha = RiffRedesignShell.popOutIconAlpha)
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = RiffRedesignShell.popOutRowHeight)
                        .hoverWash({ hoverAlpha }, RoundedCornerShape(RiffRedesignShell.sortChipCorner))
                        .hoverable(wash)
                        .clickable(
                            enabled = entry.enabled,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                        ) {
                            entry.onClick()
                            if (!entry.hasSubmenu) onActionDone?.invoke()
                        }
                        .padding(horizontal = RiffRedesignShell.popOutRowPadX, vertical = RiffRedesignShell.popOutDividerMargin),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.popOutRowGap),
                ) {
                    if (entry.icon != null) {
                        RiffIcon(
                            icon = entry.icon,
                            tint = iconTint,
                            modifier = Modifier.size(RiffRedesignShell.popOutIcon),
                        )
                    }
                    Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                        RiffText(
                            text = entry.label,
                            style = RiffRedesignShell.menuItemStyle,
                            color = labelColor,
                            tracked = false,
                        )
                        if (entry.subtitle != null) {
                            RiffText(
                                text = entry.subtitle,
                                style = RiffRedesignShell.menuSubStyle,
                                color = RiffColors.muted.copy(alpha = RiffRedesignShell.popOutDisabledAlpha),
                                tracked = false,
                            )
                        }
                    }
                    if (entry.value != null) {
                        RiffText(
                            text = entry.value,
                            style = RiffRedesignShell.rowSubStyle,
                            color = RiffColors.muted,
                            tracked = false,
                        )
                    }
                    if (entry.selected) {
                        RiffIcon(
                            icon = RiffIcons.Check,
                            tint = accent,
                            modifier = Modifier.size(RiffRedesignShell.popOutIcon),
                        )
                    } else if (entry.hasSubmenu) {
                        RiffIcon(
                            icon = RiffIcons.ChevronRight,
                            tint = RiffColors.muted,
                            modifier = Modifier.size(RiffRedesignShell.popOutIcon),
                        )
                    }
                }
            }
        }
    }
}

internal data class SortMenuOption(
    val id: String,
    val label: String,
    val enabled: Boolean = true,
    val disabledReason: String? = null,
)

/**
 * Redesign v2 §10 `SortMenu` (`07-playlist.html` sort state):
 * Pop-out sort selector with the active option ticked in pink and unavailable options greyed with reason.
 */
@Composable
internal fun SortMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    anchor: Rect?,
    options: List<SortMenuOption>,
    selectedId: String,
    onSelect: (String) -> Unit,
    paneTitle: String = "Sort order",
) {
    PopOutMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        anchor = anchor,
        paneTitle = paneTitle,
        entries = options.map { option ->
            PopOutMenuEntry.Action(
                label = option.label,
                subtitle = if (!option.enabled) option.disabledReason else null,
                selected = option.id == selectedId,
                enabled = option.enabled,
                onClick = { onSelect(option.id) },
            )
        },
    )
}

/**
 * Redesign v2 §10 `GlassCard` (`13-downloads.html .arr`, `19-wifi-sync.html`, `16-video.html`):
 * 28 dp rounded panel with white 6% fill and 1 px white 10% rim.
 */
@Composable
internal fun GlassCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = RiffRedesignShell.glassCardPad,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(RiffRedesignShell.glassCardCorner)
    Column(
        modifier = modifier
            .riffGlass(
                RiffGlassRole.Card,
                shape,
                tint = RiffColors.white.copy(alpha = RiffRedesignShell.glassCardFillAlpha),
            )
            .border(
                RiffRedesignShell.hairline,
                RiffColors.white.copy(alpha = RiffRedesignShell.glassCardRimAlpha),
                shape,
            )
            .padding(contentPadding)
            .testTag("redesign_glass_card"),
        content = content,
    )
}

/**
 * Redesign v2 §10 `FrostedDialog` (`15-history.html .dialog`, `19-wifi-sync.html` pairing):
 * Built on [RiffGlassPopup] with veil; 520 dp wide, 32 dp corners, 30 dp padding, 44 dp action pills.
 */
@Composable
internal fun FrostedDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = "Cancel",
    destructive: Boolean = false,
    extraContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    RiffGlassPopup(
        expanded = true,
        onDismissRequest = onDismiss,
        anchor = null,
        veil = true,
        width = RiffRedesignShell.dialogWidth,
        paneTitle = title,
    ) {
        FrostedDialogBody(
            title = title,
            body = body,
            confirmLabel = confirmLabel,
            onConfirm = onConfirm,
            onDismiss = onDismiss,
            dismissLabel = dismissLabel,
            destructive = destructive,
            extraContent = extraContent,
        )
    }
}

/** Inline visual panel of [FrostedDialog] for kit renders and modal sheets. */
@Composable
internal fun FrostedDialogPanel(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissLabel: String = "Cancel",
    destructive: Boolean = false,
    extraContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(RiffRedesignShell.dialogCorner)
    Column(
        modifier = modifier
            .width(RiffRedesignShell.dialogWidth)
            .riffGlass(
                RiffGlassRole.Popup,
                shape,
                tint = RiffRedesignColors.popupGlass.copy(alpha = RiffRedesignShell.dialogFillAlpha),
                readPage = true,
            )
            .border(
                RiffRedesignShell.hairline,
                RiffColors.white.copy(alpha = RiffRedesignShell.popOutRimAlpha),
                shape,
            )
            .testTag("redesign_frosted_dialog"),
    ) {
        FrostedDialogBody(
            title = title,
            body = body,
            confirmLabel = confirmLabel,
            onConfirm = onConfirm,
            onDismiss = onDismiss,
            dismissLabel = dismissLabel,
            destructive = destructive,
            extraContent = extraContent,
        )
    }
}

@Composable
private fun FrostedDialogBody(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String,
    destructive: Boolean,
    extraContent: (@Composable ColumnScope.() -> Unit)?,
) {
    val accent = LocalAccent.current
    val buttonShape = RoundedCornerShape(RiffRedesignShell.dialogButtonCorner)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(
                start = RiffRedesignShell.dialogPad,
                end = RiffRedesignShell.dialogPad,
                top = RiffRedesignShell.dialogPad,
                bottom = RiffRedesignShell.dialogBottomPad,
            ),
        verticalArrangement = Arrangement.spacedBy(RiffRedesignShell.dialogContentGap),
    ) {
        RiffText(
            text = title,
            style = RiffRedesignShell.dialogTitleStyle,
            color = RiffColors.white,
            tracked = false,
            maxLines = 2,
        )
        RiffText(
            text = body,
            style = RiffRedesignShell.dialogBodyStyle,
            color = RiffColors.muted,
            tracked = false,
            maxLines = 6,
        )
        extraContent?.invoke(this)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.dialogActionsGap, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .height(RiffRedesignShell.dialogButtonHeight)
                    .riffGlass(RiffGlassRole.Pill, buttonShape, tint = RiffRedesignColors.emptySlot)
                    .riffClickable(focusShape = buttonShape, role = Role.Button, label = dismissLabel, onClick = onDismiss)
                    .padding(horizontal = RiffRedesignShell.dialogButtonPadX),
                contentAlignment = Alignment.Center,
            ) {
                RiffText(
                    text = dismissLabel,
                    style = RiffRedesignShell.pillLabelStyle,
                    color = RiffColors.white,
                    tracked = false,
                )
            }
            Box(
                Modifier
                    .height(RiffRedesignShell.dialogButtonHeight)
                    .clip(buttonShape)
                    .background(if (destructive) RiffRedesignColors.danger else accent)
                    .riffClickable(focusShape = buttonShape, role = Role.Button, label = confirmLabel, onClick = onConfirm)
                    .padding(horizontal = RiffRedesignShell.dialogButtonPadX),
                contentAlignment = Alignment.Center,
            ) {
                RiffText(
                    text = confirmLabel,
                    style = RiffRedesignShell.pillLabelStyle,
                    color = RiffColors.white,
                    tracked = false,
                )
            }
        }
    }
}

/**
 * Redesign v2 §10 `UndoToast` (`13-downloads.html` undo state):
 * Built directly on [RiffNotice] from `UndoNotices.kt`.
 */
@Composable
internal fun UndoToast(
    message: String?,
    undoLabel: String? = "Undo",
    onUndo: (() -> Unit)? = null,
    onDismiss: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    RiffNotice(
        message = message,
        undoLabel = undoLabel,
        onUndo = onUndo,
        onDismiss = onDismiss,
        modifier = modifier.testTag("redesign_undo_toast"),
    )
}

/**
 * Redesign v2 §10 `SwitchTile` (`09-settings.html .tile`):
 * Settings tile with 22 dp corners, 40 dp circular badge, title + help text, and [RiffLiquidSwitch].
 */
@Composable
internal fun SwitchTile(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    help: String? = null,
    icon: ImageVector? = null,
    badgeColor: Color = LocalAccent.current,
    highlightWhenOn: Boolean = false,
) {
    SettingsTileFrame(
        modifier = modifier.testTag("redesign_switch_tile"),
        lit = highlightWhenOn && checked,
        litColor = badgeColor,
        onClick = { onCheckedChange(!checked) },
        role = Role.Switch,
        label = title,
    ) {
        if (icon != null) SettingsTileBadge(icon, badgeColor)
        Column(
            Modifier.weight(RiffRedesignShell.fullFraction),
            verticalArrangement = Arrangement.spacedBy(RiffRedesignShell.settingsTileTextGap),
        ) {
            RiffText(
                text = title,
                style = RiffRedesignShell.settingsTileTitleStyle,
                color = RiffColors.white,
                tracked = false,
            )
            if (help != null) {
                RiffText(
                    text = help,
                    style = RiffRedesignShell.settingsTileHelpStyle,
                    color = RiffColors.muted,
                    tracked = false,
                    maxLines = 3,
                )
            }
        }
        RiffLiquidSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/**
 * Redesign v2 §10 `LinkTile` (`09-settings.html .tile`):
 * Settings navigation/action tile with optional badge, title, help text, current value, and trailing chevron.
 */
@Composable
internal fun LinkTile(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    help: String? = null,
    value: String? = null,
    icon: ImageVector? = null,
    badgeColor: Color = LocalAccent.current,
    lit: Boolean = false,
) {
    SettingsTileFrame(
        modifier = modifier.testTag("redesign_link_tile"),
        lit = lit,
        litColor = badgeColor,
        onClick = onClick,
        role = Role.Button,
        label = title,
    ) {
        if (icon != null) SettingsTileBadge(icon, badgeColor)
        Column(
            Modifier.weight(RiffRedesignShell.fullFraction),
            verticalArrangement = Arrangement.spacedBy(RiffRedesignShell.settingsTileTextGap),
        ) {
            RiffText(
                text = title,
                style = RiffRedesignShell.settingsTileTitleStyle,
                color = RiffColors.white,
                tracked = false,
            )
            if (help != null) {
                RiffText(
                    text = help,
                    style = RiffRedesignShell.settingsTileHelpStyle,
                    color = RiffColors.muted,
                    tracked = false,
                    maxLines = 3,
                )
            }
        }
        if (value != null) {
            RiffText(
                text = value,
                style = RiffRedesignShell.settingsValueStyle,
                color = RiffColors.white,
                tracked = false,
            )
        }
        RiffIcon(
            icon = RiffIcons.ChevronRight,
            tint = RiffColors.muted,
            modifier = Modifier.size(RiffRedesignShell.settingsChevronSize),
        )
    }
}

/**
 * Redesign v2 §10 `SliderTile` (`09-settings.html .tile`):
 * Settings slider tile with badge, title, tabular bold value, help text, and [LiquidSliderFace].
 */
@Composable
internal fun SliderTile(
    title: String,
    valueLabel: String,
    fraction: Float,
    onFractionChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    help: String? = null,
    icon: ImageVector? = null,
    badgeColor: Color = LocalAccent.current,
) {
    val shape = RoundedCornerShape(RiffRedesignShell.settingsTileCorner)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = RiffRedesignShell.settingsTileMinHeight)
            .riffGlass(
                RiffGlassRole.Card,
                shape,
                tint = RiffColors.white.copy(alpha = RiffRedesignShell.settingsTileFillAlpha),
            )
            .border(
                RiffRedesignShell.hairline,
                RiffColors.white.copy(alpha = RiffRedesignShell.settingsTileRimAlpha),
                shape,
            )
            .padding(RiffRedesignShell.settingsTilePad)
            .testTag("redesign_slider_tile"),
        verticalArrangement = Arrangement.spacedBy(RiffRedesignShell.songRowGap),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.settingsTileGap),
        ) {
            if (icon != null) SettingsTileBadge(icon, badgeColor)
            Column(
                Modifier.weight(RiffRedesignShell.fullFraction),
                verticalArrangement = Arrangement.spacedBy(RiffRedesignShell.settingsTileTextGap),
            ) {
                RiffText(
                    text = title,
                    style = RiffRedesignShell.settingsTileTitleStyle,
                    color = RiffColors.white,
                    tracked = false,
                )
                if (help != null) {
                    RiffText(
                        text = help,
                        style = RiffRedesignShell.settingsTileHelpStyle,
                        color = RiffColors.muted,
                        tracked = false,
                        maxLines = 2,
                    )
                }
            }
            RiffText(
                text = valueLabel,
                style = RiffRedesignShell.settingsValueStyle,
                color = LocalAccent.current,
                tracked = false,
            )
        }
        RiffSlider(
            label = title,
            value = fraction,
            range = RiffRedesignShell.unitRange,
            onChange = onFractionChange,
            modifier = Modifier.fillMaxWidth(),
            valueText = { valueLabel },
            showHeader = false,
        )
    }
}

@Composable
private fun SettingsTileFrame(
    modifier: Modifier,
    lit: Boolean,
    litColor: Color,
    onClick: () -> Unit,
    role: Role,
    label: String,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val motion = LocalMotionPolicy.current
    val shape = RoundedCornerShape(RiffRedesignShell.settingsTileCorner)
    val rimColor by animateColorAsState(
        targetValue = if (lit) {
            litColor.copy(alpha = RiffRedesignShell.settingsTileLitRimAlpha)
        } else {
            RiffColors.white.copy(alpha = RiffRedesignShell.settingsTileRimAlpha)
        },
        animationSpec = GlassMotion.timed(GlassMotion.selectionMs, motion),
        label = "settings tile rim",
    )
    val bgModifier = if (lit) {
        Modifier.background(
            Brush.verticalGradient(
                listOf(
                    litColor.copy(alpha = RiffRedesignShell.settingsTileLitTopAlpha),
                    litColor.copy(alpha = RiffRedesignShell.settingsTileLitBottomAlpha),
                ),
            ),
        )
    } else {
        Modifier
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = RiffRedesignShell.settingsTileMinHeight)
            .riffGlass(
                RiffGlassRole.Card,
                shape,
                tint = RiffColors.white.copy(alpha = RiffRedesignShell.settingsTileFillAlpha),
            )
            .then(bgModifier)
            .border(RiffRedesignShell.hairline, rimColor, shape)
            .riffClickable(focusShape = shape, role = role, label = label, onClick = onClick)
            .padding(RiffRedesignShell.settingsTilePad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.settingsTileGap),
        content = content,
    )
}

@Composable
private fun SettingsTileBadge(icon: ImageVector, color: Color) {
    Box(
        Modifier
            .size(RiffRedesignShell.settingsBadgeSize)
            .clip(CircleShape)
            .background(color.copy(alpha = RiffRedesignShell.settingsBadgeFillAlpha)),
        contentAlignment = Alignment.Center,
    ) {
        RiffIcon(
            icon = icon,
            tint = color,
            modifier = Modifier.size(RiffRedesignShell.settingsBadgeIcon),
        )
    }
}
