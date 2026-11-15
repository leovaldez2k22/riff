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
        Column(Modifier.widthIn(max=RiffDesktop.dialogWidth).onPreviewKeyEvent{event->
            if(event.type!=KeyEventType.KeyDown)false else if(event.key==Key.Escape){onDismiss();true}else lyricsOffsetKey(event.key,event.isAltPressed)?.let{onNudge(it);true}?:false
        }.focusRequester(focus).focusable().clip(RoundedCornerShape(RiffDesktop.panelRadius)).background(RiffColors.ink).border(RiffDesktop.hairline,RiffColors.muted,RoundedCornerShape(RiffDesktop.panelRadius)).padding(RiffDesktop.screenVerticalInset),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
            RiffText("Lyrics timing",style=RiffText.sectionHeading)
            RiffText(loaded.document.source,color=RiffColors.muted)
            RiffText(lyricsSyncLevel(loaded.document),color=RiffColors.muted)
            if(loaded.findingFiner)RiffText("Finding finer timing…",color=RiffColors.muted)
            RiffText("Offset: ${loaded.offsetMs} ms")
            RiffText("Positive offsets show lyrics earlier. Alt+[ and Alt+] adjust by 0.1 seconds.",color=RiffColors.muted,maxLines=3)
            CanonicalEqAxis(loaded.offsetMs.toFloat(),-5000f,5000f,false,"Lyrics offset milliseconds",{kotlin.math.round(it/100)*100},keyboardStep=100f){onChange(it.toLong())}
            Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)){
                RiffButton("Earlier by 0.1s",{onNudge(100)})
                RiffButton("Later by 0.1s",{onNudge(-100)})
            }
            Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)){RiffButton("Reset to 0.2s",{onChange(200)});RiffButton("Done",onDismiss,emphasis=ButtonEmphasis.Primary)}
        }
    }
}
