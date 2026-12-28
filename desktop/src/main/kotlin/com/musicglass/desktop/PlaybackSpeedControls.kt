package com.musicglass.desktop
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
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
        RiffSlider(
            label="Playback speed",
            value=draft,
            range=.5f..2f,
            onChange={draft=it},
            modifier=Modifier.fillMaxWidth(),
            step=.05f,
            snap={(it*20).roundToInt()/20f},
            valueText={speedLabel(it)},
            onChangeFinished={speed->draft=speed;sent=speed;host.dispatch(DesktopCommand.SetPlaybackSpeed(speed,slice.currentEntryId))},
        )
        if(draft!=1f)RiffLink("Reset speed to 1×",{draft=1f;sent=1f;host.dispatch(DesktopCommand.SetPlaybackSpeed(1f,slice.currentEntryId))})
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
        EscapeLayer(open){open=false}
        if(open)Popup(popupPositionProvider=remember{object:PopupPositionProvider{
            override fun calculatePosition(anchorBounds:IntRect,windowSize:IntSize,layoutDirection:LayoutDirection,popupContentSize:IntSize):IntOffset=IntOffset(
                anchorBounds.left.coerceIn(8,(windowSize.width-popupContentSize.width-8).coerceAtLeast(8)),
                (anchorBounds.top-popupContentSize.height-8).coerceIn(8,(windowSize.height-popupContentSize.height-8).coerceAtLeast(8)))
        }},onDismissRequest={open=false},properties=PopupProperties(focusable=true)){
            Column(Modifier.comesAndGoes(TransformOrigin(0f,1f)).widthIn(max=RiffDesktop.dialogWidth).riffGlass(RiffGlassRole.Popup,RoundedCornerShape(RiffDesktop.panelRadius)).onPreviewKeyEvent{if(it.type==KeyEventType.KeyDown&&it.key==Key.Escape){open=false;true}else false}.padding(RiffDesktop.largeArtworkRadius)){
                PlaybackSpeedControls()
            }
        }
    }
}

@Composable internal fun PitchControls(song:SongItem,steps:Int,choose:(Int)->Unit){
    // A podcast has no key: its speed window said "Pitch is for songs only" under a slider that is not there.
    if(song.isEpisode)return
    Column(Modifier.fillMaxWidth(), verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
        val unavailable=pitchUnavailable(song)
        if(unavailable!=null){
            RiffText("Pitch (Key) · ${pitchLabel(steps)} semitones",style=RiffText.rowTitle,color=RiffColors.white)
            RiffText(unavailable,style=RiffText.subtitle,color=RiffColors.muted)
            return@Column
        }
        RiffSlider(
            label="Pitch (Key)",
            value=steps.toFloat(),
            range=PITCH_MIN_STEPS.toFloat()..PITCH_MAX_STEPS.toFloat(),
            onChange={next->val snapped=next.roundToInt().coerceIn(PITCH_MIN_STEPS,PITCH_MAX_STEPS);if(snapped!=steps)choose(snapped)},
            modifier=Modifier.fillMaxWidth(),
            step=1f,
            snap={it.roundToInt().toFloat()},
            valueText={"${pitchLabel(it.roundToInt())} semitones"},
        )
        if(steps!=0)RiffLink("Reset pitch",{choose(0)})
    }
}
