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
private data class SpeedSlice(val currentEntryId:String?,val currentTrack:SongItem,val rate:Float,val pitch:Int)
@Composable internal fun PlaybackSpeedControls(){
    val host=LocalDesktopHost.current?:return
    val slice by host.collectSlice{SpeedSlice(it.currentEntryId,it.currentTrack,effectivePlaybackSpeed(it),effectivePitchSteps(it))}
    val rate=slice.rate
    var draft by remember(slice.currentEntryId){mutableFloatStateOf(rate)}
    var sent by remember(slice.currentEntryId){mutableFloatStateOf(rate)}
    LaunchedEffect(rate){if(draft==sent)draft=rate}
    LaunchedEffect(draft,slice.currentEntryId){delay(RiffMotionTokens.playbackDebounceMs);if(draft!=rate){sent=draft;host.dispatch(DesktopCommand.SetPlaybackSpeed(draft,slice.currentEntryId))}}
    if(slice.currentTrack.durationMs>14400000L){
        RiffText("Playback speed · 1×", style=RiffText.rowTitle, color=RiffColors.white)
        RiffText("This recording exceeds the four-hour pitch-preserving limit. It plays at 1×.", style=RiffText.subtitle, color=RiffColors.muted)
        PitchControls(slice.currentTrack,slice.pitch){}
        return
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
        RiffText("Playback speed · ${speedLabel(draft)}", style=RiffText.rowTitle, color=RiffColors.white)
        CanonicalEqAxis(draft,.5f,2f,false,"Playback speed",{(it*20).roundToInt()/20f}){draft=it}
        val speeds=listOf(.75f,1f,1.25f,1.5f,2f)
        RiffSegmented(speeds.map(::speedLabel), speeds.indexOfFirst{it==draft}.coerceAtLeast(0), {index->
            val speed=speeds[index];draft=speed;sent=speed;host.dispatch(DesktopCommand.SetPlaybackSpeed(speed,slice.currentEntryId))
        }, "playback-speed")
        PitchControls(slice.currentTrack,slice.pitch){host.dispatch(DesktopCommand.SetPitch(it,slice.currentEntryId))}
    }
}
@Composable internal fun PlaybackSpeedChip(){
    val host=LocalDesktopHost.current?:return
    val slice by host.collectSlice{Triple(effectivePlaybackSpeed(it),effectivePitchSteps(it),it.currentTrack.isEpisode)}
    val rate=slice.first
    val pitch=slice.second
    if(rate==1f&&pitch==0&&!slice.third)return
    var open by remember{mutableStateOf(false)}
    Box{
        Box(Modifier.riffClickable{open=true}.padding(vertical=RiffDesktop.detailGap)){RiffText(if(pitch==0)speedLabel(rate)else "${speedLabel(rate)} · ${pitchLabel(pitch)} st", style=RiffText.subtitle, color=LocalAccent.current)}
        if(open)Popup(popupPositionProvider=remember{object:PopupPositionProvider{
            override fun calculatePosition(anchorBounds:IntRect,windowSize:IntSize,layoutDirection:LayoutDirection,popupContentSize:IntSize):IntOffset=IntOffset(
                anchorBounds.left.coerceIn(8,(windowSize.width-popupContentSize.width-8).coerceAtLeast(8)),
                (anchorBounds.top-popupContentSize.height-8).coerceIn(8,(windowSize.height-popupContentSize.height-8).coerceAtLeast(8)))
        }},onDismissRequest={open=false},properties=PopupProperties(focusable=true)){
            Column(Modifier.widthIn(max=RiffDesktop.dialogWidth).clip(RoundedCornerShape(RiffDesktop.panelRadius)).background(RiffColors.ink).onPreviewKeyEvent{if(it.type==KeyEventType.KeyDown&&it.key==Key.Escape){open=false;true}else false}.padding(RiffDesktop.largeArtworkRadius)){
                PlaybackSpeedControls()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun PitchControls(song:SongItem,steps:Int,choose:(Int)->Unit){
    Column(Modifier.fillMaxWidth(), verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
        RiffText("Pitch (Key) · ${pitchLabel(steps)} semitones",style=RiffText.rowTitle,color=RiffColors.white)
        val unavailable=pitchUnavailable(song)
        if(unavailable!=null){RiffText(unavailable,style=RiffText.subtitle,color=RiffColors.muted);return@Column}
        FlowRow(
            modifier=Modifier.fillMaxWidth(),
            horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight),
            verticalArrangement=Arrangement.spacedBy(RiffSpace.tight),
        ){
            PitchAction("Lower pitch",enabled=steps>PITCH_MIN_STEPS){choose((steps-1).coerceAtLeast(PITCH_MIN_STEPS))}
            PitchAction("Raise pitch",enabled=steps<PITCH_MAX_STEPS){choose((steps+1).coerceAtMost(PITCH_MAX_STEPS))}
            PitchAction("Reset pitch",enabled=steps!=0){choose(0)}
        }
    }
}

@Composable private fun PitchAction(text:String,enabled:Boolean,action:()->Unit){
    Row(Modifier.clip(RoundedCornerShape(RiffRadius.card)).background(RiffColors.white.copy(alpha=RiffOpacity.selectionWash)).riffClickable(enabled=enabled,label=text,onClick=action).padding(horizontal=RiffDesktop.rowInset,vertical=RiffDesktop.smallRadius)){RiffText(text,style=RiffText.subtitle,color=if(enabled)LocalAccent.current else RiffColors.muted)}
}
