package com.musicglass.desktop

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** In-window drag data never goes through the clipboard or a command interpreter. */
@Stable internal class SongDragState {
    private data class Target(val bounds:Rect,val receive:(SongItem)->Unit)
    private val targets=linkedMapOf<Any,Target>()
    var song by mutableStateOf<SongItem?>(null);private set
    var position by mutableStateOf(Offset.Zero);private set
    fun register(key:Any,bounds:Rect,receive:(SongItem)->Unit){targets[key]=Target(bounds,receive)}
    fun unregister(key:Any){targets.remove(key)}
    fun begin(value:SongItem,at:Offset){song=value;position=at}
    fun move(to:Offset){position=to}
    fun cancel(){song=null}
    fun drop():Boolean {
        val value=song?:return false;song=null
        val target=targets.values.filter{it.bounds.contains(position)}.minByOrNull{it.bounds.width*it.bounds.height}?:return false
        target.receive(value);return true
    }
}
internal val LocalSongDrag=staticCompositionLocalOf<SongDragState?>{null}
internal fun Modifier.riffSongDropTarget(receive:(SongItem)->Unit):Modifier=composed {
    val state=LocalSongDrag.current?:return@composed this
    val key=remember {Any()};val latest by rememberUpdatedState(receive)
    DisposableEffect(state,key){onDispose {state.unregister(key)}}
    onGloballyPositioned {coordinates->state.register(key,coordinates.boundsInRoot()){latest(it)}}
}
internal fun Modifier.riffSongDragSource(song:SongItem):Modifier=composed {
    val state=LocalSongDrag.current?:return@composed this
    if(!song.available)return@composed this
    val current by rememberUpdatedState(song)
    var coordinates by remember {mutableStateOf<LayoutCoordinates?>(null)}
    this.onGloballyPositioned {coordinates=it}.pointerInput(state) {
        detectDragGestures(onDragStart={position->coordinates?.takeIf{it.isAttached}?.let{state.begin(current,it.localToRoot(position))}},
            onDragCancel=state::cancel,onDragEnd={state.drop()}) {change,_->
            if(state.song!=null){change.consume();coordinates?.takeIf{it.isAttached}?.let{state.move(it.localToRoot(change.position))}}
        }
    }
}
@Composable internal fun SongDragPreview(state:SongDragState) {
    val song=state.song?:return
    Row(Modifier.offset {IntOffset(state.position.x.roundToInt()+12,state.position.y.roundToInt()+12)}
        .widthIn(max=RiffDesktop.dropTargetMaximumWidth).riffGlass(RiffGlassRole.Popup, androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)).padding(RiffSpace.rowPad),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        RiffIcon(RiffIcons.Queue);RiffText(song.title,style=RiffText.subtitle)
    }
}

/** OS drops route playlist files into the same preview as the explicit picker; no file URL is opened. */
internal fun desktopDroppedFile(file:java.io.File,blendOpen:Boolean=false):DesktopCommand = when {
    blendOpen||file.extension.lowercase() in setOf("png","jpg","jpeg","bmp","gif","webp")->DesktopCommand.Blend(BlendAction.Read(BlendImage.FileImage(file)))
    file.extension.lowercase() in setOf("csv","m3u","m3u8","json")->DesktopCommand.PlaylistImport(PlaylistImportAction.Read(file))
    else->DesktopCommand.AddFileToQueue(file)
}
