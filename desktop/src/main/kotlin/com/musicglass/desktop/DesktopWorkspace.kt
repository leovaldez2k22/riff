@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.musicglass.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.*
import androidx.compose.foundation.window.WindowDraggableArea
import java.awt.Dimension
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/**
 * The main window's workspace below the title bar: sidebar, stage and inspector over the dock, or the mini player.
 * PLAN.md Task 3.4 moved it out of `main()` unchanged, so [ShellRecompositionTest] can compose it offscreen. The
 * position is a [State] read only by the composables that show time (Task 3.2); [recompositionProbe] marks each
 * region for that test.
 */
@Composable
internal fun ColumnScope.DesktopWorkspace(host: DesktopHost, hostSnapshot: HostSnapshot, playbackPosition: State<Long>, constraints: WorkspaceConstraints, searchFocusRequester: FocusRequester, searchFocusGeneration: Int, loadedMs: State<Long?>? = null) {
    recompositionProbe("shell")
    val libraryPages=remember(host,hostSnapshot.initialized){host.libraryPages}
    val collectionPages=remember(host,hostSnapshot.initialized){host.collectionPages}
    val catalog=LocalDesktopCatalog.current
    var sidebarPreview by remember {mutableStateOf<androidx.compose.ui.unit.Dp?>(null)}
    var inspectorPreview by remember {mutableStateOf<androidx.compose.ui.unit.Dp?>(null)}
    val resizedConstraints=if(sidebarPreview!=null||inspectorPreview!=null)WorkspaceLayoutCalculator.calculate(
        constraints.windowWidth,constraints.windowHeight,hostSnapshot.inspectorTab,
        sidebarPreview?:hostSnapshot.sidebarWidthDp.dp,inspectorPreview?:hostSnapshot.inspectorWidthDp.dp) else constraints
    val navigationStateHolder = rememberNavigationStateHolder(hostSnapshot.navigationKeys)
    // Recovery R3.5: local playlists first, then the account's Ready playlist page. No request is made here; the
    // account rows appear once the account library has loaded. The sidebar shows 50 and links "See all" to Library.
    val accountPlaylistPage=hostSnapshot.accountLibrary.pages[AccountLibraryKind.Playlists]
    val sidebarPlaylists=remember(catalog.playlists,accountPlaylistPage){
        buildList {
            catalog.playlists.forEach{add(SidebarPlaylist(it.id,it.name,false))}
            (accountPlaylistPage as? com.musicglass.data.PageState.Ready)?.items.orEmpty().forEach{card->
                card.browseId?.let{add(SidebarPlaylist(it,card.title,true))}
            }
        }
    }
    // Main Workspace View vs Mini-Player Mode
    if (hostSnapshot.windowMode == WindowMode.Main) {
        // Workspace Middle Area (Sidebar + Divider + Stage + Divider + Inspector)
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                // R4.5: everything starts below the title bar's buttons; the bar's gradient floats over the page.
                .padding(top = RiffDesktop.titleBarHeight)
        ) {
            // Left Navigation Rail / Sidebar
            NavigationSidebar(currentRoute = hostSnapshot.currentRoute, isCompactRail = resizedConstraints.isCompactRail, onNavigate = { route -> host.dispatch(DesktopCommand.SetRoute(route)) }, modifier = Modifier.width(resizedConstraints.sidebarWidth),account=hostSnapshot.accountState,playlists=sidebarPlaylists,onOpenPlaylist={id->
                val playlist=sidebarPlaylists.firstOrNull{it.id==id}
                if(playlist?.account==true)host.dispatch(DesktopCommand.BrowseProvider(id,accountScope=hostSnapshot.accountToken?.scope?:"guest"))
                else host.dispatch(DesktopCommand.OpenPlaylistDetail(id))
            })

            // Draggable Sidebar Divider (visible when not in compact rail mode)
            if (!resizedConstraints.isCompactRail) {
                WorkspaceDivider(
                    label = "Sidebar",
                    currentWidth = resizedConstraints.sidebarWidth,
                    minWidth = WorkspaceLayoutCalculator.SIDEBAR_MIN_WIDTH.dp,
                    maxWidth = WorkspaceLayoutCalculator.SIDEBAR_MAX_WIDTH.dp,
                    defaultWidth = WorkspaceLayoutCalculator.SIDEBAR_DEFAULT_WIDTH.dp,
                    isLeftAnchor = true,
                    onWidthChange = { host.dispatch(DesktopCommand.SetSidebarWidth(it.value)) },onPreviewWidthChange={sidebarPreview=it}
                )
            }

            // Center Main Stage
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.TopCenter
            ) {
                val stageModifier = if (resizedConstraints.mainContentMaxWidth != androidx.compose.ui.unit.Dp.Unspecified) {
                    Modifier.widthIn(max = resizedConstraints.mainContentMaxWidth)
                } else {
                    Modifier.fillMaxWidth()
                }

                Box(modifier = stageModifier.fillMaxHeight()) {
                    // R4.3: the stage records itself for glass pop-ups, only while one reads it.
                    val shellBackdrop=LocalRiffBackdrop.current
                    Column(Modifier.fillMaxSize().then(if(shellBackdrop!=null)Modifier.kyantPageSource(shellBackdrop) else Modifier)) {
                    if(hostSnapshot.accountState is AccountState.Expired&&!hostSnapshot.sessionBannerDismissed&&hostSnapshot.currentRoute in setOf(WorkspaceRoute.Home,WorkspaceRoute.Library))SessionExpiredBanner(hostSnapshot.accountState.reason,host::dispatch)
                    RouteHost(hostSnapshot.navigationEntry) {shownEntry->
                    navigationStateHolder.SaveableStateProvider(shownEntry.scrollKey) {
                        when (shownEntry.route) {
                            WorkspaceRoute.Home -> HomeStage(HomeScreenState(hostSnapshot.homeFeed,hostSnapshot.homeMoods,hostSnapshot.homeMood,hostSnapshot.speedDialPins,hostSnapshot.moodFiltersEnabled,hostSnapshot.libraryTracks,hostSnapshot.homeFeedScope,hostSnapshot.encoreMixes,hostSnapshot.accountToken?.scope?:"guest",hostSnapshot.initialized,hostSnapshot.homeOffline),host::dispatch,host.moodPhotos)
                            WorkspaceRoute.Search -> SearchStage(SearchScreenState(hostSnapshot.searchQuery,LocalDesktopCatalog.current,hostSnapshot.suggestions,hostSnapshot.recentSearches[host.accounts.token.value.scope].orEmpty(),hostSnapshot.searchStatus,hostSnapshot.searchTopResult,hostSnapshot.searchCards,hostSnapshot.searchMode,hostSnapshot.lyricsSearchHits,hostSnapshot.searchUpdating),host::dispatch)
                            WorkspaceRoute.Discover -> CatalogBrowserStage()
                            WorkspaceRoute.Library -> LibraryStage(LibraryScreenState(LocalDesktopCatalog.current,hostSnapshot.downloads,hostSnapshot.pendingDownloadRemoval,libraryPages,collectionPages,hostSnapshot.accountLibrary,hostSnapshot.accountState is AccountState.SignedIn||hostSnapshot.accountState is AccountState.Expired),host::dispatch,onPlayTrack = { host.dispatch(DesktopCommand.PlayTrack(it)) }, onOpenAlbum = { host.dispatch(DesktopCommand.OpenAlbumDetail(it)) }, onOpenArtist = { host.dispatch(DesktopCommand.OpenArtistDetail(it)) }, onOpenPlaylist = { host.dispatch(DesktopCommand.OpenPlaylistDetail(it)) })
                            WorkspaceRoute.Downloads -> DownloadsStage(hostSnapshot.downloads,hostSnapshot.pendingDownloadRemoval,hostSnapshot.downloadFolder,host::dispatch)
                            WorkspaceRoute.Diagnostics -> DiagnosticsStage(hostSnapshot.diagnostics,hostSnapshot.diagnosticsStatus,host::dispatch)
                            WorkspaceRoute.Podcasts -> PodcastsStage(hostSnapshot.podcastFeed,host::dispatch,personalized=hostSnapshot.podcastFeedScope!="guest",owner=hostSnapshot.podcastFeedScope)
                            WorkspaceRoute.Radio -> RadioStage(hostSnapshot.radioFeed,hostSnapshot.radioCategory,host::dispatch)
                            WorkspaceRoute.AlbumDetail -> AlbumDetailStage(collectionScreenState(hostSnapshot,catalog,"album",shownEntry.args.albumId.orEmpty()),host::dispatch)
                            WorkspaceRoute.ArtistDetail -> ArtistDetailStage(collectionScreenState(hostSnapshot,catalog,"artist",shownEntry.args.artistId.orEmpty()),catalog.albums.filter{it.id in catalog.artists.firstOrNull{artist->artist.id==shownEntry.args.artistId}?.albums.orEmpty()},collectionPages,host::dispatch)
                            WorkspaceRoute.PlaylistDetail -> PlaylistDetailStage(catalog.playlists.firstOrNull{it.id==shownEntry.args.playlistId},host::dispatch)
                            WorkspaceRoute.FocusedPlayer -> NowPlayingStage(nowPlayingState(hostSnapshot),playbackPosition,host::dispatch)
                            WorkspaceRoute.ImportPlaylist -> ImportStage(hostSnapshot.playlistImport,host::dispatch)
                            WorkspaceRoute.Account -> AccountStage(hostSnapshot.accountState,hostSnapshot.musicSignIn,hostSnapshot.accountToken?:host.accounts.token.value,host::dispatch)
                            WorkspaceRoute.SignIn -> SignInStage(hostSnapshot.musicSignIn,host::dispatch)
                            WorkspaceRoute.Settings -> SettingsStage(DesktopSettings.from(hostSnapshot),host::dispatch,outputDevices=hostSnapshot.outputDevices,transfer=hostSnapshot.dataTransfer,neverPlay=hostSnapshot.neverPlayEntries,scrobbling=hostSnapshot.scrobbling)
                            WorkspaceRoute.Encore -> EncoreStage(EncoreScreenState(hostSnapshot.initialized,hostSnapshot.historyPrivacy,hostSnapshot.encoreSeen),host,host::dispatch)
                        }
                    }
                    }
                    }
                }

                DjOrderStage(hostSnapshot.dj,hostSnapshot.djMode,host::dispatch)
                BlendStage(hostSnapshot.blend,host::dispatch)
                M4aExportOverlay(hostSnapshot.m4aExport,host::dispatch)
                SingOverlay(hostSnapshot.sing){host.dispatch(DesktopCommand.Sing(it,hostSnapshot.accountToken,hostSnapshot.sing.key))}
                AccountWriteOverlay(hostSnapshot.accountWrite,host::dispatch)

                // Floating glass overlay sheet for narrow widths when inspector cannot dock
                if (resizedConstraints.isNarrowInspectorOverlay) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(RiffDesktop.inspectorOverlayWidth)
                            .fillMaxHeight()
                            .riffGlassPanel()
                            .border(RiffDesktop.hairline, Color.White.copy(alpha = RiffOpacity.selectionWash))
                    ) {
                        InspectorPane(backgroundTrack = hostSnapshot.backgroundTrack, activeTab = hostSnapshot.inspectorTab, currentTrack = hostSnapshot.currentTrack, queue = hostSnapshot.queue, queueEntries = hostSnapshot.queueEntries, currentEntryId = hostSnapshot.currentEntryId, queueRevision = hostSnapshot.queueRevision, position = playbackPosition, lastRemovedItem = hostSnapshot.lastRemovedQueueItem, onSelectTab = { host.dispatch(DesktopCommand.ToggleInspector(it)) }, onClose = { host.dispatch(DesktopCommand.ToggleInspector(hostSnapshot.inspectorTab)) }, onPlayTrack = { host.dispatch(DesktopCommand.PlayTrack(it)) }, onPlayQueueEntry = { id,rev -> host.dispatch(DesktopCommand.PlayQueueEntry(id,rev)) }, onReorder = { from, to -> host.dispatch(DesktopCommand.ReorderQueue(from, to)) }, onReorderEntry = { id, up, rev -> host.dispatch(DesktopCommand.ReorderQueueByEntryId(id, up, rev)) }, onMoveEntryToPosition = { id, targetIdx, rev -> host.dispatch(DesktopCommand.MoveQueueEntryToPosition(id, targetIdx, rev)) }, onRemove = { host.dispatch(DesktopCommand.RemoveFromQueue(it)) }, onRemoveEntry = { host.dispatch(DesktopCommand.RemoveQueueEntry(it)) }, onUndoRemove = { host.dispatch(DesktopCommand.UndoQueueAction) }, onOpenAlbum = { host.dispatch(DesktopCommand.OpenAlbumDetail(it)) }, onOpenArtist = { host.dispatch(DesktopCommand.OpenArtistDetail(it)) }, onSeek = { host.dispatch(DesktopCommand.SeekTo(it)) }, modifier = Modifier.fillMaxSize())
                    }
                }
            }

            // Draggable Inspector Divider & Docked Inspector Pane
            if (resizedConstraints.isInspectorVisible) {
                WorkspaceDivider(
                    label = "Inspector",
                    currentWidth = resizedConstraints.inspectorWidth,
                    minWidth = WorkspaceLayoutCalculator.INSPECTOR_MIN_WIDTH.dp,
                    maxWidth = WorkspaceLayoutCalculator.INSPECTOR_MAX_WIDTH.dp,
                    defaultWidth = WorkspaceLayoutCalculator.INSPECTOR_DEFAULT_WIDTH.dp,
                    isLeftAnchor = false,
                    onWidthChange = { host.dispatch(DesktopCommand.SetInspectorWidth(it.value)) },onPreviewWidthChange={inspectorPreview=it}
                )

                InspectorPane(backgroundTrack = hostSnapshot.backgroundTrack, activeTab = hostSnapshot.inspectorTab, currentTrack = hostSnapshot.currentTrack, queue = hostSnapshot.queue, queueEntries = hostSnapshot.queueEntries, currentEntryId = hostSnapshot.currentEntryId, queueRevision = hostSnapshot.queueRevision, position = playbackPosition, lastRemovedItem = hostSnapshot.lastRemovedQueueItem, onSelectTab = { host.dispatch(DesktopCommand.ToggleInspector(it)) }, onClose = { host.dispatch(DesktopCommand.ToggleInspector(hostSnapshot.inspectorTab)) }, onPlayTrack = { host.dispatch(DesktopCommand.PlayTrack(it)) }, onPlayQueueEntry = { id,rev -> host.dispatch(DesktopCommand.PlayQueueEntry(id,rev)) }, onReorder = { from, to -> host.dispatch(DesktopCommand.ReorderQueue(from, to)) }, onReorderEntry = { id, up, rev -> host.dispatch(DesktopCommand.ReorderQueueByEntryId(id, up, rev)) }, onMoveEntryToPosition = { id, targetIdx, rev -> host.dispatch(DesktopCommand.MoveQueueEntryToPosition(id, targetIdx, rev)) }, onRemove = { host.dispatch(DesktopCommand.RemoveFromQueue(it)) }, onRemoveEntry = { host.dispatch(DesktopCommand.RemoveQueueEntry(it)) }, onUndoRemove = { host.dispatch(DesktopCommand.UndoQueueAction) }, onOpenAlbum = { host.dispatch(DesktopCommand.OpenAlbumDetail(it)) }, onOpenArtist = { host.dispatch(DesktopCommand.OpenArtistDetail(it)) }, onSeek = { host.dispatch(DesktopCommand.SeekTo(it)) }, modifier = Modifier.width(resizedConstraints.inspectorWidth))
            }
        }

        // Bottom Playback Dock (88dp)
        val replay=hostSnapshot.replayTarget()
        DesktopDock(replay=replay,onReplayJump={replay?.let{host.dispatch(DesktopCommand.JumpToReplayPeak(it))}},seekLyric={ms->val s=host.state.value;seekLyricLine((s.lyricsState as? LyricsLoadState.Loaded)?.takeIf{s.lyricsTrackId==s.currentTrack.id},ms)},loadedMs=loadedMs,playbackFailure=hostSnapshot.playbackFailure,currentTrack = hostSnapshot.currentTrack, isPlaying = hostSnapshot.playWhenReady, isBuffering = hostSnapshot.isBuffering, position = playbackPosition, volume = hostSnapshot.volume, isShuffle = hostSnapshot.isShuffle, repeatMode = hostSnapshot.repeatMode, inspectorTab = hostSnapshot.inspectorTab, onTogglePlay = { host.dispatch(DesktopCommand.TogglePlayPause) }, onNext = { host.dispatch(DesktopCommand.NextTrack) }, onPrevious = { host.dispatch(DesktopCommand.PreviousTrack) }, onSeek = { host.dispatch(DesktopCommand.SeekTo(it)) }, onVolumeChange = { host.dispatch(DesktopCommand.SetVolume(it)) }, onToggleShuffle = { host.dispatch(DesktopCommand.ToggleShuffle) }, onToggleRepeat = { host.dispatch(DesktopCommand.ToggleRepeat) }, onToggleInspector = { host.dispatch(DesktopCommand.ToggleInspector(it)) }, onOpenMiniPlayer = { host.dispatch(DesktopCommand.SetWindowMode(WindowMode.MiniCompact)) }, onOpenFocusedPlayer = { host.dispatch(DesktopCommand.OpenFocusedPlayer) })
    } else {
        // Mini-Player Mode
        MiniPlayerContent(currentTrack = hostSnapshot.currentTrack, isPlaying = hostSnapshot.playWhenReady, isBuffering = hostSnapshot.isBuffering, position = playbackPosition, volume = hostSnapshot.volume, isExpanded = hostSnapshot.windowMode == WindowMode.MiniExpanded, isAlwaysOnTop = hostSnapshot.isAlwaysOnTop, onTogglePlay = { host.dispatch(DesktopCommand.TogglePlayPause) }, onNext = { host.dispatch(DesktopCommand.NextTrack) }, onPrevious = { host.dispatch(DesktopCommand.PreviousTrack) }, onSeek = { host.dispatch(DesktopCommand.SeekTo(it)) }, onVolumeChange = { host.dispatch(DesktopCommand.SetVolume(it)) }, onToggleAlwaysOnTop = { host.dispatch(DesktopCommand.SetAlwaysOnTop(!hostSnapshot.isAlwaysOnTop)) }, onToggleExpand = {
                val nextMode = if (hostSnapshot.windowMode == WindowMode.MiniExpanded) {
                    WindowMode.MiniCompact
                } else {
                    WindowMode.MiniExpanded
                }
                host.dispatch(DesktopCommand.SetWindowMode(nextMode))
            }, onRestoreMain = { host.dispatch(DesktopCommand.SetWindowMode(WindowMode.Main)) })
    }
}
