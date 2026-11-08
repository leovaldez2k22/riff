package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip

@Composable internal fun ProviderTile(card:ProviderHomeCard,pinned:Boolean,dispatch:HostCommandSink,compact:Boolean=false) {
    val extra=listOf(MenuAction("pin",if(pinned)"Unpin from speed dial"else"Pin to speed dial",RiffIcons.Add){dispatch(DesktopCommand.PinHomeCard(card,!pinned))})
    RiffProviderCardContextMenu(card,extraActions=extra) {
        val action={if(card.videoId!=null)dispatch(DesktopCommand.PlayTrack(card.song()))else card.browseId?.let{dispatch(DesktopCommand.BrowseProvider(it))};Unit}
        if(compact)Row(Modifier.fillMaxWidth().riffGlassPanel().riffClickable(label=card.title,onClick=action).padding(RiffSpace.item),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            Box(Modifier.size(RiffSpace.listArtwork).clip(RoundedCornerShape(RiffRadius.artwork)).trackArtwork(card.song()))
            Column(Modifier.weight(1f)){RiffText(card.title);RiffText(card.subtitle,style=RiffText.subtitle,color=RiffColors.muted)}
        }else Column(Modifier.width(RiffDesktop.providerTileWidth).riffClickable(label=card.title,onClick=action).padding(RiffSpace.tight),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(RiffRadius.artwork)).trackArtwork(card.song()))
            RiffText(card.title);RiffText(card.subtitle,style=RiffText.subtitle,color=RiffColors.muted)
        }
    }
}
