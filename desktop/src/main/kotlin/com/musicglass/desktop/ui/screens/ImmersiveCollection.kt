package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip

@Composable internal fun ImmersiveCollection(title:String,subtitle:String,tracks:List<SongItem>,onPlay:(SongItem)->Unit,onPlayCollection:(List<SongItem>,Int)->Unit,onBack:()->Unit,modifier:Modifier=Modifier,tools:@Composable ()->Unit={}) {
    RiffTrackSelectionScope(remember(tracks){tracks.map(::songSelectionKey)}) {
        BoxWithConstraints(modifier.fillMaxSize().padding(RiffSpace.screenEdge)) {
            @Composable fun Header(modifier:Modifier) {
                Column(modifier,verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                    DataAction("Back",onClick=onBack)
                    tracks.firstOrNull()?.let{Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(RiffRadius.hero)).trackArtwork(it,1024))}
                    RiffText(title,style=RiffText.headline,maxLines=3);RiffText(subtitle,color=RiffColors.muted,maxLines=3)
                    if(tracks.isNotEmpty())DataAction("Play loaded tracks (${tracks.size})"){onPlayCollection(tracks,0)}
                }
            }
            val artworkWidth=minOf(maxWidth*.35f,RiffDesktop.searchMaximum)
            if(maxWidth>=RiffDesktop.tableAlbumThreshold)Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                Header(Modifier.width(artworkWidth))
                RiffLazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){item{tools()};items(tracks){TrackListRow(it){onPlay(it)}}}
            }else RiffLazyColumn(verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                item{DataAction("Back",onClick=onBack)}
                item{Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                    tracks.firstOrNull()?.let{Box(Modifier.size(RiffDesktop.collectionArtworkCompact).clip(RoundedCornerShape(RiffRadius.hero)).trackArtwork(it,512))}
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                        RiffText(title,style=RiffText.headline,maxLines=3)
                        RiffText(subtitle,color=RiffColors.muted,maxLines=3)
                        if(tracks.isNotEmpty())DataAction("Play loaded tracks (${tracks.size})"){onPlayCollection(tracks,0)}
                    }
                }}
                item{tools()};items(tracks){TrackListRow(it){onPlay(it)}}
            }
        }
    }
}
