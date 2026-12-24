package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.musicglass.data.Scopes
import kotlinx.coroutines.launch

internal data class ChartsScreenState(
    val data: ChartsData,
    val account: AccountState = AccountState.SignedOut,
    val accountName: String? = null,
    val avatarKey: String? = null,
    val playingTrackId: String = "",
)

private const val MORE_CHARTS = "More charts"

/** The sections this country has, in the page's order; before the first answer, the usual ones. */
private fun chartSections(charts: ChartsData): List<String> = buildList {
    if (charts.topSongs.isNotEmpty()) add(charts.topSongsTitle)
    if (charts.topVideos.isNotEmpty()) add("Top music videos")
    if (charts.topArtists.isNotEmpty()) add("Top artists")
    if (charts.trending.isNotEmpty()) add("Trending")
    if (charts.lists.isNotEmpty()) add(MORE_CHARTS)
}.ifEmpty { listOf("Top 100", "Top music videos", "Top artists", "Trending") }

/**
 * Redesign v2 Charts page (`LOCKED.md` "Charts", `11-charts.html`):
 * - Title "Charts" with country pill + optional update subtitle and account picture
 * - Jump pills: Top songs, Top music videos, Top artists, Trending
 * - Top songs: Play all, #1 cover-coloured hero card beside #2–#15 in two columns
 * - Top music videos: 16:9 (330×186) cards with large rank and duration
 * - Top artists: round 160 covers with large faint rank behind, listeners and move
 * - Trending: two columns of chart rows
 * - Country menu: grey pop-out glass with "Find a country", Global, A–Z, pink tick.
 * Movement, play counts, weeks-at-#1, and updated subtitle are shown only when supplied (§8).
 */
@Composable
internal fun ChartsStage(
    state: ChartsScreenState,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
) {
    val charts = state.data
    val owner = searchRecentScope(LocalDesktopHost.current)
    val motion = LocalMotionPolicy.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var activePill by remember { mutableStateOf<String?>(null) }
    var countryMenuOpen by remember { mutableStateOf(false) }
    var countryAnchor by remember { mutableStateOf<Rect?>(null) }

    LaunchedEffect(charts.countryCode) {
        if (charts.isEmpty && !charts.loading && !charts.failed) {
            dispatch(DesktopCommand.LoadCharts(charts.countryCode))
        }
    }

    val scrollOffset = LocalRedesignScrollOffset.current
    LaunchedEffect(scrollOffset) {
        if (scrollOffset > 0) listState.scrollToItem(0, scrollOffset)
    }
    ProvidePageGround(PageGroundSpec.DarkGlow)

    val sectionOrder = remember(charts) { chartSections(charts) }

    fun jumpToSection(label: String) {
        activePill = label
        val idx = sectionOrder.indexOf(label)
        if (idx >= 0) {
            val itemIndex = idx + 1 // 0 is the header item
            scope.launch {
                if (motion.reduced) listState.scrollToItem(itemIndex)
                else listState.animateScrollToItem(itemIndex)
            }
        }
    }

    Box(modifier.fillMaxSize().testTag("charts_stage")) {
        RiffLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = LocalPageBottomClearance.current),
        ) {
            item(key = "charts-header") {
                ChartsHeader(
                    charts = charts,
                    account = state.account,
                    accountName = state.accountName,
                    avatarKey = state.avatarKey,
                    countryMenuOpen = countryMenuOpen,
                    activePill = activePill?.takeIf { it in sectionOrder } ?: sectionOrder.first(),
                    pills = sectionOrder,
                    onToggleCountryMenu = { countryMenuOpen = !countryMenuOpen },
                    onCountryAnchor = { countryAnchor = it },
                    onSelectPill = ::jumpToSection,
                    onAccount = { dispatch(DesktopCommand.OpenAccountMenu) },
                )
            }

            if (charts.failed) {
                item(key = "charts-failed") {
                    RiffFailedState("the charts for ${charts.countryName}", false,
                        { dispatch(DesktopCommand.LoadCharts(charts.countryCode)) }, {}, Modifier.padding(top = RiffRedesignShell.shelfGap).testTag("charts_failed"))
                }
            } else if (charts.isEmpty) {
                item(key = "charts-loading") {
                    RiffText("Loading the charts\u2026", color = RiffColors.muted, modifier = Modifier.padding(top = RiffRedesignShell.shelfGap))
                }
            }

            if (charts.topSongs.isNotEmpty()) {
                item(key = "charts-top-songs") {
                    Spacer(Modifier.height(RiffRedesignShell.shelfGap))
                    ChartsTopSongsSection(
                        title = charts.topSongsTitle,
                        onSeeAll = charts.topSongsList?.let { list -> { openSearchCard(list, dispatch, owner) } },
                        entries = charts.topSongs,
                        owner = owner,
                        dispatch = dispatch,
                    )
                }
            }

            if (charts.topVideos.isNotEmpty()) {
                item(key = "charts-top-videos") {
                    Spacer(Modifier.height(RiffRedesignShell.shelfGap))
                    ChartsTopVideosSection(
                        onSeeAll = charts.topVideosList?.let { list -> { openSearchCard(list, dispatch, owner) } },
                        entries = charts.topVideos,
                        owner = owner,
                        dispatch = dispatch,
                    )
                }
            }

            if (charts.topArtists.isNotEmpty()) {
                item(key = "charts-top-artists") {
                    Spacer(Modifier.height(RiffRedesignShell.shelfGap))
                    ChartsTopArtistsSection(
                        entries = charts.topArtists,
                        owner = owner,
                        dispatch = dispatch,
                    )
                }
            }

            if (charts.trending.isNotEmpty()) {
                item(key = "charts-trending") {
                    Spacer(Modifier.height(RiffRedesignShell.shelfGap))
                    ChartsTrendingSection(
                        onSeeAll = charts.trendingList?.let { list -> { openSearchCard(list, dispatch, owner) } },
                        entries = charts.trending,
                        owner = owner,
                        dispatch = dispatch,
                    )
                }
            }

            if (charts.lists.isNotEmpty()) {
                item(key = "charts-lists") {
                    Spacer(Modifier.height(RiffRedesignShell.shelfGap))
                    ChartsListsSection(charts.lists, charts.countryName, owner, dispatch)
                }
            }

            item(key = "charts-bottom-space") {
                Spacer(Modifier.height(RiffRedesignCharts.bottomExtraSpace))
            }
        }

        if (countryMenuOpen) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val bleedLeft = RiffRedesignShell.contentLeft.toPx()
                        val bleedRight = RiffRedesignShell.edge.toPx()
                        drawRect(
                            color = Color.Black.copy(alpha = RiffRedesignCharts.dimmerAlpha),
                            topLeft = Offset(-bleedLeft, RiffOpacity.transparent),
                            size = Size(size.width + bleedLeft + bleedRight, size.height),
                        )
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { countryMenuOpen = false },
                    )
                    .testTag("charts_country_dimmer"),
            )
            val anchor = countryAnchor
            if (anchor != null) {
                ChartsCountryMenuPopup(
                    anchor = anchor,
                    countries = charts.countries.ifEmpty { DEFAULT_CHART_COUNTRIES },
                    selectedCode = charts.countryCode,
                    onSelect = { option ->
                        countryMenuOpen = false
                        dispatch(DesktopCommand.SetChartsCountry(option.code))
                    },
                    onDismiss = { countryMenuOpen = false },
                )
            }
        }
    }
}

@Composable
private fun ChartsHeader(
    charts: ChartsData,
    account: AccountState,
    accountName: String?,
    avatarKey: String?,
    countryMenuOpen: Boolean,
    activePill: String,
    pills: List<String>,
    onToggleCountryMenu: () -> Unit,
    onCountryAnchor: (Rect) -> Unit,
    onSelectPill: (String) -> Unit,
    onAccount: () -> Unit,
) {
    val countryAt = rememberPlacedBounds()
    val countryShape = RoundedCornerShape(RiffRedesignCharts.countryCorner)
    val pillShape = RoundedCornerShape(RiffRedesignCharts.pillCorner)
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = RiffRedesignShell.topRowMarginTop)
                .height(RiffRedesignShell.topRowHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                Modifier
                    .width(IntrinsicSize.Max)
                    .wrapContentHeight(unbounded = true),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RiffText(
                            text = "Charts",
                            style = RiffRedesignShell.pageTitleStyle,
                            color = RiffColors.white,
                            tracked = false,
                            isPageTitle = true,
                            modifier = Modifier.pageTitleFocus(),
                        )
                        Spacer(Modifier.width(RiffRedesignCharts.countryMarginStart))
                    }
                    Row(
                        Modifier
                            .height(RiffRedesignCharts.countryHeight)
                            .clip(countryShape)
                            .background(
                                if (countryMenuOpen) RiffColors.white.copy(alpha = RiffRedesignCharts.countryOpenBgAlpha)
                                else RiffPageColour.button,
                            )
                            .border(
                                RiffRedesignShell.hairline,
                                RiffColors.white.copy(alpha = RiffRedesignCharts.countryRimAlpha),
                                countryShape,
                            )
                            .placedBounds(countryAt)
                            .riffClickable(
                                focusShape = countryShape,
                                role = Role.Button,
                                label = "Charts country: ${charts.countryName}",
                                onClick = { onCountryAnchor(countryAt.inWindow()); onToggleCountryMenu() },
                            )
                            .padding(
                                start = RiffRedesignCharts.countryStartPad,
                                end = RiffRedesignCharts.countryEndPad,
                            )
                            .testTag("charts_country_pill"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignCharts.countryGap),
                    ) {
                        RiffText(
                            text = charts.countryName,
                            style = RiffRedesignCharts.countryLabelStyle,
                            color = RiffColors.white,
                            tracked = false,
                        )
                        RiffIcon(
                            icon = RiffIcons.ChevronDown,
                            tint = RiffColors.white,
                            modifier = Modifier.size(RiffRedesignCharts.countryIcon),
                        )
                    }
                }
                charts.updatedSubtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                    Spacer(Modifier.height(RiffRedesignCharts.subtitleTop))
                    RiffText(
                        text = sub,
                        style = RiffRedesignCharts.subtitleStyle,
                        color = RiffColors.muted,
                        tracked = false,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.weight(RiffRedesignShell.fullFraction))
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
        Spacer(Modifier.height(RiffRedesignCharts.pillsMarginTop))
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .testTag("charts_jump_pills"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignCharts.pillsGap),
        ) {
            pills.forEach { label ->
                val active = label == activePill
                Box(
                    Modifier
                        .height(RiffRedesignCharts.pillHeight)
                        .clip(pillShape)
                        .background(if (active) RiffColors.white else RiffPageColour.button)
                        .then(
                            if (!active) {
                                Modifier.border(
                                    RiffRedesignShell.hairline,
                                    RiffColors.white.copy(alpha = RiffRedesignCharts.pillRimAlpha),
                                    pillShape,
                                )
                            } else Modifier,
                        )
                        .riffClickable(focusShape = pillShape, role = Role.Tab, label = label) { onSelectPill(label) }
                        .semantics { selected = active; role = Role.Tab }
                        .padding(horizontal = RiffRedesignCharts.pillPadX),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText(
                        text = label,
                        style = RiffRedesignShell.pillLabelStyle,
                        color = if (active) RiffColors.ink else RiffColors.white,
                        tracked = false,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChartsTopSongsSection(
    title: String,
    onSeeAll: (() -> Unit)?,
    entries: List<ChartEntry>,
    owner: String,
    dispatch: HostCommandSink,
) {
    val numberOne = entries.first()
    val rest = entries.drop(1).take(RiffRedesignCharts.topSongsListMax)
    val leftCol = rest.take(RiffRedesignCharts.topSongsPerColumn)
    val rightCol = rest.drop(RiffRedesignCharts.topSongsPerColumn).take(RiffRedesignCharts.topSongsPerColumn)
    val showMovement = remember(rest) { rest.any { it.move != null } }

    Column(Modifier.fillMaxWidth()) {
        ShelfHeading(
            title = title,
            trailing = {
                if (onSeeAll != null) {
                    ChartsPlainSeeAll(title, onSeeAll)
                    Spacer(Modifier.width(RiffSpace.item))
                }
                RoundPillButton(
                    label = "Play all",
                    icon = RiffIcons.Play,
                    onClick = {
                        val tracks = entries.mapNotNull { entry -> entry.card.videoId?.let { entry.card.song(owner) } }
                        if (tracks.isNotEmpty()) dispatch(DesktopCommand.PlayCollection(tracks, 0))
                    },
                )
            },
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stacked = maxWidth < RiffRedesignCharts.stackBreakpoint
            if (stacked) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffRedesignShell.shelfGap)) {
                    ChartsNumberOneCard(
                        entry = numberOne,
                        owner = owner,
                        dispatch = dispatch,
                        modifier = Modifier.widthIn(max = RiffRedesignCharts.heroWidth).fillMaxWidth(),
                    )
                    Column(Modifier.fillMaxWidth()) {
                        rest.forEach { entry ->
                            ChartsSongRow(entry, showMovement, owner, dispatch)
                        }
                    }
                }
            } else {
                val heroW = minOf(RiffRedesignCharts.heroWidth, maxWidth * RiffRedesignCharts.heroWidthFraction)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignCharts.wrapGap),
                    verticalAlignment = Alignment.Top,
                ) {
                    ChartsNumberOneCard(
                        entry = numberOne,
                        owner = owner,
                        dispatch = dispatch,
                        modifier = Modifier.width(heroW),
                    )
                    Row(
                        Modifier.weight(RiffRedesignShell.fullFraction),
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignCharts.colsGap),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                            leftCol.forEach { entry ->
                                ChartsSongRow(entry, showMovement, owner, dispatch)
                            }
                        }
                        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                            rightCol.forEach { entry ->
                                ChartsSongRow(entry, showMovement, owner, dispatch)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartsNumberOneCard(
    entry: ChartEntry,
    owner: String,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val track = remember(entry.card, owner) { entry.card.song(owner) }
    val rawColour by rememberArtworkColour(track)
    val tone = remember(rawColour) {
        if (rawColour == RiffColors.raised) RiffRedesignCharts.heroFallbackColor
        else pageTone(rawColour)
    }
    val shape = RoundedCornerShape(RiffRedesignCharts.heroCorner)
    val coverShape = RoundedCornerShape(RiffRedesignCharts.heroCoverCorner)
    val playShape = RoundedCornerShape(RiffRedesignCharts.heroPlayCorner)
    val playAction = { openSearchCard(entry.card, dispatch, owner) }
    val subLine = remember(entry) {
        listOfNotNull(
            entry.card.subtitle.takeIf { it.isNotBlank() },
            entry.statText?.takeIf { it.isNotBlank() && !entry.card.subtitle.contains(it, ignoreCase = true) },
        ).joinToString(" \u00b7 ")
    }

    var menuRequests by remember { mutableStateOf(0) }
    var menuAnchor by remember { mutableStateOf<Rect?>(null) }
    val moreAt = rememberPlacedBounds()
    Box(modifier) {
    RiffProviderCardContextMenu(entry.card, owner = owner, openRequests = menuRequests, requestAnchor = menuAnchor) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(RiffRedesignCharts.heroHeight)
            .clip(shape)
            .background(tone)
            .background(
                Brush.verticalGradient(
                    listOf(
                        RiffColors.white.copy(alpha = RiffRedesignCharts.heroSheenTopAlpha),
                        Color.Black.copy(alpha = RiffRedesignCharts.heroSheenBottomAlpha),
                    ),
                ),
            )
            .riffClickable(focusShape = shape, role = Role.Button, label = entry.card.title, onClick = playAction)
            .testTag("charts_number_one")
            .padding(RiffRedesignCharts.heroPad),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.height(RiffRedesignCharts.heroNoHeight),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignCharts.heroNoGap),
            ) {
                RiffText(
                    text = entry.rank.toString(),
                    style = RiffRedesignCharts.heroNumberStyle,
                    color = RiffColors.white,
                    tracked = false,
                    modifier = Modifier.wrapContentHeight(unbounded = true).alignByBaseline(),
                )
                entry.numberOneLine?.takeIf { it.isNotBlank() }?.let { note ->
                    RiffText(
                        text = note,
                        style = RiffRedesignCharts.heroNumberNoteStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignCharts.heroNoSubAlpha),
                        tracked = false,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
            }
            Spacer(Modifier.height(RiffRedesignCharts.heroCoverTop))
            Box(
                Modifier
                    .size(RiffRedesignCharts.heroCoverSize)
                    .shadow(RiffRedesignCharts.heroCoverShadow, coverShape)
                    .clip(coverShape)
                    .background(RiffPageColour.slot),
            ) {
                Box(Modifier.fillMaxSize().trackArtwork(track, requestPixels = 512))
            }
            Spacer(Modifier.height(RiffRedesignCharts.heroTitleTop))
            RiffText(
                text = entry.card.title,
                style = RiffRedesignCharts.heroTitleStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
            )
            Spacer(Modifier.height(RiffRedesignCharts.heroSubTop))
            if (subLine.isNotBlank()) {
                RiffText(
                    text = subLine,
                    style = RiffRedesignCharts.subtitleStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignCharts.heroSubAlpha),
                    tracked = false,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(RiffRedesignCharts.heroActsTop))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignCharts.heroActsGap),
            ) {
                Row(
                    Modifier
                        .height(RiffRedesignCharts.heroPlayHeight)
                        .clip(playShape)
                        .background(accent)
                        .riffClickable(
                            focusShape = playShape,
                            role = Role.Button,
                            label = "Play ${entry.card.title}",
                            onClick = playAction,
                        )
                        .semantics { contentDescription = "Play ${entry.card.title}" }
                        .padding(start = RiffRedesignCharts.heroPlayStartPad, end = RiffRedesignCharts.heroPlayEndPad),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignCharts.heroPlayGap),
                ) {
                    RiffIcon(RiffIcons.Play, tint = RiffColors.ink, modifier = Modifier.size(RiffRedesignCharts.heroPlayIcon))
                    RiffText("Play", style = RiffRedesignSearch.bestPlayStyle, color = RiffColors.ink, tracked = false)
                }
                Box(
                    Modifier
                        .size(RiffRedesignCharts.heroRoundSize)
                        .placedBounds(moreAt)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = RiffRedesignCharts.heroRoundFillAlpha))
                        .riffClickable(focusShape = CircleShape, role = Role.Button, label = "More for ${entry.card.title}") { menuAnchor = moreAt.inWindow(); menuRequests++ },
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(RiffIcons.More, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignCharts.heroRoundIcon))
                }
            }
        }
    }
    }
    }
}

@Composable
private fun ChartsSongRow(
    entry: ChartEntry,
    showMovement: Boolean,
    owner: String,
    dispatch: HostCommandSink,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(RiffRedesignCharts.rowCorner)
    val coverShape = RoundedCornerShape(RiffRedesignCharts.coverCorner)
    val song = remember(entry.card, owner) { entry.card.song(owner) }
    SongRowFrame(song, dispatch, { openSearchCard(entry.card, dispatch, owner) }, label = entry.card.title, shape = shape) { row ->
    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignCharts.rowHeight)
            .clip(shape)
            .background(row.background(if (hovered) RiffColors.white.copy(alpha = RiffRedesignCharts.hoverRowAlpha) else Color.Transparent))
            .hoverable(interaction)
            .then(row.touch)
            .testTag("charts_row:${entry.rank}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignCharts.rowGap),
    ) {
        RiffText(
            text = entry.rank.toString(),
            style = RiffRedesignCharts.rowRankStyle,
            color = RiffColors.white,
            tracked = false,
            textAlign = TextAlign.End,
            modifier = Modifier.width(RiffRedesignCharts.rankWidth),
        )
        if (showMovement) {
            Box(Modifier.width(RiffRedesignCharts.moveWidth), contentAlignment = Alignment.Center) {
                entry.move?.let { ChartMoveIndicator(it) }
            }
        }
        Box(
            Modifier
                .size(RiffRedesignCharts.coverSize)
                .clip(coverShape)
                .background(RiffPageColour.slot),
        ) {
            Box(Modifier.fillMaxSize().trackArtwork(entry.card.song(owner), requestPixels = 128))
            if (hovered) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = RiffRedesignCharts.hoverCoverScrimAlpha)),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(RiffIcons.Play, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignCharts.hoverPlayIcon))
                }
            }
        }
        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
            RiffText(entry.card.title, style = RiffRedesignShell.rowTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1)
            SongLine(song, dispatch, RiffRedesignShell.rowSubStyle, RiffColors.muted, extra = rememberPlayCount(entry.card))
        }
        entry.statText?.takeIf { it.isNotBlank() }?.let { stat ->
            RiffText(stat, style = RiffRedesignShell.rowSubStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
        }
        SongRowMore(row, RiffRedesignSearch.resultsSongMoreSize, RiffRedesignSearch.resultsSongMoreIcon, RiffColors.muted)
    }
    }
}

@Composable
private fun ChartsPlainSeeAll(section: String, onClick: () -> Unit) {
    Box(
        Modifier.riffClickable(role = Role.Button, label = "See all $section", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        RiffText("See all", style = RiffRedesignShell.pillLabelStyle, color = RiffColors.muted, tracked = false)
    }
}

@Composable
private fun ChartsTopVideosSection(
    onSeeAll: (() -> Unit)?,
    entries: List<ChartEntry>,
    owner: String,
    dispatch: HostCommandSink,
) {
    val picShape = RoundedCornerShape(RiffRedesignCharts.videoCorner)
    val durShape = RoundedCornerShape(RiffRedesignCharts.videoDurationCorner)
    Column(Modifier.fillMaxWidth()) {
        ShelfHeading(
            title = "Top music videos",
            trailing = { if (onSeeAll != null) ChartsPlainSeeAll("Top music videos", onSeeAll) },
        )
        RiffLazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignCharts.videoGap),
        ) {
            items(entries, key = { "vid:${it.rank}:${it.card.key()}" }) { entry ->
                Column(
                    Modifier
                        .width(RiffRedesignCharts.videoWidth)
                        .riffClickable(focusShape = picShape, role = Role.Button, label = entry.card.title) {
                            openSearchCard(entry.card, dispatch, owner)
                        },
                ) {
                    Box(
                        Modifier
                            .width(RiffRedesignCharts.videoWidth)
                            .height(RiffRedesignCharts.videoHeight)
                            .clip(picShape)
                            .background(RiffPageColour.slot),
                    ) {
                        Box(Modifier.fillMaxSize().trackArtwork(entry.card.song(owner), requestPixels = 512))
                        RiffText(
                            text = entry.rank.toString(),
                            style = RiffRedesignCharts.videoRankStyle.copy(
                                shadow = Shadow(Color.Black.copy(alpha = RiffRedesignCharts.videoDurationBgAlpha)),
                            ),
                            color = RiffColors.white,
                            tracked = false,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(
                                    start = RiffRedesignCharts.videoRankStart,
                                    bottom = RiffRedesignCharts.videoRankBottom,
                                ),
                        )
                        entry.card.durationMs?.takeIf { it > 0L }?.let { dur ->
                            Box(
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(RiffRedesignCharts.videoDurationInset)
                                    .clip(durShape)
                                    .background(Color.Black.copy(alpha = RiffRedesignCharts.videoDurationBgAlpha))
                                    .padding(
                                        horizontal = RiffRedesignCharts.videoDurationPadX,
                                        vertical = RiffRedesignCharts.videoDurationPadY,
                                    ),
                            ) {
                                RiffText(
                                    text = formatDuration(dur),
                                    style = RiffRedesignCharts.videoDurationStyle,
                                    color = RiffColors.white,
                                    tracked = false,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(RiffRedesignCharts.videoTitleTop))
                    RiffText(entry.card.title, style = RiffRedesignShell.rowTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                    val line = withPlayCount(entry.card.subtitle, rememberPlayCount(entry.card))
                    if (line.isNotBlank()) {
                        RiffText(line, style = RiffRedesignShell.rowSubStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartsTopArtistsSection(
    entries: List<ChartEntry>,
    owner: String,
    dispatch: HostCommandSink,
) {
    Column(Modifier.fillMaxWidth()) {
        ShelfHeading(
            title = "Top artists", // all forty are in the row already
        )
        RiffLazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignCharts.artistGap),
        ) {
            items(entries, key = { "art:${it.rank}:${it.card.key()}" }) { entry ->
                Box(
                    Modifier
                        .width(RiffRedesignCharts.artistTotalWidth)
                        .riffClickable(role = Role.Button, label = entry.card.title) {
                            openSearchCard(entry.card, dispatch, owner)
                        },
                ) {
                    RiffText(
                        text = entry.rank.toString(),
                        style = RiffRedesignCharts.artistRankStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignCharts.artistRankAlpha),
                        tracked = false,
                        modifier = Modifier.padding(top = RiffRedesignCharts.artistRankTop),
                    )
                    Column(
                        Modifier
                            .padding(start = RiffRedesignCharts.artistCoverStart)
                            .width(RiffRedesignCharts.artistCoverSize),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .size(RiffRedesignCharts.artistCoverSize)
                                .shadow(RiffRedesignCharts.artistCoverShadow, CircleShape)
                                .clip(CircleShape)
                                .background(RiffPageColour.slot),
                        ) {
                            Box(Modifier.fillMaxSize().trackArtwork(entry.card.song(owner), requestPixels = 512))
                        }
                        Spacer(Modifier.height(RiffRedesignCharts.artistTitleTop))
                        RiffText(
                            text = entry.card.title,
                            style = RiffRedesignShell.rowTitleStyle,
                            color = RiffColors.white,
                            tracked = false,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                        val listeners = entry.statText ?: entry.card.subtitle
                        if (listeners.isNotBlank() || entry.move != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(RiffRedesignCharts.artistSubGap),
                            ) {
                                if (listeners.isNotBlank()) {
                                    RiffText(listeners, style = RiffRedesignShell.rowSubStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
                                }
                                entry.move?.let { ChartMoveIndicator(it) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartsTrendingSection(
    onSeeAll: (() -> Unit)?,
    entries: List<ChartEntry>,
    owner: String,
    dispatch: HostCommandSink,
) {
    val shown = entries.take(RiffRedesignCharts.trendingListMax)
    val left = shown.take(RiffRedesignCharts.trendingPerColumn)
    val right = shown.drop(RiffRedesignCharts.trendingPerColumn)
    val showMovement = remember(shown) { shown.any { it.move != null } }
    Column(Modifier.fillMaxWidth()) {
        ShelfHeading(
            title = "Trending",
            trailing = { if (onSeeAll != null) ChartsPlainSeeAll("Trending", onSeeAll) },
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < RiffRedesignCharts.stackBreakpoint) {
                Column(Modifier.fillMaxWidth()) {
                    shown.forEach { ChartsSongRow(it, showMovement, owner, dispatch) }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignCharts.colsGap),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                        left.forEach { ChartsSongRow(it, showMovement, owner, dispatch) }
                    }
                    Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                        right.forEach { ChartsSongRow(it, showMovement, owner, dispatch) }
                    }
                }
            }
        }
    }
}

/** The country's other chart playlists, by genre or by language, as square covers. */
@Composable
private fun ChartsListsSection(lists: List<ProviderHomeCard>, country: String, owner: String, dispatch: HostCommandSink) {
    val shape = RoundedCornerShape(RiffRedesignCharts.videoCorner)
    Column(Modifier.fillMaxWidth()) {
        ShelfHeading(title = MORE_CHARTS)
        RiffLazyRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffRedesignCharts.videoGap)) {
            items(lists, key = { "list:${it.browseId}" }) { card ->
                Column(Modifier.width(RiffRedesignCharts.videoHeight).riffClickable(focusShape = shape, role = Role.Button, label = card.title) {
                    openSearchCard(card, dispatch, owner)
                }) {
                    Box(Modifier.size(RiffRedesignCharts.videoHeight).clip(shape).background(RiffPageColour.slot).trackArtwork(card.song(owner), requestPixels = 512))
                    Spacer(Modifier.height(RiffRedesignCharts.videoTitleTop))
                    RiffText(chartListName(card.title, country), style = RiffRedesignShell.rowTitleStyle, color = RiffColors.white, tracked = false, maxLines = 2)
                }
            }
        }
    }
}

@Composable
private fun ChartsCountryMenuPopup(
    anchor: Rect,
    countries: List<ChartCountryOption>,
    selectedCode: String,
    onSelect: (ChartCountryOption) -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val gapPx = with(density) { RiffRedesignCharts.menuGapBelowPill.roundToPx() }
    val provider = remember(anchor, gapPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset = IntOffset(
                x = anchor.left.toInt().coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
                y = (anchor.bottom.toInt() + gapPx).coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)),
            )
        }
    }
    var filter by remember { mutableStateOf("") }
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(RiffRedesignCharts.menuCorner)
    val searchShape = RoundedCornerShape(RiffRedesignCharts.menuSearchCorner)
    val globalOption = remember(countries) { countries.firstOrNull { it.code.equals("ZZ", ignoreCase = true) } }
    val azCountries = remember(countries, filter) {
        val base = countries.filterNot { it.code.equals("ZZ", ignoreCase = true) }.sortedBy { it.name.lowercase() }
        if (filter.isBlank()) base else base.filter { it.name.contains(filter.trim(), ignoreCase = true) }
    }
    val showGlobal = globalOption != null && (filter.isBlank() || globalOption.name.contains(filter.trim(), ignoreCase = true))

    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Column(
            Modifier
                .comesAndGoes(MENU_FROM_END)
                .width(RiffRedesignCharts.menuWidth)
                .heightIn(max = RiffRedesignCharts.menuMaxHeight)
                .riffGlass(
                    role = RiffGlassRole.Popup,
                    shape = shape,
                    tint = RiffRedesignCharts.menuSurface.copy(alpha = RiffRedesignCharts.menuBgAlpha),
                )
                .border(
                    RiffRedesignShell.hairline,
                    RiffColors.white.copy(alpha = RiffRedesignCharts.menuRimAlpha),
                    shape,
                )
                .padding(vertical = RiffRedesignCharts.menuPadY)
                .testTag("charts_country_menu"),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = RiffRedesignCharts.menuSearchPadStart,
                        end = RiffRedesignCharts.menuSearchPadStart,
                        top = RiffRedesignCharts.menuSearchPadTop,
                        bottom = RiffRedesignCharts.menuSearchPadBottom,
                    )
                    .height(RiffRedesignCharts.menuSearchHeight)
                    .clip(searchShape)
                    .background(RiffColors.white.copy(alpha = RiffRedesignCharts.menuSearchBgAlpha))
                    .padding(horizontal = RiffRedesignCharts.menuSearchInnerPadX),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignCharts.menuSearchGap),
            ) {
                RiffIcon(
                    icon = RiffIcons.Search,
                    tint = RiffColors.white.copy(alpha = RiffRedesignCharts.menuSearchPlaceholderAlpha),
                    modifier = Modifier.size(RiffRedesignCharts.menuSearchIcon),
                )
                Box(Modifier.weight(RiffRedesignShell.fullFraction), contentAlignment = Alignment.CenterStart) {
                    if (filter.isEmpty()) {
                        RiffText(
                            text = "Find a country",
                            style = RiffRedesignCharts.menuSearchStyle,
                            color = RiffColors.white.copy(alpha = RiffRedesignCharts.menuSearchPlaceholderAlpha),
                            tracked = false,
                        )
                    }
                    BasicTextField(
                        value = filter,
                        onValueChange = { filter = it },
                        singleLine = true,
                        textStyle = RiffRedesignCharts.menuSearchStyle.copy(color = RiffColors.white),
                        cursorBrush = SolidColor(accent),
                        modifier = Modifier.fillMaxWidth().riffTypingField().testTag("charts_country_search"),
                    )
                }
            }
            Column(Modifier.fillMaxWidth().riffVerticalScroll(rememberScrollState())) {
                if (showGlobal) {
                    val global = checkNotNull(globalOption)
                    ChartsCountryRow(
                        option = global,
                        selected = selectedCode.equals(global.code, ignoreCase = true),
                        accent = accent,
                        onClick = { onSelect(global) },
                    )
                    if (azCountries.isNotEmpty()) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = RiffRedesignCharts.menuDividerPadY)
                                .height(RiffRedesignShell.hairline)
                                .background(RiffColors.white.copy(alpha = RiffRedesignCharts.menuDividerAlpha)),
                        )
                    }
                }
                azCountries.forEach { option ->
                    ChartsCountryRow(
                        option = option,
                        selected = selectedCode.equals(option.code, ignoreCase = true),
                        accent = accent,
                        onClick = { onSelect(option) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ChartsCountryRow(
    option: ChartCountryOption,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignCharts.menuRowHeight)
            .background(if (selected) RiffColors.white.copy(alpha = RiffRedesignCharts.menuSelectedAlpha) else Color.Transparent)
            .riffClickable(role = Role.RadioButton, label = option.name, onClick = onClick)
            .semantics { this.selected = selected; role = Role.RadioButton }
            .padding(horizontal = RiffRedesignCharts.menuRowPadX)
            .testTag("charts_country_option:${option.code}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RiffText(
            text = option.name,
            style = RiffRedesignCharts.menuRowStyle,
            color = RiffColors.white,
            tracked = false,
            modifier = Modifier.weight(RiffRedesignShell.fullFraction),
        )
        if (selected) {
            RiffIcon(
                icon = RiffIcons.Check,
                tint = accent,
                modifier = Modifier.size(RiffRedesignCharts.menuTickIcon),
            )
        }
    }
}
