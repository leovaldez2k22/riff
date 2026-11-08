@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*

internal data class RowSelectionResult(val keys:Set<String>,val anchor:String?)
internal fun selectRows(order:List<String>,selected:Set<String>,anchor:String?,clicked:String,control:Boolean,shift:Boolean):RowSelectionResult {
    val at=order.indexOf(clicked);if(at<0)return RowSelectionResult(selected,anchor)
    val first=order.indexOf(anchor)
    if(shift&&first>=0) {
        val range=order.subList(minOf(first,at),maxOf(first,at)+1).toSet()
        return RowSelectionResult(if(control)selected+range else range,anchor)
    }
    return RowSelectionResult(if(control)if(clicked in selected)selected-clicked else selected+clicked else setOf(clicked),clicked)
}
@Stable internal class RowSelection(order:List<String>) {
    var order=order;private set
    var selected by mutableStateOf<Set<String>>(emptySet());private set
    private var anchor:String?=null
    fun update(keys:List<String>){if(order===keys)return;order=keys;if(selected.isNotEmpty())selected=selected.intersect(keys.toSet());if(anchor!=null&&anchor !in keys)anchor=null}
    fun click(key:String,control:Boolean,shift:Boolean){val result=selectRows(order,selected,anchor,key,control,shift);selected=result.keys;anchor=result.anchor}
    fun all(){selected=order.toSet()}
}
internal val LocalRowSelection=staticCompositionLocalOf<RowSelection?>{null}
@Composable internal fun RiffTrackSelectionScope(order:List<String>,content:@Composable ()->Unit) {
    val selection=remember {RowSelection(order)}
    SideEffect {selection.update(order)}
    CompositionLocalProvider(LocalRowSelection provides selection,content=content)
}
internal fun songSelectionKey(song:SongItem)=song.scope+":"+song.id
internal fun Modifier.riffSelectableSong(key:String,onActivate:()->Unit):Modifier=composed {
    val selection=LocalRowSelection.current
    var control by remember {mutableStateOf(false)};var shift by remember {mutableStateOf(false)}
    if(selection==null)riffClickable(onDoubleClick=onActivate,onClick=onActivate)
    else onPointerEvent(PointerEventType.Press){event->control=event.keyboardModifiers.isCtrlPressed;shift=event.keyboardModifiers.isShiftPressed}
        .onPreviewKeyEvent {event->
            if(event.type!=KeyEventType.KeyDown)false
            else if(event.isCtrlPressed&&event.key==Key.A){selection.all();true}
            else if(event.key==Key.Enter){onActivate();true}else false
        }.semantics {selected=key in selection.selected}.drawWithContent {if(key in selection.selected)drawRect(Color.White.copy(alpha=.12f));drawContent()}
        .riffClickable(onDoubleClick=onActivate){selection.click(key,control,shift)}
}
