@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*

/**
 * Recovery R3.1: settings-style rows built on the kit's faces. The row is the one semantic control; the drawn switch
 * or track inside it says nothing to a screen reader.
 */

/** One settings row: label (and optional description) left, switch right. The row is the one switch. */
@Composable internal fun RiffSwitchRow(label:String,checked:Boolean,onCheckedChange:(Boolean)->Unit,
    modifier:Modifier=Modifier,description:String?=null,enabled:Boolean=true) {
    Row(modifier.fillMaxWidth().toggleable(value=checked,role=Role.Switch,enabled=enabled,onValueChange=onCheckedChange)
        .then(if(enabled)Modifier else Modifier.alpha(RiffOpacity.quiet))
        .semantics{if(!enabled)disabled()}.padding(vertical=RiffDesktop.compactGap),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            RiffText(label,style=RiffText.body)
            description?.let{RiffText(it,style=RiffText.subtitle,color=RiffColors.muted,maxLines=2)}
        }
        Spacer(Modifier.width(RiffDesktop.cardInset))
        SwitchFace(checked) { onCheckedChange(it) }
    }
}

/** A horizontal slider with label and value text. Arrows step, Page Up/Down 10 steps, Home/End go to the ends. */
@Composable internal fun RiffSlider(label:String,value:Float,range:ClosedFloatingPointRange<Float>,onChange:(Float)->Unit,
    modifier:Modifier=Modifier,step:Float=(range.endInclusive-range.start)/100f,valueText:(Float)->String={"%.0f".format(it)},
    snap:((Float)->Float)?=null,onChangeFinished:((Float)->Unit)?=null,showHeader:Boolean=true) {
    val callback by rememberUpdatedState(onChange)
    val finished by rememberUpdatedState(onChangeFinished)
    val snapper by rememberUpdatedState(snap)
    var held by remember{mutableStateOf(false)}
    val span=(range.endInclusive-range.start).takeIf{it>0f}?:1f
    // Owner, 20 November 2026: as on the phone, the thumb is where the pointer is; the value the caller echoes back takes
    // over again once the pointer lets go.
    val follow=rememberSliderFollow(value,held)
    fun resolve(v:Float):Float {
        val clamped=v.coerceIn(range.start,range.endInclusive)
        return (snapper?.invoke(clamped)?:clamped).coerceIn(range.start,range.endInclusive)
    }
    fun set(v:Float,commit:Boolean=true):Float{
        val next=resolve(v);follow.value=next;callback(next);if(commit)finished?.invoke(next);return next
    }
    @Suppress("NAME_SHADOWING") val value=follow.value?:value
    Column(modifier.fillMaxWidth().padding(vertical=RiffDesktop.compactGap).riffFocusRing(RiffRadius.pill)
        .semantics{contentDescription=label;stateDescription=valueText(value);progressBarRangeInfo=ProgressBarRangeInfo(value,range);setProgress{set(it,commit=true);true}}
        .onPreviewKeyEvent{event->if(event.type!=KeyEventType.KeyDown)false else when(event.key){
            Key.DirectionRight,Key.DirectionUp->{set(value+step,commit=true);true}
            Key.DirectionLeft,Key.DirectionDown->{set(value-step,commit=true);true}
            Key.PageUp->{set(value+step*10,commit=true);true}
            Key.PageDown->{set(value-step*10,commit=true);true}
            Key.MoveHome->{set(range.start,commit=true);true}
            Key.MoveEnd->{set(range.endInclusive,commit=true);true}
            else->false
        }}.focusable()) {
        if(showHeader) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                RiffText(label,style=RiffText.body)
                val pillShape=RoundedCornerShape(RiffSliderValue.radius)
                Box(Modifier.riffGlass(RiffGlassRole.Pill,pillShape,tint=RiffSliderValue.fill)
                    .border(RiffDesktop.hairline,RiffSliderValue.rim,pillShape)
                    .padding(horizontal=RiffSliderValue.horizontalInset,vertical=RiffDesktop.detailGap)) {
                    RiffText(valueText(value),style=RiffText.subtitle,color=RiffSliderValue.text)
                }
            }
            Spacer(Modifier.height(RiffDesktop.detailGap))
        }
        val fraction=((value-range.start)/span).coerceIn(0f,1f)
        Box(Modifier.fillMaxWidth().height(RiffDesktop.iconTarget)
            // One notch of the wheel is one step, down for less and up for more (R4.4), unless a page took it to scroll (G1).
            .onPointerEvent(PointerEventType.Scroll){event->
                val change=event.changes.firstOrNull()
                val dy=change?.takeIf{!it.isConsumed}?.scrollDelta?.y?:0f
                if(dy!=0f){set(if(dy<0f)value+step else value-step,commit=true);event.changes.forEach{it.consume()}}
            }
            .pointerInput(range,step){awaitEachGesture{
            val down=awaitFirstDown();down.consume();held=true
            // Audit S16: the pointer and the thumb's centre share one travel.
            val thumbPx=RiffLiquidSlider.thumb.width.toPx()
            fun send(point:androidx.compose.ui.geometry.Offset)=set(range.start+liquidFractionAt(point.x,size.width.toFloat(),thumbPx)*span,commit=false)
            var last=send(down.position);var pressed=true
            while(pressed){val change=awaitPointerEvent().changes.firstOrNull{it.id==down.id}?:break;pressed=change.pressed;if(pressed){change.consume();last=send(change.position)}}
            held=false
            finished?.invoke(last)
        // Audit S15: the face fills the 32 dp target, so its rail sits on the target's centre line.
        }},contentAlignment=Alignment.Center) {
            SliderFace(fraction,held,Modifier.matchParentSize())
        }
    }
}

/** A choice of two to five options: label left, segmented control right. */
@Composable internal fun RiffSegmentedRow(label:String,options:List<String>,selected:Int,onSelect:(Int)->Unit,
    tag:String,modifier:Modifier=Modifier,description:String?=null) {
    Column(modifier.fillMaxWidth().padding(vertical=RiffDesktop.compactGap)) {
        RiffText(label,style=RiffText.body)
        description?.let{RiffText(it,style=RiffText.subtitle,color=RiffColors.muted,maxLines=2)}
        Spacer(Modifier.height(RiffDesktop.detailGap))
        SegmentedFace(options,selected,onSelect,tag,null,null,Modifier.fillMaxWidth())
    }
}

/**
 * Owner, 20 November 2026: a slider shows the value its own input last set while the pointer is down and until the
 * caller's value catches up (or a short wait passes), so the thumb never trails a fast drag.
 */
@Composable internal fun rememberSliderFollow(external:Float,held:Boolean):MutableState<Float?> {
    val local=remember{mutableStateOf<Float?>(null)}
    var lastExternal by remember{mutableFloatStateOf(external)}
    if(!held&&kotlin.math.abs(external-lastExternal)>=SLIDER_SETTLED) {
        local.value=null
    }
    SideEffect{lastExternal=external}
    LaunchedEffect(external,held,local.value){
        val shown=local.value?:return@LaunchedEffect
        if(held)return@LaunchedEffect
        if(kotlin.math.abs(shown-external)<SLIDER_SETTLED)local.value=null
        else{kotlinx.coroutines.delay(SLIDER_ECHO_WAIT_MS);local.value=null}
    }
    return local
}
private const val SLIDER_SETTLED=1e-4f
private const val SLIDER_ECHO_WAIT_MS=400L
