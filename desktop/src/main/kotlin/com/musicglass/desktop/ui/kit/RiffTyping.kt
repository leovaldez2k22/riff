package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged

@Stable internal class TypingState {
    private val focused=mutableStateMapOf<Any,Boolean>()
    val active:Boolean get()=focused.isNotEmpty()
    fun set(key:Any,active:Boolean){if(active)focused[key]=true else focused.remove(key)}
}
internal val LocalTypingState=staticCompositionLocalOf {TypingState()}
internal fun Modifier.riffTypingField():Modifier=composed {
    val typing=LocalTypingState.current;val key=remember {Any()}
    DisposableEffect(typing,key){onDispose {typing.set(key,false)}}
    onFocusChanged {typing.set(key,it.hasFocus)}
}
