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
    private fun edit(id:String,said:String=PLAYLIST_UPDATED,action:(PlaylistRepository)->Unit) {
        val repository=checkNotNull(host.library){"Library unavailable"}.playlists
        val before=repository.snapshotLocal(playlistId(id),playlistScope(id))
        action(repository);undo=before
        host.mutableState.value=host.snapshot.copy(playlistUndoAvailable=true,notificationMessage=said,undoMessage=said,clearedSearches=null)
        val generation=++undoGeneration
        host.timer.schedule({host.enqueue{
            if(host.snapshot.running&&undoGeneration==generation) {
                undo=null
                host.mutableState.value=host.snapshot.copy(playlistUndoAvailable=false,notificationMessage=host.snapshot.notificationMessage?.takeUnless{it==said})
            }
        }},UNDO_FALLBACK_S,java.util.concurrent.TimeUnit.SECONDS)
    }
    fun handle(command: DesktopCommand.Library) {
        with(host) {
            when (command) {
                is DesktopCommand.AccountWrite -> accountWrites.handle(command.action)
                is DesktopCommand.SetNeverPlay -> changeNeverPlay(command.entry,command.blocked,command.expected)
                is DesktopCommand.NeverPlaySelection -> blockSelection(command.tracks,command.expected)
                is DesktopCommand.AddSelectionToPlaylist -> {
                    if(!accounts.isCurrent(command.expected)){mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Selection cleared: account changed");return}
                    require(command.tracks.size in 1..5000)
                    val targetScope=playlistScope(command.id)
                    val songs=command.tracks.filter{it.available&&!it.isLive&&!it.isEpisode&&it.scope in setOf("local","guest",command.expected.scope)&&(!it.scope.startsWith("account_")||it.scope==targetScope)}
                    val result=checkNotNull(library){"Library unavailable"}.playlists.addBatchLocal(playlistId(command.id),songs.map{it.record()},playlistScope(command.id))
                    savedStateDirty=true
                    mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="${result.first} added to local playlist; ${result.second} already there or repeated; ${command.tracks.size-songs.size} unavailable or unsupported")
                }
                is DesktopCommand.DownloadSelection -> {
                    if(!accounts.isCurrent(command.expected)){mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Selection cleared: account changed");return}
                    require(command.tracks.size in 1..5000)
                    val manager=checkNotNull(downloads){"Downloads need local storage"}
                    val seen=manager.repository.list().mapTo(hashSetOf()){it.scope to it.trackId}
                    var skipped=0;val wanted=ArrayList<SongItem>()
                    for(song in command.tracks){
                        if(!canDownloadSong(song)){skipped++;continue}
                        val key=manager.keyFor(song)
                        if(!seen.add(key)){skipped++;continue}
                        wanted.add(song)
                    }
                    // K8: one save for the whole selection; one per song held up play and pause for seconds.
                    val added=manager.requestAll(wanted);val failed=wanted.size-added
                    mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="$added download requests added; $skipped already present, repeated or not downloadable; $failed failed")
                }
                is DesktopCommand.Scrobble -> { val service=scrobbling?:return;scope.launch(Dispatchers.IO){service.act(command.action)} }
                is DesktopCommand.PlaylistLink -> playlistLinks.handle(command.action)
                is DesktopCommand.PlaylistImport -> { if(command.action is PlaylistImportAction.Read)host.handle(DesktopCommand.SetRoute(WorkspaceRoute.ImportPlaylist));playlistImports.handle(command.action,command.expected) }
                is DesktopCommand.PreviewAndroidBackup -> previewAndroidBackup(command.file)
                DesktopCommand.ImportAndroidBackup -> importAndroidBackup()
                DesktopCommand.CancelDataTransfer -> cancelDataTransfer()
                is DesktopCommand.ExportDesktopBackup -> exportDesktopBackup(command.file)
                is DesktopCommand.RegisterLibraryRoot -> checkNotNull(library) { "Library storage is unavailable" }.register(command.directory)
                DesktopCommand.ReloadLocalCollection ->
                    snapshot.collectionKind?.let { kind -> snapshot.collectionId?.let { id -> loadCollection(kind, id) } }
                is DesktopCommand.MovePlaylistEntry -> edit(command.id){it.moveTo(playlistScope(command.id), playlistId(command.id), command.entry, command.index)}
                is DesktopCommand.CreatePlaylistFromTracks -> {
                    if(command.expected!=null&&!accounts.isCurrent(command.expected))return
                    require(command.tracks.size in 1..5000)
                    val target=if(command.tracks.any{it.scope.startsWith("account_")})accounts.token.value.scope else Scopes.LOCAL
                    check(command.tracks.all{!it.scope.startsWith("account_")||it.scope==target}){"Keep account songs in their owner's playlists"}
                    val repo=checkNotNull(library){"Library unavailable"}.playlists
                    repo.createFromTracks(target,command.title.trim(),command.tracks.map{it.record()})
                    mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage="Saved ${counted(command.tracks.size, "song")} to ${command.title.take(100)} on this PC")
                }
                is DesktopCommand.CreatePlaylist -> library?.playlists?.create(Scopes.LOCAL, command.title)
                is DesktopCommand.RenamePlaylist -> library?.playlists?.rename(playlistScope(command.id), playlistId(command.id), command.title)
                is DesktopCommand.DeletePlaylist -> edit(command.id,PLAYLIST_DELETED){it.delete(playlistScope(command.id), playlistId(command.id))}
                is DesktopCommand.AddToPlaylist -> {
                    val target=playlistScope(command.id);check(!command.track.scope.startsWith("account_")||command.track.scope==target){"Keep account-only songs in their owning account's playlists"}
                    val data=checkNotNull(library){"Library unavailable"}
                    data.playlists.add(target,playlistId(command.id),command.track.record())
                    val name=snapshot.libraryPlaylists.firstOrNull{it.id==command.id}?.name
                    mutableState.value=snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage=if(name.isNullOrBlank())"Added to playlist" else "Added to ${name.take(100)}")
                }
                is DesktopCommand.RemovePlaylistEntries -> if(command.entryIds.isNotEmpty())edit(command.id){repo->command.entryIds.forEach{repo.remove(playlistScope(command.id),playlistId(command.id),it)}}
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
                    val seen = snapshot.encoreSeen
                    encoreMixes.accountChanged();library?.clearHistoryScope(command.scope,command.sinceMs)
                    mutableState.value = snapshot.copy(encoreSeen = emptySet(), historyEdits = snapshot.historyEdits + 1, noticeSerial = snapshot.noticeSerial + 1,
                        notificationMessage = HISTORY_CLEARED, undoMessage = HISTORY_CLEARED, undoCommand = HISTORY_CLEARED to DesktopCommand.UndoClearHistory(seen))
                    persistPlaybackSnapshot()
                }
                is DesktopCommand.UndoClearHistory -> {
                    encoreMixes.accountChanged()
                    val back = library?.bringBackHistory() == true
                    mutableState.value = snapshot.copy(encoreSeen = snapshot.encoreSeen + command.seen, historyEdits = snapshot.historyEdits + 1, undoMessage = null, undoCommand = null,
                        noticeSerial = snapshot.noticeSerial + 1, notificationMessage = if (back) "Listening history restored" else "The history could not be brought back")
                    persistPlaybackSnapshot()
                }
                is DesktopCommand.ToggleSavedTrack -> {
                    check(command.track.id.isNotBlank()) { "Choose a track first" }
                    val data = checkNotNull(library) { "Library storage is unavailable" }
                    if (command.onlySave && data.playlists.isSaved(command.track.id)) {
                        mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = "Already saved on this PC");return
                    }
                    val saved = data.playlists.toggleSaved(command.track.record())
                    savedStateDirty = true
                    mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = if (saved) "Saved locally" else "Removed from local saved tracks")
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
                        mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = "This track cannot be downloaded")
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
                is DesktopCommand.RemoveDownloads -> removeDownloads(command.keys)
                is DesktopCommand.RescanFolder -> library?.rescan(command.id)
                is DesktopCommand.StopWatchingFolder -> {
                    val name = snapshot.watchedFolders.firstOrNull { it.id == command.id }?.path
                    library?.stopWatching(command.id)
                    mutableState.value = snapshot.copy(noticeSerial = snapshot.noticeSerial + 1, notificationMessage = "Riff no longer watches ${name ?: "this folder"}. The files stay where they are")
                }
                is DesktopCommand.KeepDownloaded -> keptDownloads.keep(command.playlist)
                is DesktopCommand.StopKeepingDownloaded -> keptDownloads.stop(command.id)
                DesktopCommand.RemoveAllDownloads -> downloads?.let { manager ->
                    mutableState.value = snapshot.copy(pendingDownloadRemoval = null, notificationMessage = "All downloads removed", undoMessage = null)
                    ++downloadRemovalGeneration
                    keptCollections.clear()
                    // One save for all of them: one each held up play and pause while a long list was removed.
                    manager.removeAll()
                }
                DesktopCommand.UndoDownloadRemoval -> {
                    downloadRemovalGeneration++
                    mutableState.value = snapshot.copy(pendingDownloadRemoval = null, pendingDownloadRemovals = emptyList(),
                        notificationMessage = if (snapshot.pendingDownloadRemovals.isEmpty()) "Download kept" else "Downloads kept")
                }
            }
        }
    }

    /** Feature 12: the same wait as for one, and one Undo for all of them. */
    private fun HostContext.removeDownloads(keys: List<Pair<String, String>>) {
        val manager = checkNotNull(downloads)
        val done = snapshot.pendingDownloadRemovals + listOfNotNull(snapshot.pendingDownloadRemoval)
        if (done.isNotEmpty()) scope.launch(kotlinx.coroutines.Dispatchers.IO) { manager.removeMany(done) }
        if (keys.isEmpty()) return
        val generation = ++downloadRemovalGeneration
        mutableState.value = snapshot.copy(pendingDownloadRemoval = null, pendingDownloadRemovals = keys.toList(), noticeSerial = snapshot.noticeSerial + 1,
            notificationMessage = DOWNLOADS_REMOVED, undoMessage = DOWNLOADS_REMOVED, clearedSearches = null)
        timer.schedule({ enqueue { if (snapshot.running && generation == downloadRemovalGeneration) {
            scope.launch(kotlinx.coroutines.Dispatchers.IO) { manager.removeMany(keys) }
            mutableState.value = snapshot.copy(pendingDownloadRemovals = emptyList(), notificationMessage = snapshot.notificationMessage?.takeUnless { it == DOWNLOADS_REMOVED })
        } } }, UNDO_FALLBACK_S, java.util.concurrent.TimeUnit.SECONDS)
    }

    /**
     * A finished download is removed when its notice goes, so the notice can undo it (K12: the notice waits under the
     * pointer; a timer of our own used to end it early). The long timer only covers a window that shows no notices.
     */
    private fun HostContext.removeDownload(scope: String, id: String) {
        val manager = checkNotNull(downloads)
        val job = manager.repository.get(scope, id)
        if (job?.state == DownloadState.Complete) {
            snapshot.pendingDownloadRemoval?.let { manager.remove(it.first, it.second) }
            snapshot.pendingDownloadRemovals.takeIf { it.isNotEmpty() }?.let { keys -> this@removeDownload.scope.launch(kotlinx.coroutines.Dispatchers.IO) { manager.removeMany(keys) } }
            val pending = scope to id
            val generation = ++downloadRemovalGeneration
            mutableState.value = snapshot.copy(pendingDownloadRemoval = pending, pendingDownloadRemovals = emptyList(), notificationMessage = DOWNLOAD_REMOVED, undoMessage = DOWNLOAD_REMOVED, clearedSearches = null)
            timer.schedule({
                enqueue {
                    if (snapshot.running && generation == downloadRemovalGeneration) {
                        manager.remove(pending.first, pending.second)
                        mutableState.value = snapshot.copy(pendingDownloadRemoval = null,
                            notificationMessage = snapshot.notificationMessage?.takeUnless { it == DOWNLOAD_REMOVED })
                    }
                }
            }, UNDO_FALLBACK_S, java.util.concurrent.TimeUnit.SECONDS)
        } else {
            manager.remove(scope, id)
        }
    }
}

/** How long an undo outlives its command when no notice is there to end it. */
private const val UNDO_FALLBACK_S = 60L

/** Actor. Loads all of an album's or artist's tracks from the local library; a newer request wins. */
internal fun HostContext.loadCollection(kind: String, id: String) {
    val data = library ?: return
    val generation=++collectionGeneration
    // 23 December 2026: Back to an album showed an empty page for a moment and lost the place in its list. The last few stay.
    val kept=keptCollections[kind to id]
    mutableState.value = if(kept!=null)snapshot.copy(collectionKind = kind, collectionId = id, collectionHeader=kept.first,collectionTracks = kept.second, collectionCount = kept.second.size.toLong(), collectionState = PageState.Ready(kept.second))
        else snapshot.copy(collectionKind = kind, collectionId = id, collectionHeader=null,collectionTracks = emptyList(), collectionState = PageState.Loading)
    scope.launch(Dispatchers.IO) {
        try {
            val info=data.store.collectionRecords(Scopes.LOCAL,if(kind=="album")LibraryCollectionKind.ALBUM else LibraryCollectionKind.ARTIST,listOf(id)).singleOrNull()
            val header=info?.let{CollectionCard(it.id,it.title,it.subtitle,it.trackCount,data.song(it.representative))}
            val tracks = allPages { limit, offset -> data.store.collection(Scopes.LOCAL, kind, id, limit, offset) }.map(data::song)
            val count = tracks.size.toLong()
            enqueue {
                if (snapshot.running && collectionGeneration==generation && snapshot.collectionId == id && snapshot.collectionKind == kind) {
                    if(count==0L)keptCollections.remove(kind to id) else keptCollections[kind to id]=header to tracks
                    mutableState.value = snapshot.copy(collectionHeader=header,collectionTracks = tracks, collectionCount = count, collectionState = if (count == 0L) PageState.NotFound else PageState.Ready(tracks))
                }
            }
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (error: Exception) {
            enqueue {
                if (snapshot.running && collectionGeneration==generation && snapshot.collectionId == id && snapshot.collectionKind == kind) {
                    mutableState.value = snapshot.copy(collectionState = PageState.Failed(error.message ?: "Collection unavailable", true, offline = isOfflineFailure(error)))
                }
            }
        }
    }
}
