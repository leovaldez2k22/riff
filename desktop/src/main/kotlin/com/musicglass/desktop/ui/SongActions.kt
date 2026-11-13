package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Box

internal data class ActionContext(
    val dispatch:(DesktopCommand)->Unit,
    val queueEntryId:String?=null,val queueRevision:Long=0,
    val onChoosePlaylist:(()->Unit)?=null,
    val saved:Boolean?=null,
    val neverPlay:List<com.musicglass.data.NeverPlayEntry> = emptyList(),val accountToken:AccountToken?=null,
    val copyText:((String)->Unit)?=null
)

/**
 * Only actions backed by a real host operation are offered; no account-write action. "Add to queue" plays next, as
 * Android's single-song action does (`enqueueNext`): after the current song and earlier picks (QueueOrder.nextSlot).
 */
internal fun songActions(song:SongItem,context:ActionContext):List<MenuAction> = buildList {
    if(song.available) {
        add(MenuAction("play","Play",RiffIcons.Play,"Enter") {
            context.dispatch(context.queueEntryId?.let{DesktopCommand.PlayQueueEntry(it,context.queueRevision)}?:DesktopCommand.PlayTrack(song))
        })
        add(MenuAction("queue","Add to queue",RiffIcons.Queue){context.dispatch(DesktopCommand.AddTrackToQueue(song))})
    }
    add(MenuAction("save",when(context.saved){true->"Remove local save";false->"Save locally";null->"Toggle saved locally"},RiffIcons.Library,"Ctrl+L") {context.dispatch(DesktopCommand.ToggleSavedTrack(song))})
    context.onChoosePlaylist?.let {choose->add(MenuAction("playlist","Add to playlist",RiffIcons.Add,run=choose))}
    if(song.available&&song.playbackSource.startsWith("youtube:")&&song.scope in setOf("local","guest"))
        add(MenuAction("download","Download song",RiffIcons.Download){context.dispatch(DesktopCommand.DownloadTrack(song))})
    if(song.album.isNotBlank())add(MenuAction("album","Go to album",RiffIcons.Library){context.dispatch(DesktopCommand.OpenAlbumDetail(song.albumId?:"album:${song.album}:${song.artist}"))})
    if(song.artist.isNotBlank())add(MenuAction("artist","Go to artist",RiffIcons.Podcasts){context.dispatch(DesktopCommand.OpenArtistDetail(song.artistId?:"artist:${song.artist}"))})
    if(song.title.isNotBlank() && song.artist.isNotBlank())add(MenuAction("background","About this song",RiffIcons.Open){context.dispatch(DesktopCommand.OpenSongBackground(song))})
    addAll(songLinkActions(song,context.copyText))
    addAll(neverPlayActions(song,context.neverPlay,context.accountToken,context.dispatch))
    context.queueEntryId?.let {id->add(MenuAction("remove","Remove from queue",RiffIcons.Close,"Delete"){context.dispatch(DesktopCommand.RemoveQueueEntry(id))})}
}

@Composable internal fun RiffSongContextMenu(song:SongItem,extraActions:List<MenuAction> = emptyList(),selectionKey:String=songSelectionKey(song),content:@Composable ()->Unit) {
    val selection=LocalRowSelection.current
    val selectionActions=if(selection==null)emptyList()else listOf(MenuAction("select",if(selectionKey in selection.selected)"Unselect"else"Select"){selection.toggle(selectionKey)})
    val host=LocalDesktopHost.current
    if(host==null){content();return}
    val token by host.accounts.token.collectAsState()
    val snapshot by host.state.collectAsState();var choosing by remember {mutableStateOf(false)}
    val choose:(()->Unit)?=if(snapshot.libraryPlaylists.isEmpty())null else ({choosing=true})
    Box {
        RiffContextMenu(songActions(song,ActionContext(host::dispatch,onChoosePlaylist=choose,neverPlay=snapshot.neverPlayEntries,accountToken=token,
            copyText=rememberSongLinkCopy(host::dispatch),saved=if(snapshot.currentTrack.id==song.id&&snapshot.currentTrack.scope==song.scope)snapshot.isCurrentTrackSaved else null))+selectionActions+extraActions,content)
        if(choosing)RiffMenuPopup(snapshot.libraryPlaylists.map {playlist->
            MenuAction(playlist.id,playlist.name,RiffIcons.Library){host.dispatch(DesktopCommand.AddToPlaylist(playlist.id,song));choosing=false}
        }){choosing=false}
    }
}

/** Provider collections offer only their working browse operation; tracks use the song menu. */
@Composable internal fun RiffProviderCardContextMenu(card:ProviderHomeCard,extraActions:List<MenuAction> = emptyList(),owner:String=com.musicglass.data.Scopes.GUEST,content:@Composable ()->Unit) {
    val host=LocalDesktopHost.current
    if(host==null){content();return}
    if(card.videoId!=null)RiffSongContextMenu(card.song(owner),extraActions,content=content)
    else RiffContextMenu(listOfNotNull(card.browseId?.let {id->
        MenuAction("open","Open collection",RiffIcons.Open){host.dispatch(DesktopCommand.BrowseProvider(id,accountScope=owner.takeIf{it.startsWith("account_")}))}
    })+extraActions,content)
}
