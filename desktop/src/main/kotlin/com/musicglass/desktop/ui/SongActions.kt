package com.musicglass.desktop

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Box
import com.musicglass.desktop.sync.toSyncSong

internal data class ActionContext(
    val dispatch:(DesktopCommand)->Unit,
    val queueEntryId:String?=null,val queueRevision:Long=0,
    val onChoosePlaylist:(()->Unit)?=null,
    val saved:Boolean?=null,
    val neverPlay:List<com.musicglass.data.NeverPlayEntry> = emptyList(),val accountToken:AccountToken?=null,
    val copyText:((String)->Unit)?=null,
    val accountConnected:Boolean=false,val accountLiked:Boolean?=null,val downloaded:Boolean=false,
    val connectedPhones:List<com.musicglass.desktop.sync.PairedPhoneRecord> = emptyList(),
    /** The speed dial's card keys; null where the menu can't pin (owner, 11 December 2026: the phone's menu can). */
    val speedDialKeys:Set<String>?=null,
)

/** A YouTube song as a speed-dial card, as the full player pins it; null for a song with no YouTube ID. */
internal fun songPinCard(song:SongItem):ProviderHomeCard? = publicSongId(song)?.let { id ->
    ProviderHomeCard(song.title,song.artist,song.artworkUrl,videoId=id,kind=CatalogKind.Song,artistId=song.artistId,
        albumId=song.albumId,album=song.album,durationMs=song.durationMs.takeIf{it>0})
}

/**
 * Only actions backed by a real, scoped host operation are offered. "Add to queue" plays next, as
 * Android's single-song action does (`enqueueNext`): after the current song and earlier picks (QueueOrder.nextSlot).
 */
internal fun songActions(song:SongItem,context:ActionContext):List<MenuAction> = buildList {
    if(song.available) {
        add(MenuAction("play","Play",RiffIcons.Play,"Enter") {
            context.dispatch(context.queueEntryId?.let{DesktopCommand.PlayQueueEntry(it,context.queueRevision)}?:DesktopCommand.PlayTrack(song))
        })
        add(MenuAction("queue","Add to queue",RiffIcons.Queue){context.dispatch(DesktopCommand.AddTrackToQueue(song))})
        val syncSong = song.toSyncSong()
        if (syncSong != null && context.connectedPhones.isNotEmpty()) {
            context.connectedPhones.forEach { phone ->
                add(MenuAction("play-on:${phone.id}", "Play on ${phone.name}", RiffIcons.Play) {
                    context.dispatch(DesktopCommand.WifiSync(com.musicglass.desktop.sync.WifiSyncAction.SendRemote(phone.id, com.musicglass.sync.RemoteCommand.PlayOn(listOf(syncSong)))))
                })
                add(MenuAction("queue-on:${phone.id}", "Add to ${phone.name}'s queue", RiffIcons.Queue) {
                    context.dispatch(DesktopCommand.WifiSync(com.musicglass.desktop.sync.WifiSyncAction.SendRemote(phone.id, com.musicglass.sync.RemoteCommand.AddToQueue(listOf(syncSong)))))
                })
            }
        }
    }

    val token=context.accountToken
    val remote=context.accountConnected&&token!=null&&song.accountVideoId()!=null&&!song.isLive&&!song.isEpisode&&song.scope in setOf("local","guest",token.scope)
    // Night 27 November 2026: a live station is not saved on this PC (it has no length and plays only from its stream).
    if(remote||(song.scope in setOf("local","guest")&&!song.isLive))add(MenuAction("save",if(remote)if(context.accountLiked==true)"Unlike on YouTube Music"else"Like on YouTube Music"else when(context.saved){true->"Remove local save";false->"Save locally";null->"Save on this PC"},RiffIcons.Library,"Ctrl+L") {
        // Overnight wireframe, 22 November 2026: "Toggle saved locally" was cut short beside its shortcut. Unknown state saves only.
        context.dispatch(if(remote)DesktopCommand.AccountWrite(AccountWriteAction.Like(song,context.accountLiked!=true,checkNotNull(token)))else DesktopCommand.ToggleSavedTrack(song,onlySave=context.saved==null))
    })
    if(remote)add(MenuAction("account-playlist","Add to playlist (account)",RiffIcons.Add){context.dispatch(DesktopCommand.AccountWrite(AccountWriteAction.Playlists(listOf(song),checkNotNull(token))))})
    context.onChoosePlaylist?.takeIf{!song.scope.startsWith("account_")||context.accountToken?.scope==song.scope}?.let {choose->add(MenuAction("playlist","Add to playlist",RiffIcons.Add,run=choose))}
    // Owner, 11 December 2026: a song already downloaded offers to remove its download instead.
    if(context.downloaded)
        add(MenuAction("remove-download","Remove download",RiffIcons.Trash){context.dispatch(DesktopCommand.RemoveDownload(com.musicglass.data.Scopes.GUEST,song.id))})
    else if(canDownloadSong(song))
        add(MenuAction("download","Download song",RiffIcons.Download){context.dispatch(DesktopCommand.DownloadTrack(song))})
    if(context.downloaded&&!song.isEpisode&&!song.isLive&&song.scope in setOf("local","guest")){
        add(MenuAction("m4a","Export as M4A",RiffIcons.Download){context.dispatch(DesktopCommand.M4aExport(M4aAction.Begin(song)))})
        add(MenuAction("save-clip","Save a clip",RiffIcons.Download){
            val cut = clipFirstCut(song.durationMs)
            // N5: Windows' own save window, as the other exports use. The type follows from the download, so Riff adds it.
            val suggested = clipFileName(song.title, song.artist, cut, "").removeSuffix(".")
            javax.swing.SwingUtilities.invokeLater {
                val owner = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
                    ?: java.awt.Frame.getFrames().firstOrNull { it.isShowing }
                chooseDesktopSaveFile(owner, "Save audio clip", suggested)?.let { file ->
                    context.dispatch(DesktopCommand.SaveClip(song, file, cut, fade = false))
                }
            }
        })
    }
    if(!song.isEpisode&&!song.isLive&&(context.downloaded||song.sourcePath!=null)){
        add(MenuAction("sounds-like","Sounds like this",RiffIcons.GraphicEq){context.dispatch(DesktopCommand.SoundsLikeThis(song))})
    }
    // Owner, 11 December 2026: the phone's song menu pins to the speed dial; so does this one.
    context.speedDialKeys?.let { keys -> songPinCard(song)?.takeIf { !song.isLive && !song.isEpisode }?.let { card ->
        val pinned = card.key() in keys
        add(MenuAction("pin",if(pinned)"Unpin from speed dial" else "Pin to speed dial",RiffIcons.Pin){context.dispatch(DesktopCommand.PinHomeCard(card,!pinned))})
    } }
    if(song.album.isNotBlank())add(MenuAction("album","View album",RiffIcons.Library){context.dispatch(DesktopCommand.OpenSongAlbum(song))})
    if(song.artist.isNotBlank())add(MenuAction("artist","View artist",RiffIcons.Podcasts){context.dispatch(DesktopCommand.OpenSongArtist(song))})
    if(song.title.isNotBlank() && song.artist.isNotBlank())add(MenuAction("background","About this song",RiffIcons.Open){context.dispatch(DesktopCommand.OpenSongBackground(song))})
    addAll(songLinkActions(song,context.copyText))
    val ytId = song.accountVideoId()
    if (ytId != null && !song.isLive) {
        add(MenuAction("not-interested", "Not interested", RiffIcons.RemoveCircle) {
            context.dispatch(
                DesktopCommand.AccountWrite(
                    AccountWriteAction.NotInterested(
                        entry = NotInterestedEntry(key = ytId, title = song.title, subtitle = song.artist, artworkUrl = song.artworkUrl, song = true),
                        expected = context.accountToken,
                    ),
                ),
            )
        })
    }
    addAll(neverPlayActions(song,context.neverPlay,context.accountToken,context.dispatch))
    context.queueEntryId?.let {id->add(MenuAction("remove","Remove from queue",RiffIcons.Close,"Delete"){context.dispatch(DesktopCommand.RemoveQueueEntry(id))})}
}

@Composable internal fun RiffSongContextMenu(song:SongItem,extraActions:List<MenuAction> = emptyList(),selectionKey:String=songSelectionKey(song),openRequests:Int=0,requestAnchor:androidx.compose.ui.geometry.Rect?=null,content:@Composable ()->Unit) {
    val host=LocalDesktopHost.current
    if(host==null){content();return}
    var choosing by remember {mutableStateOf(false)}
    // Owner, 12 December 2026: a song the pointer rests on for a moment is prepared, so its click plays sooner.
    val current by androidx.compose.runtime.rememberUpdatedState(song)
    var resting by remember {mutableStateOf(false)}
    androidx.compose.runtime.LaunchedEffect(resting) {
        if(resting){kotlinx.coroutines.delay(SONG_PREPARE_REST_MS);host.prepareSong(current)}
    }
    Box(androidx.compose.ui.Modifier.pointerInput(Unit){
        awaitPointerEventScope{
            while(true){
                val event=awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                when(event.type){
                    androidx.compose.ui.input.pointer.PointerEventType.Enter->resting=true
                    androidx.compose.ui.input.pointer.PointerEventType.Exit->resting=false
                    androidx.compose.ui.input.pointer.PointerEventType.Press->{resting=false;host.prepareSong(current)}
                }
            }
        }
    }) {
        // Lag audit, 27 November 2026: the host state is read and the actions built only while this menu is open.
        RiffLazyContextMenu(openRequests,requestAnchor,{songMenuActions(host,song,extraActions,selectionKey){choosing=true}},content)
        if(choosing)PlaylistChooser(song,{choosing=false},host::dispatch)
    }
}

private data class SongMenuSlice(
    val accountToken:AccountToken?,
    val neverPlay:List<com.musicglass.data.NeverPlayEntry>,
    val accountConnected:Boolean,
    val accountLiked:Boolean?,
    val downloaded:Boolean,
    val saved:Boolean?,
    val connectedPhones:List<com.musicglass.desktop.sync.PairedPhoneRecord>,
    val speedDialKeys:Set<String>,
)

@Composable private fun songMenuActions(host:DesktopHost,song:SongItem,extraActions:List<MenuAction>,selectionKey:String,choose:()->Unit):List<MenuAction> {
    val selection=LocalRowSelection.current
    val selectionActions=if(selection==null)emptyList()else listOf(MenuAction("select",if(selectionKey in selection.selected)"Unselect"else"Select"){selection.toggle(selectionKey)})
    val observedToken by host.accounts.token.collectAsState()
    val menuSlice by host.collectSlice(song.id,song.scope) { snapshot ->
        val videoId=song.accountVideoId()
        SongMenuSlice(
            accountToken=snapshot.accountToken,
            neverPlay=snapshot.neverPlayEntries,
            accountConnected=canLikeOnAccount(song,snapshot),
            accountLiked=snapshot.accountLikes[videoId]?:if((snapshot.accountLibrary.pages[AccountLibraryKind.Favorites] as? com.musicglass.data.PageState.Ready)?.items.orEmpty().any{it.videoId==videoId})true else null,
            downloaded=isSongDownloaded(snapshot,song),
            saved=if(snapshot.currentTrack.id==song.id&&snapshot.currentTrack.scope==song.scope)snapshot.isCurrentTrackSaved else null,
            connectedPhones=snapshot.wifiSync.pairedPhones.filter{it.id in snapshot.wifiSync.connectedPhoneIds},
            speedDialKeys=snapshot.speedDialPins.mapTo(HashSet()){it.key()},
        )
    }
    val token=menuSlice.accountToken?:observedToken
    val copy=rememberSongLinkCopy(host::dispatch)
    return songActions(song,ActionContext(host::dispatch,onChoosePlaylist=choose,neverPlay=menuSlice.neverPlay,accountToken=token,accountConnected=menuSlice.accountConnected,accountLiked=menuSlice.accountLiked,
        downloaded=menuSlice.downloaded,copyText=copy,saved=menuSlice.saved,connectedPhones=menuSlice.connectedPhones,speedDialKeys=menuSlice.speedDialKeys))+selectionActions+extraActions
}

/** Provider collections offer only their working browse operation; tracks use the song menu. */
@Composable internal fun RiffProviderCardContextMenu(card:ProviderHomeCard,extraActions:List<MenuAction> = emptyList(),owner:String=com.musicglass.data.Scopes.GUEST,content:@Composable ()->Unit) {
    val host=LocalDesktopHost.current
    if(host==null){content();return}
    if(card.videoId!=null)RiffSongContextMenu(card.song(owner),extraActions,content=content)
    else RiffContextMenu(listOfNotNull(card.browseId?.let {id->
        MenuAction("open","Open collection",RiffIcons.Open){host.dispatch(DesktopCommand.BrowseProvider(id,accountScope=owner.takeIf{it.startsWith("account_")}))}
    })+extraActions,content=content)
}

/** Whether [song] has a finished download (the download store keys every YouTube song by its id), not one being removed. */
internal fun isSongDownloaded(snapshot:HostSnapshot,song:SongItem):Boolean=
    snapshot.pendingDownloadRemoval!=(com.musicglass.data.Scopes.GUEST to song.id)&&
        snapshot.downloads.any{it.job.state==com.musicglass.data.DownloadState.Complete&&it.job.trackId==song.id}

private const val SONG_PREPARE_REST_MS = 250L
