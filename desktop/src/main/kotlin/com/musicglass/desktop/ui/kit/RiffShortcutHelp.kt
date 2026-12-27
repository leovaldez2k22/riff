package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip

/** The two groups the shortcut panel shows, from the real registry. */
internal fun shortcutGroups(): Pair<List<Pair<String,String>>,List<Pair<String,String>>> {
    val rows=ShortcutRegistry.helpRows()
    val playbackWords=listOf("play","pause","next","previous","seek","volume","like","repeat","shuffle","mute")
    val (playback,moving)=rows.partition{row->playbackWords.any{it in row.first.lowercase()}}
    return playback to moving
}

/** R4.20: the keyboard shortcut panel, centred over a veil, in two columns. */
@Composable internal fun RiffShortcutHelp(expanded:Boolean=true,onDismiss:()->Unit) {
    RiffGlassPopup(expanded,onDismiss,anchor=null,veil=true,width=RiffDesktop.shortcutHelpWidth,
        paneTitle="Keyboard shortcuts") {
        val (playback,moving)=remember{shortcutGroups()}
        Box(Modifier.height(RiffSpace.tight))
        RiffGlassMenuTitle("Keyboard shortcuts")
        Box(Modifier.height(RiffSpace.tight))
        Row(Modifier.fillMaxWidth().padding(horizontal=RiffMenu.edge),horizontalArrangement=Arrangement.spacedBy(RiffSpace.section)) {
            ShortcutColumn("Playback",playback,Modifier.weight(1f))
            ShortcutColumn("Moving around",moving,Modifier.weight(1f))
        }
        Box(Modifier.height(RiffSpace.item))
    }
}

@Composable private fun ShortcutColumn(title:String,rows:List<Pair<String,String>>,modifier:Modifier=Modifier) {
    Column(modifier,verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        RiffText(title,style=RiffText.rowTitle)
        rows.forEach{(label,keys)->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                RiffText(label,style=RiffText.subtitle,color=RiffColors.muted,modifier=Modifier.weight(1f),maxLines=2)
                Box(Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(RiffSettingsHome.keycapCorner))
                    .background(RiffColors.white.copy(alpha=RiffOpacity.selectionWash))
                    .padding(horizontal=RiffSpace.tight,vertical=RiffDesktop.hairline)) {
                    RiffText(keys,style=RiffText.subtitle.copy(fontSize=RiffSettingsHome.keycapText))
                }
            }
        }
    }
}
