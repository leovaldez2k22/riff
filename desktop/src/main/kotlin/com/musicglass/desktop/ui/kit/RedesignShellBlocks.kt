package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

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
    readPage: Boolean = false,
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
            .riffGlass(RiffGlassRole.Control, shape, tint = RiffPageColour.button, readPage = readPage)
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
    }
}

/**
 * Redesign v2 §10 `DayDivider` (`15-history.html .dh`):
 * Day heading with optional play count, hairline rule, and optional "Play this day" action pill.
 */
@Composable
internal fun DayDivider(
    dayLabel: String,
    modifier: Modifier = Modifier,
    meta: String? = null,
    onPlayDay: (() -> Unit)? = null,
    playLabel: String = "Play this day",
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = RiffRedesignShell.dayDividerTop)
            .height(RiffRedesignShell.dayDividerHeight)
            .testTag("redesign_day_divider"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.dayDividerGap),
    ) {
        RiffText(
            text = dayLabel,
            style = RiffRedesignShell.dividerHeadingStyle,
            color = RiffColors.white,
            tracked = false,
            isHeading = true,
        )
        if (meta != null) {
            RiffText(
                text = meta,
                style = RiffRedesignShell.dividerMetaStyle,
                color = RiffColors.muted,
                tracked = false,
            )
        }
        Box(
            Modifier
                .weight(RiffRedesignShell.fullFraction)
                .height(RiffRedesignShell.hairline)
                .background(RiffColors.white.copy(alpha = RiffRedesignShell.dividerRuleAlpha)),
        )
        if (onPlayDay != null) {
            val shape = RoundedCornerShape(RiffRedesignShell.dayDividerPlayCorner)
            Row(
                Modifier
                    .height(RiffRedesignShell.dayDividerPlayHeight)
                    .riffGlass(RiffGlassRole.Pill, shape, tint = RiffPageColour.button)
                    .border(
                        RiffRedesignShell.hairline,
                        RiffColors.white.copy(alpha = RiffRedesignShell.pillRimAlpha),
                        shape,
                    )
                    .riffClickable(focusShape = shape, role = Role.Button, label = "$playLabel ($dayLabel)", onClick = onPlayDay)
                    .padding(horizontal = RiffRedesignShell.dayDividerPlayPadX),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.pillButtonGap),
            ) {
                RiffIcon(
                    icon = RiffIcons.Play,
                    tint = RiffColors.white,
                    modifier = Modifier.size(RiffRedesignShell.sortChipIcon),
                )
                RiffText(
                    text = playLabel,
                    style = RiffRedesignShell.sortLabelStyle,
                    color = RiffColors.white,
                    tracked = false,
                )
            }
        }
    }
}

/**
 * Redesign v2 §10 `YearDivider` (`18-see-all.html .yr`):
 * Bold year label with horizontal hairline rule.
 */
@Composable
internal fun YearDivider(
    year: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = RiffRedesignShell.yearDividerTop)
            .testTag("redesign_year_divider"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.yearDividerGap),
    ) {
        RiffText(
            text = year,
            style = RiffRedesignShell.dividerHeadingStyle,
            color = RiffColors.white,
            tracked = false,
            isHeading = true,
        )
        Box(
            Modifier
                .weight(RiffRedesignShell.fullFraction)
                .height(RiffRedesignShell.hairline)
                .background(RiffColors.white.copy(alpha = RiffRedesignShell.dividerRuleAlpha)),
        )
    }
}

internal val AZ_RAIL_LETTERS: List<String> = listOf("#") + ('A'..'Z').map { it.toString() }

/**
 * Redesign v2 §10 `AzRail` (`14-this-pc.html .az`, `05-library.html` list view):
 * Vertical A–Z jump rail pinned 2 dp from the right edge, 28 dp wide.
 */
@Composable
internal fun AzRail(
    activeLetter: String?,
    availableLetters: Set<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    letters: List<String> = AZ_RAIL_LETTERS,
) {
    val accent = LocalAccent.current
    Column(
        modifier = modifier
            .padding(end = RiffRedesignShell.azRailRight)
            .width(RiffRedesignShell.azRailWidth)
            .testTag("redesign_az_rail"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RiffRedesignShell.azRailGap),
    ) {
        for (letter in letters) {
            val active = letter == activeLetter
            val available = letter in availableLetters
            val tint = when {
                active -> accent
                available -> RiffColors.white
                else -> RiffColors.muted.copy(alpha = RiffRedesignShell.azRailMutedAlpha)
            }
            Box(
                Modifier
                    .width(RiffRedesignShell.azRailWidth)
                    .height(RiffRedesignShell.azLetterHeight)
                    .then(
                        if (available) {
                            Modifier.riffClickable(role = Role.Button, label = "Jump to $letter") { onSelect(letter) }
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                RiffText(
                    text = letter,
                    style = RiffRedesignShell.azLetterStyle,
                    color = tint,
                    tracked = false,
                )
            }
        }
    }
}
