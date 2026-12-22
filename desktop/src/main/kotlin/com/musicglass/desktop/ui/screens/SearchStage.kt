@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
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
import kotlinx.coroutines.flow.distinctUntilChanged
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
    var headerScrollPx by remember { mutableFloatStateOf(0f) }
    // The list under the floating field (landing or results): focus scrolls it home so the field is never
    // focused off-screen (Ctrl+K), and a wheel turned over the field scrolls it.
    var activeList by remember { mutableStateOf<LazyListState?>(null) }
    val pageScope = rememberCoroutineScope()
    val wheelLinePx = with(LocalDensity.current) { RiffScrolling.lineDistance.toPx() }
    // Found in the 10 December bug hunt: opening Search from the sidebar left the field unfocused, so typing went
    // nowhere. The page takes the field's focus whenever it opens, as Ctrl+K already did.
    val hidden = LocalPageHidden.current
    LaunchedEffect(focusGeneration, hidden) {
        if (hidden) return@LaunchedEffect
        withFrameNanos {}
        runCatching { searchFocus.requestFocus() }
        if (focusGeneration > 0 && headerScrollPx > 0f) activeList?.scrollToItem(0)
    }
    LaunchedEffect(Unit) {
        if (state.exploreMoods.isEmpty() && state.newReleases.isEmpty()) {
            dispatch(DesktopCommand.LoadExplore)
        }
    }
    ProvidePageGround(PageGroundSpec.DarkGlow)
    if (state.mode == SearchMode.Lyrics) {
        LyricsSearchStage(state, dispatch, modifier.fillMaxSize(), searchFocus)
        return
    }

    val owner = searchRecentScope(LocalDesktopHost.current)
    var fieldFocused by remember { mutableStateOf(false) }
    var dropdownDismissed by remember { mutableStateOf(false) }
    // -1 until the arrow keys pick a row: Enter then searches for the words as typed (H1).
    var highlight by remember { mutableIntStateOf(-1) }
    var fieldBounds by remember { mutableStateOf<Rect?>(null) }

    LaunchedEffect(state.query) {
        highlight = -1
        dropdownDismissed = false
    }

    val suggestionQueries = remember(state.suggestions.queries) {
        state.suggestions.queries.take(RiffRedesignSearch.dropMaxQueries)
    }
    val quickResults = remember(state.suggestions.results) {
        state.suggestions.results.take(RiffRedesignSearch.dropMaxResults)
    }
    val hasSuggestions = suggestionQueries.isNotEmpty() || quickResults.isNotEmpty()
    // H1/H2 (22 December 2026): the page and the list no longer wait for an empty `status`, which every key sets to
    // "Searching…". The list opens over the page until something is found; a search that ends with nothing says so.
    val nothingFound = state.cards.isEmpty() && state.matches.isEmpty() && state.top == null
    val showTypingLanding = state.query.isBlank()
    val typingOverlayOpen = state.query.isNotBlank() && nothingFound && hasSuggestions && !dropdownDismissed &&
        (fieldFocused || state.updating)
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
                    highlight = if (highlight < 0) totalDropRows - 1 else (highlight - 1).mod(totalDropRows)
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

    // Track 13: ONE single persistent SearchRedesignField sits in SearchPage and NEVER unmounts when
    // typing the 1st character, toggling suggestions, clearing to empty, or transitioning to results.
    Box(modifier.fillMaxSize()) {
        // The field is composed first, so Tab reaches it before the page's results, and drawn above them (zIndex).
        val fieldTop = RiffRedesignShell.topRowMarginTop +
            RiffRedesignShell.topRowHeight +
            RiffRedesignSearch.fieldMarginTop
        Column(
            Modifier
                .zIndex(1f)
                .fillMaxWidth()
                .padding(top = fieldTop)
                .graphicsLayer {
                    translationY = if (typingOverlayOpen) 0f else -headerScrollPx
                }
                .onPointerEvent(PointerEventType.Scroll, pass = PointerEventPass.Initial) { event ->
                    val change = event.changes.firstOrNull() ?: return@onPointerEvent
                    val list = activeList ?: return@onPointerEvent
                    if (typingOverlayOpen || change.isConsumed || change.scrollDelta.y == 0f) return@onPointerEvent
                    change.consume()
                    val delta = change.scrollDelta.y * wheelLinePx
                    pageScope.launch { list.scrollBy(delta) }
                },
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
                    if (it && headerScrollPx > 0f) activeList?.let { list -> pageScope.launch { list.scrollToItem(0) } }
                },
                onKey = ::handleSearchKey,
                showFakeCaret = typingOverlayOpen && !fieldFocused && LocalRedesignScrollOffset.current > 0,
            )
        }

        if (showTypingLanding) {
            SearchLanding(
                state = state,
                dispatch = dispatch,
                recents = recents,
                typingOverlayOpen = typingOverlayOpen,
                onHeaderScrollPx = { headerScrollPx = it },
                onListState = { activeList = it },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            SearchStage(
                state = state,
                dispatch = dispatch,
                modifier = Modifier.fillMaxSize(),
                recents = recents,
                searchFocus = searchFocus,
                embedField = false,
                onHeaderScrollPx = { headerScrollPx = it },
                onListState = { activeList = it },
            )
        }

        if (typingOverlayOpen) {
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
        }

        if (typingOverlayOpen) {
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
                        .riffTypingField()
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
            .graphicsLayer {
                if (dimmed) {
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                    alpha = RiffRedesignSearch.pillsDimmedAlpha
                }
            }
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
    val fg = if (active) RiffColors.ink else RiffColors.white
    Box(
        Modifier
            .height(RiffRedesignSearch.pillHeight)
            .then(
                if (active) {
                    Modifier.clip(shape).background(RiffColors.white, shape)
                } else {
                    Modifier
                        .riffGlass(RiffGlassRole.Chip, shape, tint = RiffPageColour.button)
                        .border(
                            RiffRedesignShell.hairline,
                            RiffColors.white.copy(alpha = RiffRedesignSearch.pillRimAlpha),
                            shape,
                        )
                },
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
    typingOverlayOpen: Boolean,
    onHeaderScrollPx: (Float) -> Unit,
    onListState: (LazyListState) -> Unit,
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

    val listState = rememberRiffLazyListState()
    DisposableEffect(listState) { onListState(listState); onDispose { } }
    val scrollOffset = LocalRedesignScrollOffset.current
    LaunchedEffect(scrollOffset) {
        if (scrollOffset > 0) listState.scrollToItem(0, scrollOffset)
    }
    val latestHeaderScroll by rememberUpdatedState(onHeaderScrollPx)
    LaunchedEffect(listState) {
        snapshotFlow { if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 2000f }
            .distinctUntilChanged()
            .collect { latestHeaderScroll(it) }
    }
    val pageScrolled by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 }
    }
    ReportPageScrolled(pageScrolled)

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
                    Spacer(Modifier.height(RiffRedesignSearch.fieldHeight))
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
                            Box(Modifier.fillMaxSize().trackArtwork(card.song(owner), requestPixels = 256))
                        }
                    }
                }
            }

            if (!state.charts.isEmpty) {
                item(key = "search-landing-charts") {
                    Spacer(Modifier.height(RiffRedesignShell.shelfGap))
                    SearchChartsShelf(
                        charts = state.charts,
                        owner = owner,
                        dispatch = dispatch,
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
                dispatch(DesktopCommand.OpenBrowse(tile.browseId, tile.params, tile.title, tile.kind, tile.colorArgb))
            }
            .testTag("mood:${tile.title}"),
    ) {
        if (artTrack != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = RiffRedesignSearch.moodArtOffsetX, y = RiffRedesignSearch.moodArtOffsetY)
                    .graphicsLayer { rotationZ = RiffRedesignSearch.moodArtAngle }
                    .size(RiffRedesignSearch.moodArtSize)
                    .clip(artShape)
                    .border(RiffRedesignShell.hairline, Color.Black.copy(alpha = RiffRedesignSearch.moodArtRimAlpha), artShape)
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

/**
 * Redesign v2 T3.4: Charts shelf on Search (`02-search-charts.png`):
 * Heading with country pill + See all ›, then 3 columns side by side (Top songs, Trending, Top artists round).
 * Movement column is shown ONLY when the provider supplies movement (§8).
 */
@Composable
private fun SearchChartsShelf(
    charts: ChartsData,
    owner: String,
    dispatch: HostCommandSink,
) {
    val countryShape = RoundedCornerShape(RiffRedesignSearch.chartsCountryCorner)
    Column(Modifier.fillMaxWidth().testTag("search_charts_shelf")) {
        ShelfHeading(
            title = "Charts",
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.chartsCountryGap),
                ) {
                    Row(
                        Modifier
                            .height(RiffRedesignSearch.chartsCountryHeight)
                            .clip(countryShape)
                            .background(RiffPageColour.button)
                            .border(
                                RiffRedesignShell.hairline,
                                RiffColors.white.copy(alpha = RiffRedesignSearch.chartsCountryRimAlpha),
                                countryShape,
                            )
                            .riffClickable(
                                focusShape = countryShape,
                                role = Role.Button,
                                label = "Charts country: ${charts.countryName}",
                            ) {
                                dispatch(DesktopCommand.OpenCharts(charts.countryCode))
                            }
                            .padding(
                                start = RiffRedesignSearch.chartsCountryStartPad,
                                end = RiffRedesignSearch.chartsCountryEndPad,
                            )
                            .testTag("search_charts_country"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.chartsCountryIconGap),
                    ) {
                        RiffText(
                            text = charts.countryName,
                            style = RiffRedesignSearch.chartsCountryStyle,
                            color = RiffColors.white,
                            tracked = false,
                        )
                        RiffIcon(
                            icon = RiffIcons.ChevronDown,
                            tint = RiffColors.white,
                            modifier = Modifier.size(RiffRedesignSearch.chartsCountryIcon),
                        )
                    }
                    SearchSeeAllChevron(
                        sectionLabel = "Charts",
                        onClick = { dispatch(DesktopCommand.OpenCharts(charts.countryCode)) },
                    )
                }
            },
        )
        val columns = buildList {
            if (charts.topSongs.isNotEmpty()) add(Triple("Top songs", "this week", charts.topSongs.take(RiffRedesignSearch.chartsShelfRows)) to false)
            if (charts.trending.isNotEmpty()) add(Triple("Trending", "rising fastest", charts.trending.take(RiffRedesignSearch.chartsShelfRows)) to false)
            if (charts.topArtists.isNotEmpty()) add(Triple("Top artists", "by listeners", charts.topArtists.take(RiffRedesignSearch.chartsShelfRows)) to true)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stacked = maxWidth < RiffRedesignSearch.splitStackBreakpoint
            if (stacked) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffRedesignShell.shelfGap)) {
                    columns.forEach { (triple, artist) ->
                        SearchChartColumn(triple.first, triple.second, triple.third, artist, owner, dispatch, Modifier.fillMaxWidth())
                    }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.chartsColumnGap),
                    verticalAlignment = Alignment.Top,
                ) {
                    columns.forEach { (triple, artist) ->
                        SearchChartColumn(
                            title = triple.first,
                            subtitle = triple.second,
                            entries = triple.third,
                            roundCover = artist,
                            owner = owner,
                            dispatch = dispatch,
                            modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchChartColumn(
    title: String,
    subtitle: String,
    entries: List<ChartEntry>,
    roundCover: Boolean,
    owner: String,
    dispatch: HostCommandSink,
    modifier: Modifier,
) {
    val showMovement = remember(entries) { entries.any { it.move != null } }
    Column(modifier) {
        Row(
            Modifier.padding(bottom = RiffRedesignSearch.chartsHeadingBottom),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.chartsHeadingGap),
        ) {
            RiffText(title, style = RiffRedesignSearch.chartsColTitleStyle, color = RiffColors.white, tracked = false)
            RiffText(subtitle, style = RiffRedesignSearch.chartsColSubStyle, color = RiffColors.muted, tracked = false)
        }
        entries.forEach { entry ->
            val coverShape = if (roundCover) CircleShape else RoundedCornerShape(RiffRedesignSearch.chartsCoverCorner)
            val rowShape = RoundedCornerShape(RiffRedesignShell.songRowCorner)
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(RiffRedesignSearch.chartsRowHeight)
                    .clip(rowShape)
                    .riffClickable(focusShape = rowShape, role = Role.Button, label = entry.card.title) {
                        openSearchCard(entry.card, dispatch, owner)
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.chartsRowGap),
            ) {
                RiffText(
                    text = entry.rank.toString(),
                    style = RiffRedesignSearch.chartsRankStyle,
                    color = RiffColors.white,
                    tracked = false,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    modifier = Modifier.width(RiffRedesignSearch.chartsRankWidth),
                )
                if (showMovement) {
                    Box(Modifier.width(RiffRedesignSearch.chartsMoveWidth), contentAlignment = Alignment.Center) {
                        entry.move?.let { ChartMoveIndicator(it) }
                    }
                }
                Box(
                    Modifier
                        .size(RiffRedesignSearch.chartsCoverSize)
                        .clip(coverShape)
                        .background(RiffPageColour.slot),
                ) {
                    Box(Modifier.fillMaxSize().trackArtwork(entry.card.song(owner), requestPixels = 128))
                }
                Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                    RiffText(entry.card.title, style = RiffRedesignShell.rowTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                    val line = entry.card.subtitle.ifBlank { entry.statText.orEmpty() }
                    if (line.isNotBlank()) {
                        RiffText(line, style = RiffRedesignShell.rowSubStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Shared week-on-week rank change badge used by Search Charts shelf (T3.4) and Charts page (T3.5). */
@Composable
internal fun ChartMoveIndicator(move: ChartMove, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    when (move) {
        is ChartMove.Up -> Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.chartsMoveGap),
        ) {
            RiffIcon(
                icon = RiffIcons.TriangleUp,
                tint = RiffRedesignColors.mint,
                modifier = Modifier.size(RiffRedesignSearch.chartsMoveTriSize),
            )
            RiffText(move.places.toString(), style = RiffRedesignSearch.chartsMoveStyle, color = RiffRedesignColors.mint, tracked = false)
        }
        is ChartMove.Down -> Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.chartsMoveGap),
        ) {
            RiffIcon(
                icon = RiffIcons.TriangleDown,
                tint = RiffRedesignColors.coral,
                modifier = Modifier.size(RiffRedesignSearch.chartsMoveTriSize),
            )
            RiffText(move.places.toString(), style = RiffRedesignSearch.chartsMoveStyle, color = RiffRedesignColors.coral, tracked = false)
        }
        ChartMove.Same -> RiffText(
            text = "\u2013",
            style = RiffRedesignSearch.chartsMoveStyle,
            color = RiffColors.muted.copy(alpha = RiffRedesignSearch.chartsSameAlpha),
            tracked = false,
            modifier = modifier,
        )
        ChartMove.New -> Box(
            modifier = modifier
                .wrapContentWidth(unbounded = true)
                .clip(RoundedCornerShape(RiffRedesignSearch.chartsNewCorner))
                .background(accent)
                .padding(horizontal = RiffRedesignSearch.chartsNewPadX, vertical = RiffRedesignSearch.chartsNewPadY),
            contentAlignment = Alignment.Center,
        ) {
            RiffText("NEW", style = RiffRedesignSearch.chartsNewStyle, color = RiffColors.ink, tracked = false, maxLines = 1)
        }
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
    val owner = searchRecentScope(LocalDesktopHost.current)
    fun showPage(){ if(route!=WorkspaceRoute.Search)dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search)) }
    SearchInput(state.query,{dispatch(DesktopCommand.SetSearchQuery(it));if(it.isNotBlank())showPage()},
        {query->if(query.isNotBlank()){dispatch(DesktopCommand.SubmitSearch(query));showPage()}},
        modifier,focus,state.suggestions,state.top,state.recent,
        onRemoveRecentSearch={dispatch(DesktopCommand.RemoveRecentSearch(it))},
        onOpenSearchResult={card->
            if(card.videoId!=null)dispatch(DesktopCommand.PlayTrack(card.song(owner)))
            else card.browseId?.let{dispatch(DesktopCommand.BrowseProvider(it,accountScope=owner.takeIf{s->s.startsWith("account_")}))}
        },onPlaySearchResult={dispatch(DesktopCommand.PlayTrack(it.song(owner)))},
        placeholder="Search songs, albums, artists, podcasts")
}

/**
 * Redesign v2 §10 / `LOCKED.md` "Search": on `All`, kind pills scroll to their shelf index.
 * Index 0 is the page header; index 1 is the Best Match + Songs split (when either is present);
 * shelves follow in locked order (`Artists, Albums, Videos, Playlists, Podcasts`).
 */
internal fun searchShelfItemIndex(
    top: Boolean,
    @Suppress("UNUSED_PARAMETER") alsoCalled: Boolean,
    songs: Boolean,
    blocks: List<String>,
    target: String,
): Int? {
    var index = 1
    if (top || songs) {
        if (target == "Songs" && songs) return index
        index += 1
    }
    val at = blocks.indexOf(target)
    return if (at < 0) null else index + at
}

/** One kind's shelf of the All answer, in the locked order (`LOCKED.md` "Search"). */
internal data class SearchShelfBlock(val label: String, val cards: List<ProviderHomeCard>)
internal fun searchShelfBlocks(cards: List<ProviderHomeCard>, top: ProviderHomeCard?): List<SearchShelfBlock> =
    listOf(
        "Artists" to setOf(CatalogKind.Artist),
        "Albums" to setOf(CatalogKind.Album),
        "Videos" to setOf(CatalogKind.Live),
        "Playlists" to setOf(CatalogKind.Playlist),
        "Podcasts" to setOf(CatalogKind.Podcast, CatalogKind.Episode),
    ).mapNotNull { (label, kinds) ->
        val shelf = cards.filter { it.kind in kinds && it.key() != top?.key() }
        shelf.takeIf { it.isNotEmpty() }?.let { SearchShelfBlock(label, it) }
    }

/** What follows a song's own name: "(Live)", "[Remastered]", "（…）", " - 2011 Remaster". */
private val SEARCH_TITLE_TAIL = Regex("""\s*[(\[（【].*$|\s+[-–—]\s.*$""")
private val SEARCH_NO_LETTER = Regex("""[^\p{L}\p{N}]+""")
/** T6.6: two results have the same name when this is the same; case, accents and punctuation do not count. */
internal fun searchNameKey(title: String): String {
    val bare = title.replace(SEARCH_TITLE_TAIL, "").trim().ifEmpty { title.trim() }
    return bare.lowercase().replace(SEARCH_NO_LETTER, " ").trim()
}

/**
 * T6.6: the Best Match's "Also called …" disambiguation. A second result with the same name as the best match (a live
 * version, another artist's song of that name) is called out below the shelves instead of disappearing into Songs.
 */
internal fun alsoCalled(top: ProviderHomeCard?, cards: List<ProviderHomeCard>, limit: Int = 3): List<ProviderHomeCard> {
    if (top == null) return emptyList()
    val name = searchNameKey(top.title)
    return cards.filter { it.key() != top.key() && searchNameKey(it.title) == name }
        .distinctBy { it.key() }.take(limit)
}

@Composable
internal fun SearchStage(
    state: SearchScreenState,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
    recents: RecentSearchRepository? = LocalRecentSearches.current,
    searchFocus: FocusRequester = remember { FocusRequester() },
    initialFilter: String = "All",
    embedField: Boolean = true,
    onHeaderScrollPx: (Float) -> Unit = {},
    onListState: (LazyListState) -> Unit = {},
) {
    if (state.mode == SearchMode.Lyrics) {
        LyricsSearchStage(state, dispatch, modifier, searchFocus)
        return
    }
    val query = state.query
    val cards = state.cards
    val motion = LocalMotionPolicy.current
    val scope = rememberCoroutineScope()
    val owner = searchRecentScope(LocalDesktopHost.current)
    val songs = remember(cards, state.matches, state.top) {
        val providerSongs = cards.filter { it.kind == CatalogKind.Song && it.videoId != null && it.key() != state.top?.key() }.map { it.song(owner) }
        val matches = state.matches.filter { it.scope == Scopes.LOCAL || cards.isEmpty() }
        (matches + providerSongs).distinctBy { it.scope to it.id }
    }
    var filter by remember(query, initialFilter) { mutableStateOf(initialFilter) }
    var sort by remember(query) { mutableStateOf(SearchResultSort.Relevance) }
    val ordered = remember(sort, state.top, cards, songs) { sortSearchResults(sort, state.top, cards, songs) }
    val blocks = remember(ordered) { searchShelfBlocks(ordered.cards, ordered.top) }
    val also = remember(ordered) { alsoCalled(ordered.top, ordered.cards) }
    val hasResults = ordered.top != null || ordered.cards.isNotEmpty() || ordered.songs.isNotEmpty()
    val listState = rememberRiffLazyListState()
    DisposableEffect(listState) { onListState(listState); onDispose { } }
    var activeTag by remember(query, initialFilter) { mutableStateOf(initialFilter) }
    val record = rememberRecentRecorder(recents, query)

    val scrollOffset = LocalRedesignScrollOffset.current
    LaunchedEffect(scrollOffset) {
        if (scrollOffset > 0) listState.scrollToItem(0, scrollOffset)
    }
    // Owner's bug round, 10 December 2026 (SE2): the field and the category pills stay put and only the results
    // scroll, so the floating field above this page is never moved by the list.
    val latestHeaderScroll by rememberUpdatedState(onHeaderScrollPx)
    LaunchedEffect(Unit) { latestHeaderScroll(0f) }
    // SE1: a category with nothing in these results says so and leaves the results as they are.
    var missingKind by remember(query) { mutableStateOf<String?>(null) }
    val pageScrolled by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 }
    }
    ReportPageScrolled(pageScrolled)

    fun pickFilter(label: String, narrow: Boolean = false) {
        if (label == "Lyrics in downloads" || label == "Lyrics") {
            dispatch(DesktopCommand.SetSearchMode(SearchMode.Lyrics))
            return
        }
        missingKind = null
        if (!narrow && filter == "All" && label != "All" && hasResults) {
            val target = searchShelfItemIndex(ordered.top != null, also.isNotEmpty(), ordered.songs.isNotEmpty(), blocks.map { it.label }, label)
            if (target != null) {
                activeTag = label
                // The head no longer sits in the list (SE2), so the list's items are one fewer than the helper counts.
                val at = target - 1
                scope.launch {
                    if (motion.reduced) listState.scrollToItem(at) else listState.animateScrollToItem(at)
                }
                return
            }
            // Owner's bug round, 10 December 2026 (SE1): an empty category used to narrow the page to nothing, and every
            // pill after it narrowed too instead of bringing its shelf to the top.
            missingKind = label
            return
        }
        if (filter == "All" && label == "All") {
            activeTag = "All"
            scope.launch {
                if (motion.reduced) listState.scrollToItem(0) else listState.animateScrollToItem(0)
            }
            return
        }
        filter = label
        activeTag = label
    }

    Column(modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().testTag("search_fixed_header")) {
                PageTitleRow(
                    title = "Search",
                    account = state.account,
                    accountName = state.accountName,
                    avatarKey = state.avatarKey,
                    onAccount = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings)) },
                )
                Spacer(Modifier.height(RiffRedesignSearch.fieldMarginTop))
                if (embedField) {
                    SearchRedesignField(
                        query = state.query,
                        onQuery = { dispatch(DesktopCommand.SetSearchQuery(it)) },
                        onSubmit = { if (it.isNotBlank()) dispatch(DesktopCommand.SubmitSearch(it)) },
                        focus = searchFocus,
                    )
                } else {
                    Spacer(Modifier.height(RiffRedesignSearch.fieldHeight))
                }
                Spacer(Modifier.height(RiffRedesignSearch.pillsMarginTop))
                SearchRedesignPills(
                    kinds = SEARCH_KIND_PILLS,
                    selectedKind = if (filter == "All") activeTag else filter,
                    lyricsSelected = false,
                    onSelectKind = { pickFilter(it) },
                    onSelectLyrics = { dispatch(DesktopCommand.SetSearchMode(SearchMode.Lyrics)) },
                )
                (missingKind?.let { "No ${it.lowercase()} for \"$query\"" } ?: state.status)?.let { message ->
                    Spacer(Modifier.height(RiffRedesignShell.shelfHeadBottom))
                    RiffText(message, style = RiffRedesignShell.rowSubStyle, color = RiffColors.muted, tracked = false,
                        modifier = Modifier.testTag("search_notice"))
                }
            }
    RiffLazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth().weight(1f),
        contentPadding = PaddingValues(bottom = LocalPageBottomClearance.current),
    ) {

        when {
            filter == "All" && hasResults -> {
                if (ordered.top != null || ordered.songs.isNotEmpty()) {
                    item(key = "search-top-split") {
                        Spacer(Modifier.height(RiffRedesignSearch.resultsTopGap))
                        SearchResultsTopSplit(
                            top = ordered.top,
                            songs = ordered.songs,
                            playingTrackId = state.playingTrackId,
                            owner = owner,
                            dispatch = dispatch,
                            onRecord = record,
                            onSeeAllSongs = { pickFilter("Songs", narrow = true) },
                            onOpenArtist = { name, id -> openSearchArtist(name, id, dispatch) },
                        )
                    }
                }
                blocks.forEach { block ->
                    item(key = "search-shelf:${block.label}") {
                        Spacer(Modifier.height(RiffRedesignShell.shelfGap))
                        SearchResultsShelf(
                            block = block,
                            owner = owner,
                            dispatch = dispatch,
                            onRecord = record,
                            onSeeAll = { pickFilter(block.label, narrow = true) },
                        )
                    }
                }
                if (also.isNotEmpty()) {
                    item(key = "search-also") {
                        Spacer(Modifier.height(RiffRedesignShell.shelfGap))
                        AlsoCalledBlock(
                            top = ordered.top,
                            others = also,
                            dispatch = dispatch,
                            onArtist = { name, id -> openSearchArtist(name, id, dispatch) },
                            onRecord = record,
                        )
                    }
                }
            }
            filter == "All" && !state.updating -> item(key = "search-empty") {
                Spacer(Modifier.height(RiffRedesignSearch.resultsTopGap))
                EmptySearchResults(dispatch)
            }
            filter == "All" -> Unit
            filter == "Songs" -> {
                item(key = "search-songs-filtered") {
                    Spacer(Modifier.height(RiffRedesignSearch.resultsTopGap))
                    Column(Modifier.fillMaxWidth()) {
                        ShelfHeading(
                            title = "Songs",
                            trailing = {
                                SortChip(
                                    label = "Sort: ${sort.label}",
                                    onClick = {
                                        sort = if (sort == SearchResultSort.Title) SearchResultSort.Relevance else SearchResultSort.Title
                                    },
                                    modifier = Modifier.testTag("search_sort"),
                                )
                            },
                        )
                        if (ordered.songs.isEmpty()) {
                            EmptySearchResults(dispatch)
                        } else {
                            ordered.songs.forEach { song ->
                                SearchResultSongRow(
                                    song = song,
                                    playing = state.playingTrackId.isNotBlank() && song.id == state.playingTrackId,
                                    dispatch = dispatch,
                                    onRecord = record,
                                    onArtist = { name, id -> openSearchArtist(name, id, dispatch) },
                                )
                            }
                        }
                    }
                }
            }
            else -> {
                val label = filter
                val filtered = ordered.cards.filter { kindLabel(it.kind) == label }
                item(key = "search-kind-filtered") {
                    Spacer(Modifier.height(RiffRedesignSearch.resultsTopGap))
                    Column(Modifier.fillMaxWidth()) {
                        ShelfHeading(
                            title = label,
                            trailing = {
                                SortChip(
                                    label = "Sort: ${sort.label}",
                                    onClick = {
                                        sort = if (sort == SearchResultSort.Title) SearchResultSort.Relevance else SearchResultSort.Title
                                    },
                                    modifier = Modifier.testTag("search_sort"),
                                )
                            },
                        )
                        if (filtered.isEmpty()) {
                            EmptySearchResults(dispatch)
                        } else {
                            SearchResultGrid(filtered, owner, dispatch, record)
                        }
                    }
                }
            }
        }
    }
}
}

@Composable
private fun SearchResultsTopSplit(
    top: ProviderHomeCard?,
    songs: List<SongItem>,
    playingTrackId: String,
    owner: String,
    dispatch: HostCommandSink,
    onRecord: (ProviderHomeCard) -> Unit,
    onSeeAllSongs: () -> Unit,
    onOpenArtist: (String, String?) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth < RiffRedesignSearch.splitStackBreakpoint
        val both = top != null && songs.isNotEmpty()
        if (stacked || !both) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffRedesignShell.shelfGap)) {
                if (top != null) {
                    SearchTopCard(
                        card = top,
                        dispatch = dispatch,
                        owner = owner,
                        onRecord = onRecord,
                        onOpenArtist = onOpenArtist,
                        modifier = Modifier.widthIn(max = RiffRedesignSearch.bestWidth).fillMaxWidth(),
                    )
                }
                if (songs.isNotEmpty()) {
                    SearchResultsSongsColumn(
                        songs = songs,
                        playingTrackId = playingTrackId,
                        dispatch = dispatch,
                        onRecord = onRecord,
                        onSeeAll = onSeeAllSongs,
                        onOpenArtist = onOpenArtist,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            val cardWidth = minOf(RiffRedesignSearch.bestWidth, maxWidth * RiffRedesignSearch.bestWidthFraction)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.splitGap),
                verticalAlignment = Alignment.Top,
            ) {
                SearchTopCard(
                    card = top!!,
                    dispatch = dispatch,
                    owner = owner,
                    onRecord = onRecord,
                    onOpenArtist = onOpenArtist,
                    modifier = Modifier.width(cardWidth),
                )
                SearchResultsSongsColumn(
                    songs = songs,
                    playingTrackId = playingTrackId,
                    dispatch = dispatch,
                    onRecord = onRecord,
                    onSeeAll = onSeeAllSongs,
                    onOpenArtist = onOpenArtist,
                    modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                )
            }
        }
    }
}

@Composable
private fun SearchResultsSongsColumn(
    songs: List<SongItem>,
    playingTrackId: String,
    dispatch: HostCommandSink,
    onRecord: (ProviderHomeCard) -> Unit,
    onSeeAll: () -> Unit,
    onOpenArtist: (String, String?) -> Unit,
    modifier: Modifier,
) {
    Column(modifier.testTag("results_songs")) {
        ShelfHeading(
            title = "Songs",
            trailing = {
                SearchSeeAllChevron(sectionLabel = "Songs", onClick = onSeeAll)
            },
        )
        songs.take(RiffRedesignSearch.resultsSongsMax).forEach { song ->
            SearchResultSongRow(
                song = song,
                playing = playingTrackId.isNotBlank() && song.id == playingTrackId,
                dispatch = dispatch,
                onRecord = onRecord,
                onArtist = onOpenArtist,
            )
        }
    }
}

@Composable
private fun SearchResultsShelf(
    block: SearchShelfBlock,
    owner: String,
    dispatch: HostCommandSink,
    onRecord: (ProviderHomeCard) -> Unit,
    onSeeAll: () -> Unit,
) {
    if (block.label == "Videos") {
        Column(Modifier.fillMaxWidth()) {
            ShelfHeading(
                title = block.label,
                trailing = { SearchSeeAllChevron(sectionLabel = block.label, onClick = onSeeAll) },
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val count = shelfColumnCount(maxWidth, RiffRedesignSearch.resultsVideoWidth, RiffRedesignShell.shelfCoverGap)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignShell.shelfCoverGap),
                ) {
                    block.cards.take(count).forEach { card ->
                        SearchVideoResultCard(card, owner, dispatch, onRecord)
                    }
                }
            }
        }
    } else {
        val tileWidth = if (block.label == "Artists") RiffRedesignSearch.resultsArtistTile else RiffRedesignSearch.resultsAlbumTile
        CoverShelf(
            title = block.label,
            items = block.cards,
            tileWidth = tileWidth,
            trailing = { SearchSeeAllChevron(sectionLabel = block.label, onClick = onSeeAll) },
        ) { card, width ->
            val round = card.kind == CatalogKind.Artist
            CoverCard(
                title = card.title,
                subtitle = if (round) topResultLine(card) else card.subtitle,
                width = width,
                round = round,
                onClick = { onRecord(card); openSearchCard(card, dispatch, owner) },
                onPlay = if (card.videoId != null) {
                    { onRecord(card); dispatch(DesktopCommand.PlayTrack(card.song(owner))) }
                } else null,
                modifier = Modifier.testTag("search_tile:${card.title}"),
            ) {
                Box(Modifier.fillMaxSize().trackArtwork(card.song(owner), requestPixels = 256))
            }
        }
    }
}

@Composable
private fun SearchVideoResultCard(
    card: ProviderHomeCard,
    owner: String,
    dispatch: HostCommandSink,
    onRecord: (ProviderHomeCard) -> Unit,
) {
    val shape = RoundedCornerShape(RiffRedesignShell.coverCorner)
    Column(
        Modifier
            .width(RiffRedesignSearch.resultsVideoWidth)
            .riffClickable(focusShape = shape, role = Role.Button, label = card.title) {
                onRecord(card)
                openSearchCard(card, dispatch, owner)
            }
            .testTag("search_tile:${card.title}"),
    ) {
        Box(
            Modifier
                .width(RiffRedesignSearch.resultsVideoWidth)
                .height(RiffRedesignSearch.resultsVideoHeight)
                .clip(shape)
                .background(RiffPageColour.slot),
        ) {
            Box(Modifier.fillMaxSize().trackArtwork(card.song(owner), requestPixels = 256))
        }
        Spacer(Modifier.height(RiffRedesignShell.coverTitleTop))
        RiffText(card.title, style = RiffRedesignShell.rowTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1)
        val line = withPlayCount(card.subtitle, rememberPlayCount(card))
        if (line.isNotBlank()) {
            Spacer(Modifier.height(RiffRedesignShell.coverSubTop))
            RiffText(line, style = RiffRedesignShell.rowSubStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
        }
    }
}

/** T6.6: a tapped result is kept as a rich recent find; no store means the snapshot's text history is the fallback. */
@Composable private fun rememberRecentRecorder(recents: RecentSearchRepository?, query: String): (ProviderHomeCard) -> Unit {
    val owner = searchRecentScope(LocalDesktopHost.current)
    val scope = rememberCoroutineScope()
    return remember(recents, query, owner) {
        { card ->
            if (card.videoId != null || card.browseId != null) {
                recents?.let { repo ->
                    val record = searchRecentRecord(owner, query, card)
                    scope.launch(Dispatchers.IO) { runCatching { repo.record(record) } }
                }
            }
        }
    }
}

/** "Also called “Levitating”": the same name, other versions or artists, below the shelves. */
@Composable
private fun AlsoCalledBlock(
    top: ProviderHomeCard?,
    others: List<ProviderHomeCard>,
    dispatch: HostCommandSink,
    onArtist: (String, String?) -> Unit,
    onRecord: (ProviderHomeCard) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        ShelfHeading(
            title = "Also called \u201C${searchNameKey(top?.title.orEmpty()).ifBlank { top?.title.orEmpty() }}\u201D",
            modifier = Modifier.testTag("search_also_called"),
        )
        others.forEach { card ->
            val shape = RoundedCornerShape(RiffRedesignShell.songRowCorner)
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(RiffRedesignShell.songRowHeight)
                    .clip(shape)
                    .riffClickable(focusShape = shape, role = Role.Button, label = card.title) {
                        onRecord(card)
                        openSearchCard(card, dispatch)
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.resultsSongGap),
            ) {
                Box(
                    Modifier
                        .size(RiffRedesignShell.songCoverSize)
                        .clip(RoundedCornerShape(RiffRedesignShell.songCoverCorner))
                        .background(RiffPageColour.slot),
                ) {
                    Box(Modifier.fillMaxSize().trackArtwork(card.song(), requestPixels = 128))
                }
                Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                    RiffText(card.title, style = RiffRedesignShell.rowTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                    val artist = remember(card.subtitle) { playerArtistLabel(card.subtitle) }
                    if (artist.isNotBlank()) {
                        SearchArtistLine(
                            withPlayCount(searchSongLine(card.subtitle), rememberPlayCount(card)),
                            artist,
                            card.artistId,
                            onArtist,
                            Modifier.testTag("search_artist:${card.key()}"),
                        )
                    } else {
                        RiffText(kindLabel(card.kind), style = RiffRedesignShell.rowSubStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
                    }
                }
                RiffText(kindLabel(card.kind), style = RiffRedesignShell.rowSubStyle, color = RiffColors.muted, tracked = false)
            }
        }
    }
}

/**
 * Redesign v2 Search Best Match card (`02-search.html .best`):
 * 560 × 470 dp card in the cover's colour + sheen, 260 dp cover, 34/700 title, subtitle,
 * pink Play pill, Shuffle & More 44 dp round buttons.
 */
@Composable
internal fun SearchTopCard(
    card: ProviderHomeCard,
    dispatch: HostCommandSink,
    line: String = topResultLine(card),
    tag: String = "search_top",
    owner: String = Scopes.GUEST,
    onRecord: (ProviderHomeCard) -> Unit = {},
    onOpenArtist: ((String, String?) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val host = LocalDesktopHost.current
    var menuOpen by remember { mutableStateOf(false) }
    val track = remember(card, owner) { card.song(owner) }
    val rawColour by rememberArtworkColour(track)
    val cardTone = remember(rawColour) {
        if (rawColour == RiffColors.raised) RiffRedesignSearch.bestFallbackColor
        else pageTone(rawColour)
    }
    val shape = RoundedCornerShape(RiffRedesignSearch.bestCorner)
    val coverShape = if (card.kind == CatalogKind.Artist) CircleShape else RoundedCornerShape(RiffRedesignSearch.bestCoverCorner)
    val openAction = {
        onRecord(card)
        if (card.kind == CatalogKind.Artist) openSearchArtist(card.title, card.browseId ?: card.artistId, dispatch)
        else openSearchCard(card, dispatch, owner)
    }
    val playAction = {
        onRecord(card)
        if (card.videoId != null) dispatch(DesktopCommand.PlayTrack(track))
        else card.browseId?.let { dispatch(DesktopCommand.BrowseProvider(it)) }
        Unit
    }
    val subtitleLine = remember(card, line) {
        val count = card.facts?.count?.takeIf { it.isNotBlank() && !line.contains(it, ignoreCase = true) }
        if (count != null) "$line \u00b7 $count" else line
    }
    val isArtistCard = card.kind == CatalogKind.Artist
    Box(
        modifier = modifier
            .height(RiffRedesignSearch.bestHeight)
            .clip(shape)
            .background(cardTone)
            .riffClickable(focusShape = shape, role = Role.Button, label = card.title, onClick = openAction)
            .testTag(tag),
    ) {
        if (isArtistCard) {
            // Track 13: artist Best Match fills the entire square card with the artist photo + bottom readability scrim.
            Box(Modifier.matchParentSize().trackArtwork(track, requestPixels = 512))
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            RiffOpacity.transparent to Color.Transparent,
                            RiffRedesignHome.dialTileFadeMid to Color.Black.copy(alpha = RiffRedesignHome.dialTileFadeMidAlpha),
                            RiffOpacity.opaque to Color.Black.copy(alpha = RiffRedesignHome.dialTileFadeBottomAlpha),
                        ),
                    ),
            )
        } else {
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                RiffColors.white.copy(alpha = RiffRedesignSearch.bestSheenTopAlpha),
                                Color.Black.copy(alpha = RiffRedesignSearch.bestSheenBottomAlpha),
                            ),
                        ),
                    ),
            )
        }
        Column(Modifier.fillMaxSize().padding(RiffRedesignSearch.bestPad)) {
            if (isArtistCard) {
                Spacer(Modifier.weight(RiffRedesignShell.fullFraction))
            } else {
                Box(
                    Modifier
                        .size(RiffRedesignSearch.bestCoverSize)
                        .shadow(RiffRedesignSearch.bestCoverShadow, coverShape)
                        .clip(coverShape)
                        .background(RiffPageColour.slot),
                ) {
                    Box(Modifier.fillMaxSize().trackArtwork(track, requestPixels = 512))
                    if (card.kind == CatalogKind.Live) {
                        RiffLiveBadge(card.title, Modifier.align(Alignment.TopStart).padding(RiffHome.liveGap))
                    }
                }
                Spacer(Modifier.height(RiffRedesignSearch.bestTitleTop))
            }
            RiffText(
                text = card.title,
                style = RiffRedesignSearch.bestTitleStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
            )
            Spacer(Modifier.height(RiffRedesignSearch.bestSubTop))
            val artist = remember(card.subtitle) { playerArtistLabel(card.subtitle) }
            if (card.kind != CatalogKind.Artist && artist.isNotBlank() && onOpenArtist != null) {
                SearchArtistLine(
                    text = subtitleLine,
                    artistName = artist,
                    artistId = card.artistId,
                    onArtist = onOpenArtist,
                    style = RiffRedesignSearch.bestSubStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignSearch.bestSubAlpha),
                    modifier = Modifier.testTag("search_best_artist:${card.key()}"),
                )
            } else {
                RiffText(
                    text = subtitleLine,
                    style = RiffRedesignSearch.bestSubStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignSearch.bestSubAlpha),
                    tracked = false,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(RiffRedesignSearch.bestActsTop))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.bestActsGap),
            ) {
                val playShape = RoundedCornerShape(RiffRedesignSearch.bestPlayCorner)
                Row(
                    Modifier
                        .height(RiffRedesignSearch.bestPlayHeight)
                        .clip(playShape)
                        .background(accent)
                        .riffClickable(focusShape = playShape, role = Role.Button, label = "Play ${card.title}", onClick = playAction)
                        .semantics { contentDescription = "Play ${card.title}" }
                        .padding(start = RiffRedesignSearch.bestPlayStartPad, end = RiffRedesignSearch.bestPlayEndPad),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.bestPlayGap),
                ) {
                    RiffIcon(RiffIcons.Play, tint = RiffColors.ink, modifier = Modifier.size(RiffRedesignSearch.bestPlayIcon))
                    RiffText("Play", style = RiffRedesignSearch.bestPlayStyle, color = RiffColors.ink, tracked = false)
                }
                Box(
                    Modifier
                        .size(RiffRedesignSearch.bestRoundSize)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = RiffRedesignSearch.bestRoundFillAlpha))
                        .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Shuffle ${card.title}") {
                            dispatch(DesktopCommand.ToggleShuffle)
                            playAction()
                        }
                        .semantics { contentDescription = "Shuffle ${card.title}" },
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(RiffIcons.Shuffle, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignSearch.bestRoundIcon))
                }
                Box {
                    Box(
                        Modifier
                            .size(RiffRedesignSearch.bestRoundSize)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = RiffRedesignSearch.bestRoundFillAlpha))
                            .riffClickable(focusShape = CircleShape, role = Role.Button, label = "More for ${card.title}") {
                                if (host != null) menuOpen = true
                            }
                            .semantics { contentDescription = "More for ${card.title}" },
                        contentAlignment = Alignment.Center,
                    ) {
                        RiffIcon(RiffIcons.More, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignSearch.bestRoundIcon))
                    }
                    if (menuOpen && host != null && card.videoId != null) {
                        val snapshot = host.snapshot
                        val actions = songActions(
                            track,
                            ActionContext(
                                host::dispatch,
                                neverPlay = snapshot.neverPlayEntries,
                                accountToken = snapshot.accountToken,
                                accountConnected = canLikeOnAccount(track, snapshot),
                                accountLiked = snapshot.accountLikes[track.accountVideoId()],
                                saved = if (snapshot.currentTrack.id == track.id && snapshot.currentTrack.scope == track.scope) {
                                    snapshot.isCurrentTrackSaved
                                } else null,
                                downloaded = isSongDownloaded(snapshot, track),
                            ),
                        )
                        if (actions.isNotEmpty()) RiffMenuPopup(actions, expanded = true, onDismiss = { menuOpen = false })
                    }
                }
            }
        }
    }
}

/** A line whose artist name is its own button; the rest keeps the secondary colour. */
@Composable
private fun SearchArtistLine(
    text: String,
    artistName: String,
    artistId: String?,
    onArtist: (String, String?) -> Unit,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = RiffRedesignShell.rowSubStyle,
    color: Color = RiffColors.muted,
) {
    val at = remember(text, artistName) { text.indexOf(artistName) }
    if (at < 0 || artistName.isBlank()) {
        RiffText(text, style = style, color = color, tracked = false, maxLines = 1, modifier = modifier)
        return
    }
    val before = text.substring(0, at)
    val after = text.substring(at + artistName.length)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (before.isNotEmpty()) RiffText(before, style = style, color = color, tracked = false, maxLines = 1)
        RiffText(
            artistName,
            style = style,
            color = color,
            tracked = false,
            maxLines = 1,
            modifier = Modifier
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClickLabel = "Open $artistName",
                    onClick = { onArtist(artistName, artistId) },
                )
                .semantics { contentDescription = "Open $artistName" },
        )
        if (after.isNotEmpty()) RiffText(after, style = style, color = color, tracked = false, maxLines = 1)
    }
}

/** Two-column song list kept for LibraryStage until T4.1 rebuilds Library. */
@Composable
internal fun SearchSongColumns(
    songs: List<SongItem>,
    dispatch: HostCommandSink,
    onRecord: (ProviderHomeCard) -> Unit = {},
    onArtist: (String, String?) -> Unit = { _, _ -> },
) {
    val perColumn = (songs.size + RiffSearch.SONG_COLUMNS - 1) / RiffSearch.SONG_COLUMNS
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffSearch.songColumnGap)) {
        songs.chunked(perColumn.coerceAtLeast(1))
            .let { cols -> cols + List(RiffSearch.SONG_COLUMNS - cols.size) { emptyList() } }
            .forEach { column ->
                Column(Modifier.weight(RiffRedesignShell.fullFraction).testTag("song_column")) {
                    column.forEach { SearchResultSongRow(it, playing = false, dispatch = dispatch, onRecord = onRecord, onArtist = onArtist) }
                }
            }
    }
}

/** The provider's song line starts with its kind ("Song · Artist"); the row already says it is a song. */
internal fun searchSongLine(line: String): String {
    val trimmed = line.trim()
    for (kind in listOf("Song", "Video", "Episode")) {
        if (trimmed.startsWith(kind, ignoreCase = true)) {
            val rest = trimmed.drop(kind.length).trimStart()
            if (rest.isEmpty()) return ""
            if (rest.first() in "·•-|") return rest.drop(1).trim()
        }
    }
    return trimmed
}

/** A results grid for one narrowed filter. */
@Composable
private fun SearchResultGrid(
    cards: List<ProviderHomeCard>,
    owner: String,
    dispatch: HostCommandSink,
    onRecord: (ProviderHomeCard) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val tileWidth = if (cards.firstOrNull()?.kind == CatalogKind.Artist) {
            RiffRedesignSearch.resultsArtistTile
        } else {
            RiffRedesignSearch.resultsAlbumTile
        }
        val columns = shelfColumnCount(maxWidth, tileWidth, RiffRedesignSearch.resultsGridGap)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffRedesignSearch.resultsGridGap)) {
            cards.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.resultsGridGap)) {
                    row.forEach { card ->
                        val round = card.kind == CatalogKind.Artist
                        CoverCard(
                            title = card.title,
                            subtitle = if (round) topResultLine(card) else card.subtitle,
                            width = tileWidth,
                            round = round,
                            onClick = { onRecord(card); openSearchCard(card, dispatch, owner) },
                            modifier = Modifier.testTag("search_tile:${card.title}"),
                        ) {
                            Box(Modifier.fillMaxSize().trackArtwork(card.song(owner), requestPixels = 512))
                        }
                    }
                }
            }
        }
    }
}

/** Redesign v2 Search song row (`02-search.html .results-songs .song`): 60 high, 48 cover, title + artist, duration, More. */
@Composable
private fun SearchResultSongRow(
    song: SongItem,
    playing: Boolean,
    dispatch: HostCommandSink,
    onRecord: (ProviderHomeCard) -> Unit,
    onArtist: (String, String?) -> Unit,
) {
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var menu by remember { mutableStateOf(false) }
    val host = LocalDesktopHost.current
    val shape = RoundedCornerShape(RiffRedesignShell.songRowCorner)
    val rowBg = when {
        playing -> RiffColors.white.copy(alpha = RiffRedesignShell.songNowFillAlpha)
        hovered -> RiffColors.white.copy(alpha = RiffRedesignShell.songHoverFillAlpha)
        else -> Color.Transparent
    }
    RiffSongContextMenu(song) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(RiffRedesignShell.songRowHeight)
                .clip(shape)
                .background(rowBg)
                .hoverable(interaction)
                .riffClickable(focusShape = shape, role = Role.Button, label = song.title) {
                    onRecord(song.homeCardForSearch())
                    dispatch(DesktopCommand.PlayTrack(song))
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSearch.resultsSongGap),
        ) {
            Box(
                Modifier
                    .size(RiffRedesignShell.songCoverSize)
                    .clip(RoundedCornerShape(RiffRedesignShell.songCoverCorner))
                    .background(RiffPageColour.slot),
            ) {
                Box(Modifier.fillMaxSize().trackArtwork(song, requestPixels = 128))
                if (playing) PlayingBars(scrim = true)
            }
            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                RiffText(
                    text = song.title,
                    style = RiffRedesignShell.rowTitleStyle,
                    color = if (playing) accent else RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                )
                SearchArtistLine(
                    text = withPlayCount(searchSongLine(song.artist), rememberSongPlayCount(song)),
                    artistName = playerArtistLabel(song.artist),
                    artistId = song.artistId,
                    onArtist = onArtist,
                    modifier = Modifier.testTag("search_artist:${song.id}"),
                )
            }
            if (song.durationMs > 0) {
                RiffText(
                    text = formatDuration(song.durationMs),
                    style = RiffRedesignShell.rowSubStyle,
                    color = RiffColors.muted,
                    tracked = false,
                    modifier = Modifier.padding(end = RiffRedesignSearch.resultsSongTimePadEnd),
                )
            }
            Box {
                Box(
                    Modifier
                        .size(RiffRedesignSearch.resultsSongMoreSize)
                        .clip(CircleShape)
                        .riffClickable(
                            focusShape = CircleShape,
                            role = Role.Button,
                            label = "More for ${song.title}",
                            hover = HoverKind.None,
                        ) { if (host != null) menu = true }
                        .semantics { contentDescription = "More for ${song.title}" },
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(
                        RiffIcons.More,
                        tint = RiffColors.muted,
                        modifier = Modifier.size(RiffRedesignSearch.resultsSongMoreIcon),
                    )
                }
                if (menu && host != null) {
                    val snapshot = host.snapshot
                    val actions = songActions(
                        song,
                        ActionContext(
                            host::dispatch,
                            neverPlay = snapshot.neverPlayEntries,
                            accountToken = snapshot.accountToken,
                            accountConnected = canLikeOnAccount(song, snapshot),
                            accountLiked = snapshot.accountLikes[song.accountVideoId()],
                            saved = if (snapshot.currentTrack.id == song.id && snapshot.currentTrack.scope == song.scope) {
                                snapshot.isCurrentTrackSaved
                            } else null,
                            downloaded = isSongDownloaded(snapshot, song),
                        ),
                    )
                    if (actions.isNotEmpty()) RiffMenuPopup(actions, expanded = true, onDismiss = { menu = false })
                }
            }
        }
    }
}

/** A library/search song as the card shape the rich recent store keeps (title, artist, art and the artist's id). */
internal fun SongItem.homeCardForSearch() = ProviderHomeCard(
    title,
    artist,
    artworkUrl,
    videoId = id.removePrefix("youtube:").takeIf { it.matches(PLAYABLE_ID) && scope != Scopes.LOCAL },
    browseId = null,
    kind = if (isEpisode) CatalogKind.Episode else if (isLive) CatalogKind.Live else CatalogKind.Song,
    artistId = artistId,
    albumId = albumId,
    album = album,
    durationMs = durationMs,
)

@Composable
private fun EmptySearchResults(dispatch: HostCommandSink) {
    RiffEmptyState(
        RiffIcons.Search,
        "No results",
        "Try a different search or another filter.",
        "Open Library",
        { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library)) },
        alignStart = true,
    )
}

/** The provider's kinds as the chips name them. */
internal fun kindLabel(kind: CatalogKind): String = when (kind) {
    CatalogKind.Song -> "Songs"
    CatalogKind.Live -> "Videos"
    CatalogKind.Album -> "Albums"
    CatalogKind.Artist -> "Artists"
    CatalogKind.Playlist -> "Playlists"
    CatalogKind.Podcast, CatalogKind.Episode -> "Podcasts"
}

@Composable
private fun LyricsSearchStage(
    state: SearchScreenState,
    dispatch: HostCommandSink,
    modifier: Modifier,
    searchFocus: FocusRequester = remember { FocusRequester() },
) {
    val tracks = state.lyricHits.map { it.track }
    RiffTrackSelectionScope(tracks.map(::songSelectionKey), tracks.associateBy(::songSelectionKey), listKey = state.query, dispatch = dispatch) {
        RiffLazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = LocalPageBottomClearance.current),
            verticalArrangement = Arrangement.spacedBy(RiffSpace.block),
        ) {
            item(key = "lyrics-search-header") {
                Column(Modifier.fillMaxWidth()) {
                    PageTitleRow(
                        title = "Search",
                        account = state.account,
                        accountName = state.accountName,
                        avatarKey = state.avatarKey,
                        onAccount = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings)) },
                    )
                    Spacer(Modifier.height(RiffRedesignSearch.fieldMarginTop))
                    SearchRedesignField(
                        query = state.query,
                        onQuery = { dispatch(DesktopCommand.SetSearchQuery(it)) },
                        onSubmit = { if (it.isNotBlank()) dispatch(DesktopCommand.SubmitSearch(it)) },
                        focus = searchFocus,
                    )
                    Spacer(Modifier.height(RiffRedesignSearch.pillsMarginTop))
                    SearchRedesignPills(
                        kinds = SEARCH_KIND_PILLS,
                        selectedKind = "All",
                        lyricsSelected = true,
                        onSelectKind = { dispatch(DesktopCommand.SetSearchMode(SearchMode.Catalog)) },
                        onSelectLyrics = {},
                    )
                    Spacer(Modifier.height(RiffSpace.item))
                    RiffText("Complete downloads \u00b7 saved lyrics only", style = RiffRedesignShell.rowSubStyle, color = RiffColors.muted, tracked = false)
                }
            }
            state.status?.let { message ->
                item(key = "lyrics-search-status") {
                    RiffText(message, style = RiffRedesignShell.rowSubStyle, color = RiffColors.muted, tracked = false, maxLines = 3)
                }
            }
            items(state.lyricHits, key = { songSelectionKey(it.track) }) { hit ->
                Column {
                    TrackListRow(hit.track, isDownloaded = true) { dispatch(DesktopCommand.PlayTrack(hit.track)) }
                    val accent = LocalAccent.current
                    val text = remember(hit.excerpt, hit.highlight, accent) { lyricsSearchExcerpt(hit, accent) }
                    RiffText(text, color = RiffColors.muted, maxLines = 3, modifier = Modifier.padding(horizontal = RiffSpace.block))
                }
            }
        }
    }
}

internal fun lyricsSearchExcerpt(hit: LyricsSearchHit, accent: Color = Color(AccentPreset.Rose.ui)): androidx.compose.ui.text.AnnotatedString {
    val match = hit.highlight
    var start = ((match?.first ?: 0) - 100).coerceAtLeast(0)
    var end = ((match?.last ?: 0) + 160).coerceAtMost(hit.excerpt.length)
    if (start > 0 && hit.excerpt[start].isLowSurrogate()) start--
    if (end < hit.excerpt.length && end > 0 && hit.excerpt[end - 1].isHighSurrogate()) end++
    return androidx.compose.ui.text.buildAnnotatedString {
        if (start > 0) append("…")
        val prefix = length
        append(hit.excerpt.substring(start, end))
        if (match != null && match.first >= start && match.last < end) {
            addStyle(
                androidx.compose.ui.text.SpanStyle(color = accent, fontWeight = FontWeight.Bold),
                prefix + match.first - start,
                prefix + match.last + 1 - start,
            )
        }
        if (end < hit.excerpt.length) append("…")
    }
}

/**
 * Live audit, 21 November 2026: the top result's line under its name. The provider's own line usually starts with the
 * kind already ("Artist • 206M monthly audience"), which read "Artist · Artist • …"; the kind is added only when missing.
 */
internal fun topResultLine(card: ProviderHomeCard): String {
    val kind = card.kind.name
    val words = card.subtitle.trim()
    return when {
        words.isEmpty() -> kind
        words.startsWith(kind, ignoreCase = true) && words.drop(kind.length).let { it.isEmpty() || !it.first().isLetterOrDigit() } -> words
        else -> "$kind \u00b7 $words"
    }
}
