package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.musicglass.data.DownloadJob
import com.musicglass.data.DownloadState
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.swing.JFileChooser

/** R4.17: the phone's status words. */
internal fun downloadStatusWord(job: DownloadJob): String = when (job.state) {
    DownloadState.Queued, DownloadState.Resolving, DownloadState.Verifying ->
        if (job.total > 0) "Downloading ${job.bytes * 100 / job.total}%" else "Downloading"
    DownloadState.Transferring -> if (job.total > 0) "Downloading ${job.bytes * 100 / job.total}%" else "Downloading"
    DownloadState.Paused -> "Paused"
    DownloadState.Complete -> "Ready offline"
    DownloadState.Failed -> "Retry needed"
    DownloadState.Removing -> "Removing"
}

internal fun downloadSizeText(bytes: Long): String = when {
    bytes >= 1_073_741_824 -> String.format(Locale.US, "%.1f GB", bytes / 1_073_741_824.0)
    bytes >= 1_048_576 -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

/** The header line under Downloads: how many songs, their size and where they are kept. */
internal fun downloadsHeaderLine(songs: Int, bytes: Long, folder: String): String =
    listOf(counted(songs, "song"), downloadSizeText(bytes), folder).filter { it.isNotBlank() }.joinToString(" \u00b7 ")

internal enum class DownloadsKind(val label: String) {
    Songs("Songs"),
    Albums("Albums"),
    Playlists("Playlists"),
    Episodes("Episodes"),
}

private enum class DownloadsSort(val label: String) {
    Recent("Recently downloaded"),
    Title("Title A\u2013Z"),
    Largest("Largest first"),
}

/** A downloaded album, playlist, or episode collection card on the Downloads page. */
internal data class DownloadedCollectionCard(
    val id: String,
    val kind: DownloadsKind,
    val title: String,
    val subtitle: String,
    val coverSong: SongItem,
    val progressFraction: Float? = null, // null = all here; 0..1 = downloading
    val songs: List<SongItem> = emptyList(),
)

/** Optional metadata supplied by host state or deterministic offscreen fixtures. */
internal data class DownloadsExtraState(
    val playingTrackId: String = "",
    val initialKind: DownloadsKind = DownloadsKind.Songs,
    val initialMenuRowIndex: Int? = null,
    val undoRemovedTitle: String? = null,
    val arrivingSummary: String? = null,
    val arrivingDetailsByTrackId: Map<String, String> = emptyMap(),
    val downloadedDateByTrackId: Map<String, String> = emptyMap(),
    val collections: List<DownloadedCollectionCard> = emptyList(),
    val kindCounts: Map<DownloadsKind, Int> = emptyMap(),
    val summaryLine1: String? = null,
    val summaryLine2: String? = null,
    val coverGridSongs: List<SongItem> = emptyList(),
    val driveFreeText: String? = null,
    val driveUsedFraction: Float? = null,
)

/** Optional deterministic metadata override for offscreen gallery fixtures (null in production). */
internal val LocalDownloadsExtra = staticCompositionLocalOf<DownloadsExtraState?> { null }

private val MOVING_STATES = setOf(
    DownloadState.Transferring,
    DownloadState.Queued,
    DownloadState.Resolving,
    DownloadState.Verifying,
)

/**
 * Redesign v2 Downloads page (`docs/desktop/redesign-v2/13-downloads.html`, `LOCKED.md` "Downloads"):
 * - Split page (900 dp sticky left 3×3 cover pane in offline teal `#0f2a2a`, collapsing to stacked below 1100 dp).
 * - Left: 3×3 downloaded covers + shade, mint download badge, "Downloads" (56), "On this PC", totals, Shuffle / Play
 *   (wide white pill) / Change folder, and drive path + mint free-room meter.
 * - Right: collapsible glass "Arriving" card (progress rings, status words, Pause all, per-row pause/resume/retry),
 *   YouTube Music download kind pills (Songs, Albums, Playlists, Episodes), Search downloads, Sort chip, Songs table
 *   (Title, Album, Size, Downloaded, mint tick before artist) / 4-across Albums & Playlists grid, Song menu, Undo toast,
 *   and Empty state ("Nothing downloaded yet", Browse Home, 3 hints).
 */
@Composable
internal fun DownloadsStage(
    rows: List<DesktopDownloadItem>,
    pending: Pair<String, String>?,
    folder: String,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
    initialChip: String = "All",
    initialSearch: String = "",
    extra: DownloadsExtraState = DownloadsExtraState(),
) {
    val host = LocalDesktopHost.current
    val catalog = LocalDesktopCatalog.current
    val sidebarClearance = LocalSidebarClearance.current
    val effectiveExtra = LocalDownloadsExtra.current ?: extra
    val activeTrackId = effectiveExtra.playingTrackId.ifBlank {
        extra.playingTrackId.ifBlank {
            collectHostSlice("downloads_now", "") { it.currentTrack.id }
        }
    }

    var kind by remember(effectiveExtra.initialKind, initialChip) {
        mutableStateOf(
            when (initialChip) {
                "Albums" -> DownloadsKind.Albums
                "Playlists" -> DownloadsKind.Playlists
                "Episodes" -> DownloadsKind.Episodes
                else -> effectiveExtra.initialKind
            },
        )
    }
    var search by remember(initialSearch) { mutableStateOf(initialSearch) }
    var sort by remember { mutableStateOf(DownloadsSort.Recent) }
    // Not keyed on the rows: they change about once a megabyte while something downloads, which closed the open menu.
    var menuItem by remember(effectiveExtra.initialMenuRowIndex) { mutableStateOf<DesktopDownloadItem?>(null) }
    var playlistSong by remember { mutableStateOf<SongItem?>(null) }
    var menuAnchor by remember { mutableStateOf<Rect?>(null) }
    var headerMoreOpen by remember { mutableStateOf(false) }
    var confirmRemoveAll by remember { mutableStateOf(false) }
    var headerMoreAnchor by remember { mutableStateOf<Rect?>(null) }

    val base = remember(rows, pending) {
        rows.filter { (it.job.scope to it.job.trackId) != pending }
    }
    val removedTitle = remember(rows, pending, effectiveExtra.undoRemovedTitle) {
        effectiveExtra.undoRemovedTitle ?: pending?.let { p ->
            rows.firstOrNull { (it.job.scope to it.job.trackId) == p }?.song?.title
        }
    }
    val isEmpty = base.isEmpty() && effectiveExtra.collections.isEmpty()

    val moving = remember(base) { base.filter { it.job.state != DownloadState.Complete } }
    val readyAll = remember(base) { base.filter { it.job.state == DownloadState.Complete } }

    val filteredReady = remember(readyAll, search, sort) {
        val q = search.trim()
        val matching = if (q.isEmpty()) readyAll else readyAll.filter {
            it.song.title.contains(q, ignoreCase = true) ||
                it.song.artist.contains(q, ignoreCase = true) ||
                it.song.album.contains(q, ignoreCase = true)
        }
        when (sort) {
            DownloadsSort.Recent -> matching.sortedByDescending { it.job.updatedMs }
            DownloadsSort.Title -> matching.sortedBy { it.song.title.lowercase(Locale.ROOT) }
            DownloadsSort.Largest -> matching.sortedByDescending { it.job.bytes }
        }
    }

    val allAlbums = remember(readyAll, moving, effectiveExtra.collections) {
        val provided = effectiveExtra.collections.filter { it.kind == DownloadsKind.Albums }
        if (provided.isNotEmpty()) provided
        else buildDownloadedAlbumCards(readyAll, moving)
    }
    val allPlaylists = remember(effectiveExtra.collections, catalog.playlists, readyAll) {
        val provided = effectiveExtra.collections.filter { it.kind == DownloadsKind.Playlists }
        if (provided.isNotEmpty()) provided
        else buildDownloadedPlaylistCards(catalog.playlists, readyAll)
    }
    val allEpisodes = remember(effectiveExtra.collections) {
        effectiveExtra.collections.filter { it.kind == DownloadsKind.Episodes }
    }

    val filteredCollections = remember(kind, allAlbums, allPlaylists, allEpisodes, search, sort) {
        val list = when (kind) {
            DownloadsKind.Albums -> allAlbums
            DownloadsKind.Playlists -> allPlaylists
            DownloadsKind.Episodes -> allEpisodes
            DownloadsKind.Songs -> emptyList()
        }
        val q = search.trim()
        val matched = if (q.isEmpty()) list else list.filter {
            it.title.contains(q, ignoreCase = true) || it.subtitle.contains(q, ignoreCase = true)
        }
        when (sort) {
            DownloadsSort.Title -> matched.sortedBy { it.title.lowercase(Locale.ROOT) }
            else -> matched
        }
    }

    val songCount = effectiveExtra.kindCounts[DownloadsKind.Songs] ?: readyAll.size
    val albumCount = effectiveExtra.kindCounts[DownloadsKind.Albums] ?: allAlbums.size
    val playlistCount = effectiveExtra.kindCounts[DownloadsKind.Playlists] ?: allPlaylists.size
    val episodeCount = effectiveExtra.kindCounts[DownloadsKind.Episodes] ?: allEpisodes.size

    val summaryLine1 = remember(isEmpty, effectiveExtra.summaryLine1, songCount, albumCount, playlistCount, episodeCount) {
        if (isEmpty) "No songs yet"
        else effectiveExtra.summaryLine1 ?: buildList {
            if (songCount > 0) add(counted(songCount, "song"))
            if (albumCount > 0) add(counted(albumCount, "album"))
            if (playlistCount > 0) add(counted(playlistCount, "playlist"))
            if (episodeCount > 0) add(counted(episodeCount, "episode"))
            if (isEmpty()) add(counted(rows.size, "song"))
        }.joinToString(" \u00b7 ")
    }
    val summaryLine2 = remember(isEmpty, effectiveExtra.summaryLine2, base) {
        if (isEmpty) ""
        else effectiveExtra.summaryLine2 ?: run {
            val totalMs = base.sumOf { it.song.durationMs }
            val totalBytes = base.sumOf { it.job.bytes }
            listOf(formatHoursMinutes(totalMs), downloadSizeText(totalBytes))
                .filter { it.isNotBlank() }
                .joinToString(" \u00b7 ")
        }
    }

    val driveInfo = remember(folder, effectiveExtra.driveFreeText, effectiveExtra.driveUsedFraction) {
        resolveDriveSpace(folder, effectiveExtra.driveFreeText, effectiveExtra.driveUsedFraction)
    }

    val coverGridSongs = remember(effectiveExtra.coverGridSongs, readyAll, base) {
        val pool = when {
            effectiveExtra.coverGridSongs.isNotEmpty() -> effectiveExtra.coverGridSongs
            readyAll.isNotEmpty() -> readyAll.map { it.song }
            else -> base.map { it.song }
        }
        if (pool.isEmpty()) emptyList() else List(9) { idx -> pool[idx % pool.size] }
    }

    val chooseFolder: () -> Unit = {
        java.awt.EventQueue.invokeLater {
            val chooser = JFileChooser(folder)
            chooser.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                dispatch(DesktopCommand.SetDownloadFolder(chooser.selectedFile))
            }
        }
    }

    val playReadySongs: (Boolean) -> Unit = { shuffle ->
        val songs = readyAll.map { it.song }.ifEmpty { base.map { it.song } }
        if (songs.isNotEmpty()) {
            val list = if (shuffle) songs.shuffled() else songs
            dispatch(DesktopCommand.PlayCollection(list, 0))
        }
    }

    val listState = rememberLazyListState()

    // Support deterministic gallery menu capture on initialMenuRowIndex.
    LaunchedEffect(effectiveExtra.initialMenuRowIndex, filteredReady) {
        val idx = effectiveExtra.initialMenuRowIndex
        if (idx != null && idx in filteredReady.indices && menuItem == null) {
            menuItem = filteredReady[idx]
        }
    }

    LaunchedEffect(rows) {
        val open = menuItem?.job ?: return@LaunchedEffect
        if (rows.none { it.job.scope == open.scope && it.job.trackId == open.trackId }) menuItem = null
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .downloadsToneBackground()
            .testTag("downloads_stage"),
    ) {
        val stacked = maxWidth < RiffRedesignDownloads.stackBreakpoint
        val coverPaneWidth = when {
            maxWidth >= RiffRedesignDownloads.wideBreakpoint -> RiffRedesignDownloads.coverWidth
            else -> maxWidth * RiffRedesignDownloads.mediumCoverFraction
        }
        val leftInset = maxOf(sidebarClearance, RiffRedesignDownloads.leftContentStart)

        if (!stacked) {
            // Fixed left cover pane (900 dp on 1920 wide).
            DownloadsCoverPane(
                coverSongs = coverGridSongs,
                empty = isEmpty,
                summaryLine1 = summaryLine1,
                summaryLine2 = summaryLine2,
                folder = folder,
                driveInfo = driveInfo,
                leftInset = if (maxWidth >= RiffRedesignDownloads.wideBreakpoint) RiffRedesignDownloads.leftContentStart else sidebarClearance,
                compactWidth = maxWidth < RiffRedesignDownloads.wideBreakpoint,
                onShuffle = { playReadySongs(true) },
                onPlay = { playReadySongs(false) },
                onChangeFolder = chooseFolder,
                onMore = { anchor ->
                    headerMoreAnchor = anchor
                    headerMoreOpen = true
                },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .width(coverPaneWidth)
                    .fillMaxHeight(),
            )

            // Right scrollable pane (starts at 940 dp on 1920 wide, ends 40 dp from right edge).
            val sideStartPad = coverPaneWidth + RiffRedesignDownloads.sideGap
            val sideWidth = (maxWidth - sideStartPad - RiffRedesignShell.edge).coerceAtLeast(RiffRedesignDownloads.compactTableBreakpoint)
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(start = sideStartPad, end = RiffRedesignShell.edge),
            ) {
                DownloadsRightPane(
                    listState = listState,
                    isEmpty = isEmpty,
                    moving = moving,
                    filteredReady = filteredReady,
                    filteredCollections = filteredCollections,
                    kind = kind,
                    songCount = songCount,
                    albumCount = albumCount,
                    playlistCount = playlistCount,
                    episodeCount = episodeCount,
                    search = search,
                    sort = sort,
                    activeTrackId = activeTrackId,
                    openMenuTrackKey = menuItem?.let { it.job.scope to it.job.trackId },
                    initialMenuRowIndex = effectiveExtra.initialMenuRowIndex,
                    sideWidth = sideWidth,
                    extra = effectiveExtra,
                    onKindSelect = { kind = it },
                    onSearchChange = { search = it },
                    onToggleSort = {
                        val entries = DownloadsSort.entries
                        sort = entries[(entries.indexOf(sort) + 1) % entries.size]
                    },
                    onClearFilters = { search = ""; kind = DownloadsKind.Songs },
                    onBrowseHome = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Home)) },
                    onPlaySongAt = { idx ->
                        val songs = filteredReady.map { it.song }
                        if (idx in songs.indices) dispatch(DesktopCommand.PlayCollection(songs, idx))
                    },
                    onPlayCollection = { card ->
                        if (card.songs.isNotEmpty()) dispatch(DesktopCommand.PlayCollection(card.songs, 0))
                        else dispatch(DesktopCommand.PlayTrack(card.coverSong))
                    },
                    onOpenRowMenu = { item, anchor ->
                        menuAnchor = anchor
                        menuItem = item
                    },
                    onCaptureInitialAnchor = { anchor ->
                        if (menuAnchor == null) menuAnchor = anchor
                    },
                    dispatch = dispatch,
                )

                // Undo toast centred over the right pane, above the player bar.
                if (removedTitle != null && (pending != null || effectiveExtra.undoRemovedTitle != null)) {
                    DownloadsUndoToast(
                        removedTitle = removedTitle,
                        onUndo = { dispatch(DesktopCommand.UndoDownloadRemoval) },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = RiffRedesignDownloads.toastBottom),
                    )
                }
            }
        } else {
            // Narrow window (< 1100 dp): stacked hero over list, zero clipping.
            val stackedSideWidth = (maxWidth - sidebarClearance - RiffRedesignShell.edge)
            Box(Modifier.fillMaxSize()) {
                RiffLazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = RiffRedesignDownloads.listBottomClearance),
                ) {
                    item(key = "stacked-cover") {
                        DownloadsCoverPane(
                            coverSongs = coverGridSongs,
                            empty = isEmpty,
                            summaryLine1 = summaryLine1,
                            summaryLine2 = summaryLine2,
                            folder = folder,
                            driveInfo = driveInfo,
                            leftInset = leftInset,
                            stacked = true,
                            onShuffle = { playReadySongs(true) },
                            onPlay = { playReadySongs(false) },
                            onChangeFolder = chooseFolder,
                            onMore = { anchor ->
                                headerMoreAnchor = anchor
                                headerMoreOpen = true
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(RiffRedesignDownloads.stackedCoverHeight),
                        )
                    }
                    item(key = "stacked-body") {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = sidebarClearance,
                                    end = RiffRedesignShell.edge,
                                    top = RiffRedesignDownloads.stackedSidePadTop,
                                ),
                        ) {
                            DownloadsStackedBody(
                                isEmpty = isEmpty,
                                moving = moving,
                                filteredReady = filteredReady,
                                filteredCollections = filteredCollections,
                                kind = kind,
                                songCount = songCount,
                                albumCount = albumCount,
                                playlistCount = playlistCount,
                                episodeCount = episodeCount,
                                search = search,
                                sort = sort,
                                activeTrackId = activeTrackId,
                                openMenuTrackKey = menuItem?.let { it.job.scope to it.job.trackId },
                                sideWidth = stackedSideWidth,
                                extra = effectiveExtra,
                                onKindSelect = { kind = it },
                                onSearchChange = { search = it },
                                onToggleSort = {
                                    val entries = DownloadsSort.entries
                                    sort = entries[(entries.indexOf(sort) + 1) % entries.size]
                                },
                                onClearFilters = { search = ""; kind = DownloadsKind.Songs },
                                onBrowseHome = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Home)) },
                                onPlaySongAt = { idx ->
                                    val songs = filteredReady.map { it.song }
                                    if (idx in songs.indices) dispatch(DesktopCommand.PlayCollection(songs, idx))
                                },
                                onPlayCollection = { card ->
                                    if (card.songs.isNotEmpty()) dispatch(DesktopCommand.PlayCollection(card.songs, 0))
                                    else dispatch(DesktopCommand.PlayTrack(card.coverSong))
                                },
                                onOpenRowMenu = { item, anchor ->
                                    menuAnchor = anchor
                                    menuItem = item
                                },
                                dispatch = dispatch,
                            )
                        }
                    }
                }
                if (removedTitle != null && (pending != null || effectiveExtra.undoRemovedTitle != null)) {
                    DownloadsUndoToast(
                        removedTitle = removedTitle,
                        onUndo = { dispatch(DesktopCommand.UndoDownloadRemoval) },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = RiffRedesignDownloads.toastBottom),
                    )
                }
            }
        }

        // Song context menu (13-downloads.html .dimmer + .menu).
        val activeMenu = menuItem
        if (activeMenu != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = RiffRedesignDownloads.menuDimmerAlpha))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { menuItem = null },
                    )
                    .testTag("downloads_menu_dimmer"),
            )
            DownloadsSongMenuPopup(
                item = activeMenu,
                anchor = menuAnchor,
                folder = folder,
                onDismiss = { menuItem = null },
                onPlayNext = {
                    menuItem = null
                    dispatch(DesktopCommand.AddTrackToQueue(activeMenu.song))
                },
                onAddToQueue = {
                    menuItem = null
                    dispatch(DesktopCommand.AddTrackToQueue(activeMenu.song))
                },
                onAddToPlaylist = {
                    menuItem = null
                    playlistSong = activeMenu.song
                },
                onGoToAlbum = {
                    menuItem = null
                    dispatch(DesktopCommand.OpenSongAlbum(activeMenu.song))
                },
                onGoToArtist = {
                    menuItem = null
                    dispatch(DesktopCommand.OpenSongArtist(activeMenu.song))
                },
                onShowInFolder = {
                    menuItem = null
                    val target = activeMenu.song.playbackSource.takeIf { File(it).exists() } ?: folder
                    openFolderInExplorer(target)
                },
                onRemoveDownload = {
                    menuItem = null
                    dispatch(DesktopCommand.RemoveDownload(activeMenu.job.scope, activeMenu.job.trackId))
                },
            )
        }

        playlistSong?.let { song -> PlaylistChooser(song, { playlistSong = null }, dispatch) }

        // Cover header More popup (.cmore).
        if (headerMoreOpen) {
            val allPaused = moving.isNotEmpty() && moving.all { it.job.state == DownloadState.Paused || it.job.state == DownloadState.Failed }
            val actions = buildList {
                add(MenuAction("change-folder", "Change download folder", RiffIcons.Folder, run = chooseFolder))
                if (moving.isNotEmpty()) {
                    add(
                        MenuAction(
                            "pause-resume-all",
                            if (allPaused) "Resume all downloads" else "Pause all downloads",
                            if (allPaused) RiffIcons.Play else RiffIcons.Pause,
                        ) {
                            moving.forEach { dispatch(DesktopCommand.PauseDownload(it.job.scope, it.job.trackId, !allPaused)) }
                        },
                    )
                }
                add(MenuAction("open-folder", "Show folder in Explorer", RiffIcons.Folder) { openFolderInExplorer(folder) })
                if (base.isNotEmpty()) add(MenuAction("remove-all", "Remove all downloads", RiffIcons.Trash) { confirmRemoveAll = true })
            }
            RiffMenuPopup(actions, buttonAnchor = headerMoreAnchor, expanded = true, onDismiss = { headerMoreOpen = false })
        }
        if (confirmRemoveAll) {
            val count = base.size
            RiffGlassDialog(
                "Remove all downloads?",
                "$count ${if (count == 1) "song" else "songs"} will be deleted from this PC. They stay in your library and can be downloaded again.",
                "Remove all",
                style = DialogStyle.Destructive,
                onConfirm = { confirmRemoveAll = false; dispatch(DesktopCommand.RemoveAllDownloads) },
                onDismiss = { confirmRemoveAll = false },
            )
        }
    }
}

private fun Modifier.downloadsToneBackground(): Modifier = this.drawBehind {
    drawRect(RiffRedesignDownloads.tone)
    val rx = size.width * 0.60f
    val ry = size.height * 0.70f
    val maxR = maxOf(rx, ry).coerceAtLeast(1f)
    val pivot = Offset(size.width * 0.85f, 0f)
    scale(scaleX = rx / maxR, scaleY = ry / maxR, pivot = pivot) {
        drawCircle(
            brush = Brush.radialGradient(
                0f to RiffRedesignColors.mint.copy(alpha = RiffRedesignDownloads.toneGlowAlpha),
                0.70f to Color.Transparent,
                1f to Color.Transparent,
                center = pivot,
                radius = maxR,
            ),
            radius = maxR,
            center = pivot,
        )
    }
}

@Composable
private fun DownloadsCoverPane(
    coverSongs: List<SongItem>,
    empty: Boolean,
    summaryLine1: String,
    summaryLine2: String,
    folder: String,
    driveInfo: DriveSpaceInfo?,
    leftInset: androidx.compose.ui.unit.Dp,
    onShuffle: () -> Unit,
    onPlay: () -> Unit,
    onChangeFolder: () -> Unit,
    onMore: (Rect) -> Unit,
    modifier: Modifier = Modifier,
    stacked: Boolean = false,
    compactWidth: Boolean = false,
) {
    var moreAnchor by remember { mutableStateOf(Rect.Zero) }
    val badgeShape = CircleShape
    val roundShape = CircleShape
    val playShape = RoundedCornerShape(RiffRedesignDownloads.playCorner)
    val meterShape = RoundedCornerShape(RiffRedesignDownloads.meterCorner)

    Box(modifier = modifier.testTag("downloads_cover_pane")) {
        // 3x3 mosaic of downloaded covers (or 3x3 subtle ghost cells when empty).
        Column(Modifier.fillMaxSize()) {
            for (r in 0 until 3) {
                Row(Modifier.fillMaxWidth().weight(RiffRedesignShell.fullFraction)) {
                    for (c in 0 until 3) {
                        val idx = r * 3 + c
                        val song = coverSongs.getOrNull(idx)
                        if (empty || song == null) {
                            Box(
                                Modifier
                                    .fillMaxHeight()
                                    .weight(RiffRedesignShell.fullFraction)
                                    .background(RiffColors.white.copy(alpha = RiffRedesignDownloads.ghostCellAlpha)),
                            )
                        } else {
                            Box(
                                Modifier
                                    .fillMaxHeight()
                                    .weight(RiffRedesignShell.fullFraction)
                                    .trackArtwork(song, requestPixels = 360),
                            )
                        }
                    }
                }
            }
        }

        // Two-layer shade fading into #0f2a2a right and bottom (13-downloads.html .cover .shade).
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.00f to Color.Black.copy(alpha = RiffRedesignDownloads.shadeTopBlackAlpha),
                            0.26f to Color.Transparent,
                            0.48f to RiffRedesignDownloads.tone.copy(alpha = RiffRedesignDownloads.shadeMidToneAlpha),
                            0.78f to RiffRedesignDownloads.tone,
                            1.00f to RiffRedesignDownloads.tone,
                        ),
                    )
                    if (!stacked) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0.50f to Color.Transparent,
                                0.97f to RiffRedesignDownloads.tone,
                                1.00f to RiffRedesignDownloads.tone,
                            ),
                        )
                    }
                },
        )

        // Top-right round glass More button (.cmore: left 812 = end 40 on 900 cover, top 34, 48x48).
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = RiffRedesignDownloads.cmoreTop, end = RiffRedesignDownloads.cmoreEnd)
                .size(RiffRedesignDownloads.cmoreSize)
                .onGloballyPositioned { moreAnchor = it.boundsInWindow() }
                .riffGlass(
                    role = RiffGlassRole.Chip,
                    shape = CircleShape,
                    tint = RiffColors.white.copy(alpha = RiffRedesignDownloads.roundBgAlpha),
                    readPage = false,
                )
                .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignDownloads.menuRimAlpha), CircleShape)
                .riffClickable(focusShape = CircleShape, role = Role.Button, label = "More download options") {
                    onMore(moreAnchor)
                }
                .testTag("downloads_cover_more"),
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(RiffIcons.More, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignDownloads.cmoreIcon))
        }

        // Titles block (.titles: left 140, right 60, bottom 250 on full height).
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(
                    start = leftInset,
                    end = RiffRedesignDownloads.leftContentEnd,
                    bottom = if (stacked) RiffRedesignDownloads.actionsBottom else RiffRedesignDownloads.titlesBottom,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(RiffRedesignDownloads.badgeSize)
                    .clip(badgeShape)
                    .background(RiffRedesignColors.mint.copy(alpha = RiffRedesignDownloads.badgeBgAlpha))
                    .border(
                        RiffRedesignShell.hairline,
                        RiffRedesignColors.mint.copy(alpha = RiffRedesignDownloads.badgeRimAlpha),
                        badgeShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(
                    icon = RiffIcons.Download,
                    tint = RiffRedesignColors.mint,
                    modifier = Modifier.size(RiffRedesignDownloads.badgeIcon),
                )
            }
            Spacer(Modifier.height(RiffRedesignDownloads.badgeBottom))
            RiffText(
                text = "Downloads",
                style = RiffRedesignDownloads.coverTitleStyle,
                color = RiffColors.white,
                tracked = false,
                isPageTitle = true,
                textAlign = TextAlign.Center,
                modifier = Modifier.pageTitleFocus(),
            )
            Spacer(Modifier.height(RiffRedesignDownloads.artistTop))
            RiffText(
                text = "On this PC",
                style = RiffRedesignDownloads.coverSubheadStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignDownloads.artistAlpha),
                tracked = false,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(RiffRedesignDownloads.lineTop))
            RiffText(
                text = summaryLine1,
                style = RiffRedesignDownloads.coverLineStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignDownloads.lineAlpha),
                tracked = false,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.testTag("downloads_summary_line1"),
            )
            if (summaryLine2.isNotBlank()) {
                Spacer(Modifier.height(RiffRedesignDownloads.line2Top))
                RiffText(
                    text = summaryLine2,
                    style = RiffRedesignDownloads.coverLineStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignDownloads.lineAlpha),
                    tracked = false,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.testTag("downloads_summary_line2"),
                )
            }
        }

        // Actions row (non-empty only: .actions bottom 160, Shuffle 56 + Play 300x60 + Change folder 56).
        if (!empty) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(
                        start = leftInset,
                        end = RiffRedesignDownloads.leftContentEnd,
                        bottom = if (stacked) RiffRedesignDownloads.badgeSize else RiffRedesignDownloads.actionsBottom,
                    ),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.actionsGap, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(RiffRedesignDownloads.roundSize)
                        .clip(roundShape)
                        .background(RiffColors.white.copy(alpha = RiffRedesignDownloads.roundBgAlpha))
                        .border(
                            RiffRedesignShell.hairline,
                            RiffColors.white.copy(alpha = RiffRedesignDownloads.roundRimAlpha),
                            roundShape,
                        )
                        .riffClickable(focusShape = roundShape, role = Role.Button, label = "Shuffle downloads", onClick = onShuffle)
                        .testTag("downloads_shuffle"),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(RiffIcons.Shuffle, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignDownloads.roundIcon))
                }

                Row(
                    Modifier
                        .width(if (stacked || compactWidth) RiffRedesignDownloads.playMediumWidth else RiffRedesignDownloads.playWidth)
                        .height(RiffRedesignDownloads.playHeight)
                        .clip(playShape)
                        .background(RiffColors.white)
                        .riffClickable(focusShape = playShape, role = Role.Button, label = "Play downloads", onClick = onPlay)
                        .testTag("downloads_play"),
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.playGap, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RiffIcon(RiffIcons.Play, tint = RiffRedesignDownloads.tone, modifier = Modifier.size(RiffRedesignDownloads.playIcon))
                    RiffText("Play", style = RiffRedesignDownloads.playLabelStyle, color = RiffRedesignDownloads.tone, tracked = false)
                }

                Box(
                    Modifier
                        .size(RiffRedesignDownloads.roundSize)
                        .clip(roundShape)
                        .background(RiffColors.white.copy(alpha = RiffRedesignDownloads.roundBgAlpha))
                        .border(
                            RiffRedesignShell.hairline,
                            RiffColors.white.copy(alpha = RiffRedesignDownloads.roundRimAlpha),
                            roundShape,
                        )
                        .riffClickable(focusShape = roundShape, role = Role.Button, label = "Change folder", onClick = onChangeFolder)
                        .testTag("downloads_change_folder"),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(RiffIcons.Folder, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignDownloads.roundIcon))
                }
            }
        }

        // Drive bar (.drive: bottom 116, folder path · meter · free room [· Change when empty]).
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(
                    start = leftInset,
                    end = RiffRedesignDownloads.leftContentEnd,
                    bottom = if (stacked) RiffRedesignDownloads.cardTitleTop else RiffRedesignDownloads.driveBottom,
                )
                .testTag("downloads_drive"),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.driveGap, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.driveFolderGap),
            ) {
                RiffIcon(RiffIcons.Folder, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignDownloads.driveFolderIcon))
                RiffText(
                    text = folder,
                    style = RiffRedesignDownloads.driveBoldStyle,
                    color = RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                )
            }
            if (driveInfo != null) {
                RiffText("\u00b7", style = RiffRedesignDownloads.driveStyle, color = RiffColors.white.copy(alpha = RiffRedesignDownloads.driveTextAlpha), tracked = false)
                Box(
                    Modifier
                        .width(RiffRedesignDownloads.meterWidth)
                        .height(RiffRedesignDownloads.meterHeight)
                        .clip(meterShape)
                        .background(RiffColors.white.copy(alpha = RiffRedesignDownloads.meterTrackAlpha)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(driveInfo.usedFraction.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(RiffRedesignColors.mint),
                    )
                }
                RiffText(
                    text = driveInfo.freeLabel,
                    style = RiffRedesignDownloads.driveStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignDownloads.driveTextAlpha),
                    tracked = false,
                    maxLines = 1,
                )
            }
            if (empty) {
                RiffText("\u00b7", style = RiffRedesignDownloads.driveStyle, color = RiffColors.white.copy(alpha = RiffRedesignDownloads.driveTextAlpha), tracked = false)
                Box(
                    Modifier
                        .clickable(role = Role.Button, onClickLabel = "Change folder", onClick = onChangeFolder)
                        .semantics { contentDescription = "Change folder" }
                        .testTag("downloads_empty_change_folder"),
                ) {
                    RiffText(
                        text = "Change",
                        style = RiffRedesignDownloads.driveBoldStyle.copy(textDecoration = TextDecoration.Underline),
                        color = RiffColors.white,
                        tracked = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadsRightPane(
    listState: LazyListState,
    isEmpty: Boolean,
    moving: List<DesktopDownloadItem>,
    filteredReady: List<DesktopDownloadItem>,
    filteredCollections: List<DownloadedCollectionCard>,
    kind: DownloadsKind,
    songCount: Int,
    albumCount: Int,
    playlistCount: Int,
    episodeCount: Int,
    search: String,
    sort: DownloadsSort,
    activeTrackId: String,
    openMenuTrackKey: Pair<String, String>?,
    initialMenuRowIndex: Int?,
    sideWidth: androidx.compose.ui.unit.Dp,
    extra: DownloadsExtraState,
    onKindSelect: (DownloadsKind) -> Unit,
    onSearchChange: (String) -> Unit,
    onToggleSort: () -> Unit,
    onClearFilters: () -> Unit,
    onBrowseHome: () -> Unit,
    onPlaySongAt: (Int) -> Unit,
    onPlayCollection: (DownloadedCollectionCard) -> Unit,
    onOpenRowMenu: (DesktopDownloadItem, Rect) -> Unit,
    onCaptureInitialAnchor: (Rect) -> Unit,
    dispatch: HostCommandSink,
) {
    if (isEmpty) {
        DownloadsEmptySide(
            onBrowseHome = onBrowseHome,
            compact = false,
        )
        return
    }

    val cols = when {
        sideWidth < RiffRedesignDownloads.compactTableBreakpoint -> RiffRedesignDownloads.gridColsCompact
        sideWidth < RiffRedesignDownloads.coverWidth -> RiffRedesignDownloads.gridColsMedium
        else -> RiffRedesignDownloads.gridColsWide
    }

    RiffLazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag("downloads_side_list"),
        contentPadding = PaddingValues(bottom = RiffRedesignDownloads.listBottomClearance),
    ) {
        if (moving.isNotEmpty()) {
            item(key = "arriving") {
                Spacer(Modifier.height(RiffRedesignDownloads.arrivingTop))
                DownloadsArrivingCard(
                    moving = moving,
                    summaryOverride = extra.arrivingSummary,
                    detailsByTrackId = extra.arrivingDetailsByTrackId,
                    compact = sideWidth < RiffRedesignDownloads.compactTableBreakpoint,
                    dispatch = dispatch,
                    onOpenRowMenu = onOpenRowMenu,
                )
            }
        } else {
            item(key = "top-space") {
                Spacer(Modifier.height(RiffRedesignDownloads.arrivingTop))
            }
        }

        item(key = "kinds") {
            Spacer(Modifier.height(if (moving.isNotEmpty()) RiffRedesignDownloads.kindsTop else RiffDesktop.zero))
            DownloadsKindPills(
                selected = kind,
                songCount = songCount,
                albumCount = albumCount,
                playlistCount = playlistCount,
                episodeCount = episodeCount,
                onSelect = onKindSelect,
            )
        }

        item(key = "tools") {
            Spacer(Modifier.height(RiffRedesignDownloads.toolsTop))
            DownloadsToolsRow(
                search = search,
                sortLabel = sort.label,
                onSearchChange = onSearchChange,
                onToggleSort = onToggleSort,
            )
            Spacer(Modifier.height(RiffRedesignDownloads.toolsBottom))
        }

        if (kind == DownloadsKind.Songs) {
            if (filteredReady.isNotEmpty()) {
                item(key = "cols") {
                    DownloadsTableHeader(compact = sideWidth < RiffRedesignDownloads.compactTableBreakpoint)
                }
                itemsIndexed(filteredReady, key = { _, item -> "r:${item.job.scope}:${item.job.trackId}" }) { index, item ->
                    val isNow = item.song.id == activeTrackId
                    val prevIsNow = index > 0 && filteredReady[index - 1].song.id == activeTrackId
                    val isMenuOpen = openMenuTrackKey == (item.job.scope to item.job.trackId)
                    val dateLabel = extra.downloadedDateByTrackId[item.job.trackId]
                        ?: formatDownloadedDate(item.job.updatedMs)
                    DownloadsSongRow(
                        index = index,
                        item = item,
                        dateLabel = dateLabel,
                        isNow = isNow,
                        showTopDivider = !isNow && !prevIsNow,
                        menuOpen = isMenuOpen,
                        captureInitialAnchor = initialMenuRowIndex == index,
                        compact = sideWidth < RiffRedesignDownloads.compactTableBreakpoint,
                        onPlay = { onPlaySongAt(index) },
                        onOpenMenu = { anchor -> onOpenRowMenu(item, anchor) },
                        onInitialAnchor = onCaptureInitialAnchor,
                    )
                }
            } else {
                item(key = "no-match") {
                    DownloadsNoMatchState(search = search, kind = kind, onClear = onClearFilters)
                }
            }
        } else {
            if (filteredCollections.isNotEmpty()) {
                val chunked = filteredCollections.chunked(cols)
                item(key = "grid-spacer") { Spacer(Modifier.height(RiffRedesignDownloads.gridTop)) }
                itemsIndexed(chunked, key = { rIdx, _ -> "grid-$kind-$rIdx" }) { rIdx, rowCards ->
                    if (rIdx > 0) Spacer(Modifier.height(RiffRedesignDownloads.gridRowGap))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.gridColGap),
                    ) {
                        for (cIdx in 0 until cols) {
                            val card = rowCards.getOrNull(cIdx)
                            if (card != null) {
                                DownloadsCollectionCard(
                                    card = card,
                                    onClick = { onPlayCollection(card) },
                                    modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                                )
                            } else {
                                Spacer(Modifier.weight(RiffRedesignShell.fullFraction))
                            }
                        }
                    }
                }
            } else {
                item(key = "no-match-kind") {
                    DownloadsNoMatchState(search = search, kind = kind, onClear = onClearFilters)
                }
            }
        }
    }
}

@Composable
private fun DownloadsStackedBody(
    isEmpty: Boolean,
    moving: List<DesktopDownloadItem>,
    filteredReady: List<DesktopDownloadItem>,
    filteredCollections: List<DownloadedCollectionCard>,
    kind: DownloadsKind,
    songCount: Int,
    albumCount: Int,
    playlistCount: Int,
    episodeCount: Int,
    search: String,
    sort: DownloadsSort,
    activeTrackId: String,
    openMenuTrackKey: Pair<String, String>?,
    sideWidth: androidx.compose.ui.unit.Dp,
    extra: DownloadsExtraState,
    onKindSelect: (DownloadsKind) -> Unit,
    onSearchChange: (String) -> Unit,
    onToggleSort: () -> Unit,
    onClearFilters: () -> Unit,
    onBrowseHome: () -> Unit,
    onPlaySongAt: (Int) -> Unit,
    onPlayCollection: (DownloadedCollectionCard) -> Unit,
    onOpenRowMenu: (DesktopDownloadItem, Rect) -> Unit,
    dispatch: HostCommandSink,
) {
    if (isEmpty) {
        DownloadsEmptySide(onBrowseHome = onBrowseHome, compact = true)
        return
    }
    Column(Modifier.fillMaxWidth()) {
        if (moving.isNotEmpty()) {
            DownloadsArrivingCard(
                moving = moving,
                summaryOverride = extra.arrivingSummary,
                detailsByTrackId = extra.arrivingDetailsByTrackId,
                compact = true,
                dispatch = dispatch,
                onOpenRowMenu = onOpenRowMenu,
            )
            Spacer(Modifier.height(RiffRedesignDownloads.kindsTop))
        }
        DownloadsKindPills(
            selected = kind,
            songCount = songCount,
            albumCount = albumCount,
            playlistCount = playlistCount,
            episodeCount = episodeCount,
            onSelect = onKindSelect,
        )
        Spacer(Modifier.height(RiffRedesignDownloads.toolsTop))
        DownloadsToolsRow(
            search = search,
            sortLabel = sort.label,
            onSearchChange = onSearchChange,
            onToggleSort = onToggleSort,
        )
        Spacer(Modifier.height(RiffRedesignDownloads.toolsBottom))
        if (kind == DownloadsKind.Songs) {
            if (filteredReady.isNotEmpty()) {
                DownloadsTableHeader(compact = true)
                filteredReady.forEachIndexed { index, item ->
                    val isNow = item.song.id == activeTrackId
                    val prevIsNow = index > 0 && filteredReady[index - 1].song.id == activeTrackId
                    DownloadsSongRow(
                        index = index,
                        item = item,
                        dateLabel = extra.downloadedDateByTrackId[item.job.trackId] ?: formatDownloadedDate(item.job.updatedMs),
                        isNow = isNow,
                        showTopDivider = !isNow && !prevIsNow,
                        menuOpen = openMenuTrackKey == (item.job.scope to item.job.trackId),
                        captureInitialAnchor = false,
                        compact = true,
                        onPlay = { onPlaySongAt(index) },
                        onOpenMenu = { anchor -> onOpenRowMenu(item, anchor) },
                        onInitialAnchor = {},
                    )
                }
            } else {
                DownloadsNoMatchState(search = search, kind = kind, onClear = onClearFilters)
            }
        } else {
            val cols = if (sideWidth < RiffRedesignDownloads.compactTableBreakpoint) RiffRedesignDownloads.gridColsCompact else RiffRedesignDownloads.gridColsMedium
            if (filteredCollections.isNotEmpty()) {
                Spacer(Modifier.height(RiffRedesignDownloads.gridTop))
                filteredCollections.chunked(cols).forEachIndexed { rIdx, rowCards ->
                    if (rIdx > 0) Spacer(Modifier.height(RiffRedesignDownloads.gridRowGap))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.gridColGap)) {
                        for (cIdx in 0 until cols) {
                            val card = rowCards.getOrNull(cIdx)
                            if (card != null) {
                                DownloadsCollectionCard(card, { onPlayCollection(card) }, Modifier.weight(RiffRedesignShell.fullFraction))
                            } else {
                                Spacer(Modifier.weight(RiffRedesignShell.fullFraction))
                            }
                        }
                    }
                }
            } else {
                DownloadsNoMatchState(search = search, kind = kind, onClear = onClearFilters)
            }
        }
    }
}

@Composable
private fun DownloadsArrivingCard(
    moving: List<DesktopDownloadItem>,
    summaryOverride: String?,
    detailsByTrackId: Map<String, String>,
    compact: Boolean,
    dispatch: HostCommandSink,
    onOpenRowMenu: (DesktopDownloadItem, Rect) -> Unit,
) {
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(RiffRedesignDownloads.arrivingCorner)
    val pauseShape = RoundedCornerShape(RiffRedesignDownloads.pauseAllCorner)
    val allPaused = moving.all { it.job.state == DownloadState.Paused || it.job.state == DownloadState.Failed }
    val summary = summaryOverride ?: counted(moving.size, "song")

    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(RiffColors.white.copy(alpha = RiffRedesignDownloads.arrivingBgAlpha))
            .border(
                RiffRedesignShell.hairline,
                RiffColors.white.copy(alpha = RiffRedesignDownloads.arrivingRimAlpha),
                shape,
            )
            .padding(
                start = RiffRedesignDownloads.arrivingPadX,
                end = RiffRedesignDownloads.arrivingPadX,
                top = RiffRedesignDownloads.arrivingPadTop,
                bottom = RiffRedesignDownloads.arrivingPadBottom,
            )
            .testTag("downloads_arriving"),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(
                    start = RiffRedesignDownloads.arrivingHeadPadX,
                    end = RiffRedesignDownloads.arrivingHeadPadX,
                    bottom = RiffRedesignDownloads.arrivingHeadPadBottom,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.arrivingHeadGap),
        ) {
            RiffText(
                text = "Arriving",
                style = RiffRedesignDownloads.arrivingHeadingStyle,
                color = RiffColors.white,
                tracked = false,
            )
            RiffText(
                text = summary,
                style = RiffRedesignDownloads.arrivingSubStyle,
                color = RiffColors.muted,
                tracked = false,
                maxLines = 1,
                modifier = Modifier.weight(RiffRedesignShell.fullFraction),
            )
            val pauseLabel = if (allPaused) "Resume all" else "Pause all"
            Row(
                Modifier
                    .height(RiffRedesignDownloads.pauseAllHeight)
                    .clip(pauseShape)
                    .background(RiffColors.white.copy(alpha = RiffRedesignDownloads.pauseAllBgAlpha))
                    .riffClickable(focusShape = pauseShape, role = Role.Button, label = pauseLabel) {
                        moving.filter { (it.job.state in MOVING_STATES) != allPaused }.forEach {
                            dispatch(DesktopCommand.PauseDownload(it.job.scope, it.job.trackId, !allPaused))
                        }
                    }
                    .padding(
                        start = RiffRedesignDownloads.pauseAllStartPad,
                        end = RiffRedesignDownloads.pauseAllEndPad,
                    )
                    .testTag("downloads_pause_all"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.pauseAllGap),
            ) {
                RiffIcon(
                    icon = if (allPaused) RiffIcons.Play else RiffIcons.Pause,
                    tint = RiffColors.white,
                    modifier = Modifier.size(RiffRedesignDownloads.pauseAllIcon),
                )
                RiffText(pauseLabel, style = RiffRedesignDownloads.pauseAllStyle, color = RiffColors.white, tracked = false)
            }
        }

        moving.forEachIndexed { idx, item ->
            DownloadsArrivingRow(
                index = idx,
                item = item,
                detailOverride = detailsByTrackId[item.job.trackId],
                accent = accent,
                compact = compact,
                dispatch = dispatch,
                onOpenMenu = { anchor -> onOpenRowMenu(item, anchor) },
            )
        }
    }
}

@Composable
private fun DownloadsArrivingRow(
    index: Int,
    item: DesktopDownloadItem,
    detailOverride: String?,
    accent: Color,
    compact: Boolean,
    dispatch: HostCommandSink,
    onOpenMenu: (Rect) -> Unit,
) {
    val job = item.job
    val song = item.song
    val motion = LocalMotionPolicy.current
    val targetFraction = if (job.total > 0) (job.bytes.toFloat() / job.total.toFloat()).coerceIn(0f, 1f) else 0f
    val fraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = GlassMotion.timed(GlassMotion.artworkMs, motion),
        label = "arriving ring",
    )
    val moreAt = rememberPlacedBounds()

    val isPaused = job.state == DownloadState.Paused
    val isFailed = job.state == DownloadState.Failed
    val ringColor = when {
        isFailed -> RiffRedesignColors.coral
        isPaused -> RiffColors.white.copy(alpha = RiffRedesignDownloads.ringPausedAlpha)
        else -> accent
    }
    val statusColor = when {
        isFailed -> RiffRedesignColors.coral
        isPaused -> RiffColors.white
        else -> accent
    }
    val statusDetail = detailOverride ?: when {
        isFailed -> job.errorCode?.takeIf { it.isNotBlank() } ?: "Tap retry to try again"
        job.total > 0 -> "${downloadSizeText(job.bytes)} of ${downloadSizeText(job.total)}"
        job.bytes > 0 -> downloadSizeText(job.bytes)
        else -> ""
    }

    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignDownloads.arrivingRowHeight)
            .drawBehind {
                drawLine(
                    color = RiffColors.white.copy(alpha = RiffRedesignDownloads.arrivingRowDividerAlpha),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = RiffRedesignShell.hairline.toPx(),
                )
            }
            .padding(horizontal = RiffRedesignDownloads.arrivingRowPadX)
            .testTag("downloads_arriving_row:$index"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.arrivingRowGap),
    ) {
        // Round cover inside SVG-matching 3dp progress ring (.rc).
        Box(
            Modifier.size(RiffRedesignDownloads.ringSize),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(RiffRedesignDownloads.ringCoverInset)
                    .clip(CircleShape)
                    .background(RiffPageColour.slot)
                    .trackArtwork(song, requestPixels = 96),
            )
            Canvas(Modifier.fillMaxSize()) {
                val strokePx = RiffRedesignDownloads.ringStroke.toPx()
                val radiusPx = RiffRedesignDownloads.ringRadius.toPx()
                val topLeft = Offset(size.width / 2f - radiusPx, size.height / 2f - radiusPx)
                val arcSize = Size(radiusPx * 2f, radiusPx * 2f)
                drawArc(
                    color = RiffColors.white.copy(alpha = RiffRedesignDownloads.ringTrackAlpha),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx),
                )
                if (fraction > 0f) {
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = 360f * fraction,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                }
            }
        }

        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
            RiffText(
                text = song.title,
                style = RiffRedesignDownloads.rowTitleStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
            )
            RiffText(
                text = song.artist,
                style = RiffRedesignDownloads.rowArtistStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignDownloads.rowArtistAlpha),
                tracked = false,
                maxLines = 1,
            )
        }

        Column(
            modifier = Modifier.width(if (compact) RiffRedesignDownloads.statusCompactWidth else RiffRedesignDownloads.statusWidth),
            horizontalAlignment = Alignment.End,
        ) {
            RiffText(
                text = downloadStatusWord(job),
                style = RiffRedesignDownloads.statusWordStyle,
                color = statusColor,
                tracked = false,
                maxLines = 1,
                textAlign = TextAlign.End,
            )
            if (statusDetail.isNotBlank()) {
                RiffText(
                    text = statusDetail,
                    style = RiffRedesignDownloads.statusDetailStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignDownloads.statusDetailAlpha),
                    tracked = false,
                    maxLines = 1,
                    textAlign = TextAlign.End,
                )
            }
        }

        val (actionIcon, actionLabel, actionTint, actionClick) = when {
            isFailed -> QuadAction(RiffIcons.Refresh, "Retry download", RiffRedesignColors.coral) {
                dispatch(DesktopCommand.PauseDownload(job.scope, job.trackId, false))
            }
            isPaused -> QuadAction(RiffIcons.Download, "Resume download", RiffColors.white.copy(alpha = RiffRedesignDownloads.iconBtnAlpha)) {
                dispatch(DesktopCommand.PauseDownload(job.scope, job.trackId, false))
            }
            else -> QuadAction(RiffIcons.Pause, "Pause download", RiffColors.white.copy(alpha = RiffRedesignDownloads.iconBtnAlpha)) {
                dispatch(DesktopCommand.PauseDownload(job.scope, job.trackId, true))
            }
        }
        Box(
            Modifier
                .size(RiffRedesignDownloads.iconBtnSize)
                .clip(CircleShape)
                .riffClickable(focusShape = CircleShape, role = Role.Button, label = actionLabel, onClick = actionClick),
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(actionIcon, tint = actionTint, modifier = Modifier.size(RiffRedesignDownloads.iconBtnIcon))
        }

        Box(
            Modifier
                .size(RiffRedesignDownloads.iconBtnSize)
                .placedBounds(moreAt)
                .clip(CircleShape)
                .riffClickable(focusShape = CircleShape, role = Role.Button, label = "More for ${song.title}") {
                    onOpenMenu(moreAt.inWindow())
                },
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(
                RiffIcons.More,
                tint = RiffColors.white.copy(alpha = RiffRedesignDownloads.iconBtnAlpha),
                modifier = Modifier.size(RiffRedesignDownloads.iconBtnIcon),
            )
        }
    }
}

private data class QuadAction(
    val icon: ImageVector,
    val label: String,
    val tint: Color,
    val onClick: () -> Unit,
)

@Composable
private fun DownloadsKindPills(
    selected: DownloadsKind,
    songCount: Int,
    albumCount: Int,
    playlistCount: Int,
    episodeCount: Int,
    onSelect: (DownloadsKind) -> Unit,
) {
    val shape = RoundedCornerShape(RiffRedesignDownloads.pillCorner)
    val items = listOf(
        DownloadsKind.Songs to songCount,
        DownloadsKind.Albums to albumCount,
        DownloadsKind.Playlists to playlistCount,
        DownloadsKind.Episodes to episodeCount,
    )
    Row(
        Modifier.fillMaxWidth().testTag("downloads_kind_pills"),
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.kindsGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { (k, count) ->
            val on = k == selected
            Row(
                Modifier
                    .height(RiffRedesignDownloads.pillHeight)
                    .clip(shape)
                    .background(if (on) RiffColors.white else Color.Black.copy(alpha = RiffRedesignDownloads.pillBgAlpha))
                    .then(
                        if (on) Modifier
                        else Modifier.border(
                            RiffRedesignShell.hairline,
                            RiffColors.white.copy(alpha = RiffRedesignDownloads.pillRimAlpha),
                            shape,
                        ),
                    )
                    .riffClickable(focusShape = shape, role = Role.Tab, label = k.label) { onSelect(k) }
                    .semantics { this.selected = on; role = Role.Tab }
                    .padding(horizontal = RiffRedesignDownloads.pillPadX)
                    .testTag("downloads_pill:${k.label}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.pillGap),
            ) {
                RiffText(
                    text = k.label,
                    style = RiffRedesignDownloads.pillLabelStyle,
                    color = if (on) Color.Black else RiffColors.white,
                    tracked = false,
                )
                if (count > 0 || k == DownloadsKind.Songs) {
                    RiffText(
                        text = count.toString(),
                        style = RiffRedesignDownloads.pillCountStyle,
                        color = if (on) Color.Black.copy(alpha = RiffRedesignDownloads.pillSelectedCountAlpha) else RiffColors.muted,
                        tracked = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadsToolsRow(
    search: String,
    sortLabel: String,
    onSearchChange: (String) -> Unit,
    onToggleSort: () -> Unit,
) {
    val accent = LocalAccent.current
    val findShape = RoundedCornerShape(RiffRedesignDownloads.findCorner)
    val sortShape = RoundedCornerShape(RiffRedesignDownloads.sortCorner)
    Row(
        Modifier.fillMaxWidth().testTag("downloads_tools"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.toolsGap),
    ) {
        Row(
            Modifier
                .weight(RiffRedesignShell.fullFraction)
                .height(RiffRedesignDownloads.findHeight)
                .clip(findShape)
                .border(
                    RiffRedesignDownloads.findStroke,
                    RiffColors.white.copy(alpha = RiffRedesignDownloads.findRimAlpha),
                    findShape,
                )
                .padding(horizontal = RiffRedesignDownloads.findPadX),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.findGap),
        ) {
            RiffIcon(
                RiffIcons.Search,
                tint = RiffColors.white.copy(alpha = RiffRedesignDownloads.findPlaceholderAlpha),
                modifier = Modifier.size(RiffRedesignDownloads.findIcon),
            )
            Box(Modifier.weight(RiffRedesignShell.fullFraction), contentAlignment = Alignment.CenterStart) {
                if (search.isEmpty()) {
                    RiffText(
                        text = "Search downloads",
                        style = RiffRedesignDownloads.findStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignDownloads.findPlaceholderAlpha),
                        tracked = false,
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = search,
                    onValueChange = onSearchChange,
                    singleLine = true,
                    textStyle = RiffRedesignDownloads.findStyle.copy(color = RiffColors.white),
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier
                        .fillMaxWidth()
                        .riffTypingField()
                        .testTag("downloads_search_field")
                        .semantics { contentDescription = "Search downloads" },
                )
            }
        }

        Row(
            Modifier
                .height(RiffRedesignDownloads.sortHeight)
                .clip(sortShape)
                .background(RiffColors.white.copy(alpha = RiffRedesignDownloads.sortBgAlpha))
                .riffClickable(focusShape = sortShape, role = Role.Button, label = "Sort downloads: $sortLabel", onClick = onToggleSort)
                .padding(start = RiffRedesignDownloads.sortStartPad, end = RiffRedesignDownloads.sortEndPad)
                .testTag("downloads_sort"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.sortGap),
        ) {
            RiffIcon(RiffIcons.Sort, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignDownloads.sortIcon))
            RiffText(sortLabel, style = RiffRedesignDownloads.sortStyle, color = RiffColors.white, tracked = false)
        }
    }
}

@Composable
private fun DownloadsTableHeader(compact: Boolean) {
    val headerColor = RiffColors.white.copy(alpha = RiffRedesignDownloads.colsTextAlpha)
    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignDownloads.colsHeight)
            .padding(horizontal = RiffRedesignDownloads.rowPadX)
            .testTag("downloads_table_header"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.rowGap),
    ) {
        Box(
            if (compact) Modifier.padding(start = RiffRedesignDownloads.colTitleStart).weight(1.4f)
            else Modifier.padding(start = RiffRedesignDownloads.colTitleStart).width(RiffRedesignDownloads.colTitleWidth),
        ) {
            RiffText("TITLE", style = RiffRedesignDownloads.colsHeaderStyle, color = headerColor, tracked = false)
        }
        if (!compact) {
            Box(Modifier.weight(RiffRedesignShell.fullFraction)) {
                RiffText("ALBUM", style = RiffRedesignDownloads.colsHeaderStyle, color = headerColor, tracked = false)
            }
        }
        Box(Modifier.width(RiffRedesignDownloads.colSizeWidth)) {
            RiffText("SIZE", style = RiffRedesignDownloads.colsHeaderStyle, color = headerColor, tracked = false)
        }
        Box(Modifier.width(RiffRedesignDownloads.colDateWidth)) {
            RiffText("DOWNLOADED", style = RiffRedesignDownloads.colsHeaderStyle, color = headerColor, tracked = false)
        }
        Spacer(Modifier.width(RiffRedesignDownloads.colMoreWidth))
    }
}

@Composable
private fun DownloadsSongRow(
    index: Int,
    item: DesktopDownloadItem,
    dateLabel: String,
    isNow: Boolean,
    showTopDivider: Boolean,
    menuOpen: Boolean,
    captureInitialAnchor: Boolean,
    compact: Boolean,
    onPlay: () -> Unit,
    onOpenMenu: (Rect) -> Unit,
    onInitialAnchor: (Rect) -> Unit,
) {
    val accent = LocalAccent.current
    val song = item.song
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var moreAnchor by remember { mutableStateOf(Rect.Zero) }
    val rowShape = RoundedCornerShape(RiffRedesignDownloads.rowCorner)
    val coverShape = RoundedCornerShape(RiffRedesignDownloads.coverCorner)
    val cellColor = RiffColors.white.copy(alpha = RiffRedesignDownloads.rowArtistAlpha)
    val rowBg = when {
        isNow -> RiffColors.white.copy(alpha = RiffRedesignDownloads.rowNowBgAlpha)
        hovered -> RiffColors.white.copy(alpha = RiffRedesignDownloads.rowHoverBgAlpha)
        else -> Color.Transparent
    }

    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignDownloads.rowHeight)
            .drawBehind {
                if (showTopDivider) {
                    drawLine(
                        color = RiffColors.white.copy(alpha = RiffRedesignDownloads.rowDividerAlpha),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, 0f),
                        strokeWidth = RiffRedesignShell.hairline.toPx(),
                    )
                }
            }
            .clip(rowShape)
            .background(rowBg)
            .hoverable(interaction)
            .riffClickable(focusShape = rowShape, role = Role.Button, label = "Play ${song.title}", onClick = onPlay)
            .padding(horizontal = RiffRedesignDownloads.rowPadX)
            .testTag("download_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.rowGap),
    ) {
        Box(
            Modifier
                .size(RiffRedesignDownloads.coverSize)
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
                        .background(Color.Black.copy(alpha = RiffRedesignDownloads.hoverScrimAlpha)),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(RiffIcons.Play, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignDownloads.hoverPlayIcon))
                }
            }
        }

        Column(if (compact) Modifier.weight(1.4f) else Modifier.width(RiffRedesignDownloads.colTitleWidth)) {
            RiffText(
                text = song.title,
                style = if (isNow) RiffRedesignDownloads.rowTitleNowStyle else RiffRedesignDownloads.rowTitleStyle,
                color = if (isNow) accent else RiffColors.white,
                tracked = false,
                maxLines = 1,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.okBadgeGap),
            ) {
                Box(
                    Modifier
                        .size(RiffRedesignDownloads.okBadgeSize)
                        .clip(CircleShape)
                        .background(RiffRedesignColors.mint)
                        .semantics { contentDescription = "Ready offline" },
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(
                        RiffIcons.Check,
                        tint = RiffRedesignDownloads.checkInk,
                        modifier = Modifier.size(RiffRedesignDownloads.okBadgeIcon),
                    )
                }
                RiffText(
                    text = song.artist,
                    style = RiffRedesignDownloads.rowArtistStyle,
                    color = cellColor,
                    tracked = false,
                    maxLines = 1,
                )
            }
        }

        if (!compact) {
            Box(Modifier.weight(RiffRedesignShell.fullFraction)) {
                RiffText(song.album, style = RiffRedesignDownloads.rowCellStyle, color = cellColor, tracked = false, maxLines = 1)
            }
        }

        Box(Modifier.width(RiffRedesignDownloads.colSizeWidth)) {
            RiffText(downloadSizeText(item.job.bytes), style = RiffRedesignDownloads.rowCellStyle, color = cellColor, tracked = false, maxLines = 1)
        }

        Box(Modifier.width(RiffRedesignDownloads.colDateWidth)) {
            RiffText(dateLabel, style = RiffRedesignDownloads.rowCellStyle, color = cellColor, tracked = false, maxLines = 1)
        }

        Box(
            Modifier
                .size(RiffRedesignDownloads.colMoreWidth)
                .onGloballyPositioned {
                    val rect = it.boundsInWindow()
                    moreAnchor = rect
                    if (captureInitialAnchor) onInitialAnchor(rect)
                }
                .clip(CircleShape)
                .background(if (menuOpen) RiffColors.white.copy(alpha = RiffRedesignDownloads.rowMoreOpenAlpha) else Color.Transparent)
                .riffClickable(focusShape = CircleShape, role = Role.Button, label = "More for ${song.title}") {
                    onOpenMenu(moreAnchor)
                }
                .testTag("downloads_row_more:$index"),
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(
                RiffIcons.More,
                tint = RiffColors.white.copy(alpha = RiffRedesignDownloads.rowMoreAlpha),
                modifier = Modifier.size(RiffRedesignDownloads.moreIcon),
            )
        }
    }
}

@Composable
private fun DownloadsCollectionCard(
    card: DownloadedCollectionCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val coverShape = RoundedCornerShape(RiffRedesignDownloads.cardCorner)
    val tagShape = RoundedCornerShape(RiffRedesignDownloads.tagCorner)
    val progress = card.progressFraction

    Column(
        modifier = modifier
            .riffClickable(focusShape = coverShape, role = Role.Button, label = card.title, onClick = onClick)
            .testTag("downloads_collection:${card.id}"),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(RiffRedesignShell.fullFraction)
                .clip(coverShape)
                .background(RiffPageColour.slot),
        ) {
            Box(Modifier.fillMaxSize().trackArtwork(card.coverSong, requestPixels = 360))
            if (progress == null) {
                Row(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = RiffRedesignDownloads.tagStart, bottom = RiffRedesignDownloads.tagBottom)
                        .height(RiffRedesignDownloads.tagHeight)
                        .clip(tagShape)
                        .background(Color.Black.copy(alpha = RiffRedesignDownloads.tagBgAlpha))
                        .padding(start = RiffRedesignDownloads.tagAllStartPad, end = RiffRedesignDownloads.tagEndPad),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.tagGap),
                ) {
                    Box(
                        Modifier
                            .size(RiffRedesignDownloads.tagOkSize)
                            .clip(CircleShape)
                            .background(RiffRedesignColors.mint),
                        contentAlignment = Alignment.Center,
                    ) {
                        RiffIcon(
                            RiffIcons.Check,
                            tint = RiffRedesignDownloads.checkInk,
                            modifier = Modifier.size(RiffRedesignDownloads.tagOkIcon),
                        )
                    }
                    RiffText("All here", style = RiffRedesignDownloads.cardTagStyle, color = RiffColors.white, tracked = false)
                }
            } else {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = RiffRedesignDownloads.tagStart, bottom = RiffRedesignDownloads.tagBottom)
                        .height(RiffRedesignDownloads.tagHeight)
                        .clip(tagShape)
                        .background(Color.Black.copy(alpha = RiffRedesignDownloads.tagBgAlpha))
                        .padding(horizontal = RiffRedesignDownloads.tagPartPadX),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText("Downloading", style = RiffRedesignDownloads.cardTagStyle, color = accent, tracked = false)
                }
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(RiffRedesignDownloads.cardProgHeight)
                        .background(RiffColors.white.copy(alpha = RiffRedesignDownloads.cardProgTrackAlpha)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(accent),
                    )
                }
            }
        }
        Spacer(Modifier.height(RiffRedesignDownloads.cardTitleTop))
        RiffText(
            text = card.title,
            style = RiffRedesignDownloads.cardTitleStyle,
            color = RiffColors.white,
            tracked = false,
            maxLines = 1,
        )
        Spacer(Modifier.height(RiffRedesignDownloads.cardSubTop))
        RiffText(
            text = card.subtitle,
            style = RiffRedesignDownloads.cardSubStyle,
            color = RiffColors.white.copy(alpha = RiffRedesignDownloads.rowArtistAlpha),
            tracked = false,
            maxLines = 1,
        )
    }
}

@Composable
private fun DownloadsEmptySide(
    onBrowseHome: () -> Unit,
    compact: Boolean,
) {
    val goShape = RoundedCornerShape(RiffRedesignDownloads.emptyGoCorner)
    val howShape = RoundedCornerShape(RiffRedesignDownloads.emptyHowCorner)
    Column(
        Modifier
            .padding(top = if (compact) RiffRedesignDownloads.emptyCompactTop else RiffRedesignDownloads.emptyTop)
            .widthIn(max = RiffRedesignDownloads.emptyMaxWidth)
            .testTag("downloads_empty_side"),
    ) {
        RiffText(
            text = "Nothing downloaded yet",
            style = RiffRedesignDownloads.emptyHeadingStyle,
            color = RiffColors.white,
            tracked = false,
        )
        Spacer(Modifier.height(RiffRedesignDownloads.emptyBodyTop))
        RiffText(
            text = "Songs you download play here with no connection, and stay in the folder on the left.",
            style = RiffRedesignDownloads.emptyBodyStyle,
            color = RiffColors.white.copy(alpha = RiffRedesignDownloads.emptyBodyAlpha),
            tracked = false,
            maxLines = 3,
        )
        Spacer(Modifier.height(RiffRedesignDownloads.emptyGoTop))
        Box(
            Modifier
                .height(RiffRedesignDownloads.emptyGoHeight)
                .clip(goShape)
                .background(RiffColors.white)
                .riffClickable(focusShape = goShape, role = Role.Button, label = "Browse Home", onClick = onBrowseHome)
                .padding(horizontal = RiffRedesignDownloads.emptyGoPadX)
                .testTag("downloads_browse_home"),
            contentAlignment = Alignment.Center,
        ) {
            RiffText("Browse Home", style = RiffRedesignDownloads.emptyGoStyle, color = Color.Black, tracked = false)
        }
        Spacer(Modifier.height(RiffRedesignDownloads.emptyHowTop))
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.emptyHowGap),
        ) {
            DownloadsHintCard(
                icon = RiffIcons.MusicNote,
                title = "A song",
                body = "Its menu \u2192 Download song",
                shape = howShape,
                modifier = Modifier.weight(RiffRedesignShell.fullFraction).fillMaxHeight(),
            )
            DownloadsHintCard(
                icon = RiffIcons.AlbumDisc,
                title = "An album or playlist",
                body = "Download all songs, under its cover",
                shape = howShape,
                modifier = Modifier.weight(RiffRedesignShell.fullFraction).fillMaxHeight(),
            )
            DownloadsHintCard(
                icon = RiffIcons.Folder,
                title = "The folder",
                body = "Change it from here; the songs move with it",
                shape = howShape,
                modifier = Modifier.weight(RiffRedesignShell.fullFraction).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun DownloadsHintCard(
    icon: ImageVector,
    title: String,
    body: String,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(shape)
            .background(RiffColors.white.copy(alpha = RiffRedesignDownloads.emptyHowBgAlpha))
            .border(
                RiffRedesignShell.hairline,
                RiffColors.white.copy(alpha = RiffRedesignDownloads.emptyHowRimAlpha),
                shape,
            )
            .padding(RiffRedesignDownloads.emptyHowPad),
    ) {
        RiffIcon(icon, tint = RiffRedesignColors.mint, modifier = Modifier.size(RiffRedesignDownloads.emptyHowIcon))
        Spacer(Modifier.height(RiffRedesignDownloads.emptyHowIconBottom))
        RiffText(title, style = RiffRedesignDownloads.emptyHowTitleStyle, color = RiffColors.white, tracked = false, maxLines = 2)
        Spacer(Modifier.height(RiffRedesignDownloads.emptyHowTitleBottom))
        RiffText(
            text = body,
            style = RiffRedesignDownloads.emptyHowBodyStyle,
            color = RiffColors.white.copy(alpha = RiffRedesignDownloads.emptyHowBodyAlpha),
            tracked = false,
            maxLines = 3,
        )
    }
}

@Composable
private fun DownloadsNoMatchState(
    search: String,
    kind: DownloadsKind,
    onClear: () -> Unit,
) {
    val goShape = RoundedCornerShape(RiffRedesignDownloads.emptyGoCorner)
    Column(Modifier.padding(top = RiffRedesignDownloads.kindsTop).testTag("downloads_no_match")) {
        RiffText(
            text = if (search.isNotBlank()) "No matching downloads" else "No downloaded ${kind.label.lowercase(Locale.ROOT)} yet",
            style = RiffRedesignDownloads.arrivingHeadingStyle,
            color = RiffColors.white,
            tracked = false,
        )
        Spacer(Modifier.height(RiffRedesignDownloads.emptyBodyTop))
        RiffText(
            text = if (search.isNotBlank()) "No downloaded items match \"$search\"." else "Items you save offline will appear here.",
            style = RiffRedesignDownloads.findStyle,
            color = RiffColors.muted,
            tracked = false,
            maxLines = 2,
        )
        if (search.isNotBlank() || kind != DownloadsKind.Songs) {
            Spacer(Modifier.height(RiffRedesignDownloads.toolsTop))
            Box(
                Modifier
                    .height(RiffRedesignDownloads.pauseAllHeight)
                    .clip(goShape)
                    .background(RiffColors.white.copy(alpha = RiffRedesignDownloads.sortBgAlpha))
                    .riffClickable(focusShape = goShape, role = Role.Button, label = "Clear filters", onClick = onClear)
                    .padding(horizontal = RiffRedesignDownloads.pillPadX),
                contentAlignment = Alignment.Center,
            ) {
                RiffText("Clear filters", style = RiffRedesignDownloads.pauseAllStyle, color = RiffColors.white, tracked = false)
            }
        }
    }
}

@Composable
private fun DownloadsSongMenuPopup(
    item: DesktopDownloadItem,
    anchor: Rect?,
    folder: String,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onGoToAlbum: () -> Unit,
    onGoToArtist: () -> Unit,
    onShowInFolder: () -> Unit,
    onRemoveDownload: () -> Unit,
) {
    val density = LocalDensity.current
    val gapY = with(density) { RiffRedesignDownloads.menuGapAboveButton.roundToPx() }
    val rightShift = with(density) { RiffRedesignDownloads.menuOffsetFromRight.roundToPx() }
    val provider = remember(anchor, gapY, rightShift) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val a = anchor
                val x = if (a != null) {
                    (a.right.toInt() - rightShift - popupContentSize.width).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                } else {
                    ((windowSize.width - popupContentSize.width) / 2).coerceAtLeast(0)
                }
                val y = if (a != null) {
                    val above = a.top.toInt() - popupContentSize.height - gapY
                    if (above >= 0) above
                    else (a.bottom.toInt() + gapY).coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
                } else {
                    ((windowSize.height - popupContentSize.height) / 2).coerceAtLeast(0)
                }
                return IntOffset(x, y)
            }
        }
    }
    val shape = RoundedCornerShape(RiffRedesignDownloads.menuCorner)
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Column(
            Modifier
                .width(RiffRedesignDownloads.menuWidth)
                .riffGlass(
                    role = RiffGlassRole.Popup,
                    shape = shape,
                    tint = RiffRedesignDownloads.menuSurface.copy(alpha = RiffRedesignDownloads.menuBgAlpha),
                    readPage = true,
                )
                .border(
                    RiffRedesignShell.hairline,
                    RiffColors.white.copy(alpha = RiffRedesignDownloads.menuRimAlpha),
                    shape,
                )
                .padding(vertical = RiffRedesignDownloads.menuPadY)
                .testTag("downloads_song_menu"),
        ) {
            DownloadsMenuRow(RiffIcons.PlayNext, "Play next", onClick = onPlayNext)
            DownloadsMenuRow(RiffIcons.Queue, "Add to queue", onClick = onAddToQueue)
            DownloadsMenuRow(RiffIcons.Library, "Add to playlist", onClick = onAddToPlaylist)
            DownloadsMenuDivider()
            DownloadsMenuRow(RiffIcons.AlbumDisc, "Go to album", onClick = onGoToAlbum)
            DownloadsMenuRow(RiffIcons.Account, "Go to artist", onClick = onGoToArtist)
            DownloadsMenuRow(RiffIcons.Folder, "Show in folder", onClick = onShowInFolder)
            DownloadsMenuDivider()
            DownloadsMenuRow(RiffIcons.Trash, "Remove download", danger = true, onClick = onRemoveDownload)
        }
    }
}

@Composable
private fun DownloadsMenuRow(
    icon: ImageVector,
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val textColor = if (danger) RiffRedesignColors.danger else RiffColors.white
    val iconColor = if (danger) RiffRedesignColors.danger else RiffColors.white.copy(alpha = RiffRedesignDownloads.menuIconAlpha)
    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignDownloads.menuRowHeight)
            .riffClickable(role = Role.Button, label = label, onClick = onClick)
            .padding(horizontal = RiffRedesignDownloads.menuRowPadX),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.menuRowGap),
    ) {
        RiffIcon(icon, tint = iconColor, modifier = Modifier.size(RiffRedesignDownloads.menuIcon))
        RiffText(label, style = RiffRedesignDownloads.menuItemStyle, color = textColor, tracked = false, maxLines = 1)
    }
}

@Composable
private fun DownloadsMenuDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = RiffRedesignDownloads.menuDividerPadY)
            .height(RiffRedesignShell.hairline)
            .background(RiffColors.white.copy(alpha = RiffRedesignDownloads.menuDividerAlpha)),
    )
}

@Composable
private fun DownloadsUndoToast(
    removedTitle: String,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(RiffRedesignDownloads.toastCorner)
    val undoShape = RoundedCornerShape(RiffRedesignDownloads.toastUndoCorner)
    Row(
        modifier = modifier
            .height(RiffRedesignDownloads.toastHeight)
            .clip(shape)
            .background(RiffRedesignDownloads.menuSurface.copy(alpha = RiffRedesignDownloads.toastBgAlpha))
            .border(
                RiffRedesignShell.hairline,
                RiffColors.white.copy(alpha = RiffRedesignDownloads.toastRimAlpha),
                shape,
            )
            .padding(start = RiffRedesignDownloads.toastStartPad, end = RiffRedesignDownloads.toastEndPad)
            .testTag("downloads_undo_toast"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignDownloads.toastGap),
    ) {
        RiffText(
            text = "\u201c$removedTitle\u201d removed from downloads",
            style = RiffRedesignDownloads.toastTextStyle,
            color = RiffColors.white,
            tracked = false,
            maxLines = 1,
        )
        Box(
            Modifier
                .height(RiffRedesignDownloads.toastUndoHeight)
                .clip(undoShape)
                .background(accent.copy(alpha = RiffRedesignDownloads.toastUndoBgAlpha))
                .riffClickable(focusShape = undoShape, role = Role.Button, label = "Undo", onClick = onUndo)
                .padding(horizontal = RiffRedesignDownloads.toastUndoPadX)
                .testTag("downloads_undo_button"),
            contentAlignment = Alignment.Center,
        ) {
            RiffText("Undo", style = RiffRedesignDownloads.toastUndoStyle, color = accent, tracked = false)
        }
    }
}

private data class DriveSpaceInfo(
    val freeLabel: String,
    val usedFraction: Float,
)

private fun resolveDriveSpace(folder: String, freeOverride: String?, usedOverride: Float?): DriveSpaceInfo? {
    if (freeOverride != null) {
        return DriveSpaceInfo(freeOverride, (usedOverride ?: 0.28f).coerceIn(0f, 1f))
    }
    var probe: File? = File(folder)
    while (probe != null && !probe.exists()) {
        probe = probe.parentFile
    }
    val target = probe ?: return null
    val total = target.totalSpace
    val usable = target.usableSpace
    if (total <= 0L) return null
    val used = ((total - usable).toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
    return DriveSpaceInfo("${downloadSizeText(usable)} free", used)
}

private fun formatHoursMinutes(durationMs: Long): String {
    if (durationMs <= 0L) return ""
    val totalMinutes = (durationMs / 60_000L).coerceAtLeast(1L)
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return if (hours > 0L) "$hours h $mins min" else "$mins min"
}

private fun formatDownloadedDate(updatedMs: Long, nowDate: LocalDate = LocalDate.now()): String {
    if (updatedMs <= 0L) return ""
    val zone = ZoneId.systemDefault()
    val date = Instant.ofEpochMilli(updatedMs).atZone(zone).toLocalDate()
    val days = java.time.temporal.ChronoUnit.DAYS.between(date, nowDate)
    return when {
        days <= 0L -> "Today"
        days == 1L -> "Yesterday"
        days in 2L..6L -> date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
        else -> date.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
    }
}

private fun buildDownloadedAlbumCards(
    ready: List<DesktopDownloadItem>,
    moving: List<DesktopDownloadItem>,
): List<DownloadedCollectionCard> {
    val all = ready + moving
    return all
        .filter { it.song.album.isNotBlank() }
        .groupBy { it.song.album to it.song.artist }
        .entries
        .map { (key, items) ->
            val (album, artist) = key
            val done = items.count { it.job.state == DownloadState.Complete }
            val total = items.size
            val complete = done == total
            val subtitle = if (complete) {
                listOf(artist, counted(total, "song")).filter { it.isNotBlank() }.joinToString(" \u00b7 ")
            } else {
                listOf(artist, "$done of $total here").filter { it.isNotBlank() }.joinToString(" \u00b7 ")
            }
            DownloadedCollectionCard(
                id = "album:$album:$artist",
                kind = DownloadsKind.Albums,
                title = album,
                subtitle = subtitle,
                coverSong = items.first().song,
                progressFraction = if (complete) null else (done.toFloat() / total.coerceAtLeast(1).toFloat()),
                songs = items.map { it.song },
            )
        }
}

private fun buildDownloadedPlaylistCards(
    playlists: List<PlaylistItem>,
    ready: List<DesktopDownloadItem>,
): List<DownloadedCollectionCard> {
    if (ready.isEmpty()) return emptyList()
    val readyIds = ready.mapTo(HashSet()) { it.song.id }
    return playlists.mapNotNull { pl ->
        val total = pl.tracks.size
        if (total == 0) return@mapNotNull null
        val done = pl.tracks.count { it.id in readyIds }
        if (done == 0) return@mapNotNull null
        val complete = done == total
        DownloadedCollectionCard(
            id = "playlist:${pl.id}",
            kind = DownloadsKind.Playlists,
            title = pl.name,
            subtitle = if (complete) "You \u00b7 ${counted(total, "song")}" else "You \u00b7 $done of $total here",
            coverSong = pl.tracks.first(),
            progressFraction = if (complete) null else (done.toFloat() / total.toFloat()),
            songs = pl.tracks.filter { it.id in readyIds },
        )
    }
}

private fun openFolderInExplorer(path: String) {
    val file = File(path)
    runCatching {
        if (file.exists() && file.isFile) {
            ProcessBuilder("explorer.exe", "/select,", file.absolutePath).start()
        } else {
            val dir = if (file.exists()) file else file.parentFile
            if (dir != null && dir.exists()) {
                ProcessBuilder("explorer.exe", dir.absolutePath).start()
            }
        }
    }
}
