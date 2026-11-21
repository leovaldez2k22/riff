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

/*
 * Owner, 20 November 2026: no scrollbars anywhere. Lists and pages scroll with the wheel, the touchpad and the keyboard;
 * nothing is drawn at their edge and no edge strip takes a press.
 */

@Composable internal fun RiffLazyColumn(
    modifier:Modifier=Modifier,state:LazyListState=rememberLazyListState(),contentPadding:PaddingValues=PaddingValues(RiffDesktop.zero),
    reverseLayout:Boolean=false,verticalArrangement:Arrangement.Vertical=Arrangement.Top,
    horizontalAlignment:Alignment.Horizontal=Alignment.Start,userScrollEnabled:Boolean=true,onUserScroll:(()->Unit)?=null,edgeFade:Boolean=true,
    wrapHeight:Boolean=false,content:LazyListScope.()->Unit
) {
    // [wrapHeight]: the list is only as tall as its rows, up to the space it is given (the sidebar card, 21 November 2026).
    Box(modifier) {
        LazyColumn((if(wrapHeight)Modifier.fillMaxWidth() else Modifier.fillMaxSize()).then(if(edgeFade)Modifier.riffEdgeFade()else Modifier),state,contentPadding,reverseLayout,verticalArrangement,horizontalAlignment,userScrollEnabled=userScrollEnabled,content=content)
    }
}
@Composable internal fun RiffLazyRow(
    modifier:Modifier=Modifier,state:LazyListState=rememberLazyListState(),contentPadding:PaddingValues=PaddingValues(RiffDesktop.zero),
    reverseLayout:Boolean=false,horizontalArrangement:Arrangement.Horizontal=Arrangement.Start,
    verticalAlignment:Alignment.Vertical=Alignment.Top,userScrollEnabled:Boolean=true,scrollbar:Boolean=true,content:LazyListScope.()->Unit
) {
    Box(modifier) {
        LazyRow(Modifier.fillMaxSize(),state,contentPadding,reverseLayout,horizontalArrangement,verticalAlignment,userScrollEnabled=userScrollEnabled,content=content)
    }
}

/** ScrollState surfaces: plain scrolling, with no scrollbar (owner, 20 November 2026). */
internal fun Modifier.riffVerticalScroll(state:ScrollState):Modifier=verticalScroll(state)
internal fun Modifier.riffHorizontalScroll(state:ScrollState):Modifier=horizontalScroll(state)
