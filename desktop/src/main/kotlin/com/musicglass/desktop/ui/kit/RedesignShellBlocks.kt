package com.musicglass.desktop

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp

/**
 * Redesign v2 §10 `PageTitleRow` (`shell.css .top`, `.title`, `.avatar`):
 * 64 dp high at y = 34 dp; title (44 / 700 / −1.2) with [pageTitleFocus], optional trailing controls,
 * and 48 dp round account picture opening Settings.
 */
@Composable
internal fun PageTitleRow(
    title: String,
    modifier: Modifier = Modifier,
    account: AccountState = AccountState.SignedOut,
    accountName: String? = null,
    avatarKey: String? = null,
    showAccount: Boolean = true,
    onAccount: () -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = RiffRedesignShell.topRowMarginTop)
            .height(RiffRedesignShell.topRowHeight)
            .testTag("redesign_page_title_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.songRowGap),
    ) {
        RiffText(
            text = title,
            style = RiffRedesignShell.pageTitleStyle,
            color = RiffColors.white,
            tracked = false,
            isPageTitle = true,
            modifier = Modifier.weight(RiffRedesignShell.fullFraction).pageTitleFocus(),
        )
        trailing()
        if (showAccount) {
            Box(
                Modifier
                    .size(RiffRedesignShell.avatarSize)
                    .clip(CircleShape)
                    .border(
                        RiffRedesignShell.hairline,
                        RiffColors.white.copy(alpha = RiffRedesignShell.avatarRimAlpha),
                        CircleShape,
                    )
                    .testTag("redesign_page_avatar"),
            ) {
                AccountButton(
                    account = account,
                    accountName = accountName,
                    accountColor = LocalAccent.current,
                    avatarKey = avatarKey,
                    onClick = onAccount,
                    size = RiffRedesignShell.avatarSize,
                )
            }
        }
    }
}

/**
 * Redesign v2 §6 / §10 `BackButton` (`13-downloads.html .back`):
 * 48 dp round glass back button positioned at (38, 34), 24 dp icon. Pass [icon] = [RiffIcons.ArrowDown]
 * and [label] = "Close" for Full player and Video player.
 */
@Composable
internal fun BackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = RiffIcons.Back,
    label: String = "Back",
    positioned: Boolean = true,
) {
    val placed = if (positioned) {
        modifier.offset(x = RiffRedesignShell.backLeft, y = RiffRedesignShell.backTop)
    } else {
        modifier
    }
    val shape = CircleShape
    Box(
        placed
            .size(RiffRedesignShell.backSize)
            .riffGlass(RiffGlassRole.Control, shape, tint = RiffPageColour.button)
            .border(
                RiffRedesignShell.hairline,
                RiffColors.white.copy(alpha = RiffRedesignShell.glassRimAlpha),
                shape,
            )
            .riffClickable(focusShape = shape, role = Role.Button, label = label, onClick = onClick)
            .semantics { contentDescription = label }
            .testTag("redesign_back_button"),
        contentAlignment = Alignment.Center,
    ) {
        RiffIcon(
            icon = icon,
            tint = RiffColors.white,
            modifier = Modifier.size(RiffRedesignShell.backIcon),
        )
    }
}

/**
 * Redesign v2 §10 `ShelfHeading` (`shell.css .head`):
 * 48 dp tall row with 8 dp bottom spacing, bold 24 px heading (−0.6 tracking), and either
 * a muted "See all" action (15 / 600) or custom trailing controls (e.g. "Play all" pill).
 */
@Composable
internal fun ShelfHeading(
    title: String,
    modifier: Modifier = Modifier,
    seeAllLabel: String? = null,
    onSeeAll: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    pages: ShelfPages? = null,
    total: Int = 0,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = RiffRedesignShell.shelfHeadBottom)
            .height(RiffRedesignShell.shelfHeadHeight)
            .testTag("redesign_shelf_heading"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        RiffText(
            text = title,
            style = RiffRedesignShell.shelfHeadingStyle,
            color = RiffColors.white,
            tracked = false,
            isHeading = true,
            modifier = Modifier.weight(RiffRedesignShell.fullFraction),
        )
        if (trailing != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.kindPillGap),
                content = trailing,
            )
        } else if (seeAllLabel != null && onSeeAll != null) {
            RiffText(
                text = seeAllLabel,
                style = RiffRedesignShell.pillLabelStyle,
                color = RiffColors.muted,
                tracked = false,
                modifier = Modifier
                    .riffClickable(role = Role.Button, label = "$seeAllLabel $title", onClick = onSeeAll)
                    .padding(horizontal = RiffRedesignShell.songRowPadX, vertical = RiffRedesignShell.railPadding),
            )
        }
        if (pages != null) {
            if (trailing != null) Spacer(Modifier.width(RiffRedesignShell.kindPillGap))
            ShelfPageArrows(pages, total, title)
        }
    }
}

internal val AZ_RAIL_LETTERS: List<String> = listOf("#") + ('A'..'Z').map { it.toString() }

/**
 * The letters down the side of a long list. In a window too short for the design's spacing they move closer, so that
 * V to Z no longer stand behind the player bar; where not even that fits, the list goes without them.
 */
@Composable
internal fun RiffAzRail(
    activeLetter: String?, availableLetters: Set<String>, onSelect: (String) -> Unit,
    room: Dp, width: Dp, pitch: Dp, style: TextStyle, quiet: Color, modifier: Modifier = Modifier,
) {
    val step = minOf(pitch, room / AZ_RAIL_LETTERS.size)
    if (step < RiffRedesignShell.azSmallestPitch) return
    Column(modifier.width(width), horizontalAlignment = Alignment.CenterHorizontally) {
        for (letter in AZ_RAIL_LETTERS) {
            Box(
                Modifier.width(width).height(step)
                    .then(if (letter in availableLetters) Modifier.riffClickable(role = Role.Button, label = "Jump to $letter") { onSelect(letter) } else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                RiffText(letter, modifier = Modifier.wrapContentHeight(unbounded = true), style = style, color = if (letter == activeLetter) LocalAccent.current else quiet, tracked = false, textAlign = TextAlign.Center)
            }
        }
    }
}
