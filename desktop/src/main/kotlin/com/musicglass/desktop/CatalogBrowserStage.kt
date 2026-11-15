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

internal data class CatalogScreenState(val title:String,val subtitle:String,val artwork:String?,val sections:List<ProviderHomeSection>,val page:PageState<ProviderHomeCard>,val request:DesktopCommand.BrowseProvider)
@Composable internal fun CatalogBrowserStage() {
    val host=LocalDesktopHost.current?:return
    val snapshot by host.state.collectAsState()
    CatalogBrowserStage(CatalogScreenState(snapshot.catalogTitle,snapshot.catalogSubtitle,snapshot.catalogArtwork,snapshot.catalogSections,snapshot.catalogPage,snapshot.catalogRequest),host::dispatch)
}
@Composable internal fun CatalogBrowserStage(state:CatalogScreenState,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    val owner=state.request.accountScope?:Scopes.GUEST
    val songCards=if(state.sections.isEmpty())(state.page as? PageState.Ready)?.items.orEmpty()else emptyList()
    val keys=songCards.mapIndexed{index,card->card.key()+":"+index}
    val shelfSongs=state.sections.flatMapIndexed{section,shelf->shelf.cards.mapIndexedNotNull{index,card->if(card.videoId!=null) "shelf:$section:$index:${card.key()}" to card.song(owner) else null}}
    val songs=songCards.map{it.song(owner)}
    RiffTrackSelectionScope(keys.filterIndexed{index,_->songCards[index].videoId!=null}+shelfSongs.map{it.first},keys.zip(songs).toMap()+shelfSongs.toMap(),listKey=state.request.copy(cursor=null),dispatch=dispatch) {
    RiffLazyColumn(modifier.fillMaxSize().padding(RiffSpace.screenEdge),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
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
            PageState.Empty->item{RiffText("The provider returned no items.",color=RiffColors.muted);RiffLink("Explore public music",{dispatch(DesktopCommand.BrowseProvider(query="music"))})}
            PageState.NotFound->item{RiffText("This collection is unavailable.",color=RiffColors.muted)}
            is PageState.Unsupported->item{RiffText(page.reason,color=RiffColors.muted,maxLines=3);RiffLink("Search public music",{dispatch(DesktopCommand.BrowseProvider(query="music"))})}
            is PageState.Failed->item{RiffText(page.message,color=RiffColors.muted,maxLines=3);RiffButton("Retry",{dispatch(state.request)})}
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
