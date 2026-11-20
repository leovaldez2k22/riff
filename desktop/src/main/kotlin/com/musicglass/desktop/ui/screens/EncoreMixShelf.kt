package com.musicglass.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*

/** Android's four-cover card and normal collection playback, adapted to desktop tokens. */
@Composable internal fun EncoreMixShelf(mixes:List<EncoreMix>,dispatch:HostCommandSink){
    if(mixes.isEmpty())return
    Column(Modifier.fillMaxWidth().testTag("encore_mixes"),verticalArrangement=Arrangement.spacedBy(RiffSpace.rowGap)){
        RiffText("Made from your listening",style=RiffText.sectionHeading,color=RiffColors.white)
        RiffLazyRow(Modifier.fillMaxWidth(),contentPadding=PaddingValues(bottom=RiffSpace.block),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)){
            items(mixes,key={it.id}){mix->
                Column(Modifier.width(RiffMixes.card).clickable{dispatch(DesktopCommand.PlayCollection(mix.tracks))}
                    .semantics{contentDescription="Play ${mix.title}, ${counted(mix.tracks.size, "song")}"}.testTag("encore_mix"),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
                    val covers=mix.tracks.distinctBy{it.artworkUrl}.take(4)
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(RiffRadius.card))){
                        if(covers.size<4)Box(Modifier.fillMaxSize().trackArtwork(mix.tracks.first()))
                        else Column{covers.chunked(2).forEach{row->Row(Modifier.weight(1f)){row.forEach{song->Box(Modifier.weight(1f).fillMaxHeight().trackArtwork(song))}}}}
                    }
                    RiffText(mix.title,color=RiffColors.white,maxLines=1)
                    RiffText(mix.detail,color=RiffColors.muted,maxLines=2)
                }
            }
        }
    }
}
