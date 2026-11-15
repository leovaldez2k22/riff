package com.musicglass.desktop

import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * Recovery R3.9: a hovered song tile shows a round Play button over its artwork's bottom-right; the rest of the tile
 * keeps its click. Collection tiles open their collection and get no button, because playing one would need a request.
 * [forcedHover] exists for the gallery, where no pointer moves.
 */
@Composable internal fun ProviderTile(card:ProviderHomeCard,pinned:Boolean,dispatch:HostCommandSink,compact:Boolean=false,owner:String=com.musicglass.data.Scopes.GUEST,forcedHover:Boolean=false) {
    val extra=listOf(MenuAction("pin",if(pinned)"Unpin from speed dial"else"Pin to speed dial",RiffIcons.Add){dispatch(DesktopCommand.PinHomeCard(card,!pinned))})
    RiffProviderCardContextMenu(card,extraActions=extra,owner=owner) {
        val action={if(card.videoId!=null)dispatch(DesktopCommand.PlayTrack(card.song(owner)))else card.browseId?.let{dispatch(DesktopCommand.BrowseProvider(it,accountScope=owner.takeIf{scope->scope.startsWith("account_")}))};Unit}
        if(compact)Row(Modifier.fillMaxWidth().riffGlassPanel().riffClickable(label=card.title,onClick=action).padding(RiffSpace.item),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            Box(Modifier.size(RiffSpace.listArtwork).clip(RoundedCornerShape(RiffRadius.artwork)).trackArtwork(card.song(owner)))
            Column(Modifier.weight(1f)){RiffText(card.title);RiffText(card.subtitle,style=RiffText.subtitle,color=RiffColors.muted)}
        }else {
            val interaction=remember{MutableInteractionSource()}
            val hovered by interaction.collectIsHoveredAsState()
            Column(Modifier.width(RiffDesktop.providerTileWidth).hoverable(interaction).riffClickable(label=card.title,onClick=action).padding(RiffSpace.tight),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(RiffRadius.artwork)).trackArtwork(card.song(owner))) {
                    if((hovered||forcedHover)&&card.videoId!=null)Box(Modifier.align(Alignment.BottomEnd).padding(RiffSpace.tight)
                        .semantics {contentDescription="Play ${card.title}"}) {
                        RiffPrimaryPlayButton(playing=false){dispatch(DesktopCommand.PlayTrack(card.song(owner)))}
                    }
                }
                RiffText(card.title);RiffText(card.subtitle,style=RiffText.subtitle,color=RiffColors.muted)
            }
        }
    }
}
