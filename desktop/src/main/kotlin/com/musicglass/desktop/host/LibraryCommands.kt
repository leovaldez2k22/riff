package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * PLAN.md Task 3.6: the local library, playlists, history, saved tracks and downloads. Moved from `DesktopHost.handle`
 * without a behaviour change.
 */
internal class LibraryCommands(private val host: HostContext) {
    private var undo:PlaylistUndo?=null
    private var undoGeneration=0L
    private fun playlistId(id:String)=host.snapshot.libraryPlaylists.firstOrNull{it.id==id}?.storageId?:id
    private fun playlistScope(id:String)=(host.snapshot.libraryPlaylists.firstOrNull{it.id==id}?.scope?:Scopes.LOCAL).also{check(it in setOf(Scopes.LOCAL,host.accounts.token.value.scope)){"Playlist owner changed"}}
    private fun edit(id:String,action:(PlaylistRepository)->Unit) {
        val repository=checkNotNull(host.library){"Library unavailable"}.playlists
        val before=repository.snapshotLocal(playlistId(id),playlistScope(id))
        action(repository);undo=before
        host.mutableState.value=host.snapshot.copy(playlistUndoAvailable=true,notificationMessage="Local playlist updated",undoMessage="Local playlist updated",clearedSearches=null)
        val generation=++undoGeneration
        host.timer.schedule({host.enqueue{
            if(host.snapshot.running&&undoGeneration==generation) {
                undo=null
                host.mutableState.value=host.snapshot.copy(playlistUndoAvailable=false,notificationMessage=host.snapshot.notificationMessage?.takeUnless{it=="Local playlist updated"})
            }
        }},5,java.util.concurrent.TimeUnit.SECONDS)
    }
    fun handle(command: DesktopCommand.Library) {
        with(host) {
            when (command) {
                is DesktopCommand.AccountWrite -> accountWrites.handle(command.action)
                is DesktopCommand.SetNeverPlay -> changeNeverPlay(command.entry,command.blocked,command.expected)
                is DesktopCommand.NeverPlaySelection -> blockSelection(command.tracks,command.expected)
                is DesktopCommand.AddSelectionToPlaylist -> {
                    if(!accounts.isCurrent(command.expected)){mutableState.value=snapshot.copy(notificationMessage="Selection cleared: account changed");return}
                    require(command.tracks.size in 1..5000)
                    val targetScope=playlistScope(command.id)
                    val songs=command.tracks.filter{it.available&&!it.isLive&&!it.isEpisode&&it.scope in setOf("local","guest",command.expected.scope)&&(!it.scope.startsWith("account_")||it.scope==targetScope)}
                    val result=checkNotNull(library){"Library unavailable"}.playlists.addBatchLocal(playlistId(command.id),songs.map{it.record()},playlistScope(command.id))
                    savedStateDirty=true
                    mutableState.value=snapshot.copy(notificationMessage="${result.first} added to local playlist; ${result.second} already there or repeated; ${command.tracks.size-songs.size} unavailable or unsupported")
                }
                is DesktopCommand.DownloadSelection -> {
                    if(!accounts.isCurrent(command.expected)){mutableState.value=snapshot.copy(notificationMessage="Selection cleared: account changed");return}
                    require(command.tracks.size in 1..5000)
                    val manager=checkNotNull(downloads){"Downloads need local storage"}
                    val seen=manager.repository.list().mapTo(hashSetOf()){it.scope to it.trackId}
                    var added=0;var skipped=0;var failed=0
                    for(song in command.tracks){
                        if(!song.available||song.isLive||song.isEpisode||song.scope !in setOf("local","guest")||!song.playbackSource.startsWith("youtube:")){skipped++;continue}
                        val key=manager.keyFor(song)
                        if(!seen.add(key)){skipped++;continue}
                        try{manager.request(song);added++}catch(_:Exception){failed++}
                    }
                    mutableState.value=snapshot.copy(notificationMessage="$added download requests added; $skipped already present, repeated or not downloadable; $failed failed")
                }
                is DesktopCommand.Scrobble -> { val service=scrobbling?:return;scope.launch(Dispatchers.IO){service.act(command.action)} }
                is DesktopCommand.PlaylistImport -> { if(command.action is PlaylistImportAction.Read)host.handle(DesktopCommand.SetRoute(WorkspaceRoute.ImportPlaylist));playlistImports.handle(command.action,command.expected) }
                is DesktopCommand.PreviewAndroidBackup -> previewAndroidBackup(command.file)
                DesktopCommand.ImportAndroidBackup -> importAndroidBackup()
                DesktopCommand.CancelDataTransfer -> cancelDataTransfer()
                is DesktopCommand.ExportDesktopBackup -> exportDesktopBackup(command.file)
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
                is DesktopCommand.MovePlaylistOccurrence -> edit(command.id){it.moveBy(playlistScope(command.id), playlistId(command.id), command.entry, command.up)}
                DesktopCommand.PreviousLibraryPage -> library?.previousPage()
                DesktopCommand.LoadMoreLibrary -> library?.loadMore()
                is DesktopCommand.CreatePlaylistFromTracks -> {
                    if(command.expected!=null&&!accounts.isCurrent(command.expected))return
                    require(command.tracks.size in 1..5000)
                    val target=if(command.tracks.any{it.scope.startsWith("account_")})accounts.token.value.scope else Scopes.LOCAL
                    check(command.tracks.all{!it.scope.startsWith("account_")||it.scope==target}){"Keep account songs in their owner's playlists"}
                    val repo=checkNotNull(library){"Library unavailable"}.playlists
                    repo.createFromTracks(target,command.title.trim(),command.tracks.map{it.record()})
                    mutableState.value=snapshot.copy(notificationMessage="Saved ${counted(command.tracks.size, "song")} to ${command.title.take(100)} on this PC")
                }
                is DesktopCommand.CreatePlaylist -> library?.playlists?.create(Scopes.LOCAL, command.title)
                is DesktopCommand.RenamePlaylist -> library?.playlists?.rename(playlistScope(command.id), playlistId(command.id), command.title)
                is DesktopCommand.DeletePlaylist -> edit(command.id){it.delete(playlistScope(command.id), playlistId(command.id))}
                is DesktopCommand.AddToPlaylist -> {
                    val target=playlistScope(command.id);check(!command.track.scope.startsWith("account_")||command.track.scope==target){"Keep account-only songs in their owning account's playlists"}
                    library?.playlists?.add(target,playlistId(command.id),command.track.record())
                }
                is DesktopCommand.RemovePlaylistEntry -> edit(command.id){it.remove(playlistScope(command.id), playlistId(command.id), command.entryId)}
                is DesktopCommand.ReorderPlaylist -> edit(command.id){it.reorder(playlistScope(command.id), playlistId(command.id), command.entries)}
                is DesktopCommand.SortPlaylist -> edit(command.id){it.sortLocal(playlistId(command.id),command.sort,command.descending,playlistScope(command.id))}
                DesktopCommand.UndoPlaylistEdit -> undo?.takeIf{snapshot.playlistUndoAvailable&&it.playlist.scope in setOf(Scopes.LOCAL,accounts.token.value.scope)}?.let{before->
                    checkNotNull(library).playlists.restoreLocal(before);undo=null;undoGeneration++
                    mutableState.value=snapshot.copy(playlistUndoAvailable=false,notificationMessage="Playlist restored")
                }
                is DesktopCommand.SetHistoryPrivacy -> {encoreMixes.accountChanged();library?.setHistoryPrivacy(command.preferences)}
                is DesktopCommand.MarkEncoreStorySeen -> {
                    val key = "${command.period.range}:${command.period.start}"
                    mutableState.value = snapshot.copy(encoreSeen = (snapshot.encoreSeen + key).toList().takeLast(256).toSet())
                    persistPlaybackSnapshot()
                }
                DesktopCommand.ClearHistory -> {
                    encoreMixes.accountChanged();library?.clearHistory()
                    mutableState.value = snapshot.copy(encoreSeen = emptySet())
                    persistPlaybackSnapshot()
                }
                is DesktopCommand.ClearHistoryRange -> {
                    encoreMixes.accountChanged();library?.clearHistoryScope(command.scope,command.sinceMs)
                    mutableState.value = snapshot.copy(encoreSeen = emptySet())
                    persistPlaybackSnapshot()
                }
                is DesktopCommand.ToggleSavedTrack -> {
                    check(command.track.id.isNotBlank()) { "Choose a track first" }
                    val data = checkNotNull(library) { "Library storage is unavailable" }
                    if (command.onlySave && data.playlists.isSaved(command.track.id)) {
                        mutableState.value = snapshot.copy(notificationMessage = "Already saved on this PC");return
                    }
                    val saved = data.playlists.toggleSaved(command.track.record())
                    savedStateDirty = true
                    mutableState.value = snapshot.copy(notificationMessage = if (saved) "Saved locally" else "Removed from local saved tracks")
                }
                is DesktopCommand.SetDownloadFolder -> {
                    val manager=checkNotNull(downloads){"Download storage unavailable"}
                    manager.selectFolder(command.folder)
                    mutableState.value=snapshot.copy(downloadFolder=manager.selectedFolder)
                }
                is DesktopCommand.Blend -> blend.handle(command.action)
                is DesktopCommand.M4aExport -> m4aExport.handle(command.action)
                is DesktopCommand.DownloadTrack -> {
                    checkNotNull(downloads) { "Downloads need local storage" }
                    if (!canDownloadSong(command.track)) {
                        mutableState.value = snapshot.copy(notificationMessage = "This track cannot be downloaded")
                        return
                    }
                    if (snapshot.pendingDownloadRemoval == downloads!!.keyFor(command.track)) {
                        downloadRemovalGeneration++
                        mutableState.value = snapshot.copy(pendingDownloadRemoval = null, notificationMessage = "Download kept")
                    }
                    downloads!!.request(command.track)
                }
                is DesktopCommand.PauseDownload -> if (command.paused) downloads?.pause(command.scope, command.id) else downloads?.resume(command.scope, command.id)
                is DesktopCommand.RemoveDownload -> removeDownload(command.scope, command.id)
                DesktopCommand.RemoveAllDownloads -> downloads?.let { manager ->
                    mutableState.value = snapshot.copy(pendingDownloadRemoval = null, notificationMessage = "All downloads removed", undoMessage = null)
                    ++downloadRemovalGeneration
                    manager.repository.list().forEach { manager.remove(it.scope, it.trackId) }
                }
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
            mutableState.value = snapshot.copy(pendingDownloadRemoval = pending, notificationMessage = "Download removed", undoMessage = "Download removed", clearedSearches = null)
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
    val generation=++collectionGeneration
    mutableState.value = snapshot.copy(collectionKind = kind, collectionId = id, collectionHeader=null,collectionTracks = emptyList(), collectionOffset = offset, collectionState = PageState.Loading)
    scope.launch(Dispatchers.IO) {
        try {
            val info=data.store.collectionRecords(Scopes.LOCAL,if(kind=="album")LibraryCollectionKind.ALBUM else LibraryCollectionKind.ARTIST,listOf(id)).singleOrNull()
            val header=info?.let{CollectionCard(it.id,it.title,it.subtitle,it.trackCount,data.song(it.representative))}
            val tracks = data.store.collection(Scopes.LOCAL, kind, id, 500, offset).map(data::song)
            val count = data.store.collectionCount(Scopes.LOCAL, kind, id)
            enqueue {
                if (snapshot.running && collectionGeneration==generation && snapshot.collectionId == id && snapshot.collectionKind == kind && snapshot.collectionOffset == offset) {
                    mutableState.value = snapshot.copy(collectionHeader=header,collectionTracks = tracks, collectionCount = count, collectionState = if (count == 0L) PageState.NotFound else PageState.Ready(tracks))
                }
            }
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (error: Exception) {
            enqueue {
                if (snapshot.running && collectionGeneration==generation && snapshot.collectionId == id && snapshot.collectionKind == kind && snapshot.collectionOffset == offset) {
                    mutableState.value = snapshot.copy(collectionState = PageState.Failed(error.message ?: "Collection unavailable", true, offline = isOfflineFailure(error)))
                }
            }
        }
    }
}
