package com.musicglass.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.launch
import java.io.File
import java.text.NumberFormat
import java.util.Locale

internal data class ThisPcScreenState(
    val catalog: DesktopCatalog,
    val folders: List<WatchedFolderInfo> = emptyList(),
    val metadata: Map<String, LocalTrackMetadata> = emptyMap(),
    val pages: LibraryPageSource? = null,
    val accountState: AccountState = AccountState.SignedOut,
    val accountName: String? = null,
    val avatarKey: String? = null,
    val playingTrackId: String = "",
    val hidden: Set<String> = emptySet(),
    val scanStatus: String? = null,
    val scanIssues: List<Pair<String, String>> = emptyList(),
)

private val THIS_PC_PILLS = listOf("Songs", "Albums", "Artists", "Playlists on this PC")

/** Substring matching for On this PC search (`"bea"` matches `"Beat It"`, `"Love Beats"`, `"Unbearable"`). */
internal fun thisPcMatchesQuery(song: SongItem, query: String): Boolean {
    val needle = query.trim()
    if (needle.isEmpty()) return true
    return song.title.contains(needle, ignoreCase = true) ||
        song.artist.contains(needle, ignoreCase = true) ||
        song.album.contains(needle, ignoreCase = true)
}

internal fun deriveLocalQuality(song: SongItem, meta: LocalTrackMetadata?): Pair<String, Boolean>? {
    meta?.qualityLabel?.takeIf { it.isNotBlank() }?.let { return it to meta.lossless }
    val path = meta?.sourcePath ?: song.playbackSource
    val ext = path.substringAfterLast('.', "").lowercase(Locale.US)
    return when (ext) {
        "flac" -> "FLAC" to true
        "alac" -> "ALAC" to true
        "wav" -> "WAV" to true
        "mp3" -> "MP3" to false
        "m4a", "aac", "mp4" -> "AAC" to false
        "ogg" -> "OGG" to false
        "opus" -> "Opus" to false
        else -> null
    }
}

/**
 * Redesign v2 On this PC page (`LOCKED.md` "On this PC", `14-this-pc.html`):
 * - Opened from Library's On this PC tile; back button at window's edge; Library lit in the rail.
 * - Full width: watched folder cards (Watching / Scanning with pink bar / Unavailable) + dashed Add folder card.
 * - Kind pills (Songs, Albums, Artists, Playlists on this PC), substring search ("Search this PC"), Sort chip.
 * - Songs: List / Table / Drift switch in head; Table with quality badges, hover play, playing bars, 9-item song menu, A–Z rail.
 * - Albums: 7-across grid with quality badge on cover; Artists: round grid; Playlists on this PC.
 * - Empty state: large dashed drop zone ("Bring your own music") with Add music folder & Use my Music folder.
 */
@Composable
internal fun ThisPcStage(
    state: ThisPcScreenState,
    dispatch: HostCommandSink,
    onPlayTrack: (SongItem) -> Unit,
    onOpenAlbum: (String) -> Unit = {},
    onOpenArtist: (String) -> Unit = {},
    onOpenPlaylist: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    initialPill: String = "Songs",
) {
    ProvidePageGround(PageGroundSpec.DarkGlow)
    val dialogOwner = LocalDesktopWindow.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val isEmpty = state.folders.isEmpty() && state.catalog.all.isEmpty()
    var selectedPill by rememberSaveable(initialPill) {
        mutableStateOf(if (initialPill in THIS_PC_PILLS) initialPill else "Songs")
    }
    var viewMode by rememberSaveable { mutableStateOf(LibraryViewMode.Table.name) }
    val currentView = LibraryViewMode.entries.firstOrNull { it.name == viewMode } ?: LibraryViewMode.Table
    var query by rememberSaveable { mutableStateOf("") }
    var sortAsc by rememberSaveable { mutableStateOf(true) }
    var menuSong by remember { mutableStateOf<SongItem?>(null) }
    var playlistSong by remember { mutableStateOf<SongItem?>(null) }
    var menuAnchor by remember { mutableStateOf<Rect?>(null) }
    // H10: kept in the settings, so a hidden song stays hidden after leaving the page or closing Riff.
    val hiddenTrackIds = state.hidden

    val allSongs = remember(state.catalog.all, hiddenTrackIds) {
        state.catalog.all.filterNot { it.id in hiddenTrackIds }
    }
    val hiddenCount = state.catalog.all.size - allSongs.size
    val allAlbums = state.catalog.albums
    val allArtists = state.catalog.artists
    val allPlaylists = state.catalog.playlists

    val filteredSongs = remember(allSongs, query, sortAsc) {
        val matched = allSongs.filter { thisPcMatchesQuery(it, query) }
        if (sortAsc) matched else matched.reversed()
    }
    val filteredAlbums = remember(allAlbums, query, sortAsc) {
        val needle = query.trim()
        val matched = if (needle.isEmpty()) allAlbums else allAlbums.filter {
            it.title.contains(needle, ignoreCase = true) || it.artist.contains(needle, ignoreCase = true)
        }
        if (sortAsc) matched else matched.reversed()
    }

    val songCount = allSongs.size
    val albumCount = allAlbums.size
    val artistCount = allArtists.size
    val playlistCount = allPlaylists.size
    val totalFolderBytes = remember(state.folders) { state.folders.sumOf { it.sizeBytes } }

    val subtitleText = remember(isEmpty, songCount, albumCount, artistCount, totalFolderBytes, state.folders.size) {
        if (isEmpty) {
            "No music folders yet"
        } else {
            val parts = mutableListOf(
                "${formatPcInt(songCount)} ${if (songCount == 1) "song" else "songs"}",
                "${formatPcInt(albumCount)} ${if (albumCount == 1) "album" else "albums"}",
                "${formatPcInt(artistCount)} ${if (artistCount == 1) "artist" else "artists"}",
            )
            val folderTail = when {
                totalFolderBytes > 0L && state.folders.isNotEmpty() ->
                    "${formatPcBytes(totalFolderBytes)} in ${counted(state.folders.size, "folder")}"
                state.folders.isNotEmpty() -> counted(state.folders.size, "folder")
                totalFolderBytes > 0L -> formatPcBytes(totalFolderBytes)
                else -> null
            }
            if (folderTail != null) parts += folderTail
            parts.joinToString(" \u00b7 ")
        }
    }

    fun pickFolder() {
        javax.swing.SwingUtilities.invokeLater {
            chooseDesktopFolder(dialogOwner, "Add music folder", null)?.let { dispatch(DesktopCommand.RegisterLibraryRoot(it)) }
        }
    }

    fun useDefaultMusicFolder() {
        val home = System.getProperty("user.home").orEmpty()
        if (home.isNotBlank()) dispatch(DesktopCommand.RegisterLibraryRoot(File(home, "Music")))
    }

    val scrollOffset = LocalRedesignScrollOffset.current
    LaunchedEffect(scrollOffset) {
        if (scrollOffset > 0) listState.scrollToItem(0, scrollOffset)
    }
    val pageScrolled by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 }
    }
    ReportPageScrolled(pageScrolled)

    val letterIndexMap = remember(filteredSongs) {
        val map = LinkedHashMap<String, Int>()
        filteredSongs.forEachIndexed { idx, song ->
            val ch = song.title.trim().firstOrNull()?.uppercaseChar()
            val key = if (ch != null && ch in 'A'..'Z') ch.toString() else "#"
            map.putIfAbsent(key, idx)
        }
        map
    }
    val activeLetter = remember(filteredSongs, state.playingTrackId) {
        val playing = filteredSongs.firstOrNull { state.playingTrackId.isNotBlank() && it.id == state.playingTrackId }
        val target = playing ?: filteredSongs.firstOrNull()
        val ch = target?.title?.trim()?.firstOrNull()?.uppercaseChar()
        if (ch != null && ch in 'A'..'Z') ch.toString() else "#"
    }

    BoxWithConstraints(modifier.fillMaxSize().testTag("this_pc_stage")) {
        val stageWidth = maxWidth
        if (isEmpty) {
            Column(Modifier.fillMaxSize()) {
                ThisPcHeader(
                    subtitle = subtitleText,
                    empty = true,
                    showViewSwitch = false,
                    currentView = currentView,
                    accountState = state.accountState,
                    accountName = state.accountName,
                    avatarKey = state.avatarKey,
                    onSelectView = { viewMode = it.name },
                    onShuffle = {},
                    onPlay = {},
                    onAccount = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings)) },
                )
                ThisPcEmptyDropZone(
                    onAddFolder = ::pickFolder,
                    onUseMusicFolder = ::useDefaultMusicFolder,
                )
            }
        } else if (selectedPill == "Songs" && currentView == LibraryViewMode.Drift) {
            val driftItems = remember(filteredSongs, state.playingTrackId) {
                filteredSongs.take(LIBRARY_DRIFT_LIMIT).mapIndexed { idx, song ->
                    LibraryFieldItem(
                        key = "pc:${song.id}:$idx",
                        title = song.title,
                        subtitle = listOfNotNull(song.artist.takeIf { it.isNotBlank() }, song.album.takeIf { it.isNotBlank() }).joinToString(" \u00b7 "),
                        kind = LibraryFieldKind.Song,
                        artwork = song,
                        playing = song.id == state.playingTrackId,
                        tracks = listOf(song),
                        song = song,
                    )
                }
            }
            Column(Modifier.fillMaxSize()) {
                ThisPcHeader(
                    subtitle = subtitleText,
                    empty = false,
                    showViewSwitch = true,
                    currentView = currentView,
                    accountState = state.accountState,
                    accountName = state.accountName,
                    avatarKey = state.avatarKey,
                    onSelectView = { viewMode = it.name },
                    onShuffle = { if (allSongs.isNotEmpty()) dispatch(DesktopCommand.PlayCollection(allSongs.shuffled(), 0)) },
                    onPlay = { if (allSongs.isNotEmpty()) dispatch(DesktopCommand.PlayCollection(allSongs, 0)) },
                    onAccount = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings)) },
                )
                ThisPcBar2(
                    selectedPill = selectedPill,
                    songCount = songCount,
                    albumCount = albumCount,
                    artistCount = artistCount,
                    playlistCount = playlistCount,
                    query = query,
                    sortLabel = if (sortAsc) "Title A\u2013Z" else "Title Z\u2013A",
                    onSelectPill = { selectedPill = it },
                    onQueryChange = { query = it },
                    onToggleSort = { sortAsc = !sortAsc },
                )
                LibraryDriftField(
                    items = driftItems,
                    showBadges = false,
                    likedTile = null,
                    downloadedTile = null,
                    onOpen = { item -> item.song?.let(onPlayTrack) },
                    onPlay = { item -> item.song?.let(onPlayTrack) },
                    modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                )
            }
        } else {
            val showTableColumns = selectedPill == "Songs" && currentView == LibraryViewMode.Table
            RiffLazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().testTag("this_pc_list"),
                contentPadding = PaddingValues(bottom = LocalPageBottomClearance.current),
            ) {
                item(key = "thispc-header") {
                    ThisPcHeader(
                        subtitle = subtitleText,
                        empty = false,
                        showViewSwitch = selectedPill == "Songs",
                        currentView = currentView,
                        accountState = state.accountState,
                        accountName = state.accountName,
                        avatarKey = state.avatarKey,
                        onSelectView = { viewMode = it.name },
                        onShuffle = { if (allSongs.isNotEmpty()) dispatch(DesktopCommand.PlayCollection(allSongs.shuffled(), 0)) },
                        onPlay = { if (allSongs.isNotEmpty()) dispatch(DesktopCommand.PlayCollection(allSongs, 0)) },
                        onAccount = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings)) },
                    )
                }

                item(key = "thispc-folders") {
                    Spacer(Modifier.height(RiffRedesignThisPc.foldersTop))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .testTag("this_pc_folders"),
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignThisPc.foldersGap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        state.folders.forEach { folder ->
                            ThisPcFolderCard(
                                folder = folder,
                                onShowInExplorer = { openPathInExplorer(folder.path) },
                            )
                        }
                        ThisPcAddFolderCard(onClick = ::pickFolder)
                    }
                    ThisPcScanReport(state.scanStatus, state.scanIssues)
                }

                item(key = "thispc-bar2") {
                    ThisPcBar2(
                        selectedPill = selectedPill,
                        songCount = songCount,
                        albumCount = albumCount,
                        artistCount = artistCount,
                        playlistCount = playlistCount,
                        query = query,
                        sortLabel = when (selectedPill) {
                            "Albums" -> if (sortAsc) "Artist" else "Title"
                            else -> if (sortAsc) "Title A\u2013Z" else "Title Z\u2013A"
                        },
                        onSelectPill = { selectedPill = it },
                        onQueryChange = { query = it },
                        onToggleSort = { sortAsc = !sortAsc },
                    )
                }

                when (selectedPill) {
                    "Songs" -> {
                        if (showTableColumns) {
                            item(key = "thispc-cols") {
                                Spacer(Modifier.height(RiffRedesignThisPc.colsTop))
                                ThisPcTableHeader(stageWidth = stageWidth)
                            }
                        }
                        itemsIndexed(filteredSongs, key = { idx, song -> "pc-song:${song.id}:$idx" }) { idx, song ->
                            val isNow = state.playingTrackId.isNotBlank() && song.id == state.playingTrackId
                            val prevIsNow = idx > 0 && state.playingTrackId.isNotBlank() && filteredSongs[idx - 1].id == state.playingTrackId
                            val meta = state.metadata[song.id]
                            if (showTableColumns) {
                                ThisPcSongTableRow(
                                    index = idx,
                                    song = song,
                                    meta = meta,
                                    stageWidth = stageWidth,
                                    isNow = isNow,
                                    showTopDivider = idx > 0 && !isNow && !prevIsNow,
                                    menuOpen = menuSong?.id == song.id,
                                    onPlay = { onPlayTrack(song) },
                                    onOpenMenu = { anchor ->
                                        menuAnchor = anchor
                                        menuSong = song
                                    },
                                )
                            } else {
                                SongRow(
                                    title = song.title,
                                    subtitle = listOfNotNull(song.artist.takeIf { it.isNotBlank() }, song.album.takeIf { it.isNotBlank() }).joinToString(" \u00b7 "),
                                    variant = SongRowVariant.Compact,
                                    duration = formatDuration(song.durationMs),
                                    playing = isNow,
                                    cover = { Box(Modifier.fillMaxSize().trackArtwork(song, requestPixels = 96)) },
                                    onClick = { onPlayTrack(song) },
                                    onMenu = {
                                        menuAnchor = null
                                        menuSong = song
                                    },
                                )
                            }
                        }
                        if (hiddenCount > 0) item(key = "thispc-hidden") {
                            Row(Modifier.fillMaxWidth().padding(vertical = RiffSpace.item), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                                RiffText(counted(hiddenCount, "song") + " hidden from this page", color = RiffColors.muted)
                                RiffLink("Show hidden songs", { dispatch(DesktopCommand.SetPcSongHidden(hiddenTrackIds, false)) })
                            }
                        }
                    }

                    "Albums" -> {
                        val availW = (stageWidth - RiffRedesignThisPc.tableEndMargin).coerceAtLeast(RiffRedesignThisPc.albumsMinTile)
                        val cols = ((availW + RiffRedesignThisPc.albumsColGap) / (RiffRedesignThisPc.albumsMinTile + RiffRedesignThisPc.albumsColGap))
                            .toInt().coerceIn(1, RiffRedesignThisPc.albumsMaxCols)
                        val albumRows = filteredAlbums.chunked(cols)
                        item(key = "thispc-albums-top") { Spacer(Modifier.height(RiffRedesignThisPc.albumsTop)) }
                        itemsIndexed(albumRows, key = { idx, row -> "pc-alb-row:$idx:${row.first().id}" }) { rIdx, row ->
                            if (rIdx > 0) Spacer(Modifier.height(RiffRedesignThisPc.albumsRowGap))
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(end = RiffRedesignThisPc.tableEndMargin),
                                horizontalArrangement = Arrangement.spacedBy(RiffRedesignThisPc.albumsColGap),
                            ) {
                                repeat(cols) { cIdx ->
                                    Box(Modifier.weight(RiffRedesignShell.fullFraction)) {
                                        row.getOrNull(cIdx)?.let { album ->
                                            val firstSong = album.tracks.firstOrNull()
                                            val meta = firstSong?.let { state.metadata[it.id] }
                                            val quality = firstSong?.let { deriveLocalQuality(it, meta) }
                                            val year = album.year.takeIf { it > 0 } ?: meta?.year ?: 0
                                            ThisPcAlbumCard(
                                                album = album,
                                                year = year,
                                                quality = quality,
                                                onClick = { onOpenAlbum(album.id) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    "Artists" -> {
                        val availW = (stageWidth - RiffRedesignThisPc.tableEndMargin).coerceAtLeast(RiffRedesignThisPc.albumsMinTile)
                        val cols = ((availW + RiffRedesignThisPc.albumsColGap) / (RiffRedesignThisPc.albumsMinTile + RiffRedesignThisPc.albumsColGap))
                            .toInt().coerceIn(1, RiffRedesignThisPc.albumsMaxCols)
                        val artistRows = allArtists.chunked(cols)
                        item(key = "thispc-artists-top") { Spacer(Modifier.height(RiffRedesignThisPc.albumsTop)) }
                        itemsIndexed(artistRows, key = { idx, row -> "pc-art-row:$idx:${row.first().id}" }) { rIdx, row ->
                            if (rIdx > 0) Spacer(Modifier.height(RiffRedesignThisPc.albumsRowGap))
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(end = RiffRedesignThisPc.tableEndMargin),
                                horizontalArrangement = Arrangement.spacedBy(RiffRedesignThisPc.albumsColGap),
                            ) {
                                repeat(cols) { cIdx ->
                                    Box(Modifier.weight(RiffRedesignShell.fullFraction)) {
                                        row.getOrNull(cIdx)?.let { artist ->
                                            CoverCard(
                                                title = artist.name,
                                                subtitle = counted(allSongs.count { it.artist == artist.name }, "song"),
                                                width = RiffRedesignThisPc.albumsMinTile,
                                                round = true,
                                                onClick = { onOpenArtist(artist.id) },
                                                cover = {
                                                    artist.topTracks.firstOrNull()?.let { track ->
                                                        Box(Modifier.fillMaxSize().trackArtwork(track, requestPixels = 256))
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    "Playlists on this PC" -> {
                        item(key = "thispc-pl-top") { Spacer(Modifier.height(RiffRedesignThisPc.albumsTop)) }
                        itemsIndexed(allPlaylists, key = { _, pl -> "pc-pl:${pl.id}" }) { _, pl ->
                            SongRow(
                                title = pl.name,
                                subtitle = counted(pl.tracks.size, "song"),
                                variant = SongRowVariant.Compact,
                                cover = {
                                    pl.tracks.firstOrNull()?.let { track ->
                                        Box(Modifier.fillMaxSize().trackArtwork(track, requestPixels = 96))
                                    }
                                },
                                onClick = { onOpenPlaylist(pl.id) },
                            )
                        }
                    }
                }
            }

            // 14-this-pc.html .az right-edge A–Z jump rail on Songs Table.
            if (showTableColumns && filteredSongs.isNotEmpty() && stageWidth >= RiffRedesignThisPc.hideYearBreakpoint) {
                ThisPcAzRail(
                    activeLetter = activeLetter,
                    availableLetters = letterIndexMap.keys,
                    onSelect = { letter ->
                        val songIdx = letterIndexMap[letter] ?: return@ThisPcAzRail
                        scope.launch { listState.scrollToItem(4 + songIdx) }
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = RiffRedesignThisPc.azTop)
                        .offset(x = RiffRedesignThisPc.azRightFromContent),
                )
            }
        }

        // Song context menu (14-this-pc.html .menu + .dimmer).
        val openSong = menuSong
        if (openSong != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val bleedLeft = RiffRedesignShell.contentLeft.toPx()
                        val bleedRight = RiffRedesignShell.edge.toPx()
                        drawRect(
                            color = Color.Black.copy(alpha = RiffRedesignThisPc.menuDimmerAlpha),
                            topLeft = Offset(-bleedLeft, 0f),
                            size = Size(size.width + bleedLeft + bleedRight, size.height),
                        )
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { menuSong = null },
                    )
                    .testTag("this_pc_menu_dimmer"),
            )
            ThisPcSongMenuPopup(
                song = openSong,
                meta = state.metadata[openSong.id],
                anchor = menuAnchor,
                onDismiss = { menuSong = null },
                onAddToQueue = {
                    menuSong = null
                    dispatch(DesktopCommand.AddTrackToQueue(openSong))
                },
                onAddToPlaylist = {
                    menuSong = null
                    playlistSong = openSong
                },
                onGoToAlbum = {
                    menuSong = null
                    dispatch(DesktopCommand.OpenSongAlbum(openSong))
                },
                onGoToArtist = {
                    menuSong = null
                    dispatch(DesktopCommand.OpenSongArtist(openSong))
                },
                onShowInExplorer = {
                    menuSong = null
                    val path = state.metadata[openSong.id]?.sourcePath ?: openSong.playbackSource
                    openPathInExplorer(path)
                },
                onFileDetails = {
                    menuSong = null
                    val info = state.metadata[openSong.id]?.fileDetails ?: openSong.playbackSource
                    dispatch(DesktopCommand.OsCapabilityNotice(info))
                },
                onHide = {
                    menuSong = null
                    dispatch(DesktopCommand.SetPcSongHidden(setOf(openSong.id), true))
                    dispatch(DesktopCommand.OsCapabilityNotice("\"${openSong.title}\" is hidden here. Show hidden songs, at the end of the list, brings it back."))
                },
            )
        }
        playlistSong?.let { song -> PlaylistChooser(song, { playlistSong = null }, dispatch) }
    }
}

@Composable
private fun ThisPcHeader(
    subtitle: String,
    empty: Boolean,
    showViewSwitch: Boolean,
    currentView: LibraryViewMode,
    accountState: AccountState,
    accountName: String?,
    avatarKey: String?,
    onSelectView: (LibraryViewMode) -> Unit,
    onShuffle: () -> Unit,
    onPlay: () -> Unit,
    onAccount: () -> Unit,
) {
    val accent = LocalAccent.current
    val segShape = RoundedCornerShape(RiffRedesignThisPc.segCorner)
    val segItemShape = RoundedCornerShape(RiffRedesignThisPc.segItemCorner)
    val playShape = RoundedCornerShape(RiffRedesignThisPc.playCorner)

    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = RiffRedesignShell.topRowMarginTop)
            .height(RiffRedesignShell.topRowHeight)
            .testTag("this_pc_header"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(RiffRedesignShell.fullFraction)
                .wrapContentHeight(unbounded = true),
        ) {
            RiffText(
                text = "On this PC",
                style = RiffRedesignShell.pageTitleStyle,
                color = RiffColors.white,
                tracked = false,
                isPageTitle = true,
                modifier = Modifier.pageTitleFocus(),
            )
            Spacer(Modifier.height(RiffRedesignThisPc.subtitleTop))
            RiffText(
                text = subtitle,
                style = RiffRedesignThisPc.subtitleStyle,
                color = RiffColors.muted,
                tracked = false,
                maxLines = 1,
            )
        }

        if (!empty && showViewSwitch) {
            Row(
                Modifier
                    .padding(end = RiffRedesignThisPc.segEndMargin)
                    .clip(segShape)
                    .background(Color.Black.copy(alpha = RiffRedesignThisPc.segBgAlpha))
                    .border(
                        RiffRedesignShell.hairline,
                        RiffColors.white.copy(alpha = RiffRedesignThisPc.segRimAlpha),
                        segShape,
                    )
                    .padding(RiffRedesignThisPc.segPad)
                    .testTag("this_pc_view_switch"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignThisPc.segGap),
            ) {
                LibraryViewMode.entries.forEach { mode ->
                    val on = mode == currentView
                    Box(
                        Modifier
                            .height(RiffRedesignThisPc.segItemHeight)
                            .clip(segItemShape)
                            .background(if (on) RiffColors.white else Color.Transparent)
                            .riffClickable(focusShape = segItemShape, role = Role.RadioButton, label = mode.label) {
                                onSelectView(mode)
                            }
                            .semantics { selected = on; role = Role.RadioButton }
                            .padding(horizontal = RiffRedesignThisPc.segItemPadX)
                            .testTag("this_pc_view:${mode.name.lowercase()}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        RiffText(
                            text = mode.label,
                            style = RiffRedesignThisPc.segLabelStyle,
                            color = if (on) RiffColors.ink else RiffColors.white.copy(alpha = RiffRedesignThisPc.segInactiveAlpha),
                            tracked = false,
                        )
                    }
                }
            }
        }

        if (!empty) {
            Box(
                Modifier
                    .padding(end = RiffRedesignThisPc.rndEndMargin)
                    .size(RiffRedesignThisPc.rndSize)
                    .clip(CircleShape)
                    .background(RiffPageColour.button)
                    .border(
                        RiffRedesignShell.hairline,
                        RiffColors.white.copy(alpha = RiffRedesignThisPc.rndRimAlpha),
                        CircleShape,
                    )
                    .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Shuffle this PC", onClick = onShuffle)
                    .testTag("this_pc_shuffle"),
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(RiffIcons.Shuffle, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignThisPc.rndIcon))
            }
            Row(
                Modifier
                    .padding(end = RiffRedesignThisPc.playEndMargin)
                    .height(RiffRedesignThisPc.playHeight)
                    .clip(playShape)
                    .background(RiffColors.white)
                    .riffClickable(focusShape = playShape, role = Role.Button, label = "Play", onClick = onPlay)
                    .padding(start = RiffRedesignThisPc.playStartPad, end = RiffRedesignThisPc.playEndPad)
                    .testTag("this_pc_play"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignThisPc.playGap),
            ) {
                RiffIcon(RiffIcons.Play, tint = RiffColors.ink, modifier = Modifier.size(RiffRedesignThisPc.playIcon))
                RiffText("Play", style = RiffRedesignThisPc.playLabelStyle, color = RiffColors.ink, tracked = false)
            }
        }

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
private fun ThisPcFolderCard(
    folder: WatchedFolderInfo,
    onShowInExplorer: () -> Unit,
) {
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(RiffRedesignThisPc.folderCorner)
    val iconShape = RoundedCornerShape(RiffRedesignThisPc.folderIconCorner)
    val isLost = folder.state == WatchedFolderState.Unavailable
    val isScan = folder.state == WatchedFolderState.Scanning

    val iconBg = if (isLost) {
        RiffRedesignColors.coral.copy(alpha = RiffRedesignThisPc.folderLostBgAlpha)
    } else {
        RiffRedesignColors.mint.copy(alpha = RiffRedesignThisPc.folderMintBgAlpha)
    }
    val iconTint = if (isLost) RiffRedesignColors.coral else RiffRedesignColors.mint
    val statusColor = when (folder.state) {
        WatchedFolderState.Watching -> RiffRedesignColors.mint
        WatchedFolderState.Scanning -> accent
        WatchedFolderState.Unavailable -> RiffRedesignColors.coral
    }
    val subText = when (folder.state) {
        WatchedFolderState.Scanning -> "${formatPcInt(folder.scannedFiles)} of ${formatPcInt(folder.totalFiles)} files read"
        WatchedFolderState.Unavailable -> {
            val shown = "${formatPcInt(folder.songCount)} songs shown"
            if (folder.sizeBytes > 0L) "$shown \u00b7 ${formatPcBytes(folder.sizeBytes)}" else shown
        }
        WatchedFolderState.Watching -> {
            val count = "${formatPcInt(folder.songCount)} ${if (folder.songCount == 1) "song" else "songs"}"
            if (folder.sizeBytes > 0L) "$count \u00b7 ${formatPcBytes(folder.sizeBytes)}" else count
        }
    }
    val statusText = when (folder.state) {
        WatchedFolderState.Watching -> "Watching"
        WatchedFolderState.Scanning -> "Scanning \u00b7 ${formatPcInt(folder.newFound)} new so far"
        WatchedFolderState.Unavailable -> "Can't reach the drive \u00b7 Plug it in"
    }

    Box(
        Modifier
            .width(RiffRedesignThisPc.folderWidth)
            .height(RiffRedesignThisPc.folderHeight)
            .clip(shape)
            .background(RiffColors.white.copy(alpha = RiffRedesignThisPc.folderBgAlpha))
            .border(
                RiffRedesignShell.hairline,
                RiffColors.white.copy(alpha = RiffRedesignThisPc.folderRimAlpha),
                shape,
            )
            .testTag("this_pc_folder:${folder.path}"),
    ) {
        Row(
            Modifier
                .padding(
                    start = RiffRedesignThisPc.folderPadX,
                    top = RiffRedesignThisPc.folderPadY,
                    end = RiffRedesignThisPc.folderMoreSize + RiffRedesignThisPc.folderMoreEnd,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignThisPc.folderGap),
        ) {
            Box(
                Modifier
                    .size(RiffRedesignThisPc.folderIconBox)
                    .clip(iconShape)
                    .background(iconBg),
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(
                    icon = if (isLost) RiffIcons.Drive else RiffIcons.Folder,
                    tint = iconTint,
                    modifier = Modifier.size(RiffRedesignThisPc.folderIconSize),
                )
            }
            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                RiffText(
                    text = folder.path,
                    style = RiffRedesignThisPc.folderTitleStyle,
                    color = RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                )
                RiffText(
                    text = subText,
                    style = RiffRedesignThisPc.folderSubStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignThisPc.folderSubAlpha),
                    tracked = false,
                    maxLines = 1,
                )
            }
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = RiffRedesignThisPc.folderMoreTop, end = RiffRedesignThisPc.folderMoreEnd)
                .size(RiffRedesignThisPc.folderMoreSize)
                .clip(CircleShape)
                .riffClickable(
                    focusShape = CircleShape,
                    role = Role.Button,
                    label = "Folder options for ${folder.path}",
                    onClick = onShowInExplorer,
                ),
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(
                icon = RiffIcons.More,
                tint = RiffColors.white.copy(alpha = RiffRedesignThisPc.folderMoreAlpha),
                modifier = Modifier.size(RiffRedesignThisPc.folderMoreIcon),
            )
        }
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = RiffRedesignThisPc.folderStatusStart,
                    bottom = RiffRedesignThisPc.folderStatusBottom,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignThisPc.folderStatusGap),
        ) {
            Box(
                Modifier
                    .size(RiffRedesignThisPc.folderStatusDot)
                    .clip(CircleShape)
                    .background(statusColor),
            )
            RiffText(
                text = statusText,
                style = RiffRedesignThisPc.folderStatusStyle,
                color = statusColor,
                tracked = false,
                maxLines = 1,
            )
        }
        if (isScan && folder.totalFiles > 0) {
            val frac = (folder.scannedFiles.toFloat() / folder.totalFiles.toFloat()).coerceIn(0f, 1f)
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(RiffRedesignThisPc.folderProgressHeight)
                    .background(RiffColors.white.copy(alpha = RiffRedesignThisPc.folderProgressTrackAlpha)),
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(frac)
                        .background(accent),
                )
            }
        }
    }
}

@Composable
private fun ThisPcAddFolderCard(onClick: () -> Unit) {
    val shape = RoundedCornerShape(RiffRedesignThisPc.folderCorner)
    Box(
        Modifier
            .width(RiffRedesignThisPc.folderAddWidth)
            .height(RiffRedesignThisPc.folderHeight)
            .clip(shape)
            .riffClickable(focusShape = shape, role = Role.Button, label = "Add music folder", onClick = onClick)
            .testTag("this_pc_add_folder"),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val strokePx = RiffRedesignThisPc.folderDashStroke.toPx()
            val dashPx = RiffRedesignThisPc.folderDashLength.toPx()
            val gapPx = RiffRedesignThisPc.folderDashGap.toPx()
            val cr = CornerRadius(RiffRedesignThisPc.folderCorner.toPx())
            drawRoundRect(
                color = RiffColors.white.copy(alpha = RiffRedesignThisPc.folderAddDashAlpha),
                topLeft = Offset(strokePx / 2f, strokePx / 2f),
                size = Size(size.width - strokePx, size.height - strokePx),
                cornerRadius = cr,
                style = Stroke(width = strokePx, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashPx, gapPx))),
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(RiffRedesignThisPc.folderAddGap),
        ) {
            RiffIcon(
                icon = RiffIcons.FolderPlus,
                tint = RiffColors.white.copy(alpha = RiffRedesignThisPc.folderAddTextAlpha),
                modifier = Modifier.size(RiffRedesignThisPc.folderAddIcon),
            )
            RiffText(
                text = "Add music folder",
                style = RiffRedesignShell.pillLabelStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignThisPc.folderAddTextAlpha),
                tracked = false,
            )
            RiffText(
                text = "or drop one anywhere here",
                style = RiffRedesignThisPc.folderAddSubStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignThisPc.folderSubAlpha),
                tracked = false,
            )
        }
    }
}

@Composable
private fun ThisPcBar2(
    selectedPill: String,
    songCount: Int,
    albumCount: Int,
    artistCount: Int,
    playlistCount: Int,
    query: String,
    sortLabel: String,
    onSelectPill: (String) -> Unit,
    onQueryChange: (String) -> Unit,
    onToggleSort: () -> Unit,
) {
    val accent = LocalAccent.current
    val pillShape = RoundedCornerShape(RiffRedesignThisPc.pillCorner)
    val findShape = RoundedCornerShape(RiffRedesignThisPc.findCorner)
    val counts = mapOf(
        "Songs" to formatPcInt(songCount),
        "Albums" to formatPcInt(albumCount),
        "Artists" to formatPcInt(artistCount),
        "Playlists on this PC" to formatPcInt(playlistCount),
    )

    Spacer(Modifier.height(RiffRedesignThisPc.bar2Top))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val barWidth = maxWidth
        val compact = barWidth < RiffRedesignThisPc.compactTableBreakpoint
        Row(
            Modifier
                .fillMaxWidth()
                .testTag("this_pc_bar2"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(RiffRedesignShell.fullFraction)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignThisPc.bar2Gap),
            ) {
                THIS_PC_PILLS.forEach { label ->
                    val on = label == selectedPill
                    Row(
                        Modifier
                            .height(RiffRedesignThisPc.pillHeight)
                            .clip(pillShape)
                            .background(if (on) RiffColors.white else RiffPageColour.button)
                            .then(
                                if (!on) {
                                    Modifier.border(
                                        RiffRedesignShell.hairline,
                                        RiffColors.white.copy(alpha = RiffRedesignThisPc.pillRimAlpha),
                                        pillShape,
                                    )
                                } else Modifier,
                            )
                            .riffClickable(focusShape = pillShape, role = Role.Tab, label = label) { onSelectPill(label) }
                            .semantics { selected = on; role = Role.Tab }
                            .padding(horizontal = RiffRedesignThisPc.pillPadX)
                            .testTag("this_pc_pill:$label"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignThisPc.pillGap),
                    ) {
                        RiffText(
                            text = label,
                            style = RiffRedesignShell.pillLabelStyle,
                            color = if (on) RiffColors.ink else RiffColors.white,
                            tracked = false,
                        )
                        counts[label]?.let { countText ->
                            RiffText(
                                text = countText,
                                style = RiffRedesignThisPc.pillCountStyle,
                                color = if (on) RiffColors.ink.copy(alpha = RiffRedesignThisPc.pillSelectedCountAlpha) else RiffColors.muted,
                                tracked = false,
                            )
                        }
                    }
                }
            }

            Row(
                Modifier
                    .width(if (compact) barWidth * 0.32f else RiffRedesignThisPc.findWidth)
                    .height(RiffRedesignThisPc.findHeight)
                    .clip(findShape)
                    .border(
                        RiffRedesignThisPc.findStroke,
                        RiffColors.white.copy(alpha = RiffRedesignThisPc.findRimAlpha),
                        findShape,
                    )
                    .padding(horizontal = RiffRedesignThisPc.findPadX),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignThisPc.findGap),
            ) {
                RiffIcon(
                    icon = RiffIcons.Search,
                    tint = RiffColors.white.copy(alpha = RiffRedesignThisPc.findPlaceholderAlpha),
                    modifier = Modifier.size(RiffRedesignThisPc.findIcon),
                )
                Box(Modifier.weight(RiffRedesignShell.fullFraction), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        RiffText(
                            text = "Search this PC",
                            style = RiffRedesignThisPc.subtitleStyle,
                            color = RiffColors.white.copy(alpha = RiffRedesignThisPc.findPlaceholderAlpha),
                            tracked = false,
                            maxLines = 1,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = RiffRedesignThisPc.subtitleStyle.copy(color = RiffColors.white),
                        cursorBrush = SolidColor(accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .riffTypingField()
                            .semantics { contentDescription = "Search this PC" }
                            .testTag("this_pc_search"),
                    )
                }
            }

            Spacer(Modifier.width(RiffRedesignThisPc.sortStartMargin))
            SortChip(
                label = sortLabel,
                onClick = onToggleSort,
                modifier = Modifier.testTag("this_pc_sort"),
            )
        }
    }
}

@Composable
private fun ThisPcTableHeader(stageWidth: androidx.compose.ui.unit.Dp) {
    val compact = stageWidth < RiffRedesignThisPc.compactTableBreakpoint
    val hideYearPlays = stageWidth < RiffRedesignThisPc.hideYearBreakpoint
    val headerColor = RiffColors.white.copy(alpha = RiffRedesignThisPc.colsTextAlpha)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(end = RiffRedesignThisPc.tableEndMargin)
            .height(RiffRedesignThisPc.colsHeight)
            .drawBehind {
                drawLine(
                    color = RiffColors.white.copy(alpha = RiffRedesignThisPc.colsBorderAlpha),
                    start = Offset(0f, size.height),
                    end = Offset(size.width, size.height),
                    strokeWidth = RiffRedesignShell.hairline.toPx(),
                )
            }
            .padding(horizontal = RiffRedesignThisPc.rowPadX),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignThisPc.rowGap),
    ) {
        Box(
            if (compact) Modifier.padding(start = RiffRedesignThisPc.colTitleStartPad).weight(1.3f)
            else Modifier.padding(start = RiffRedesignThisPc.colTitleStartPad).width(RiffRedesignThisPc.colTitleWidth),
        ) {
            RiffText("TITLE", style = RiffRedesignThisPc.colsHeaderStyle, color = headerColor, tracked = false)
        }
        Box(Modifier.weight(RiffRedesignShell.fullFraction)) {
            RiffText("ALBUM", style = RiffRedesignThisPc.colsHeaderStyle, color = headerColor, tracked = false)
        }
        Box(Modifier.width(RiffRedesignThisPc.colQualityWidth)) {
            RiffText("QUALITY", style = RiffRedesignThisPc.colsHeaderStyle, color = headerColor, tracked = false)
        }
        if (!hideYearPlays) {
            Box(Modifier.width(RiffRedesignThisPc.colYearWidth)) {
                RiffText("YEAR", style = RiffRedesignThisPc.colsHeaderStyle, color = headerColor, tracked = false)
            }
            Box(Modifier.width(RiffRedesignThisPc.colPlaysWidth), contentAlignment = Alignment.CenterEnd) {
                RiffText("PLAYS", style = RiffRedesignThisPc.colsHeaderStyle, color = headerColor, tracked = false)
            }
        }
        Box(Modifier.width(RiffRedesignThisPc.colTimeWidth), contentAlignment = Alignment.CenterEnd) {
            RiffText("TIME", style = RiffRedesignThisPc.colsHeaderStyle, color = headerColor, tracked = false)
        }
        Spacer(Modifier.width(RiffRedesignThisPc.colMenuWidth))
    }
}

@Composable
private fun ThisPcSongTableRow(
    index: Int,
    song: SongItem,
    meta: LocalTrackMetadata?,
    stageWidth: androidx.compose.ui.unit.Dp,
    isNow: Boolean,
    showTopDivider: Boolean,
    menuOpen: Boolean,
    onPlay: () -> Unit,
    onOpenMenu: (Rect) -> Unit,
) {
    val accent = LocalAccent.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val moreAt = rememberPlacedBounds()
    val compact = stageWidth < RiffRedesignThisPc.compactTableBreakpoint
    val hideYearPlays = stageWidth < RiffRedesignThisPc.hideYearBreakpoint
    val shape = RoundedCornerShape(RiffRedesignThisPc.rowCorner)
    val coverShape = RoundedCornerShape(RiffRedesignThisPc.coverCorner)
    val quality = remember(song, meta) { deriveLocalQuality(song, meta) }
    val cellColor = RiffColors.white.copy(alpha = RiffRedesignThisPc.rowCellAlpha)

    val rowBg = when {
        isNow -> RiffColors.white.copy(alpha = RiffRedesignThisPc.rowNowAlpha)
        hovered || menuOpen -> RiffColors.white.copy(alpha = RiffRedesignThisPc.rowHoverAlpha)
        else -> Color.Transparent
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(end = RiffRedesignThisPc.tableEndMargin)
            .height(RiffRedesignThisPc.rowHeight)
            .drawBehind {
                if (showTopDivider && !hovered && !menuOpen && !isNow) {
                    drawLine(
                        color = RiffColors.white.copy(alpha = RiffRedesignThisPc.rowDividerAlpha),
                        start = Offset(RiffRedesignThisPc.rowDividerStart.toPx(), 0f),
                        end = Offset(size.width - RiffRedesignThisPc.rowPadX.toPx(), 0f),
                        strokeWidth = RiffRedesignShell.hairline.toPx(),
                    )
                }
            }
            .clip(shape)
            .background(rowBg)
            .hoverable(interaction)
            .riffClickable(focusShape = shape, role = Role.Button, label = song.title, onClick = onPlay)
            .opensMenu(onOpenMenu)
            .padding(horizontal = RiffRedesignThisPc.rowPadX)
            .testTag("this_pc_row:$index"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignThisPc.rowGap),
    ) {
        Box(
            Modifier
                .size(RiffRedesignThisPc.coverSize)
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
                        .background(Color.Black.copy(alpha = RiffRedesignThisPc.hoverScrimAlpha)),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(RiffIcons.Play, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignThisPc.hoverPlayIcon))
                }
            }
        }
        Column(if (compact) Modifier.weight(1.3f) else Modifier.width(RiffRedesignThisPc.colTitleWidth)) {
            RiffText(
                text = song.title,
                style = if (isNow) RiffRedesignThisPc.rowTitleNowStyle else RiffRedesignThisPc.rowTitleStyle,
                color = if (isNow) accent else RiffColors.white,
                tracked = false,
                maxLines = 1,
            )
            RiffText(
                text = song.artist,
                style = RiffRedesignThisPc.rowArtistStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignThisPc.rowArtistAlpha),
                tracked = false,
                maxLines = 1,
            )
        }
        Box(Modifier.weight(RiffRedesignShell.fullFraction)) {
            RiffText(song.album, style = RiffRedesignThisPc.rowCellStyle, color = cellColor, tracked = false, maxLines = 1)
        }
        Box(Modifier.width(RiffRedesignThisPc.colQualityWidth), contentAlignment = Alignment.CenterStart) {
            quality?.let { (label, lossless) ->
                ThisPcQualityBadge(label = label, lossless = lossless, overCover = false)
            }
        }
        if (!hideYearPlays) {
            Box(Modifier.width(RiffRedesignThisPc.colYearWidth)) {
                meta?.year?.takeIf { it > 0 }?.let { yr ->
                    RiffText(yr.toString(), style = RiffRedesignThisPc.rowCellStyle, color = cellColor, tracked = false, maxLines = 1)
                }
            }
            Box(Modifier.width(RiffRedesignThisPc.colPlaysWidth), contentAlignment = Alignment.CenterEnd) {
                val playsText = when (val p = meta?.playCount) {
                    null -> ""
                    0 -> "\u2014"
                    else -> p.toString()
                }
                if (playsText.isNotEmpty()) {
                    RiffText(playsText, style = RiffRedesignThisPc.rowCellStyle, color = cellColor, tracked = false, maxLines = 1)
                }
            }
        }
        Box(Modifier.width(RiffRedesignThisPc.colTimeWidth), contentAlignment = Alignment.CenterEnd) {
            RiffText(formatDuration(song.durationMs), style = RiffRedesignThisPc.rowCellStyle, color = cellColor, tracked = false, maxLines = 1)
        }
        Box(
            Modifier
                .size(RiffRedesignThisPc.moreButtonSize)
                .clip(CircleShape)
                .background(if (menuOpen) RiffColors.white.copy(alpha = RiffRedesignThisPc.moreButtonOpenAlpha) else Color.Transparent)
                .placedBounds(moreAt)
                .riffClickable(
                    focusShape = CircleShape,
                    role = Role.Button,
                    label = "More for ${song.title}",
                ) { onOpenMenu(moreAt.inWindow()) }
                .testTag("this_pc_row_more:$index"),
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(
                icon = RiffIcons.More,
                tint = RiffColors.white.copy(alpha = RiffRedesignThisPc.moreButtonAlpha),
                modifier = Modifier.size(RiffRedesignThisPc.moreButtonIcon),
            )
        }
    }
}

@Composable
private fun ThisPcQualityBadge(
    label: String,
    lossless: Boolean,
    overCover: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(RiffRedesignThisPc.qualityCorner)
    val bg = when {
        overCover && lossless -> RiffRedesignThisPc.albumQualityHiBg
        overCover -> Color.Black.copy(alpha = RiffRedesignThisPc.albumQualityBgAlpha)
        lossless -> RiffRedesignColors.mint.copy(alpha = RiffRedesignThisPc.qualityHiBgAlpha)
        else -> RiffColors.white.copy(alpha = RiffRedesignThisPc.qualityBgAlpha)
    }
    val fg = if (lossless) RiffRedesignColors.mint else RiffColors.white.copy(alpha = RiffRedesignThisPc.qualityTextAlpha)
    Box(
        modifier
            .height(RiffRedesignThisPc.qualityHeight)
            .clip(shape)
            .background(bg)
            .padding(horizontal = RiffRedesignThisPc.qualityPadX),
        contentAlignment = Alignment.Center,
    ) {
        RiffText(
            text = label,
            style = RiffRedesignThisPc.qualityBadgeStyle,
            color = fg,
            tracked = false,
            maxLines = 1,
        )
    }
}

@Composable
private fun ThisPcAlbumCard(
    album: AlbumItem,
    year: Int,
    quality: Pair<String, Boolean>?,
    onClick: () -> Unit,
) {
    val coverShape = RoundedCornerShape(RiffRedesignThisPc.albumCoverCorner)
    val sub = listOfNotNull(album.artist.takeIf { it.isNotBlank() }, year.takeIf { it > 0 }?.toString())
        .joinToString(" \u00b7 ")
    Column(
        Modifier
            .fillMaxWidth()
            .riffClickable(focusShape = coverShape, role = Role.Button, label = album.title, onClick = onClick)
            .testTag("this_pc_album:${album.title}"),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(RiffRedesignShell.fullFraction)
                .clip(coverShape)
                .background(RiffPageColour.slot),
        ) {
            album.tracks.firstOrNull()?.let { track ->
                Box(Modifier.fillMaxSize().trackArtwork(track, requestPixels = 320))
            }
            quality?.let { (label, lossless) ->
                ThisPcQualityBadge(
                    label = label,
                    lossless = lossless,
                    overCover = true,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(RiffRedesignThisPc.albumQualityInset),
                )
            }
        }
        Spacer(Modifier.height(RiffRedesignThisPc.albumTitleTop))
        RiffText(album.title, style = RiffRedesignShell.rowTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1)
        if (sub.isNotBlank()) {
            Spacer(Modifier.height(RiffRedesignThisPc.albumSubTop))
            RiffText(
                text = sub,
                style = RiffRedesignShell.rowSubStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignThisPc.rowArtistAlpha),
                tracked = false,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ThisPcEmptyDropZone(
    onAddFolder: () -> Unit,
    onUseMusicFolder: () -> Unit,
) {
    val dropShape = RoundedCornerShape(RiffRedesignThisPc.dropCorner)
    val iconShape = RoundedCornerShape(RiffRedesignThisPc.dropIconCorner)
    val btnShape = RoundedCornerShape(RiffRedesignThisPc.dropButtonCorner)

    Spacer(Modifier.height(RiffRedesignThisPc.dropTop))
    Box(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignThisPc.dropHeight)
            .clip(dropShape)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            RiffRedesignColors.mint.copy(alpha = RiffRedesignThisPc.dropGlowAlpha),
                            Color.Transparent,
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.45f),
                        radius = maxOf(size.width, size.height) * 0.45f,
                    ),
                )
                val strokePx = RiffRedesignThisPc.dropStroke.toPx()
                val dashPx = RiffRedesignThisPc.dropDashLength.toPx()
                val gapPx = RiffRedesignThisPc.dropDashGap.toPx()
                val cr = CornerRadius(RiffRedesignThisPc.dropCorner.toPx())
                drawRoundRect(
                    color = RiffColors.white.copy(alpha = RiffRedesignThisPc.dropRimAlpha),
                    topLeft = Offset(strokePx / 2f, strokePx / 2f),
                    size = Size(size.width - strokePx, size.height - strokePx),
                    cornerRadius = cr,
                    style = Stroke(width = strokePx, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashPx, gapPx))),
                )
            }
            .testTag("this_pc_empty_drop"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = RiffRedesignThisPc.folderPadX),
        ) {
            Box(
                Modifier
                    .size(RiffRedesignThisPc.dropIconBox)
                    .clip(iconShape)
                    .background(RiffRedesignColors.mint.copy(alpha = RiffRedesignThisPc.folderMintBgAlpha)),
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(
                    icon = RiffIcons.Folder,
                    tint = RiffRedesignColors.mint,
                    modifier = Modifier.size(RiffRedesignThisPc.dropIconSize),
                )
            }
            Spacer(Modifier.height(RiffRedesignThisPc.dropHeadingTop))
            RiffText(
                text = "Bring your own music",
                style = RiffRedesignThisPc.dropHeadingStyle,
                color = RiffColors.white,
                tracked = false,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(RiffRedesignThisPc.dropBodyTop))
            RiffText(
                text = "Pick a folder of songs on this PC, or drop one here. Riff keeps watching it, so new songs turn up on their own.",
                style = RiffRedesignThisPc.dropBodyStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignThisPc.dropBodyAlpha),
                tracked = false,
                textAlign = TextAlign.Center,
                maxLines = 3,
                modifier = Modifier.widthIn(max = RiffRedesignThisPc.dropBodyMaxWidth),
            )
            Spacer(Modifier.height(RiffRedesignThisPc.dropActionsTop))
            Row(
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignThisPc.dropActionsGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier
                        .height(RiffRedesignThisPc.dropButtonHeight)
                        .clip(btnShape)
                        .background(RiffColors.white)
                        .riffClickable(focusShape = btnShape, role = Role.Button, label = "Add music folder", onClick = onAddFolder)
                        .padding(start = RiffRedesignThisPc.dropAddStartPad, end = RiffRedesignThisPc.dropAddEndPad)
                        .testTag("this_pc_empty_add_folder"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignThisPc.playGap),
                ) {
                    RiffIcon(RiffIcons.FolderPlus, tint = RiffColors.ink, modifier = Modifier.size(RiffRedesignThisPc.playIcon))
                    RiffText("Add music folder", style = RiffRedesignThisPc.dropButtonBoldStyle, color = RiffColors.ink, tracked = false)
                }
                Box(
                    Modifier
                        .height(RiffRedesignThisPc.dropButtonHeight)
                        .clip(btnShape)
                        .border(
                            RiffRedesignThisPc.dropGhostStroke,
                            RiffColors.white.copy(alpha = RiffRedesignThisPc.dropGhostRimAlpha),
                            btnShape,
                        )
                        .riffClickable(focusShape = btnShape, role = Role.Button, label = "Use my Music folder", onClick = onUseMusicFolder)
                        .padding(horizontal = RiffRedesignThisPc.dropGhostPadX)
                        .testTag("this_pc_use_music_folder"),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText("Use my Music folder", style = RiffRedesignThisPc.dropButtonGhostStyle, color = RiffColors.white, tracked = false)
                }
            }
            Spacer(Modifier.height(RiffRedesignThisPc.dropFormatsTop))
            RiffText(
                text = "MP3, AAC, FLAC, ALAC, WAV, OGG and Opus",
                style = RiffRedesignThisPc.folderSubStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignThisPc.dropFormatsAlpha),
                tracked = false,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ThisPcAzRail(
    activeLetter: String?,
    availableLetters: Set<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    Column(
        modifier = modifier
            .width(RiffRedesignThisPc.azWidth)
            .testTag("this_pc_az_rail"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RiffRedesignThisPc.azGap),
    ) {
        for (letter in AZ_RAIL_LETTERS) {
            val active = letter == activeLetter
            val available = letter in availableLetters
            Box(
                Modifier
                    .width(RiffRedesignThisPc.azWidth)
                    .height(RiffRedesignThisPc.azRowHeight)
                    .then(
                        if (available) {
                            Modifier.riffClickable(role = Role.Button, label = "Jump to $letter") { onSelect(letter) }
                        } else Modifier,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                RiffText(
                    text = letter,
                    style = RiffRedesignThisPc.azLetterStyle,
                    color = if (active) accent else RiffColors.white.copy(alpha = RiffRedesignThisPc.azMutedAlpha),
                    tracked = false,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ThisPcSongMenuPopup(
    song: SongItem,
    meta: LocalTrackMetadata?,
    anchor: Rect?,
    onDismiss: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onGoToAlbum: () -> Unit,
    onGoToArtist: () -> Unit,
    onShowInExplorer: () -> Unit,
    onFileDetails: () -> Unit,
    onHide: () -> Unit,
) {
    val density = LocalDensity.current
    val gapX = with(density) { RiffRedesignThisPc.menuOffsetFromMoreX.roundToPx() }
    val upY = with(density) { RiffRedesignThisPc.menuOffsetUpY.roundToPx() }
    val safeBottom = with(density) { RiffRedesignThisPc.menuBottomSafe.roundToPx() }
    val provider = remember(anchor, gapX, upY, safeBottom) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: androidx.compose.ui.unit.IntRect,
                windowSize: androidx.compose.ui.unit.IntSize,
                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                popupContentSize: androidx.compose.ui.unit.IntSize,
            ): androidx.compose.ui.unit.IntOffset {
                val a = anchor
                val x = if (a != null) {
                    (a.left.toInt() - popupContentSize.width - gapX).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                } else {
                    ((windowSize.width - popupContentSize.width) / 2).coerceAtLeast(0)
                }
                val y = if (a != null) {
                    minOf(a.top.toInt() - upY, windowSize.height - safeBottom - popupContentSize.height)
                        .coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
                } else {
                    ((windowSize.height - popupContentSize.height) / 2).coerceAtLeast(0)
                }
                return androidx.compose.ui.unit.IntOffset(x, y)
            }
        }
    }
    val shape = RoundedCornerShape(RiffRedesignThisPc.menuCorner)
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Column(
            Modifier
                .comesAndGoes(MENU_FROM_END)
                .width(RiffRedesignThisPc.menuWidth)
                .riffGlass(
                    role = RiffGlassRole.Popup,
                    shape = shape,
                    tint = RiffRedesignThisPc.menuSurface.copy(alpha = RiffRedesignThisPc.menuBgAlpha),
                    readPage = true,
                )
                .border(
                    RiffRedesignShell.hairline,
                    RiffColors.white.copy(alpha = RiffRedesignThisPc.menuRimAlpha),
                    shape,
                )
                .padding(vertical = RiffRedesignThisPc.menuPadY)
                .testTag("this_pc_song_menu"),
        ) {
            ThisPcMenuRow(RiffIcons.Queue, "Add to queue", onClick = onAddToQueue)
            ThisPcMenuRow(RiffIcons.ListBulleted, "Add to playlist", onClick = onAddToPlaylist)
            ThisPcMenuDivider()
            ThisPcMenuRow(RiffIcons.AlbumDisc, "Go to album", onClick = onGoToAlbum)
            ThisPcMenuRow(RiffIcons.Account, "Go to artist", onClick = onGoToArtist)
            ThisPcMenuDivider()
            ThisPcMenuRow(RiffIcons.Folder, "Show in Explorer", onClick = onShowInExplorer)
            ThisPcMenuRow(RiffIcons.Info, "File details", value = meta?.fileDetails, onClick = onFileDetails)
            ThisPcMenuDivider()
            ThisPcMenuRow(RiffIcons.EyeOff, "Hide from this page", destructive = true, onClick = onHide)
        }
    }
}

@Composable
private fun ThisPcMenuRow(
    icon: ImageVector,
    label: String,
    value: String? = null,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val fg = if (destructive) RiffRedesignColors.danger else RiffColors.white
    val iconTint = if (destructive) RiffRedesignColors.danger else RiffColors.white.copy(alpha = RiffRedesignThisPc.menuIconAlpha)
    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignThisPc.menuRowHeight)
            .riffClickable(role = Role.Button, label = label, onClick = onClick)
            .padding(horizontal = RiffRedesignThisPc.menuRowPadX),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignThisPc.menuRowGap),
    ) {
        RiffIcon(icon, tint = iconTint, modifier = Modifier.size(RiffRedesignThisPc.menuIcon))
        RiffText(
            text = label,
            style = RiffRedesignThisPc.menuItemStyle,
            color = fg,
            tracked = false,
            modifier = Modifier.weight(RiffRedesignShell.fullFraction),
        )
        if (!value.isNullOrBlank()) {
            RiffText(
                text = value,
                style = RiffRedesignThisPc.menuValueStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignThisPc.menuValueAlpha),
                tracked = false,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ThisPcMenuDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = RiffRedesignThisPc.menuDividerPadY)
            .height(RiffRedesignShell.hairline)
            .background(RiffColors.white.copy(alpha = RiffRedesignThisPc.menuDividerAlpha)),
    )
}

private fun openPathInExplorer(path: String) {
    if (path.isBlank() || path.startsWith("youtube:")) return
    runCatching {
        val file = File(path)
        if (file.isFile) {
            ProcessBuilder("explorer.exe", "/select,${file.absolutePath}").start()
        } else if (file.isDirectory) {
            ProcessBuilder("explorer.exe", file.absolutePath).start()
        }
    }
}

private fun formatPcInt(value: Int): String = NumberFormat.getIntegerInstance(Locale.US).format(value)

private fun formatPcBytes(bytes: Long): String {
    val mb = 1024.0 * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.1f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        else -> "$bytes B"
    }
}

/** N13: how the last scan of the music folders is going, and the files Riff could not read. */
@Composable
private fun ThisPcScanReport(status: String?, issues: List<Pair<String, String>>) {
    if (status == null && issues.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = RiffSpace.item).testTag("this_pc_scan_report"), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            status?.let { RiffText(it, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1) }
            if (issues.isNotEmpty()) RiffLink(if (open) "Hide the list" else counted(issues.size, "file") + " could not be read", { open = !open })
        }
        if (open) issues.take(SCAN_ISSUES_SHOWN).forEach { (path, reason) ->
            RiffText("${File(path).name}: $reason", style = RiffText.subtitle, color = RiffColors.muted, maxLines = 2)
        }
        if (open && issues.size > SCAN_ISSUES_SHOWN) RiffText("and ${issues.size - SCAN_ISSUES_SHOWN} more", style = RiffText.subtitle, color = RiffColors.muted)
    }
}

private const val SCAN_ISSUES_SHOWN = 20
