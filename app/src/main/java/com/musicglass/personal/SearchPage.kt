package com.musicglass.personal

import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One search and what it had shown. Held in memory by the shell; never saved and never shown for another account. */
internal class SearchSnapshot(val query: String, val filter: String, val authRevision: Int, val cards: List<ProviderHomeCard>, val next: String?, val tokens: PageTokens,
    /** What YouTube searched for in place of a typing mistake. */
    val corrected: String? = null)

private const val SEARCH_DEBOUNCE_MS = 450L
private const val SAME_NAME_ROWS = 5
private const val SONG_ROWS = 4
private const val SHELF_TILES = 10
/** Search uses the app's default dark glow / shell background, not cover-extracted colours (review 5.3). */
internal const val SEARCH_USES_COVER_BACKGROUND = false

/** LazyColumn item index of [target]'s heading row inside [LazyListScope.all], or null when absent (review 5.4). */
internal fun searchShelfItemIndex(view: SearchView, target: SearchShelf): Int? {
    if (view.best == null) return null
    var index = 1
    if (view.sameName.isNotEmpty()) index += 1 + view.sameName.take(SAME_NAME_ROWS).size
    for ((shelf, cards) in view.shelves) {
        if (shelf == target) return index
        index += 1 + if (shelf == SearchShelf.Songs) cards.take(SONG_ROWS).size else 1
    }
    return null
}

/** The Search tab: the field at the bottom, the best match as a large cover, and everything else under it. */
@Composable internal fun CatalogSearchScreen(model: ShellModel, bottom: Dp, playback: PlaybackGateway, provider: YouTubeMusicProvider, onNotice: (String) -> Unit) {
    val scope = rememberCoroutineScope(); val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current; val focusManager = LocalFocusManager.current
    val history = remember(context) { SearchHistory.get(context) }
    // Searches belong to the owner that made them; switching account swaps the list.
    val searchOwner = remember(provider.authRevision, provider.storageRevision) { provider.storageScopeKey() }
    LaunchedEffect(history, searchOwner) { history.bind(searchOwner) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(model.searchFocusRequest) { if (model.searchFocusRequest > 0) { delay(150); focus.requestFocus(); keyboard?.show() } }
    var typing by remember { mutableStateOf(false) }
    // The keyboard put away with the back gesture leaves the cursor in the field: that is the end of typing as well.
    val keys = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var hadKeys by remember { mutableStateOf(false) }
    LaunchedEffect(keys) { if (hadKeys && !keys) focusManager.clearFocus(); hadKeys = keys }

    // Coming back to Search (from an album, from another tab) shows the same results at once, where they were.
    val kept = remember { model.searchSnapshot?.takeIf { it.query == model.searchQuery && it.filter == model.searchFilter && it.authRevision == provider.authRevision } }
    var cards by remember { mutableStateOf(kept?.cards.orEmpty()) }
    // What the cards answer: older rows stay, dimmed, until the words typed since have an answer of their own.
    var answered by remember { mutableStateOf(kept?.query) }
    var next by remember { mutableStateOf(kept?.next) }
    // A page token is followed once in one listing, so a provider that sends one again cannot keep Load more alive.
    var pageTokens by remember { mutableStateOf(kept?.tokens ?: PageTokens()) }
    var corrected by remember { mutableStateOf(kept?.corrected) }
    // The words the listener wants as typed, whatever YouTube makes of them.
    var exactly by remember { mutableStateOf<String?>(null) }
    var mine by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(provider.authRevision) { mine = listenedArtists(context, provider) }
    fun keep() { model.searchSnapshot = SearchSnapshot(model.searchQuery, model.searchFilter, provider.authRevision, cards, next, pageTokens, corrected) }
    var loading by remember { mutableStateOf(false) }; var error by remember { mutableStateOf<String?>(null) }
    // 5.6.2: a search is under way; the rows already shown stay, dimmed, until its answer replaces them.
    var updating by remember { mutableStateOf(false) }
    // The filter the rows on screen were found with: another filter's rows would be wrong, not merely old.
    var shownFilter by remember { mutableStateOf(kept?.filter) }
    // A page that could not be added stays said on screen, next to the button that tries it again.
    var moreError by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    // Feature 7: lyrics search reads only this phone's downloads; the phrase is never sent or kept in history.
    val lyricsMode = model.searchFilter == LYRICS_SEARCH_FILTER
    var lyricHits by remember { mutableStateOf<List<LyricsSearchHit>?>(null) }
    val downloadsRevision by remember(context) { OfflineMusicStore.get(context).revision }.collectAsStateWithLifecycle()
    val lyricsRevision by remember(context) { OfflineMusicStore.get(context).lyricsRevision }.collectAsStateWithLifecycle()
    LaunchedEffect(model.searchQuery, lyricsMode, downloadsRevision, lyricsRevision) {
        if (!lyricsMode || model.searchQuery.isBlank()) { lyricHits = null; return@LaunchedEffect }
        delay(250); lyricHits = withContext(Dispatchers.IO) { LyricsSearchIndex.search(context, model.searchQuery) }
    }
    LaunchedEffect(model.searchQuery, model.searchFilter, provider.authRevision, retry, exactly) {
        loading = false
        if (lyricsMode) { cards = emptyList(); next = null; error = null; updating = false; shownFilter = null; return@LaunchedEffect }
        if (retry == 0 && model.searchSnapshot?.let { it.query == model.searchQuery && it.filter == model.searchFilter && it.authRevision == provider.authRevision && it.cards === cards } == true && exactly == null) return@LaunchedEffect
        error = null; moreError = null
        if (model.searchQuery.isBlank()) { cards = emptyList(); next = null; pageTokens = PageTokens(); updating = false; shownFilter = null; corrected = null; return@LaunchedEffect }
        // 5.6.2: typing keeps the last answer's rows on screen; a new filter or account clears them.
        if (shownFilter != model.searchFilter || model.searchSnapshot?.authRevision != provider.authRevision) { cards = emptyList(); next = null; shownFilter = null }
        updating = true; delay(SEARCH_DEBOUNCE_MS)
        val words = model.searchQuery; val filter = model.searchFilter; val exact = exactly == words && filter == "All"
        pageTokens = PageTokens()
        // Everything and its songs are asked at once: the answer for everything can leave out the very song asked for.
        coroutineScope {
            val songs = if (filter == "All") async { provider.discoverSongsBeside(words) } else null
            val found = if (exact) provider.discoverExact(words) else provider.discover(words, filter = filter)
            // An exact search takes no songs that YouTube found for its own reading of the words.
            fun merged(page: CatalogPage, beside: CatalogPage?) = if (beside == null || exact && beside.corrected != null) page.cards else searchTogether(page.cards, beside.cards, page.corrected ?: words, mine)
            fun show(page: CatalogPage, beside: CatalogPage?) { cards = merged(page, beside).distinctBy { c -> c.key() }; keep() }
            found.fold(
                onSuccess = { page ->
                    val early = songs?.let { withTimeoutOrNull(SEARCH_SONGS_GRACE_MS) { it.await() } }
                    next = pageTokens.next(page.next); shownFilter = filter; corrected = page.corrected; show(page, early?.getOrNull())
                    answered = words; updating = false
                    if (songs != null && early == null) songs.await().onSuccess { show(page, it) }
                },
                onFailure = { songs?.cancel(); cards = emptyList(); next = null; shownFilter = null; corrected = null; error = it.message; answered = words; updating = false })
        }
    }
    // Feature 24: suggestions while the field is being typed in; each key cancels the request before it.
    var suggestions by remember { mutableStateOf(SearchSuggestions()) }
    var suggestedFor by remember { mutableStateOf("") }
    val suggestionsOn = remember(context) { searchSuggestionsOn(context) }
    LaunchedEffect(model.searchQuery, typing, provider.authRevision) {
        if (!typing || !suggestionsOn || lyricsMode || model.searchQuery.isBlank()) { suggestions = SearchSuggestions(); suggestedFor = ""; return@LaunchedEffect }
        delay(SEARCH_SUGGESTIONS_DEBOUNCE_MS)
        provider.searchSuggestions(model.searchQuery).onSuccess { suggestions = it; suggestedFor = model.searchQuery }
    }
    // The typing is over: these words are a search of their own.
    fun settle() { keyboard?.hide(); focusManager.clearFocus(); if (!lyricsMode && model.searchQuery.isNotBlank()) history.record(model.searchQuery) }
    fun open(card: ProviderHomeCard) {
        if (!lyricsMode && model.searchQuery.isNotBlank()) history.record(model.searchQuery, card)
        keyboard?.hide(); focusManager.clearFocus()
        val isVideo = model.searchFilter == "Videos" || card.musicVideo
        openCatalogCard(model, card) { track ->
            val watchVideo = isVideo && !track.isLive
            if (watchVideo) {
                PlaybackModes.choose(context, station = false, watching = true)
                model.sheet = "mini"
            }
            scope.launch { playRealTrack(provider, playback, if (watchVideo) track.copy(isMusic = false) else track, onNotice, video = watchVideo) }
        }
    }
    fun openArtist(name: String, id: String?) {
        keyboard?.hide(); focusManager.clearFocus()
        openSearchArtist(model, name, id)
    }
    val voice = remember(context) { VoiceSearchController(context) }
    DisposableEffect(voice) { onDispose { voice.close() } }
    fun listen() = voice.start { model.searchQuery = it; if (model.searchFilter != LYRICS_SEARCH_FILTER) model.searchFilter = "All"; settle() }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) listen() else voice.permissionDenied() }

    // The first results of the suggestions stand in for the answer that is still on its way.
    val blank = model.searchQuery.isBlank(); val everything = model.searchFilter == "All"
    val quick = suggestions.results.takeIf { everything && suggestedFor == model.searchQuery && answered != model.searchQuery && error == null }.orEmpty()
    val shown = remember(quick, cards) { if (quick.isEmpty()) cards else (quick + cards).distinctBy { it.key() } }
    val quickKeys = remember(quick) { quick.mapTo(HashSet()) { it.key() } }
    val stale = { card: ProviderHomeCard -> updating && card.key() !in quickKeys }
    val view = remember(shown, everything, answered) { if (everything) searchView(shown, songsOnlyAsVideos(shown, answered.orEmpty())) else SearchView(null, emptyList(), emptyList()) }
    val playingId by remember(playback) { derivedStateOf { playback.state.mediaId.removePrefix("yt:") } }
    val playing by remember(playback) { derivedStateOf { playback.state.playing } }
    val playingFrom by remember(playback) { derivedStateOf { playback.state.queueTitle } }
    var busy by remember { mutableStateOf(false) }
    fun working(work: suspend () -> Unit) { if (!busy) { busy = true; scope.launch { try { work() } finally { busy = false } } } }
    fun actions(card: ProviderHomeCard): BestActions {
        val now = if (card.videoId != null) card.videoId == playingId else playingFrom.isNotBlank() && playingFrom == card.title
        return BestActions(now, playing, busy, onPlay = {
            if (now) playback.toggle() else if (card.track() != null) open(card)
            else { history.record(model.searchQuery, card); working { playCollectionCard(provider, playback, card, false, onNotice) } }
        }, onRadio = { card.track()?.let { song -> working {
            provider.recommendations(song.videoId).fold(
                onSuccess = { (more, _) -> playback.playCollection(listOf(song) + more.filterNot { it.videoId == song.videoId }, 0, string(R.string.x_radio, card.title)) },
                onFailure = { onNotice(it.message ?: string(R.string.up_next_is_unavailable)) })
        } } })
    }

    val width = Dp(LocalConfiguration.current.screenWidthDp.toFloat()); val height = Dp(LocalConfiguration.current.screenHeightDp.toFloat())
    val low = height < RiffSearch.low; val beside = low || width > RiffSearch.widest
    val list = rememberLazyListState()
    LaunchedEffect(list) { list.interactionSource.interactions.collect { if (it is DragInteraction.Start && typing) settle() } }
    var lastSearch by remember { mutableStateOf(model.searchQuery to model.searchFilter) }
    var activeTag by remember(model.searchQuery, model.searchFilter) { mutableStateOf(model.searchFilter) }
    LaunchedEffect(model.searchQuery, model.searchFilter) { (model.searchQuery to model.searchFilter).let { if (it != lastSearch) { lastSearch = it; activeTag = model.searchFilter; list.scrollToItem(0) } } }
    val currentView by rememberUpdatedState(view)
    val currentEverything by rememberUpdatedState(everything)
    val currentBlank by rememberUpdatedState(blank)
    val currentError by rememberUpdatedState(error)
    fun pickFilter(filter: String) {
        if (filter == LYRICS_SEARCH_FILTER) { model.searchFilter = filter; return }
        val v = currentView
        if (currentEverything && !currentBlank && currentError == null && v.best != null) {
            if (filter == "All") { activeTag = "All"; scope.launch { list.animateScrollToItem(0) }; return }
            val shelf = SearchShelf.entries.firstOrNull { it.filter == filter }
            val target = shelf?.let { searchShelfItemIndex(v, it) }
            if (target != null) { activeTag = filter; scope.launch { list.animateScrollToItem(target) }; return }
        }
        model.searchFilter = filter
    }
    val finds = remember(history.finds, model.searchFilter) { if (everything) history.finds else history.finds.filter { shelfOf(it.card).filter == model.searchFilter } }
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val waiting = shown.isEmpty() && (updating || answered != model.searchQuery)
    // The best match's place reaches under the status bar while it is on its way too, so nothing moves when it comes.
    val hero = !blank && error == null && (view.best != null || waiting && everything)
    val headFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (blank && !lyricsMode && model.searchFocusRequest == 0) runCatching { headFocus.requestFocus() } }

    // The single-kind grid is laid out one row per list item, so its width is the list's, less the edges.
    var listWidthPx by remember { mutableIntStateOf(0) }
    val gridWidth = (if (listWidthPx > 0) with(LocalDensity.current) { listWidthPx.toDp() } else width) - RiffArtist.edge * 2

    Column(Modifier.fillMaxSize().testTag("search")) {
        Box(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize().testTag("search_list").onSizeChanged { listWidthPx = it.width }, state = list, contentPadding = PaddingValues(top = if (hero) Dp.Hairline else status + RiffSpace.tight, bottom = RiffSpace.screenEdge)) {
                val inset = Modifier.padding(horizontal = RiffArtist.edge)
                when {
                    lyricsMode -> lyrics(blank, lyricHits, model.searchQuery, ::openArtist) { hit -> settle(); scope.launch { playRealTrack(provider, playback, hit.track, onNotice) } }
                    blank -> {
                        if (!typing) item("head") { SearchHead(headFocus, history.entries.isNotEmpty()) { history.clear() } }
                        if (finds.isNotEmpty()) item("finds") {
                            SearchFinds(finds, if (typing) min(RiffSearch.foundTyping, height * RiffSearch.FOUND_SHARE_TYPING) else min(RiffSearch.found, height * RiffSearch.FOUND_SHARE), {}, ::open, history::remove, ::openArtist) }
                        val texts = if (everything) history.entries.filter { t -> history.finds.none { it.text.equals(t, true) } } else emptyList()
                        items(texts, key = { "text:$it" }, contentType = { "text" }) { text -> Lively { SearchTextRow(text, { model.searchQuery = text; settle() }) { history.remove(text) } } }
                        if (finds.isEmpty() && texts.isEmpty()) item("state:empty") { Lively { ContentEmpty(string(R.string.find_your_next_listen), inset) } }
                    }
                    error != null -> item("state:problem") { Lively { ContentProblem(error, onRetry = { retry++ }, inset, onSignIn = { model.push(Route.Account) }) } }
                    waiting -> item("state:loading") { Lively { SearchSkeleton(if (everything) "" else model.searchFilter, !typing, beside, status, gridWidth) } }
                    shown.isEmpty() -> item("state:nothing") { Lively { SearchNothing(if (everything) null else ({ model.searchFilter = "All" })) } }
                    everything -> all(view, stale, playingId, playing, ::openArtist, ::open, { model.searchFilter = it.filter }) { best -> Column {
                        SearchBest(best, !typing, beside, status, actions(best), ::openArtist) { open(best) }
                        // In the same item as the best match, so the shelves keep the places the chips scroll to.
                        corrected?.let { meant -> SearchCorrected(meant, answered.orEmpty()) { exactly = answered } }
                        Edition.OwnServerFound(model.searchQuery, model, playback, onNotice)
                    } }
                    else -> one(model, shown, corrected, gridWidth, stale, playingId, playing, ::openArtist, ::open)
                }
                // The user's own server answers also where YouTube Music has nothing or cannot be reached.
                if (!blank && !lyricsMode && everything && (error != null || shown.isEmpty())) item("own") { Edition.OwnServerFound(model.searchQuery, model, playback, onNotice) }
                if (!blank && !lyricsMode && error == null) {
                    moreError?.let { item("state:more") { Text(it, color = White, style = RiffArtist.body, modifier = inset.testTag("load_more_problem")) } }
                    if (next != null && shown.isNotEmpty()) item("more") { Box(Modifier.fillMaxWidth().padding(RiffSpace.block), contentAlignment = Alignment.Center) {
                        PillAction(Icons.Rounded.KeyboardArrowDown, string(R.string.load_more), "catalog_load_more", enabled = !loading) {
                            uiHaptic()
                            val token = next ?: return@PillAction; val query = model.searchQuery; val filter = model.searchFilter; val revision = provider.authRevision
                            loading = true; moreError = null
                            scope.launch {
                                val result = provider.discover(query, token, filter)
                                if (query == model.searchQuery && filter == model.searchFilter && revision == provider.authRevision) {
                                    result.fold(onSuccess = { cards = (cards + it.cards).distinctBy { c -> c.key() }; next = pageTokens.next(it.next); keep() }, onFailure = { moreError = it.message ?: string(R.string.could_not_load_more) })
                                    loading = false
                                }
                            }
                        } } }
                }
            }
            // What scrolls up passes under a dark fade at the status bar; the large cover stands behind it.
            Box(Modifier.fillMaxWidth().height(status + RiffSpace.block).drawBehind {
                val covered = if (hero && !typing && !beside) size.width - size.height else RiffSpace.item.toPx()
                if (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > covered) drawRect(Brush.verticalGradient(.62f to Ink.copy(alpha = .85f), 1f to Color.Transparent))
            })
            // 5.6.2: drawn over the rows, so they do not move as it comes and goes.
            androidx.compose.animation.AnimatedVisibility(updating && shown.isNotEmpty(), Modifier.align(Alignment.BottomStart), fadeIn(GlassMotion.timed(GlassMotion.pressMs, LocalMotionPolicy.current)), fadeOut(GlassMotion.exit(GlassMotion.selectionMs, LocalMotionPolicy.current))) {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(RiffSpace.progressLine).testTag("search_updating"), color = Pink, trackColor = Color.Transparent)
            }
        }
        SearchDock(model, if (typing && !lyricsMode && !blank) suggestions.queries else emptyList(), voice, focus, chips = !(low && typing), onTyping = { typing = it }, onSearch = ::settle,
            onClear = { model.searchQuery = ""; if (!lyricsMode) model.searchFilter = "All"; focus.requestFocus(); keyboard?.show() },
            onVoice = { if (voice.listening) voice.cancel() else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen() else micPermission.launch(Manifest.permission.RECORD_AUDIO) },
            activeTag = activeTag, onPickFilter = { pickFilter(it) })
        // Over the mini player and the tabs, or riding on the keyboard.
        val ime = WindowInsets.ime
        Spacer(Modifier.layout { part, constraints ->
            val over = maxOf((bottom - RiffSearch.overChrome).roundToPx() - ime.getBottom(this), RiffSearch.overKeys.roundToPx())
            val spacer = part.measure(Constraints.fixed(constraints.maxWidth, over)); layout(spacer.width, over) { spacer.place(0, 0) }
        })
    }
}

private fun LazyListScope.lyrics(blank: Boolean, hits: List<LyricsSearchHit>?, query: String, onArtist: (String, String?) -> Unit, onPlay: (LyricsSearchHit) -> Unit) {
    if (blank) item("lyrics:state") { PageHeading(string(R.string.remember_a_line)) }
    else if (hits == null) item("lyrics:loading") { Lively { LyricsHitsSkeleton() } }
    else if (hits.isEmpty()) item("lyrics:state") { ContentEmpty(string(R.string.search_lyrics_none), Modifier.padding(horizontal = RiffArtist.edge)) }
    else items(hits, key = { "lyrics:${it.track.videoId}" }, contentType = { "lyric" }) { hit -> Lively { LyricsHitRow(hit, query, onArtist) { onPlay(hit) } } }
}

/** Every kind: the best match, what shares its name, the other songs, and a shelf for each of the rest. */
private fun LazyListScope.all(view: SearchView, stale: (ProviderHomeCard) -> Boolean, playingId: String, playing: Boolean, onArtist: (String, String?) -> Unit, onOpen: (ProviderHomeCard) -> Unit, onAll: (SearchShelf) -> Unit, best: @Composable (ProviderHomeCard) -> Unit) {
    val first = view.best ?: return
    item("best") { Lively { best(first) } }
    if (view.sameName.isNotEmpty()) {
        item("same") { PageHeading(string(R.string.also_called_x, bareName(first.title)), Modifier.padding(top = RiffSpace.item), onAll = if (view.sameName.size > SAME_NAME_ROWS) ({ onAll(SearchShelf.Songs) }) else null) }
        items(view.sameName.take(SAME_NAME_ROWS), key = { "same:" + it.key() }, contentType = { "song" }) { card -> Lively { SearchSongRow(card, playerArtistLabel(card.subtitle), sameNameLine(card), card.videoId == playingId, playing, stale(card), onArtist = onArtist) { onOpen(card) } } }
    }
    view.shelves.forEach { (shelf, cards) ->
        val songs = shelf == SearchShelf.Songs
        item("shelf:${shelf.name}", contentType = "heading") { Lively { PageHeading(string(if (songs && view.sameName.isNotEmpty()) R.string.other_songs else shelf.label), Modifier.padding(top = RiffSpace.item), onAll = { onAll(shelf) }) } }
        if (songs) items(cards.take(SONG_ROWS), key = { "song:" + it.key() }, contentType = { "song" }) { card -> Lively { SearchSongRow(card, card.title, songRowLine(card), card.videoId == playingId, playing, stale(card), onArtist = onArtist) { onOpen(card) } } }
        else item("tiles:${shelf.name}", contentType = "tiles") { Lively { SearchTiles(cards.take(SHELF_TILES), stale, onArtist, onOpen) } }
    }
}

/** One kind, with its order: songs as rows, the rest as a grid. */
private fun LazyListScope.one(model: ShellModel, cards: List<ProviderHomeCard>, corrected: String?, gridWidth: Dp, stale: (ProviderHomeCard) -> Boolean, playingId: String, playing: Boolean, onArtist: (String, String?) -> Unit, onOpen: (ProviderHomeCard) -> Unit) {
    val byName = model.searchSort == "Title"; val shown = if (byName) searchByName(cards) else cards
    val shelf = SearchShelf.entries.firstOrNull { it.filter == model.searchFilter } ?: SearchShelf.Songs
    corrected?.let { item("corrected") { SearchCorrected(it, "", null) } }
    item("kind") { Row(Modifier.fillMaxWidth().padding(start = RiffArtist.edge, end = RiffSpace.rowGap, bottom = RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
        Text(string(shelf.label), color = White, style = RiffArtist.heads, modifier = Modifier.weight(1f).semantics { heading() })
        val order = string(if (byName) R.string.order_title else R.string.best_match)
        Box(Modifier.heightIn(min = RiffSpace.touch).clip(CircleShape).background(PageColour.button).clickable(role = Role.Button) { uiHaptic(HapticCue.Selection); model.searchSort = if (byName) "Relevance" else "Title" }
            .padding(horizontal = RiffSpace.block).testTag("search_sort"), contentAlignment = Alignment.Center) { Text(order, color = White, style = RiffArtist.title, modifier = Modifier.semantics { contentDescription = string(R.string.sort_x, order) }) }
    } }
    if (shelf == SearchShelf.Songs) items(shown, key = { it.key() }, contentType = { "song" }) { card -> Lively { SearchSongRow(card, card.title, songRowLine(card), card.videoId == playingId, playing, stale(card), onArtist = onArtist) { onOpen(card) } } }
    else {
        // One list item per row of tiles: the whole grid in one item composed, measured and fetched every tile of
        // every page loaded at once, and recomposed them all for any change.
        val across = if (shelf == SearchShelf.Videos) (gridWidth / RiffSearch.tileWide).toInt().coerceAtLeast(1) else (gridWidth / RiffSearch.gridTile).toInt().coerceAtLeast(2)
        val rows = shown.chunked(across)
        itemsIndexed(rows, key = { _, row -> "grid:" + row.first().key() }, contentType = { _, _ -> "grid_row" }) { at, row ->
            Row(Modifier.fillMaxWidth().then(lively()).padding(horizontal = RiffArtist.edge).padding(top = if (at > 0) RiffSpace.screenEdge else Dp.Hairline),
                horizontalArrangement = Arrangement.spacedBy(RiffLibrary.coverGap)) {
                row.forEach { card -> key(card.key()) { SearchTile(card, stale(card), Modifier.weight(1f), onArtist = onArtist) { onOpen(card) } } }
                repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable private fun SearchHead(focus: FocusRequester, canClear: Boolean, onClear: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = RiffArtist.edge, end = RiffSpace.item, bottom = RiffSpace.item).heightIn(min = RiffArtist.heading), verticalAlignment = Alignment.CenterVertically) {
        Text(string(R.string.search), color = White, style = RiffSearch.title, modifier = Modifier.weight(1f).focusRequester(focus).focusable().semantics { heading() })
        if (canClear) Box(Modifier.heightIn(min = RiffSpace.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); onClear() }.padding(horizontal = RiffSpace.rowGap).testTag("search_forget_all"), contentAlignment = Alignment.Center) {
            Text(string(R.string.clear), color = White, style = RiffArtist.title) }
    }
}
/** "Showing results for bohemian rhapsody", and the way back to the words as they were typed. */
@Composable private fun SearchCorrected(meant: String, typed: String, onExact: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth().padding(horizontal = RiffArtist.edge).padding(top = RiffSpace.item).testTag("search_corrected")) {
        Text(string(R.string.showing_results_for_x, meant), color = White, style = RiffArtist.body)
        if (onExact != null && typed.isNotBlank()) Box(Modifier.heightIn(min = RiffSpace.touch).clickable(role = Role.Button) { uiHaptic(); onExact() }.testTag("search_exact"), contentAlignment = Alignment.CenterStart) {
            Text(string(R.string.search_x_instead, typed), color = PageColour.dim, style = RiffArtist.body, maxLines = 2) }
    }
}
@Composable private fun SearchNothing(onEverything: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth().padding(horizontal = RiffArtist.edge), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        ContentEmpty(string(R.string.no_matching_results))
        if (onEverything != null) PillAction(Icons.Rounded.Search, string(R.string.search_everything), "search_everything", light = true) { uiHaptic(); onEverything() }
    }
}
