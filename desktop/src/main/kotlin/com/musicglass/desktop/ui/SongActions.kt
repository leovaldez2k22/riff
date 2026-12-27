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
    /** N14: opens the dialog that chooses which part of the song to save. */
    val onSaveClip:(()->Unit)?=null,
)

/** A YouTube song as a speed-dial card, as the full player pins it; null for a song with no YouTube ID. */
internal fun songPinCard(song:SongItem):ProviderHomeCard? = publicSongId(song)?.let { id ->
    ProviderHomeCard(song.title,song.artist,song.artworkUrl,videoId=id,kind=CatalogKind.Song,artistId=song.artistId,
        albumId=song.albumId,album=song.album,durationMs=song.durationMs.takeIf{it>0})
}

/**
 * Only actions backed by a real, scoped host operation are offered. "Play next" is the only queue action
 * (owner, 24 December 2026): right after the song playing (QueueOrder.nextSlot).
 */
internal fun songActions(song:SongItem,context:ActionContext):List<MenuAction> = buildList {
    if(stationKeyId(song.id)!=null) {
        add(MenuAction("play","Play",RiffIcons.Play,"Enter"){context.dispatch(context.queueEntryId?.let{DesktopCommand.PlayQueueEntry(it,context.queueRevision)}?:DesktopCommand.PlayTrack(song))})
        return@buildList
    }
    if(song.available) {
        add(MenuAction("play","Play",RiffIcons.Play,"Enter") {
            context.dispatch(context.queueEntryId?.let{DesktopCommand.PlayQueueEntry(it,context.queueRevision)}?:DesktopCommand.PlayTrack(song))
        })
        add(MenuAction("queue","Play next",RiffIcons.Queue){context.dispatch(DesktopCommand.AddTrackToQueue(song))})
        // Feature 23: a song's radio from every page; it stood in two private menus only.
        song.accountVideoId()?.takeIf{!song.isLive&&!song.isEpisode}?.let{id->
            add(MenuAction("radio","Start radio",RiffIcons.Radio){context.dispatch(DesktopCommand.PlayStation(songStation(id),"${song.title} radio",song.scope))})
            if(song.artist.isNotBlank())add(MenuAction("video","Watch video",RiffIcons.TwoToneTv){context.dispatch(DesktopCommand.WatchMusicVideo(song))})
        }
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
        context.onSaveClip?.let{choose->add(MenuAction("save-clip","Save a clip",RiffIcons.Download,run=choose))}
    }
    // Owner, 11 December 2026: the phone's song menu pins to the speed dial; so does this one.
    context.speedDialKeys?.let { keys -> songPinCard(song)?.takeIf { !song.isLive && !song.isEpisode }?.let { card ->
        val pinned = card.key() in keys
        add(MenuAction("pin",if(pinned)"Unpin from speed dial" else "Pin to speed dial",RiffIcons.Pin){context.dispatch(DesktopCommand.PinHomeCard(card,!pinned))})
    } }
    if(song.album.isNotBlank())add(MenuAction("album","View album",RiffIcons.Library){context.dispatch(DesktopCommand.OpenSongAlbum(song))})
    if(song.artist.isNotBlank())add(MenuAction("artist","View artist",RiffIcons.Podcasts){context.dispatch(DesktopCommand.OpenSongArtist(song))})
    if(song.title.isNotBlank() && song.artist.isNotBlank())add(MenuAction("background","About this song",RiffIcons.Open){context.dispatch(DesktopCommand.OpenSongBackground(song))})
    if(song.title.isNotBlank()&&!song.isLive)add(MenuAction("history","History in Encore",RiffIcons.EncoreBars){context.dispatch(DesktopCommand.ShowSongHistory(song))})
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

@Composable internal fun RiffSongContextMenu(song:SongItem,extraActions:List<MenuAction> = emptyList(),selectionKey:String=songSelectionKey(song),openRequests:Int=0,requestAnchor:androidx.compose.ui.geometry.Rect?=null,
    dispatch:HostCommandSink?=null,more:@Composable ()->List<MenuAction> = {emptyList()},content:@Composable ()->Unit) {
    val host=LocalDesktopHost.current
    if(host==null){
        if(dispatch==null)content() else RiffLazyContextMenu(openRequests,requestAnchor,{withPageActions(songActions(song,ActionContext(dispatch)),more()+extraActions)},content)
        return
    }
    var choosing by remember {mutableStateOf(false)}
    var clipping by remember {mutableStateOf(false)}
    Box(androidx.compose.ui.Modifier.preparesSong(song)) {
        // Lag audit, 27 November 2026: the host state is read and the actions built only while this menu is open.
        RiffLazyContextMenu(openRequests,requestAnchor,{songMenuActions(host,song,extraActions+more(),selectionKey,clip={clipping=true}){choosing=true}},content)
        if(choosing)PlaylistChooser(song,{choosing=false},host::dispatch)
        if(clipping)SaveClipDialog(song,{clipping=false},host::dispatch)
    }
}

/** Owner, 12 December 2026: a song the pointer rests on for a moment is prepared, so its click plays sooner. */
@Composable internal fun androidx.compose.ui.Modifier.preparesSong(song:SongItem):androidx.compose.ui.Modifier {
    val host=LocalDesktopHost.current?:return this
    val current by androidx.compose.runtime.rememberUpdatedState(song)
    var resting by remember {mutableStateOf(false)}
    androidx.compose.runtime.LaunchedEffect(resting) {
        if(resting){kotlinx.coroutines.delay(SONG_PREPARE_REST_MS);host.prepareSong(current)}
    }
    return this.pointerInput(Unit){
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
    }
}

/** The same menu for a page that opens it itself (a list that keeps which row it is for). */
@Composable internal fun SongMenuPopup(song:SongItem,anchor:androidx.compose.ui.geometry.Rect?,expanded:Boolean,selectionKey:String,dispatch:HostCommandSink,more:@Composable ()->List<MenuAction>,onDismiss:()->Unit) {
    val host=LocalDesktopHost.current
    var choosing by remember(song) {mutableStateOf(false)}
    var clipping by remember(song) {mutableStateOf(false)}
    var built by remember {mutableStateOf(false)}
    androidx.compose.runtime.LaunchedEffect(expanded){if(expanded)built=true else {kotlinx.coroutines.delay(GlassMotion.selectionMs.toLong()+150L);built=false}}
    if(expanded||built)RiffMenuPopup(if(host==null)withPageActions(songActions(song,ActionContext(dispatch)),more()) else songMenuActions(host,song,more(),selectionKey,clip={clipping=true}){choosing=true},
        buttonAnchor=anchor,expanded=expanded,onDismiss=onDismiss)
    if(choosing)PlaylistChooser(song,{choosing=false},dispatch)
    if(clipping)SaveClipDialog(song,{clipping=false},dispatch)
}

/**
 * A page may know better: its own action stands where the general one of the same name stood, and a download it can remove is
 * not offered again. Every menu goes through here (25 December 2026: only the ones without the app behind them did, so
 * Downloads offered "Remove download" twice).
 */
internal fun withPageActions(general:List<MenuAction>,own:List<MenuAction>):List<MenuAction> {
    val better=own.associateBy{it.id};val known=general.mapTo(HashSet()){it.id}
    return general.filterNot{it.id=="download"&&"remove-download" in better}.map{better[it.id]?:it}+own.filterNot{it.id in known}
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

@Composable private fun songMenuActions(host:DesktopHost,song:SongItem,extraActions:List<MenuAction>,selectionKey:String,clip:()->Unit,choose:()->Unit):List<MenuAction> {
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
    return withPageActions(songActions(song,ActionContext(host::dispatch,onChoosePlaylist=choose,onSaveClip=clip,neverPlay=menuSlice.neverPlay,accountToken=token,accountConnected=menuSlice.accountConnected,accountLiked=menuSlice.accountLiked,
        downloaded=menuSlice.downloaded,copyText=copy,saved=menuSlice.saved,connectedPhones=menuSlice.connectedPhones,speedDialKeys=menuSlice.speedDialKeys))+selectionActions,extraActions)
}

/** An album, playlist, artist or show from its cover (features 8, 23 and 30); a song uses the song menu. */
@Composable internal fun RiffProviderCardContextMenu(card:ProviderHomeCard,extraActions:List<MenuAction> = emptyList(),owner:String=com.musicglass.data.Scopes.GUEST,openRequests:Int=0,requestAnchor:androidx.compose.ui.geometry.Rect?=null,content:@Composable ()->Unit) {
    val host=LocalDesktopHost.current
    if(host==null){content();return}
    if(card.videoId!=null)RiffSongContextMenu(card.song(owner),extraActions,openRequests=openRequests,requestAnchor=requestAnchor,content=content)
    else RiffLazyContextMenu(openRequests,requestAnchor,{
        val phones by host.collectSlice(Unit){s->s.wifiSync.pairedPhones.filter{it.id in s.wifiSync.connectedPhoneIds}}
        collectionActions(card,owner,phones.firstOrNull()?.name,host::dispatch)+extraActions
    },content)
}

/** The menu of a cover that may stand for nothing on YouTube Music (a mood, something on this PC). */
@Composable internal fun CardMenu(card:ProviderHomeCard?,owner:String,content:@Composable ()->Unit) {
    if(card==null||(card.browseId==null&&card.videoId==null))content() else RiffProviderCardContextMenu(card,owner=owner,content=content)
}

/** What can be done with a collection of YouTube Music without opening it. */
internal fun collectionActions(card:ProviderHomeCard,owner:String,phone:String?,dispatch:HostCommandSink):List<MenuAction> = buildList {
    val id=card.browseId?:return@buildList
    val account=owner.takeIf{it.startsWith("account_")}
    val artist=card.kind==CatalogKind.Artist
    add(MenuAction("open",if(artist)"Open artist" else "Open",RiffIcons.Open){if(artist)dispatch(DesktopCommand.OpenArtistDetail(id)) else dispatch(DesktopCommand.BrowseProvider(id,accountScope=account))})
    if(!playsFromCover(card))return@buildList
    fun use(way:CollectionUse)=dispatch(DesktopCommand.PlayOnline(id,card.title,way,account))
    add(MenuAction("play","Play",RiffIcons.Play){use(CollectionUse.Play)})
    add(MenuAction("shuffle","Shuffle",RiffIcons.Shuffle){use(CollectionUse.Shuffle)})
    if(!artist)add(MenuAction("queue","Play next",RiffIcons.Queue){use(CollectionUse.Next)})
    playlistStation(id)?.let{station->add(MenuAction("radio","Start radio",RiffIcons.Radio){dispatch(DesktopCommand.PlayStation(station,"${card.title} radio",account))})}
    if(phone!=null&&!artist)add(MenuAction("play-on","Play on $phone",RiffIcons.Phone){use(CollectionUse.Phone)})
}
/** A cover that holds songs: an album, a playlist or an artist. A show's episodes are chosen on its own page. */
internal fun playsFromCover(card:ProviderHomeCard):Boolean = card.videoId==null&&card.browseId!=null&&!card.browseId.startsWith("FE")&&!card.browseId.startsWith("MPSP")&&
    card.kind in setOf(CatalogKind.Album,CatalogKind.Playlist,CatalogKind.Artist)
/** The play button on a cover (feature 30), or null where there is nothing to play. */
internal fun coverPlay(card:ProviderHomeCard,owner:String,dispatch:HostCommandSink):(()->Unit)? = when {
    card.videoId!=null->({dispatch(DesktopCommand.PlayTrack(card.song(owner)))})
    playsFromCover(card)->({dispatch(DesktopCommand.PlayOnline(checkNotNull(card.browseId),card.title,CollectionUse.Play,owner.takeIf{it.startsWith("account_")}))})
    else->null
}

/** Whether [song] has a finished download (the download store keys every YouTube song by its id), not one being removed. */
internal fun isSongDownloaded(snapshot:HostSnapshot,song:SongItem):Boolean=
    snapshot.pendingDownloadRemoval!=(com.musicglass.data.Scopes.GUEST to song.id)&&
        snapshot.downloads.any{it.job.state==com.musicglass.data.DownloadState.Complete&&it.job.trackId==song.id}

private const val SONG_PREPARE_REST_MS = 250L
