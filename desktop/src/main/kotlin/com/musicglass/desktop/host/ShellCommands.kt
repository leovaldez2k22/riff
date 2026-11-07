package com.musicglass.desktop

/**
 * PLAN.md Task 3.6: the window, navigation, the inspector and appearance, plus dismissing a notice. Moved from
 * `DesktopHost.handle` without a behaviour change.
 */
internal class ShellCommands(private val host: HostContext) {
    fun handle(command: DesktopCommand.Shell) {
        with(host) {
            when (command) {
                DesktopCommand.ShowMain -> mutableState.value = snapshot.copy(windowMode = WindowMode.Main, currentRoute = snapshot.savedRouteBeforeMini, inspectorTab = snapshot.savedInspectorTabBeforeMini)
                is DesktopCommand.SetWindowMode -> mutableState.value =
                    if (command.mode != WindowMode.Main && snapshot.windowMode == WindowMode.Main) snapshot.copy(windowMode = command.mode, savedRouteBeforeMini = snapshot.currentRoute, savedInspectorTabBeforeMini = snapshot.inspectorTab)
                    else snapshot.copy(windowMode = command.mode)
                is DesktopCommand.SetRoute -> mutableState.value = snapshot.copy(previousRoute = snapshot.currentRoute, currentRoute = command.route)
                DesktopCommand.NavigateBack -> mutableState.value = snapshot.copy(currentRoute = snapshot.previousRoute ?: WorkspaceRoute.Home, previousRoute = null)
                is DesktopCommand.OpenAlbumDetail -> {
                    mutableState.value = snapshot.copy(previousRoute = snapshot.currentRoute, currentRoute = WorkspaceRoute.AlbumDetail, activeAlbumId = command.albumId)
                    loadCollection("album", command.albumId)
                }
                is DesktopCommand.OpenArtistDetail -> {
                    mutableState.value = snapshot.copy(previousRoute = snapshot.currentRoute, currentRoute = WorkspaceRoute.ArtistDetail, activeArtistId = command.artistId)
                    loadCollection("artist", command.artistId)
                }
                is DesktopCommand.OpenPlaylistDetail -> {
                    mutableState.value = snapshot.copy(previousRoute = snapshot.currentRoute, currentRoute = WorkspaceRoute.PlaylistDetail, activePlaylistId = command.playlistId)
                    library?.selectPlaylist(command.playlistId)
                }
                DesktopCommand.OpenFocusedPlayer -> mutableState.value = snapshot.copy(previousRoute = snapshot.currentRoute, currentRoute = WorkspaceRoute.FocusedPlayer)
                is DesktopCommand.ToggleInspector -> {
                    mutableState.value = snapshot.copy(inspectorTab = if (snapshot.inspectorTab == command.tab) InspectorTab.None else command.tab)
                    if (snapshot.inspectorTab == InspectorTab.Lyrics) loadLyrics()
                }
                is DesktopCommand.SetReducedMotion -> mutableState.value = snapshot.copy(reducedMotion = command.enabled)
                is DesktopCommand.SetGlassQuality -> mutableState.value = snapshot.copy(glassQuality = command.quality)
                is DesktopCommand.SetAlwaysOnTop -> mutableState.value = snapshot.copy(isAlwaysOnTop = command.enabled)
                is DesktopCommand.SetSidebarWidth -> mutableState.value = snapshot.copy(sidebarWidthDp = command.widthDp.coerceIn(WorkspaceLayoutCalculator.SIDEBAR_MIN_WIDTH.toFloat(), WorkspaceLayoutCalculator.SIDEBAR_MAX_WIDTH.toFloat()))
                is DesktopCommand.SetInspectorWidth -> mutableState.value = snapshot.copy(inspectorWidthDp = command.widthDp.coerceIn(WorkspaceLayoutCalculator.INSPECTOR_MIN_WIDTH.toFloat(), WorkspaceLayoutCalculator.INSPECTOR_MAX_WIDTH.toFloat()))
                is DesktopCommand.DismissNotification -> {
                    // A download removal waiting on its undo notice is carried out when the notice goes.
                    snapshot.pendingDownloadRemoval?.let { downloads?.remove(it.first, it.second) }
                    downloadRemovalGeneration++
                    mutableState.value = snapshot.copy(notificationMessage = null, pendingDownloadRemoval = null)
                }
            }
        }
    }
}
