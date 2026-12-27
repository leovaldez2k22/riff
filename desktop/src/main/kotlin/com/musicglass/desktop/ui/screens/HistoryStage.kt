package com.musicglass.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.musicglass.data.Scopes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal enum class HistoryScopeTab(val label: String) {
    YouTubeMusic("YouTube Music"),
    OnThisPc("On this PC"),
    /** Feature 50: the account's own list, from every device. */
    AllDevices("All devices"),
}

internal enum class HistoryOriginKind {
    Album,
    Radio,
    Playlist,
    Automix,
    Search,
    Phone,
    Pc,
    Podcast,
}

internal enum class HistoryClearRange {
    LastHour,
    Today,
    Last7Days,
    All,
}

internal data class HistoryDaySummary(
    val date: LocalDate,
    val label: String,
    val timeLabel: String,
    val barFraction: Float, // 0f = empty day
    val topSong: SongItem? = null,
)

internal data class HistoryEntryRow(
    val key: String,
    val song: SongItem,
    val timeLabel: String,
    val repeatCount: Int = 1,
    val originKind: HistoryOriginKind? = null,
    val originLabel: String = "",
    val startedMs: Long = 0L,
)

internal data class HistoryDayGroup(
    val date: LocalDate,
    val heading: String,
    val metaLine: String,
    val searchDateLine: String,
    val entries: List<HistoryEntryRow>,
)

/** Optional deterministic fixture data for offscreen gallery rendering (null in production). */
internal data class HistoryFixtureData(
    val initialTab: HistoryScopeTab = HistoryScopeTab.YouTubeMusic,
    val initialQuery: String = "",
    val initialClearOpen: Boolean = false,
    val hoveredRowKey: String? = null,
    val ytTotalPlays: Int = 0,
    val pcTotalPlays: Int = 0,
    val ytDays: List<HistoryDaySummary> = emptyList(),
    val pcDays: List<HistoryDaySummary> = emptyList(),
    val ytGroups: List<HistoryDayGroup> = emptyList(),
    val pcGroups: List<HistoryDayGroup> = emptyList(),
    val searchGroups: List<HistoryDayGroup>? = null,
    val searchHitCount: Int? = null,
    val hasOlder: Boolean = true,
)

internal val LocalHistoryFixture = staticCompositionLocalOf<HistoryFixtureData?> { null }

/**
 * Redesign v2 History page (`docs/desktop/redesign-v2/15-history.html`, `LOCKED.md` "History"):
 * - Head: "History", mint lock privacy line ("n plays kept on this PC only · never sent anywhere" /
 *   "n plays of songs on this PC, kept on this PC only"), account picture.
 * - Toolbar: YouTube Music / On this PC scope pills (preserving D31 scope isolation), Search your history, Clear.
 * - 14-day listening strip (top cover, bar height, day name, duration, today lit pink, empty "—", click jumps to day).
 * - Plays grouped by day with DayDivider + Play this day, 60 dp rows (time, 44 cover with hover play, title + "×N",
 *   artist, origin icon/label when known, length, menu), Show older plays at foot.
 * - Search: "N plays match “query”", matches grouped by day with pink 2 dp underlines.
 * - Clear: frosted dialog with range options (The last hour, Today, The last 7 days, All N plays), Cancel, pink Clear.
 */
@Composable
internal fun HistoryStage(
    source: EncoreDataSource?,
    accountScope: String,
    accountState: AccountState,
    accountName: String?,
    avatarKey: String?,
    initialScope: String?,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
    fixtureOverride: HistoryFixtureData? = null,
) {
    val fixture = fixtureOverride ?: LocalHistoryFixture.current
    val scopeCoroutine = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var tab by remember(initialScope, fixture?.initialTab) {
        mutableStateOf(
            fixture?.initialTab ?: if (initialScope == Scopes.LOCAL) HistoryScopeTab.OnThisPc else HistoryScopeTab.YouTubeMusic,
        )
    }
    var query by remember(fixture?.initialQuery) { mutableStateOf(fixture?.initialQuery.orEmpty()) }
    var clearOpen by remember(fixture?.initialClearOpen) { mutableStateOf(fixture?.initialClearOpen ?: false) }
    var clearRange by remember { mutableStateOf(HistoryClearRange.All) }
    var activeDayIndex by remember(tab) { mutableIntStateOf(0) }
    val reloadGen = collectHostSlice(0) { it.historyEdits }
    /** J7: pages follow one another, so there is no end but the last play. [found] is the same for a search. */
    var loadedPage by remember(tab, accountScope, reloadGen) { mutableStateOf<ScopedHistoryPage?>(null) }
    var found by remember(tab, accountScope, reloadGen) { mutableStateOf<Pair<String, ScopedHistoryPage>?>(null) }
    var olderBusy by remember(tab, accountScope, reloadGen) { mutableStateOf(false) }
    var loadError by remember(tab, accountScope, reloadGen) { mutableStateOf<String?>(null) }

    val allDevices = tab == HistoryScopeTab.AllDevices
    val accountHost = LocalDesktopHost.current
    var accountDays by remember(accountScope, reloadGen) { mutableStateOf<List<Pair<String, List<SongItem>>>?>(null) }
    LaunchedEffect(allDevices, accountScope, reloadGen, accountHost) {
        if (!allDevices || accountHost == null || accountDays != null) return@LaunchedEffect
        try { accountDays = accountHost.accountHistory(); loadError = null }
        catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { loadError = "Your account's history could not be read" }
    }

    val targetScope = if (tab == HistoryScopeTab.OnThisPc) Scopes.LOCAL else accountScope

    LaunchedEffect(source, targetScope, reloadGen, fixture) {
        if (fixture != null || source == null || allDevices) return@LaunchedEffect
        try {
            loadedPage = source.scopedHistory(targetScope, offset = 0L, limit = HISTORY_PAGE)
            loadError = null
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            loadError = "Listening history could not be read"
        }
    }

    val isPc = tab == HistoryScopeTab.OnThisPc
    val totalPlays = remember(fixture, isPc, loadedPage, accountDays, allDevices) {
        when {
            allDevices -> accountDays.orEmpty().sumOf { it.second.size }
            fixture != null -> if (isPc) fixture.pcTotalPlays else fixture.ytTotalPlays
            else -> loadedPage?.totalPlays ?: 0
        }
    }
    val days = remember(fixture, isPc, loadedPage, allDevices) {
        when {
            allDevices -> emptyList()
            fixture != null -> if (isPc) fixture.pcDays else fixture.ytDays
            else -> build14DaySummaries(loadedPage)
        }
    }
    val allGroups = remember(fixture, isPc, loadedPage, accountDays, allDevices) {
        when {
            allDevices -> accountHistoryGroups(accountDays.orEmpty())
            fixture != null -> if (isPc) fixture.pcGroups else fixture.ytGroups
            else -> buildHistoryDayGroups(loadedPage?.rows.orEmpty(), isPc, loadedPage?.dailyTotalsMs.orEmpty())
        }
    }

    val trimmedQuery = query.trim()
    val searching = trimmedQuery.isNotEmpty()
    // J7: the search reads every kept play, not only the ones shown so far.
    LaunchedEffect(source, targetScope, reloadGen, fixture, trimmedQuery) {
        if (fixture != null || source == null || allDevices) return@LaunchedEffect
        if (trimmedQuery.isEmpty()) { found = null; return@LaunchedEffect }
        kotlinx.coroutines.delay(HISTORY_SEARCH_DELAY_MS)
        try {
            found = trimmedQuery to source.scopedHistory(targetScope, offset = 0L, limit = HISTORY_PAGE, query = trimmedQuery)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            loadError = "Listening history could not be read"
        }
    }
    val displayedGroups = remember(searching, trimmedQuery, allGroups, fixture, found) {
        if (!searching) allGroups
        else if (fixture == null && found != null) buildHistoryDayGroups(found?.second?.rows.orEmpty(), isPc)
        else if (fixture?.searchGroups != null && trimmedQuery.equals(fixture.initialQuery, ignoreCase = true)) {
            fixture.searchGroups
        } else {
            allGroups.mapNotNull { group ->
                val matches = group.entries.filter { entry ->
                    entry.song.title.contains(trimmedQuery, ignoreCase = true) ||
                        entry.song.artist.contains(trimmedQuery, ignoreCase = true) ||
                        entry.song.album.contains(trimmedQuery, ignoreCase = true) ||
                        entry.originLabel.contains(trimmedQuery, ignoreCase = true)
                }
                if (matches.isEmpty()) null else group.copy(entries = matches)
            }
        }
    }
    val searchHitCount = remember(searching, displayedGroups, fixture, trimmedQuery, found) {
        if (!searching) 0
        else if (fixture == null && found != null) found?.second?.totalPlays ?: 0
        else if (fixture?.searchHitCount != null && trimmedQuery.equals(fixture.initialQuery, ignoreCase = true)) {
            fixture.searchHitCount
        } else {
            displayedGroups.sumOf { g -> g.entries.sumOf { it.repeatCount.coerceAtLeast(1) } }
        }
    }
    val hasOlder = if (fixture != null) fixture.hasOlder && !isPc && !searching else if (searching) found?.second?.hasMore == true else loadedPage?.hasMore == true

    val toldTo = collectHostSlice(emptyList<String>()) { it.playsToldTo() }
    val subtitleText = remember(isPc, totalPlays, allDevices, accountDays, toldTo) {
        if (allDevices) return@remember if (accountDays == null) "Your YouTube Music account" else "${counted(totalPlays, "song")} from every device, as YouTube Music lists them"
        val count = formatHistoryCount(totalPlays)
        val word = if (totalPlays == 1) "play" else "plays"
        if (isPc) "$count $word of songs on this PC, kept on this PC only"
        else if (toldTo.isEmpty()) "$count $word kept on this PC only \u00b7 never sent anywhere"
        else "$count $word kept on this PC \u00b7 also told to ${toldTo.joinToString(" and ")}"
    }


    // Map each day date to its LazyColumn item index so clicking a 14-day tile jumps smoothly.
    val dayGroupItemIndex = remember(displayedGroups, searching) {
        val map = LinkedHashMap<LocalDate, Int>()
        var idx = 2 // 0 = header, 1 = toolbar
        if (!searching && days.isNotEmpty()) idx += 1 // 2 = 14-day strip
        if (searching) idx += 1 // 2 = hits line
        displayedGroups.forEach { g ->
            map[g.date] = idx
            idx += 1 + g.entries.size
        }
        map
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().testTag("history_stage")) {
        val stageWidth = maxWidth
        val compactStrip = stageWidth < RiffRedesignHistory.compactStripBreakpoint
        val compactRow = stageWidth < RiffRedesignHistory.compactRowBreakpoint

        RiffLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag("history_list"),
            contentPadding = PaddingValues(bottom = RiffRedesignHistory.listBottomClearance),
        ) {
            // 0: Header ("History" + mint lock privacy line + account avatar)
            item(key = "header") {
                HistoryHeader(
                    subtitle = subtitleText,
                    accountState = accountState,
                    accountName = accountName,
                    avatarKey = avatarKey,
                    onAccount = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings)) },
                )
            }

            // 1: Scope chips + Search your history + Clear
            item(key = "toolbar") {
                Spacer(Modifier.height(RiffRedesignHistory.bar2Top))
                HistoryToolbar(
                    selectedTab = tab,
                    tabs = if (accountState is AccountState.SignedIn) HistoryScopeTab.entries else HistoryScopeTab.entries - HistoryScopeTab.AllDevices,
                    query = query,
                    showCaret = fixture != null && searching,
                    compact = compactRow,
                    onSelectTab = {
                        tab = it
                        activeDayIndex = 0
                    },
                    onQueryChange = { query = it },
                    onClearQuery = { query = "" },
                    onOpenClearDialog = {
                        clearRange = HistoryClearRange.All
                        clearOpen = true
                    },
                )
            }

            // 2: 14-day strip (normal mode) OR Search hit count (search mode)
            if (!searching) {
                if (days.isNotEmpty()) {
                    item(key = "days-strip") {
                        Spacer(Modifier.height(RiffRedesignHistory.daysTop))
                        History14DayStrip(
                            days = days,
                            activeIndex = activeDayIndex,
                            compact = compactStrip,
                            onSelectDay = { idx, day ->
                                activeDayIndex = idx
                                dayGroupItemIndex[day.date]?.let { targetIdx ->
                                    scopeCoroutine.launch { listState.animateScrollToItem(targetIdx) }
                                }
                            },
                        )
                    }
                }
            } else {
                item(key = "search-hits") {
                    Spacer(Modifier.height(RiffRedesignHistory.hitsTop))
                    val verb = if (searchHitCount == 1) "play matches" else "plays match"
                    RiffText(
                        text = "${formatHistoryCount(searchHitCount)} $verb \u201c$trimmedQuery\u201d",
                        style = RiffRedesignHistory.hitsStyle,
                        color = RiffColors.muted,
                        tracked = false,
                        modifier = Modifier.testTag("history_search_hits"),
                    )
                }
            }

            if (loadError != null) {
                item(key = "error") {
                    Spacer(Modifier.height(RiffRedesignHistory.dayHeaderTop))
                    RiffText(loadError!!, style = RiffRedesignHistory.subtitleStyle, color = RiffColors.muted, tracked = false)
                }
            } else if (displayedGroups.isEmpty()) {
                item(key = "empty") {
                    Spacer(Modifier.height(RiffRedesignHistory.dayHeaderTop))
                    RiffText(
                        text = if (allDevices && accountDays == null) "Reading your account's history\u2026" else if (searching) "No plays match \u201c$trimmedQuery\u201d." else "No listening history yet.",
                        style = RiffRedesignHistory.subtitleStyle,
                        color = RiffColors.muted,
                        tracked = false,
                        modifier = Modifier.testTag("history_empty"),
                    )
                }
            } else {
                displayedGroups.forEachIndexed { gIdx, group ->
                    item(key = "dh:${group.date}:$gIdx") {
                        Spacer(Modifier.height(RiffRedesignHistory.dayHeaderTop))
                        HistoryDayDivider(
                            heading = group.heading,
                            meta = if (searching) group.searchDateLine else group.metaLine,
                            showPlayDay = !searching && group.entries.isNotEmpty(),
                            onPlayDay = {
                                val songs = group.entries.map { it.song }
                                if (songs.isNotEmpty()) dispatch(DesktopCommand.PlayCollection(songs, 0))
                            },
                        )
                    }
                    group.entries.forEachIndexed { eIdx, entry ->
                        val prevEntry = if (eIdx > 0) group.entries[eIdx - 1] else null
                        val forceHovered = fixture?.hoveredRowKey == entry.key
                        val prevForceHovered = prevEntry != null && fixture?.hoveredRowKey == prevEntry.key
                        item(key = "hr:${entry.key}") {
                            HistoryPlayRow(
                                entry = entry,
                                query = trimmedQuery,
                                showTopDivider = eIdx > 0 && !forceHovered && !prevForceHovered,
                                forceHovered = forceHovered,
                                compact = compactRow,
                                onPlay = { dispatch(DesktopCommand.PlayTrack(entry.song)) },
                                dispatch = dispatch,
                            )
                        }
                    }
                }
            }

            if (hasOlder) {
                item(key = "older") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = RiffRedesignHistory.olderTop),
                        contentAlignment = Alignment.Center,
                    ) {
                        val olderShape = RoundedCornerShape(RiffRedesignHistory.olderCorner)
                        Box(
                            Modifier
                                .width(RiffRedesignHistory.olderWidth)
                                .height(RiffRedesignHistory.olderHeight)
                                .clip(olderShape)
                                .border(
                                    RiffRedesignHistory.olderStroke,
                                    RiffColors.white.copy(alpha = RiffRedesignHistory.olderRimAlpha),
                                    olderShape,
                                )
                                .riffClickable(focusShape = olderShape, role = Role.Button, label = "Show older plays") {
                                    if (!olderBusy && source != null) scopeCoroutine.launch {
                                        olderBusy = true
                                        val asked = found?.first.orEmpty()
                                        val before = if (searching) found?.second else loadedPage
                                        try {
                                            if (before != null) {
                                                val next = source.scopedHistory(targetScope, before.rows.size.toLong(), HISTORY_PAGE, asked)
                                                val all = before.copy(rows = (before.rows + next.rows).distinctBy { it.key }, hasMore = next.hasMore, dailyTotalsMs = before.dailyTotalsMs + next.dailyTotalsMs)
                                                if (searching) { if (found?.second === before) found = asked to all }
                                                else if (loadedPage === before) loadedPage = all
                                            }
                                        } catch (cancel: CancellationException) {
                                            throw cancel
                                        } catch (_: Exception) {
                                            loadError = "Listening history could not be read"
                                        } finally {
                                            olderBusy = false
                                        }
                                    }
                                }
                                .testTag("history_show_older"),
                            contentAlignment = Alignment.Center,
                        ) {
                            RiffText("Show older plays", style = RiffRedesignHistory.olderStyle, color = RiffColors.white, tracked = false)
                        }
                    }
                }
            }
        }

        // Row action menu popup.

        // Clear history frosted dialog (15-history-clear.png).
        if (clearOpen) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val bleedLeft = RiffRedesignShell.contentLeft.toPx()
                        val bleedRight = RiffRedesignShell.edge.toPx()
                        drawRect(
                            color = Color.Black.copy(alpha = RiffRedesignHistory.dialogDimmerAlpha),
                            topLeft = Offset(-bleedLeft, 0f),
                            size = Size(size.width + bleedLeft + bleedRight, size.height),
                        )
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { clearOpen = false },
                    )
                    .testTag("history_clear_dimmer"),
            )
            HistoryClearDialogPopup(
                isPc = isPc,
                totalPlays = totalPlays,
                selectedRange = clearRange,
                onSelectRange = { clearRange = it },
                onCancel = { clearOpen = false },
                onConfirm = {
                    clearOpen = false
                    val sinceMs = clearRangeCutoffMs(clearRange)
                    dispatch(DesktopCommand.ClearHistoryRange(targetScope, sinceMs))
                },
            )
        }
    }
}

@Composable
private fun HistoryHeader(
    subtitle: String,
    accountState: AccountState,
    accountName: String?,
    avatarKey: String?,
    onAccount: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = RiffRedesignShell.topRowMarginTop)
            .height(RiffRedesignShell.topRowHeight)
            .testTag("history_header"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(RiffRedesignShell.fullFraction)
                .wrapContentHeight(unbounded = true),
        ) {
            RiffText(
                text = "History",
                style = RiffRedesignShell.pageTitleStyle,
                color = RiffColors.white,
                tracked = false,
                isPageTitle = true,
                modifier = Modifier.pageTitleFocus(),
            )
            Spacer(Modifier.height(RiffRedesignHistory.subtitleTop))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignHistory.subtitleGap),
            ) {
                RiffIcon(
                    icon = RiffIcons.Lock,
                    tint = RiffRedesignColors.mint,
                    modifier = Modifier.size(RiffRedesignHistory.lockIcon),
                )
                RiffText(
                    text = subtitle,
                    style = RiffRedesignHistory.subtitleStyle,
                    color = RiffColors.muted,
                    tracked = false,
                    maxLines = 1,
                    modifier = Modifier.testTag("history_privacy_subtitle"),
                )
            }
        }

        val accent = LocalAccent.current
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
                account = accountState,
                accountName = accountName,
                accountColor = accent,
                avatarKey = avatarKey,
                onClick = onAccount,
                size = RiffRedesignShell.avatarSize,
            )
        }
    }
}

@Composable
private fun HistoryToolbar(
    selectedTab: HistoryScopeTab,
    query: String,
    tabs: List<HistoryScopeTab>,
    showCaret: Boolean,
    compact: Boolean,
    onSelectTab: (HistoryScopeTab) -> Unit,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onOpenClearDialog: () -> Unit,
) {
    val accent = LocalAccent.current
    val pillShape = RoundedCornerShape(RiffRedesignHistory.pillCorner)
    val findShape = RoundedCornerShape(RiffRedesignHistory.findCorner)
    val clearShape = RoundedCornerShape(RiffRedesignHistory.clearCorner)
    val activeSearch = query.isNotEmpty()

    Row(
        Modifier.fillMaxWidth().testTag("history_toolbar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignHistory.bar2Gap),
    ) {
        tabs.forEach { item ->
            val on = item == selectedTab
            Box(
                Modifier
                    .height(RiffRedesignHistory.pillHeight)
                    .clip(pillShape)
                    .background(if (on) RiffColors.white else RiffPageColour.button)
                    .then(
                        if (on) Modifier
                        else Modifier.border(
                            RiffRedesignShell.hairline,
                            RiffColors.white.copy(alpha = RiffRedesignHistory.pillRimAlpha),
                            pillShape,
                        ),
                    )
                    .riffClickable(focusShape = pillShape, role = Role.Tab, label = item.label) { onSelectTab(item) }
                    .semantics { selected = on; role = Role.Tab }
                    .padding(horizontal = RiffRedesignHistory.pillPadX)
                    .testTag("history_scope:${item.name.lowercase(Locale.ROOT)}"),
                contentAlignment = Alignment.Center,
            ) {
                RiffText(
                    text = item.label,
                    style = RiffRedesignHistory.pillStyle,
                    color = if (on) Color.Black else RiffColors.white,
                    tracked = false,
                )
            }
        }

        Spacer(Modifier.weight(RiffRedesignShell.fullFraction))

        Row(
            Modifier
                .then(
                    if (compact) Modifier.widthIn(max = RiffRedesignHistory.findWidth).weight(1.4f, fill = false)
                    else Modifier.width(RiffRedesignHistory.findWidth),
                )
                .height(RiffRedesignHistory.findHeight)
                .clip(findShape)
                .background(if (activeSearch) RiffColors.white.copy(alpha = RiffRedesignHistory.findActiveBgAlpha) else Color.Transparent)
                .border(
                    RiffRedesignHistory.findStroke,
                    RiffColors.white.copy(
                        alpha = if (activeSearch) RiffRedesignHistory.findActiveRimAlpha else RiffRedesignHistory.findRimAlpha,
                    ),
                    findShape,
                )
                .padding(start = RiffRedesignHistory.findStartPad, end = RiffRedesignHistory.findEndPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignHistory.findGap),
        ) {
            RiffIcon(
                icon = RiffIcons.Search,
                tint = if (activeSearch) RiffColors.white else RiffColors.white.copy(alpha = RiffRedesignHistory.findPlaceholderAlpha),
                modifier = Modifier.size(RiffRedesignHistory.findIcon),
            )
            Box(Modifier.weight(RiffRedesignShell.fullFraction), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    RiffText(
                        text = "Search your history",
                        style = RiffRedesignHistory.findStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignHistory.findPlaceholderAlpha),
                        tracked = false,
                        maxLines = 1,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = RiffRedesignHistory.findStyle.copy(color = RiffColors.white),
                        cursorBrush = SolidColor(accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        modifier = Modifier
                            .then(if (showCaret) Modifier.width(IntrinsicSize.Min) else Modifier.fillMaxWidth())
                            .riffTypingField()
                            .testTag("history_search_field")
                            .semantics { contentDescription = "Search your history" },
                    )
                    if (showCaret) {
                        Box(
                            Modifier
                                .width(RiffRedesignHistory.findCaretWidth)
                                .height(RiffRedesignHistory.findCaretHeight)
                                .background(accent),
                        )
                    }
                }
            }
            if (activeSearch) {
                Box(
                    Modifier
                        .size(RiffRedesignHistory.findCloseSize)
                        .clip(CircleShape)
                        .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Clear search", onClick = onClearQuery)
                        .testTag("history_search_clear"),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(RiffIcons.Close, tint = RiffColors.muted, modifier = Modifier.size(RiffRedesignHistory.findCloseIcon))
                }
            }
        }

        // Riff cannot clear the account's own list, so there is nothing to press there.
        if (selectedTab != HistoryScopeTab.AllDevices) Box(
            Modifier
                .padding(start = RiffRedesignHistory.clearStartMargin)
                .height(RiffRedesignHistory.clearHeight)
                .clip(clearShape)
                .riffClickable(focusShape = clearShape, role = Role.Button, label = "Clear history", onClick = onOpenClearDialog)
                .padding(horizontal = RiffRedesignHistory.clearPadX)
                .testTag("history_clear_button"),
            contentAlignment = Alignment.Center,
        ) {
            RiffText("Clear", style = RiffRedesignHistory.clearStyle, color = RiffColors.muted, tracked = false)
        }
    }
}

@Composable
private fun History14DayStrip(
    days: List<HistoryDaySummary>,
    activeIndex: Int,
    compact: Boolean,
    onSelectDay: (Int, HistoryDaySummary) -> Unit,
) {
    val accent = LocalAccent.current
    val dayShape = RoundedCornerShape(RiffRedesignHistory.dayCorner)
    val coverShape = RoundedCornerShape(RiffRedesignHistory.dayCoverCorner)
    val barShape = RoundedCornerShape(
        topStart = RiffRedesignHistory.dayBarTopCorner,
        topEnd = RiffRedesignHistory.dayBarTopCorner,
        bottomStart = RiffRedesignHistory.dayBarBottomCorner,
        bottomEnd = RiffRedesignHistory.dayBarBottomCorner,
    )
    val visibleDays = if (compact) days.take(7) else days.take(14)

    Row(
        Modifier.fillMaxWidth().testTag("history_14_days"),
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignHistory.daysGap),
        verticalAlignment = Alignment.Bottom,
    ) {
        visibleDays.forEachIndexed { idx, day ->
            val on = idx == activeIndex
            val emptyDay = day.barFraction <= 0f
            val barHeight = maxOf(RiffRedesignHistory.dayBarMinHeight, RiffRedesignHistory.dayBarMaxHeight * day.barFraction.coerceIn(0f, 1f))
            val barColor = when {
                on -> accent
                emptyDay -> RiffColors.white.copy(alpha = RiffRedesignHistory.dayBarEmptyAlpha)
                else -> RiffColors.white.copy(alpha = RiffRedesignHistory.dayBarMutedAlpha)
            }

            Column(
                Modifier
                    .weight(RiffRedesignShell.fullFraction)
                    .clip(dayShape)
                    .then(
                        if (on) {
                            Modifier
                                .background(RiffColors.white.copy(alpha = RiffRedesignHistory.dayActiveBgAlpha))
                                .border(
                                    RiffRedesignShell.hairline,
                                    RiffColors.white.copy(alpha = RiffRedesignHistory.dayActiveRimAlpha),
                                    dayShape,
                                )
                        } else Modifier,
                    )
                    .riffClickable(
                        focusShape = dayShape,
                        role = Role.Button,
                        label = "${day.label}, ${day.timeLabel.ifBlank { "no plays" }}",
                    ) { onSelectDay(idx, day) }
                    .padding(
                        start = RiffRedesignHistory.dayPadX,
                        end = RiffRedesignHistory.dayPadX,
                        top = RiffRedesignHistory.dayPadTop,
                        bottom = RiffRedesignHistory.dayPadBottom,
                    )
                    .testTag("history_day:$idx"),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(RiffRedesignHistory.dayCoverSize)
                        .clip(coverShape)
                        .then(
                            if (day.topSong == null) {
                                Modifier
                                    .background(RiffColors.white.copy(alpha = RiffRedesignHistory.dayEmptyCoverBgAlpha))
                                    .border(
                                        RiffRedesignShell.hairline,
                                        RiffColors.white.copy(alpha = RiffRedesignHistory.dayEmptyCoverRimAlpha),
                                        coverShape,
                                    )
                            } else {
                                Modifier
                                    .background(RiffPageColour.slot)
                                    .trackArtwork(day.topSong, requestPixels = 112)
                            },
                        ),
                )
                Spacer(Modifier.height(RiffRedesignHistory.dayBarTop))
                Box(
                    Modifier.height(RiffRedesignHistory.dayBarMaxHeight),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        Modifier
                            .width(RiffRedesignHistory.dayBarWidth)
                            .height(barHeight)
                            .clip(barShape)
                            .background(barColor),
                    )
                }
                Spacer(Modifier.height(RiffRedesignHistory.dayLabelTop))
                RiffText(
                    text = day.label,
                    style = RiffRedesignHistory.dayLabelStyle,
                    color = if (on) accent else RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                )
                RiffText(
                    text = day.timeLabel.ifBlank { "\u2014" },
                    style = RiffRedesignHistory.dayTimeStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignHistory.dayTimeAlpha),
                    tracked = false,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun HistoryDayDivider(
    heading: String,
    meta: String,
    showPlayDay: Boolean,
    onPlayDay: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignHistory.dayHeaderHeight)
            .drawBehind {
                drawLine(
                    color = RiffColors.white.copy(alpha = RiffRedesignHistory.dayHeaderBorderAlpha),
                    start = Offset(0f, size.height),
                    end = Offset(size.width, size.height),
                    strokeWidth = RiffRedesignShell.hairline.toPx(),
                )
            }
            .testTag("history_day_header:$heading"),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignHistory.dayHeaderGap),
    ) {
        Row(
            Modifier.weight(RiffRedesignShell.fullFraction),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignHistory.dayHeaderGap),
        ) {
            RiffText(
                text = heading,
                style = RiffRedesignHistory.dayHeadingStyle,
                color = RiffColors.white,
                tracked = false,
                modifier = Modifier.alignByBaseline(),
            )
            RiffText(
                text = meta,
                style = RiffRedesignHistory.dayMetaStyle,
                color = RiffColors.muted,
                tracked = false,
                maxLines = 1,
                modifier = Modifier.alignByBaseline(),
            )
        }
        if (showPlayDay) {
            Row(
                Modifier
                    .align(Alignment.CenterVertically)
                    .riffClickable(role = Role.Button, label = "Play $heading", onClick = onPlayDay)
                    .testTag("history_play_day:$heading"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignHistory.playDayGap),
            ) {
                RiffIcon(
                    icon = RiffIcons.Play,
                    tint = RiffColors.white.copy(alpha = RiffRedesignHistory.playDayAlpha),
                    modifier = Modifier.size(RiffRedesignHistory.playDayIcon),
                )
                RiffText(
                    text = "Play this day",
                    style = RiffRedesignHistory.playDayStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignHistory.playDayAlpha),
                    tracked = false,
                )
            }
        }
    }
}

@Composable
private fun HistoryPlayRow(
    entry: HistoryEntryRow,
    query: String,
    showTopDivider: Boolean,
    forceHovered: Boolean,
    compact: Boolean,
    onPlay: () -> Unit,
    dispatch: HostCommandSink,
) {
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val hoveredState by interaction.collectIsHoveredAsState()
    val hovered = hoveredState || forceHovered
    val rowShape = RoundedCornerShape(RiffRedesignHistory.rowCorner)
    val coverShape = RoundedCornerShape(RiffRedesignHistory.coverCorner)
    val repeatShape = RoundedCornerShape(RiffRedesignHistory.repeatCorner)

    SongRowFrame(entry.song, dispatch, onPlay, key = entry.key, shape = rowShape) { row ->
    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignHistory.rowHeight)
            .drawBehind {
                if (showTopDivider && !hovered) {
                    drawLine(
                        color = RiffColors.white.copy(alpha = RiffRedesignHistory.rowDividerAlpha),
                        start = Offset(RiffRedesignHistory.rowDividerStart.toPx(), 0f),
                        end = Offset(size.width - RiffRedesignHistory.rowPadX.toPx(), 0f),
                        strokeWidth = RiffRedesignShell.hairline.toPx(),
                    )
                }
            }
            .clip(rowShape)
            .then(row.fading(if (hovered) RiffColors.white.copy(alpha = RiffRedesignHistory.rowHoverBgAlpha) else Color.Transparent))
            .hoverable(interaction)
            .then(row.touch)
            .padding(horizontal = RiffRedesignHistory.rowPadX)
            .testTag("history_row:${entry.key}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignHistory.rowGap),
    ) {
        Box(Modifier.width(RiffRedesignHistory.colTimeWidth)) {
            RiffText(
                text = entry.timeLabel,
                style = RiffRedesignHistory.rowTimeStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignHistory.rowTimeAlpha),
                tracked = false,
                maxLines = 1,
            )
        }

        Box(
            Modifier
                .size(RiffRedesignHistory.coverSize)
                .clip(coverShape)
                .background(RiffPageColour.slot),
        ) {
            Box(Modifier.fillMaxSize().trackArtwork(entry.song, requestPixels = 96))
            if (hovered) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = RiffRedesignHistory.hoverScrimAlpha)),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(RiffIcons.Play, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignHistory.hoverPlayIcon))
                }
            }
        }

        Column(if (compact) Modifier.weight(1.4f) else Modifier.width(RiffRedesignHistory.colTitleWidth)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignHistory.repeatGap),
            ) {
                HighlightedText(
                    text = entry.song.title,
                    query = query,
                    style = RiffRedesignHistory.rowTitleStyle.copy(color = RiffColors.white),
                    highlightColor = accent,
                    modifier = Modifier.weight(RiffRedesignShell.fullFraction, fill = false),
                )
                if (entry.repeatCount > 1) {
                    Box(
                        Modifier
                            .clip(repeatShape)
                            .background(RiffColors.white.copy(alpha = RiffRedesignHistory.repeatBgAlpha))
                            .padding(horizontal = RiffRedesignHistory.repeatPadX, vertical = RiffRedesignHistory.repeatPadY),
                    ) {
                        RiffText(
                            text = "\u00d7${entry.repeatCount}",
                            style = RiffRedesignHistory.repeatBadgeStyle,
                            color = RiffColors.muted,
                            tracked = false,
                        )
                    }
                }
            }
            val artistColor = RiffColors.white.copy(alpha = RiffRedesignHistory.rowArtistAlpha)
            // While searching, the found letters are marked; otherwise the singers are links.
            if (query.isBlank()) SongLine(entry.song, dispatch, RiffRedesignHistory.rowArtistStyle, artistColor)
            else HighlightedText(text = entry.song.artist, query = query, style = RiffRedesignHistory.rowArtistStyle.copy(color = artistColor), highlightColor = accent)
        }

        // Origin column (hidden when origin is unknown per §8).
        Row(
            Modifier.weight(RiffRedesignShell.fullFraction),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignHistory.fromGap),
        ) {
            if (entry.originLabel.isNotBlank() && entry.originKind != null) {
                RiffIcon(
                    icon = originIconFor(entry.originKind),
                    tint = RiffColors.white.copy(alpha = RiffRedesignHistory.fromIconAlpha),
                    modifier = Modifier.size(RiffRedesignHistory.fromIcon),
                )
                HighlightedText(
                    text = entry.originLabel,
                    query = query,
                    style = RiffRedesignHistory.rowFromStyle.copy(color = RiffColors.white.copy(alpha = RiffRedesignHistory.fromTextAlpha)),
                    highlightColor = accent,
                )
            }
        }

        Box(Modifier.width(RiffRedesignHistory.colLenWidth), contentAlignment = Alignment.CenterEnd) {
            RiffText(
                text = if (entry.song.durationMs > 0) formatDuration(entry.song.durationMs) else "",
                style = RiffRedesignHistory.rowLenStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignHistory.rowTimeAlpha),
                tracked = false,
                maxLines = 1,
            )
        }

        SongRowMore(row, RiffRedesignHistory.colMoreWidth, RiffRedesignHistory.moreIcon, RiffColors.white.copy(alpha = RiffRedesignHistory.rowMoreAlpha))
    }
}
}

@Composable
private fun HighlightedText(
    text: String,
    query: String,
    style: TextStyle,
    highlightColor: Color,
    modifier: Modifier = Modifier,
) {
    var layout by remember(text, query) { mutableStateOf<TextLayoutResult?>(null) }
    val matchRange = remember(text, query) {
        if (query.isBlank()) null
        else {
            val idx = text.indexOf(query, ignoreCase = true)
            if (idx >= 0) idx until (idx + query.length) else null
        }
    }
    BasicText(
        text = text,
        style = style,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layout = it },
        modifier = modifier.drawWithContent {
            drawContent()
            val range = matchRange ?: return@drawWithContent
            val res = layout ?: return@drawWithContent
            if (range.first < text.length && range.last < text.length) {
                val startBox = res.getBoundingBox(range.first)
                val endBox = res.getBoundingBox(range.last)
                val y = startBox.bottom + RiffRedesignHistory.markUnderlineOffset.toPx()
                drawLine(
                    color = highlightColor,
                    start = Offset(startBox.left, y),
                    end = Offset(endBox.right, y),
                    strokeWidth = RiffRedesignHistory.markUnderlineWidth.toPx(),
                )
            }
        },
    )
}

@Composable
private fun HistoryClearDialogPopup(
    isPc: Boolean,
    totalPlays: Int,
    selectedRange: HistoryClearRange,
    onSelectRange: (HistoryClearRange) -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val accent = LocalAccent.current
    val provider = remember {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val x = ((windowSize.width - popupContentSize.width) / 2).coerceAtLeast(0)
                // 15-history.html .dialog: top: 50%; transform: translate(-50%, -55%)
                val y = ((windowSize.height * 0.50f) - (popupContentSize.height * 0.55f)).toInt()
                    .coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
                return IntOffset(x, y)
            }
        }
    }

    val shape = RoundedCornerShape(RiffRedesignHistory.dialogCorner)
    val optShape = RoundedCornerShape(RiffRedesignHistory.dialogOptCorner)
    val btnShape = RoundedCornerShape(RiffRedesignHistory.dialogBtnCorner)

    val heading = if (isPc) "Clear On this PC history?" else "Clear YouTube Music history?"
    val body = if (isPc) {
        "This removes the plays Riff kept for songs on this PC. Encore's numbers start again from what is left. Your YouTube Music history stays untouched."
    } else {
        "This removes the plays Riff kept for this account on this PC. Encore's numbers start again from what is left. Your history on YouTube itself is not touched, and plays of songs on this PC stay."
    }
    val options = listOf(
        HistoryClearRange.LastHour to "The last hour",
        HistoryClearRange.Today to "Today",
        HistoryClearRange.Last7Days to "The last 7 days",
        HistoryClearRange.All to "All ${formatHistoryCount(totalPlays)} plays",
    )

    EscapeLayer(onEscape = onCancel)
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onCancel,
        properties = PopupProperties(focusable = true),
    ) {
        Column(
            Modifier
                .comesAndGoes(MENU_FROM_END)
                .width(RiffRedesignHistory.dialogWidth)
                .riffGlass(
                    role = RiffGlassRole.Popup,
                    shape = shape,
                    tint = RiffRedesignHistory.dialogSurface.copy(alpha = RiffRedesignHistory.dialogBgAlpha),
                )
                .border(
                    RiffRedesignShell.hairline,
                    RiffColors.white.copy(alpha = RiffRedesignHistory.dialogRimAlpha),
                    shape,
                )
                .padding(
                    start = RiffRedesignHistory.dialogPadX,
                    end = RiffRedesignHistory.dialogPadX,
                    top = RiffRedesignHistory.dialogPadTop,
                    bottom = RiffRedesignHistory.dialogPadBottom,
                )
                .testTag("history_clear_dialog"),
        ) {
            RiffText(heading, style = RiffRedesignHistory.dialogTitleStyle, color = RiffColors.white, tracked = false, maxLines = 2)
            Spacer(Modifier.height(RiffRedesignHistory.dialogBodyTop))
            RiffText(
                text = body,
                style = RiffRedesignHistory.dialogBodyStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignHistory.dialogBodyAlpha),
                tracked = false,
                maxLines = 5,
            )
            Spacer(Modifier.height(RiffRedesignHistory.dialogOptsTop))
            Column(verticalArrangement = Arrangement.spacedBy(RiffRedesignHistory.dialogOptsGap)) {
                options.forEach { (range, label) ->
                    val on = range == selectedRange
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(RiffRedesignHistory.dialogOptHeight)
                            .clip(optShape)
                            .background(if (on) RiffColors.white.copy(alpha = RiffRedesignHistory.dialogOptActiveBgAlpha) else Color.Transparent)
                            .riffClickable(focusShape = optShape, role = Role.RadioButton, label = label) { onSelectRange(range) }
                            .semantics { selected = on; role = Role.RadioButton }
                            .padding(horizontal = RiffRedesignHistory.dialogOptPadX)
                            .testTag("history_clear_opt:${range.name.lowercase(Locale.ROOT)}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignHistory.dialogOptGap),
                    ) {
                        Canvas(Modifier.size(RiffRedesignHistory.dialogRadioSize)) {
                            val strokePx = if (on) RiffRedesignHistory.dialogRadioSelectedStroke.toPx() else RiffRedesignHistory.dialogRadioStroke.toPx()
                            val color = if (on) accent else RiffColors.white.copy(alpha = RiffRedesignHistory.dialogRadioRimAlpha)
                            drawCircle(
                                color = color,
                                radius = (size.minDimension - strokePx) / 2f,
                                style = Stroke(width = strokePx),
                            )
                        }
                        RiffText(label, style = RiffRedesignHistory.dialogOptStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(RiffRedesignHistory.dialogBtnsTop))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignHistory.dialogBtnsGap, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .height(RiffRedesignHistory.dialogBtnHeight)
                        .clip(btnShape)
                        .riffClickable(focusShape = btnShape, role = Role.Button, label = "Cancel", onClick = onCancel)
                        .padding(horizontal = RiffRedesignHistory.dialogBtnPadX)
                        .testTag("history_clear_cancel"),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText("Cancel", style = RiffRedesignHistory.dialogBtnStyle, color = RiffColors.white, tracked = false)
                }
                Box(
                    Modifier
                        .height(RiffRedesignHistory.dialogBtnHeight)
                        .clip(btnShape)
                        .riffClickable(focusShape = btnShape, role = Role.Button, label = "Confirm clear history", onClick = onConfirm)
                        .padding(horizontal = RiffRedesignHistory.dialogBtnPadX)
                        .testTag("history_clear_confirm"),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText("Clear", style = RiffRedesignHistory.dialogBtnStyle, color = accent, tracked = false)
                }
            }
        }
    }
}

private fun originIconFor(kind: HistoryOriginKind): ImageVector = when (kind) {
    HistoryOriginKind.Album -> RiffIcons.AlbumDisc
    HistoryOriginKind.Radio -> RiffIcons.Radio
    HistoryOriginKind.Playlist -> RiffIcons.LibraryList
    HistoryOriginKind.Automix -> RiffIcons.Shuffle
    HistoryOriginKind.Search -> RiffIcons.Search
    HistoryOriginKind.Phone -> RiffIcons.Phone
    HistoryOriginKind.Pc -> RiffIcons.Computer
    HistoryOriginKind.Podcast -> RiffIcons.Podcasts
}

internal fun clearRangeCutoffMs(range: HistoryClearRange, nowMs: Long = System.currentTimeMillis()): Long? = when (range) {
    HistoryClearRange.LastHour -> nowMs - 3_600_000L
    HistoryClearRange.Today -> LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    HistoryClearRange.Last7Days -> LocalDate.now().minusDays(6).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    HistoryClearRange.All -> null
}

private fun formatHistoryCount(n: Int): String = NumberFormat.getIntegerInstance(Locale.US).format(n)

private fun formatShortDuration(ms: Long): String {
    if (ms <= 0L) return ""
    val mins = (ms / 60_000L).coerceAtLeast(1L)
    val h = mins / 60L
    val m = mins % 60L
    return if (h > 0L) "$h h %02d".format(Locale.US, m) else "$m m"
}

private fun formatDayDuration(ms: Long): String {
    if (ms <= 0L) return ""
    val mins = (ms / 60_000L).coerceAtLeast(1L)
    val h = mins / 60L
    val m = mins % 60L
    return if (h > 0L) "$h h %02d m".format(Locale.US, m) else "$m m"
}

private fun build14DaySummaries(page: ScopedHistoryPage?): List<HistoryDaySummary> {
    if (page == null) return emptyList()
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    val dayFmt = DateTimeFormatter.ofPattern("EEE d", Locale.ENGLISH)

    val topSongByDate = HashMap<LocalDate, SongItem>()
    val fallbackMsByDate = HashMap<LocalDate, Long>()
    page.rows.forEach { row ->
        val d = Instant.ofEpochMilli(row.startedMs).atZone(zone).toLocalDate()
        topSongByDate.putIfAbsent(d, row.song)
        fallbackMsByDate[d] = (fallbackMsByDate[d] ?: 0L) + row.song.durationMs.coerceAtLeast(60_000L)
    }

    val msByDay = (0 until 14).map { offset ->
        val d = today.minusDays(offset.toLong())
        val ms = page.dailyTotalsMs[d.toString()] ?: fallbackMsByDate[d] ?: 0L
        d to ms
    }
    val maxMs = msByDay.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L

    return msByDay.mapIndexed { idx, (d, ms) ->
        HistoryDaySummary(
            date = d,
            label = if (idx == 0) "Today" else d.format(dayFmt),
            timeLabel = if (ms > 0L) formatShortDuration(ms) else "",
            barFraction = if (ms > 0L) (ms.toFloat() / maxMs.toFloat()).coerceIn(0.05f, 1f) else 0f,
            topSong = topSongByDate[d],
        )
    }
}

/** The account's days as the page shows its own: YouTube names them ("Today", "This week") and tells no times. */
internal fun accountHistoryGroups(days: List<Pair<String, List<SongItem>>>): List<HistoryDayGroup> = days.mapIndexed { i, (title, songs) ->
    HistoryDayGroup(date = LocalDate.EPOCH.minusDays(i.toLong()), heading = title, metaLine = counted(songs.size, "song"), searchDateLine = title,
        entries = songs.mapIndexed { at, song ->
            val (kind, label) = deriveHistoryOrigin(song, false)
            HistoryEntryRow(key = "account:$i:$at", song = song, timeLabel = "", repeatCount = 1, originKind = kind, originLabel = label, startedMs = 0L)
        })
}

/** [heardMs] is the time heard on each day; without it (a search) no time is shown, as a day's songs were seldom all heard to the end. */
internal fun buildHistoryDayGroups(rows: List<HistorySelectionRow>, isPc: Boolean, heardMs: Map<String, Long> = emptyMap()): List<HistoryDayGroup> {
    if (rows.isEmpty()) return emptyList()
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
    val fullDateFmt = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
    val shortDateFmt = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)

    val byDate = rows.groupBy { Instant.ofEpochMilli(it.startedMs).atZone(zone).toLocalDate() }
    return byDate.entries.sortedByDescending { it.key }.map { (date, dayRows) ->
        val heading = when (date) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
        }
        val dateText = if (date == today || date == today.minusDays(1)) date.format(fullDateFmt) else date.format(shortDateFmt)
        val metaParts = buildList {
            add(dateText)
            add(counted(dayRows.size, "play"))
            val dur = formatDayDuration(heardMs[date.toString()] ?: 0L)
            if (dur.isNotBlank()) add(dur)
        }

        // Collapse consecutive plays of the same song into "×N" badge (LOCKED.md "History").
        val entries = mutableListOf<HistoryEntryRow>()
        for (row in dayRows) {
            val prev = entries.lastOrNull()
            if (prev != null && prev.song.id == row.song.id && prev.song.title == row.song.title) {
                entries[entries.lastIndex] = prev.copy(repeatCount = prev.repeatCount + 1)
            } else {
                val t = Instant.ofEpochMilli(row.startedMs).atZone(zone).format(timeFmt)
                val (oKind, oLabel) = deriveHistoryOrigin(row.song, isPc)
                entries += HistoryEntryRow(
                    key = row.key,
                    song = row.song,
                    timeLabel = t,
                    repeatCount = 1,
                    originKind = oKind,
                    originLabel = oLabel,
                    startedMs = row.startedMs,
                )
            }
        }
        HistoryDayGroup(
            date = date,
            heading = heading,
            metaLine = metaParts.joinToString(" \u00b7 "),
            searchDateLine = dateText,
            entries = entries,
        )
    }
}

private fun deriveHistoryOrigin(song: SongItem, isPc: Boolean): Pair<HistoryOriginKind?, String> {
    if (isPc) {
        val folder = runCatching { File(song.playbackSource).parent }.getOrNull().orEmpty()
        val parts = listOf(folder, song.album).filter { it.isNotBlank() }
        return if (parts.isNotEmpty()) HistoryOriginKind.Pc to parts.joinToString(" \u00b7 ") else null to ""
    }
    return if (song.album.isNotBlank()) HistoryOriginKind.Album to "Album \u00b7 ${song.album}" else null to ""
}

/** One page of plays; "Show older plays" adds the next. */
private const val HISTORY_PAGE = 200
/** A search waits for the typing to rest. */
private const val HISTORY_SEARCH_DELAY_MS = 150L
