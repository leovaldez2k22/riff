package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.musicglass.desktop.automix.BlendMode
import kotlin.math.roundToInt

/** One atomic command carries the Android transition choice, enabled state and plain-fade length. */
@Composable internal fun TransitionTile(enabled:Boolean,mode:BlendMode,lengthMs:Int,onChange:(Boolean,BlendMode,Int)->Unit) {
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        RiffSwitchRow("Between songs",enabled,{onChange(it,mode,lengthMs)})
        // Overnight wireframe, 22 November 2026: while off, the modes and length read as if crossfade were on, so they
        // show only when it is on; the description lines went (misc plan M1).
        if(!enabled)return@Column
        RiffText(when(mode) {
            BlendMode.Crossfade->"${lengthMs/1000} s between songs"
            BlendMode.Smart->"3 to 12 s, from each song"
            BlendMode.Automix->"From each song, on the beat where possible"
        },color=RiffColors.muted)
        RiffTabs(listOf("Crossfade","Smart","Automix (beta)"),mode.ordinal,{onChange(true,BlendMode.entries[it],lengthMs)},"transition-mode")
        if(mode==BlendMode.Crossfade) {
            RiffSlider(
                label="Crossfade length",
                value=lengthMs/1000f,
                range=1f..12f,
                onChange={onChange(enabled,mode,it.roundToInt().coerceIn(1,12)*1000)},
                modifier=Modifier.fillMaxWidth(),
                step=1f,
                snap={it.roundToInt().toFloat()},
                valueText={"${it.roundToInt()} s"},
            )
        }
    }
}
