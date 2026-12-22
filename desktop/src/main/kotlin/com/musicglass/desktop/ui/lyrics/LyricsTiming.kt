package com.musicglass.desktop

import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

internal fun lyricsSyncLevel(document:LyricsDocument)=when{document.instrumental->"Instrumental";document.wordTimed->"Word timing";document.timed->"Line timing";else->"Plain text · no timing"}
internal fun lyricsOffsetKey(key:Key,alt:Boolean):Long?=if(!alt)null else when(key){Key.LeftBracket->-100L;Key.RightBracket->100L;else->null}
@Composable internal fun LyricsTiming(loaded:LyricsLoadState.Loaded,onDismiss:()->Unit,onNudge:(Long)->Unit,onChange:(Long)->Unit) {
    val focus=remember{FocusRequester()}
    LaunchedEffect(Unit){withFrameNanos{};focus.requestFocus()}
    Popup(alignment=Alignment.Center,onDismissRequest=onDismiss,properties=PopupProperties(focusable=true)){
        Column(Modifier.comesAndGoes(sheet=true).widthIn(max=RiffDesktop.dialogWidth).onPreviewKeyEvent{event->
            if(event.type!=KeyEventType.KeyDown)false else if(event.key==Key.Escape){onDismiss();true}else lyricsOffsetKey(event.key,event.isAltPressed)?.let{onNudge(it);true}?:false
        }.focusRequester(focus).focusable().riffGlass(RiffGlassRole.Popup,RoundedCornerShape(RiffDesktop.panelRadius),readPage=true).padding(RiffDesktop.screenVerticalInset),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
            RiffText("Lyrics timing",style=RiffText.sectionHeading)
            RiffText(loaded.document.source,color=RiffColors.muted)
            RiffText(lyricsSyncLevel(loaded.document),color=RiffColors.muted)
            if(loaded.findingFiner)RiffText("Finding finer timing…",color=RiffColors.muted)
            RiffSlider(
                label="Lyrics offset",
                value=loaded.offsetMs.toFloat(),
                range=-5000f..5000f,
                onChange={onChange(it.toLong())},
                modifier=Modifier.fillMaxWidth(),
                step=100f,
                snap={kotlin.math.round(it/100f)*100f},
                valueText={"${kotlin.math.round(it).toInt()} ms"},
            )
            Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)){RiffButton("Reset",{onChange(DESKTOP_LYRICS_OFFSET_MS)});RiffButton("Done",onDismiss,emphasis=ButtonEmphasis.Primary)}
        }
    }
}
