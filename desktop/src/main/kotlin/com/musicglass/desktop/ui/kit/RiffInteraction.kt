@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class,androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.musicglass.desktop

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch

/** What kind of surface it is: icons get a round focus ring. Nothing glows under the pointer (owner, 20 November 2026). */
internal enum class HoverKind { Row, Tile, Icon, None }

/** M34: the keyboard focus ring fades in over `pressMs`, and is not drawn for pointer input. */
/** Audit S17: the ring follows [shape] and sits inside the bounds, so a round clip cannot cut it into fragments. */
internal fun Modifier.riffFocusRing(shape:androidx.compose.ui.graphics.Shape=androidx.compose.ui.graphics.RectangleShape):Modifier=composed {
    var focused by remember {mutableStateOf(false)};val input=LocalInputModeManager.current
    val motion=LocalMotionPolicy.current
    val accent=LocalAccent.current
    val alpha=remember{Animatable(0f)}
    val shown=focused&&input.inputMode==InputMode.Keyboard
    LaunchedEffect(shown){alpha.animateTo(if(shown)1f else 0f,GlassMotion.timed(GlassMotion.pressMs,motion))}
    this.onFocusChanged {focused=it.hasFocus}.drawWithContent {
        drawContent()
        if(alpha.value>0f){
            val stroke=RiffDesktop.hairline.toPx()
            inset(stroke/2){
                drawOutline(shape.createOutline(size,layoutDirection,this),accent.copy(alpha=alpha.value),style=Stroke(stroke))
            }
        }
    }
}

/**
 * M14: springy interactive press squeeze, purely in graphicsLayer so layout never shifts and mouse hover never
 * triggers full-stage repaints. Reduced motion keeps scale at 1.
 */
internal fun Modifier.riffPressFeedback(source:MutableInteractionSource):Modifier=composed {
    val motion=LocalMotionPolicy.current
    val pressed by source.collectIsPressedAsState()
    val target = if (pressed && !motion.reduced) RiffMotionTokens.pressScale else 1f
    val scaleState = animateFloatAsState(target, GlassMotion.settle(motion), label="surface press")
    this.graphicsLayer { val s = scaleState.value; scaleX = s; scaleY = s }
}

internal fun Modifier.riffClickable(
    enabled:Boolean=true,role:Role?=Role.Button,label:String?=null,onClickLabel:String?=label,
    onDoubleClick:(()->Unit)?=null,onLongClick:(()->Unit)?=null,hover:HoverKind=HoverKind.Row,
    focusShape:androidx.compose.ui.graphics.Shape?=null,onClick:()->Unit
):Modifier = composed {
    val source=remember{MutableInteractionSource()}
    sizeIn(minWidth=RiffDesktop.iconTarget,minHeight=RiffDesktop.iconTarget).riffPressFeedback(source)
        .riffFocusRing(focusShape?:if(hover==HoverKind.Icon)androidx.compose.foundation.shape.CircleShape else androidx.compose.ui.graphics.RectangleShape)
        .pointerHoverIcon(PointerIcon.Hand)
        .semantics {if(label!=null)contentDescription=label}
        .combinedClickable(interactionSource=source,indication=null,enabled=enabled,role=role,onClickLabel=onClickLabel,
            onDoubleClick=onDoubleClick,onLongClick=onLongClick,onClick=onClick)
}

/**
 * Owner, 20 November (bug 11): a surface over the page (the full player, the bottom bar) blocks pointer input from
 * reaching siblings behind it. Its own children run first on the Main pass (child -> parent); we intentionally do NOT
 * consume Move events here because Compose's waitForUpOrCancellation checks change.isConsumed on Final and would
 * cancel any child button click whenever the pointer moves even 1px between press and release.
 */
internal fun Modifier.blockInputBehind(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Main)
            if (event.type == PointerEventType.Press || event.type == PointerEventType.Scroll) {
                event.changes.forEach { it.consume() }
            }
        }
    }
}
