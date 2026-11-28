@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun artworkRequestPixels(physicalSize:Float):Int {
    var result=64
    while(result<physicalSize&&result<2048)result*=2
    return result
}
internal fun deckDragAction(delta:Float,threshold:Float)=when {delta<=-threshold->1;delta>=threshold->-1;else->0}

@Composable internal fun PlayerDeck(prev:SongItem?,current:SongItem,next:SongItem?,onNext:()->Unit,onPrev:()->Unit,
    position:()->Long,onSeek:(Long)->Unit,modifier:Modifier=Modifier,entryKey:String=current.scope+":"+current.id,onDragging:(Boolean)->Unit={}) {
    val reduced=LocalMotionPolicy.current.reduced;val density=LocalDensity.current
    var drag by remember(entryKey){mutableFloatStateOf(0f)}
    val canNext by rememberUpdatedState(next!=null);val canPrev by rememberUpdatedState(prev!=null)
    val dragChanged by rememberUpdatedState(onDragging)
    val forward by rememberUpdatedState(onNext);val backward by rememberUpdatedState(onPrev)
    BoxWithConstraints(modifier,contentAlignment=Alignment.Center) {
        val side=minOf(maxHeight,maxWidth*.82f)
        val pixels=artworkRequestPixels(with(density){side.toPx()})
        val threshold=with(density){RiffSpace.touch.toPx()}
        if(prev?.available==true)Box(Modifier.size(side).offset(x=-side*.12f).graphicsLayer{scaleX=.9f;scaleY=.9f;rotationZ=if(reduced)0f else -3f;alpha=RiffOpacity.deckPeek}
            .clip(RoundedCornerShape(RiffRadius.hero)).trackArtwork(prev,pixels).riffClickable(label="Previous track",onClick=onPrev))
        if(next?.available==true)Box(Modifier.size(side).offset(x=side*.12f).graphicsLayer{scaleX=.9f;scaleY=.9f;rotationZ=if(reduced)0f else 3f;alpha=RiffOpacity.deckPeek}
            .clip(RoundedCornerShape(RiffRadius.hero)).trackArtwork(next,pixels).riffClickable(label="Next track",onClick=onNext))
        Box(Modifier.size(side).offset {IntOffset(if(reduced)0 else drag.roundToInt(),0)}.clip(RoundedCornerShape(RiffRadius.hero))
            .trackArtwork(current,pixels).riffArtworkSeek(position,current.durationMs,onSeek)
            .onPointerEvent(PointerEventType.Scroll){event->
                val amount=event.changes.firstOrNull()?.scrollDelta?.x?:0f
                if(amount!=0f){if(amount>0&&next!=null)forward()else if(amount<0&&prev!=null)backward();event.changes.forEach{it.consume()}}
            }.pointerInput(entryKey,threshold) {
                detectHorizontalDragGestures(onDragStart={drag=0f;dragChanged(true)},onDragCancel={drag=0f;dragChanged(false)},onDragEnd={
                    when(deckDragAction(drag,threshold)){1->if(canNext)forward();-1->if(canPrev)backward()};drag=0f;dragChanged(false)
                }) {change,amount->change.consume();drag+=amount}
            })
    }
}
