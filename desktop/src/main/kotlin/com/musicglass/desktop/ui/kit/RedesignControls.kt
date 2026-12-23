package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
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
                        .clip(RoundedCornerShape(RiffRedesignShell.sortChipCorner))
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
