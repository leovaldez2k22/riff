package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip

@Composable internal fun ImmersiveCollection(title:String,subtitle:String,tracks:List<SongItem>,onPlay:(SongItem)->Unit,onPlayCollection:(List<SongItem>,Int)->Unit,onBack:()->Unit,modifier:Modifier=Modifier,listKey:Any=title,occurrenceOffset:Long=0,dispatch:HostCommandSink?=null,status:@Composable ()->Boolean={false},tools:@Composable ()->Unit={}) {
    val keys=remember(tracks,occurrenceOffset){tracks.mapIndexed{index,song->songSelectionKey(song)+":"+(occurrenceOffset+index)}}
    RiffTrackSelectionScope(keys,keys.zip(tracks).toMap(),listKey=listKey,dispatch=dispatch) {
        if(status())return@RiffTrackSelectionScope
        BoxWithConstraints(modifier.fillMaxSize().padding(RiffSpace.screenEdge)) {
            @Composable fun Header(modifier:Modifier) {
                Column(modifier,verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                    RiffButton("Back",onBack)
                    tracks.firstOrNull()?.let{Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(RiffRadius.hero)).trackArtwork(it,1024))}
                    RiffText(title,style=RiffText.headline,maxLines=3);RiffText(subtitle,color=RiffColors.muted,maxLines=3)
                    if(tracks.isNotEmpty())RiffButton("Play loaded tracks (${tracks.size})",{onPlayCollection(tracks,0)})
                }
            }
            val artworkWidth=minOf(maxWidth*.35f,RiffDesktop.searchMaximum)
            if(maxWidth>=RiffDesktop.tableAlbumThreshold)Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                Header(Modifier.width(artworkWidth))
                RiffLazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
                    item(key="immersive-tools"){tools()}
                    // UI-17: the key carries the occurrence, so duplicate ids never collide and rows keep their hover state.
                    itemsIndexed(tracks,key={index,_->keys[index]},contentType={_,_->"track"}){index,song->
                        TrackListRow(song,selectionKey=keys[index]){onPlay(song)}
                    }
                }
            }else RiffLazyColumn(verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                item(key="immersive-back"){RiffButton("Back",onBack)}
                item(key="immersive-header"){Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                    tracks.firstOrNull()?.let{Box(Modifier.size(RiffDesktop.collectionArtworkCompact).clip(RoundedCornerShape(RiffRadius.hero)).trackArtwork(it,512))}
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                        RiffText(title,style=RiffText.headline,maxLines=3)
                        RiffText(subtitle,color=RiffColors.muted,maxLines=3)
                        if(tracks.isNotEmpty())RiffButton("Play loaded tracks (${tracks.size})",{onPlayCollection(tracks,0)})
                    }
                }}
                item(key="immersive-tools"){tools()}
                itemsIndexed(tracks,key={index,_->keys[index]},contentType={_,_->"track"}){index,song->
                    TrackListRow(song,selectionKey=keys[index]){onPlay(song)}
                }
            }
        }
    }
}
