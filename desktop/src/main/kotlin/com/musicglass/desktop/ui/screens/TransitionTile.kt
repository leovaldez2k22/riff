package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.musicglass.desktop.automix.BlendMode
import kotlin.math.roundToInt

/** One atomic command carries the Android transition choice, enabled state and plain-fade length. */
@Composable internal fun TransitionTile(enabled:Boolean,mode:BlendMode,lengthMs:Int,onChange:(Boolean,BlendMode,Int)->Unit) {
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        DataAction("Between songs: ${if(enabled)"On"else"Off"}"){onChange(!enabled,mode,lengthMs)}
        RiffText(when {
            !enabled->"No crossfade"
            mode==BlendMode.Crossfade->"${lengthMs/1000} s between songs"
            mode==BlendMode.Smart->"3 to 12 s, from each song"
            else->"From each song, on the beat where possible"
        },color=RiffColors.muted)
        GlassSegmented(listOf("Crossfade","Smart","Automix (beta)"),mode.ordinal,{onChange(true,BlendMode.entries[it],lengthMs)},"transition-mode")
        RiffText(when(mode) {
            BlendMode.Crossfade->"The same length of blend at the end of every song."
            BlendMode.Smart->"Blends over each song’s own ending, 3 to 12 seconds, and swaps the bass halfway. Reads local, downloaded and fully acquired audio."
            BlendMode.Automix->"Smart, and lines the blend up on the beat where both songs have a steady one. Falls back when analysis is unavailable."
        },color=RiffColors.muted,maxLines=5)
        if(mode==BlendMode.Crossfade) {
            RiffText("Crossfade length · ${lengthMs/1000} s",style=RiffText.rowTitle)
            CanonicalEqAxis(lengthMs/1000f,1f,12f,false,"Crossfade length in seconds",{it.roundToInt().toFloat()},keyboardStep=1f){onChange(enabled,mode,it.roundToInt().coerceIn(1,12)*1000)}
        }
    }
}
