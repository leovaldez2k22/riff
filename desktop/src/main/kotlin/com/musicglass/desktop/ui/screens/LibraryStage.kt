package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.musicglass.data.DownloadState
import com.musicglass.data.PageState
import com.musicglass.data.Scopes
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

internal data class LibraryScreenState(
    val catalog: DesktopCatalog,
    val downloads: List<DesktopDownloadItem>,
    val pendingRemoval: Pair<String, String>?,
    val pages: LibraryPageSource?,
    val collections: CollectionPageSource? = null,
    val account: AccountLibraryView = AccountLibraryView(),
    val accountAvailable: Boolean = account.owner != null,
    val accountState: AccountState = AccountState.SignedOut,
    val accountName: String? = null,
    val avatarKey: String? = null,
    val playingTrackId: String = "",
    val playingFromTitle: String = "",
    val downloadedBytes: Long = 0L,
    val primaryFolderName: String? = null,
    val encoreWeekMs: Long = 0L,
    val pinnedKeys: Set<String> = emptySet(),
    val podcasts: List<ProviderHomeCard> = emptyList(),
    val initialViewList: Boolean = false,
    val smart: List<SmartPlaylist> = emptyList(),
)

/**
 * Redesign v2 locked Library kinds (`LOCKED.md` "Library", `05-library.html`). Owner, 11 December 2026: the Library
 * shows only albums, artists and playlists; songs and podcasts left it. Liked songs keeps its own pill (owner, later
 * the same day) but stays out of All.
 */
internal val libraryChips = listOf("All", "Albums", "Artists", "Playlists", "Liked songs")
internal const val LIKED_SONGS_VIEW = "Liked songs"
internal const val ON_THIS_PC = "On this PC"

/**
 * T6.6 / T4.2: the local library's three ways to look at this PC's songs (used on On this PC / LibraryTable).
 */
internal enum class LibraryViewMode(val label: String) { List("List"), Table("Table"), Drift("Drift") }

/**
 * Redesign v2 Library page (`LOCKED.md` "Library", `05-library.html`):
 * - Dark glow ground; "Library" title, conditional wide pill (Shuffle all / + New playlist with G8 pop-out),
 *   Field / List switch, History button, and account picture.
 * - Shortcuts row: Downloads, On this PC, Encore (this week's listening time when available).
 * - Kind pills with real counts: All, Albums, Artists, Playlists, Liked songs, Songs, Podcasts.
 * - Default Drift field widened for desktop, showing every kind in its own shape + badges on All.
 * - List view with search, A to Z / Recent sort, count, auto collection cards, 2-column rows, and A–Z rail.
 */
@Composable
internal fun LibraryStage(
    state: LibraryScreenState,
    dispatch: HostCommandSink,
    onPlayTrack: (SongItem) -> Unit,
    onOpenAlbum: (String) -> Unit = {},
    onOpenArtist: (String) -> Unit = {},
    onOpenPlaylist: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    initialTab: String = "All",
    initialListMode: Boolean = state.initialViewList,
) {
    LaunchedEffect(state.accountAvailable) { if (state.accountAvailable) dispatch(DesktopCommand.LoadAccountLibrary) }
    ProvidePageGround(PageGroundSpec.DarkGlow)

    val catalog = state.catalog
    val downloadRows = remember(state.downloads, state.pendingRemoval) {
        state.downloads.filter { (it.job.scope to it.job.trackId) != state.pendingRemoval }
    }
    val completedDownloads = remember(downloadRows) {
        downloadRows.filter { it.job.state == DownloadState.Complete }
    }
    // 25 December 2026: the tab, the view and the order come back after a restart.
    var selectedCategory by if (initialTab in libraryChips && initialTab != "All") rememberSaveable(initialTab) { mutableStateOf(initialTab) }
        else rememberChoice("library-tab", "All") { it in libraryChips }
    val view = rememberChoice("library-view", if (initialListMode) "list" else "field") { it == "list" || it == "field" }
    var listMode by remember(view) { object : MutableState<Boolean> {
        override var value: Boolean get() = view.value == "list"; set(on) { view.value = if (on) "list" else "field" }
        override fun component1() = value
        override fun component2(): (Boolean) -> Unit = { value = it }
    } }
    // Problem 41: the drifting covers can be searched and sorted too; each view keeps its own order.
    var query by rememberSaveable(selectedCategory) { mutableStateOf("") }
    val order = rememberChoice(if (listMode) "library-order-list" else "library-order-field", if (listMode) "name" else "recent") { it == "name" || it == "recent" }
    val sortByName = order.value == "name"
    var makingSmart by remember { mutableStateOf(false) }
    var newPlaylistMenuOpen by remember { mutableStateOf(false) }
    var newPlaylistAnchor by remember { mutableStateOf<Rect?>(null) }
    var creatingPlaylist by remember { mutableStateOf(false) }

    val owner = state.account.owner ?: Scopes.GUEST
    // 24 December 2026 (problem 42): without an account a heart keeps the song on this PC, and Liked songs shows those.
    val likedSongs = remember(state.account, catalog, state.accountAvailable) {
        if (state.accountAvailable) deduplicatedLikedSongs(state.account)
        else catalog.playlists.firstOrNull { it.id == com.musicglass.data.PlaylistRepository.SAVED_PLAYLIST }?.tracks.orEmpty().asReversed()
    }
    val accountSongs = remember(state.account) { deduplicatedLikedSongs(state.account, AccountLibraryKind.Songs) }
    val localPlaylists = remember(catalog) { libraryPlaylistTiles(playlistTiles(catalog)) }
    val accountPlaylists = remember(state.account) {
        libraryPlaylistTiles(accountLibraryTiles(state.account, AccountLibraryKind.Playlists))
    }
    val smartTiles = remember(state.smart) { state.smart.map { LibraryTile(it.rule.id, it.rule.name, "Smart playlist \u00b7 ${counted(it.songs.size, "song")}", it.songs.firstOrNull(), tracks = it.songs) } }
    val playlists = remember(localPlaylists, accountPlaylists, state.accountAvailable, smartTiles) {
        // 24 December 2026 (problem 37): Riff's own playlists show beside the account's again, marked, so a new or imported one
        // does not seem to vanish. A copy bound to an account playlist is that playlist, not a second one.
        val onPc = localPlaylists.filter { it.tracks.isNotEmpty() || it.key != com.musicglass.data.PlaylistRepository.SAVED_PLAYLIST }
        if (state.accountAvailable) accountPlaylists + onPc.map { it.copy(detail = listOf(ON_THIS_PC, it.detail).filter(String::isNotBlank).joinToString(" \u00b7 ")) }
        else mergedLibraryTiles(accountPlaylists, localPlaylists.filterNot { it.key == com.musicglass.data.PlaylistRepository.SAVED_PLAYLIST })
    }.let { own -> remember(own, smartTiles) { own + smartTiles } }
    // Owner, 11 December 2026: with an account, Library's albums, artists and songs are the account's, as on the
    // phone; the files of this PC's folders stay behind the On this PC shortcut instead of filling the field. Songs are
    // the account's saved library songs, as on the phone, not Liked songs (which has its own chip).
    val accountShown = state.accountAvailable
    val albums = remember(catalog, state.account, accountShown) {
        val account = accountLibraryTiles(state.account, AccountLibraryKind.Albums)
        if (accountShown) account else mergedLibraryTiles(account, albumTiles(catalog))
    }
    val artists = remember(catalog, state.account, accountShown) {
        val account = accountLibraryTiles(state.account, AccountLibraryKind.Artists, round = true)
        if (accountShown) account else mergedLibraryTiles(account, artistTiles(catalog))
    }
    val podcasts = state.podcasts
    val localSongs = catalog.all
    val ownServer = rememberJellyfinName()
    val songs = if (accountShown) accountSongs else localSongs

    val fieldAlbums = remember(albums, state.playingFromTitle, state.pinnedKeys) {
        albums.map { tile ->
            LibraryFieldItem(
                key = "alb:${tile.key}",
                title = tile.title,
                subtitle = tile.detail.ifBlank { "Album" },
                kind = LibraryFieldKind.Album,
                artwork = tile.artwork,
                pinned = tile.key in state.pinnedKeys || tile.title in state.pinnedKeys,
                playing = state.playingFromTitle.isNotBlank() && state.playingFromTitle.equals(tile.title, ignoreCase = true),
                tracks = tile.tracks,
                browseId = if (tile.account) tile.key else null,
                localId = if (!tile.account) tile.key else null,
                accountScope = if (tile.account) owner else null,
            )
        }
    }
    val fieldArtists = remember(artists, state.pinnedKeys) {
        artists.map { tile ->
            LibraryFieldItem(
                key = "art:${tile.key}",
                title = tile.title,
                subtitle = tile.detail.ifBlank { "Artist" },
                kind = LibraryFieldKind.Artist,
                artwork = tile.artwork,
                pinned = tile.key in state.pinnedKeys || tile.title in state.pinnedKeys,
                tracks = tile.tracks,
                browseId = if (tile.account) tile.key else null,
                localId = if (!tile.account) tile.key else null,
                accountScope = if (tile.account) owner else null,
            )
        }
    }
    val fieldPlaylists = remember(playlists, state.playingFromTitle, state.pinnedKeys) {
        playlists.map { tile ->
            LibraryFieldItem(
                key = "pl:${tile.key}",
                title = tile.title,
                subtitle = tile.detail.ifBlank { "Playlist" },
                kind = LibraryFieldKind.Playlist,
                artwork = tile.artwork,
                pinned = tile.key in state.pinnedKeys || tile.title in state.pinnedKeys,
                playing = state.playingFromTitle.isNotBlank() && state.playingFromTitle.equals(tile.title, ignoreCase = true),
                tracks = tile.tracks,
                browseId = if (tile.account) tile.key else null,
                localId = if (!tile.account) tile.key else null,
                accountScope = if (tile.account) owner else null,
            )
        }
    }
    val fieldPodcasts = remember(podcasts, owner) {
        podcasts.mapIndexed { idx, card ->
            LibraryFieldItem(
                key = "pod:${card.browseId ?: card.videoId ?: idx}",
                title = card.title,
                subtitle = card.subtitle.ifBlank { "Podcast" },
                kind = LibraryFieldKind.Podcast,
                artwork = card.song(owner),
                browseId = card.browseId,
                accountScope = owner,
            )
        }
    }
    val fieldSongs = remember(songs, state.playingTrackId) {
        songs.mapIndexed { idx, song ->
            LibraryFieldItem(
                key = "song:${songSelectionKey(song)}:$idx",
                title = song.title,
                subtitle = listOfNotNull(song.artist.takeIf { it.isNotBlank() }, song.album.takeIf { it.isNotBlank() }).joinToString(" \u00b7 "),
                kind = LibraryFieldKind.Song,
                artwork = song,
                playing = state.playingTrackId.isNotBlank() && song.id == state.playingTrackId,
                tracks = listOf(song),
                song = song,
            )
        }
    }
    val fieldLiked = remember(likedSongs, state.playingTrackId) {
        likedSongs.mapIndexed { idx, song ->
            LibraryFieldItem(
                key = "liked:${songSelectionKey(song)}:$idx",
                title = song.title,
                subtitle = song.artist,
                kind = LibraryFieldKind.Song,
                artwork = song,
                playing = state.playingTrackId.isNotBlank() && song.id == state.playingTrackId,
                tracks = listOf(song),
                song = song,
            )
        }
    }

    // Owner, 11 December 2026: signed in, All is YouTube Music's library main page as it is, in its order; the
    // Artists pill keeps the artists of the library's songs. Its Liked music card opens Liked songs.

    val likedAutoItem = remember(likedSongs.size) {
        if (likedSongs.isEmpty()) null
        else LibraryFieldItem(
            key = "auto:liked",
            title = "Liked songs",
            subtitle = "Auto playlist \u00b7 ${counted(likedSongs.size, "song")}",
            kind = LibraryFieldKind.LikedAuto,
            tracks = likedSongs,
        )
    }
    val downloadedAutoItem = remember(downloadRows.size, completedDownloads.size) {
        val count = if (completedDownloads.isNotEmpty()) completedDownloads.size else downloadRows.size
        if (count == 0) null
        else LibraryFieldItem(
            key = "auto:downloaded",
            title = "Downloaded",
            subtitle = "Auto playlist \u00b7 ${counted(count, "song")}",
            kind = LibraryFieldKind.DownloadedAuto,
            tracks = (completedDownloads.ifEmpty { downloadRows }).map { it.song },
        )
    }
    val landingItems = remember(state.account, owner, likedAutoItem, state.pinnedKeys) {
        libraryLandingItems(state.account, owner, likedAutoItem, state.pinnedKeys)
    }
    val allMixed = remember(fieldAlbums, fieldArtists, fieldPlaylists, landingItems, state.accountAvailable) {
        if (state.accountAvailable && landingItems.isNotEmpty()) landingItems
        else interleaveLibraryField(fieldAlbums, emptyList(), fieldArtists, fieldPlaylists, emptyList())
    }

    val currentItems = remember(
        selectedCategory, allMixed, fieldAlbums, fieldArtists, fieldPlaylists, fieldLiked, fieldSongs, fieldPodcasts,
    ) {
        when (selectedCategory) {
            "Albums" -> fieldAlbums
            "Artists" -> fieldArtists
            "Playlists" -> fieldPlaylists
            "Liked songs" -> fieldLiked
            "Songs" -> fieldSongs
            "Podcasts" -> fieldPodcasts
            else -> allMixed
        }
    }

    val shownItems = remember(currentItems, query, sortByName) { sortedLibrary(currentItems, query, sortByName) }

    fun openFieldItem(item: LibraryFieldItem) {
        when (item.kind) {
            LibraryFieldKind.LikedAuto -> selectedCategory = "Liked songs"
            LibraryFieldKind.DownloadedAuto -> dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads))
            LibraryFieldKind.Song -> item.song?.let(onPlayTrack)
            LibraryFieldKind.Album -> {
                if (item.browseId != null) dispatch(DesktopCommand.BrowseProvider(item.browseId, accountScope = item.accountScope ?: owner))
                else item.localId?.let(onOpenAlbum)
            }
            LibraryFieldKind.Artist -> {
                if (item.browseId != null) dispatch(DesktopCommand.BrowseProvider(item.browseId, accountScope = item.accountScope ?: owner))
                else item.localId?.let(onOpenArtist)
            }
            LibraryFieldKind.Playlist -> {
                if (item.browseId != null) dispatch(DesktopCommand.BrowseProvider(item.browseId, accountScope = item.accountScope ?: owner))
                else item.localId?.let(onOpenPlaylist)
            }
            LibraryFieldKind.Podcast -> {
                if (item.browseId != null) dispatch(DesktopCommand.OpenPodcastShow(item.browseId))
                else dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Podcasts))
            }
        }
    }

    fun playFieldItem(item: LibraryFieldItem) {
        when {
            item.song != null -> onPlayTrack(item.song)
            item.tracks.isNotEmpty() -> dispatch(DesktopCommand.PlayCollection(item.tracks, 0))
            item.browseId != null && item.kind != LibraryFieldKind.Podcast -> dispatch(DesktopCommand.PlayOnline(item.browseId, item.title, accountScope = item.accountScope))
            else -> openFieldItem(item)
        }
    }

    fun shuffleCurrentKind() {
        val pool = when (selectedCategory) {
            "Liked songs" -> likedSongs
            "Songs" -> songs
            else -> (songs + likedSongs + playlists.flatMap { it.tracks } + albums.flatMap { it.tracks }).distinctBy { it.scope to it.id }
        }
        if (pool.isNotEmpty()) {
            dispatch(DesktopCommand.PlayCollection(pool.fairlyShuffled(), 0))
        }
    }

    val downloadCount = if (completedDownloads.isNotEmpty()) completedDownloads.size else downloadRows.size
    val resolvedDownloadedBytes = remember(state.downloadedBytes, downloadRows) {
        if (state.downloadedBytes > 0L) state.downloadedBytes
        else downloadRows.sumOf { it.job.bytes.coerceAtLeast(it.job.total.coerceAtLeast(0L)) }
    }
    val downloadsDetail = remember(downloadCount, resolvedDownloadedBytes) {
        val countPart = counted(downloadCount, "song")
        if (resolvedDownloadedBytes > 0L) "$countPart \u00b7 ${formatCompactBytes(resolvedDownloadedBytes)}"
        else countPart
    }
    val thisPcDetail = remember(localSongs.size, state.primaryFolderName) {
        val folder = state.primaryFolderName?.takeIf { it.isNotBlank() }
        if (folder != null && localSongs.isNotEmpty()) "${formatIntComma(localSongs.size)} files in $folder"
        else counted(localSongs.size, "song")
    }
    val encoreDetail = remember(state.encoreWeekMs) {
        if (state.encoreWeekMs > 0L) "${formatHoursMinutes(state.encoreWeekMs)} this week"
        else "What you came back to"
    }

    val kindOptions = remember(albums.size, artists.size, playlists.size, likedSongs.size, songs.size, podcasts.size) {
        listOf(
            KindPillOption("All", "All"),
            KindPillOption("Albums", "Albums", albums.size.takeIf { it > 0 }),
            KindPillOption("Artists", "Artists", artists.size.takeIf { it > 0 }),
            KindPillOption("Playlists", "Playlists", playlists.size.takeIf { it > 0 }),
            KindPillOption("Liked songs", "Liked songs", likedSongs.size.takeIf { it > 0 }),
        )
    }

    val searchAction = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search)) }
    // 24 December 2026 (problem 36): a library that is loading, or could not load, is not an empty one.
    val accountPage = if (!state.accountAvailable) null else state.account.pages[when (selectedCategory) {
        "Albums" -> AccountLibraryKind.Albums
        "Artists" -> AccountLibraryKind.Artists
        "Playlists" -> AccountLibraryKind.Playlists
        LIKED_SONGS_VIEW -> AccountLibraryKind.Favorites
        "Songs" -> AccountLibraryKind.Songs
        else -> AccountLibraryKind.Landing
    }]
    val emptyBody: @Composable (Modifier) -> Unit = { body ->
        when {
            accountPage is PageState.Failed -> RiffFailedPage(accountPage, "your library", { dispatch(DesktopCommand.RefreshAccountLibrary) },
                { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads)) }, { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account)) }, body.testTag("library_failed"))
            state.accountAvailable && (accountPage == null || accountPage == PageState.Loading) ->
                RiffText("Loading your library\u2026", color = RiffColors.muted, modifier = body.testTag("library_loading"))
            else -> LibraryEmptyCard(libraryEmptyFor(selectedCategory, searchAction, dispatch, state.accountAvailable), body)
        }
    }
    val headerContent: @Composable () -> Unit = {
        LibraryRedesignHeader(
            selectedCategory = selectedCategory,
            listMode = listMode,
            account = state.accountState,
            accountName = state.accountName,
            avatarKey = state.avatarKey,
            downloadsDetail = downloadsDetail,
            thisPcDetail = thisPcDetail,
            encoreDetail = encoreDetail,
            kindOptions = kindOptions,
            onShuffleAll = ::shuffleCurrentKind,
            onNewPlaylistClick = { newPlaylistMenuOpen = true },
            onNewPlaylistAnchor = { newPlaylistAnchor = it },
            onSelectField = { listMode = false },
            onSelectList = { listMode = true },
            onHistory = { dispatch(DesktopCommand.OpenHistory()) },
            onAccount = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings)) },
            onDownloads = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads)) },
            onThisPc = { dispatch(DesktopCommand.OpenThisPc) },
            onEncore = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Encore)) },
            onSelectKind = { selectedCategory = it },
            tools = if (listMode) null else { { LibraryFindRow(query, { query = it }, libraryFindHint(selectedCategory), sortByName, { order.value = if (sortByName) "recent" else "name" }, RiffRedesignLibrary.fieldFindWidth) } },
        )
    }

    Box(modifier.fillMaxSize().testTag("library_stage")) {
        if (!listMode) {
            if (currentItems.isEmpty()) {
                Column(Modifier.fillMaxSize()) {
                    headerContent()
                    Spacer(Modifier.height(RiffRedesignLibrary.toolsTop))
                    emptyBody(Modifier.weight(RiffRedesignShell.fullFraction))
                }
            } else if (shownItems.isEmpty()) {
                Column(Modifier.fillMaxSize()) {
                    headerContent()
                    Spacer(Modifier.height(RiffRedesignLibrary.toolsTop))
                    RiffText("Nothing matches \"${query.trim()}\"", style = RiffRedesignShell.rowTitleStyle, color = RiffColors.muted, tracked = false, modifier = Modifier.testTag("library_no_match"))
                }
            } else {
                val showAutoInField = selectedCategory == "All" || selectedCategory == "Playlists"
                LibraryDriftField(
                    items = shownItems,
                    showBadges = selectedCategory == "All",
                    // Owner, 11 December 2026: Liked songs has its own pill and stays out of All.
                    likedTile = if (selectedCategory == "Playlists" && query.isBlank()) likedAutoItem else null,
                    downloadedTile = if (showAutoInField && query.isBlank() && !state.accountAvailable) downloadedAutoItem else null,
                    onOpen = ::openFieldItem,
                    onPlay = ::playFieldItem,
                    modifier = Modifier.fillMaxSize(),
                )
                // 05-library.html .fieldfade: 300px top fade bleeding full-window width behind the header.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(RiffRedesignLibrary.fieldTopFadeHeight)
                        .drawWithCache {
                            val bleedLeft = RiffRedesignShell.contentLeft.toPx()
                            val bleedRight = RiffRedesignShell.edge.toPx()
                            val fadeBrush = Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = RiffRedesignLibrary.fieldTopFadeAlpha),
                                RiffRedesignLibrary.fieldTopFadeStop to Color.Black.copy(alpha = RiffRedesignLibrary.fieldTopFadeAlpha),
                                1f to Color.Transparent,
                            )
                            val topLeft = Offset(-bleedLeft, 0f)
                            val drawSize = Size(size.width + bleedLeft + bleedRight, size.height)
                            onDrawBehind { drawRect(brush = fadeBrush, topLeft = topLeft, size = drawSize) }
                        },
                )
                headerContent()
            }
        } else {
            LibraryListView(
                selectedCategory = selectedCategory,
                // The cards above the list are these two already; Liked songs stood there and again in the list, without a picture.
                displayed = remember(shownItems, query) {
                    if (query.isBlank()) shownItems.filterNot { it.kind == LibraryFieldKind.LikedAuto || it.kind == LibraryFieldKind.DownloadedAuto } else shownItems
                },
                query = query,
                onQuery = { query = it },
                sortByName = sortByName,
                onSort = { order.value = if (sortByName) "recent" else "name" },
                likedSongs = likedSongs,
                downloadedTracks = (completedDownloads.ifEmpty { downloadRows }).map { it.song },
                localPlaylistsCount = localPlaylists.size,
                localSongs = localSongs,
                headerContent = headerContent,
                empty = emptyBody,
                onOpen = ::openFieldItem,
                onPlay = ::playFieldItem,
                onQueue = { item ->
                    val tracks = item.tracks.ifEmpty { listOfNotNull(item.song) }
                    if (tracks.isNotEmpty()) dispatch(DesktopCommand.AddTracksToQueue(tracks))
                    else item.browseId?.let { dispatch(DesktopCommand.PlayOnline(it, item.title, CollectionUse.Next, item.accountScope)) }
                },
                onOpenLiked = { selectedCategory = "Liked songs" },
                onPlayLiked = { if (likedSongs.isNotEmpty()) dispatch(DesktopCommand.PlayCollection(likedSongs, 0)) },
                onOpenDownloads = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads)) },
                onPlayDownloads = {
                    val tracks = (completedDownloads.ifEmpty { downloadRows }).map { it.song }
                    if (tracks.isNotEmpty()) dispatch(DesktopCommand.PlayCollection(tracks, 0))
                },
                onOpenThisPc = { dispatch(DesktopCommand.OpenThisPc) },
                onPlayThisPc = { if (localSongs.isNotEmpty()) dispatch(DesktopCommand.PlayCollection(localSongs, 0)) },
                ownServer = ownServer,
                onOpenJellyfin = { dispatch(DesktopCommand.OpenJellyfin()) },
            )
        }

        // G8 pop-out menu on Playlists' "+ New playlist" button (mounted only when open).
        if (newPlaylistMenuOpen) {
            PopOutMenu(
                expanded = true,
                onDismissRequest = { newPlaylistMenuOpen = false },
                anchor = newPlaylistAnchor,
                paneTitle = "New playlist options",
                entries = listOf(
                    PopOutMenuEntry.Action(
                        label = "New playlist",
                        icon = RiffIcons.Add,
                        onClick = { creatingPlaylist = true },
                    ),
                    PopOutMenuEntry.Action(
                        label = "New smart playlist",
                        icon = RiffIcons.EncoreBars,
                        onClick = { makingSmart = true },
                    ),
                    PopOutMenuEntry.Action(
                        label = "Import a playlist",
                        icon = RiffIcons.Open,
                        onClick = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.ImportPlaylist)) },
                    ),
                    PopOutMenuEntry.Action(
                        label = "Blend with a friend",
                        icon = RiffIcons.Encore,
                        onClick = { dispatch(DesktopCommand.Blend(BlendAction.Open)) },
                    ),
                ),
            )
        }

        if (makingSmart) SmartPlaylistDialog(null, { makingSmart = false }) { rule ->
            makingSmart = false; dispatch(DesktopCommand.SaveSmartPlaylist(rule)); dispatch(DesktopCommand.OpenPlaylistDetail(rule.id))
        }
        if (creatingPlaylist) {
            // With an account, new playlists are made there (owner, 24 December 2026).
            val createOn = collectHostSlice<AccountToken?>(null) { s -> s.accountToken?.takeIf { s.accountState is AccountState.SignedIn } }
            NameDialog(
                title = if (createOn != null) "New playlist on YouTube Music" else "New playlist on this PC",
                initial = "",
                onDismiss = { creatingPlaylist = false },
                onSave = { name ->
                    dispatch(createOn?.let { DesktopCommand.AccountWrite(AccountWriteAction.CreateRemotePlaylist(name, it)) } ?: DesktopCommand.CreatePlaylist(name))
                    creatingPlaylist = false
                },
            )
        }
    }
}

@Composable
private fun LibraryRedesignHeader(
    selectedCategory: String,
    listMode: Boolean,
    account: AccountState,
    accountName: String?,
    avatarKey: String?,
    downloadsDetail: String,
    thisPcDetail: String,
    encoreDetail: String,
    kindOptions: List<KindPillOption>,
    onShuffleAll: () -> Unit,
    onNewPlaylistClick: () -> Unit,
    onNewPlaylistAnchor: (Rect) -> Unit,
    onSelectField: () -> Unit,
    onSelectList: () -> Unit,
    onHistory: () -> Unit,
    onAccount: () -> Unit,
    onDownloads: () -> Unit,
    onThisPc: () -> Unit,
    onEncore: () -> Unit,
    onSelectKind: (String) -> Unit,
    tools: (@Composable () -> Unit)? = null,
) {
    val newPlaylistAt = rememberPlacedBounds()
    val accent = LocalAccent.current
    val wideShape = RoundedCornerShape(RiffRedesignLibrary.headWideCorner)
    val showNewPlaylist = selectedCategory == "Playlists"
    val showShuffleAll = selectedCategory in setOf("All", "Artists", "Liked songs", "Songs")

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = RiffRedesignShell.topRowMarginTop)
                .height(RiffRedesignShell.topRowHeight)
                .testTag("library_header_row"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RiffText(
                text = "Library",
                style = RiffRedesignShell.pageTitleStyle,
                color = RiffColors.white,
                tracked = false,
                isPageTitle = true,
                modifier = Modifier.weight(RiffRedesignShell.fullFraction).pageTitleFocus(),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.headButtonGap),
            ) {
                if (showNewPlaylist) {
                    Row(
                        Modifier
                            .height(RiffRedesignLibrary.headButtonSize)
                            .clip(wideShape)
                            .background(RiffPageColour.button)
                            .border(
                                RiffRedesignShell.hairline,
                                RiffColors.white.copy(alpha = RiffRedesignLibrary.headRimAlpha),
                                wideShape,
                            )
                            .placedBounds(newPlaylistAt)
                            .riffClickable(
                                focusShape = wideShape,
                                role = Role.Button,
                                label = "New playlist",
                                onClick = { onNewPlaylistAnchor(newPlaylistAt.inWindow()); onNewPlaylistClick() },
                            )
                            .padding(
                                start = RiffRedesignLibrary.headWideStartPad,
                                end = RiffRedesignLibrary.headWideEndPad,
                            )
                            .testTag("library_new_playlist"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.headWideGap),
                    ) {
                        RiffIcon(RiffIcons.Add, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignLibrary.headIconSize))
                        RiffText("New playlist", style = RiffRedesignShell.pillLabelStyle, color = RiffColors.white, tracked = false)
                    }
                } else if (showShuffleAll) {
                    Row(
                        Modifier
                            .height(RiffRedesignLibrary.headButtonSize)
                            .clip(wideShape)
                            .background(RiffPageColour.button)
                            .border(
                                RiffRedesignShell.hairline,
                                RiffColors.white.copy(alpha = RiffRedesignLibrary.headRimAlpha),
                                wideShape,
                            )
                            .riffClickable(
                                focusShape = wideShape,
                                role = Role.Button,
                                label = "Shuffle all",
                                onClick = onShuffleAll,
                            )
                            .padding(
                                start = RiffRedesignLibrary.headWideStartPad,
                                end = RiffRedesignLibrary.headWideEndPad,
                            )
                            .testTag("library_shuffle_all"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.headWideGap),
                    ) {
                        RiffIcon(RiffIcons.Shuffle, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignLibrary.headIconSize))
                        RiffText("Shuffle all", style = RiffRedesignShell.pillLabelStyle, color = RiffColors.white, tracked = false)
                    }
                }
                LibraryHeadIconButton(
                    icon = RiffIcons.DriftField,
                    label = "Field",
                    active = !listMode,
                    tag = "library_view_field",
                    onClick = onSelectField,
                )
                LibraryHeadIconButton(
                    icon = RiffIcons.LibraryList,
                    label = "List",
                    active = listMode,
                    tag = "library_view_list",
                    onClick = onSelectList,
                )
                LibraryHeadIconButton(
                    icon = RiffIcons.History,
                    label = "History",
                    active = false,
                    tag = "library_history_button",
                    onClick = onHistory,
                )
            }
            Spacer(Modifier.width(RiffRedesignLibrary.headAvatarGap))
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
                    accountColor = accent,
                    avatarKey = avatarKey,
                    onClick = onAccount,
                    size = RiffRedesignShell.avatarSize,
                )
            }
        }

        // Shortcuts row (05-library.html .bar2)
        Spacer(Modifier.height(RiffRedesignLibrary.shortcutsTop))
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .testTag("library_shortcuts_row"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.shortcutsGap),
        ) {
            LibraryShortcutTile(
                title = "Downloads",
                detail = downloadsDetail,
                icon = RiffIcons.Download,
                iconBg = accent.copy(alpha = RiffRedesignLibrary.shortcutPinkBgAlpha),
                iconTint = accent,
                onClick = onDownloads,
            )
            LibraryShortcutTile(
                title = "On this PC",
                detail = thisPcDetail,
                icon = RiffIcons.Computer,
                iconBg = RiffRedesignLibrary.shortcutBlueBg,
                iconTint = RiffRedesignLibrary.shortcutBlueIcon,
                onClick = onThisPc,
            )
            LibraryShortcutTile(
                title = "Encore",
                detail = encoreDetail,
                icon = RiffIcons.EncoreBars,
                iconBg = RiffRedesignLibrary.shortcutAmberBg,
                iconTint = RiffRedesignLibrary.shortcutAmberIcon,
                onClick = onEncore,
            )
        }

        // Kind pills row (05-library.html .pills)
        Spacer(Modifier.height(RiffRedesignLibrary.pillsTop))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.toolsGap)) {
        Box(
            Modifier
                .weight(RiffRedesignShell.fullFraction)
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) false else {
                        val idx = libraryChips.indexOf(selectedCategory).coerceAtLeast(0)
                        when (event.key) {
                            Key.DirectionRight -> { onSelectKind(libraryChips[(idx + 1) % libraryChips.size]); true }
                            Key.DirectionLeft -> { onSelectKind(libraryChips[(idx - 1 + libraryChips.size) % libraryChips.size]); true }
                            else -> false
                        }
                    }
                }
                .horizontalScroll(rememberScrollState()),
        ) {
            KindPills(
                options = kindOptions,
                selectedId = selectedCategory,
                onSelect = onSelectKind,
            )
        }
        tools?.invoke()
        }
    }
}

@Composable
private fun LibraryHeadIconButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(RiffRedesignLibrary.headButtonSize)
            .clip(CircleShape)
            .background(
                if (active) RiffColors.white.copy(alpha = RiffRedesignLibrary.headActiveBgAlpha)
                else RiffPageColour.button,
            )
            .border(
                RiffRedesignShell.hairline,
                RiffColors.white.copy(alpha = RiffRedesignLibrary.headRimAlpha),
                CircleShape,
            )
            .riffClickable(focusShape = CircleShape, role = Role.Button, label = label, onClick = onClick)
            .semantics {
                contentDescription = label
                selected = active
            }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignLibrary.headIconSize))
    }
}

@Composable
private fun LibraryShortcutTile(
    title: String,
    detail: String,
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    onClick: () -> Unit,
) {
    val tileShape = RoundedCornerShape(RiffRedesignLibrary.shortcutCorner)
    val iconShape = RoundedCornerShape(RiffRedesignLibrary.shortcutIconCorner)
    Row(
        Modifier
            .width(RiffRedesignLibrary.shortcutWidth)
            .height(RiffRedesignLibrary.shortcutHeight)
            .clip(tileShape)
            .background(RiffRedesignLibrary.shortcutBg)
            .border(
                RiffRedesignShell.hairline,
                RiffColors.white.copy(alpha = RiffRedesignLibrary.shortcutRimAlpha),
                tileShape,
            )
            .riffClickable(focusShape = tileShape, role = Role.Button, label = title, onClick = onClick)
            .padding(horizontal = RiffRedesignLibrary.shortcutPadX)
            .testTag("library_shortcut:$title"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.shortcutGap),
    ) {
        Box(
            Modifier
                .size(RiffRedesignLibrary.shortcutIconBox)
                .clip(iconShape)
                .background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(icon, tint = iconTint, modifier = Modifier.size(RiffRedesignLibrary.shortcutIconSize))
        }
        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
            RiffText(
                text = title,
                style = RiffRedesignLibrary.shortcutTitleStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
            )
            RiffText(
                text = detail,
                style = RiffRedesignLibrary.shortcutSubStyle,
                color = RiffColors.muted,
                tracked = false,
                maxLines = 1,
            )
        }
    }
}

/** Pinned things first when sorted by name; the account's own order otherwise. */
internal fun sortedLibrary(items: List<LibraryFieldItem>, query: String, byName: Boolean): List<LibraryFieldItem> {
    val q = query.trim()
    // 24 December 2026 (problem 39): "A to Z" kept YouTube's order while nothing was typed.
    val matched = if (q.isEmpty()) items else items.filter { it.title.contains(q, ignoreCase = true) || it.subtitle.contains(q, ignoreCase = true) }
    if (!byName) return matched
    val names = matched.associate { it.key to com.musicglass.data.foldSearchText(it.title).lowercase(Locale.US) }
    return matched.sortedWith(compareByDescending<LibraryFieldItem> { it.pinned }.thenBy { names[it.key].orEmpty() })
}
internal fun libraryFindHint(category: String): String = when (category) {
    "All" -> "Search your library"
    "Albums" -> "Search your albums"
    "Artists" -> "Search your artists"
    "Playlists" -> "Search your playlists"
    "Liked songs" -> "Search liked songs"
    "Songs" -> "Search your songs"
    "Podcasts" -> "Search your podcasts"
    else -> "Search your library"
}

/** The search field and the order, the same in both views. */
@Composable
private fun LibraryFindRow(query: String, onQuery: (String) -> Unit, findHint: String, sortByName: Boolean, onSort: () -> Unit, width: androidx.compose.ui.unit.Dp) {
    val accent = LocalAccent.current
    val findShape = RoundedCornerShape(RiffRedesignLibrary.findCorner)
    val orderShape = RoundedCornerShape(RiffRedesignLibrary.orderCorner)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.toolsGap)) {
        Row(
            Modifier
                .width(width)
                .height(RiffRedesignLibrary.findHeight)
                .clip(findShape)
                .background(RiffRedesignLibrary.shortcutBg)
                .border(
                    RiffRedesignShell.hairline,
                    RiffColors.white.copy(alpha = RiffRedesignLibrary.shortcutRimAlpha),
                    findShape,
                )
                .padding(horizontal = RiffRedesignLibrary.findPadX),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.findGap),
        ) {
            RiffIcon(
                icon = RiffIcons.Search,
                tint = RiffColors.muted,
                modifier = Modifier.size(RiffRedesignLibrary.findIconSize),
            )
            Box(Modifier.weight(RiffRedesignShell.fullFraction), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    RiffText(
                        text = findHint,
                        style = RiffRedesignLibrary.findInputStyle,
                        color = RiffColors.muted,
                        tracked = false,
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = RiffRedesignLibrary.findInputStyle.copy(color = RiffColors.white),
                    cursorBrush = SolidColor(accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .riffTypingField()
                        .semantics { contentDescription = findHint }
                        .testTag("library_list_search"),
                )
            }
            if (query.isNotEmpty()) {
                Box(
                    Modifier
                        .size(RiffRedesignLibrary.orderIconSize)
                        .riffClickable(role = Role.Button, label = "Clear search") { onQuery("") },
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(RiffIcons.Close, tint = RiffColors.muted, modifier = Modifier.size(RiffRedesignLibrary.orderIconSize))
                }
            }
        }

        Row(
            Modifier
                .height(RiffRedesignLibrary.orderHeight)
                .clip(orderShape)
                .background(RiffPageColour.button)
                .border(
                    RiffRedesignShell.hairline,
                    RiffColors.white.copy(alpha = RiffRedesignLibrary.headRimAlpha),
                    orderShape,
                )
                .riffClickable(
                    focusShape = orderShape,
                    role = Role.Button,
                    label = if (sortByName) "Sort: A to Z" else "Sort: Recent",
                ) { onSort() }
                .padding(horizontal = RiffRedesignLibrary.orderPadX)
                .testTag("library_list_sort"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.orderGap),
        ) {
            RiffIcon(RiffIcons.Sort, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignLibrary.orderIconSize))
            RiffText(
                text = if (sortByName) "A to Z" else "Recent",
                style = RiffRedesignShell.pillLabelStyle,
                color = RiffColors.white,
                tracked = false,
            )
        }
    }
}

@Composable
private fun LibraryListView(
    selectedCategory: String,
    displayed: List<LibraryFieldItem>,
    query: String,
    onQuery: (String) -> Unit,
    sortByName: Boolean,
    onSort: () -> Unit,
    likedSongs: List<SongItem>,
    downloadedTracks: List<SongItem>,
    localPlaylistsCount: Int,
    localSongs: List<SongItem>,
    headerContent: @Composable () -> Unit,
    empty: @Composable (Modifier) -> Unit,
    onOpen: (LibraryFieldItem) -> Unit,
    onPlay: (LibraryFieldItem) -> Unit,
    onQueue: (LibraryFieldItem) -> Unit,
    onOpenLiked: () -> Unit,
    onPlayLiked: () -> Unit,
    onOpenDownloads: () -> Unit,
    onPlayDownloads: () -> Unit,
    onOpenThisPc: () -> Unit,
    onPlayThisPc: () -> Unit,
    ownServer: String? = null,
    onOpenJellyfin: () -> Unit = {},
) {
    val listState = rememberRiffLazyListState()
    val scope = rememberCoroutineScope()
    val scrollOffset = LocalRedesignScrollOffset.current
    LaunchedEffect(scrollOffset) {
        if (scrollOffset > 0) listState.scrollToItem(0, scrollOffset)
    }

    val showAutoCards = (selectedCategory == "All" || selectedCategory == "Playlists") &&
        query.isBlank() &&
        (likedSongs.isNotEmpty() || downloadedTracks.isNotEmpty() || localPlaylistsCount > 0 || localSongs.isNotEmpty() || ownServer != null)

    val findHint = libraryFindHint(selectedCategory)
    val countNoun = remember(selectedCategory) {
        when (selectedCategory) {
            "Albums" -> "album"
            "Artists" -> "artist"
            "Playlists" -> "playlist"
            "Liked songs", "Songs" -> "song"
            "Podcasts" -> "podcast"
            else -> "item"
        }
    }

    val letterIndexMap = remember(displayed) {
        val map = LinkedHashMap<String, Int>()
        displayed.forEachIndexed { idx, item ->
            val ch = item.title.trim().firstOrNull()?.uppercaseChar()
            val key = if (ch != null && ch in 'A'..'Z') ch.toString() else "#"
            map.putIfAbsent(key, idx)
        }
        map
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val twoColumns = maxWidth >= RiffRedesignLibrary.rowsStackBreakpoint
        val rowPairs = remember(displayed, twoColumns) {
            if (twoColumns) displayed.chunked(2) else displayed.map { listOf(it) }
        }
        val rowsStartIndex = if (showAutoCards) 3 else 2
        // The rail follows the scroll: the letter of the first row in view (rows are keyed "row:<index>:…", one or
        // two items each). Derived, so scrolling recomposes only when the letter changes.
        val activeLetter by remember(displayed, twoColumns) {
            derivedStateOf {
                val row = listState.layoutInfo.visibleItemsInfo.firstNotNullOfOrNull { info ->
                    (info.key as? String)?.takeIf { it.startsWith("row:") }?.split(':')?.getOrNull(1)?.toIntOrNull()
                }
                val item = row?.let { displayed.getOrNull(if (twoColumns) it * 2 else it) } ?: displayed.firstOrNull()
                val ch = item?.title?.trim()?.firstOrNull()?.uppercaseChar()
                if (ch != null && ch in 'A'..'Z') ch.toString() else "#"
            }
        }

        RiffLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag("library_list"),
            contentPadding = PaddingValues(bottom = LocalPageBottomClearance.current),
        ) {
            item(key = "lib-list-head") { headerContent() }

            item(key = "lib-list-tools") {
                Spacer(Modifier.height(RiffRedesignLibrary.toolsTop))
                val searchW = minOf(RiffRedesignLibrary.findWidth, maxWidth * 0.52f)
                Row(
                    Modifier.fillMaxWidth().testTag("library_list_tools"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.toolsGap),
                ) {
                    LibraryFindRow(query, onQuery, findHint, sortByName, onSort, searchW)
                    Spacer(Modifier.weight(RiffRedesignShell.fullFraction))
                    RiffText(
                        text = counted(displayed.size, countNoun),
                        style = RiffRedesignShell.rowSubStyle,
                        color = RiffColors.muted,
                        tracked = false,
                        maxLines = 1,
                    )
                }
            }

            if (showAutoCards) {
                item(key = "lib-list-auto") {
                    Spacer(Modifier.height(RiffRedesignLibrary.autoTop))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .testTag("library_list_auto_cards"),
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.autoGap),
                    ) {
                        if (likedSongs.isNotEmpty()) {
                            LibraryAutoCard(
                                title = "Liked songs",
                                subtitle = "Auto playlist \u00b7 ${counted(likedSongs.size, "song")}",
                                cardGrad = listOf(RiffRedesignLibrary.autoLikedBgStart, RiffRedesignLibrary.autoLikedBgEnd),
                                iconGrad = listOf(RiffRedesignLibrary.likedGradStart, RiffRedesignLibrary.likedGradEnd),
                                icon = RiffIcons.likeFilled,
                                onClick = onOpenLiked,
                                onPlay = onPlayLiked,
                            )
                        }
                        if (downloadedTracks.isNotEmpty()) {
                            LibraryAutoCard(
                                title = "Downloaded",
                                subtitle = "Auto playlist \u00b7 ${counted(downloadedTracks.size, "song")}",
                                cardGrad = listOf(RiffRedesignLibrary.autoDownloadedBgStart, RiffRedesignLibrary.autoDownloadedBgEnd),
                                iconGrad = listOf(RiffRedesignLibrary.downloadedGradStart, RiffRedesignLibrary.downloadedGradEnd),
                                icon = RiffIcons.Download,
                                onClick = onOpenDownloads,
                                onPlay = onPlayDownloads,
                            )
                        }
                        if (localPlaylistsCount > 0 || localSongs.isNotEmpty()) {
                            LibraryAutoCard(
                                title = "On this PC",
                                subtitle = if (localPlaylistsCount > 0) "Folders \u00b7 ${counted(localPlaylistsCount, "playlist")}"
                                else counted(localSongs.size, "song"),
                                cardGrad = listOf(RiffRedesignLibrary.autoPcBgStart, RiffRedesignLibrary.autoPcBgEnd),
                                iconGrad = listOf(RiffRedesignLibrary.autoPcIconStart, RiffRedesignLibrary.autoPcIconEnd),
                                icon = RiffIcons.Computer,
                                onClick = onOpenThisPc,
                                onPlay = onPlayThisPc,
                            )
                        }
                        if (ownServer != null) {
                            LibraryAutoCard(
                                title = "Jellyfin",
                                subtitle = "Your server \u00b7 $ownServer",
                                cardGrad = listOf(RiffRedesignLibrary.autoPcBgStart, RiffRedesignLibrary.autoPcBgEnd),
                                iconGrad = listOf(RiffRedesignLibrary.autoPcIconStart, RiffRedesignLibrary.autoPcIconEnd),
                                icon = RiffIcons.Library,
                                onClick = onOpenJellyfin,
                                onPlay = null,
                            )
                        }
                    }
                }
            }

            if (displayed.isEmpty()) {
                item(key = "lib-list-empty") {
                    Spacer(Modifier.height(RiffRedesignLibrary.rowsTop))
                    if (query.isNotBlank()) {
                        RiffText(
                            text = "Nothing matches \"${query.trim()}\"",
                            style = RiffRedesignShell.rowTitleStyle,
                            color = RiffColors.muted,
                            tracked = false,
                        )
                    } else {
                        empty(Modifier)
                    }
                }
            } else {
                item(key = "lib-list-rows-gap") {
                    Spacer(Modifier.height(RiffRedesignLibrary.rowsTop))
                }
                itemsIndexed(rowPairs, key = { idx, pair -> "row:$idx:${pair.first().key}" }) { _, pair ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.rowsColGap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(RiffRedesignShell.fullFraction)) {
                            LibraryListItemRow(
                                item = pair[0],
                                onOpen = { onOpen(pair[0]) },
                                onPlay = { onPlay(pair[0]) },
                                onQueue = { onQueue(pair[0]) },
                            )
                        }
                        if (twoColumns) {
                            Box(Modifier.weight(RiffRedesignShell.fullFraction)) {
                                pair.getOrNull(1)?.let { second ->
                                    LibraryListItemRow(
                                        item = second,
                                        onOpen = { onOpen(second) },
                                        onPlay = { onPlay(second) },
                                        onQueue = { onQueue(second) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 05-library.html .letters A–Z jump rail pinned at right: 8px, top: 330px.
        if (displayed.isNotEmpty() && maxWidth >= RiffRedesignLibrary.rowsStackBreakpoint) {
            LibraryAzRail(
                activeLetter = activeLetter,
                availableLetters = letterIndexMap.keys,
                onSelect = { letter ->
                    val itemIdx = letterIndexMap[letter] ?: return@LibraryAzRail
                    val targetRow = rowsStartIndex + (if (twoColumns) itemIdx / 2 else itemIdx)
                    scope.launch { listState.scrollToItem(targetRow) }
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = RiffRedesignLibrary.lettersTop)
                    .offset(x = RiffRedesignLibrary.lettersRightFromContent),
            )
        }
    }
}

@Composable
private fun LibraryAutoCard(
    title: String,
    subtitle: String,
    cardGrad: List<Color>,
    iconGrad: List<Color>,
    icon: ImageVector,
    onClick: () -> Unit,
    onPlay: (() -> Unit)?,
) {
    val shape = RoundedCornerShape(RiffRedesignLibrary.autoCardCorner)
    val iconShape = RoundedCornerShape(RiffRedesignLibrary.autoBigCorner)
    Box(
        Modifier
            .width(RiffRedesignLibrary.autoCardWidth)
            .height(RiffRedesignLibrary.autoCardHeight)
            .clip(shape)
            .background(Brush.linearGradient(cardGrad))
            .riffClickable(focusShape = shape, role = Role.Button, label = title, onClick = onClick)
            .testTag("library_auto_card:$title"),
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .padding(horizontal = RiffRedesignLibrary.autoCardPadX),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.autoCardGap),
        ) {
            Box(
                Modifier
                    .size(RiffRedesignLibrary.autoBigSize)
                    .clip(iconShape)
                    .background(Brush.linearGradient(iconGrad)),
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignLibrary.autoBigIcon))
            }
            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                RiffText(
                    text = title,
                    style = RiffRedesignLibrary.autoCardTitleStyle,
                    color = RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                )
                Spacer(Modifier.height(RiffRedesignLibrary.autoSubTop))
                RiffText(
                    text = subtitle,
                    style = RiffRedesignLibrary.autoCardSubStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignLibrary.autoSubAlpha),
                    tracked = false,
                    maxLines = 1,
                )
            }
        }
        if (onPlay != null) Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(RiffRedesignLibrary.autoPlayInset)
                .size(RiffRedesignLibrary.autoPlaySize)
                .clip(CircleShape)
                .background(RiffColors.white)
                .riffClickable(
                    focusShape = CircleShape,
                    role = Role.Button,
                    label = "Play $title",
                    onClick = onPlay,
                ),
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(RiffIcons.Play, tint = RiffColors.ink, modifier = Modifier.size(RiffRedesignLibrary.autoPlayIcon))
        }
    }
}

@Composable
private fun LibraryListItemRow(
    item: LibraryFieldItem,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onQueue: () -> Unit,
) {
    val accent = LocalAccent.current
    val rowShape = RoundedCornerShape(RiffRedesignLibrary.rowCorner)
    val coverShape = if (item.kind == LibraryFieldKind.Artist) CircleShape else RoundedCornerShape(RiffRedesignLibrary.rowCoverCorner)
    var menuOpen by remember { mutableStateOf(false) }
    var menuAnchor by remember { mutableStateOf<Rect?>(null) }
    val menuAt = rememberPlacedBounds()

    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignLibrary.rowHeight)
            .drawBehind {
                if (item.playing) {
                    val bleed = RiffRedesignLibrary.rowPadX.toPx()
                    val r = RiffRedesignLibrary.rowCorner.toPx()
                    drawRoundRect(
                        color = RiffColors.white.copy(alpha = RiffRedesignLibrary.rowNowBgAlpha),
                        topLeft = Offset(-bleed, 0f),
                        size = Size(size.width + bleed * 2f, size.height),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
                    )
                }
            }
            .riffClickable(focusShape = rowShape, role = Role.Button, label = item.title, onClick = onOpen)
            .opensMenu { menuAnchor = it; menuOpen = true }
            .testTag("library_list_row:${item.title}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.rowGap),
    ) {
        Box(
            Modifier
                .size(RiffRedesignLibrary.rowCoverSize)
                .clip(coverShape)
                .background(RiffPageColour.slot),
        ) {
            (item.artwork ?: EmptyDesktopTrack.takeIf { item.collectionFallbackKey() != null })?.let { art ->
                Box(Modifier.fillMaxSize().trackArtwork(art, requestPixels = 128, fallbackKey = item.collectionFallbackKey()))
            }
            if (item.playing) PlayingBars()
        }
        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
            RiffText(
                text = item.title,
                style = RiffRedesignShell.rowTitleStyle,
                color = if (item.playing) accent else RiffColors.white,
                tracked = false,
                maxLines = 1,
            )
            val subtitle = item.song?.let { withPlayCount(item.subtitle, rememberSongPlayCount(it)) } ?: item.subtitle
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(RiffRedesignLibrary.rowSubTop))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.pinned) {
                        RiffIcon(
                            icon = RiffIcons.Pin,
                            tint = accent,
                            modifier = Modifier
                                .padding(end = RiffRedesignLibrary.rowPinEnd)
                                .size(RiffRedesignLibrary.rowPinSize),
                        )
                    }
                    RiffText(
                        text = subtitle,
                        style = RiffRedesignShell.rowSubStyle,
                        color = RiffColors.muted,
                        tracked = false,
                        maxLines = 1,
                    )
                }
            }
        }
        Box(
            Modifier
                .size(RiffRedesignLibrary.rowActionSize)
                .clip(CircleShape)
                .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Play ${item.title}", onClick = onPlay),
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(RiffIcons.Play, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignLibrary.rowActionIcon))
        }
        Box(
            Modifier
                .size(RiffRedesignLibrary.rowActionSize)
                .clip(CircleShape)
                .placedBounds(menuAt)
                .riffClickable(focusShape = CircleShape, role = Role.Button, label = "More for ${item.title}") { menuAnchor = menuAt.inWindow(); menuOpen = true },
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(RiffIcons.More, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignLibrary.rowActionIcon))
        }
    }

    if (menuOpen) {
        PopOutMenu(
            expanded = true,
            onDismissRequest = { menuOpen = false },
            anchor = menuAnchor,
            paneTitle = "${item.title} options",
            entries = listOf(
                PopOutMenuEntry.Action("Open", RiffIcons.Open, onClick = onOpen),
                PopOutMenuEntry.Action("Play", RiffIcons.Play, onClick = onPlay),
                PopOutMenuEntry.Action("Play next", RiffIcons.Queue, onClick = onQueue),
            ),
        )
    }
}

@Composable
private fun LibraryAzRail(
    activeLetter: String?,
    availableLetters: Set<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    Column(
        modifier = modifier
            .width(RiffRedesignLibrary.lettersWidth)
            .testTag("library_az_rail"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RiffRedesignLibrary.lettersGap),
    ) {
        for (letter in AZ_RAIL_LETTERS) {
            val active = letter == activeLetter
            val available = letter in availableLetters
            Box(
                Modifier
                    .width(RiffRedesignLibrary.lettersWidth)
                    .height(RiffRedesignLibrary.lettersRowHeight)
                    .then(
                        if (available) {
                            Modifier.riffClickable(role = Role.Button, label = "Jump to $letter") { onSelect(letter) }
                        } else Modifier,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                RiffText(
                    text = letter,
                    style = RiffRedesignLibrary.letterStyle,
                    color = if (active) accent else RiffColors.muted,
                    tracked = false,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private fun interleaveLibraryField(
    albums: List<LibraryFieldItem>,
    songs: List<LibraryFieldItem>,
    artists: List<LibraryFieldItem>,
    playlists: List<LibraryFieldItem>,
    podcasts: List<LibraryFieldItem>,
): List<LibraryFieldItem> {
    val buckets = mapOf(
        LibraryFieldKind.Album to ArrayDeque(albums),
        LibraryFieldKind.Song to ArrayDeque(songs),
        LibraryFieldKind.Artist to ArrayDeque(artists),
        LibraryFieldKind.Playlist to ArrayDeque(playlists),
        LibraryFieldKind.Podcast to ArrayDeque(podcasts),
    )
    // 05-library.html mix pattern so All mixes every available kind across the honeycomb.
    val pattern = listOf(
        LibraryFieldKind.Album,
        LibraryFieldKind.Song,
        LibraryFieldKind.Artist,
        LibraryFieldKind.Playlist,
        LibraryFieldKind.Album,
        LibraryFieldKind.Song,
        LibraryFieldKind.Podcast,
        LibraryFieldKind.Album,
        LibraryFieldKind.Artist,
        LibraryFieldKind.Song,
        LibraryFieldKind.Playlist,
        LibraryFieldKind.Album,
    )
    val out = ArrayList<LibraryFieldItem>(
        (albums.size + songs.size + artists.size + playlists.size + podcasts.size).coerceAtMost(RiffRedesignLibrary.fieldMaxTiles),
    )
    val seen = HashSet<String>()
    var step = 0
    while (out.size < RiffRedesignLibrary.fieldMaxTiles) {
        var added = false
        for (offset in pattern.indices) {
            val kind = pattern[(step + offset) % pattern.size]
            val q = buckets.getValue(kind)
            if (q.isNotEmpty()) {
                val next = q.removeFirst()
                if (seen.add(next.key)) out += next
                added = true
                break
            }
        }
        if (!added) break
        step++
    }
    return out
}

private fun libraryEmptyFor(
    category: String,
    onSearch: () -> Unit,
    dispatch: HostCommandSink,
    signedIn: Boolean = true,
): LibraryEmpty = when (category) {
    "Albums" -> LibraryEmpty("No albums yet", "Albums in your library show here.", "Search", onSearch)
    "Artists" -> LibraryEmpty("No artists yet", "Artists in your library show here.", "Search", onSearch)
    "Playlists" -> LibraryEmpty("No playlists yet", "Playlists you make or save show here.", "Search", onSearch)
    "Liked songs" -> LibraryEmpty("No liked songs yet", if (signedIn) "Songs you like on YouTube Music show here." else "Songs you give a heart show here, on this PC.", "Search", onSearch)
    "Songs" -> LibraryEmpty("No songs yet", "Add a folder on this PC or save songs from YouTube Music.", "On this PC") {
        dispatch(DesktopCommand.OpenThisPc)
    }
    "Podcasts" -> LibraryEmpty("No shows yet", "The shows you follow are kept here.", "Browse podcasts") {
        dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Podcasts))
    }
    else -> LibraryEmpty("Your library is empty", "Add music on this PC, or search YouTube Music and save what you like.", "Search", onSearch)
}

private fun formatCompactBytes(bytes: Long): String {
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.1f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.0f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

private fun formatIntComma(value: Int): String = NumberFormat.getIntegerInstance(Locale.US).format(value)

private fun formatHoursMinutes(ms: Long): String {
    val totalMinutes = (ms / 60_000L).coerceAtLeast(1L)
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return when {
        hours > 0L && minutes > 0L -> "$hours h $minutes min"
        hours > 0L -> "$hours h"
        else -> "$minutes min"
    }
}

/** The field holds a bounded slice; the paged table remains the way to all 50k rows. */
internal const val LIBRARY_DRIFT_LIMIT = 2_000

/** T6.6: "Liked songs" holds each song once, whatever the provider's page repeats. */
internal fun deduplicatedLikedSongs(account: AccountLibraryView, kind: AccountLibraryKind = AccountLibraryKind.Favorites): List<SongItem> {
    val page = account.pages[kind] as? PageState.Ready ?: return emptyList()
    val owner = account.owner ?: Scopes.GUEST
    return page.items.filter { it.kind == CatalogKind.Song && it.videoId != null }.map { it.listed(owner) }
        .distinctBy { it.scope to it.id }
}

/** YouTube Music's own "Liked songs" playlist is the chip, not a playlist: it is not repeated in the playlists shelves. */
internal const val LIKED_SONGS_PLAYLIST_ID = "VLLM"
internal fun libraryPlaylistTiles(tiles: List<LibraryTile>) = tiles.filterNot { it.key == LIKED_SONGS_PLAYLIST_ID }.distinctBy { it.key }

// ---- Rows and columns (used by LibraryTablesTest and ThisPcStage) -----------------------------------------------

/** The account's library main page as field items, in its order; null-free and without repeats. */
internal fun libraryLandingItems(
    account: AccountLibraryView,
    owner: String,
    likedAuto: LibraryFieldItem?,
    pinnedKeys: Set<String> = emptySet(),
): List<LibraryFieldItem> {
    val page = account.pages[AccountLibraryKind.Landing] as? com.musicglass.data.PageState.Ready ?: return emptyList()
    return page.items.mapNotNull { card ->
        val id = card.browseId ?: return@mapNotNull null
        if (id == "VLLM" || id == "LM") return@mapNotNull likedAuto
        val (prefix, kind) = when (card.kind) {
            CatalogKind.Album -> "alb" to LibraryFieldKind.Album
            CatalogKind.Artist -> "art" to LibraryFieldKind.Artist
            CatalogKind.Playlist -> "pl" to LibraryFieldKind.Playlist
            CatalogKind.Podcast -> "pod" to LibraryFieldKind.Podcast
            else -> return@mapNotNull null
        }
        LibraryFieldItem(
            key = "$prefix:$id", title = card.title, subtitle = inRiffDots(card.subtitle), kind = kind, artwork = card.song(owner),
            pinned = id in pinnedKeys || card.title in pinnedKeys, browseId = id, accountScope = owner,
        )
    }.distinctBy { it.key }
}
