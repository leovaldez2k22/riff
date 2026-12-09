package com.musicglass.desktop

import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.musicglass.data.PageState
import com.musicglass.data.Scopes

/** Layout variant of the unified See all page (`18-see-all.html`). */
internal enum class SeeAllKind {
    Albums,
    Songs,
    Videos,
    ArtistRecords,
}

/** Artist records view mode (`Grid | Posters | Drift`). */
internal enum class SeeAllArtistView(val label: String) {
    Grid("Grid"),
    Posters("Posters"),
    Drift("Drift"),
}

/** Artist records kind filter (`All | Albums | Singles & EPs`). */
internal enum class SeeAllArtistFilter(val label: String) {
    All("All"),
    Albums("Albums"),
    SinglesAndEps("Singles & EPs"),
}

/** Sort options for See all pages. */
internal enum class SeeAllSort(val label: String) {
    Recommended("Recommended"),
    NewestFirst("Newest first"),
    OldestFirst("Oldest first"),
    TitleAZ("Title (A–Z)"),
}

/** One entry rendered by [SeeAllStage] across albums, songs, videos, and artist records. */
internal data class SeeAllEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val album: String = "",
    val durationLabel: String = "",
    val durationMs: Long = 0L,
    val year: Int? = null,
    val isSingleOrEp: Boolean = false,
    val round: Boolean = false,
    val artworkUrl: String? = null,
    val avatarUrl: String? = null,
    val card: ProviderHomeCard? = null,
    val song: SongItem? = null,
)

/** Optional gallery override for deterministic offscreen renders (hover state, avatars, paging footer). */
internal val LocalSeeAllGalleryOverride = androidx.compose.runtime.staticCompositionLocalOf<SeeAllScreenState?> { null }

/** Render state for [SeeAllStage]. */
internal data class SeeAllScreenState(
    val title: String,
    val source: String,
    val kind: SeeAllKind,
    val items: List<SeeAllEntry>,
    val totalCount: Int? = null,
    val totalDurationText: String? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val hasMore: Boolean = false,
    val loadingMore: Boolean = false,
    val owner: String = Scopes.GUEST,
    val account: AccountState = AccountState.SignedOut,
    val accountName: String? = null,
    val avatarKey: String? = null,
    val onLoadMore: (() -> Unit)? = null,
    val onRetry: (() -> Unit)? = null,
    val details: RecordDetails? = null,
    val hoveredIndex: Int = -1,
    val initialArtistView: SeeAllArtistView = SeeAllArtistView.Grid,
    val initialArtistFilter: SeeAllArtistFilter = SeeAllArtistFilter.All,
)

/** Builds [SeeAllScreenState] from the host's active [RouteArgs] and catalog state. */
internal fun seeAllScreenStateFromHost(
    args: RouteArgs,
    catalog: CatalogScreenState,
    account: AccountState,
    accountName: String?,
    avatarKey: String?,
    dispatch: HostCommandSink,
): SeeAllScreenState {
    val owner = catalog.request.accountScope ?: Scopes.GUEST
    val ready = catalog.page as? PageState.Ready<ProviderHomeCard>
    val cards = rememberCardsFromCatalog(ready, catalog.sections)
    val kind = inferSeeAllKind(args.shelfKind, cards)
    val items = cards.mapIndexed { idx, card -> card.toSeeAllEntry(idx, owner, kind) }
    val title = args.shelfTitle?.takeIf { it.isNotBlank() } ?: catalog.title.ifBlank { WorkspaceRoute.SeeAll.label }
    val source = args.shelfSource?.takeIf { it.isNotBlank() } ?: when (args.origin) {
        RailSection.Home -> "Home"
        RailSection.Search -> "Search"
        RailSection.Podcasts -> "Podcasts"
        RailSection.Radio -> "Radio"
        RailSection.Library -> "Library"
        null -> "Home"
    }
    val totalDurationMs = if (kind == SeeAllKind.Songs) items.sumOf { it.durationMs } else 0L
    val durationText = if (totalDurationMs > 0L) formatSeeAllDuration(totalDurationMs) else null
    val moreCallback = ready?.cursor?.let { cursor ->
        { dispatch(catalog.request.copy(cursor = cursor)) }
    }
    val retryCallback = args.browseId?.let { id ->
        { dispatch(DesktopCommand.BrowseProvider(id, params = args.browseParams, accountScope = catalog.request.accountScope)) }
    }
    return SeeAllScreenState(
        title = title,
        source = source,
        kind = kind,
        items = items,
        totalCount = catalog.headerSongCount ?: items.size.takeIf { it > 0 },
        totalDurationText = durationText,
        isLoading = catalog.page is PageState.Loading && items.isEmpty(),
        errorMessage = (catalog.page as? PageState.Failed)?.message,
        hasMore = ready?.cursor != null,
        loadingMore = catalog.page is PageState.Loading && items.isNotEmpty(),
        owner = owner,
        account = account,
        accountName = accountName,
        avatarKey = avatarKey,
        onLoadMore = moreCallback,
        onRetry = retryCallback,
    )
}

private fun rememberCardsFromCatalog(
    ready: PageState.Ready<ProviderHomeCard>?,
    sections: List<ProviderHomeSection>,
): List<ProviderHomeCard> {
    val direct = ready?.items.orEmpty()
    val fromSections = sections.flatMap { it.cards }
    return if (direct.isNotEmpty()) direct else fromSections
}

internal fun inferSeeAllKind(rawKind: String?, cards: List<ProviderHomeCard>): SeeAllKind {
    when (rawKind?.lowercase()) {
        "songs", "tracks" -> return SeeAllKind.Songs
        "videos", "video" -> return SeeAllKind.Videos
        "artist", "artist_records", "records", "discography" -> return SeeAllKind.ArtistRecords
        "albums", "playlists", "artists" -> return SeeAllKind.Albums
    }
    if (cards.isEmpty()) return SeeAllKind.Albums
    val videoCount = cards.count { it.musicVideo }
    if (videoCount >= (cards.size + 1) / 2 && videoCount > 0) return SeeAllKind.Videos
    val songCount = cards.count { it.videoId != null && !it.musicVideo && it.kind != CatalogKind.Album && it.kind != CatalogKind.Playlist }
    if (songCount >= (cards.size + 1) / 2 && songCount > 0) return SeeAllKind.Songs
    return SeeAllKind.Albums
}

private fun ProviderHomeCard.toSeeAllEntry(index: Int, owner: String, kind: SeeAllKind): SeeAllEntry {
    val song = if (videoId != null) song(owner) else null
    val duration = durationMs ?: 0L
    val year = facts?.year ?: Regex("\\b(19|20)\\d{2}\\b").find(subtitle)?.value?.toIntOrNull()
    val singleOrEp = subtitle.contains("single", ignoreCase = true) ||
        Regex("\\bEP\\b").containsMatchIn(subtitle)
    return SeeAllEntry(
        id = "${key()}:$index",
        title = title,
        subtitle = subtitle,
        album = album,
        durationLabel = if (duration > 0L) formatSeeAllTrackTime(duration) else "",
        durationMs = duration,
        year = year,
        isSingleOrEp = singleOrEp,
        round = this.kind == CatalogKind.Artist && kind == SeeAllKind.Albums,
        artworkUrl = artworkUrl ?: videoId?.let(::providerArtworkUrl),
        avatarUrl = null,
        card = this,
        song = song,
    )
}

internal fun formatSeeAllTrackTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "$min:${sec.toString().padStart(2, '0')}"
}

internal fun formatSeeAllDuration(ms: Long): String {
    val totalMin = (ms / 60_000L).coerceAtLeast(1L)
    val hours = totalMin / 60L
    val mins = totalMin % 60L
    return if (hours > 0L) "$hours h $mins min" else "$mins min"
}

/**
 * Redesign v2 See all page (`docs/desktop/redesign-v2/18-see-all.html` & `LOCKED.md` "See all pages"):
 * one unified page whose layout adapts to what the shelf holds (Albums/playlists 7-across, Songs 2-column numbered
 * rows with Shuffle & Play all, Videos 5-across 16:9 thumbs, and Artist records with All/Albums/Singles & EPs pills,
 * year dividers, and Grid / Posters / Drift view switch).
 */
@Composable
internal fun SeeAllStage(
    state: SeeAllScreenState,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
) {
    val defaultSort = if (state.kind == SeeAllKind.ArtistRecords) SeeAllSort.NewestFirst else SeeAllSort.Recommended
    var sort by remember(state.title, state.kind) { mutableStateOf(defaultSort) }
    var sortAnchor by remember { mutableStateOf<Rect?>(null) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var artistView by remember(state.title, state.kind) { mutableStateOf(state.initialArtistView) }
    var artistFilter by remember(state.title, state.kind) { mutableStateOf(state.initialArtistFilter) }
    var songMenuTarget by remember { mutableStateOf<Pair<SongItem, Rect>?>(null) }
    var liftedRecord by remember { mutableStateOf<ProviderHomeCard?>(null) }
    val listState = rememberRiffLazyListState()
    val pageScroll = LocalPageScrollHost.current
    LaunchedEffect(listState, pageScroll) {
        snapshotFlow { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 }
            .distinctUntilChanged()
            .collect { pageScroll?.scrolled = it }
    }

    val filteredItems = remember(state.items, state.kind, artistFilter, sort) {
        val base = if (state.kind == SeeAllKind.ArtistRecords) {
            when (artistFilter) {
                SeeAllArtistFilter.All -> state.items
                SeeAllArtistFilter.Albums -> state.items.filterNot { it.isSingleOrEp }
                SeeAllArtistFilter.SinglesAndEps -> state.items.filter { it.isSingleOrEp }
            }
        } else {
            state.items
        }
        // sortedWith is stable, so equal years keep the page's order without an indexOf per comparison.
        when (sort) {
            SeeAllSort.Recommended -> base
            SeeAllSort.NewestFirst -> base.sortedWith(
                compareByDescending<SeeAllEntry> { it.year ?: Int.MIN_VALUE },
            )
            SeeAllSort.OldestFirst -> base.sortedWith(
                compareBy<SeeAllEntry> { it.year ?: Int.MAX_VALUE },
            )
            SeeAllSort.TitleAZ -> base.sortedBy { it.title.lowercase() }
        }
    }

    val albumCount = remember(state.items) { state.items.count { !it.isSingleOrEp } }
    val singlesCount = remember(state.items) { state.items.count { it.isSingleOrEp } }
    val playableSongs = remember(filteredItems, state.owner) {
        filteredItems.mapNotNull { entry -> entry.song ?: entry.card?.takeIf { it.videoId != null }?.song(state.owner) }
    }

    // Auto-load next page when scrolled near the bottom.
    val canAutoLoad = state.hasMore && !state.loadingMore && state.onLoadMore != null
    LaunchedEffect(canAutoLoad, listState.canScrollForward, filteredItems.size) {
        if (canAutoLoad && !listState.canScrollForward && filteredItems.isNotEmpty()) {
            state.onLoadMore?.invoke()
        }
    }

    val openEntry: (SeeAllEntry) -> Unit = { entry ->
        val card = entry.card
        when {
            entry.song != null -> dispatch(DesktopCommand.PlayTrack(entry.song))
            card?.videoId != null -> dispatch(DesktopCommand.PlayTrack(card.song(state.owner)))
            card?.browseId != null -> {
                val id = card.browseId
                when {
                    id.startsWith("MPRE") -> dispatch(DesktopCommand.OpenAlbumDetail(id))
                    id.startsWith("UC") -> dispatch(DesktopCommand.OpenArtistDetail(id))
                    else -> dispatch(DesktopCommand.BrowseProvider(id, accountScope = state.owner.takeIf { it.startsWith("account_") }))
                }
            }
        }
    }

    val playEntry: (SeeAllEntry) -> Unit = { entry ->
        val song = entry.song ?: entry.card?.takeIf { it.videoId != null }?.song(state.owner)
        if (song != null) {
            dispatch(DesktopCommand.PlayTrack(song))
        } else {
            openEntry(entry)
        }
    }

    Box(modifier.fillMaxSize().testTag("see_all_stage")) {
        if (state.kind == SeeAllKind.ArtistRecords && artistView != SeeAllArtistView.Grid) {
            Column(Modifier.fillMaxSize()) {
                SeeAllHead(
                    state = state,
                    sort = sort,
                    artistView = artistView,
                    playableSongs = playableSongs,
                    onSortClick = { rect ->
                        sortAnchor = rect
                        sortMenuOpen = true
                    },
                    onArtistViewChange = { artistView = it },
                    onShuffle = {
                        if (playableSongs.isNotEmpty()) {
                            dispatch(DesktopCommand.PlayCollection(playableSongs.shuffled(), 0))
                        }
                    },
                    onPlayAll = {
                        if (playableSongs.isNotEmpty()) {
                            dispatch(DesktopCommand.PlayCollection(playableSongs, 0))
                        }
                    },
                    dispatch = dispatch,
                )
                SeeAllArtistPills(
                    selected = artistFilter,
                    allCount = state.items.size,
                    albumsCount = albumCount,
                    singlesCount = singlesCount,
                    onSelect = { artistFilter = it },
                )
                Spacer(Modifier.height(RiffRedesignSeeAll.yearGridTop))
                val artistCards = remember(filteredItems) {
                    filteredItems.map { entry ->
                        entry.card ?: ProviderHomeCard(
                            title = entry.title,
                            subtitle = entry.subtitle,
                            browseId = entry.id,
                            artworkUrl = entry.artworkUrl,
                            kind = CatalogKind.Album,
                        )
                    }
                }
                if (artistView == SeeAllArtistView.Posters) {
                    Box(Modifier.weight(RiffRedesignShell.fullFraction).fillMaxWidth().testTag("see_all_artist_posters")) {
                        ArtistPosterWall(
                            cards = artistCards,
                            listState = listState,
                            owner = state.owner,
                            modifier = Modifier.fillMaxSize(),
                            onOpen = { card ->
                                val id = card.browseId ?: return@ArtistPosterWall
                                dispatch(DesktopCommand.BrowseProvider(id, accountScope = state.owner.takeIf { it.startsWith("account_") }))
                            },
                            onPlay = { card ->
                                val id = card.browseId ?: return@ArtistPosterWall
                                dispatch(DesktopCommand.BrowseProvider(id, accountScope = state.owner.takeIf { it.startsWith("account_") }))
                            },
                        )
                    }
                } else {
                    val drift = rememberDriftState(listOf(state.title, artistFilter, sort))
                    Box(Modifier.weight(RiffRedesignShell.fullFraction).fillMaxWidth().testTag("see_all_artist_drift")) {
                        DriftField(
                            state = drift,
                            cards = artistCards,
                            modifier = Modifier.fillMaxSize(),
                            owner = state.owner,
                            top = RiffDrift.sinkTop,
                            bottom = RiffDrift.sinkBottom,
                            describe = { idx -> artistCards.getOrNull(idx)?.let { "${it.title}, ${it.subtitle}" }.orEmpty() },
                            onTap = { idx ->
                                artistCards.getOrNull(idx)?.let { card ->
                                    liftedRecord = card
                                    drift.go(idx)
                                }
                            },
                        )
                    }
                }
            }
            liftedRecord?.let { card ->
                ArtistShelfLift(
                    card = card,
                    details = state.details,
                    owner = state.owner,
                    onPlay = { at ->
                        val songs = recordShelfTracks(card, state.details?.page(card), emptyList())
                        if (songs.isNotEmpty()) {
                            dispatch(DesktopCommand.PlayCollection(songs.map { it.song(state.owner) }, (at ?: 0).coerceIn(0, songs.lastIndex)))
                        } else {
                            card.browseId?.let { id ->
                                dispatch(DesktopCommand.BrowseProvider(id, accountScope = state.owner.takeIf { it.startsWith("account_") }))
                            }
                        }
                    },
                    onOpen = {
                        card.browseId?.let { id ->
                            dispatch(DesktopCommand.BrowseProvider(id, accountScope = state.owner.takeIf { it.startsWith("account_") }))
                        }
                    },
                    onDismiss = { liftedRecord = null },
                )
            }
        } else {
            RiffLazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = RiffRedesignSeeAll.bottomClearance),
            ) {
                item(key = "see-all-head") {
                    SeeAllHead(
                        state = state,
                        sort = sort,
                        artistView = artistView,
                        playableSongs = playableSongs,
                        onSortClick = { rect ->
                            sortAnchor = rect
                            sortMenuOpen = true
                        },
                        onArtistViewChange = { artistView = it },
                        onShuffle = {
                            if (playableSongs.isNotEmpty()) {
                                dispatch(DesktopCommand.PlayCollection(playableSongs.shuffled(), 0))
                            }
                        },
                        onPlayAll = {
                            if (playableSongs.isNotEmpty()) {
                                dispatch(DesktopCommand.PlayCollection(playableSongs, 0))
                            }
                        },
                        dispatch = dispatch,
                    )
                }

                if (state.kind == SeeAllKind.ArtistRecords) {
                    item(key = "see-all-artist-pills") {
                        SeeAllArtistPills(
                            selected = artistFilter,
                            allCount = state.items.size,
                            albumsCount = albumCount,
                            singlesCount = singlesCount,
                            onSelect = { artistFilter = it },
                        )
                    }
                }

                when {
                    state.isLoading -> item(key = "see-all-loading") {
                        SeeAllLoadingFooter(text = "Loading…")
                    }
                    state.errorMessage != null -> item(key = "see-all-error") {
                        Spacer(Modifier.height(RiffRedesignSeeAll.gridTop))
                        RiffEmptyState(
                            icon = RiffIcons.Refresh,
                            heading = "Could not load ${state.title}",
                            line = state.errorMessage,
                            button = if (state.onRetry != null) "Retry" else "Go back",
                            onButton = { state.onRetry?.invoke() ?: dispatch(DesktopCommand.NavigateBack) },
                            alignStart = true,
                        )
                    }
                    filteredItems.isEmpty() -> item(key = "see-all-empty") {
                        Spacer(Modifier.height(RiffRedesignSeeAll.gridTop))
                        RiffEmptyState(
                            icon = RiffIcons.Library,
                            heading = "Nothing here yet",
                            line = "This shelf has no items to show right now.",
                            button = "Go back",
                            onButton = { dispatch(DesktopCommand.NavigateBack) },
                            alignStart = true,
                        )
                    }
                    else -> when (state.kind) {
                        SeeAllKind.Albums -> item(key = "see-all-albums-grid") {
                            Spacer(Modifier.height(RiffRedesignSeeAll.gridTop))
                            SeeAllCoverGrid(
                                entries = filteredItems,
                                owner = state.owner,
                                hoveredIndex = state.hoveredIndex,
                                onOpen = openEntry,
                                onPlay = playEntry,
                            )
                        }
                        SeeAllKind.Songs -> item(key = "see-all-songs-cols") {
                            Spacer(Modifier.height(RiffRedesignSeeAll.songsTop))
                            SeeAllSongsColumns(
                                entries = filteredItems,
                                owner = state.owner,
                                hoveredIndex = state.hoveredIndex,
                                onPlayAt = { idx ->
                                    val songs = playableSongs
                                    if (songs.isNotEmpty() && idx in songs.indices) {
                                        dispatch(DesktopCommand.PlayCollection(songs, idx))
                                    } else {
                                        filteredItems.getOrNull(idx)?.let(playEntry)
                                    }
                                },
                                onOpenMenu = { song, rect -> songMenuTarget = song to rect },
                            )
                        }
                        SeeAllKind.Videos -> item(key = "see-all-videos-grid") {
                            Spacer(Modifier.height(RiffRedesignSeeAll.vgridTop))
                            SeeAllVideoGrid(
                                entries = filteredItems,
                                owner = state.owner,
                                hoveredIndex = state.hoveredIndex,
                                onPlay = playEntry,
                            )
                        }
                        SeeAllKind.ArtistRecords -> {
                            val grouped = groupArtistRecordsByYear(filteredItems, sort)
                            grouped.forEachIndexed { groupIdx, (yearLabel, groupEntries) ->
                                item(key = "see-all-year-$groupIdx-$yearLabel") {
                                    if (yearLabel != null) {
                                        SeeAllYearDivider(year = yearLabel, count = groupEntries.size)
                                        Spacer(Modifier.height(RiffRedesignSeeAll.yearGridTop))
                                    } else {
                                        Spacer(Modifier.height(RiffRedesignSeeAll.gridTop))
                                    }
                                    val baseIndex = grouped.take(groupIdx).sumOf { it.second.size }
                                    val localHover = if (state.hoveredIndex in baseIndex until (baseIndex + groupEntries.size)) {
                                        state.hoveredIndex - baseIndex
                                    } else {
                                        -1
                                    }
                                    SeeAllCoverGrid(
                                        entries = groupEntries,
                                        owner = state.owner,
                                        hoveredIndex = localHover,
                                        onOpen = openEntry,
                                        onPlay = playEntry,
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.loadingMore || state.hasMore) {
                    item(key = "see-all-loading-more") {
                        SeeAllLoadingFooter(text = "Loading more")
                    }
                }
            }
        }
    }

    if (sortMenuOpen) {
        SeeAllSortMenuPopup(
            selected = sort,
            options = if (state.kind == SeeAllKind.ArtistRecords) {
                listOf(SeeAllSort.NewestFirst, SeeAllSort.OldestFirst, SeeAllSort.TitleAZ)
            } else {
                listOf(SeeAllSort.Recommended, SeeAllSort.NewestFirst, SeeAllSort.TitleAZ)
            },
            anchor = sortAnchor,
            onSelect = {
                sort = it
                sortMenuOpen = false
            },
            onDismiss = { sortMenuOpen = false },
        )
    }

    songMenuTarget?.let { (song, rect) ->
        SeeAllSongMenuPopup(
            song = song,
            anchor = rect,
            dispatch = dispatch,
            onDismiss = { songMenuTarget = null },
        )
    }
}

private fun groupArtistRecordsByYear(
    entries: List<SeeAllEntry>,
    sort: SeeAllSort,
): List<Pair<String?, List<SeeAllEntry>>> {
    if (sort == SeeAllSort.TitleAZ || entries.none { it.year != null }) {
        return listOf(null to entries)
    }
    val groups = LinkedHashMap<String?, MutableList<SeeAllEntry>>()
    entries.forEach { entry ->
        val key = entry.year?.toString()
        groups.getOrPut(key) { mutableListOf() }.add(entry)
    }
    return groups.entries.map { it.key to it.value }
}

@Composable
private fun SeeAllHead(
    state: SeeAllScreenState,
    sort: SeeAllSort,
    artistView: SeeAllArtistView,
    playableSongs: List<SongItem>,
    onSortClick: (Rect) -> Unit,
    onArtistViewChange: (SeeAllArtistView) -> Unit,
    onShuffle: () -> Unit,
    onPlayAll: () -> Unit,
    dispatch: HostCommandSink,
) {
    var sortRect by remember { mutableStateOf(Rect.Zero) }
    val count = state.totalCount ?: state.items.size
    val subtitle = remember(state.kind, state.source, count, state.totalDurationText) {
        buildAnnotatedString {
            if (state.kind == SeeAllKind.ArtistRecords) {
                withStyle(SpanStyle(color = RiffColors.white, fontWeight = FontWeight.SemiBold)) {
                    append(state.source.ifBlank { "Albums, singles and EPs" })
                }
                if (count > 0) {
                    append(" · $count ${if (count == 1) "record" else "records"}")
                }
            } else {
                append("From ")
                withStyle(SpanStyle(color = RiffColors.white, fontWeight = FontWeight.SemiBold)) {
                    append(state.source)
                }
                if (count > 0) {
                    val unit = when (state.kind) {
                        SeeAllKind.Albums -> if (count == 1) "album" else "albums"
                        SeeAllKind.Songs -> if (count == 1) "song" else "songs"
                        SeeAllKind.Videos -> if (count == 1) "video" else "videos"
                        SeeAllKind.ArtistRecords -> if (count == 1) "record" else "records"
                    }
                    append(" · $count $unit")
                }
                if (!state.totalDurationText.isNullOrBlank()) {
                    append(" · ${state.totalDurationText}")
                }
            }
        }
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = RiffRedesignSeeAll.topMargin)
            .height(RiffRedesignSeeAll.topHeight)
            .testTag("see_all_head"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(RiffRedesignShell.fullFraction)
                .wrapContentHeight(unbounded = true),
        ) {
            RiffText(
                text = state.title,
                style = RiffRedesignShell.pageTitleStyle,
                color = RiffColors.white,
                tracked = false,
                isPageTitle = true,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pageTitleFocus(),
            )
            Spacer(Modifier.height(RiffRedesignSeeAll.fromTop))
            RiffText(
                text = subtitle,
                style = RiffRedesignSeeAll.fromStyle,
                color = RiffColors.muted,
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("see_all_from"),
            )
        }

        when (state.kind) {
            SeeAllKind.Songs -> {
                Spacer(Modifier.width(RiffRedesignSeeAll.hbtnMarginStart))
                SeeAllHeadActionButton(
                    label = "Shuffle",
                    icon = RiffIcons.Shuffle,
                    primary = false,
                    enabled = playableSongs.isNotEmpty(),
                    onClick = onShuffle,
                    modifier = Modifier.testTag("see_all_shuffle"),
                )
                Spacer(Modifier.width(RiffRedesignSeeAll.hbtnMarginStart))
                SeeAllHeadActionButton(
                    label = "Play all",
                    icon = RiffIcons.Play,
                    primary = true,
                    enabled = playableSongs.isNotEmpty(),
                    onClick = onPlayAll,
                    modifier = Modifier.testTag("see_all_play_all"),
                )
            }
            SeeAllKind.ArtistRecords -> {
                Spacer(Modifier.width(RiffRedesignSeeAll.sortMarginStart))
                SeeAllArtistViewSwitch(
                    selected = artistView,
                    onSelect = onArtistViewChange,
                )
                Spacer(Modifier.width(RiffRedesignSeeAll.sortMarginStart))
                SeeAllSortChip(
                    label = sort.label,
                    onClick = { onSortClick(sortRect) },
                    modifier = Modifier
                        .onGloballyPositioned { sortRect = it.boundsInWindow() }
                        .testTag("see_all_sort"),
                )
            }
            SeeAllKind.Albums, SeeAllKind.Videos -> {
                Spacer(Modifier.width(RiffRedesignSeeAll.sortMarginStart))
                SeeAllSortChip(
                    label = sort.label,
                    onClick = { onSortClick(sortRect) },
                    modifier = Modifier
                        .onGloballyPositioned { sortRect = it.boundsInWindow() }
                        .testTag("see_all_sort"),
                )
            }
        }

        Spacer(Modifier.width(RiffRedesignSeeAll.avatarStartGap))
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
                account = state.account,
                accountName = state.accountName,
                accountColor = LocalAccent.current,
                avatarKey = state.avatarKey,
                onClick = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings)) },
                size = RiffRedesignShell.avatarSize,
            )
        }
    }
}

@Composable
private fun SeeAllHeadActionButton(
    label: String,
    icon: ImageVector,
    primary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(RiffRedesignSeeAll.hbtnCorner)
    val bg = if (primary) RiffColors.white else RiffRedesignSeeAll.buttonSurface
    val fg = if (primary) Color.Black else RiffColors.white
    Row(
        modifier
            .height(RiffRedesignSeeAll.hbtnHeight)
            .clip(shape)
            .background(bg, shape)
            .then(
                if (!primary) {
                    Modifier.border(
                        RiffRedesignShell.hairline,
                        RiffColors.white.copy(alpha = RiffRedesignSeeAll.hbtnRimAlpha),
                        shape,
                    )
                } else {
                    Modifier
                },
            )
            .riffClickable(
                enabled = enabled,
                focusShape = shape,
                role = Role.Button,
                label = label,
                onClick = onClick,
            )
            .padding(start = RiffRedesignSeeAll.hbtnStartPad, end = RiffRedesignSeeAll.hbtnEndPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignSeeAll.hbtnGap),
    ) {
        RiffIcon(icon, tint = fg, modifier = Modifier.size(RiffRedesignSeeAll.hbtnIcon))
        RiffText(label, style = RiffRedesignSeeAll.hbtnStyle, color = fg, tracked = false, maxLines = 1)
    }
}

@Composable
private fun SeeAllSortChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(RiffRedesignSeeAll.sortCorner)
    Row(
        modifier
            .height(RiffRedesignSeeAll.sortHeight)
            .clip(shape)
            .background(RiffColors.white.copy(alpha = RiffRedesignSeeAll.sortBgAlpha), shape)
            .riffClickable(focusShape = shape, role = Role.Button, label = "Sort: $label", onClick = onClick)
            .padding(start = RiffRedesignSeeAll.sortStartPad, end = RiffRedesignSeeAll.sortEndPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignSeeAll.sortGap),
    ) {
        RiffIcon(RiffIcons.Sort, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignSeeAll.sortIcon))
        RiffText(label, style = RiffRedesignSeeAll.sortStyle, color = RiffColors.white, tracked = false, maxLines = 1)
    }
}

@Composable
private fun SeeAllArtistViewSwitch(
    selected: SeeAllArtistView,
    onSelect: (SeeAllArtistView) -> Unit,
) {
    val outerShape = RoundedCornerShape(RiffRedesignSeeAll.segCorner)
    val itemShape = RoundedCornerShape(RiffRedesignSeeAll.segItemCorner)
    Row(
        Modifier
            .clip(outerShape)
            .background(Color.Black.copy(alpha = RiffRedesignSeeAll.segBgAlpha), outerShape)
            .border(
                RiffRedesignShell.hairline,
                RiffColors.white.copy(alpha = RiffRedesignSeeAll.segRimAlpha),
                outerShape,
            )
            .padding(RiffRedesignSeeAll.segPad)
            .testTag("see_all_artist_view_switch"),
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignSeeAll.segGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SeeAllArtistView.entries.forEach { mode ->
            val on = mode == selected
            Box(
                Modifier
                    .height(RiffRedesignSeeAll.segItemHeight)
                    .clip(itemShape)
                    .then(if (on) Modifier.background(RiffColors.white, itemShape) else Modifier)
                    .riffClickable(
                        focusShape = itemShape,
                        role = Role.Tab,
                        label = mode.label,
                    ) { onSelect(mode) }
                    .semantics { this.selected = on }
                    .padding(horizontal = RiffRedesignSeeAll.segItemPadX)
                    .testTag("see_all_view:${mode.label.lowercase()}"),
                contentAlignment = Alignment.Center,
            ) {
                RiffText(
                    text = mode.label,
                    style = RiffRedesignSeeAll.segStyle,
                    color = if (on) Color.Black else RiffColors.white.copy(alpha = RiffRedesignSeeAll.segTextAlpha),
                    tracked = false,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SeeAllArtistPills(
    selected: SeeAllArtistFilter,
    allCount: Int,
    albumsCount: Int,
    singlesCount: Int,
    onSelect: (SeeAllArtistFilter) -> Unit,
) {
    val pillShape = RoundedCornerShape(RiffRedesignSeeAll.pillCorner)
    val pills = listOf(
        Triple(SeeAllArtistFilter.All, "All", allCount),
        Triple(SeeAllArtistFilter.Albums, "Albums", albumsCount),
        Triple(SeeAllArtistFilter.SinglesAndEps, "Singles & EPs", singlesCount),
    )
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = RiffRedesignSeeAll.pillsTop)
            .testTag("see_all_artist_pills"),
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignSeeAll.pillsGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        pills.forEach { (filter, label, count) ->
            val on = filter == selected
            Row(
                Modifier
                    .height(RiffRedesignSeeAll.pillHeight)
                    .clip(pillShape)
                    .background(if (on) RiffColors.white else RiffRedesignSeeAll.buttonSurface, pillShape)
                    .then(
                        if (!on) {
                            Modifier.border(
                                RiffRedesignShell.hairline,
                                RiffColors.white.copy(alpha = RiffRedesignSeeAll.pillRimAlpha),
                                pillShape,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .riffClickable(
                        focusShape = pillShape,
                        role = Role.Tab,
                        label = "$label $count",
                    ) { onSelect(filter) }
                    .semantics { this.selected = on }
                    .padding(horizontal = RiffRedesignSeeAll.pillPadX)
                    .testTag("see_all_pill:${filter.label.lowercase()}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignSeeAll.pillGap),
            ) {
                RiffText(
                    text = label,
                    style = RiffRedesignSeeAll.pillStyle,
                    color = if (on) Color.Black else RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                )
                RiffText(
                    text = count.toString(),
                    style = RiffRedesignSeeAll.pillCountStyle,
                    color = if (on) Color.Black.copy(alpha = RiffRedesignSeeAll.pillOnCountAlpha) else RiffColors.muted,
                    tracked = false,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SeeAllYearDivider(year: String, count: Int) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = RiffRedesignSeeAll.yearTop)
            .testTag("see_all_year:$year"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignSeeAll.yearGap),
    ) {
        RiffText(
            text = year,
            style = RiffRedesignSeeAll.yearStyle,
            color = RiffColors.white,
            tracked = false,
            maxLines = 1,
        )
        Box(
            Modifier
                .weight(RiffRedesignShell.fullFraction)
                .height(RiffRedesignShell.hairline)
                .background(RiffColors.white.copy(alpha = RiffRedesignSeeAll.yearRuleAlpha)),
        )
        RiffText(
            text = "$count ${if (count == 1) "record" else "records"}",
            style = RiffRedesignSeeAll.yearCountStyle,
            color = RiffColors.muted,
            tracked = false,
            maxLines = 1,
        )
    }
}

@Composable
private fun SeeAllCoverGrid(
    entries: List<SeeAllEntry>,
    owner: String,
    hoveredIndex: Int,
    onOpen: (SeeAllEntry) -> Unit,
    onPlay: (SeeAllEntry) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("see_all_cover_grid")) {
        val cols = when {
            maxWidth < RiffRedesignSeeAll.gridNarrowBreakpoint -> RiffRedesignSeeAll.gridColsNarrow
            maxWidth < RiffRedesignSeeAll.gridMediumBreakpoint -> RiffRedesignSeeAll.gridColsMedium
            else -> RiffRedesignSeeAll.gridColsWide
        }
        val rows = (entries.size + cols - 1) / cols
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(RiffRedesignSeeAll.gridGapY),
        ) {
            repeat(rows) { r ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignSeeAll.gridGapX),
                ) {
                    repeat(cols) { c ->
                        val idx = r * cols + c
                        val entry = entries.getOrNull(idx)
                        if (entry != null) {
                            SeeAllCoverCard(
                                entry = entry,
                                owner = owner,
                                forceHovered = idx == hoveredIndex,
                                onOpen = { onOpen(entry) },
                                onPlay = { onPlay(entry) },
                                modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                            )
                        } else {
                            Spacer(Modifier.weight(RiffRedesignShell.fullFraction))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeeAllCoverCard(
    entry: SeeAllEntry,
    owner: String,
    forceHovered: Boolean,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pointerHovered by interaction.collectIsHoveredAsState()
    val hovered = forceHovered || pointerHovered
    val coverShape = if (entry.round) CircleShape else RoundedCornerShape(RiffRedesignSeeAll.cardCorner)
    val artTrack = remember(entry.id, entry.artworkUrl, owner) {
        EmptyDesktopTrack.copy(id = entry.id, title = entry.title, artworkUrl = entry.artworkUrl, scope = owner)
    }

    Column(
        modifier
            .hoverable(interaction)
            .riffClickable(focusShape = RoundedCornerShape(RiffRedesignSeeAll.cardCorner), role = Role.Button, label = entry.title, onClick = onOpen)
            .testTag("see_all_card:${entry.title}"),
        horizontalAlignment = if (entry.round) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(RiffRedesignShell.fullFraction)
                .clip(coverShape)
                .background(RiffPageColour.slot),
        ) {
            Box(Modifier.fillMaxSize().trackArtwork(artTrack, requestPixels = 512))
            if (hovered) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = RiffRedesignSeeAll.cardHoverScrimAlpha)),
                )
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(RiffRedesignSeeAll.cardPlayInset)
                        .size(RiffRedesignSeeAll.cardPlaySize)
                        .clip(CircleShape)
                        .background(RiffColors.white, CircleShape)
                        .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Play ${entry.title}", onClick = onPlay),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(RiffIcons.Play, tint = Color.Black, modifier = Modifier.size(RiffRedesignSeeAll.cardPlayIcon))
                }
            }
        }
        Spacer(Modifier.height(RiffRedesignSeeAll.cardTitleTop))
        RiffText(
            text = entry.title,
            style = RiffRedesignSeeAll.cardTitleStyle.copy(textAlign = if (entry.round) TextAlign.Center else TextAlign.Start),
            color = RiffColors.white,
            tracked = false,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        if (entry.subtitle.isNotBlank()) {
            Spacer(Modifier.height(RiffRedesignSeeAll.cardSubTop))
            RiffText(
                text = entry.subtitle,
                style = RiffRedesignSeeAll.cardSubStyle.copy(textAlign = if (entry.round) TextAlign.Center else TextAlign.Start),
                color = RiffColors.muted,
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SeeAllVideoGrid(
    entries: List<SeeAllEntry>,
    owner: String,
    hoveredIndex: Int,
    onPlay: (SeeAllEntry) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("see_all_video_grid")) {
        val cols = when {
            maxWidth < RiffRedesignSeeAll.vgridNarrowBreakpoint -> RiffRedesignSeeAll.vgridColsNarrow
            maxWidth < RiffRedesignSeeAll.vgridMediumBreakpoint -> RiffRedesignSeeAll.vgridColsMedium
            else -> RiffRedesignSeeAll.vgridColsWide
        }
        val rows = (entries.size + cols - 1) / cols
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(RiffRedesignSeeAll.vgridGapY),
        ) {
            repeat(rows) { r ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignSeeAll.vgridGapX),
                ) {
                    repeat(cols) { c ->
                        val idx = r * cols + c
                        val entry = entries.getOrNull(idx)
                        if (entry != null) {
                            SeeAllVideoCard(
                                entry = entry,
                                owner = owner,
                                forceHovered = idx == hoveredIndex,
                                onPlay = { onPlay(entry) },
                                modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                            )
                        } else {
                            Spacer(Modifier.weight(RiffRedesignShell.fullFraction))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeeAllVideoCard(
    entry: SeeAllEntry,
    owner: String,
    forceHovered: Boolean,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pointerHovered by interaction.collectIsHoveredAsState()
    val hovered = forceHovered || pointerHovered
    val thumbShape = RoundedCornerShape(RiffRedesignSeeAll.videoCorner)
    val badgeShape = RoundedCornerShape(RiffRedesignSeeAll.videoBadgeCorner)
    val thumbTrack = remember(entry.id, entry.artworkUrl, owner) {
        EmptyDesktopTrack.copy(id = entry.id, title = entry.title, artworkUrl = entry.artworkUrl, scope = owner)
    }
    val avatarTrack = remember(entry.id, entry.avatarUrl, owner) {
        entry.avatarUrl?.let { EmptyDesktopTrack.copy(id = "${entry.id}:av", title = entry.subtitle, artworkUrl = it, scope = owner) }
    }

    Column(
        modifier
            .hoverable(interaction)
            .riffClickable(focusShape = thumbShape, role = Role.Button, label = entry.title, onClick = onPlay)
            .testTag("see_all_video:${entry.title}"),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(RiffRedesignSeeAll.videoAspect)
                .clip(thumbShape)
                .background(RiffPageColour.slot),
        ) {
            Box(Modifier.fillMaxSize().trackArtwork(thumbTrack, requestPixels = 512))
            if (hovered) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = RiffRedesignSeeAll.videoHoverScrimAlpha)),
                )
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(RiffRedesignSeeAll.videoPlaySize)
                        .clip(CircleShape)
                        .background(RiffColors.white.copy(alpha = RiffRedesignSeeAll.videoPlayBgAlpha), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(RiffIcons.Play, tint = Color.Black, modifier = Modifier.size(RiffRedesignSeeAll.videoPlayIcon))
                }
            }
            if (entry.durationLabel.isNotBlank()) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(RiffRedesignSeeAll.videoBadgeInset)
                        .clip(badgeShape)
                        .background(Color.Black.copy(alpha = RiffRedesignSeeAll.videoBadgeBgAlpha), badgeShape)
                        .padding(
                            horizontal = RiffRedesignSeeAll.videoBadgePadX,
                            vertical = RiffRedesignSeeAll.videoBadgePadY,
                        ),
                ) {
                    RiffText(
                        text = entry.durationLabel,
                        style = RiffRedesignSeeAll.videoBadgeStyle,
                        color = RiffColors.white,
                        tracked = false,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(RiffRedesignSeeAll.videoRowTop))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSeeAll.videoRowGap),
            verticalAlignment = Alignment.Top,
        ) {
            if (avatarTrack != null) {
                Box(
                    Modifier
                        .size(RiffRedesignSeeAll.videoAvatarSize)
                        .clip(CircleShape)
                        .background(RiffPageColour.slot),
                ) {
                    Box(Modifier.fillMaxSize().trackArtwork(avatarTrack, requestPixels = 128))
                }
            }
            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                RiffText(
                    text = entry.title,
                    style = RiffRedesignSeeAll.videoTitleStyle,
                    color = RiffColors.white,
                    tracked = false,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.subtitle.isNotBlank()) {
                    Spacer(Modifier.height(RiffRedesignSeeAll.videoSubTop))
                    RiffText(
                        text = entry.subtitle,
                        style = RiffRedesignSeeAll.cardSubStyle,
                        color = RiffColors.muted,
                        tracked = false,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SeeAllSongsColumns(
    entries: List<SeeAllEntry>,
    owner: String,
    hoveredIndex: Int,
    onPlayAt: (Int) -> Unit,
    onOpenMenu: (SongItem, Rect) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("see_all_songs_cols")) {
        val twoColumns = maxWidth >= RiffRedesignSeeAll.songsSingleColBreakpoint
        val showAlbum = maxWidth >= RiffRedesignSeeAll.songsHideAlbumBreakpoint || !twoColumns
        if (twoColumns) {
            val split = (entries.size + 1) / 2
            val left = entries.take(split)
            val right = entries.drop(split)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignSeeAll.songsColGap),
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                    left.forEachIndexed { i, entry ->
                        SeeAllSongRow(
                            number = i + 1,
                            entry = entry,
                            owner = owner,
                            showAlbum = showAlbum,
                            forceHovered = i == hoveredIndex,
                            onPlay = { onPlayAt(i) },
                            onOpenMenu = onOpenMenu,
                        )
                    }
                }
                Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                    right.forEachIndexed { j, entry ->
                        val idx = split + j
                        SeeAllSongRow(
                            number = idx + 1,
                            entry = entry,
                            owner = owner,
                            showAlbum = showAlbum,
                            forceHovered = idx == hoveredIndex,
                            onPlay = { onPlayAt(idx) },
                            onOpenMenu = onOpenMenu,
                        )
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth()) {
                entries.forEachIndexed { i, entry ->
                    SeeAllSongRow(
                        number = i + 1,
                        entry = entry,
                        owner = owner,
                        showAlbum = showAlbum,
                        forceHovered = i == hoveredIndex,
                        onPlay = { onPlayAt(i) },
                        onOpenMenu = onOpenMenu,
                    )
                }
            }
        }
    }
}

@Composable
private fun SeeAllSongRow(
    number: Int,
    entry: SeeAllEntry,
    owner: String,
    showAlbum: Boolean,
    forceHovered: Boolean,
    onPlay: () -> Unit,
    onOpenMenu: (SongItem, Rect) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pointerHovered by interaction.collectIsHoveredAsState()
    val hovered = forceHovered || pointerHovered
    val rowShape = RoundedCornerShape(RiffRedesignSeeAll.songRowCorner)
    val coverShape = RoundedCornerShape(RiffRedesignSeeAll.songCoverCorner)
    var moreRect by remember { mutableStateOf(Rect.Zero) }
    val song = remember(entry, owner) {
        entry.song ?: entry.card?.song(owner) ?: EmptyDesktopTrack.copy(
            id = entry.id,
            title = entry.title,
            artist = entry.subtitle,
            album = entry.album,
            durationMs = entry.durationMs,
            artworkUrl = entry.artworkUrl,
            scope = owner,
        )
    }

    Box(Modifier.fillMaxWidth().height(RiffRedesignSeeAll.songRowHeight)) {
        if (!hovered) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(RiffRedesignShell.hairline)
                    .background(RiffColors.white.copy(alpha = RiffRedesignSeeAll.songRowDividerAlpha)),
            )
        }
        Row(
            Modifier
                .fillMaxSize()
                .clip(rowShape)
                .then(
                    if (hovered) Modifier.background(RiffColors.white.copy(alpha = RiffRedesignSeeAll.songRowHoverAlpha), rowShape)
                    else Modifier,
                )
                .hoverable(interaction)
                .riffClickable(focusShape = rowShape, role = Role.Button, label = "${entry.title}, ${entry.subtitle}", onClick = onPlay)
                .padding(horizontal = RiffRedesignSeeAll.songRowPadX)
                .testTag("see_all_song_row:$number"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSeeAll.songRowGap),
        ) {
            RiffText(
                text = number.toString(),
                style = RiffRedesignSeeAll.songNumStyle.copy(textAlign = TextAlign.End),
                color = RiffColors.white.copy(alpha = RiffRedesignSeeAll.songNumAlpha),
                tracked = false,
                maxLines = 1,
                modifier = Modifier.width(RiffRedesignSeeAll.songNumWidth),
            )
            Box(
                Modifier
                    .size(RiffRedesignSeeAll.songCoverSize)
                    .clip(coverShape)
                    .background(RiffPageColour.slot),
            ) {
                Box(Modifier.fillMaxSize().trackArtwork(song, requestPixels = 160))
                if (hovered) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = RiffRedesignSeeAll.songCoverHoverScrimAlpha)),
                        contentAlignment = Alignment.Center,
                    ) {
                        RiffIcon(RiffIcons.Play, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignSeeAll.songCoverPlayIcon))
                    }
                }
            }
            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                RiffText(
                    text = entry.title,
                    style = RiffRedesignSeeAll.songTitleStyle,
                    color = RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.subtitle.isNotBlank()) {
                    RiffText(
                        text = entry.subtitle,
                        style = RiffRedesignSeeAll.songArtistStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignSeeAll.songArtistAlpha),
                        tracked = false,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (showAlbum) {
                RiffText(
                    text = entry.album,
                    style = RiffRedesignSeeAll.songAlbumStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignSeeAll.songAlbumAlpha),
                    tracked = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(RiffRedesignSeeAll.songAlbumWidth),
                )
            }
            RiffText(
                text = entry.durationLabel,
                style = RiffRedesignSeeAll.songLenStyle.copy(textAlign = TextAlign.End),
                color = RiffColors.white.copy(alpha = RiffRedesignSeeAll.songAlbumAlpha),
                tracked = false,
                maxLines = 1,
                modifier = Modifier.width(RiffRedesignSeeAll.songLenWidth),
            )
            Box(
                Modifier
                    .size(RiffRedesignSeeAll.songMoreSize)
                    .clip(CircleShape)
                    .onGloballyPositioned { moreRect = it.boundsInWindow() }
                    .riffClickable(
                        focusShape = CircleShape,
                        role = Role.Button,
                        label = "More options for ${entry.title}",
                    ) { onOpenMenu(song, moreRect) },
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(
                    RiffIcons.More,
                    tint = RiffColors.white.copy(alpha = RiffRedesignSeeAll.songAlbumAlpha),
                    modifier = Modifier.size(RiffRedesignSeeAll.songMoreIcon),
                )
            }
        }
    }
}

@Composable
private fun SeeAllLoadingFooter(text: String) {
    val accent = LocalAccent.current
    val trackColor = RiffColors.white.copy(alpha = RiffRedesignSeeAll.spinnerTrackAlpha)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = RiffRedesignSeeAll.moreTop)
            .testTag("see_all_loading_more"),
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignSeeAll.moreGap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(RiffRedesignSeeAll.spinnerSize)) {
            val stroke = Stroke(width = RiffRedesignSeeAll.spinnerStroke.toPx(), cap = StrokeCap.Round)
            drawCircle(color = trackColor, style = stroke)
            drawArc(
                color = accent,
                startAngle = RiffRedesignSeeAll.spinnerStartDegrees,
                sweepAngle = RiffRedesignSeeAll.spinnerSweepDegrees,
                useCenter = false,
                style = stroke,
            )
        }
        RiffText(
            text = text,
            style = RiffRedesignSeeAll.loadingMoreStyle,
            color = RiffColors.muted,
            tracked = false,
            maxLines = 1,
        )
    }
}

@Composable
private fun SeeAllSortMenuPopup(
    selected: SeeAllSort,
    options: List<SeeAllSort>,
    anchor: Rect?,
    onSelect: (SeeAllSort) -> Unit,
    onDismiss: () -> Unit,
) {
    val accent = LocalAccent.current
    val density = LocalDensity.current
    val gapY = with(density) { RiffRedesignSeeAll.sortMenuGapY.roundToPx() }
    val shape = RoundedCornerShape(RiffRedesignSeeAll.menuCorner)
    val provider = remember(anchor, gapY) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val a = anchor
                val x = if (a != null) (a.right.toInt() - popupContentSize.width).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                else ((windowSize.width - popupContentSize.width) / 2).coerceAtLeast(0)
                val y = if (a != null) (a.bottom.toInt() + gapY).coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
                else ((windowSize.height - popupContentSize.height) / 2).coerceAtLeast(0)
                return IntOffset(x, y)
            }
        }
    }
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Column(
            Modifier
                .width(RiffRedesignSeeAll.sortMenuWidth)
                .riffGlass(
                    role = RiffGlassRole.Popup,
                    shape = shape,
                    tint = RiffRedesignSeeAll.menuSurface.copy(alpha = RiffRedesignSeeAll.menuBgAlpha),
                    readPage = true,
                )
                .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignSeeAll.menuRimAlpha), shape)
                .padding(vertical = RiffRedesignSeeAll.menuPadY)
                .testTag("see_all_sort_menu"),
        ) {
            options.forEach { option ->
                val on = option == selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(RiffRedesignSeeAll.menuRowHeight)
                        .riffClickable(role = Role.RadioButton, label = option.label) { onSelect(option) }
                        .padding(horizontal = RiffRedesignSeeAll.menuRowPadX),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RiffText(
                        text = option.label,
                        style = RiffRedesignSeeAll.menuItemStyle,
                        color = RiffColors.white,
                        tracked = false,
                        maxLines = 1,
                        modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                    )
                    if (on) {
                        RiffIcon(RiffIcons.Check, tint = accent, modifier = Modifier.size(RiffRedesignSeeAll.menuIcon))
                    }
                }
            }
        }
    }
}

@Composable
private fun SeeAllSongMenuPopup(
    song: SongItem,
    anchor: Rect,
    dispatch: HostCommandSink,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val gapY = with(density) { RiffRedesignSeeAll.sortMenuGapY.roundToPx() }
    val shape = RoundedCornerShape(RiffRedesignSeeAll.menuCorner)
    val provider = remember(anchor, gapY) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val x = (anchor.right.toInt() - popupContentSize.width).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                val y = (anchor.bottom.toInt() + gapY).coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
                return IntOffset(x, y)
            }
        }
    }
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Column(
            Modifier
                .width(RiffRedesignSeeAll.songMenuWidth)
                .riffGlass(
                    role = RiffGlassRole.Popup,
                    shape = shape,
                    tint = RiffRedesignSeeAll.menuSurface.copy(alpha = RiffRedesignSeeAll.menuBgAlpha),
                    readPage = true,
                )
                .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignSeeAll.menuRimAlpha), shape)
                .padding(vertical = RiffRedesignSeeAll.menuPadY)
                .testTag("see_all_song_menu"),
        ) {
            SeeAllMenuRow(RiffIcons.Play, "Play now") { dispatch(DesktopCommand.PlayTrack(song)); onDismiss() }
            SeeAllMenuRow(RiffIcons.Queue, "Add to queue") { dispatch(DesktopCommand.AddTrackToQueue(song)); onDismiss() }
            SeeAllMenuRow(RiffIcons.Radio, "Start radio") {
                val videoId = song.id.removePrefix("youtube:")
                dispatch(DesktopCommand.BrowseProvider(radioVideoId = videoId, accountScope = song.scope.takeIf { it.startsWith("account_") }))
                onDismiss()
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = RiffRedesignSeeAll.menuDividerPadY)
                    .height(RiffRedesignShell.hairline)
                    .background(RiffColors.white.copy(alpha = RiffRedesignSeeAll.menuDividerAlpha)),
            )
            SeeAllMenuRow(RiffIcons.Library, "Go to album") { dispatch(DesktopCommand.OpenSongAlbum(song)); onDismiss() }
            SeeAllMenuRow(RiffIcons.Account, "Go to artist") { dispatch(DesktopCommand.OpenSongArtist(song)); onDismiss() }
        }
    }
}

@Composable
private fun SeeAllMenuRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignSeeAll.menuRowHeight)
            .riffClickable(role = Role.Button, label = label, onClick = onClick)
            .padding(horizontal = RiffRedesignSeeAll.menuRowPadX),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignSeeAll.menuRowGap),
    ) {
        RiffIcon(
            icon,
            tint = RiffColors.white.copy(alpha = RiffRedesignSeeAll.menuIconAlpha),
            modifier = Modifier.size(RiffRedesignSeeAll.menuIcon),
        )
        RiffText(label, style = RiffRedesignSeeAll.menuItemStyle, color = RiffColors.white, tracked = false, maxLines = 1)
    }
}
