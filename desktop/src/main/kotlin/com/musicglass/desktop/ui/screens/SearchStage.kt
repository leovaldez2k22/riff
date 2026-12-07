package com.musicglass.desktop

import com.musicglass.data.RecentSearchRecord
import com.musicglass.data.RecentSearchRepository
import com.musicglass.data.Scopes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class SearchResultSort(val label:String){Relevance("Relevance"),Title("Title")}
internal data class SortedSearchResults(val top:ProviderHomeCard?,val cards:List<ProviderHomeCard>,val songs:List<SongItem>)
/** Task 13.14 (D36b): Android CatalogScreens sort rule — Title drops the top result and sorts by title. */
internal fun sortSearchResults(sort:SearchResultSort,top:ProviderHomeCard?,cards:List<ProviderHomeCard>,songs:List<SongItem>):SortedSearchResults=when(sort){
    SearchResultSort.Relevance->SortedSearchResults(top,cards,songs)
    SearchResultSort.Title->SortedSearchResults(null,cards.sortedBy{it.title.lowercase()},songs.sortedBy{it.title.lowercase()})
}
internal data class SearchScreenState(
    val query: String,
    val catalog: DesktopCatalog,
    val suggestions: SearchSuggestions,
    val recent: List<String>,
    val status: String?,
    val top: ProviderHomeCard?,
    val cards: List<ProviderHomeCard>,
    val mode: SearchMode = SearchMode.Catalog,
    val lyricHits: List<LyricsSearchHit> = emptyList(),
    val updating: Boolean = false,
    val matches: List<SongItem> = catalog.searchResults,
    val moods: List<HomeMood> = emptyList(),
    val account: AccountState = AccountState.SignedOut,
    val accountName: String? = null,
    val avatarKey: String? = null,
    val exploreMoods: List<ExploreMoodTile> = emptyList(),
    val newReleases: List<ProviderHomeCard> = emptyList(),
    val charts: ChartsData = ChartsData(),
    val chartsCountry: String = DEFAULT_CHARTS_COUNTRY,
    val playingTrackId: String = "",
)

/** YouTube Music's search kinds in the locked order (`LOCKED.md` "Search", `02-search.html`). */
internal val SEARCH_KIND_PILLS = listOf("All", "Songs", "Videos", "Albums", "Artists", "Playlists", "Podcasts")

/**
 * Redesign v2 Search page (`LOCKED.md` "Search", `02-search.html`):
 * - `PageTitleRow("Search")` with account picture at top right.
 * - 960 dp glass search field at the top of the page (Ctrl+K focuses it).
 * - Kind pills (`All..Podcasts`) + vertical divider + `Lyrics in downloads`.
 * - Before typing: Recent finds beside Recent searches, Moods & genres grid, New releases, and Charts.
 * - Keeps the app's Dark glow, never a cover wash ([SEARCH_USES_COVER_BACKGROUND]).
 */
@Composable
internal fun SearchPage(
    state: SearchScreenState,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
    recents: RecentSearchRepository? = LocalRecentSearches.current,
    searchFocus: FocusRequester = remember { FocusRequester() },
    focusGeneration: Int = 0,
) {
    LaunchedEffect(focusGeneration) {
        if (focusGeneration > 0) {
            withFrameNanos {}
            runCatching { searchFocus.requestFocus() }
        }
    }
    LaunchedEffect(Unit) {
        if (state.exploreMoods.isEmpty() && state.newReleases.isEmpty()) {
            dispatch(DesktopCommand.LoadExplore)
        }
    }
    ProvidePageGround(PageGroundSpec.DarkGlow)
    val showTypingLanding = state.mode == SearchMode.Catalog && (
        state.query.isBlank() ||
            (state.updating && state.cards.isEmpty() && state.matches.isEmpty() && state.top == null && !state.suggestions.isEmpty)
        )
    if (showTypingLanding) {
        SearchLanding(state, dispatch, recents, searchFocus, modifier.fillMaxSize())
    } else {
        SearchStage(state, dispatch, modifier.fillMaxSize(), recents)
    }
}

/**
 * T6.6: rich recent finds' store, when the host has one. It is deliberately optional: a build without the data layer
 * (and the offscreen tests) keeps the snapshot's text-only recents. `DesktopHost` does not expose its
 * `SqliteLibraryRepository`, so the shell provides this local once the host's store is passed to the workspace
 * (`LocalRecentSearches provides RecentSearchRepository(store)`); nothing here opens the database itself.
 */
internal val LocalRecentSearches=androidx.compose.runtime.staticCompositionLocalOf<RecentSearchRepository?>{null}
/** Search draws no cover-extracted background: the shell's Dark glow is the page (review 5.3 / G6c). */
internal const val SEARCH_USES_COVER_BACKGROUND=false

/** The page's right margin; shelves run past it to the window's edge and fade, as Home's do. */
private val searchPageEnd get()=RiffSpace.screenEdge+RiffHome.pageEnd

/** Redesign v2 Search glass field (`02-search.html .field`): 960 max width, 56 high, 28 corners. */
@Composable
internal fun SearchRedesignField(
    query: String,
    onQuery: (String) -> Unit,
    onSubmit: (String) -> Unit,
    focus: FocusRequester,
    modifier: Modifier = Modifier,
    onFocusChanged: (Boolean) -> Unit = {},
    onKey: (KeyEvent) -> Boolean = { false },
    showFakeCaret: Boolean = false,
) {
    var field by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    val sent = remember { ArrayDeque<String>() }
    LaunchedEffect(query) { field = searchFieldEcho(field, sent, query) }
    val shape = RoundedCornerShape(RiffRedesignSearch.fieldCorner)
    val accent = LocalAccent.current
    Row(
        modifier = modifier
            .widthIn(max = RiffRedesignSearch.fieldMaxWidth)
            .fillMaxWidth()
            .height(RiffRedesignSearch.fieldHeight)
            .clip(shape)
            .riffGlass(RiffGlassRole.Field, shape)
            .border(
                RiffRedesignShell.hairline,
                RiffColors.white.copy(alpha = RiffRedesignShell.glassRimAlpha),
                shape,
            )
            .padding(horizontal = RiffRedesignSearch.fieldPadX)
            .testTag("redesign_search_field"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.fieldGap),
    ) {
        RiffIcon(
            icon = RiffIcons.Search,
            tint = RiffColors.white,
            modifier = Modifier.size(RiffRedesignSearch.fieldIcon),
        )
        Box(Modifier.weight(RiffRedesignShell.fullFraction), contentAlignment = Alignment.CenterStart) {
            if (field.text.isEmpty()) {
                RiffText(
                    text = "Songs, artists, albums, podcasts",
                    style = RiffRedesignSearch.fieldPlaceholderStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignSearch.fieldPlaceholderAlpha),
                    tracked = false,
                    maxLines = 1,
                )
            }
            if (showFakeCaret && field.text.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RiffText(
                        text = field.text,
                        style = RiffRedesignSearch.fieldQueryStyle,
                        color = RiffColors.white,
                        tracked = false,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(RiffRedesignSearch.fieldCaretGap))
                    Box(
                        Modifier
                            .width(RiffRedesignSearch.fieldCaretWidth)
                            .height(RiffRedesignSearch.fieldCaretHeight)
                            .background(accent),
                    )
                }
            } else {
                BasicTextField(
                    value = field,
                    onValueChange = { next ->
                        val changed = next.text != field.text
                        field = next
                        if (changed) {
                            sent.addLast(next.text)
                            while (sent.size > SEARCH_SENT_LIMIT) sent.removeFirst()
                            onQuery(next.text)
                        }
                    },
                    textStyle = RiffRedesignSearch.fieldQueryStyle.copy(color = RiffColors.white),
                    singleLine = true,
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit(field.text) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus)
                        .onFocusChanged { onFocusChanged(it.isFocused) }
                        .onPreviewKeyEvent(onKey)
                        .testTag("search_query_field")
                        .semantics { contentDescription = "Search music" },
                )
            }
        }
        if (field.text.isNotEmpty()) {
            Box(
                Modifier
                    .size(RiffRedesignSearch.fieldClearSize)
                    .clip(CircleShape)
                    .background(RiffColors.white.copy(alpha = RiffRedesignSearch.fieldClearBgAlpha))
                    .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Clear search") {
                        field = TextFieldValue("")
                        sent.clear()
                        onQuery("")
                    }
                    .semantics { contentDescription = "Clear search" }
                    .testTag("search_clear"),
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(
                    icon = RiffIcons.Close,
                    tint = RiffColors.white,
                    modifier = Modifier.size(RiffRedesignSearch.fieldClearIcon),
                )
            }
        }
    }
}

private const val SEARCH_SENT_LIMIT = 64

/** Redesign v2 Search kind pills (`02-search.html .pills`): All..Podcasts | Lyrics in downloads. */
@Composable
internal fun SearchRedesignPills(
    kinds: List<String>,
    selectedKind: String,
    lyricsSelected: Boolean,
    onSelectKind: (String) -> Unit,
    onSelectLyrics: () -> Unit,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
) {
    val pillShape = RoundedCornerShape(RiffRedesignSearch.pillCorner)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (dimmed) Modifier.alpha(RiffRedesignSearch.pillsDimmedAlpha) else Modifier)
            .horizontalScroll(rememberScrollState())
            .testTag("redesign_search_pills"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.pillsGap),
    ) {
        for (kind in kinds) {
            val active = !lyricsSelected && kind == selectedKind
            SearchKindPill(
                label = kind,
                active = active,
                shape = pillShape,
                onClick = { onSelectKind(kind) },
            )
        }
        Box(
            Modifier
                .padding(horizontal = RiffRedesignSearch.pillsDividerPadX)
                .width(RiffRedesignSearch.pillsDividerWidth)
                .height(RiffRedesignSearch.pillsDividerHeight)
                .background(RiffColors.white.copy(alpha = RiffRedesignSearch.pillsDividerAlpha)),
        )
        SearchKindPill(
            label = "Lyrics in downloads",
            active = lyricsSelected,
            shape = pillShape,
            onClick = onSelectLyrics,
        )
    }
}

@Composable
private fun SearchKindPill(
    label: String,
    active: Boolean,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
) {
    val fill = if (active) RiffColors.white else RiffPageColour.button
    val fg = if (active) RiffColors.ink else RiffColors.white
    Box(
        Modifier
            .height(RiffRedesignSearch.pillHeight)
            .clip(shape)
            .background(fill)
            .then(
                if (!active) {
                    Modifier.border(
                        RiffRedesignShell.hairline,
                        RiffColors.white.copy(alpha = RiffRedesignSearch.pillRimAlpha),
                        shape,
                    )
                } else Modifier,
            )
            .riffClickable(focusShape = shape, role = Role.RadioButton, label = label, onClick = onClick)
            .semantics {
                selected = active
                role = Role.RadioButton
            }
            .padding(horizontal = RiffRedesignSearch.pillPadX),
        contentAlignment = Alignment.Center,
    ) {
        RiffText(
            text = label,
            style = RiffRedesignShell.pillLabelStyle,
            color = fg,
            tracked = false,
            maxLines = 1,
        )
    }
}

/** Trailing "See all ›" link (`02-search.html .see`). */
@Composable
internal fun SearchSeeAllChevron(
    sectionLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .riffClickable(role = Role.Button, label = "See all $sectionLabel", onClick = onClick)
            .testTag("search_see_all:$sectionLabel"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.seeAllGap),
    ) {
        RiffText(
            text = "See all",
            style = RiffRedesignShell.pillLabelStyle,
            color = RiffColors.muted,
            tracked = false,
        )
        RiffIcon(
            icon = RiffIcons.ChevronRight,
            tint = RiffColors.muted,
            modifier = Modifier.size(RiffRedesignSearch.seeAllChevron),
        )
    }
}

/**
 * Redesign v2 Search landing (`02-search-empty.png` / `02-search-charts.png`):
 * Title row, 960 dp glass search field, kind pills + Lyrics in downloads,
 * Recent finds beside Recent searches, Moods & genres 6-column grid, New releases, and Charts.
 */
@Composable
private fun SearchLanding(
    state: SearchScreenState,
    dispatch: HostCommandSink,
    recents: RecentSearchRepository?,
    searchFocus: FocusRequester,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    val owner = searchRecentScope(LocalDesktopHost.current)
    var finds by remember(recents, owner) { mutableStateOf<List<RecentSearchRecord>>(emptyList()) }
    LaunchedEffect(recents, owner) {
        if (recents != null) {
            finds = withContext(Dispatchers.IO) { runCatching { recents.list(owner) }.getOrDefault(emptyList()) }
        }
    }
    var selectedKind by remember { mutableStateOf("All") }
    var fieldFocused by remember { mutableStateOf(false) }
    var dropdownDismissed by remember { mutableStateOf(false) }
    var highlight by remember { mutableIntStateOf(0) }
    var fieldBounds by remember { mutableStateOf<Rect?>(null) }
    LaunchedEffect(state.query) {
        highlight = 0
        dropdownDismissed = false
    }
    val suggestionQueries = remember(state.suggestions.queries) {
        state.suggestions.queries.take(RiffRedesignSearch.dropMaxQueries)
    }
    val quickResults = remember(state.suggestions.results) {
        state.suggestions.results.take(RiffRedesignSearch.dropMaxResults)
    }
    val hasSuggestions = suggestionQueries.isNotEmpty() || quickResults.isNotEmpty()
    val typingOverlayOpen = state.query.isNotBlank() && !dropdownDismissed && hasSuggestions &&
        (fieldFocused || (state.updating && state.cards.isEmpty() && state.matches.isEmpty() && state.top == null))
    val totalDropRows = suggestionQueries.size + quickResults.size

    fun handleSearchKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        return when (event.key) {
            Key.DirectionDown -> {
                if (typingOverlayOpen && totalDropRows > 0) {
                    highlight = (highlight + 1).mod(totalDropRows)
                    true
                } else false
            }
            Key.DirectionUp -> {
                if (typingOverlayOpen && totalDropRows > 0) {
                    highlight = (highlight - 1).mod(totalDropRows)
                    true
                } else false
            }
            Key.Enter, Key.NumPadEnter -> {
                if (typingOverlayOpen && highlight in 0 until totalDropRows) {
                    dropdownDismissed = true
                    if (highlight < suggestionQueries.size) {
                        val picked = suggestionQueries[highlight]
                        dispatch(DesktopCommand.SetSearchQuery(picked))
                        dispatch(DesktopCommand.SubmitSearch(picked))
                    } else {
                        val card = quickResults[highlight - suggestionQueries.size]
                        openSearchCard(card, dispatch, owner)
                    }
                    true
                } else if (state.query.isNotBlank()) {
                    dropdownDismissed = true
                    dispatch(DesktopCommand.SubmitSearch(state.query))
                    true
                } else false
            }
            Key.Escape -> {
                if (typingOverlayOpen) {
                    dropdownDismissed = true
                } else if (state.query.isNotBlank()) {
                    dispatch(DesktopCommand.SetSearchQuery(""))
                }
                true
            }
            else -> false
        }
    }

    val listState = rememberLazyListState()
    val scrollOffset = LocalRedesignScrollOffset.current
    LaunchedEffect(scrollOffset) {
        if (scrollOffset > 0) listState.scrollToItem(0, scrollOffset)
    }
    ReportPageScrolled(listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)

    val moodTiles = remember(state.exploreMoods, state.moods) {
        if (state.exploreMoods.isNotEmpty()) {
            state.exploreMoods.take(RiffRedesignSearch.moodsMaxTiles)
        } else {
            state.moods.take(RiffRedesignSearch.moodsMaxTiles).map { mood ->
                ExploreMoodTile(title = mood.title, browseId = mood.browseId, params = mood.params, kind = "mood")
            }
        }
    }
    val hasFinds = finds.isNotEmpty()
    val hasRecent = state.recent.isNotEmpty()

    Box(modifier.fillMaxSize()) {
        RiffLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = LocalPageBottomClearance.current),
        ) {
            item(key = "search-landing-header") {
                Column(Modifier.fillMaxWidth()) {
                    PageTitleRow(
                        title = "Search",
                        account = state.account,
                        accountName = state.accountName,
                        avatarKey = state.avatarKey,
                        onAccount = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings)) },
                    )
                    Spacer(Modifier.height(RiffRedesignSearch.fieldMarginTop))
                    if (typingOverlayOpen) {
                        Spacer(Modifier.height(RiffRedesignSearch.fieldHeight))
                    } else {
                        SearchRedesignField(
                            query = state.query,
                            onQuery = { dispatch(DesktopCommand.SetSearchQuery(it)) },
                            onSubmit = { if (it.isNotBlank()) dispatch(DesktopCommand.SubmitSearch(it)) },
                            focus = searchFocus,
                            onFocusChanged = {
                                fieldFocused = it
                                if (it) dropdownDismissed = false
                            },
                            onKey = ::handleSearchKey,
                        )
                    }
                    Spacer(Modifier.height(RiffRedesignSearch.pillsMarginTop))
                    SearchRedesignPills(
                        kinds = SEARCH_KIND_PILLS,
                        selectedKind = selectedKind,
                        lyricsSelected = false,
                        onSelectKind = { selectedKind = it },
                        onSelectLyrics = { dispatch(DesktopCommand.SetSearchMode(SearchMode.Lyrics)) },
                        dimmed = typingOverlayOpen,
                    )
                }
            }

            if (hasFinds || hasRecent) {
                item(key = "search-landing-recents") {
                    Spacer(Modifier.height(RiffRedesignShell.shelfGap))
                    SearchRecentsSplit(
                        finds = finds,
                        recentQueries = state.recent,
                        owner = owner,
                        dispatch = dispatch,
                        onRemoveFind = { record ->
                            finds = finds.filterNot { it.queryKey == record.queryKey }
                            recents?.let { repo -> scope.launch(Dispatchers.IO) { runCatching { repo.remove(owner, record.queryKey) } } }
                        },
                    )
                }
            }

            if (moodTiles.isNotEmpty()) {
                item(key = "search-landing-moods") {
                    Spacer(Modifier.height(RiffRedesignShell.shelfGap))
                    SearchMoodsGrid(moodTiles, dispatch)
                }
            }

            if (state.newReleases.isNotEmpty()) {
                item(key = "search-landing-releases") {
                    Spacer(Modifier.height(RiffRedesignShell.shelfGap))
                    CoverShelf(
                        title = "New releases",
                        items = state.newReleases,
                        tileWidth = RiffRedesignSearch.newReleaseTile,
                        trailing = {
                            SearchSeeAllChevron(
                                sectionLabel = "New releases",
                                onClick = {
                                    dispatch(DesktopCommand.OpenSeeAll("New releases", "search", EXPLORE_NEW_RELEASES_BROWSE_ID, kind = "albums"))
                                },
                            )
                        },
                    ) { card, tileWidth ->
                        CoverCard(
                            title = card.title,
                            subtitle = card.subtitle,
                            width = tileWidth,
                            round = card.kind == CatalogKind.Artist,
                            onClick = { openSearchCard(card, dispatch, owner) },
                            onPlay = if (card.videoId != null) {
                                { dispatch(DesktopCommand.PlayTrack(card.song(owner))) }
                            } else null,
                        ) {
                            Box(Modifier.fillMaxSize().trackArtwork(card.song(owner), requestPixels = 512))
                        }
                    }
                }
            }
        }

        if (typingOverlayOpen) {
            // 02-search.html .dim: full-window 45% black scrim under the elevated field and suggestions dropdown.
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val bleedLeft = RiffRedesignShell.contentLeft.toPx()
                        val bleedRight = RiffRedesignShell.edge.toPx()
                        drawRect(
                            color = Color.Black.copy(alpha = RiffRedesignSearch.typingScrimAlpha),
                            topLeft = Offset(-bleedLeft, RiffOpacity.transparent),
                            size = Size(size.width + bleedLeft + bleedRight, size.height),
                        )
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { dropdownDismissed = true },
                    )
                    .testTag("search_typing_scrim"),
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        top = RiffRedesignShell.topRowMarginTop +
                            RiffRedesignShell.topRowHeight +
                            RiffRedesignSearch.fieldMarginTop,
                    ),
            ) {
                SearchRedesignField(
                    query = state.query,
                    onQuery = { dispatch(DesktopCommand.SetSearchQuery(it)) },
                    onSubmit = {
                        dropdownDismissed = true
                        if (it.isNotBlank()) dispatch(DesktopCommand.SubmitSearch(it))
                    },
                    focus = searchFocus,
                    modifier = Modifier.onGloballyPositioned { fieldBounds = it.boundsInWindow() },
                    onFocusChanged = {
                        fieldFocused = it
                        if (it) dropdownDismissed = false
                    },
                    onKey = ::handleSearchKey,
                    showFakeCaret = !fieldFocused,
                )
            }
            val anchor = fieldBounds
            if (anchor != null) {
                val density = LocalDensity.current
                val gapPx = with(density) { RiffRedesignSearch.dropGapBelowField.roundToPx() }
                val dropWidthDp = with(density) { anchor.width.toDp() }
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
                Popup(
                    popupPositionProvider = provider,
                    onDismissRequest = { dropdownDismissed = true },
                    properties = PopupProperties(focusable = false),
                ) {
                    SearchSuggestionsDropPanel(
                        query = state.query,
                        queries = suggestionQueries,
                        results = quickResults,
                        selectedIndex = highlight,
                        owner = owner,
                        onSelectQuery = { picked ->
                            dropdownDismissed = true
                            dispatch(DesktopCommand.SetSearchQuery(picked))
                            dispatch(DesktopCommand.SubmitSearch(picked))
                        },
                        onFillQuery = { picked ->
                            dispatch(DesktopCommand.SetSearchQuery(picked))
                        },
                        onOpenResult = { card ->
                            dropdownDismissed = true
                            openSearchCard(card, dispatch, owner)
                        },
                        modifier = Modifier.width(dropWidthDp),
                    )
                }
            }
        }
    }
}

/**
 * Redesign v2 Search suggestions dropdown (`02-search.html .drop`):
 * 960 dp wide grey pop-out glass, 28 corners, suggestion rows (48 high, untyped suffix bold, ↗ arrow to fill),
 * hairline divider, and up to 3 quick results (64 high, 48 cover, artists round).
 */
@Composable
internal fun SearchSuggestionsDropPanel(
    query: String,
    queries: List<String>,
    results: List<ProviderHomeCard>,
    selectedIndex: Int,
    owner: String,
    onSelectQuery: (String) -> Unit,
    onFillQuery: (String) -> Unit,
    onOpenResult: (ProviderHomeCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(RiffRedesignSearch.dropCorner)
    Column(
        modifier = modifier
            .widthIn(max = RiffRedesignSearch.fieldMaxWidth)
            .fillMaxWidth()
            .riffGlass(
                role = RiffGlassRole.Popup,
                shape = shape,
                tint = RiffRedesignSearch.dropSurface.copy(alpha = RiffRedesignSearch.dropBgAlpha),
                readPage = true,
            )
            .border(
                RiffRedesignShell.hairline,
                RiffColors.white.copy(alpha = RiffRedesignSearch.dropRimAlpha),
                shape,
            )
            .padding(vertical = RiffRedesignSearch.dropPadY)
            .testTag("redesign_search_dropdown"),
    ) {
        queries.forEachIndexed { index, text ->
            val selectedRow = index == selectedIndex
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(RiffRedesignSearch.dropRowHeight)
                    .background(
                        if (selectedRow) RiffColors.white.copy(alpha = RiffRedesignSearch.dropSelectedAlpha)
                        else Color.Transparent,
                    )
                    .riffClickable(role = Role.Button, label = text) { onSelectQuery(text) }
                    .padding(horizontal = RiffRedesignSearch.dropRowPadX),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.dropRowGap),
            ) {
                RiffIcon(
                    icon = RiffIcons.Search,
                    tint = RiffColors.muted,
                    modifier = Modifier.size(RiffRedesignSearch.dropRowIcon),
                )
                RiffText(
                    text = styledSuggestionCompletion(text, query),
                    style = RiffRedesignSearch.dropSuggestionStyle,
                    tracked = false,
                    maxLines = 1,
                    modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                )
                Box(
                    Modifier
                        .size(RiffRedesignSearch.dropRowIcon)
                        .clip(CircleShape)
                        .riffClickable(
                            focusShape = CircleShape,
                            role = Role.Button,
                            label = "Put \"$text\" in the search box",
                            hover = HoverKind.None,
                        ) { onFillQuery(text) }
                        .semantics { contentDescription = "Put \"$text\" in the search box" },
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(
                        icon = RiffIcons.PutInSearch,
                        tint = RiffColors.muted,
                        modifier = Modifier
                            .size(RiffRedesignSearch.dropRowIcon)
                            .graphicsLayer { rotationZ = RiffRedesignSearch.dropArrowRotation },
                    )
                }
            }
        }
        if (queries.isNotEmpty() && results.isNotEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = RiffRedesignSearch.dropDividerPadX,
                        vertical = RiffRedesignSearch.dropDividerPadY,
                    )
                    .height(RiffRedesignShell.hairline)
                    .background(RiffColors.white.copy(alpha = RiffRedesignSearch.dropDividerAlpha)),
            )
        }
        results.forEachIndexed { offset, card ->
            val rowIndex = queries.size + offset
            val selectedRow = rowIndex == selectedIndex
            val round = card.kind == CatalogKind.Artist
            val coverShape = if (round) CircleShape else RoundedCornerShape(RiffRedesignSearch.dropQuickCoverCorner)
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(RiffRedesignSearch.dropQuickRowHeight)
                    .background(
                        if (selectedRow) RiffColors.white.copy(alpha = RiffRedesignSearch.dropSelectedAlpha)
                        else Color.Transparent,
                    )
                    .riffClickable(role = Role.Button, label = "Open ${card.title}") { onOpenResult(card) }
                    .padding(horizontal = RiffRedesignSearch.dropRowPadX),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.dropQuickGap),
            ) {
                Box(
                    Modifier
                        .size(RiffRedesignSearch.dropQuickCover)
                        .clip(coverShape)
                        .background(RiffPageColour.slot),
                ) {
                    Box(Modifier.fillMaxSize().trackArtwork(card.song(owner), requestPixels = 128))
                }
                Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                    RiffText(
                        text = card.title,
                        style = RiffRedesignShell.rowTitleStyle,
                        color = RiffColors.white,
                        tracked = false,
                        maxLines = 1,
                    )
                    RiffText(
                        text = topResultLine(card),
                        style = RiffRedesignShell.rowSubStyle,
                        color = RiffColors.muted,
                        tracked = false,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 02-search.html .drop .s span / b: typed prefix in 75% white regular, untyped completion in 100% white SemiBold. */
internal fun styledSuggestionCompletion(text: String, typed: String): androidx.compose.ui.text.AnnotatedString {
    val typedColor = RiffColors.white.copy(alpha = RiffRedesignSearch.dropTypedAlpha)
    return buildAnnotatedString {
        val start = if (typed.isBlank()) -1 else text.indexOf(typed, ignoreCase = true)
        if (start < 0) {
            withStyle(SpanStyle(color = RiffColors.white, fontWeight = FontWeight.SemiBold)) { append(text) }
            return@buildAnnotatedString
        }
        if (start > 0) {
            withStyle(SpanStyle(color = RiffColors.white, fontWeight = FontWeight.SemiBold)) {
                append(text.substring(0, start))
            }
        }
        withStyle(SpanStyle(color = typedColor, fontWeight = FontWeight.Normal)) {
            append(text.substring(start, start + typed.length))
        }
        if (start + typed.length < text.length) {
            withStyle(SpanStyle(color = RiffColors.white, fontWeight = FontWeight.SemiBold)) {
                append(text.substring(start + typed.length))
            }
        }
    }
}

@Composable
private fun SearchRecentsSplit(
    finds: List<RecentSearchRecord>,
    recentQueries: List<String>,
    owner: String,
    dispatch: HostCommandSink,
    onRemoveFind: (RecentSearchRecord) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < RiffRedesignSearch.splitStackBreakpoint
        val both = finds.isNotEmpty() && recentQueries.isNotEmpty()
        if (stacked || !both) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffRedesignShell.shelfGap)) {
                if (finds.isNotEmpty()) {
                    SearchRecentFindsColumn(finds, owner, dispatch, onRemoveFind, Modifier.fillMaxWidth())
                }
                if (recentQueries.isNotEmpty()) {
                    SearchRecentQueriesColumn(recentQueries, dispatch, Modifier.fillMaxWidth())
                }
            }
        } else {
            val wide = maxWidth >= RiffRedesignSearch.recentFindsWideBreakpoint
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.splitGap),
                verticalAlignment = Alignment.Top,
            ) {
                val findsModifier = if (wide) {
                    Modifier.width(RiffRedesignSearch.recentFindsWidth)
                } else {
                    Modifier.weight(RiffRedesignShell.fullFraction)
                }
                SearchRecentFindsColumn(finds, owner, dispatch, onRemoveFind, findsModifier)
                SearchRecentQueriesColumn(recentQueries, dispatch, Modifier.weight(RiffRedesignShell.fullFraction))
            }
        }
    }
}

@Composable
private fun SearchRecentFindsColumn(
    finds: List<RecentSearchRecord>,
    owner: String,
    dispatch: HostCommandSink,
    @Suppress("UNUSED_PARAMETER") onRemoveFind: (RecentSearchRecord) -> Unit,
    modifier: Modifier,
) {
    val cards = remember(finds) {
        finds.take(RiffRedesignSearch.recentFindMax).mapNotNull { record ->
            searchRecentCard(record)?.let { record to it }
        }
    }
    Column(modifier) {
        ShelfHeading(title = "Recent finds")
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val count = shelfColumnCount(maxWidth, RiffRedesignSearch.recentFindTile, RiffRedesignSearch.recentFindGap)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.recentFindGap),
            ) {
                for ((_, card) in cards.take(count)) {
                    val round = card.kind == CatalogKind.Artist
                    CoverCard(
                        title = card.title,
                        subtitle = topResultLine(card),
                        width = RiffRedesignSearch.recentFindTile,
                        round = round,
                        onClick = { openSearchCard(card, dispatch, owner) },
                        modifier = Modifier.testTag("recent_find:${card.title}"),
                    ) {
                        Box(Modifier.fillMaxSize().trackArtwork(card.song(owner), requestPixels = 256))
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchRecentQueriesColumn(
    queries: List<String>,
    dispatch: HostCommandSink,
    modifier: Modifier,
) {
    Column(modifier) {
        ShelfHeading(
            title = "Recent searches",
            trailing = {
                Box(
                    Modifier
                        .riffClickable(role = Role.Button, label = "Clear recent searches") {
                            dispatch(DesktopCommand.ClearSearchHistory)
                        }
                        .testTag("recent_clear"),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText(
                        text = "Clear",
                        style = RiffRedesignShell.pillLabelStyle,
                        color = RiffColors.muted,
                        tracked = false,
                    )
                }
            },
        )
        queries.take(RiffRedesignSearch.recentSearchMax).forEach { query ->
            SearchRecentQueryRow(query, dispatch)
        }
    }
}

@Composable
private fun SearchRecentQueryRow(query: String, dispatch: HostCommandSink) {
    val shape = RoundedCornerShape(RiffRedesignSearch.recentRowCorner)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(RiffRedesignSearch.recentRowHeight)
            .clip(shape)
            .riffClickable(focusShape = shape, role = Role.Button, label = query) {
                dispatch(DesktopCommand.SetSearchQuery(query))
                dispatch(DesktopCommand.SubmitSearch(query))
            }
            .testTag("recent:$query"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.recentRowGap),
    ) {
        RiffIcon(
            icon = RiffIcons.History,
            tint = RiffColors.muted,
            modifier = Modifier.size(RiffRedesignSearch.recentRowClockIcon),
        )
        RiffText(
            text = query,
            style = RiffRedesignSearch.recentRowStyle,
            color = RiffColors.white,
            tracked = false,
            maxLines = 1,
            modifier = Modifier.weight(RiffRedesignShell.fullFraction),
        )
        Box(
            Modifier
                .size(RiffRedesignSearch.recentRowClockIcon)
                .clip(CircleShape)
                .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Remove $query") {
                    dispatch(DesktopCommand.RemoveRecentSearch(query))
                }
                .semantics { contentDescription = "Remove $query" },
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(
                icon = RiffIcons.Close,
                tint = RiffColors.muted,
                modifier = Modifier.size(RiffRedesignSearch.recentRowCloseIcon),
            )
        }
    }
}

@Composable
private fun SearchMoodsGrid(
    tiles: List<ExploreMoodTile>,
    dispatch: HostCommandSink,
) {
    Column(Modifier.fillMaxWidth()) {
        ShelfHeading(
            title = "Moods & genres",
            trailing = {
                SearchSeeAllChevron(
                    sectionLabel = "Moods & genres",
                    onClick = {
                        dispatch(DesktopCommand.OpenSeeAll("Moods & genres", "search", EXPLORE_MOODS_BROWSE_ID, kind = "moods"))
                    },
                )
            },
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = when {
                maxWidth >= RiffRedesignSearch.moodsWideBreakpoint -> RiffRedesignSearch.moodsColsWide
                maxWidth >= RiffRedesignSearch.moodsMediumBreakpoint -> RiffRedesignSearch.moodsColsMedium
                else -> RiffRedesignSearch.moodsColsNarrow
            }
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(RiffRedesignSearch.moodGap),
            ) {
                tiles.chunked(columns).forEach { row ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.moodGap),
                    ) {
                        row.forEach { tile ->
                            SearchMoodTile(tile, dispatch, Modifier.weight(RiffRedesignShell.fullFraction))
                        }
                        repeat(columns - row.size) {
                            Spacer(Modifier.weight(RiffRedesignShell.fullFraction))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchMoodTile(
    tile: ExploreMoodTile,
    dispatch: HostCommandSink,
    modifier: Modifier,
) {
    val bgColor = remember(tile.title, tile.colorArgb) {
        tile.colorArgb?.let { Color(it.toInt()) } ?: run {
            val hue = ((tile.title.hashCode().toLong() and 0xFFFF).toFloat()) % 360f
            Color.hsl(hue, RiffRedesignSearch.moodFallbackSaturation, RiffRedesignSearch.moodFallbackLightness)
        }
    }
    val shape = RoundedCornerShape(RiffRedesignSearch.moodCorner)
    val artShape = RoundedCornerShape(RiffRedesignSearch.moodArtCorner)
    val artTrack = remember(tile.title, tile.artworkUrl) {
        tile.artworkUrl?.let { EmptyDesktopTrack.copy(id = "mood:${tile.title}", title = tile.title, artworkUrl = it) }
    }
    Box(
        modifier = modifier
            .height(RiffRedesignSearch.moodHeight)
            .clip(shape)
            .background(bgColor)
            .background(
                Brush.verticalGradient(
                    listOf(
                        RiffColors.white.copy(alpha = RiffRedesignSearch.moodSheenTopAlpha),
                        Color.Black.copy(alpha = RiffRedesignSearch.moodSheenBottomAlpha),
                    ),
                ),
            )
            .riffClickable(focusShape = shape, role = Role.Button, label = tile.title) {
                dispatch(DesktopCommand.OpenBrowse(tile.browseId, tile.params, tile.title, tile.kind))
            }
            .testTag("mood:${tile.title}"),
    ) {
        if (artTrack != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = RiffRedesignSearch.moodArtOffsetX, y = RiffRedesignSearch.moodArtOffsetY)
                    .graphicsLayer { rotationZ = RiffRedesignSearch.moodArtAngle }
                    .shadow(RiffRedesignSearch.moodArtShadow, artShape)
                    .size(RiffRedesignSearch.moodArtSize)
                    .clip(artShape)
                    .background(RiffPageColour.slot),
            ) {
                Box(Modifier.fillMaxSize().trackArtwork(artTrack, requestPixels = 256))
            }
        }
        RiffText(
            text = tile.title,
            style = RiffRedesignSearch.moodTileTitleStyle,
            color = RiffColors.white,
            tracked = false,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = RiffRedesignSearch.moodTitleStart,
                    bottom = RiffRedesignSearch.moodTitleBottom,
                    end = RiffRedesignSearch.moodTitleEndPad,
                ),
        )
    }
}

/** Legacy chip helper retained for SearchStage until T3.3 rebuilds Search results. */
@Composable private fun SearchChips(filters:List<String>,chosen:Int,lyrics:Boolean,onFilter:(Int)->Unit,onLyrics:()->Unit) {
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        RiffChipGroup(filters,if(lyrics)-1 else chosen,onFilter,soft=true)
        Box(Modifier.width(RiffSearch.divider).height(RiffSearch.dividerHeight)
            .background(RiffColors.white.copy(alpha=RiffSearch.dividerAlpha)))
        val shape=RoundedCornerShape(RiffRadius.pill)
        Box(Modifier.height(RiffDesktop.iconTarget).clip(shape)
            .then(if(lyrics)Modifier.background(RiffColors.white)
                else Modifier.border(RiffSearch.divider,RiffColors.white.copy(alpha=RiffSearch.outlineAlpha),shape))
            .riffClickable(focusShape=shape,role=Role.RadioButton,label="Lyrics",onClick=onLyrics)
            .semantics{selected=lyrics;role=Role.RadioButton}
            .padding(horizontal=RiffDesktop.compactInset),contentAlignment=Alignment.Center) {
            RiffText("Lyrics",style=RiffText.subtitle,color=if(lyrics)RiffColors.ink else RiffColors.white)
        }
    }
}

internal fun searchKindLine(kind:String):String = CatalogKind.entries.firstOrNull{it.name==kind}?.let(::kindLabel) ?: kind

/** T6.6: the scope rich finds belong to: the signed-in account's, or the guest's. */
internal fun searchRecentScope(host:DesktopHost?):String = host?.snapshot?.accountToken?.scope ?: Scopes.GUEST

/** One find's identity inside its scope: the words typed, its kind and its provider id. */
internal fun searchRecentKey(query:String,card:ProviderHomeCard):String =
    listOf(query.trim().lowercase(),card.kind.name,card.key()).joinToString("|").take(512)

/** T6.6: a tapped result as the stored rich find: artwork, kind and id, so it can be redrawn without the network. */
internal fun searchRecentRecord(scope:String,query:String,card:ProviderHomeCard,now:Long=System.currentTimeMillis()):RecentSearchRecord {
    val id=card.browseId?:card.videoId
    return RecentSearchRecord(scope,searchRecentKey(query,card),card.kind.name,id,card.title.take(16384),
        card.subtitle.take(16384),card.artworkUrl,now)
}

/** The reverse: a stored find as the card the results page already draws; null when the row cannot be trusted. */
internal fun searchRecentCard(record:RecentSearchRecord):ProviderHomeCard? {
    val kind=CatalogKind.entries.firstOrNull{it.name==record.kind}?:return null
    val id=record.itemId?:return null
    val playable=kind in setOf(CatalogKind.Song,CatalogKind.Live,CatalogKind.Episode)
    return ProviderHomeCard(record.title,record.subtitle,record.artworkUrl,
        videoId=id.takeIf{playable},browseId=id.takeIf{!playable},kind=kind)
}

/** The one gesture every result shares: play a song, open a collection, or open an artist's page. */
internal fun openSearchCard(card:ProviderHomeCard,dispatch:HostCommandSink,owner:String=Scopes.GUEST) {
    when {
        card.kind==CatalogKind.Artist&&(card.browseId?:card.artistId)!=null->
            dispatch(DesktopCommand.OpenArtistDetail((card.browseId?:card.artistId).orEmpty()))
        card.videoId!=null->dispatch(DesktopCommand.PlayTrack(card.song(owner)))
        card.browseId!=null->dispatch(DesktopCommand.BrowseProvider(card.browseId,accountScope=owner.takeIf{it.startsWith("account_")}))
    }
}

/** T6.6: an artist name opens the artist page; a name without an id becomes a search for the artist. */
internal fun openSearchArtist(name:String,id:String?,dispatch:HostCommandSink) {
    val clean=name.trim()
    if(clean.isEmpty())return
    if(!id.isNullOrBlank())dispatch(DesktopCommand.OpenArtistDetail(id))
    else { dispatch(DesktopCommand.SetSearchQuery(clean)); dispatch(DesktopCommand.SubmitSearch(clean)) }
}

/**
 * The top bar's search field (owner, 19 November 2026). Typing opens the Search page; Ctrl+K ([focusGeneration])
 * focuses it. The suggestions drop-down is the one the Search page used to carry.
 */
@Composable internal fun TopBarSearch(state:SearchScreenState,route:WorkspaceRoute,dispatch:HostCommandSink,
    focus:FocusRequester,focusGeneration:Int,modifier:Modifier=Modifier) {
    LaunchedEffect(focusGeneration) { if(focusGeneration>0){ withFrameNanos{}; focus.requestFocus() } }
    fun showPage(){ if(route!=WorkspaceRoute.Search)dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search)) }
    SearchInput(state.query,{dispatch(DesktopCommand.SetSearchQuery(it));if(it.isNotBlank())showPage()},
        {query->if(query.isNotBlank()){dispatch(DesktopCommand.SubmitSearch(query));showPage()}},
        modifier,focus,state.suggestions,state.top,state.recent,
        onRemoveRecentSearch={dispatch(DesktopCommand.RemoveRecentSearch(it))},
        onOpenSearchResult={card->
            if(card.videoId!=null)dispatch(DesktopCommand.PlayTrack(card.song()))
            else card.browseId?.let{dispatch(DesktopCommand.BrowseProvider(it))}
        },onPlaySearchResult={dispatch(DesktopCommand.PlayTrack(it.song()))},
        placeholder="Search songs, albums, artists, podcasts")
}

/**
 * T6.6: the chips are also the All page's shelves' index. [searchShelfItemIndex] counts the lazy rows the All answer
 * draws, so a chip can `animateScrollToItem` to its shelf's heading exactly as the phone's `searchShelfItemIndex` does.
 */
internal fun searchShelfItemIndex(top:Boolean,alsoCalled:Boolean,songs:Boolean,blocks:List<String>,target:String):Int? {
    var index=1 // the header row
    if(top)index+=1
    if(alsoCalled)index+=1
    if(songs){ if(target=="Songs")return index; index+=2 }
    val at=blocks.indexOf(target)
    return if(at<0)null else index+at
}

/** One kind's shelf of the All answer, in the order the chips name them. */
internal data class SearchShelfBlock(val label:String,val cards:List<ProviderHomeCard>)
internal fun searchShelfBlocks(cards:List<ProviderHomeCard>,top:ProviderHomeCard?):List<SearchShelfBlock> =
    listOf("Albums" to setOf(CatalogKind.Album),"Artists" to setOf(CatalogKind.Artist),
        "Playlists" to setOf(CatalogKind.Playlist),"Podcasts" to setOf(CatalogKind.Podcast,CatalogKind.Episode))
        .mapNotNull{(label,kinds)->
            val shelf=cards.filter{it.kind in kinds&&it.key()!=top?.key()}
            shelf.takeIf{it.isNotEmpty()}?.let{SearchShelfBlock(label,it)}
        }

/** What follows a song's own name: "(Live)", "[Remastered]", "（…）", " - 2011 Remaster". */
private val SEARCH_TITLE_TAIL=Regex("""\s*[(\[（【].*$|\s+[-–—]\s.*$""")
private val SEARCH_NO_LETTER=Regex("""[^\p{L}\p{N}]+""")
/** T6.6: two results have the same name when this is the same; case, accents and punctuation do not count. */
internal fun searchNameKey(title:String):String {
    val bare=title.replace(SEARCH_TITLE_TAIL,"").trim().ifEmpty{title.trim()}
    return bare.lowercase().replace(SEARCH_NO_LETTER," ").trim()
}

/**
 * T6.6: the Best Match's "Also called …" disambiguation. A second result with the same name as the best match (a live
 * version, another artist's song of that name) is called out above the shelves instead of disappearing into Songs.
 */
internal fun alsoCalled(top:ProviderHomeCard?,cards:List<ProviderHomeCard>,limit:Int=3):List<ProviderHomeCard> {
    if(top==null)return emptyList()
    val name=searchNameKey(top.title)
    return cards.filter{it.key()!=top.key()&&searchNameKey(it.title)==name}
        .distinctBy{it.key()}.take(limit)
}

@Composable internal fun SearchStage(state:SearchScreenState,dispatch:HostCommandSink,modifier:Modifier=Modifier,
    recents:RecentSearchRepository?=LocalRecentSearches.current) {
    if(state.mode==SearchMode.Lyrics){LyricsSearchStage(state,dispatch,modifier);return}
    val query=state.query
    val cards=state.cards
    val motion=LocalMotionPolicy.current
    val scope=rememberCoroutineScope()
    val songs=remember(cards,state.matches) {
        val providerSongs=cards.filter{it.kind==CatalogKind.Song&&it.videoId!=null}.map{it.song()}
        val matches=state.matches.filter{it.scope==Scopes.LOCAL||cards.isEmpty()}
        (matches+providerSongs).distinctBy{it.scope to it.id}
    }
    // R4.12: the chips are the kinds the provider actually sent, in the phone's order; Lyrics is Riff's own mode.
    val filters=remember(cards,songs){
        buildList {
            add("All")
            if(songs.isNotEmpty())add("Songs")
            listOf(CatalogKind.Live to "Videos",CatalogKind.Album to "Albums",CatalogKind.Artist to "Artists",
                CatalogKind.Playlist to "Playlists",CatalogKind.Podcast to "Podcasts").forEach{(kind,label)->
                if(cards.any{it.kind==kind})add(label)
            }
            add("Lyrics")
        }
    }
    var filter by remember(query){mutableStateOf("All")}
    var sort by remember(query){mutableStateOf(SearchResultSort.Relevance)}
    val ordered=remember(sort,state.top,cards,songs){sortSearchResults(sort,state.top,cards,songs)}
    val blocks=remember(ordered){searchShelfBlocks(ordered.cards,ordered.top)}
    val also=remember(ordered){alsoCalled(ordered.top,ordered.cards)}
    val hasResults=ordered.top!=null||ordered.cards.isNotEmpty()||songs.isNotEmpty()
    // Owner, 21 November 2026 (Search markup, change 1): the results use the window's full width, as Home does.
    val edge=Modifier.padding(end=searchPageEnd)
    val kinds=filters.filter{it!="Lyrics"}
    val listState=rememberLazyListState()
    var activeTag by remember(query) { mutableStateOf("All") }
    val record=rememberRecentRecorder(recents,query)
    fun pickFilter(label:String) {
        if(label=="Lyrics"){dispatch(DesktopCommand.SetSearchMode(SearchMode.Lyrics));return}
        // T6.6: in All, a chip is the shelf's index; it scrolls there smoothly instead of narrowing the answer.
        if(filter=="All"&&label!="All"&&ordered.top!=null) {
            val target=searchShelfItemIndex(ordered.top!=null,also.isNotEmpty(),songs.isNotEmpty(),blocks.map{it.label},label)
            if(target!=null){
                activeTag=label
                scope.launch{if(motion.reduced)listState.scrollToItem(target) else listState.animateScrollToItem(target)}
                return
            }
        }
        if(filter=="All"&&label=="All"){
            activeTag="All"
            scope.launch{if(motion.reduced)listState.scrollToItem(0) else listState.animateScrollToItem(0)}
            return
        }
        filter=label;activeTag=label
    }
    RiffLazyColumn(state=listState,modifier=modifier.fillMaxSize().padding(start=RiffSpace.screenEdge,top=RiffSpace.screenEdge,bottom=RiffSpace.screenEdge),
        contentPadding=PaddingValues(bottom=RiffPlayerBar.clearance),
        verticalArrangement=Arrangement.spacedBy(RiffDesktop.sectionGap)) {
        item(key="search-header") {
            Column(Modifier.fillMaxWidth().then(edge),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                RiffText("Results for \"$query\"",style=RiffPage.title)
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                    SearchChips(kinds,(if(filter=="All")kinds.indexOf(activeTag) else kinds.indexOf(filter)).coerceAtLeast(0),
                        lyrics=false,onFilter={pickFilter(kinds[it])},
                        onLyrics={dispatch(DesktopCommand.SetSearchMode(SearchMode.Lyrics))})
                    val sortShape=RoundedCornerShape(RiffRadius.pill)
                    val byTitle=sort==SearchResultSort.Title
                    Box(Modifier.height(RiffDesktop.iconTarget).clip(sortShape)
                        .then(if(byTitle)Modifier.background(RiffColors.white)
                            else Modifier.border(RiffSearch.divider,RiffColors.white.copy(alpha=RiffSearch.outlineAlpha),sortShape))
                        .riffClickable(focusShape=sortShape,role=Role.Button,label="Sort: ${sort.label}",onClick={
                            sort=if(byTitle)SearchResultSort.Relevance else SearchResultSort.Title
                        })
                        .semantics{selected=byTitle;role=Role.Button}
                        .testTag("search_sort")
                        .padding(horizontal=RiffDesktop.compactInset),contentAlignment=Alignment.Center) {
                        RiffText("Sort: ${sort.label}",style=RiffText.subtitle,color=if(byTitle)RiffColors.ink else RiffColors.white)
                    }
                }
                state.status?.let{RiffText(it,style=RiffText.subtitle,color=RiffColors.muted)}
            }
        }
        when {
            filter=="All"&&hasResults -> {
                ordered.top?.let{top->item(key="search-best") {
                    Box(Modifier.fillMaxWidth().then(edge)){SearchTopCard(top,dispatch,onRecord=record,
                        onOpenArtist={name,id->openSearchArtist(name,id,dispatch)})}
                } }
                if(also.isNotEmpty())item(key="search-also") {
                    AlsoCalledBlock(ordered.top,also,dispatch,onArtist={name,id->openSearchArtist(name,id,dispatch)},onRecord=record)
                }
                if(songs.isNotEmpty()) {
                    item(key="search-songs-heading"){RiffText("Songs",style=RiffSearch.sectionHeading,modifier=edge)}
                    item(key="search-songs"){Box(Modifier.fillMaxWidth().then(edge)){SearchSongColumns(songs,dispatch,record) { name,id->openSearchArtist(name,id,dispatch) }}}
                }
                blocks.forEach{block->item(key="search-shelf:${block.label}") {
                    SearchShelfRail(block,dispatch,record,pageEnd=searchPageEnd){name,id->openSearchArtist(name,id,dispatch)}
                } }
            }
            filter=="All"&&!state.updating -> item(key="search-empty"){Box(edge){EmptySearchResults(dispatch)}}
            filter=="All" -> Unit
            filter=="Songs" -> {
                item(key="search-songs-heading"){RiffText("Songs",style=RiffSearch.sectionHeading,modifier=edge)}
                item(key="search-songs"){Box(Modifier.fillMaxWidth().then(edge)){
                    if(songs.isEmpty())EmptySearchResults(dispatch)
                    else SearchSongColumns(songs,dispatch,record){name,id->openSearchArtist(name,id,dispatch)}
                }}
            }
            else -> {
                val label=filter
                val filtered=cards.filter{kindLabel(it.kind)==label}
                item(key="search-kind-heading"){RiffText(label,style=RiffSearch.sectionHeading,modifier=edge)}
                item(key="search-kind-grid"){Box(Modifier.fillMaxWidth().then(edge)){
                    if(filtered.isEmpty())EmptySearchResults(dispatch)
                    else SearchResultGrid(filtered,dispatch,record){name,id->openSearchArtist(name,id,dispatch)}
                }}
            }
        }
    }
}

/** T6.6: a tapped result is kept as a rich recent find; no store means the snapshot's text history is the fallback. */
@Composable private fun rememberRecentRecorder(recents:RecentSearchRepository?,query:String):(ProviderHomeCard)->Unit {
    val owner=searchRecentScope(LocalDesktopHost.current)
    val scope=rememberCoroutineScope()
    return remember(recents,query,owner){ {card->
        if(card.videoId==null&&card.browseId==null){Unit}else recents?.let{repo->
            val record=searchRecentRecord(owner,query,card)
            scope.launch(Dispatchers.IO){runCatching{repo.record(record)}}
        }
        Unit
    } }
}

/** "Also called “Levitating”": the same name, other versions or artists, above the shelves. */
@Composable private fun AlsoCalledBlock(top:ProviderHomeCard?,others:List<ProviderHomeCard>,dispatch:HostCommandSink,
    onArtist:(String,String?)->Unit,onRecord:(ProviderHomeCard)->Unit) {
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        RiffText("Also called \u201C${searchNameKey(top?.title.orEmpty()).ifBlank{top?.title.orEmpty()}}\u201D",
            style=RiffSearch.sectionHeading,maxLines=2,modifier=Modifier.testTag("search_also_called"))
        others.forEach{card->
            Row(Modifier.fillMaxWidth().heightIn(min=RiffSearch.songRow).riffClickable(label=card.title,onClick={
                onRecord(card);openSearchCard(card,dispatch)
            }).padding(horizontal=RiffSpace.item),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                Box(Modifier.size(RiffSearch.songArtwork).clip(RoundedCornerShape(RiffRadius.artwork)).background(RiffColors.white.copy(alpha=RiffHome.placeholder))) {
                    Box(Modifier.matchParentSize().trackArtwork(card.song(),requestPixels=128))
                }
                Column(Modifier.weight(1f)) {
                    RiffText(card.title,style=RiffText.body)
                    val artist=remember(card.subtitle){playerArtistLabel(card.subtitle)}
                    if(artist.isNotBlank())SearchArtistLine(searchSongLine(card.subtitle),artist,card.artistId,onArtist,
                        Modifier.testTag("search_artist:${card.key()}"))
                    else RiffText(kindLabel(card.kind),style=RiffText.subtitle,color=RiffColors.muted)
                }
                RiffText(kindLabel(card.kind),style=RiffText.subtitle,color=RiffColors.muted)
            }
        }
    }
}

/** T6.6: the Best Match card grows once the answer settles - its cover from 128 dp to the wide 160 dp - as the phone's. */
@Composable internal fun SearchTopCard(card:ProviderHomeCard,dispatch:HostCommandSink,line:String=topResultLine(card),
    tag:String="search_top",onRecord:(ProviderHomeCard)->Unit={},onOpenArtist:((String,String?)->Unit)?=null) {
    val motion=LocalMotionPolicy.current
    var grown by remember(card.key()){mutableStateOf(motion.reduced)}
    LaunchedEffect(card.key()){ if(!grown){ delay(BestMatchGrowDelayMs); grown=true } }
    val art by animateDpAsState(if(grown) RiffSearch.wideArt else SearchBestSmallArt,GlassMotion.timed(GlassMotion.selectionMs,motion),label="best match cover")
    val action={
        onRecord(card)
        if(card.kind==CatalogKind.Artist)openSearchArtist(card.title,card.browseId?:card.artistId,dispatch)
        else openSearchCard(card,dispatch)
        Unit
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(RiffRadius.card))
        .riffGlass(RiffGlassRole.Card,RoundedCornerShape(RiffRadius.card))
        .riffClickable(label=card.title,onClick=action).testTag(tag)
        .padding(RiffSpace.block),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(RiffSpace.section)) {
        Box(Modifier.size(art)
            .clip(if(card.kind==CatalogKind.Artist)CircleShape else RoundedCornerShape(RiffRadius.card))) {
            Box(Modifier.matchParentSize().trackArtwork(card.song(),requestPixels=512))
            if(card.kind==CatalogKind.Live)RiffLiveBadge(card.title,Modifier.align(Alignment.TopStart).padding(RiffHome.liveGap))
        }
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            RiffText(card.title,style=RiffText.headline.copy(fontSize=RiffSearch.wideName),maxLines=2)
            val artist=remember(card.subtitle){playerArtistLabel(card.subtitle)}
            if(card.kind!=CatalogKind.Artist&&artist.isNotBlank()&&onOpenArtist!=null)
                SearchArtistLine(line,artist,card.artistId,onOpenArtist,Modifier.testTag("search_best_artist:${card.key()}"))
            else RiffText(line,style=RiffText.body,color=RiffColors.muted,maxLines=2)
        }
        Box(Modifier.size(RiffSearch.widePlay).clip(CircleShape).background(RiffColors.white)
            .riffClickable(focusShape=CircleShape,role=Role.Button,label="Play ${card.title}",hover=HoverKind.None,
                onClick={onRecord(card);if(card.videoId!=null)dispatch(DesktopCommand.PlayTrack(card.song()))
                    else card.browseId?.let{dispatch(DesktopCommand.BrowseProvider(it))}})
            .semantics{contentDescription="Play ${card.title}"},contentAlignment=Alignment.Center) {
            RiffIcon(RiffIcons.Play,tint=RiffColors.ink,modifier=Modifier.size(RiffSearch.widePlayGlyph))
        }
    }
}

/** A line whose artist name is its own button; the rest keeps the muted secondary colour. */
@Composable private fun SearchArtistLine(text:String,artistName:String,artistId:String?,onArtist:(String,String?)->Unit,
    modifier:Modifier=Modifier) {
    val at=remember(text,artistName){text.indexOf(artistName)}
    if(at<0||artistName.isBlank()){RiffText(text,style=RiffText.subtitle,color=RiffColors.muted,maxLines=1,modifier=modifier);return}
    val before=text.substring(0,at)
    val after=text.substring(at+artistName.length)
    Row(modifier,verticalAlignment=Alignment.CenterVertically) {
        if(before.isNotBlank())RiffText(before,style=RiffText.subtitle,color=RiffColors.muted,maxLines=1)
        RiffText(artistName,style=RiffText.subtitle,color=RiffColors.white,maxLines=1,
            modifier=Modifier.riffClickable(role=Role.Button,label="Open $artistName",onClick={onArtist(artistName,artistId)})
                .semantics{contentDescription="Open $artistName"})
        if(after.isNotBlank())RiffText(after,style=RiffText.subtitle,color=RiffColors.muted,maxLines=1)
    }
}

/** Change 4: songs fill two columns, top to bottom, so six fit where three did. T6.6 keeps the rows compact. */
@Composable internal fun SearchSongColumns(songs:List<SongItem>,dispatch:HostCommandSink,
    onRecord:(ProviderHomeCard)->Unit={},onArtist:(String,String?)->Unit={_,_->}) {
    val perColumn=(songs.size+RiffSearch.SONG_COLUMNS-1)/RiffSearch.SONG_COLUMNS
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSearch.songColumnGap)) {
        songs.chunked(perColumn.coerceAtLeast(1)).let{columns->columns+List(RiffSearch.SONG_COLUMNS-columns.size){emptyList()}}
            .forEach{column->
                Column(Modifier.weight(1f).testTag("song_column"),verticalArrangement=Arrangement.spacedBy(RiffSearch.songsGap)) {
                    column.forEach{SearchSongRow(it,dispatch,onRecord,onArtist)}
                }
            }
    }
}

/** The provider's song line starts with its kind ("Song · Artist"); the row already says it is a song. */
internal fun searchSongLine(line:String):String {
    val trimmed=line.trim()
    for(kind in listOf("Song","Video","Episode")) {
        if(trimmed.startsWith(kind,ignoreCase=true)) {
            val rest=trimmed.drop(kind.length).trimStart()
            if(rest.isEmpty())return ""
            if(rest.first() in "·•-|")return rest.drop(1).trim()
        }
    }
    return trimmed
}

/** A results grid for one filter: the shared tiles in as many columns as fit. */
@Composable private fun SearchResultGrid(cards:List<ProviderHomeCard>,dispatch:HostCommandSink,
    onRecord:(ProviderHomeCard)->Unit,onArtist:(String,String?)->Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns=adaptiveGridColumns(maxWidth)
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
            cards.chunked(columns).forEach{row->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                    row.forEach{card->Box(Modifier.weight(1f)){SearchShelfTile(card,dispatch,onRecord,onArtist)}}
                    repeat(columns-row.size){Box(Modifier.weight(1f)){}}
                }
            }
        }
    }
}

/** One kind's rail of the All answer: the same heading and tiles as Home, with "See all" narrowing to that kind. */
@Composable private fun SearchShelfRail(block:SearchShelfBlock,dispatch:HostCommandSink,onRecord:(ProviderHomeCard)->Unit,
    pageEnd:androidx.compose.ui.unit.Dp,onArtist:(String,String?)->Unit) {
    RiffShelf(block.label,height=RiffDesktop.providerTileWidth,endPad=pageEnd,titleStyle=RiffSearch.sectionHeading) {
        items(block.cards,key={it.key()}){card->SearchShelfTile(card,dispatch,onRecord,onArtist)}
    }
}

/** T6.6: a result tile with its artist as a button of its own, so a name always leads to the artist page. */
@Composable private fun SearchShelfTile(card:ProviderHomeCard,dispatch:HostCommandSink,onRecord:(ProviderHomeCard)->Unit,
    onArtist:(String,String?)->Unit) {
    val round=card.kind==CatalogKind.Artist
    val shape=if(round)CircleShape else RoundedCornerShape(RiffRadius.artwork)
    Column(Modifier.width(RiffDesktop.providerTileWidth).riffClickable(label=card.title,onClick={onRecord(card);openSearchCard(card,dispatch)})
        .testTag("search_tile:${card.title}")) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape)
            .background(RiffColors.white.copy(alpha=RiffHome.placeholder))
            .testTag(if(round) "search_tile_round:${card.title}" else "search_tile_square:${card.title}")) {
            Box(Modifier.matchParentSize().trackArtwork(card.song(),requestPixels=512))
            if(card.kind==CatalogKind.Live)RiffLiveBadge(card.title,Modifier.align(Alignment.TopStart).padding(RiffHome.liveGap))
        }
        RiffText(card.title,style=RiffText.rowTitle.copy(fontSize=RiffHome.tileName),maxLines=2,
            textAlign=if(round)androidx.compose.ui.text.style.TextAlign.Center else null,
            modifier=Modifier.fillMaxWidth().padding(top=RiffSpace.tight))
        val artist=remember(card.subtitle){playerArtistLabel(card.subtitle)}
        if(!round&&artist.isNotBlank())SearchArtistLine(card.subtitle,artist,card.artistId,onArtist,
            Modifier.fillMaxWidth().testTag("search_tile_artist:${card.key()}"))
        else if(!round&&card.subtitle.isNotBlank())RiffText(card.subtitle,style=RiffText.subtitle,color=RiffColors.muted,maxLines=1)
    }
}

/**
 * R4.12: a table-like song row - artwork that plays on hover, title and artist, the length and a menu - as the Library
 * table shows a song. The menu is the shared song action list, so every entry is a real command. T6.6 tightens the row
 * and makes the artist name its own way to the artist page.
 */
@Composable private fun SearchSongRow(song:SongItem,dispatch:HostCommandSink,onRecord:(ProviderHomeCard)->Unit,
    onArtist:(String,String?)->Unit) {
    val motion=LocalMotionPolicy.current
    val interaction=remember{MutableInteractionSource()}
    val hovered by interaction.collectIsHoveredAsState()
    val playAlpha by animateFloatAsState(if(hovered)1f else 0f,GlassMotion.timed(GlassMotion.selectionMs,motion),
        label="search play")
    var menu by remember{mutableStateOf(false)}
    val host=LocalDesktopHost.current
    RiffSongContextMenu(song) {
    Row(Modifier.fillMaxWidth().height(RiffSearchCompactSongRow).hoverable(interaction)
        .riffClickable(label=song.title,onClick={onRecord(song.homeCardForSearch());dispatch(DesktopCommand.PlayTrack(song))})
        .padding(horizontal=RiffSpace.item),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        Box(Modifier.size(RiffSearchCompactSongArtwork).clip(RoundedCornerShape(RiffRadius.artwork))
            .riffClickable(label="Play ${song.title}",hover=HoverKind.None,
                onClick={onRecord(song.homeCardForSearch());dispatch(DesktopCommand.PlayTrack(song))})) {
            Box(Modifier.matchParentSize().trackArtwork(song))
            if(playAlpha>0f)Box(Modifier.matchParentSize().background(Color.Black.copy(alpha=RiffOpacity.selected))
                .graphicsLayer{alpha=playAlpha},contentAlignment=Alignment.Center) {
                RiffIcon(RiffIcons.Play,tint=RiffColors.white,modifier=Modifier.size(RiffSearchCompactPlayGlyph))
            }
        }
        Column(Modifier.weight(1f)) {
            RiffText(song.title,style=RiffText.body)
            SearchArtistLine(searchSongLine(song.artist),playerArtistLabel(song.artist),song.artistId,onArtist,
                Modifier.testTag("search_artist:${song.id}"))
        }
        RiffText(if(song.durationMs>0)formatDuration(song.durationMs) else "",style=RiffText.subtitle,
            color=RiffColors.muted,modifier=Modifier.width(RiffSearch.songLengthWidth),textAlign=androidx.compose.ui.text.style.TextAlign.End)
        Box {
            Box(Modifier.size(RiffSearch.more).clip(CircleShape)
                .riffClickable(focusShape=CircleShape,role=Role.Button,label="More for ${song.title}",hover=HoverKind.None,
                    onClick={if(host!=null)menu=true})
                .semantics{contentDescription="More for ${song.title}"},contentAlignment=Alignment.Center) {
                RiffIcon(RiffIcons.More,tint=RiffColors.muted,modifier=Modifier.size(RiffDesktop.largeArtworkRadius))
            }
            if(menu&&host!=null){
                val snapshot=host.snapshot
                val actions=songActions(song,ActionContext(host::dispatch,neverPlay=snapshot.neverPlayEntries,
                    accountToken=snapshot.accountToken,accountConnected=canLikeOnAccount(song,snapshot),
                    accountLiked=snapshot.accountLikes[song.accountVideoId()],
                    saved=if(snapshot.currentTrack.id==song.id&&snapshot.currentTrack.scope==song.scope)
                        snapshot.isCurrentTrackSaved else null,
                    downloaded=snapshot.downloads.any{it.job.state==com.musicglass.data.DownloadState.Complete&&it.song.id==song.id}))
                if(actions.isNotEmpty())RiffMenuPopup(actions,expanded=true,onDismiss={menu=false})
            }
        }
    }
    }
}

/** A library/search song as the card shape the rich recent store keeps (title, artist, art and the artist's id). */
internal fun SongItem.homeCardForSearch() = ProviderHomeCard(title,artist,artworkUrl,
    videoId=id.removePrefix("youtube:").takeIf{it.matches(PLAYABLE_ID)&&scope!=Scopes.LOCAL},browseId=null,
    kind=if(isEpisode)CatalogKind.Episode else if(isLive)CatalogKind.Live else CatalogKind.Song,
    artistId=artistId,albumId=albumId,album=album,durationMs=durationMs)

@Composable private fun EmptySearchResults(dispatch:HostCommandSink) {
    // Change 6: the card lines up under the heading rather than floating in the middle.
    RiffEmptyState(RiffIcons.Search, "No results", "Try a different search or another filter.",
        "Open Library", { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library)) }, alignStart = true)
}

/** The provider's kinds as the chips name them. */
internal fun kindLabel(kind:CatalogKind):String=when(kind) {
    CatalogKind.Song->"Songs";CatalogKind.Live->"Videos";CatalogKind.Album->"Albums";CatalogKind.Artist->"Artists"
    CatalogKind.Playlist->"Playlists";CatalogKind.Podcast,CatalogKind.Episode->"Podcasts"
}

@Composable private fun LyricsSearchStage(state:SearchScreenState,dispatch:HostCommandSink,modifier:Modifier) {
    val tracks=state.lyricHits.map{it.track}
    RiffTrackSelectionScope(tracks.map(::songSelectionKey),tracks.associateBy(::songSelectionKey),listKey=state.query,dispatch=dispatch){
        RiffLazyColumn(modifier.fillMaxSize().padding(horizontal=RiffDesktop.screenHorizontalInset,vertical=RiffDesktop.screenVerticalInset),contentPadding=PaddingValues(bottom=RiffPlayerBar.clearance),verticalArrangement=Arrangement.spacedBy(RiffSpace.screenEdge)){
            item {RiffText("Search",style=RiffText.largeTitle);RiffText("Complete downloads · saved lyrics only",color=RiffColors.muted)}
            item {SearchChips(listOf("All"),-1,lyrics=true,onFilter={dispatch(DesktopCommand.SetSearchMode(SearchMode.Catalog))},onLyrics={})}
            state.status?.let{message->item{RiffText(message,color=RiffColors.muted,maxLines=3)}}
            items(state.lyricHits,key={songSelectionKey(it.track)}){hit->
                Column {
                    TrackListRow(hit.track,isDownloaded=true){dispatch(DesktopCommand.PlayTrack(hit.track))}
                    val accent=LocalAccent.current
                    val text=remember(hit.excerpt,hit.highlight,accent){lyricsSearchExcerpt(hit,accent)}
                    RiffText(text,color=RiffColors.muted,maxLines=3,modifier=Modifier.padding(horizontal=RiffSpace.block))
                }
            }
        }
    }
}

internal fun lyricsSearchExcerpt(hit:LyricsSearchHit,accent:Color=Color(AccentPreset.Rose.ui)):androidx.compose.ui.text.AnnotatedString {
    val match=hit.highlight
    var start=((match?.first?:0)-100).coerceAtLeast(0)
    var end=((match?.last?:0)+160).coerceAtMost(hit.excerpt.length)
    if(start>0 && hit.excerpt[start].isLowSurrogate())start--
    if(end<hit.excerpt.length && end>0 && hit.excerpt[end-1].isHighSurrogate())end++
    return androidx.compose.ui.text.buildAnnotatedString {
        if(start>0)append("…")
        val prefix=length
        append(hit.excerpt.substring(start,end))
        if(match!=null && match.first>=start && match.last<end)addStyle(
            androidx.compose.ui.text.SpanStyle(color=accent,fontWeight=FontWeight.Bold),prefix+match.first-start,prefix+match.last+1-start)
        if(end<hit.excerpt.length)append("…")
    }
}

/**
 * Live audit, 21 November 2026: the top result's line under its name. The provider's own line usually starts with the
 * kind already ("Artist • 206M monthly audience"), which read "Artist · Artist • …"; the kind is added only when missing.
 */
internal fun topResultLine(card:ProviderHomeCard):String {
    val kind=card.kind.name
    val words=card.subtitle.trim()
    return when {
        words.isEmpty()->kind
        words.startsWith(kind,ignoreCase=true)&&words.drop(kind.length).let{it.isEmpty()||!it.first().isLetterOrDigit()}->words
        else->"$kind · $words"
    }
}

/** T6.6's compact song rows: 48 dp with a 36 dp cover, a step down from the 56 dp table row they came from. */
private val RiffSearchCompactSongRow=Riff050.Search.compactRow
private val RiffSearchCompactSongArtwork=Riff050.Search.compactArtwork
private val RiffSearchCompactPlayGlyph=Riff050.Search.compactGlyph
/** T6.6's Best Match cover starts at 128 dp and grows to the wide 160 dp once the answer settles. */
private val SearchBestSmallArt=Riff050.Search.bestSmallArt
/** T6.6's rich recent finds: a 72 dp cover, artists 56 dp round, so the row stays one short line under the artwork. */
private val RecentFindArt=Riff050.Search.recentArt
private val RecentFindArtistArt=Riff050.Search.recentArtistArt
private val RecentFindWidth=Riff050.Search.recentWidth
private val RecentFindArtistWidth=Riff050.Search.recentArtistWidth
private val RecentFindRow=Riff050.Search.recentRow

/** How long the Best Match card takes to grow once its answer settles, as the phone's does. */
private const val BestMatchGrowDelayMs=140L
