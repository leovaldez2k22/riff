package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable internal fun SpeedDial(cards:List<ProviderHomeCard>,pins:List<ProviderHomeCard>,dispatch:HostCommandSink,owner:String="guest") {
    var page by remember {mutableIntStateOf(0)}
    val pages=(cards.size+8)/9;val shownPage=page.coerceIn(0,(pages-1).coerceAtLeast(0))
    Column(verticalArrangement=Arrangement.spacedBy(RiffSpace.rowGap)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            RiffText("Speed dial",style=RiffText.sectionHeading)
            if(pages>1)Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                if(shownPage>0)RiffButton("Previous",{page=shownPage-1})
                RiffText("${shownPage+1} / $pages",color=RiffColors.muted)
                if(shownPage+1<pages)RiffButton("Next",{page=shownPage+1})
            }
        }
        cards.drop(shownPage*9).take(9).chunked(3).forEach {row->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                row.forEach{card->Box(Modifier.weight(1f)){ProviderTile(card,pins.any{it.key()==card.key()},dispatch,compact=true,owner=owner)}}
                repeat(3-row.size){Spacer(Modifier.weight(1f))}
            }
        }
    }
}
