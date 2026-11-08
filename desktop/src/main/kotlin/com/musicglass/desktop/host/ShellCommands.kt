package com.musicglass.desktop

/**
 * PLAN.md Task 3.6: the window, navigation, the inspector and appearance, plus dismissing a notice. Moved from
 * `DesktopHost.handle` without a behaviour change.
 */
internal class ShellCommands(private val host: HostContext) {
    fun handle(command: DesktopCommand.Shell) {
        with(host) {
            when (command) {
                DesktopCommand.ShowMain -> showMain()
                is DesktopCommand.SetCloseToTray -> mutableState.value=snapshot.copy(closeToTray=command.enabled)
                is DesktopCommand.SetGlobalShortcuts -> mutableState.value=snapshot.copy(globalShortcutsEnabled=command.enabled)
                is DesktopCommand.OsCapabilityNotice -> mutableState.value=snapshot.copy(notificationMessage=command.message.take(250))
                is DesktopCommand.SetWindowMode -> setWindowMode(command.mode)
                is DesktopCommand.SetRoute -> navigate(command.route, push = false)
                DesktopCommand.NavigateBack -> if (navigation.back()) publishNavigation(loadContent = true)
                DesktopCommand.NavigateForward -> if (navigation.forward()) publishNavigation(loadContent = true)
                is DesktopCommand.OpenAlbumDetail -> navigate(WorkspaceRoute.AlbumDetail, RouteArgs(albumId = command.albumId))
                is DesktopCommand.OpenArtistDetail -> navigate(WorkspaceRoute.ArtistDetail, RouteArgs(artistId = command.artistId))
                is DesktopCommand.OpenPlaylistDetail -> navigate(WorkspaceRoute.PlaylistDetail, RouteArgs(playlistId = command.playlistId))
                DesktopCommand.OpenFocusedPlayer -> navigate(WorkspaceRoute.FocusedPlayer)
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
    private fun HostContext.showMain() {
        if (snapshot.windowMode == WindowMode.Main) return
        navigation.restoreAfterMini()
        mutableState.value = snapshot.copy(windowMode = WindowMode.Main, inspectorTab = snapshot.savedInspectorTabBeforeMini)
        publishNavigation(loadContent = true)
    }

    private fun HostContext.setWindowMode(mode: WindowMode) {
        if (mode == snapshot.windowMode) return
        if (mode == WindowMode.Main) {
            showMain()
        } else {
            if (snapshot.windowMode == WindowMode.Main) {
                navigation.saveBeforeMini()
                mutableState.value = snapshot.copy(savedRouteBeforeMini = snapshot.currentRoute, savedInspectorTabBeforeMini = snapshot.inspectorTab)
            }
            mutableState.value = snapshot.copy(windowMode = mode)
            publishNavigation()
        }
    }

}
