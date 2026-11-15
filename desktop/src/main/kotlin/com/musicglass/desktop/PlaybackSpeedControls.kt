package com.musicglass.desktop
import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.window.*
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
internal fun speedLabel(value:Float)=java.lang.String.format(java.util.Locale.ROOT,"%.2f",value).trimEnd('0').trimEnd('.')+"×"
@Composable internal fun PlaybackSpeedControls(){
    val host=LocalDesktopHost.current?:return;val state by host.state.collectAsState()
    val rate=effectivePlaybackSpeed(state)
    var draft by remember(state.currentEntryId){mutableFloatStateOf(rate)}
    var sent by remember(state.currentEntryId){mutableFloatStateOf(rate)}
    LaunchedEffect(rate){if(draft==sent)draft=rate}
    LaunchedEffect(draft,state.currentEntryId){delay(120);if(draft!=rate){sent=draft;host.dispatch(DesktopCommand.SetPlaybackSpeed(draft,state.currentEntryId))}}
    if(state.currentTrack.durationMs>14400000L){
        RiffText("Playback speed · 1×", style=RiffText.rowTitle, color=RiffColors.white)
        RiffText("This recording exceeds the four-hour pitch-preserving limit. It plays at 1×.", style=RiffText.subtitle, color=RiffColors.muted)
        PitchControls(state.currentTrack,effectivePitchSteps(state)){}
        return
    }
    Column(verticalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
        RiffText("Playback speed · ${speedLabel(draft)}", style=RiffText.rowTitle, color=RiffColors.white)
        CanonicalEqAxis(draft,.5f,2f,false,"Playback speed",{(it*20).roundToInt()/20f}){draft=it}
        Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
            val speeds=listOf(.75f,1f,1.25f,1.5f,2f)
            RiffChipGroup(speeds.map(::speedLabel),speeds.indexOfFirst{it==draft},{index->
                val speed=speeds[index];draft=speed;sent=speed;host.dispatch(DesktopCommand.SetPlaybackSpeed(speed,state.currentEntryId))
            })
        }
        RiffText(if(state.currentTrack.isEpisode)"Episodes share their remembered speed."else"Music returns to 1× when Riff restarts.", style=RiffText.subtitle, color=RiffColors.muted)
        RiffText("Speed changes preserve pitch. Recordings longer than four hours use 1×.", style=RiffText.subtitle, color=RiffColors.muted)
        PitchControls(state.currentTrack,effectivePitchSteps(state)){host.dispatch(DesktopCommand.SetPitch(it,state.currentEntryId))}
    }
}
@Composable internal fun PlaybackSpeedChip(){
    val host=LocalDesktopHost.current?:return;val state by host.state.collectAsState();val rate=effectivePlaybackSpeed(state)
    val pitch=effectivePitchSteps(state)
    if(rate==1f&&pitch==0&&!state.currentTrack.isEpisode)return
    var open by remember{mutableStateOf(false)}
    Box{
        Box(Modifier.riffClickable{open=true}.padding(vertical=RiffDesktop.detailGap)){RiffText(if(pitch==0)speedLabel(rate)else "${speedLabel(rate)} · ${pitchLabel(pitch)} st", style=RiffText.subtitle, color=RiffColors.pink)}
        if(open)Popup(popupPositionProvider=remember{object:PopupPositionProvider{
            override fun calculatePosition(anchorBounds:IntRect,windowSize:IntSize,layoutDirection:LayoutDirection,popupContentSize:IntSize):IntOffset=IntOffset(
                anchorBounds.left.coerceIn(8,(windowSize.width-popupContentSize.width-8).coerceAtLeast(8)),
                (anchorBounds.top-popupContentSize.height-8).coerceIn(8,(windowSize.height-popupContentSize.height-8).coerceAtLeast(8)))
        }},onDismissRequest={open=false},properties=PopupProperties(focusable=true)){
            Column(Modifier.widthIn(max=RiffDesktop.dialogWidth).clip(RoundedCornerShape(RiffDesktop.panelRadius)).background(RiffColors.ink).border(RiffDesktop.hairline,RiffColors.white.copy(alpha=RiffOpacity.selectionWash),RoundedCornerShape(RiffDesktop.panelRadius)).onPreviewKeyEvent{if(it.type==KeyEventType.KeyDown&&it.key==Key.Escape){open=false;true}else false}.padding(RiffDesktop.largeArtworkRadius)){
                PlaybackSpeedControls()
            }
        }
    }
}

@Composable internal fun PitchControls(song:SongItem,steps:Int,choose:(Int)->Unit){
    Column(verticalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
        RiffText("Pitch (Key) · ${pitchLabel(steps)} semitones",style=RiffText.rowTitle,color=RiffColors.white)
        val unavailable=pitchUnavailable(song)
        if(unavailable!=null){RiffText(unavailable,style=RiffText.subtitle,color=RiffColors.muted);return@Column}
        Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
            PitchAction("Lower pitch",enabled=steps>PITCH_MIN_STEPS){choose((steps-1).coerceAtLeast(PITCH_MIN_STEPS))}
            PitchAction("Raise pitch",enabled=steps<PITCH_MAX_STEPS){choose((steps+1).coerceAtMost(PITCH_MAX_STEPS))}
            PitchAction("Reset pitch",enabled=steps!=0){choose(0)}
        }
        RiffText("−6 to +6 whole semitones, without changing speed. Songs only; resets when Riff restarts.",style=RiffText.subtitle,color=RiffColors.muted)
    }
}

@Composable private fun PitchAction(text:String,enabled:Boolean,action:()->Unit){
    Row(Modifier.clip(RoundedCornerShape(RiffRadius.card)).background(RiffColors.white.copy(alpha=RiffOpacity.selectionWash)).riffClickable(enabled=enabled,label=text,onClick=action).padding(horizontal=RiffDesktop.rowInset,vertical=RiffDesktop.smallRadius)){RiffText(text,style=RiffText.subtitle,color=if(enabled)RiffColors.pink else RiffColors.muted)}
}
