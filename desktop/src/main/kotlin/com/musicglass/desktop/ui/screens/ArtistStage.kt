package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable internal fun ArtistDetailStage(state:CollectionScreenState,albums:List<AlbumItem>,source:CollectionPageSource?,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    ImmersiveCollection(state.title,state.subtitle,state.tracks,{dispatch(DesktopCommand.PlayTrack(it))},{tracks,index->dispatch(DesktopCommand.PlayCollection(tracks,index))},{dispatch(DesktopCommand.NavigateBack)},modifier,listKey=state.kind to state.id,occurrenceOffset=state.offset,dispatch=dispatch,status={CollectionStatus(state,dispatch)}) {
        Column(verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            CollectionPaging(state,dispatch)
            if(source!=null)ArtistAlbumShelf(source,state.id,dispatch)
            else if(albums.isNotEmpty()) {
                RiffText("Albums",style=RiffText.sectionHeading)
                RiffLazyRow(Modifier.fillMaxWidth().height(RiffDesktop.homeShelfHeight),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                    items(albums,key={it.id}){album->Box(Modifier.width(RiffDesktop.providerTileWidth)){AlbumCard(album){dispatch(DesktopCommand.OpenAlbumDetail(album.id))}}}
                }
            }
        }
    }
}
