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
internal fun ColumnScope.DesktopWorkspace(
    host: DesktopHost,
    hostSnapshot: HostSnapshot,
    playbackPosition: State<Long>,
    constraints: WorkspaceConstraints,
    font: FontFamily,
    searchFocusRequester: FocusRequester,
    searchFocusGeneration: Int,
) {
    recompositionProbe("shell")
    val navigationStateHolder = rememberNavigationStateHolder(hostSnapshot.navigationKeys)
    // Main Workspace View vs Mini-Player Mode
    if (hostSnapshot.windowMode == WindowMode.Main) {
        // Workspace Middle Area (Sidebar + Divider + Stage + Divider + Inspector)
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            // Left Navigation Rail / Sidebar
            NavigationSidebar(
                currentRoute = hostSnapshot.currentRoute,
                isCompactRail = constraints.isCompactRail,
                font = font,
                onNavigate = { route -> host.dispatch(DesktopCommand.SetRoute(route)) },
                modifier = Modifier.width(constraints.sidebarWidth)
            )

            // Draggable Sidebar Divider (visible when not in compact rail mode)
            if (!constraints.isCompactRail) {
                WorkspaceDivider(
                    label = "Sidebar",
                    currentWidth = constraints.sidebarWidth,
                    minWidth = WorkspaceLayoutCalculator.SIDEBAR_MIN_WIDTH.dp,
                    maxWidth = WorkspaceLayoutCalculator.SIDEBAR_MAX_WIDTH.dp,
                    defaultWidth = WorkspaceLayoutCalculator.SIDEBAR_DEFAULT_WIDTH.dp,
                    isLeftAnchor = true,
                    onWidthChange = { host.dispatch(DesktopCommand.SetSidebarWidth(it.value)) }
                )
            }

            // Center Main Stage
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.TopCenter
            ) {
                val stageModifier = if (constraints.mainContentMaxWidth != androidx.compose.ui.unit.Dp.Unspecified) {
                    Modifier.widthIn(max = constraints.mainContentMaxWidth)
                } else {
                    Modifier.fillMaxWidth()
                }

                Box(modifier = stageModifier.fillMaxHeight()) {
                    navigationStateHolder.SaveableStateProvider(hostSnapshot.navigationEntry.scrollKey) {
                        when (hostSnapshot.currentRoute) {
                            WorkspaceRoute.Home -> HomeStage(
                                font = font,
                                onPlayTrack = { host.dispatch(DesktopCommand.PlayTrack(it)) },
                                onOpenAlbum = { host.dispatch(DesktopCommand.OpenAlbumDetail(it)) },
                                onOpenArtist = { host.dispatch(DesktopCommand.OpenArtistDetail(it)) }
                            )
                            WorkspaceRoute.Search -> SearchStage(
                                focusRequestToken = searchFocusGeneration,
                                query = hostSnapshot.searchQuery,
                                searchFocusRequester = searchFocusRequester,
                                font = font,
                                onQueryChange = { host.dispatch(DesktopCommand.SetSearchQuery(it)) },
                                onPlayTrack = { host.dispatch(DesktopCommand.PlayTrack(it)) },
                                onOpenAlbum = { host.dispatch(DesktopCommand.OpenAlbumDetail(it)) }
                            )
                            WorkspaceRoute.Discover -> CatalogBrowserStage(font)
                            WorkspaceRoute.Library -> LibraryStage(
                                font = font,
                                onPlayTrack = { host.dispatch(DesktopCommand.PlayTrack(it)) },
                                onOpenAlbum = { host.dispatch(DesktopCommand.OpenAlbumDetail(it)) },
                                onOpenArtist = { host.dispatch(DesktopCommand.OpenArtistDetail(it)) },
                                onOpenPlaylist = { host.dispatch(DesktopCommand.OpenPlaylistDetail(it)) }
                            )
                            WorkspaceRoute.Podcasts -> PodcastsStage(
                                font = font
                            )
                            WorkspaceRoute.Radio -> RadioStage(
                                font = font,
                                onPlayTrack = { host.dispatch(DesktopCommand.PlayTrack(it)) }
                            )
                            WorkspaceRoute.AlbumDetail -> AlbumDetailStage(
                                albumId = hostSnapshot.activeAlbumId ?: "",
                                font = font,
                                onPlayTrack = { host.dispatch(DesktopCommand.PlayTrack(it)) },
                                onPlayCollection = { list, idx -> host.dispatch(DesktopCommand.PlayCollection(list, idx)) },
                                onBack = { host.dispatch(DesktopCommand.NavigateBack) }
                            )
                            WorkspaceRoute.ArtistDetail -> ArtistDetailStage(
                                artistId = hostSnapshot.activeArtistId ?: "",
                                font = font,
                                onPlayTrack = { host.dispatch(DesktopCommand.PlayTrack(it)) },
                                onBack = { host.dispatch(DesktopCommand.NavigateBack) }
                            )
                            WorkspaceRoute.PlaylistDetail -> PlaylistDetailStage(
                                playlistId = hostSnapshot.activePlaylistId ?: "",
                                font = font,
                                onPlayTrack = { host.dispatch(DesktopCommand.PlayTrack(it)) },
                                onPlayCollection = { list, idx -> host.dispatch(DesktopCommand.PlayCollection(list, idx)) },
                                onBack = { host.dispatch(DesktopCommand.NavigateBack) }
                            )
                            WorkspaceRoute.FocusedPlayer -> FocusedPlayerStage(
                                currentTrack = hostSnapshot.currentTrack,
                                isPlaying = hostSnapshot.playWhenReady,
                                isBuffering = hostSnapshot.isBuffering,
                                position = playbackPosition,
                                font = font,
                                onTogglePlay = { host.dispatch(DesktopCommand.TogglePlayPause) },
                                onNext = { host.dispatch(DesktopCommand.NextTrack) },
                                onPrevious = { host.dispatch(DesktopCommand.PreviousTrack) },
                                onSeek = { host.dispatch(DesktopCommand.SeekTo(it)) },
                                onBack = { host.dispatch(DesktopCommand.NavigateBack) }
                            )
                            WorkspaceRoute.Settings -> SettingsStage(
                                glassQuality = hostSnapshot.glassQuality,
                                reducedMotion = hostSnapshot.reducedMotion,
                                eqPreset = hostSnapshot.eqPreset,
                                volumeBoost = hostSnapshot.volumeBoost,
                                crossfadeEnabled = hostSnapshot.crossfadeEnabled,
                                font = font,
                                onSetGlassQuality = { host.dispatch(DesktopCommand.SetGlassQuality(it)) },
                                onSetReducedMotion = { host.dispatch(DesktopCommand.SetReducedMotion(it)) },
                                onSetEqPreset = { host.dispatch(DesktopCommand.SetEqPreset(it)) },
                                onSetVolumeBoost = { host.dispatch(DesktopCommand.SetVolumeBoost(it)) },
                                onSetCrossfade = {host.dispatch(DesktopCommand.SetCrossfadeEnabled(it))}
                            )
                            WorkspaceRoute.Encore -> EncoreStage(
                                font = font
                            )
                        }
                    }
                }

                // Floating glass overlay sheet for narrow widths when inspector cannot dock
                if (constraints.isNarrowInspectorOverlay) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .width(360.dp)
                            .fillMaxHeight()
                            .background(RiffDesign.raised)
                            .border(1.dp, Color.White.copy(alpha = 0.12f))
                    ) {
                        InspectorPane(
                            activeTab = hostSnapshot.inspectorTab,
                            currentTrack = hostSnapshot.currentTrack,
                            queue = hostSnapshot.queue,
                            queueEntries = hostSnapshot.queueEntries,
                            currentEntryId = hostSnapshot.currentEntryId,
                            queueRevision = hostSnapshot.queueRevision,
                            position = playbackPosition,
                            font = font,
                            lastRemovedItem = hostSnapshot.lastRemovedQueueItem,
                            onSelectTab = { host.dispatch(DesktopCommand.ToggleInspector(it)) },
                            onClose = { host.dispatch(DesktopCommand.ToggleInspector(hostSnapshot.inspectorTab)) },
                            onPlayTrack = { host.dispatch(DesktopCommand.PlayTrack(it)) },
                            onPlayQueueEntry = { id,rev -> host.dispatch(DesktopCommand.PlayQueueEntry(id,rev)) },
                            onReorder = { from, to -> host.dispatch(DesktopCommand.ReorderQueue(from, to)) },
                            onReorderEntry = { id, up, rev -> host.dispatch(DesktopCommand.ReorderQueueByEntryId(id, up, rev)) },
                            onMoveEntryToPosition = { id, targetIdx, rev -> host.dispatch(DesktopCommand.MoveQueueEntryToPosition(id, targetIdx, rev)) },
                            onRemove = { host.dispatch(DesktopCommand.RemoveFromQueue(it)) },
                            onRemoveEntry = { host.dispatch(DesktopCommand.RemoveQueueEntry(it)) },
                            onUndoRemove = { host.dispatch(DesktopCommand.UndoQueueAction) },
                            onOpenAlbum = { host.dispatch(DesktopCommand.OpenAlbumDetail(it)) },
                            onOpenArtist = { host.dispatch(DesktopCommand.OpenArtistDetail(it)) },
                            onSeek = { host.dispatch(DesktopCommand.SeekTo(it)) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            // Draggable Inspector Divider & Docked Inspector Pane
            if (constraints.isInspectorVisible) {
                WorkspaceDivider(
                    label = "Inspector",
                    currentWidth = constraints.inspectorWidth,
                    minWidth = WorkspaceLayoutCalculator.INSPECTOR_MIN_WIDTH.dp,
                    maxWidth = WorkspaceLayoutCalculator.INSPECTOR_MAX_WIDTH.dp,
                    defaultWidth = WorkspaceLayoutCalculator.INSPECTOR_DEFAULT_WIDTH.dp,
                    isLeftAnchor = false,
                    onWidthChange = { host.dispatch(DesktopCommand.SetInspectorWidth(it.value)) }
                )

                InspectorPane(
                    activeTab = hostSnapshot.inspectorTab,
                    currentTrack = hostSnapshot.currentTrack,
                    queue = hostSnapshot.queue,
                    queueEntries = hostSnapshot.queueEntries,
                    currentEntryId = hostSnapshot.currentEntryId,
                    queueRevision = hostSnapshot.queueRevision,
                    position = playbackPosition,
                    font = font,
                    lastRemovedItem = hostSnapshot.lastRemovedQueueItem,
                    onSelectTab = { host.dispatch(DesktopCommand.ToggleInspector(it)) },
                    onClose = { host.dispatch(DesktopCommand.ToggleInspector(hostSnapshot.inspectorTab)) },
                    onPlayTrack = { host.dispatch(DesktopCommand.PlayTrack(it)) },
                    onPlayQueueEntry = { id,rev -> host.dispatch(DesktopCommand.PlayQueueEntry(id,rev)) },
                    onReorder = { from, to -> host.dispatch(DesktopCommand.ReorderQueue(from, to)) },
                    onReorderEntry = { id, up, rev -> host.dispatch(DesktopCommand.ReorderQueueByEntryId(id, up, rev)) },
                    onMoveEntryToPosition = { id, targetIdx, rev -> host.dispatch(DesktopCommand.MoveQueueEntryToPosition(id, targetIdx, rev)) },
                    onRemove = { host.dispatch(DesktopCommand.RemoveFromQueue(it)) },
                    onRemoveEntry = { host.dispatch(DesktopCommand.RemoveQueueEntry(it)) },
                    onUndoRemove = { host.dispatch(DesktopCommand.UndoQueueAction) },
                    onOpenAlbum = { host.dispatch(DesktopCommand.OpenAlbumDetail(it)) },
                    onOpenArtist = { host.dispatch(DesktopCommand.OpenArtistDetail(it)) },
                    onSeek = { host.dispatch(DesktopCommand.SeekTo(it)) },
                    modifier = Modifier.width(constraints.inspectorWidth)
                )
            }
        }

        // Bottom Playback Dock (88dp)
        DesktopDock(
            currentTrack = hostSnapshot.currentTrack,
            isPlaying = hostSnapshot.playWhenReady,
                            isBuffering = hostSnapshot.isBuffering,
            position = playbackPosition,
            volume = hostSnapshot.volume,
            isShuffle = hostSnapshot.isShuffle,
            repeatMode = hostSnapshot.repeatMode,
            inspectorTab = hostSnapshot.inspectorTab,
            font = font,
            onTogglePlay = { host.dispatch(DesktopCommand.TogglePlayPause) },
            onNext = { host.dispatch(DesktopCommand.NextTrack) },
            onPrevious = { host.dispatch(DesktopCommand.PreviousTrack) },
            onSeek = { host.dispatch(DesktopCommand.SeekTo(it)) },
            onVolumeChange = { host.dispatch(DesktopCommand.SetVolume(it)) },
            onToggleShuffle = { host.dispatch(DesktopCommand.ToggleShuffle) },
            onToggleRepeat = { host.dispatch(DesktopCommand.ToggleRepeat) },
            onToggleInspector = { host.dispatch(DesktopCommand.ToggleInspector(it)) },
            onOpenMiniPlayer = { host.dispatch(DesktopCommand.SetWindowMode(WindowMode.MiniCompact)) },
            onOpenFocusedPlayer = { host.dispatch(DesktopCommand.OpenFocusedPlayer) }
        )
    } else {
        // Mini-Player Mode
        MiniPlayerContent(
            currentTrack = hostSnapshot.currentTrack,
            isPlaying = hostSnapshot.playWhenReady,
                            isBuffering = hostSnapshot.isBuffering,
            position = playbackPosition,
            volume = hostSnapshot.volume,
            isExpanded = hostSnapshot.windowMode == WindowMode.MiniExpanded,
            isAlwaysOnTop = hostSnapshot.isAlwaysOnTop,
            font = font,
            onTogglePlay = { host.dispatch(DesktopCommand.TogglePlayPause) },
            onNext = { host.dispatch(DesktopCommand.NextTrack) },
            onPrevious = { host.dispatch(DesktopCommand.PreviousTrack) },
            onSeek = { host.dispatch(DesktopCommand.SeekTo(it)) },
            onVolumeChange = { host.dispatch(DesktopCommand.SetVolume(it)) },
            onToggleAlwaysOnTop = { host.dispatch(DesktopCommand.SetAlwaysOnTop(!hostSnapshot.isAlwaysOnTop)) },
            onToggleExpand = {
                val nextMode = if (hostSnapshot.windowMode == WindowMode.MiniExpanded) {
                    WindowMode.MiniCompact
                } else {
                    WindowMode.MiniExpanded
                }
                host.dispatch(DesktopCommand.SetWindowMode(nextMode))
            },
            onRestoreMain = { host.dispatch(DesktopCommand.SetWindowMode(WindowMode.Main)) }
        )
    }
}
