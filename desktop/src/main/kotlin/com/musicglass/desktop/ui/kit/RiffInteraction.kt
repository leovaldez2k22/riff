@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class,androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription

internal enum class HoverKind { Row, Icon }

/** Hover snapshot reads occur only in draw, so entering does not recompose row content. */
internal fun Modifier.riffHover(kind:HoverKind=HoverKind.Row):Modifier=composed {
    val opacity=remember {Animatable(0f)};val scope=rememberCoroutineScope();val motion=LocalMotionPolicy.current
    val alpha=if(kind==HoverKind.Row)RiffDesktop.hoverRow else RiffDesktop.hoverIcon
    this.onPointerEvent(PointerEventType.Enter){scope.launch {opacity.animateTo(alpha,GlassMotion.timed(GlassMotion.pressMs,motion))}}
        .onPointerEvent(PointerEventType.Exit){scope.launch {opacity.animateTo(0f,GlassMotion.timed(GlassMotion.pressMs,motion))}}
        .drawWithContent {if(opacity.value>0)drawRect(Color.White.copy(alpha=opacity.value));drawContent()}
}
internal fun Modifier.riffFocusRing():Modifier=composed {
    var focused by remember {mutableStateOf(false)};val input=LocalInputModeManager.current
    this.onFocusChanged {focused=it.hasFocus}.drawWithContent {
        drawContent()
        if(focused&&input.inputMode==InputMode.Keyboard)drawRect(RiffColors.pink,style=Stroke(RiffDesktop.hairline.toPx()))
    }
}

internal fun Modifier.riffClickable(
    enabled:Boolean=true,role:Role?=Role.Button,label:String?=null,onClickLabel:String?=label,
    onDoubleClick:(()->Unit)?=null,onLongClick:(()->Unit)?=null,onClick:()->Unit
):Modifier = sizeIn(minWidth=RiffDesktop.iconTarget,minHeight=RiffDesktop.iconTarget).riffFocusRing().pointerHoverIcon(PointerIcon.Hand).riffHover(if(role==Role.Button)HoverKind.Icon else HoverKind.Row)
    .semantics {if(label!=null)contentDescription=label}
    .combinedClickable(enabled=enabled,role=role,onClickLabel=onClickLabel,onDoubleClick=onDoubleClick,onLongClick=onLongClick,onClick=onClick)
