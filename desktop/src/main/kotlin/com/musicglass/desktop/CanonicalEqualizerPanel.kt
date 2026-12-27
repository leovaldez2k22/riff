package com.musicglass.desktop
import androidx.compose.runtime.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.*
import kotlin.math.roundToInt

/** Canonical seven-fader / tone-pad controls using existing Riff surfaces, typography and glass segments. */
@Composable internal fun CanonicalEqualizerPanel(){
    val host=LocalDesktopHost.current?:return
    val eqSlice by host.collectSlice{it.equalizerConfig to it.headphoneProfile}
    CanonicalEqualizerControls(eqSlice.first,eqSlice.second,{host.dispatch(DesktopCommand.SetEqualizer(it))},{host.dispatch(DesktopCommand.ApplyHeadphoneProfile(it))},{host.dispatch(DesktopCommand.RevertHeadphoneProfile)})
}
@Composable internal fun CanonicalEqualizerControls(config:EqualizerConfig,profile:HeadphoneProfileState?,change:(EqualizerConfig)->Unit,applyProfile:(AutoEqFit)->Unit,revertProfile:()->Unit,profileQuery:String="") {
    fun update(value:EqualizerConfig){if(value!=config)change(value)}
    Column(Modifier.fillMaxWidth(), verticalArrangement=Arrangement.spacedBy(RiffDesktop.rowInset)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
            RiffText("Equalizer", style=RiffText.rowTitle, color=RiffColors.white)
            Box(Modifier.semantics{role=Role.Switch;stateDescription=if(config.enabled)"On"else"Off"}.riffClickable{update(config.copy(enabled=!config.enabled))}){RiffLiquidSwitch(checked=config.enabled)}
        }
        RiffTabs(listOf("Dynamic","Manual"),config.mode.ordinal,{update(config.copy(mode=EqMode.entries[it]))},"equalizer-mode")
        if(config.mode==EqMode.Dynamic){
            RiffText("TONE", style=RiffText.subtitle, color=RiffColors.muted)
            Box(Modifier.fillMaxWidth(), contentAlignment=Alignment.Center){
                CanonicalTonePad(config.toneX,config.toneY){x,y->update(config.copy(toneX=x,toneY=y))}
            }
            RiffText("Tilt ${eqLabel(config.toneX*1.2f)} dB   ·   Contour ${eqLabel(config.toneY*1.2f)} dB", style=RiffText.subtitle, color=RiffColors.muted)
            Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
                RiffChip("Broad",!config.focused,{update(config.copy(focused=false))})
                RiffChip("Focused",config.focused,{update(config.copy(focused=true))})
            }
        }else{
            FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius),verticalArrangement=Arrangement.spacedBy(RiffDesktop.smallRadius)){
                EQ_PRESETS.forEach{(name,gains)->RiffChip(name,config.preset==name,{update(config.copy(manual=gains,preset=name))})}
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
                config.manual.forEachIndexed{index,gain->
                    Column(horizontalAlignment=Alignment.CenterHorizontally){
                        RiffText(eqLabel(gain), style=RiffText.subtitle, color=LocalAccent.current)
                        CanonicalEqAxis(gain,-12f,12f,true,"${EqLayout.manualLabels[index]} Hz gain",{manualStep(it)},spoken=::spokenGain){value->
                            val gains=config.manual.toMutableList().apply{set(index,value)}
                            update(config.copy(manual=gains,preset=EQ_PRESETS.entries.firstOrNull{it.value==gains}?.key?:"Custom"))
                        }
                        RiffText(EqLayout.manualLabels[index], style=RiffText.subtitle, color=RiffColors.muted)
                    }
                }
            }
        }
        val response=remember(config){eqCurve(eqSections(config))}
        val curveAccent=LocalAccent.current
        Canvas(Modifier.fillMaxWidth().height(RiffDesktop.mediumArtwork).semantics{contentDescription="Equalizer response curve"}){
            drawLine(RiffColors.muted.copy(alpha=RiffOpacity.highlight),Offset(0f,size.height/2),Offset(size.width,size.height/2))
            val path=Path();response.forEachIndexed{i,value->val x=i*size.width/(response.size-1);val y=size.height/2-value.coerceIn(-24f,24f)*size.height/48;if(i==0)path.moveTo(x,y)else path.lineTo(x,y)}
            drawPath(path,curveAccent,style=Stroke(RiffDesktop.detailGap.toPx()))
        }
        RiffText("Balance · ${if(config.balance==0f)"Centre"else if(config.balance<0)"Left"else"Right"}", style=RiffText.subtitle, color=RiffColors.muted)
        CanonicalEqAxis(config.balance,-1f,1f,false,"Left right balance",{if(kotlin.math.abs(it)<.04f)0f else(it*100).roundToInt()/100f},spoken=::spokenBalance){update(config.copy(balance=it))}
        // Last: the bands and presets are what people come for, a headphone profile is chosen once.
        if(config.mode==EqMode.Manual)HeadphoneProfileCard(config,profile,applyProfile,revertProfile,profileQuery)
    }
}
@Composable private fun CanonicalTonePad(x:Int,y:Int,onChange:(Int,Int)->Unit){
    val callback by rememberUpdatedState(onChange)
    val accent=LocalAccent.current
    val px by animateFloatAsState(x.toFloat(),spring(.7f,600f));val py by animateFloatAsState(y.toFloat(),spring(.7f,600f)) // motion: gesture
    Canvas(Modifier.widthIn(max=RiffToolDialog.tonePadMax).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(RiffDesktop.panelRadius)).background(RiffColors.white.copy(alpha=RiffOpacity.faint))
        .semantics{contentDescription="Tone pad. Arrow keys adjust tilt and contour";stateDescription="Tilt $x, contour $y"}
        .onPreviewKeyEvent{event->if(event.type!=KeyEventType.KeyDown)false else when(event.key){
            Key.DirectionLeft->{callback((x-1).coerceAtLeast(-5),y);true};Key.DirectionRight->{callback((x+1).coerceAtMost(5),y);true}
            Key.DirectionUp->{callback(x,(y+1).coerceAtMost(5));true};Key.DirectionDown->{callback(x,(y-1).coerceAtLeast(-5));true};Key.MoveHome->{callback(0,0);true};else->false
        }}.focusable().pointerInput(Unit){awaitEachGesture{
            val down=awaitFirstDown();down.consume()
            fun send(point:Offset){val border=RiffDesktop.screenVerticalInset.toPx();val spanX=(size.width-2*border).coerceAtLeast(1f);val spanY=(size.height-2*border).coerceAtLeast(1f);callback((((point.x-border)/spanX)*10-5).roundToInt().coerceIn(-5,5),(5-((point.y-border)/spanY)*10).roundToInt().coerceIn(-5,5))}
            send(down.position);var pressed=true
            while(pressed){val change=awaitPointerEvent().changes.firstOrNull{it.id==down.id}?:break;pressed=change.pressed;if(pressed){change.consume();send(change.position)}}
        }}){
        val border=RiffDesktop.screenVerticalInset.toPx();val sx=(size.width-2*border)/10;val sy=(size.height-2*border)/10
        for(row in 0..10)for(col in 0..10)drawCircle(RiffColors.white.copy(alpha=if(col==x+5||row==5-y)RiffOpacity.equalizerGridOn else RiffOpacity.equalizerGridOff),RiffDesktop.detailGap.toPx(),Offset(border+col*sx,border+row*sy))
        drawCircle(accent,RiffDesktop.rowInset.toPx(),Offset(border+(px+5)*sx,border+(5-py)*sy))
    }
}
@Composable internal fun CanonicalEqAxis(value:Float,minimum:Float,maximum:Float,vertical:Boolean,label:String,snap:(Float)->Float,keyboardStep:Float=if(vertical).5f else .05f,spoken:(Float)->String={"%.1f".format(it)},onChange:(Float)->Unit){
    val callback by rememberUpdatedState(onChange);val snapper by rememberUpdatedState(snap)
    val accent=LocalAccent.current
    val fraction=(value-minimum)/(maximum-minimum)
    Canvas((if(vertical)Modifier.width(RiffDesktop.equalizerControlHeight).height(RiffDesktop.searchMinimum)else Modifier.fillMaxWidth().height(RiffDesktop.desktopRowHeight))
        .semantics{contentDescription=label;stateDescription=spoken(value);progressBarRangeInfo=ProgressBarRangeInfo(value,minimum..maximum);setProgress{callback(snapper(it.coerceIn(minimum,maximum)));true}}
        .onPreviewKeyEvent{event->if(event.type!=KeyEventType.KeyDown)false else{val step=keyboardStep;when(event.key){
            Key.DirectionUp,Key.DirectionRight->{callback(snapper((value+step).coerceAtMost(maximum)));true}
            Key.DirectionDown,Key.DirectionLeft->{callback(snapper((value-step).coerceAtLeast(minimum)));true}
            Key.MoveHome->{callback(0f.coerceIn(minimum,maximum));true};else->false
        }}}.focusable().pointerInput(vertical){awaitEachGesture{
            val down=awaitFirstDown();down.consume()
            // Audit F12 (owner, 20 November): the knob's centre travels a radius in from each end, so it never overhangs
            // the axis; the pointer uses the same travel, and a click in the outer margin picks that end.
            val knob=RiffDesktop.equalizerThumbRadius.toPx()*2f
            fun send(point:Offset){val ratio=if(vertical)1-liquidFractionAt(point.y,size.height.toFloat(),knob) else liquidFractionAt(point.x,size.width.toFloat(),knob);callback(snapper((minimum+ratio.coerceIn(0f,1f)*(maximum-minimum)).coerceIn(minimum,maximum)))}
            send(down.position);var pressed=true
            while(pressed){val change=awaitPointerEvent().changes.firstOrNull{it.id==down.id}?:break;pressed=change.pressed;if(pressed){change.consume();send(change.position)}}
        }}){
        val inset=RiffDesktop.equalizerThumbRadius.toPx()
        val f=fraction.coerceIn(0f,1f)
        val centre=if(vertical)Offset(size.width/2,inset+(size.height-2*inset)*(1-f))else Offset(inset+(size.width-2*inset)*f,size.height/2)
        val start=if(vertical)Offset(size.width/2,inset)else Offset(inset,size.height/2);val end=if(vertical)Offset(size.width/2,size.height-inset)else Offset(size.width-inset,size.height/2)
        // The look of Riff's other sliders: a quiet rail, the accent from "no change" to the thumb, a white thumb.
        val rail=RiffDesktop.microInset.toPx();val zero=((0f-minimum)/(maximum-minimum)).coerceIn(0f,1f)
        val from=if(vertical)Offset(size.width/2,inset+(size.height-2*inset)*(1-zero))else Offset(inset+(size.width-2*inset)*zero,size.height/2)
        drawLine(RiffColors.white.copy(alpha=RiffOpacity.rim),start,end,rail,androidx.compose.ui.graphics.StrokeCap.Round)
        if(from!=centre)drawLine(accent,from,centre,rail,androidx.compose.ui.graphics.StrokeCap.Round)
        drawCircle(RiffColors.white,inset,centre)
    }
}

/** What a screen reader says for a band, as the phone's sliders do (Q18-033): "plus 3.5 decibels", not a bare percentage. */
internal fun spokenGain(db:Float):String{val r=(db*10).roundToInt()/10f
    return if(r==0f)"0 decibels" else "${if(r>0)"plus" else "minus"} ${"%.1f".format(kotlin.math.abs(r)).removeSuffix(".0")} decibels"}

/** "Centre", or which side and how far: "Left 40 percent". */
internal fun spokenBalance(balance:Float):String{val p=(balance*100).roundToInt()
    return if(p==0)"Centre" else "${if(p<0)"Left" else "Right"} ${kotlin.math.abs(p)} percent"}
