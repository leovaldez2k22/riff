@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.musicglass.desktop
import androidx.compose.foundation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment

@Composable internal fun RiffTooltip(text:String,shortcut:String?=null,enabled:Boolean=true,content:@Composable ()->Unit) {
    if(!enabled){content();return}
    val id=when {
        text.startsWith("Previous",true)->"previous"
        text.startsWith("Next",true)->"next"
        text.startsWith("Repeat",true)->"repeat"
        text=="Queue"->"queue"
        text=="Lyrics"->"lyrics"
        text=="Shuffle"->"shuffle"
        text in listOf("Play","Pause","Play or pause")->"play"
        text in listOf("Save locally","Remove local save")->"save"
        text in listOf("Open Mini-Player","Restore Main Workspace")->"mini"
        else->null
    }
    val chord=shortcut?:ShortcutRegistry.all.firstOrNull{it.id==id||it.label.equals(text,true)}?.let(ShortcutRegistry::describe)
    TooltipArea(delayMillis=RiffDesktop.tooltipDelayMs,tooltip={
        Box(Modifier.riffGlass(RiffGlassRole.Popup,androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)).padding(horizontal=RiffSpace.rowGap,vertical=RiffSpace.item)) {
            Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.rowGap),verticalAlignment=Alignment.CenterVertically){
                RiffText(text,style=RiffText.subtitle)
                chord?.let {key->Box(Modifier.background(RiffColors.white.copy(alpha=RiffOpacity.selectionWash),androidx.compose.foundation.shape.RoundedCornerShape(RiffDesktop.microInset)).padding(horizontal=RiffSpace.tight,vertical=RiffDesktop.hairline)){RiffText(key,style=RiffText.subtitle,color=RiffColors.muted)}}
            }
        }
    },content=content)
}
