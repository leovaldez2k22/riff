@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect

@Composable private fun scrollbarStyle(hovered:Boolean)=ScrollbarStyle(
    minimalHeight=RiffDesktop.scrollbarMinimumLength,thickness=if(hovered)RiffDesktop.scrollbarWidth else RiffDesktop.scrollbarThumb,
    shape=RoundedCornerShape(RiffDesktop.scrollbarThumbRadius),hoverDurationMillis=130,
    unhoverColor=Color.White.copy(alpha=RiffOpacity.quiet),hoverColor=Color.White.copy(alpha=RiffOpacity.photoScrim))

@Composable internal fun RiffScrollbar(state:LazyListState,horizontal:Boolean=false,modifier:Modifier=Modifier,onUserScroll:(()->Unit)?=null) {
    var hovered by remember {mutableStateOf(false)};var recent by remember {mutableStateOf(true)}
    val reduced=LocalMotionPolicy.current.reduced
    LaunchedEffect(state.isScrollInProgress){recent=true;if(!state.isScrollInProgress){delay(RiffDesktop.scrollbarIdleMs);recent=false}}
    val opacity by animateFloatAsState(if(reduced||hovered||recent)1f else 0f,tween(if(reduced)0 else GlassMotion.pressMs))
    val mod=modifier.observeScrollbarMovement(state,onUserScroll).alpha(opacity).onPointerEvent(PointerEventType.Enter){hovered=true}.onPointerEvent(PointerEventType.Exit){hovered=false}
    if(horizontal)HorizontalScrollbar(rememberScrollbarAdapter(state),mod.height(RiffDesktop.scrollbarWidth),style=scrollbarStyle(hovered))
    else VerticalScrollbar(rememberScrollbarAdapter(state),mod.width(RiffDesktop.scrollbarWidth),style=scrollbarStyle(hovered))
}

/** A scrollbar changes LazyListState directly, so its real pointer movement needs a separate signal. */
@Composable private fun Modifier.observeScrollbarMovement(state:LazyListState,onUserScroll:(()->Unit)?):Modifier {
    if(onUserScroll==null)return this
    var pressedAt by remember(state){mutableStateOf<Pair<Int,Int>?>(null)}
    val listener by rememberUpdatedState(onUserScroll)
    LaunchedEffect(state,pressedAt){
        val initial=pressedAt?:return@LaunchedEffect
        snapshotFlow{state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset}.collect{if(it!=initial)listener()}
    }
    return onPointerEvent(PointerEventType.Press,pass=PointerEventPass.Initial){pressedAt=state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset}
        .onPointerEvent(PointerEventType.Release,pass=PointerEventPass.Final){
            if(pressedAt?.let{it!=(state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset)}==true)listener()
            pressedAt=null
        }.onPointerEvent(PointerEventType.Exit){if(it.changes.none{change->change.pressed})pressedAt=null}
}

@Composable internal fun RiffLazyColumn(
    modifier:Modifier=Modifier,state:LazyListState=rememberLazyListState(),contentPadding:PaddingValues=PaddingValues(RiffDesktop.zero),
    reverseLayout:Boolean=false,verticalArrangement:Arrangement.Vertical=Arrangement.Top,
    horizontalAlignment:Alignment.Horizontal=Alignment.Start,userScrollEnabled:Boolean=true,onUserScroll:(()->Unit)?=null,edgeFade:Boolean=true,content:LazyListScope.()->Unit
) {
    Box(modifier) {
        LazyColumn(Modifier.fillMaxSize().then(if(edgeFade)Modifier.riffEdgeFade()else Modifier),state,contentPadding,reverseLayout,verticalArrangement,horizontalAlignment,userScrollEnabled=userScrollEnabled,content=content)
        RiffScrollbar(state,modifier=Modifier.align(Alignment.CenterEnd).fillMaxHeight(),onUserScroll=onUserScroll)
    }
}
@Composable internal fun RiffLazyRow(
    modifier:Modifier=Modifier,state:LazyListState=rememberLazyListState(),contentPadding:PaddingValues=PaddingValues(RiffDesktop.zero),
    reverseLayout:Boolean=false,horizontalArrangement:Arrangement.Horizontal=Arrangement.Start,
    verticalAlignment:Alignment.Vertical=Alignment.Top,userScrollEnabled:Boolean=true,scrollbar:Boolean=true,content:LazyListScope.()->Unit
) {
    Box(modifier) {
        LazyRow(Modifier.fillMaxSize(),state,contentPadding,reverseLayout,horizontalArrangement,verticalAlignment,userScrollEnabled=userScrollEnabled,content=content)
        if(scrollbar)RiffScrollbar(state,true,Modifier.align(Alignment.BottomCenter).fillMaxWidth())
    }
}

/** ScrollState surfaces use the same visible, edge-draggable thumb, without adding a layout wrapper. */
internal fun Modifier.riffVerticalScroll(state:ScrollState):Modifier=riffScroll(state,false)
internal fun Modifier.riffHorizontalScroll(state:ScrollState):Modifier=riffScroll(state,true)
private fun Modifier.riffScroll(state:ScrollState,horizontal:Boolean):Modifier=composed {
    val density=LocalDensity.current.density;val scope=rememberCoroutineScope()
    var hovered by remember {mutableStateOf(false)};var recent by remember {mutableStateOf(true)}
    val reduced=LocalMotionPolicy.current.reduced
    LaunchedEffect(state.isScrollInProgress){recent=true;if(!state.isScrollInProgress){delay(RiffDesktop.scrollbarIdleMs);recent=false}}
    val opacity by animateFloatAsState(if(reduced||hovered||recent)1f else 0f,tween(if(reduced)0 else GlassMotion.pressMs))
    val decor=Modifier.onPointerEvent(PointerEventType.Enter){hovered=true}.onPointerEvent(PointerEventType.Exit){hovered=false}
        .pointerInput(state,horizontal,density) {
            awaitEachGesture {
                val down=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
                val edge=if(horizontal)down.position.y>=size.height-8*density else down.position.x>=size.width-8*density
                // Audit A12: only a press on the drawn, visible thumb is the scrollbar's; anywhere else in the edge
                // strip goes to the control underneath.
                val extentNow=(if(horizontal)size.width else size.height).toFloat()
                val along=if(horizontal)down.position.x else down.position.y
                if(!edge||state.maxValue<=0||opacity<=0f||
                    !scrollThumbHit(along,extentNow,state.maxValue,state.value,24*density))return@awaitEachGesture
                down.consume();var target=state.value.toFloat();var previous=down.position
                do {
                    val event=awaitPointerEvent(PointerEventPass.Initial)
                    val change=event.changes.firstOrNull{it.id==down.id}?:break
                    if(!change.pressed)break
                    val extent=(if(horizontal)size.width else size.height).toFloat()
                    val thumb=(extent*extent/(extent+state.maxValue)).coerceIn(minOf(24*density,extent),extent)
                    val delta=if(horizontal)change.position.x-previous.x else change.position.y-previous.y
                    target=(target+delta*state.maxValue/(extent-thumb).coerceAtLeast(1f)).coerceIn(0f,state.maxValue.toFloat())
                    previous=change.position;change.consume();val position=target.toInt()
                    scope.launch {state.scrollTo(position)}
                }while(true)
            }
        }.drawWithContent {
            drawContent()
            if(state.maxValue>0) {
                val extent=if(horizontal)size.width else size.height
                val (offset,length)=scrollThumbSpan(extent,state.maxValue,state.value,24*density)
                val thickness=(if(hovered)RiffDesktop.scrollbarWidth else RiffDesktop.scrollbarThumb).toPx()
                val inset=thickness/2
                val start=if(horizontal)Offset(offset,size.height-inset) else Offset(size.width-inset,offset)
                val end=if(horizontal)Offset(offset+length,size.height-inset) else Offset(size.width-inset,offset+length)
                drawLine(Color.White.copy(alpha=RiffOpacity.loaded*opacity),start,end,thickness,cap=androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
    val decorated=this.then(decor)
    if(horizontal)decorated.horizontalScroll(state)else decorated.verticalScroll(state)
}

/** The thumb's start and length along a [extent]-long track, used for both drawing and hit-testing (audit A12). */
internal fun scrollThumbSpan(extent:Float,maxValue:Int,value:Int,minLength:Float):Pair<Float,Float> {
    if(maxValue<=0)return 0f to extent
    val length=(extent*extent/(extent+maxValue)).coerceIn(minOf(minLength,extent),extent)
    return (extent-length)*value.coerceIn(0,maxValue)/maxValue to length
}

internal fun scrollThumbHit(at:Float,extent:Float,maxValue:Int,value:Int,minLength:Float):Boolean {
    val (start,length)=scrollThumbSpan(extent,maxValue,value,minLength)
    return at>=start&&at<=start+length
}
