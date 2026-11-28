package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.musicglass.data.*

internal data class CatalogScreenState(val title:String,val subtitle:String,val artwork:String?,val sections:List<ProviderHomeSection>,val page:PageState<ProviderHomeCard>,val request:DesktopCommand.BrowseProvider,val headerSongCount:Int?=null,val truncation:String?=null)
@Composable internal fun CatalogBrowserStage() {
    val host=LocalDesktopHost.current?:return
    val snapshot by host.state.collectAsState()
    CatalogBrowserStage(CatalogScreenState(snapshot.catalogTitle,snapshot.catalogSubtitle,snapshot.catalogArtwork,snapshot.catalogSections,snapshot.catalogPage,snapshot.catalogRequest,snapshot.catalogHeaderSongCount,snapshot.catalogTruncation),host::dispatch)
}
@Composable internal fun CatalogBrowserStage(state:CatalogScreenState,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    // Owner, 21 November 2026: a YouTube Music page fades in from its loading state instead of snapping.
    RiffSwap(state,{it.request.copy(cursor=null) to (it.page is PageState.Ready)},Modifier.fillMaxSize(),"catalog page"){shown->
        CatalogBrowserBody(shown,dispatch,modifier)
    }
}
@Composable private fun CatalogBrowserBody(state:CatalogScreenState,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    val owner=state.request.accountScope?:Scopes.GUEST
    if(state.page is PageState.Ready) {
        val page=state.page
        val kind=providerDetailKind(state.request)
        val all=if(kind in setOf("album","playlist")) {
            page.items.filter{it.videoId!=null}.ifEmpty{state.sections.flatMap{it.cards}.filter{it.videoId!=null}}
        }else (page.items+state.sections.flatMap{it.cards}).distinctBy{it.key()}
        val tracks=all.filter{it.videoId!=null}.map{it.song(owner)}
        val artwork=EmptyDesktopTrack.copy(id=state.request.id,title=state.title,artworkUrl=state.artwork,scope=owner)
        val more=page.cursor?.let{cursor->{dispatch(state.request.copy(cursor=cursor))}}
        // Podcast channels can also use UC IDs; episode-only pages keep their podcast browser.
        if(kind=="artist"&&!(tracks.isNotEmpty()&&tracks.all{it.isEpisode})) {
            // Without a Songs shelf, Top songs falls back to the page's songs, not its music videos.
            val songs=tracks.filter{!it.isVideo}.ifEmpty{tracks}
            ArtistPage(CollectionScreenState(state.request.id,"artist",state.title,state.subtitle,songs,
                PageState.Ready(songs),0,songs.size.toLong(),artwork,state.sections,more,owner),emptyList(),dispatch,modifier)
            return
        }
        if(kind in setOf("album","playlist")&&tracks.isNotEmpty()) {
            val keys=tracks.mapIndexed{index,song->songSelectionKey(song)+":"+index}
            val remoteEditable = kind == "playlist" && state.request.id.startsWith("VL") && state.request.id !in setOf("VLLM", "VLSE") && state.request.accountScope?.startsWith("account_") == true
            RiffTrackSelectionScope(keys,keys.zip(tracks).toMap(),listKey=state.request.copy(cursor=null),dispatch=dispatch) {
                CollectionPage(CollectionPageModel(kind!!,state.title,state.subtitle,tracks,"",artwork.dominantColor,
                    tracks.size.toLong(),false,keys=keys,artwork=artwork,onLoadMore=more,headerSongCount=state.headerSongCount,
                    remoteBrowseId=state.request.id,remoteEditable=remoteEditable,notice=state.truncation,
                    remoteEntries=all.filter{it.videoId!=null}.map{it.setVideoId}),dispatch,
                    onPlay={dispatch(DesktopCommand.PlayTrack(it))},
                    onPlayCollection={songs,index->dispatch(DesktopCommand.PlayCollection(songs,index))},
                    onBack={dispatch(DesktopCommand.NavigateBack)},modifier=modifier)
            }
            return
        }
    }
    val songCards=if(state.sections.isEmpty())(state.page as? PageState.Ready)?.items.orEmpty()else emptyList()
    val keys=songCards.mapIndexed{index,card->card.key()+":"+index}
    val shelfSongs=state.sections.flatMapIndexed{section,shelf->shelf.cards.mapIndexedNotNull{index,card->if(card.videoId!=null) "shelf:$section:$index:${card.key()}" to card.song(owner) else null}}
    val songs=songCards.map{it.song(owner)}
    RiffTrackSelectionScope(keys.filterIndexed{index,_->songCards[index].videoId!=null}+shelfSongs.map{it.first},keys.zip(songs).toMap()+shelfSongs.toMap(),listKey=state.request.copy(cursor=null),dispatch=dispatch) {
    // A detail request whose page has no detail layout (an album with no songs) still runs under the dock: clear it.
    RiffLazyColumn(modifier.fillMaxSize().padding(start=LocalSidebarClearance.current,top=LocalPageTopInset.current).padding(RiffSpace.screenEdge),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
        item {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                state.artwork?.let{url->Box(Modifier.size(RiffDesktop.collectionArtwork).clip(RoundedCornerShape(RiffRadius.hero)).trackArtwork(EmptyDesktopTrack.copy(id=state.request.id,title=state.title,artworkUrl=url)))}
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                    RiffText(state.title,style=RiffText.largeTitle)
                    if(state.subtitle.isNotBlank())RiffText(state.subtitle,color=RiffColors.muted,maxLines=3)
                    val playable=(state.page as? PageState.Ready)?.items.orEmpty().filter{it.videoId!=null}.map{it.song(owner)}.take(5000)
                    if(playable.isNotEmpty())RiffButton("Play loaded tracks (${playable.size})",{dispatch(DesktopCommand.PlayCollection(playable))})
                }
            }
        }
        when(val page=state.page) {
            PageState.Loading->item{RiffText("Loading catalog…",color=RiffColors.muted)}
            PageState.Empty->item{RiffEmptyState(RiffIcons.Library,"Nothing here yet","The provider returned no items.","Explore public music",{dispatch(DesktopCommand.BrowseProvider(query="music"))})}
            PageState.NotFound->item{RiffEmptyState(RiffIcons.Library,"This collection is unavailable","It may have been removed or made private.","Open Library",{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Library))})}
            is PageState.Unsupported->item{RiffText(page.reason,color=RiffColors.muted,maxLines=3);RiffLink("Search public music",{dispatch(DesktopCommand.BrowseProvider(query="music"))})}
            is PageState.Failed->item{RiffEmptyState(RiffIcons.Refresh,"Could not load this collection",page.message,"Retry",{dispatch(state.request)})}
            is PageState.Ready->{
                if(page.cached)item{RiffText("Showing cached collection",color=RiffColors.muted)}
                if(state.sections.isNotEmpty())state.sections.forEachIndexed{section,shelf->
                    item{Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){RiffText(shelf.title,style=RiffText.sectionHeading);shelf.more?.let{more->RiffLink("See all",{dispatch(DesktopCommand.BrowseProvider(more.browseId,params=more.params,accountScope=state.request.accountScope))})}}}
                    itemsIndexed(shelf.cards){index,card->
                        if(card.videoId!=null)TrackListRow(card.song(owner),selectionKey="shelf:$section:$index:${card.key()}"){dispatch(DesktopCommand.PlayTrack(card.song(owner)))}
                        else ProviderTile(card,false,dispatch,compact=true,owner=owner)
                    }
                }else itemsIndexed(page.items){index,card->if(card.videoId!=null)TrackListRow(card.song(owner),selectionKey=keys[index]){dispatch(DesktopCommand.PlayTrack(card.song(owner)))}else ProviderTile(card,false,dispatch,compact=true,owner=owner)}
                page.cursor?.let{cursor->item{RiffButton("Load more",{dispatch(state.request.copy(cursor=cursor))})}}
            }
        }
    }
}
}
internal fun ProviderHomeCard.song(owner:String=Scopes.GUEST)=SongItem(videoId?.let{"youtube:$it"}?:browseId.orEmpty(),title,subtitle,album,durationMs?:0,RiffColors.raised,IntArray(36){0xFF181A22.toInt()},emptyList(),scope=owner,albumId=albumId,artistId=artistId,artworkUrl=artworkUrl,isEpisode=kind==CatalogKind.Episode,isLive=kind==CatalogKind.Live,isVideo=musicVideo,trackNumber=trackNumber)

/** Only known collection endpoints get detail layouts. Moods, charts and paged search stay browse pages. */
internal fun providerDetailKind(request:DesktopCommand.BrowseProvider):String?=when {
    request.query!=null||request.radioVideoId!=null->null
    request.id.startsWith("MPRE")->"album"
    request.id.startsWith("VL")->"playlist"
    request.id.startsWith("UC")->"artist"
    else->null
}
