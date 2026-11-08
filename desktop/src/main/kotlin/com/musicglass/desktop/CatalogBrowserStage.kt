package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.musicglass.data.*

@Composable internal fun CatalogBrowserStage(){
    val host=LocalDesktopHost.current?:return
    val snapshot by host.state.collectAsState()
    RiffLazyColumn(Modifier.fillMaxSize().padding(32.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
        item{RiffText(snapshot.catalogTitle, style=RiffText.largeTitle, color=RiffColors.white)}
        when(val state=snapshot.catalogPage){
            PageState.Loading->item{RiffText("Loading catalog…", style=RiffText.body, color=RiffColors.muted)}
            PageState.Empty->item{RiffText("The provider returned no items for this page.", style=RiffText.body, color=RiffColors.muted)}
            PageState.NotFound->item{RiffText("This collection is unavailable.", style=RiffText.body, color=RiffColors.muted)}
            is PageState.Unsupported->item{Column{RiffText(state.reason, style=RiffText.body, color=RiffColors.muted, maxLines=3);DataAction("Search public YouTube music"){host.dispatch(DesktopCommand.BrowseProvider(query="music"))}}}
            is PageState.Failed->item{Column{RiffText(state.message, style=RiffText.body, color=RiffColors.muted, maxLines=3);DataAction("Retry"){host.dispatch(snapshot.catalogRequest)}}}
            is PageState.Ready->{
                if(snapshot.catalogRequest.id!="FEmusic_home" && snapshot.catalogRequest.query==null)item{
                    val playable=state.items.filter{it.videoId!=null}.map{it.song()}
                    if(playable.isNotEmpty())DataAction("Play loaded tracks (${playable.size})"){host.dispatch(DesktopCommand.PlayCollection(playable))}
                }
                if(state.cached)item{RiffText("Offline · showing a cached provider page", style=RiffText.body, color=RiffColors.muted)}
                itemsIndexed(state.items){_,card->
                    RiffProviderCardContextMenu(card) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(RiffColors.white.copy(alpha=.05f)).riffClickable{
                        if(card.videoId!=null)host.dispatch(DesktopCommand.PlayTrack(card.song()))
                        else card.browseId?.let{host.dispatch(DesktopCommand.BrowseProvider(it))}
                    }.padding(14.dp),horizontalArrangement=Arrangement.spacedBy(16.dp)){
                        val song=card.song()
                        Box(Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).trackArtwork(song))
                        Column(Modifier.weight(1f)){RiffText(card.title, style=RiffText.body, color=RiffColors.white);RiffText("${card.kind.name} · ${card.subtitle}", style=RiffText.subtitle, color=RiffColors.muted, maxLines=3)}
                        if(card.videoId!=null)DataAction("Radio"){host.dispatch(DesktopCommand.BrowseProvider(radioVideoId=card.videoId))}
                    }
                    }
                }
                if(state.cursor!=null)item{DataAction("Load more"){host.dispatch(snapshot.catalogRequest.copy(cursor=state.cursor))}}
            }
        }
    }
}
internal fun ProviderHomeCard.song()=SongItem(videoId?.let{"youtube:$it"}?:browseId.orEmpty(),title,subtitle,album,durationMs?:0,Color(0xFF181A22),IntArray(36){0xFF181A22.toInt()},emptyList(),scope=Scopes.GUEST,albumId=albumId,artistId=artistId,artworkUrl=artworkUrl,isEpisode=kind==CatalogKind.Episode)
