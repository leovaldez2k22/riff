package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import java.util.Locale

/** What both the album and playlist pages need; each stage builds one. */
internal data class CollectionPageModel(
    val kind: String,
    val title: String,
    val subtitle: String,
    val tracks: List<SongItem>,
    val description: String,
    val color: Color,
    val count: Long,
    val ownPlaylist: Boolean,
    val playlistId: String? = null,
    val keys: List<String> = emptyList(),
    val artwork: SongItem? = null,
    val onLoadMore: (() -> Unit)? = null,
    /** Q18-093: the count the provider header states, for "so far" and "unavailable". */
    val headerSongCount: Int? = null,
    /** Change 6: the artist's other albums, shown under the track list. */
    val moreTitle: String = "",
    val more: List<LibraryTile> = emptyList(),
    val onOpenMore: (LibraryTile) -> Unit = {},
    val remoteBrowseId: String? = null,
    val remoteEditable: Boolean = false,
    /** Android CollectionTruncation's label: the list stops short of the whole collection, and says why. */
    val notice: String? = null,
    /** Each track's YouTube Music playlist entry (setVideoId), by index; what "Remove from playlist" sends. */
    val remoteEntries: List<String?> = emptyList(),
    /** Redesign v2 optional rich metadata (omitted cleanly when absent per §8). */
    val year: String? = null,
    val privacyLabel: String? = null,
    val releaseFooter: String? = null,
    val otherVersions: List<LibraryTile> = emptyList(),
    val onOpenOtherVersion: (LibraryTile) -> Unit = {},
    val onSeeAllMore: (() -> Unit)? = null,
    val addedLabelsByTrackId: Map<String, String> = emptyMap(),
    val likedTrackIds: Set<String> = emptySet(),
    val mosaicCovers: List<SongItem> = emptyList(),
    val toneOverride: Color? = null,
    val playingTrackIdOverride: String? = null,
    val showDescriptionMoreLink: Boolean = false,
    val summaryLine1Override: String? = null,
    val summaryLine2Override: String? = null,
    /** The songs are on their way: the page stands with its cover and title, and grey rows keep the songs' place. */
    val loading: Boolean = false,
    /** What only this kind of list can do, below the rest of its menu. */
    val extraMenu: List<MenuAction> = emptyList(),
)

/** Optional deterministic fixture override for offscreen gallery rendering (null in production). */
internal data class CollectionGalleryOverride(
    val model: CollectionPageModel,
    val playCounts: Map<String, String> = emptyMap(),
    val hoveredRowIndex: Int? = null,
)

internal val LocalCollectionGalleryOverride = staticCompositionLocalOf<CollectionGalleryOverride?> { null }

private enum class CollectionSortOption(val albumLabel: String, val playlistLabel: String) {
    Manual("Album order", "Manual ordering"),
    Title("Title", "Title"),
    Artist("Artist", "Artist"),
    Album("Album", "Album"),
}

private data class CollectionHeaderSlice(
    val saved: Boolean,
    val accountToken: AccountToken?,
    val albumSavedOnAccount: Boolean,
    val currentTrackId: String,
    val currentTrackScope: String,
)

/**
 * Redesign v2 Album & Playlist split-cover page (`06-album.html`, `07-playlist.html`, `LOCKED.md` "Album" & "Playlist"):
 * - Left (900 dp on 1920, sticky while right scrolls; collapses to stacked below 1100 dp): full-height cover (or 2x2
 *   mosaic on own playlists) fading into cover tone right & bottom, glass More at top-right, centred title (56),
 *   artist/owner (26), type/year & count/duration lines, Shuffle (56) / Play (300x60 white pill) / Save (56).
 * - Right (starts at 940 dp, ends 40 dp from edge): description (3 lines + More), Download all songs pill, Search field
 *   & Sort chip, numbered Album rows (58 dp with liked star / pink eq / play counts) or Playlist table (64 dp with 48 covers /
 *   Album / Added / Time), release footer, and More by artist / Other versions shelves.
 */
@Composable
internal fun CollectionPage(
    model: CollectionPageModel,
    dispatch: HostCommandSink,
    onPlay: (SongItem) -> Unit,
    onPlayCollection: (List<SongItem>, Int) -> Unit,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
    initialSearch: String = "",
    /** T6.4: public YouTube play counts, filled asynchronously; empty by default so every old caller is unchanged. */
    playCounts: Map<String, String> = emptyMap(),
    playCountEnricher: PlayCountEnricher? = null,
) {
    val galleryOverride = LocalCollectionGalleryOverride.current
    val effectiveModel = galleryOverride?.model ?: model
    val effectivePlayCounts = galleryOverride?.playCounts ?: playCounts
    // Owner, 10 December 2026: play counts on every song row; the app-wide lookup when no caller brings its own.
    val shared = LocalPlayCounts.current.takeIf { playCountEnricher == null && effectivePlayCounts.isEmpty() }
    val counts: Map<String, String> = playCountEnricher?.counts ?: shared?.counts ?: effectivePlayCounts
    val showPlays = playCountEnricher != null || shared != null || effectivePlayCounts.isNotEmpty()

    LaunchedEffect(effectiveModel.tracks, playCountEnricher) {
        playCountEnricher?.enqueue(effectiveModel.tracks.map { it.playCountCard() }, dataSaver = false)
    }

    val cover = effectiveModel.artwork ?: effectiveModel.tracks.firstOrNull() ?: EmptyDesktopTrack.copy(dominantColor = effectiveModel.color)
    val extractedTone by rememberCollectionTone(
        cover,
        fallbackKey = effectiveModel.remoteBrowseId ?: effectiveModel.playlistId ?: effectiveModel.title,
    )
    val tone = effectiveModel.toneOverride ?: extractedTone

    val firstTrackId = effectiveModel.tracks.firstOrNull()?.id
    val remoteId = effectiveModel.remoteBrowseId
    val headerSlice = collectHostSlice(
        firstTrackId to remoteId,
        CollectionHeaderSlice(false, null, false, "", ""),
    ) { snapshot ->
        CollectionHeaderSlice(
            saved = firstTrackId != null && snapshot.currentTrack.id == firstTrackId && snapshot.isCurrentTrackSaved,
            accountToken = snapshot.accountToken?.takeIf { snapshot.accountState is AccountState.SignedIn },
            albumSavedOnAccount = remoteId != null && (
                snapshot.savedAccountAlbums[remoteId]
                    ?: (snapshot.accountLibrary.pages[AccountLibraryKind.Albums] as? com.musicglass.data.PageState.Ready)
                        ?.items.orEmpty().any { it.browseId == remoteId }
                ),
            currentTrackId = snapshot.currentTrack.id,
            currentTrackScope = snapshot.currentTrack.scope,
        )
    }

    val isAlbum = effectiveModel.kind == "album"
    // Owner, 9 December 2026 (item 6): an album with an animated cover plays it on its page too, as on the phone. The
    // lookup is keyed by the album's first song; the setting and its Wi-Fi rule are the full player's.
    val animatedPolicy = collectHostSlice(false to false) { it.animatedCovers to it.animatedCoversWifiOnly }
    val albumLead = effectiveModel.tracks.firstOrNull()?.takeIf { isAlbum }
    val windowActive = LocalWindowVisible.current
    val animatedCover = rememberAnimatedCoverView(
        albumLead ?: EmptyDesktopTrack,
        enabled = !LocalMotionPolicy.current.reduced && animatedPolicy.first && albumLead != null && albumLead.id.isNotBlank(),
        wifiOnly = animatedPolicy.second,
        playing = windowActive && albumLead != null,
    )
    var search by remember(effectiveModel.kind, effectiveModel.title, initialSearch) { mutableStateOf(initialSearch) }
    val orderName = "order:" + (effectiveModel.playlistId ?: effectiveModel.remoteBrowseId ?: (effectiveModel.kind + ":" + effectiveModel.title)).take(180)
    val keptOrder = rememberChoice(orderName, CollectionSortOption.Manual.name) { word -> CollectionSortOption.entries.any { it.name == word } }
    val sortOption = CollectionSortOption.valueOf(keptOrder.value)
    var checking by remember { mutableStateOf(false) }
    var sortOpen by remember { mutableStateOf(false) }
    var sortAnchor by remember { mutableStateOf<Rect?>(null) }
    var moreOpen by remember { mutableStateOf(false) }
    var moreAnchor by remember { mutableStateOf<Rect?>(null) }
    var songMenuTarget by remember { mutableStateOf<Triple<SongItem, Int, Rect>?>(null) }
    var confirmRemove by remember { mutableStateOf<Pair<SongItem, AccountWriteAction.RemoveFromRemotePlaylist>?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var showDescription by remember { mutableStateOf(false) }

    val window = LocalDesktopWindow.current
    val accountToken = headerSlice.accountToken
    val albumSavedOnAccount = headerSlice.albumSavedOnAccount
    val isSpecialNonEditable = remoteId in setOf("VLLM", "VLSE") || effectiveModel.playlistId in setOf("VLLM", "VLSE")
    val canEditRemotePlaylist = !isAlbum && !isSpecialNonEditable && effectiveModel.remoteEditable && remoteId != null && accountToken != null
    val canEditPlaylist = !isAlbum && !isSpecialNonEditable && (effectiveModel.ownPlaylist || canEditRemotePlaylist)
    val partial = effectiveModel.tracks.size.toLong() < effectiveModel.count || effectiveModel.onLoadMore != null
    val hasAddedDates = effectiveModel.addedLabelsByTrackId.isNotEmpty()

    // K11 and feature 44: places are changed only while the list shows its own order, on a list of one's own.
    val localList = effectiveModel.playlistId?.takeIf { !isAlbum && effectiveModel.ownPlaylist && !isSpecialNonEditable && !partial }
    fun moveSong(from: Int, to: Int) {
        if (canEditRemotePlaylist && remoteId != null && accountToken != null) {
            val entries = effectiveModel.remoteEntries
            val moved = entries.getOrNull(from) ?: return
            dispatch(DesktopCommand.AccountWrite(AccountWriteAction.ReorderRemotePlaylist(remoteId, moved, followerAfterMove(entries, from, to), accountToken)))
        } else if (localList != null) effectiveModel.keys.getOrNull(from)?.let { dispatch(DesktopCommand.MovePlaylistEntry(localList, it, to)) }
    }

    val columnSort = remember(effectiveModel.kind, effectiveModel.title) { ColumnSort() }
    val filtered = remember(effectiveModel.tracks, search, sortOption, columnSort.column, columnSort.back) {
        val q = search.trim()
        val matching = if (q.isBlank()) effectiveModel.tracks.withIndex().toList()
        else effectiveModel.tracks.withIndex().filter {
            it.value.title.contains(q, ignoreCase = true) ||
                it.value.artist.contains(q, ignoreCase = true) ||
                it.value.album.contains(q, ignoreCase = true)
        }
        if (columnSort.column != null) columnSort.sorted(matching) { row, on -> songColumn(row.value, on) }
        else when (sortOption) {
            CollectionSortOption.Title -> matching.sortedBy { it.value.title.lowercase(Locale.ROOT) }
            CollectionSortOption.Artist -> matching.sortedBy { it.value.artist.lowercase(Locale.ROOT) }
            CollectionSortOption.Album -> matching.sortedBy { it.value.album.lowercase(Locale.ROOT) }
            else -> matching
        }
    }

    val line1 = remember(effectiveModel, isAlbum) {
        effectiveModel.summaryLine1Override ?: buildList {
            // 28 December 2026: YouTube's own line ("Playlist • 2026") stood above a second "Playlist"; it is this line then.
            add(if (isAlbum) "Album" else providerPlaylistLine(effectiveModel.subtitle) ?: "Playlist")
            if (!isAlbum && !effectiveModel.privacyLabel.isNullOrBlank()) add(effectiveModel.privacyLabel)
            if (!effectiveModel.year.isNullOrBlank()) add(effectiveModel.year)
        }.joinToString(" \u00b7 ")
    }
    val line2 = remember(effectiveModel) {
        effectiveModel.summaryLine2Override ?: if (effectiveModel.loading) "" else (
            collectionSummary(
                effectiveModel.headerSongCount,
                effectiveModel.tracks.map { it.durationMs },
                effectiveModel.onLoadMore == null,
                effectiveModel.count,
            ) ?: counted(effectiveModel.count, "song")
            )
    }

    val mosaicSongs = remember(effectiveModel, isAlbum) {
        when {
            effectiveModel.mosaicCovers.size >= 4 -> effectiveModel.mosaicCovers.take(4)
            !isAlbum && effectiveModel.ownPlaylist && effectiveModel.artwork == null && effectiveModel.tracks.size >= 4 -> {
                val distinct = effectiveModel.tracks.distinctBy { it.artworkKey ?: it.artworkUrl ?: it.album.ifBlank { it.id } }
                List(4) { i -> distinct[i % distinct.size] }
            }
            else -> emptyList()
        }
    }

    val listState = rememberLazyListState()
    val ownOrder = sortOption == CollectionSortOption.Manual && columnSort.column == null && search.isBlank()
    val remoteMovable = canEditRemotePlaylist && effectiveModel.remoteEntries.size == effectiveModel.tracks.size && effectiveModel.remoteEntries.none { it == null }
    val canMove = ownOrder && effectiveModel.tracks.size > 1 && (if (canEditRemotePlaylist) remoteMovable else localList != null)
    val latestMove = rememberUpdatedState<(Int, Int) -> Unit> { from, to -> moveSong(from, to) }
    val mover = remember(listState) { RowMover(listState) { from, to -> latestMove.value(from, to) } }.also {
        it.count = effectiveModel.tracks.size
        // While more songs are to load, the place after the last one shown is not the end of the playlist.
        it.lastSlot = if (partial) effectiveModel.tracks.size - 1 else effectiveModel.tracks.size
    }.takeIf { canMove }
    val redesignScroll = LocalRedesignScrollOffset.current
    LaunchedEffect(redesignScroll, effectiveModel.title) {
        if (redesignScroll > 0) {
            listState.scrollBy(redesignScroll.toFloat())
        }
    }

    val handleSave: () -> Unit = {
        if (isAlbum && remoteId != null && accountToken != null) {
            dispatch(DesktopCommand.AccountWrite(AccountWriteAction.SetAlbumSaved(remoteId, !albumSavedOnAccount, accountToken)))
        } else if (effectiveModel.tracks.isNotEmpty()) {
            saving = true
        }
    }

    val sidebarClearance = LocalSidebarClearance.current

    ShareToneWithTopBar(tone)
    CompositionLocalProvider(LocalPageTint provides tone, LocalColumnSort provides columnSort) {
        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .background(tone)
                .testTag("collection_stage"),
        ) {
            val stacked = maxWidth < RiffRedesignCollection.stackBreakpoint
            val compactWidth = maxWidth < RiffRedesignCollection.wideBreakpoint
            val coverWidth = when {
                !compactWidth -> RiffRedesignCollection.coverWidth
                else -> maxWidth * RiffRedesignCollection.mediumCoverFraction
            }
            val leftInset = if (!compactWidth) RiffRedesignCollection.leftContentStart else maxOf(sidebarClearance, RiffRedesignShell.edge)

            if (!stacked) {
                // Sticky full-height left cover pane (900 dp on 1920).
                CollectionCoverPane(
                    model = effectiveModel,
                    cover = cover,
                    animatedCover = animatedCover,
                    mosaicSongs = mosaicSongs,
                    tone = tone,
                    line1 = line1,
                    line2 = line2,
                    isAlbum = isAlbum,
                    saved = albumSavedOnAccount,
                    leftInset = leftInset,
                    compactWidth = compactWidth,
                    onOpenArtist = {
                        val first = effectiveModel.tracks.firstOrNull()
                        if (first != null) dispatch(DesktopCommand.OpenSongArtist(first))
                    },
                    onShuffle = {
                        if (effectiveModel.tracks.isNotEmpty()) onPlayCollection(effectiveModel.tracks.fairlyShuffled(), 0)
                    },
                    onPlay = {
                        if (effectiveModel.tracks.isNotEmpty()) onPlayCollection(effectiveModel.tracks, 0)
                    },
                    onSave = handleSave,
                    onMore = { anchor ->
                        moreAnchor = anchor
                        moreOpen = true
                    },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .width(coverWidth)
                        .fillMaxHeight()
                        .testTag("collection_cover"),
                )

                // Right scrollable pane (starts at 940 dp on 1920, ends 40 dp from right edge).
                val sideStart = coverWidth + RiffRedesignCollection.sideGap
                val sideWidth = (maxWidth - sideStart - RiffRedesignShell.edge).coerceAtLeast(RiffRedesignCollection.compactTableBreakpoint)
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(start = sideStart, end = RiffRedesignShell.edge)
                        .testTag("collection_list"),
                ) {
                    CollectionSideList(
                        listState = listState,
                        mover = mover,
                        model = effectiveModel,
                        isAlbum = isAlbum,
                        rows = filtered,
                        counts = counts,
                        showPlays = showPlays,
                        hasAddedDates = hasAddedDates,
                        search = search,
                        sortLabel = if (columnSort.column != null) "By column" else if (isAlbum) sortOption.albumLabel else sortOption.playlistLabel,
                        activeTrackId = effectiveModel.playingTrackIdOverride ?: headerSlice.currentTrackId,
                        activeTrackScope = if (effectiveModel.playingTrackIdOverride != null) null else headerSlice.currentTrackScope,
                        hoveredRowIndex = galleryOverride?.hoveredRowIndex,
                        // No song says its album (YouTube's own playlists): no empty column for it.
                        compact = sideWidth < RiffRedesignCollection.compactTableBreakpoint ||
                            !isAlbum && !hasAddedDates && effectiveModel.tracks.isNotEmpty() && effectiveModel.tracks.none { it.album.isNotBlank() },
                        onSearchChange = { search = it },
                        onOpenSort = { anchor ->
                            sortAnchor = anchor
                            sortOpen = true
                        },
                        onOpenDescription = { showDescription = true },
                        onDownloadAll = { effectiveModel.tracks.filterNot { it.onJellyfin }.forEach { dispatch(DesktopCommand.DownloadTrack(it)) } },
                        onPlayAt = { position ->
                            playFromRow(filtered.map { it.value }, position)?.let { (tracks, start) ->
                                onPlayCollection(tracks, start)
                            }
                        },
                        onOpenSongMenu = { song, originalIdx, at -> songMenuTarget = Triple(song, originalIdx, at) },
                        dispatch = dispatch,
                    )
                }
            } else {
                // Stacked layout for narrow windows (< 1100 dp): hero over scrollable list.
                RiffLazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().movesRows(mover).testTag("collection_list"),
                    contentPadding = PaddingValues(bottom = RiffRedesignCollection.listBottomClearance),
                ) {
                    item(key = "stacked-cover") {
                        CollectionCoverPane(
                            model = effectiveModel,
                            cover = cover,
                            animatedCover = animatedCover,
                            mosaicSongs = mosaicSongs,
                            tone = tone,
                            line1 = line1,
                            line2 = line2,
                            isAlbum = isAlbum,
                            saved = albumSavedOnAccount,
                            leftInset = maxOf(sidebarClearance, RiffRedesignShell.edge),
                            compactWidth = true,
                            stacked = true,
                            onOpenArtist = {
                                effectiveModel.tracks.firstOrNull()?.let { dispatch(DesktopCommand.OpenSongArtist(it)) }
                            },
                            onShuffle = {
                                if (effectiveModel.tracks.isNotEmpty()) onPlayCollection(effectiveModel.tracks.fairlyShuffled(), 0)
                            },
                            onPlay = {
                                if (effectiveModel.tracks.isNotEmpty()) onPlayCollection(effectiveModel.tracks, 0)
                            },
                            onSave = handleSave,
                            onMore = { anchor ->
                                moreAnchor = anchor
                                moreOpen = true
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(RiffRedesignCollection.stackedCoverHeight)
                                .testTag("collection_cover"),
                        )
                    }
                    item(key = "stacked-head") {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = maxOf(sidebarClearance, RiffRedesignShell.edge),
                                    end = RiffRedesignShell.edge,
                                    top = RiffRedesignCollection.stackedSidePadTop,
                                ),
                        ) {
                            CollectionSideHeaderControls(
                                model = effectiveModel,
                                isAlbum = isAlbum,
                                search = search,
                                sortLabel = if (columnSort.column != null) "By column" else if (isAlbum) sortOption.albumLabel else sortOption.playlistLabel,
                                filteredCount = filtered.size,
                                topPad = RiffDesktop.zero,
                                onSearchChange = { search = it },
                                onOpenSort = { anchor ->
                                    sortAnchor = anchor
                                    sortOpen = true
                                },
                                onOpenDescription = { showDescription = true },
                                onDownloadAll = { effectiveModel.tracks.filterNot { it.onJellyfin }.forEach { dispatch(DesktopCommand.DownloadTrack(it)) } },
                            )
                        }
                    }
                    if (effectiveModel.loading) item(key = "collection-loading") {
                        CollectionLoadingRows(Modifier.padding(start = maxOf(sidebarClearance, RiffRedesignShell.edge), end = RiffRedesignShell.edge))
                    }
                    itemsIndexed(
                        filtered,
                        key = { _, it -> effectiveModel.keys.getOrNull(it.index) ?: "${it.value.scope}:${it.value.id}:${it.index}" },
                    ) { pos, row ->
                        Box(Modifier.padding(start = maxOf(sidebarClearance, RiffRedesignShell.edge), end = RiffRedesignShell.edge)) {
                            val song = row.value
                            val playing = song.id == (effectiveModel.playingTrackIdOverride ?: headerSlice.currentTrackId)
                            val prevPlaying = pos > 0 && filtered[pos - 1].value.id == (effectiveModel.playingTrackIdOverride ?: headerSlice.currentTrackId)
                            if (isAlbum) {
                                CollectionAlbumRow(
                                    index = row.index,
                                    song = song,
                                    model = effectiveModel,
                                    playCount = if (showPlays) rowPlayCount(counts, song) else null,
                                    showPlays = showPlays,
                                    isNow = playing,
                                    showTopDivider = !playing && !prevPlaying,
                                    forceHovered = galleryOverride?.hoveredRowIndex == pos,
                                    onPlay = {
                                        playFromRow(filtered.map { it.value }, pos)?.let { (tracks, start) ->
                                            onPlayCollection(tracks, start)
                                        }
                                    },
                                    dispatch = dispatch,
                                    onOpenMenu = { songMenuTarget = Triple(song, row.index, it) },
                                )
                            } else {
                                CollectionPlaylistRow(
                                    index = row.index,
                                    song = song,
                                    model = effectiveModel,
                                    playCount = if (showPlays) rowPlayCount(counts, song) else null,
                                    addedLabel = effectiveModel.addedLabelsByTrackId[song.id].orEmpty(),
                                    showAdded = false,
                                    compact = true,
                                    isNow = playing,
                                    showTopDivider = !playing && !prevPlaying,
                                    onPlay = {
                                        playFromRow(filtered.map { it.value }, pos)?.let { (tracks, start) ->
                                            onPlayCollection(tracks, start)
                                        }
                                    },
                                    dispatch = dispatch,
                                    onOpenMenu = { songMenuTarget = Triple(song, row.index, it) },
                                    mover = mover,
                                )
                            }
                        }
                    }
                }
            }

            // The song menu, the same as everywhere; a list of one's own adds where the song stands and Remove.
            val openSongMenu = songMenuTarget
            RiffSongMenu(openSongMenu?.first, openSongMenu?.third, dispatch, more = {
                val held = remember { arrayOfNulls<Triple<SongItem, Int, Rect>>(1) }
                if (openSongMenu != null) held[0] = openSongMenu
                val target = held[0]
                if (target == null) emptyList() else {
                    val (song, at, _) = target
                    val host = LocalDesktopHost.current
                    val local = effectiveModel.playlistId?.takeIf { !isAlbum && effectiveModel.ownPlaylist && !isSpecialNonEditable }
                    buildList {
                        if (mover != null) {
                            val last = mover.lastSlot - 1
                            fun move(id: String, label: String, icon: ImageVector, to: Int) = add(MenuAction(id, label, icon) { moveSong(at, to) })
                            if (at > 1) move("move-top", "Move to top", RiffIcons.ArrowUp, 0)
                            if (at > 0) move("move-up", "Move up", RiffIcons.ArrowUp, at - 1)
                            if (at < last) move("move-down", "Move down", RiffIcons.ArrowDown, at + 1)
                        }
                        if (canEditRemotePlaylist) addAll(removeFromRemotePlaylistAction(song, effectiveModel, at, host?.snapshot) { ask -> confirmRemove = song to ask })
                        else if (local != null) add(MenuAction("remove-local", "Remove from playlist", RiffIcons.Trash) {
                            dispatch(DesktopCommand.RemovePlaylistEntry(local, effectiveModel.keys.getOrNull(at) ?: song.id))
                        })
                    }
                }
            }) { songMenuTarget = null }

            // Sort menu popup (07-playlist-sort.png).
            if (sortOpen) {
                CollectionMenuDimmer(onDismiss = { sortOpen = false })
                CollectionSortMenuPopup(
                    isAlbum = isAlbum,
                    selected = sortOption,
                    anchor = sortAnchor,
                    onSelect = { opt ->
                        keptOrder.value = opt.name
                        columnSort.clear()
                        sortOpen = false
                    },
                    onDismiss = { sortOpen = false },
                )
            }

            // Feature 35: a list of this PC by its own id, any other by its YouTube Music id.
            val keepId = if (isAlbum) null else effectiveModel.playlistId?.takeIf { effectiveModel.ownPlaylist && remoteId == null } ?: remoteId
            val kept = collectHostSlice<KeptPlaylist?>("kept:$keepId", null) { s -> s.keptPlaylists.firstOrNull { it.id == keepId } }
            var keeping by remember(keepId) { mutableStateOf(false) }
            if (keeping && keepId != null) KeepDownloadedDialog(effectiveModel.title, kept, { keeping = false }, { keeping = false; dispatch(DesktopCommand.StopKeepingDownloaded(keepId)) }) { limit ->
                keeping = false
                dispatch(DesktopCommand.KeepDownloaded(KeptPlaylist(keepId, effectiveModel.title, limit, accountToken?.scope.takeIf { remoteId != null }, onThisPc = remoteId == null)))
            }

            // Collection top-right More menu (07-playlist-menu.png).
            if (moreOpen) {
                CollectionMenuDimmer(onDismiss = { moreOpen = false })
                CollectionMoreMenuPopup(
                    isAlbum = isAlbum,
                    canEditPlaylist = canEditPlaylist,
                    canSaveAlbum = isAlbum && remoteId != null && accountToken != null,
                    albumSaved = albumSavedOnAccount,
                    anchor = moreAnchor,
                    onDismiss = { moreOpen = false },
                    // Feature 8: a station made from the whole list; Riff's own lists have none on YouTube Music.
                    onStartRadio = playlistStation(remoteId)?.let { station -> {
                        moreOpen = false
                        dispatch(DesktopCommand.PlayStation(station, "${effectiveModel.title} radio", accountToken?.scope))
                    } },
                    onSendToPhone = {
                        moreOpen = false
                        dispatch(DesktopCommand.SendToPhone(effectiveModel.tracks))
                    },
                    onSaveAlbum = {
                        moreOpen = false
                        if (remoteId != null && accountToken != null) {
                            dispatch(DesktopCommand.AccountWrite(AccountWriteAction.SetAlbumSaved(remoteId, !albumSavedOnAccount, accountToken)))
                        }
                    },
                    onCheck = if (isAlbum || effectiveModel.tracks.isEmpty()) null else { { moreOpen = false; checking = true } },
                    onSaveFile = if (isAlbum || effectiveModel.tracks.isEmpty()) null else { csv -> moreOpen = false; savePlaylistFile(window, effectiveModel.title, effectiveModel.tracks, csv, dispatch) },
                    extra = effectiveModel.extraMenu + if (keepId == null || effectiveModel.tracks.none(::canDownloadSong)) emptyList() else
                        listOf(MenuAction("keep-downloaded", if (kept == null) "Keep downloaded" else "Kept downloaded, up to ${downloadSizeText(kept.limitBytes)}", RiffIcons.Download) { moreOpen = false; keeping = true }),
                    onRename = {
                        moreOpen = false
                        renaming = true
                    },
                    onDelete = {
                        moreOpen = false
                        deleting = true
                    },
                )
            }

            if (checking) PlaylistCheckDialog(effectiveModel.tracks, partial, canEditRemotePlaylist, canRemove = { at ->
                if (canEditRemotePlaylist) effectiveModel.remoteEntries.getOrNull(at) != null && effectiveModel.tracks[at].accountVideoId() != null
                else effectiveModel.playlistId != null && effectiveModel.ownPlaylist && !isSpecialNonEditable && effectiveModel.keys.getOrNull(at) != null
            }, onDismiss = { checking = false }) { rows ->
                checking = false
                if (canEditRemotePlaylist && remoteId != null && accountToken != null) dispatch(DesktopCommand.AccountWrite(AccountWriteAction.RemoveManyFromRemotePlaylist(remoteId,
                    rows.map { checkNotNull(effectiveModel.remoteEntries[it]) to checkNotNull(effectiveModel.tracks[it].accountVideoId()) }, accountToken)))
                else effectiveModel.playlistId?.let { dispatch(DesktopCommand.RemovePlaylistEntries(it, rows.map(effectiveModel.keys::get))) }
            }

            // Full description popup.
            RiffGlassPopup(showDescription, { showDescription = false }, anchor = null, veil = true, paneTitle = "Description") {
                RiffGlassMenuTitle(effectiveModel.title)
                Box(Modifier.fillMaxWidth().padding(horizontal = RiffMenu.edge, vertical = RiffSpace.item)) {
                    RiffText(effectiveModel.description, style = RiffText.body, color = RiffColors.white, maxLines = 12)
                }
                RiffGlassMenuRow("Close") { showDescription = false }
            }

            // Save playlist on this PC dialog (preserves CollectionSaveHostTest).
            if (saving) {
                NameDialog(
                    if (partial) "Save ${effectiveModel.tracks.size} loaded songs on this PC" else "Save as a playlist on this PC",
                    effectiveModel.title,
                    { saving = false },
                ) { name ->
                    dispatch(DesktopCommand.CreatePlaylistFromTracks(name, effectiveModel.tracks, accountToken))
                    saving = false
                }
            }

            // Rename playlist dialog.
            if (renaming) {
                NameDialog("Rename playlist", effectiveModel.title, { renaming = false }) { newName ->
                    if (canEditRemotePlaylist && remoteId != null && accountToken != null) {
                        dispatch(DesktopCommand.AccountWrite(AccountWriteAction.RenameRemotePlaylist(remoteId, newName, accountToken)))
                    } else {
                        effectiveModel.playlistId?.let { dispatch(DesktopCommand.RenamePlaylist(it, newName)) }
                    }
                    renaming = false
                }
            }

            // Delete playlist confirmation.
            if (deleting) {
                DeletePlaylistDialog(effectiveModel.title, { deleting = false }) {
                    deleting = false
                    if (canEditRemotePlaylist && remoteId != null && accountToken != null) {
                        dispatch(DesktopCommand.AccountWrite(AccountWriteAction.DeleteRemotePlaylist(remoteId, accountToken)))
                        dispatch(DesktopCommand.NavigateBack)
                    } else {
                        effectiveModel.playlistId?.let {
                            dispatch(DesktopCommand.DeletePlaylist(it))
                            dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library))
                        }
                    }
                }
            }

            // Remote playlist row removal confirmation (preserves RemovePlaylistSongTest).
            confirmRemove?.let { (song, ask) ->
                RiffGlassDialog(
                    "Remove from playlist?",
                    song.title,
                    "Remove",
                    style = DialogStyle.Destructive,
                    onConfirm = {
                        dispatch(DesktopCommand.AccountWrite(ask))
                        confirmRemove = null
                    },
                    onDismiss = { confirmRemove = null },
                )
            }
        }
    }
}

@Composable
private fun CollectionCoverPane(
    model: CollectionPageModel,
    cover: SongItem,
    animatedCover: AnimatedCoverView? = null,
    mosaicSongs: List<SongItem>,
    tone: Color,
    line1: String,
    line2: String,
    isAlbum: Boolean,
    saved: Boolean,
    leftInset: androidx.compose.ui.unit.Dp,
    compactWidth: Boolean,
    onOpenArtist: () -> Unit,
    onShuffle: () -> Unit,
    onPlay: () -> Unit,
    onSave: () -> Unit,
    onMore: (Rect) -> Unit,
    modifier: Modifier = Modifier,
    stacked: Boolean = false,
) {
    val moreAt = rememberPlacedBounds()
    val roundShape = CircleShape
    val playShape = RoundedCornerShape(RiffRedesignCollection.playCorner)
    val artistText = model.subtitle.takeIf { isAlbum || providerPlaylistLine(it) == null }.orEmpty().ifBlank { if (!isAlbum && model.ownPlaylist) "You" else "" }

    Box(modifier = modifier) {
        // Cover picture (full-bleed cover or 2x2 mosaic on own playlists).
        if (mosaicSongs.size >= 4) {
            Column(Modifier.fillMaxSize()) {
                for (r in 0 until 2) {
                    Row(Modifier.fillMaxWidth().weight(RiffRedesignShell.fullFraction)) {
                        for (c in 0 until 2) {
                            Box(
                                Modifier
                                    .fillMaxHeight()
                                    .weight(RiffRedesignShell.fullFraction)
                                    .trackArtwork(mosaicSongs[r * 2 + c], requestPixels = 512),
                            )
                        }
                    }
                }
            }
        } else {
            Box(Modifier.fillMaxSize().trackArtwork(cover, requestPixels = 2048, fallbackKey = model.remoteBrowseId ?: model.playlistId ?: model.title)
                .then(animatedCover?.let { Modifier.animatedCoverFrame(it.frame, it.alpha) } ?: Modifier))
        }

        // Two-layer shade fading into tone on right & bottom (06-album.html .cover .shade).
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.00f to Color.Black.copy(alpha = RiffRedesignCollection.shadeTopBlackAlpha),
                            0.30f to Color.Transparent,
                            0.46f to Color.Transparent,
                            // Behind the title, so it does not run into words printed on the cover.
                            RiffRedesignCollection.shadeTitleStop to tone.copy(alpha = RiffRedesignCollection.shadeTitleAlpha),
                            1.00f to tone,
                        ),
                    )
                    if (!stacked) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0.55f to Color.Transparent,
                                0.97f to tone,
                                1.00f to tone,
                            ),
                        )
                    }
                },
        )

        // Top-right round glass More button (.cmore: left 812 = end 40 on 900 cover, top 34, 48x48).
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = RiffRedesignCollection.cmoreTop, end = RiffRedesignCollection.cmoreEnd)
                .size(RiffRedesignCollection.cmoreSize)
                .placedBounds(moreAt)
                .riffGlass(
                    role = RiffGlassRole.Chip,
                    shape = CircleShape,
                    tint = RiffColors.white.copy(alpha = RiffRedesignCollection.roundBgAlpha),
                )
                .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignCollection.menuRimAlpha), CircleShape)
                .riffClickable(focusShape = CircleShape, role = Role.Button, label = "More") {
                    onMore(moreAt.inWindow())
                }
                .testTag("collection_cover_more"),
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(RiffIcons.More, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignCollection.cmoreIcon))
        }

        // Centered title block (.titles: left 140, right 60, bottom 210).
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(
                    start = leftInset,
                    end = RiffRedesignCollection.leftContentEnd,
                    bottom = if (stacked) RiffRedesignCollection.stackedTitlesBottom else RiffRedesignCollection.titlesBottom,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RiffText(
                text = model.title,
                // A long name in a smaller size keeps its end ("Ma Meilleure Ennemie ft. Coldp…").
                style = if (model.title.length > RiffCollection.longName) RiffRedesignCollection.coverLongTitleStyle else RiffRedesignCollection.coverTitleStyle,
                color = RiffColors.white,
                tracked = false,
                isPageTitle = true,
                textAlign = TextAlign.Center,
                maxLines = if (model.title.length > RiffCollection.longName) 3 else 2,
                modifier = Modifier.pageTitleFocus(),
            )
            if (artistText.isNotBlank()) {
                Spacer(Modifier.height(RiffRedesignCollection.artistTop))
                Box(
                    Modifier.then(
                        if (isAlbum) Modifier.clickable(role = Role.Button, onClickLabel = "Open $artistText", onClick = onOpenArtist)
                        else Modifier,
                    ),
                ) {
                    RiffText(
                        text = artistText,
                        style = RiffRedesignCollection.coverArtistStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignCollection.artistAlpha),
                        tracked = false,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(RiffRedesignCollection.lineTop))
            RiffText(
                text = line1,
                style = RiffRedesignCollection.coverLineStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignCollection.lineAlpha),
                tracked = false,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            if (line2.isNotBlank()) {
                Spacer(Modifier.height(RiffRedesignCollection.line2Top))
                RiffText(
                    text = line2,
                    style = RiffRedesignCollection.coverLineStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignCollection.lineAlpha),
                    tracked = false,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }

        // Actions row (.actions: bottom 120, Shuffle 56 + Play 300x60 + Save 56).
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(
                    start = leftInset,
                    end = RiffRedesignCollection.leftContentEnd,
                    bottom = if (stacked) RiffRedesignCollection.stackedActionsBottom else RiffRedesignCollection.actionsBottom,
                ),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignCollection.actionsGap, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(RiffRedesignCollection.roundSize)
                    .clip(roundShape)
                    .background(RiffColors.white.copy(alpha = RiffRedesignCollection.roundBgAlpha))
                    .border(
                        RiffRedesignShell.hairline,
                        RiffColors.white.copy(alpha = RiffRedesignCollection.roundRimAlpha),
                        roundShape,
                    )
                    .riffClickable(focusShape = roundShape, role = Role.Button, label = "Shuffle", onClick = onShuffle)
                    .testTag("collection_shuffle"),
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(RiffIcons.Shuffle, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignCollection.roundIcon))
            }

            Row(
                Modifier
                    .width(if (stacked || compactWidth) RiffRedesignCollection.playMediumWidth else RiffRedesignCollection.playWidth)
                    .height(RiffRedesignCollection.playHeight)
                    .clip(playShape)
                    .background(RiffColors.white)
                    .riffClickable(
                        focusShape = playShape,
                        role = Role.Button,
                        label = "Play",
                        enabled = model.tracks.isNotEmpty(),
                        onClick = onPlay,
                    )
                    .testTag("collection_play"),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignCollection.playGap, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RiffIcon(RiffIcons.Play, tint = tone, modifier = Modifier.size(RiffRedesignCollection.playIcon))
                RiffText("Play", style = RiffRedesignCollection.playLabelStyle, color = tone, tracked = false)
            }

            val saveLabel = if (isAlbum) (if (saved) "Remove album from library" else "Save album") else "Save"
            Box(
                Modifier
                    .size(RiffRedesignCollection.roundSize)
                    .clip(roundShape)
                    .background(RiffColors.white.copy(alpha = RiffRedesignCollection.roundBgAlpha))
                    .border(
                        RiffRedesignShell.hairline,
                        RiffColors.white.copy(alpha = RiffRedesignCollection.roundRimAlpha),
                        roundShape,
                    )
                    .riffClickable(
                        focusShape = roundShape,
                        role = Role.Button,
                        label = saveLabel,
                        enabled = model.tracks.isNotEmpty(),
                        onClick = onSave,
                    )
                    .testTag("collection_save"),
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(
                    icon = if (saved) RiffIcons.Check else RiffIcons.Add,
                    tint = RiffColors.white,
                    modifier = Modifier.size(RiffRedesignCollection.roundIcon),
                )
            }
        }
    }
}

@Composable
private fun CollectionSideList(
    listState: LazyListState,
    model: CollectionPageModel,
    isAlbum: Boolean,
    rows: List<IndexedValue<SongItem>>,
    counts: Map<String, String>,
    showPlays: Boolean,
    hasAddedDates: Boolean,
    search: String,
    sortLabel: String,
    activeTrackId: String,
    activeTrackScope: String?,
    hoveredRowIndex: Int?,
    compact: Boolean,
    onSearchChange: (String) -> Unit,
    onOpenSort: (Rect) -> Unit,
    onOpenDescription: () -> Unit,
    onDownloadAll: () -> Unit,
    onPlayAt: (Int) -> Unit,
    onOpenSongMenu: (SongItem, Int, Rect) -> Unit,
    dispatch: HostCommandSink,
    mover: RowMover? = null,
) {
    RiffLazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().movesRows(mover),
        contentPadding = PaddingValues(bottom = RiffRedesignCollection.listBottomClearance),
    ) {
        item(key = "side-header") {
            CollectionSideHeaderControls(
                model = model,
                isAlbum = isAlbum,
                search = search,
                sortLabel = sortLabel,
                filteredCount = rows.size,
                topPad = RiffRedesignCollection.sideTop,
                onSearchChange = onSearchChange,
                onOpenSort = onOpenSort,
                onOpenDescription = onOpenDescription,
                onDownloadAll = onDownloadAll,
            )
        }

        if (!isAlbum) {
            softItem(key = "playlist-cols") {
                CollectionPlaylistColumns(showAdded = hasAddedDates && !compact, compact = compact)
            }
        }

        itemsIndexed(
            rows,
            key = { _, it -> model.keys.getOrNull(it.index) ?: "${it.value.scope}:${it.value.id}:${it.index}" },
            contentType = { _, _ -> if (isAlbum) "album-row" else "playlist-row" },
        ) { pos, row ->
            val song = row.value
            val isNow = song.id == activeTrackId && (activeTrackScope == null || song.scope == activeTrackScope || publicSongId(song) != null)
            val prevIsNow = pos > 0 && rows[pos - 1].value.id == activeTrackId &&
                (activeTrackScope == null || rows[pos - 1].value.scope == activeTrackScope || publicSongId(rows[pos - 1].value) != null)
            if (isAlbum) {
                CollectionAlbumRow(
                    index = row.index,
                    song = song,
                    model = model,
                    playCount = if (showPlays) rowPlayCount(counts, song) else null,
                    showPlays = showPlays,
                    isNow = isNow,
                    showTopDivider = !isNow && !prevIsNow,
                    forceHovered = hoveredRowIndex == pos,
                    onPlay = { onPlayAt(pos) },
                    dispatch = dispatch,
                                onOpenMenu = { onOpenSongMenu(song, row.index, it) },
                )
            } else {
                CollectionPlaylistRow(
                    index = row.index,
                    song = song,
                    model = model,
                    playCount = if (showPlays) rowPlayCount(counts, song) else null,
                    addedLabel = model.addedLabelsByTrackId[song.id].orEmpty(),
                    showAdded = hasAddedDates && !compact,
                    compact = compact,
                    isNow = isNow,
                    showTopDivider = !isNow && !prevIsNow,
                    onPlay = { onPlayAt(pos) },
                    dispatch = dispatch,
                                onOpenMenu = { onOpenSongMenu(song, row.index, it) },
                    mover = mover,
                )
            }
        }

        if (model.loading) item(key = "collection-loading") { CollectionLoadingRows() }

        model.notice?.let { notice ->
            softItem(key = "collection-notice") {
                Spacer(Modifier.height(RiffRedesignCollection.footTop))
                RiffText(notice, style = RiffRedesignCollection.footStyle, color = RiffColors.muted, tracked = false, maxLines = 3)
            }
        }
        model.onLoadMore?.let { load ->
            item(key = "collection-load-more") {
                Spacer(Modifier.height(RiffRedesignCollection.footTop))
                RiffButton("Load more", load)
            }
        }

        if (isAlbum && !model.releaseFooter.isNullOrBlank() && search.isBlank()) {
            softItem(key = "release-footer") {
                Spacer(Modifier.height(RiffRedesignCollection.footTop))
                RiffText(
                    text = model.releaseFooter,
                    style = RiffRedesignCollection.footStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignCollection.footAlpha),
                    tracked = false,
                    maxLines = 4,
                    modifier = Modifier.testTag("collection_release_footer"),
                )
            }
        }

        if (model.more.isNotEmpty() && search.isBlank()) {
            softItem(key = "more-by") {
                CollectionBottomShelf(
                    title = model.moreTitle.ifBlank { "More by ${model.subtitle}" },
                    tiles = model.more,
                    onSeeAll = model.onSeeAllMore,
                    onOpenTile = model.onOpenMore,
                    modifier = Modifier.testTag("more_by"),
                )
            }
        }

        if (model.otherVersions.isNotEmpty() && search.isBlank()) {
            softItem(key = "other-versions") {
                CollectionBottomShelf(
                    title = "Other versions",
                    tiles = model.otherVersions,
                    onSeeAll = null,
                    onOpenTile = model.onOpenOtherVersion,
                    modifier = Modifier.testTag("other_versions"),
                )
            }
        }
    }
}

@Composable
private fun CollectionSideHeaderControls(
    model: CollectionPageModel,
    isAlbum: Boolean,
    search: String,
    sortLabel: String,
    filteredCount: Int,
    topPad: androidx.compose.ui.unit.Dp,
    onSearchChange: (String) -> Unit,
    onOpenSort: (Rect) -> Unit,
    onOpenDescription: () -> Unit,
    onDownloadAll: () -> Unit,
) {
    val accent = LocalAccent.current
    val selection = LocalRowSelection.current
    val picked = selection?.selected?.size ?: 0
    val dlShape = RoundedCornerShape(RiffRedesignCollection.dlCorner)
    val findShape = RoundedCornerShape(RiffRedesignCollection.findCorner)
    val sortShape = RoundedCornerShape(RiffRedesignCollection.sortCorner)
    val sortAt = rememberPlacedBounds()
    var descriptionOverflows by remember(model.description) { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().padding(top = topPad)) {
        if (model.description.isNotBlank()) {
            RiffText(
                text = model.description,
                style = RiffRedesignCollection.aboutStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignCollection.aboutAlpha),
                tracked = false,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = "Read full description", onClick = onOpenDescription)
                    .testTag("collection_description"),
            )
            if (isAlbum && (model.showDescriptionMoreLink || model.description.length > 140 || descriptionOverflows)) {
                Spacer(Modifier.height(RiffRedesignCollection.moreLinkTop))
                Box(
                    Modifier
                        .clickable(role = Role.Button, onClickLabel = "More", onClick = onOpenDescription)
                        .testTag("collection_description_more"),
                ) {
                    RiffText("More", style = RiffRedesignCollection.moreLinkStyle, color = RiffColors.white, tracked = false)
                }
            }
            Spacer(Modifier.height(RiffRedesignCollection.dlTop))
        }

        if (isAlbum) AlbumBookletLink(model)

        // Download all songs outlined pill (.dl). Songs on the user's own server are not kept offline.
        if (model.tracks.any { !it.onJellyfin }) {
            Row(
                Modifier
                    .height(RiffRedesignCollection.dlHeight)
                    .clip(dlShape)
                    .border(
                        RiffRedesignCollection.dlStroke,
                        RiffColors.white.copy(alpha = RiffRedesignCollection.dlRimAlpha),
                        dlShape,
                    )
                    .riffClickable(focusShape = dlShape, role = Role.Button, label = "Download all songs", onClick = onDownloadAll)
                    .padding(start = RiffRedesignCollection.dlStartPad, end = RiffRedesignCollection.dlEndPad)
                    .testTag("collection_download_all"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignCollection.dlGap),
            ) {
                RiffIcon(RiffIcons.Download, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignCollection.dlIcon))
                RiffText("Download all songs", style = RiffRedesignCollection.dlStyle, color = RiffColors.white, tracked = false)
            }
            Spacer(Modifier.height(RiffRedesignCollection.toolsTop))
        }

        // Search field + Sort chip (.tools).
        Row(
            Modifier
                .fillMaxWidth()
                .padding(bottom = RiffRedesignCollection.toolsBottom)
                .testTag("collection_tools"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignCollection.toolsGap),
        ) {
            val placeholder = if (isAlbum) "Search this album" else "Search this playlist"
            Row(
                Modifier
                    .weight(RiffRedesignShell.fullFraction)
                    .height(RiffRedesignCollection.findHeight)
                    .clip(findShape)
                    .border(
                        RiffRedesignCollection.findStroke,
                        RiffColors.white.copy(alpha = RiffRedesignCollection.findRimAlpha),
                        findShape,
                    )
                    .padding(horizontal = RiffRedesignCollection.findPadX),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignCollection.findGap),
            ) {
                RiffIcon(
                    RiffIcons.Search,
                    tint = RiffColors.white.copy(alpha = RiffRedesignCollection.findPlaceholderAlpha),
                    modifier = Modifier.size(RiffRedesignCollection.findIcon),
                )
                Box(Modifier.weight(RiffRedesignShell.fullFraction), contentAlignment = Alignment.CenterStart) {
                    if (search.isEmpty()) {
                        RiffText(
                            text = placeholder,
                            style = RiffRedesignCollection.findStyle,
                            color = RiffColors.white.copy(alpha = RiffRedesignCollection.findPlaceholderAlpha),
                            tracked = false,
                            maxLines = 1,
                        )
                    }
                    BasicTextField(
                        value = search,
                        onValueChange = onSearchChange,
                        singleLine = true,
                        textStyle = RiffRedesignCollection.findStyle.copy(color = RiffColors.white),
                        cursorBrush = SolidColor(accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        modifier = Modifier
                            .fillMaxWidth()
                            .riffTypingField()
                            .testTag("collection_search_field")
                            .semantics { contentDescription = "Search field" },
                    )
                }
            }

            Row(
                Modifier
                    .height(RiffRedesignCollection.sortHeight)
                    .placedBounds(sortAt)
                    .clip(sortShape)
                    .background(RiffColors.white.copy(alpha = RiffRedesignCollection.sortBgAlpha))
                    .riffClickable(focusShape = sortShape, role = Role.Button, label = "Sort: $sortLabel") {
                        onOpenSort(sortAt.inWindow())
                    }
                    .padding(start = RiffRedesignCollection.sortStartPad, end = RiffRedesignCollection.sortEndPad)
                    .testTag("collection_sort"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignCollection.sortGap),
            ) {
                RiffIcon(RiffIcons.Sort, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignCollection.sortIcon))
                RiffText(sortLabel, style = RiffRedesignCollection.sortStyle, color = RiffColors.white, tracked = false)
            }
        }

        if (picked > 0 || search.isNotBlank()) {
            RiffText(
                text = if (picked > 0) "$picked of ${counted(model.tracks.size, "song")} selected" else "$filteredCount of ${counted(model.tracks.size, "song")}",
                style = RiffRedesignCollection.rowMetaStyle,
                color = RiffColors.muted,
                tracked = false,
                modifier = Modifier.padding(bottom = RiffRedesignCollection.toolsBottom),
            )
        }
    }
}

@Composable
private fun CollectionAlbumRow(
    index: Int,
    song: SongItem,
    model: CollectionPageModel,
    playCount: String?,
    showPlays: Boolean,
    isNow: Boolean,
    showTopDivider: Boolean,
    forceHovered: Boolean,
    onPlay: () -> Unit,
    dispatch: HostCommandSink,
    onOpenMenu: (Rect) -> Unit,
) {
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val hoveredState by interaction.collectIsHoveredAsState()
    val hovered = hoveredState || forceHovered
    val likedFromHost = collectHostSlice(song.id to song.scope, false) { snapshot ->
        snapshot.accountLikes[song.accountVideoId()] == true ||
            (snapshot.currentTrack.id == song.id && snapshot.isCurrentTrackSaved)
    }
    val liked = likedFromHost || song.id in model.likedTrackIds

    val rowShape = RoundedCornerShape(RiffRedesignCollection.rowCorner)
    val rowBg = when {
        isNow -> RiffColors.white.copy(alpha = RiffRedesignCollection.rowNowBgAlpha)
        hovered -> RiffColors.white.copy(alpha = RiffRedesignCollection.rowHoverBgAlpha)
        else -> Color.Transparent
    }

    val singleAlbumArtist = remember(model.tracks) {
        model.tracks.map { it.artist.trim() }.filter { it.isNotEmpty() }.distinct().singleOrNull()
    }
    val sameSinger = singleAlbumArtist != null && song.artist.trim().equals(singleAlbumArtist, ignoreCase = true)
    // A guest singer is named, and a link; the album's own singer already stands above the list.
    val singersShown = song.singers.size > 1 || (song.artist.isNotBlank() && !sameSinger && playCount.isNullOrBlank())

    SongRowFrame(song, dispatch, onPlay, key = model.keys.getOrNull(index) ?: songSelectionKey(song), shape = rowShape, onMenu = onOpenMenu) { row ->
    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignCollection.albumRowHeight)
            .drawBehind {
                if (showTopDivider && !hovered) {
                    drawLine(
                        color = RiffColors.white.copy(alpha = RiffRedesignCollection.rowDividerAlpha),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, 0f),
                        strokeWidth = RiffRedesignShell.hairline.toPx(),
                    )
                }
            }
            .clip(rowShape)
            .then(row.fading(rowBg))
            .hoverable(interaction)
            .then(row.touch)
            .padding(horizontal = RiffRedesignCollection.rowPadX)
            .testTag("collection_row:$index"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // .mk (22dp): liked star icon (when not playing).
        Box(Modifier.width(RiffRedesignCollection.albumMarkWidth), contentAlignment = Alignment.CenterStart) {
            if (!isNow && liked) {
                RiffIcon(
                    icon = RiffIcons.StarFilled,
                    tint = RiffColors.white.copy(alpha = RiffRedesignCollection.albumMarkAlpha),
                    modifier = Modifier.size(RiffRedesignCollection.albumMarkIcon),
                    label = "Liked",
                )
            }
        }

        // .no (40dp): pink 3-bar eq when playing, track number otherwise.
        Box(Modifier.width(RiffRedesignCollection.albumNoWidth), contentAlignment = Alignment.CenterStart) {
            if (isNow) {
                CollectionEqBars(accent)
            } else {
                RiffText(
                    text = "${index + 1}",
                    style = RiffRedesignCollection.albumNoStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignCollection.albumNoAlpha),
                    tracked = false,
                )
            }
        }

        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
            RiffText(
                text = song.title,
                style = if (isNow) RiffRedesignCollection.albumTitleNowStyle else RiffRedesignCollection.albumTitleStyle,
                color = if (isNow) accent else RiffColors.white,
                tracked = false,
                maxLines = 1,
            )
            val metaColor = RiffColors.white.copy(alpha = RiffRedesignCollection.rowMetaAlpha)
            if (singersShown) SongLine(song, dispatch, RiffRedesignCollection.rowMetaStyle, metaColor, Modifier.testTag("collection_plays:${song.id}"), playCount)
            else if (song.explicit || !playCount.isNullOrBlank() || showPlays) Row(verticalAlignment = Alignment.CenterVertically) {
                if (song.explicit) { ExplicitMark(); Spacer(Modifier.width(RiffRedesignArtist.songSubGap)) }
                RiffText(playCount.orEmpty(), style = RiffRedesignCollection.rowMetaStyle, color = metaColor, tracked = false, maxLines = 1,
                    modifier = Modifier.testTag("collection_plays:${song.id}"))
            }
        }

        RiffText(
            text = formatDuration(song.durationMs),
            style = RiffRedesignCollection.rowMetaStyle,
            color = RiffColors.white.copy(alpha = RiffRedesignCollection.rowMetaAlpha),
            tracked = false,
            modifier = Modifier.padding(start = RiffRedesignCollection.albumLenStart, end = RiffRedesignCollection.albumLenEnd),
        )

        SongRowMore(row, RiffRedesignCollection.moreSize, RiffRedesignCollection.moreIcon, RiffColors.white.copy(alpha = RiffRedesignCollection.rowMoreAlpha), Modifier.testTag("collection_row_more:$index"))
    }
}
}

@Composable
private fun CollectionEqBars(color: Color) {
    val barShape = RoundedCornerShape(RiffRedesignCollection.eqBarCorner)
    Row(
        Modifier.height(RiffRedesignCollection.eqHeight),
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignCollection.eqBarGap),
        verticalAlignment = Alignment.Bottom,
    ) {
        Box(Modifier.width(RiffRedesignCollection.eqBarWidth).height(RiffRedesignCollection.eqBar1).clip(barShape).background(color))
        Box(Modifier.width(RiffRedesignCollection.eqBarWidth).height(RiffRedesignCollection.eqBar2).clip(barShape).background(color))
        Box(Modifier.width(RiffRedesignCollection.eqBarWidth).height(RiffRedesignCollection.eqBar3).clip(barShape).background(color))
    }
}

/** "Playlist • 2026" (a chart's says "Chart • 2026") as YouTube Music writes it under a playlist's name, in Riff's own dots; null for a person's name. */
internal fun providerPlaylistLine(subtitle: String): String? =
    subtitle.split("\u2022", "\u00b7").map { it.trim() }.filter { it.isNotEmpty() }.takeIf { it.firstOrNull() == "Playlist" || it.firstOrNull() == "Chart" && it.size > 1 }?.joinToString(" \u00b7 ")

@Composable
private fun CollectionPlaylistColumns(showAdded: Boolean, compact: Boolean) {
    val headerColor = RiffColors.white.copy(alpha = RiffRedesignCollection.colsTextAlpha)
    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignCollection.playlistColsHeight)
            .padding(horizontal = RiffRedesignCollection.rowPadX)
            .testTag("collection_header"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignCollection.playlistRowGap),
    ) {
        Box(
            if (compact) Modifier.padding(start = RiffRedesignCollection.playlistColTitleStart).weight(1.4f)
            else Modifier.padding(start = RiffRedesignCollection.playlistColTitleStart).width(RiffRedesignCollection.playlistColTitleWidth),
        ) {
            ColumnTitle("TITLE", SongColumn.Title, RiffRedesignCollection.colsHeaderStyle, headerColor)
        }
        if (!compact) {
            Box(Modifier.weight(RiffRedesignShell.fullFraction)) {
                ColumnTitle("ALBUM", SongColumn.Album, RiffRedesignCollection.colsHeaderStyle, headerColor)
            }
        }
        if (showAdded) {
            Box(Modifier.width(RiffRedesignCollection.playlistColAddedWidth)) {
                RiffText("ADDED", style = RiffRedesignCollection.colsHeaderStyle, color = headerColor, tracked = false)
            }
        }
        Box(Modifier.width(RiffRedesignCollection.playlistColLenWidth), contentAlignment = Alignment.CenterEnd) {
            ColumnTitle("TIME", SongColumn.Time, RiffRedesignCollection.colsHeaderStyle, headerColor)
        }
        Spacer(Modifier.width(RiffRedesignCollection.moreSize))
    }
}

@Composable
private fun CollectionPlaylistRow(
    index: Int,
    song: SongItem,
    model: CollectionPageModel,
    playCount: String?,
    addedLabel: String,
    showAdded: Boolean,
    compact: Boolean,
    isNow: Boolean,
    showTopDivider: Boolean,
    onPlay: () -> Unit,
    dispatch: HostCommandSink,
    onOpenMenu: (Rect) -> Unit,
    mover: RowMover? = null,
) {
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    val rowShape = RoundedCornerShape(RiffRedesignCollection.rowCorner)
    val coverShape = RoundedCornerShape(RiffRedesignCollection.playlistCoverCorner)
    val cellColor = RiffColors.white.copy(alpha = RiffRedesignCollection.rowMetaAlpha)
    val rowBg = when {
        isNow -> RiffColors.white.copy(alpha = RiffRedesignCollection.rowNowBgAlpha)
        hovered -> RiffColors.white.copy(alpha = RiffRedesignCollection.rowHoverBgAlpha)
        else -> Color.Transparent
    }

    SongRowFrame(song, dispatch, onPlay, key = model.keys.getOrNull(index) ?: songSelectionKey(song), shape = rowShape, onMenu = onOpenMenu) { row ->
    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignCollection.playlistRowHeight)
            .showsMove(mover, index, accent)
            .drawBehind {
                if (showTopDivider && !hovered) {
                    drawLine(
                        color = RiffColors.white.copy(alpha = RiffRedesignCollection.rowDividerAlpha),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, 0f),
                        strokeWidth = RiffRedesignShell.hairline.toPx(),
                    )
                }
            }
            .clip(rowShape)
            .then(row.fading(rowBg))
            .hoverable(interaction)
            .then(row.touch)
            .padding(horizontal = RiffRedesignCollection.rowPadX)
            .testTag("collection_row:$index"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignCollection.playlistRowGap),
    ) {
        Box(
            Modifier
                .size(RiffRedesignCollection.playlistCoverSize)
                .clip(coverShape)
                .background(RiffPageColour.slot),
        ) {
            Box(Modifier.fillMaxSize().trackArtwork(song, requestPixels = 96))
            if (isNow) {
                PlayingBars()
            } else if (hovered) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = RiffRedesignCollection.hoverScrimAlpha)),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(RiffIcons.Play, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignCollection.hoverPlayIcon))
                }
            }
        }

        Column(if (compact) Modifier.weight(1.4f) else Modifier.width(RiffRedesignCollection.playlistColTitleWidth)) {
            RiffText(
                text = song.title,
                style = if (isNow) RiffRedesignCollection.playlistTitleNowStyle else RiffRedesignCollection.playlistTitleStyle,
                color = if (isNow) accent else RiffColors.white,
                tracked = false,
                maxLines = 1,
            )
            if (song.artist.isNotBlank() || !playCount.isNullOrBlank()) SongLine(song, dispatch, RiffRedesignCollection.playlistArtistStyle, cellColor, Modifier.testTag("collection_plays:${song.id}"), playCount)
        }

        if (!compact) {
            Box(Modifier.weight(RiffRedesignShell.fullFraction)) {
                SongAlbumLink(song, dispatch, RiffRedesignCollection.rowMetaStyle, cellColor)
            }
        }

        if (showAdded) {
            Box(Modifier.width(RiffRedesignCollection.playlistColAddedWidth)) {
                RiffText(addedLabel, style = RiffRedesignCollection.rowMetaStyle, color = cellColor, tracked = false, maxLines = 1)
            }
        }

        Box(Modifier.width(RiffRedesignCollection.playlistColLenWidth), contentAlignment = Alignment.CenterEnd) {
            if (hovered && mover != null) RowMoveHandle(mover, index, song.title, Modifier.fillMaxHeight())
            else RiffText(formatDuration(song.durationMs), style = RiffRedesignCollection.rowMetaStyle, color = cellColor, tracked = false, maxLines = 1)
        }

        SongRowMore(row, RiffRedesignCollection.moreSize, RiffRedesignCollection.moreIcon, RiffColors.white.copy(alpha = RiffRedesignCollection.rowMoreAlpha), Modifier.testTag("collection_row_more:$index"))
    }
}
}

@Composable
private fun CollectionBottomShelf(
    title: String,
    tiles: List<LibraryTile>,
    onSeeAll: (() -> Unit)?,
    onOpenTile: (LibraryTile) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(RiffRedesignCollection.shelfCardCorner)
    Column(modifier.fillMaxWidth().padding(top = RiffRedesignCollection.shelfHeadTop)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(RiffRedesignCollection.shelfHeadHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            RiffText(title, style = RiffRedesignCollection.shelfHeadingStyle, color = RiffColors.white, tracked = false)
            if (onSeeAll != null) {
                Box(
                    Modifier
                        .clickable(role = Role.Button, onClickLabel = "See all $title", onClick = onSeeAll)
                        .testTag("collection_shelf_see_all"),
                ) {
                    RiffText(
                        "See all",
                        style = RiffRedesignCollection.seeAllStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignCollection.seeAllAlpha),
                        tracked = false,
                    )
                }
            }
        }
        Spacer(Modifier.height(RiffRedesignCollection.shelfHeadBottom))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignCollection.shelfCardGap),
        ) {
            tiles.forEach { tile ->
                CardMenu(if (tile.account) ProviderHomeCard(tile.title, tile.detail, null, browseId = tile.key, kind = CatalogKind.Album) else null, com.musicglass.data.Scopes.GUEST) { Column(
                    Modifier
                        .width(RiffRedesignCollection.shelfCardSize)
                        .riffClickable(focusShape = cardShape, role = Role.Button, label = tile.title) { onOpenTile(tile) },
                ) {
                    Box(
                        Modifier
                            .size(RiffRedesignCollection.shelfCardSize)
                            .clip(cardShape)
                            .background(RiffPageColour.slot),
                    ) {
                        tile.artwork?.let { art ->
                            Box(Modifier.fillMaxSize().trackArtwork(art, requestPixels = 360))
                        }
                    }
                    Spacer(Modifier.height(RiffRedesignCollection.shelfCardTitleTop))
                    RiffText(tile.title, style = RiffRedesignCollection.cardTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                    if (tile.detail.isNotBlank()) {
                        Spacer(Modifier.height(RiffRedesignCollection.shelfCardSubTop))
                        RiffText(
                            tile.detail,
                            style = RiffRedesignCollection.cardSubStyle,
                            color = RiffColors.white.copy(alpha = RiffRedesignCollection.rowMetaAlpha),
                            tracked = false,
                            maxLines = 1,
                        )
                    }
                } }
            }
        }
    }
}

@Composable
private fun CollectionMenuDimmer(onDismiss: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = RiffRedesignCollection.menuDimmerAlpha))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .testTag("collection_menu_dimmer"),
    )
}

@Composable
private fun CollectionSortMenuPopup(
    isAlbum: Boolean,
    selected: CollectionSortOption,
    anchor: Rect?,
    onSelect: (CollectionSortOption) -> Unit,
    onDismiss: () -> Unit,
) {
    val accent = LocalAccent.current
    val density = LocalDensity.current
    val gapY = with(density) { RiffRedesignCollection.menuGapBelowAnchor.roundToPx() }
    val rightInset = with(density) { RiffRedesignCollection.sortMenuRightInset.roundToPx() }
    val provider = remember(anchor, gapY, rightInset) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val a = anchor
                val x = if (a != null) (a.right.toInt() - popupContentSize.width - rightInset).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                else ((windowSize.width - popupContentSize.width) / 2).coerceAtLeast(0)
                val y = if (a != null) (a.bottom.toInt() + gapY).coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
                else ((windowSize.height - popupContentSize.height) / 2).coerceAtLeast(0)
                return IntOffset(x, y)
            }
        }
    }
    val shape = RoundedCornerShape(RiffRedesignCollection.menuCorner)
    val options = if (isAlbum) {
        listOf(CollectionSortOption.Manual, CollectionSortOption.Title, CollectionSortOption.Artist)
    } else {
        CollectionSortOption.entries
    }
    EscapeLayer(onEscape = onDismiss)
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Column(
            Modifier
                .comesAndGoes(MENU_FROM_END)
                .width(RiffRedesignCollection.sortMenuWidth)
                .riffGlass(
                    role = RiffGlassRole.Popup,
                    shape = shape,
                    tint = RiffRedesignCollection.menuSurface.copy(alpha = RiffRedesignCollection.menuBgAlpha),
                )
                .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignCollection.menuRimAlpha), shape)
                .padding(vertical = RiffRedesignCollection.menuPadY)
                .testTag("collection_sort_menu"),
        ) {
            options.forEach { opt ->
                val label = if (isAlbum) opt.albumLabel else opt.playlistLabel
                val isSelected = opt == selected
                run {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(RiffRedesignCollection.menuRowHeight)
                            .riffClickable(role = Role.RadioButton, label = label) { onSelect(opt) }
                            .padding(horizontal = RiffRedesignCollection.menuRowPadX),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RiffText(
                            label,
                            style = RiffRedesignCollection.menuItemStyle,
                            color = RiffColors.white,
                            tracked = false,
                            maxLines = 1,
                            modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                        )
                        if (isSelected) {
                            RiffIcon(RiffIcons.Check, tint = accent, modifier = Modifier.size(RiffRedesignCollection.menuIcon))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionMoreMenuPopup(
    isAlbum: Boolean,
    canEditPlaylist: Boolean,
    canSaveAlbum: Boolean,
    albumSaved: Boolean,
    anchor: Rect?,
    onDismiss: () -> Unit,
    onStartRadio: (() -> Unit)?,
    onSendToPhone: () -> Unit,
    onSaveAlbum: () -> Unit,
    onCheck: (() -> Unit)?,
    onSaveFile: ((csv: Boolean) -> Unit)?,
    extra: List<MenuAction>,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val density = LocalDensity.current
    val gapY = with(density) { RiffRedesignCollection.menuGapBelowAnchor.roundToPx() }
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
    val shape = RoundedCornerShape(RiffRedesignCollection.menuCorner)
    EscapeLayer(onEscape = onDismiss)
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Column(
            Modifier
                .comesAndGoes(MENU_FROM_END)
                .width(RiffRedesignCollection.collectionMenuWidth)
                .riffGlass(
                    role = RiffGlassRole.Popup,
                    shape = shape,
                    tint = RiffRedesignCollection.menuSurface.copy(alpha = RiffRedesignCollection.menuBgAlpha),
                )
                .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignCollection.menuRimAlpha), shape)
                .padding(vertical = RiffRedesignCollection.menuPadY)
                .testTag("collection_more_menu"),
        ) {
            if (onStartRadio != null) CollectionMenuRow(RiffIcons.Radio, "Start radio", onClick = onStartRadio)
            CollectionMenuRow(RiffIcons.Phone, "Send to phone", onClick = onSendToPhone)
            if (isAlbum && canSaveAlbum) {
                CollectionMenuDivider()
                CollectionMenuRow(
                    RiffIcons.Library,
                    if (albumSaved) "Remove album from library" else "Save album to library",
                    onClick = onSaveAlbum,
                )
            }
            if (onCheck != null) CollectionMenuRow(RiffIcons.Search, "Check for repeats", onClick = onCheck)
            if (onSaveFile != null) {
                CollectionMenuRow(RiffIcons.Open, "Save to a file (M3U)") { onSaveFile(false) }
                CollectionMenuRow(RiffIcons.Open, "Save to a file (CSV)") { onSaveFile(true) }
            }
            if (extra.isNotEmpty()) CollectionMenuDivider()
            extra.forEach { action -> CollectionMenuRow(action.icon ?: RiffIcons.More, action.label, onClick = { onDismiss(); action.run() }) }
            if (!isAlbum && canEditPlaylist) {
                CollectionMenuDivider()
                CollectionMenuRow(RiffIcons.Edit, "Rename playlist", onClick = onRename)
                CollectionMenuRow(RiffIcons.Trash, "Delete playlist", danger = true, onClick = onDelete)
            }
        }
    }
}

@Composable
private fun CollectionMenuRow(
    icon: ImageVector,
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val textColor = if (danger) RiffRedesignColors.danger else RiffColors.white
    val iconColor = if (danger) RiffRedesignColors.danger else RiffColors.white.copy(alpha = RiffRedesignCollection.menuIconAlpha)
    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignCollection.menuRowHeight)
            .riffClickable(role = Role.Button, label = label, onClick = onClick)
            .padding(horizontal = RiffRedesignCollection.menuRowPadX),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignCollection.menuRowGap),
    ) {
        RiffIcon(icon, tint = iconColor, modifier = Modifier.size(RiffRedesignCollection.menuIcon))
        RiffText(label, style = RiffRedesignCollection.menuItemStyle, color = textColor, tracked = false, maxLines = 1)
    }
}

@Composable
private fun CollectionMenuDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = RiffRedesignCollection.menuDividerPadY)
            .height(RiffRedesignShell.hairline)
            .background(RiffColors.white.copy(alpha = RiffRedesignCollection.menuDividerAlpha)),
    )
}

@Composable
private fun DeletePlaylistDialog(title: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    RiffGlassDialog(
        "Delete \"$title\"?",
        "The playlist leaves this PC; the songs stay in your library.",
        "Delete",
        style = DialogStyle.Destructive,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

/** Android ImmersiveCollection's "Remove from playlist": only on an editable YouTube Music playlist, signed in, for a row with its entry id. */
internal fun removeFromRemotePlaylistAction(
    song: SongItem,
    model: CollectionPageModel,
    index: Int,
    snapshot: HostSnapshot?,
    ask: (AccountWriteAction.RemoveFromRemotePlaylist) -> Unit,
): List<MenuAction> {
    val playlist = model.remoteBrowseId?.takeIf { model.kind == "playlist" && model.remoteEditable } ?: return emptyList()
    val token = snapshot?.accountToken?.takeIf { snapshot.accountState is AccountState.SignedIn } ?: return emptyList()
    val entry = model.remoteEntries.getOrNull(index) ?: return emptyList()
    val videoId = song.accountVideoId() ?: return emptyList()
    return listOf(
        MenuAction("remove-remote", "Remove from playlist", RiffIcons.Close) {
            ask(AccountWriteAction.RemoveFromRemotePlaylist(playlist, entry, videoId, token))
        },
    )
}

/**
 * A row plays the whole list from that song, as the phone does (owner, 27 November 2026: a playlist song
 * played alone, with none of the playlist in the queue). Unavailable songs stay out; null for one of them.
 */
internal fun playFromRow(tracks: List<SongItem>, index: Int): Pair<List<SongItem>, Int>? {
    if (tracks.getOrNull(index)?.available != true) return null
    return tracks.filter { it.available } to tracks.take(index).count { it.available }
}

/** Feature 21: Windows asks where; the file is written away from the window's thread. */
private fun savePlaylistFile(window: java.awt.Window?, title: String, songs: List<SongItem>, csv: Boolean, dispatch: HostCommandSink) {
    java.awt.EventQueue.invokeLater {
        val target = chooseDesktopSaveFile(window, "Save the playlist", playlistFileName(title, if (csv) ".csv" else ".m3u8")) ?: return@invokeLater
        dispatch(DesktopCommand.SavePlaylistFile(target, title, songs, csv))
    }
}

/** T6.4: the anonymous YouTube id a row's play count is filed under; null for a local file. */
internal fun collectionPlayCountKey(song: SongItem): String? =
    song.accountVideoId() ?: song.id.removePrefix("youtube:").takeIf { it.matches(PLAYABLE_ID) }

/** T6.4: the formatted public play count for a row, if the enricher (or a caller's map) has resolved it. */
internal fun collectionPlayCountLabel(counts: Map<String, String>, song: SongItem): String? =
    collectionPlayCountKey(song)?.let { counts[it] }?.takeIf(String::isNotBlank)

/** Problem 6: a row asks for its play count when it comes on screen; every song of a long playlist used to be asked for at once. */
@Composable
private fun rowPlayCount(counts: Map<String, String>, song: SongItem): String? {
    val lookup = LocalPlayCounts.current
    LaunchedEffect(lookup, song.id) { lookup?.want(song.playCountCard()) }
    return collectionPlayCountLabel(counts, song)
}

/** The card `PlayCountEnricher` reads for a row: only the anonymous YouTube identity and its album. */
private fun SongItem.playCountCard(): ProviderHomeCard = ProviderHomeCard(
    title = title,
    subtitle = artist,
    artworkUrl = artworkUrl,
    videoId = collectionPlayCountKey(this),
    kind = CatalogKind.Song,
    albumId = albumId,
    album = album,
    durationMs = durationMs,
)
