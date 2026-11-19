package com.musicglass.desktop
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
@Composable internal fun RiffPrimaryPlayButton(playing:Boolean,onClick:()->Unit) {
    val label=if(playing)"Pause"else"Play"
    RiffTooltip(label,"Space") {
        Box(Modifier.size(RiffDesktop.transportPrimary).clip(CircleShape).background(RiffColors.white).riffClickable(focusShape=CircleShape,label=label,onClick=onClick),contentAlignment=Alignment.Center) {
            RiffIcon(if(playing)RiffIcons.Pause else RiffIcons.Play,label,tint=RiffColors.ink)
        }
    }
}
