package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * PLAN.md Task 3.6: the local library, playlists, history, saved tracks and downloads. Moved from `DesktopHost.handle`
 * without a behaviour change.
 */
internal class LibraryCommands(private val host: HostContext) {
    fun handle(command: DesktopCommand.Library) {
        with(host) {
            when (command) {
                is DesktopCommand.RegisterLibraryRoot -> checkNotNull(library) { "Library storage is unavailable" }.register(command.directory)
                is DesktopCommand.LocalCollectionPage -> {
                    require(command.offset >= 0)
                    if (snapshot.currentRoute in setOf(WorkspaceRoute.AlbumDetail, WorkspaceRoute.ArtistDetail)) {
                        navigation.updateArgs { it.copy(collectionOffset = command.offset) }
                        publishNavigation()
                    }
                    snapshot.collectionKind?.let { kind -> snapshot.collectionId?.let { id -> loadCollection(kind, id, command.offset) } }
                }
                is DesktopCommand.PlaylistPage -> {
                    require(command.offset >= 0)
                    if (snapshot.currentRoute == WorkspaceRoute.PlaylistDetail && snapshot.activePlaylistId == command.id) {
                        navigation.updateArgs { it.copy(playlistOffset = command.offset) }
                        publishNavigation()
                    }
                    library?.selectPlaylist(command.id, command.offset)
                }
                is DesktopCommand.MovePlaylistOccurrence -> library?.playlists?.moveBy(Scopes.LOCAL, command.id, command.entry, command.up)
                DesktopCommand.PreviousLibraryPage -> library?.previousPage()
                DesktopCommand.LoadMoreLibrary -> library?.loadMore()
                is DesktopCommand.CreatePlaylist -> library?.playlists?.create(Scopes.LOCAL, command.title)
                is DesktopCommand.RenamePlaylist -> library?.playlists?.rename(Scopes.LOCAL, command.id, command.title)
                is DesktopCommand.DeletePlaylist -> library?.playlists?.delete(Scopes.LOCAL, command.id)
                is DesktopCommand.AddToPlaylist -> library?.playlists?.add(Scopes.LOCAL, command.id, command.track.record())
                is DesktopCommand.RemovePlaylistEntry -> library?.playlists?.remove(Scopes.LOCAL, command.id, command.entryId)
                is DesktopCommand.ReorderPlaylist -> library?.playlists?.reorder(Scopes.LOCAL, command.id, command.entries)
                is DesktopCommand.SetHistoryPrivacy -> library?.setHistoryPrivacy(command.preferences)
                is DesktopCommand.MarkEncoreStorySeen -> {
                    val key = "${command.period.range}:${command.period.start}"
                    mutableState.value = snapshot.copy(encoreSeen = (snapshot.encoreSeen + key).toList().takeLast(256).toSet())
                    persistPlaybackSnapshot()
                }
                DesktopCommand.ClearHistory -> {
                    library?.clearHistory()
                    mutableState.value = snapshot.copy(encoreSeen = emptySet())
                    persistPlaybackSnapshot()
                }
                is DesktopCommand.ToggleSavedTrack -> {
                    check(command.track.id.isNotBlank()) { "Choose a track first" }
                    val data = checkNotNull(library) { "Library storage is unavailable" }
                    val saved = data.playlists.toggleSaved(command.track.record())
                    savedStateDirty = true
                    mutableState.value = snapshot.copy(notificationMessage = if (saved) "Saved locally" else "Removed from local saved tracks")
                }
                is DesktopCommand.DownloadTrack -> {
                    checkNotNull(downloads) { "Downloads need local storage" }
                    if (snapshot.pendingDownloadRemoval == downloads!!.keyFor(command.track)) {
                        downloadRemovalGeneration++
                        mutableState.value = snapshot.copy(pendingDownloadRemoval = null, notificationMessage = "Download kept")
                    }
                    downloads!!.request(command.track)
                }
                is DesktopCommand.PauseDownload -> if (command.paused) downloads?.pause(command.scope, command.id) else downloads?.resume(command.scope, command.id)
                is DesktopCommand.RemoveDownload -> removeDownload(command.scope, command.id)
                DesktopCommand.UndoDownloadRemoval -> {
                    downloadRemovalGeneration++
                    mutableState.value = snapshot.copy(pendingDownloadRemoval = null, notificationMessage = "Download kept")
                }
            }
        }
    }

    /** A finished download is removed after four seconds, so the notice can undo it; anything else goes at once. */
    private fun HostContext.removeDownload(scope: String, id: String) {
        val manager = checkNotNull(downloads)
        val job = manager.repository.get(scope, id)
        if (job?.state == DownloadState.Complete) {
            snapshot.pendingDownloadRemoval?.let { manager.remove(it.first, it.second) }
            val pending = scope to id
            val generation = ++downloadRemovalGeneration
            mutableState.value = snapshot.copy(pendingDownloadRemoval = pending, notificationMessage = "Download removed")
            timer.schedule({
                enqueue {
                    if (snapshot.running && generation == downloadRemovalGeneration) {
                        manager.remove(pending.first, pending.second)
                        mutableState.value = snapshot.copy(pendingDownloadRemoval = null, notificationMessage = null)
                    }
                }
            }, 4, java.util.concurrent.TimeUnit.SECONDS)
        } else {
            manager.remove(scope, id)
        }
    }
}

/** Actor. Loads a page of an album's or artist's tracks from the local library; a newer request wins. */
internal fun HostContext.loadCollection(kind: String, id: String, offset: Long = 0) {
    val data = library ?: return
    require(offset >= 0)
    mutableState.value = snapshot.copy(collectionKind = kind, collectionId = id, collectionTracks = emptyList(), collectionOffset = offset, collectionState = PageState.Loading)
    scope.launch(Dispatchers.IO) {
        try {
            val tracks = data.store.collection(Scopes.LOCAL, kind, id, 500, offset).map(data::song)
            val count = data.store.collectionCount(Scopes.LOCAL, kind, id)
            enqueue {
                if (snapshot.running && snapshot.collectionId == id && snapshot.collectionKind == kind && snapshot.collectionOffset == offset) {
                    mutableState.value = snapshot.copy(collectionTracks = tracks, collectionCount = count, collectionState = if (count == 0L) PageState.NotFound else PageState.Ready(tracks))
                }
            }
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (error: Exception) {
            enqueue {
                if (snapshot.collectionId == id && snapshot.collectionOffset == offset) {
                    mutableState.value = snapshot.copy(collectionState = PageState.Failed(error.message ?: "Collection unavailable", true))
                }
            }
        }
    }
}
