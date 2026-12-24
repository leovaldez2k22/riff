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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** In-window drag data never goes through the clipboard or a command interpreter. */
@Stable internal class SongDragState {
    private data class Target(val bounds:Rect,val label:String?,val receive:(List<SongItem>)->Unit)
    private val targets=linkedMapOf<Any,Target>()
    var song by mutableStateOf<SongItem?>(null);private set
    /** Every song that is taken along: the picked ones, or the one that was grabbed. */
    var songs by mutableStateOf<List<SongItem>>(emptyList());private set
    var position by mutableStateOf(Offset.Zero);private set
    /** What letting go here does ("Play next"), or null where a drop does nothing. */
    var overLabel by mutableStateOf<String?>(null);private set
    fun register(key:Any,bounds:Rect,label:String?=null,receive:(List<SongItem>)->Unit){targets[key]=Target(bounds,label,receive)}
    fun unregister(key:Any){targets.remove(key)}
    fun begin(value:SongItem,at:Offset,with:List<SongItem> = listOf(value)){song=value;songs=with.ifEmpty{listOf(value)};position=at;overLabel=target()?.label}
    fun move(to:Offset){position=to;overLabel=target()?.label}
    fun cancel(){song=null}
    private fun target():Target?=targets.values.filter{it.bounds.contains(position)}.minByOrNull{it.bounds.width*it.bounds.height}
    fun drop():Boolean {
        val value=songs;if(song==null)return false;song=null
        val target=target()?:return false
        target.receive(value);return true
    }
}
internal val LocalSongDrag=staticCompositionLocalOf<SongDragState?>{null}
internal fun Modifier.riffSongDropTarget(label:String?=null,receive:(List<SongItem>)->Unit):Modifier=composed {
    val state=LocalSongDrag.current?:return@composed this
    val key=remember {Any()};val latest by rememberUpdatedState(receive)
    DisposableEffect(state,key){onDispose {state.unregister(key)}}
    onGloballyPositioned {coordinates->state.register(key,coordinates.boundsInRoot(),label){latest(it)}}
}
internal fun Modifier.riffSongDragSource(song:SongItem,with:()->List<SongItem> = {listOf(song)}):Modifier=composed {
    val state=LocalSongDrag.current?:return@composed this
    if(!song.available)return@composed this
    val current by rememberUpdatedState(song);val taken by rememberUpdatedState(with)
    var coordinates by remember {mutableStateOf<LayoutCoordinates?>(null)}
    this.onGloballyPositioned {coordinates=it}.pointerInput(state) {
        detectDragGestures(onDragStart={position->coordinates?.takeIf{it.isAttached}?.let{state.begin(current,it.localToRoot(position),taken())}},
            onDragCancel=state::cancel,onDragEnd={state.drop()}) {change,_->
            if(state.song!=null){change.consume();coordinates?.takeIf{it.isAttached}?.let{state.move(it.localToRoot(change.position))}}
        }
    }
}
/** O11: said under the song's name while it is dragged. */
internal const val DROP_HINT="Drop on the player bar to play next, or on Library to add to a playlist"
@Composable internal fun SongDragPreview(state:SongDragState) {
    val song=state.song?:return
    // Audit F17: the preview is measured and kept inside the shell, flipping to the pointer's other side near an edge.
    var shell by remember {mutableStateOf(androidx.compose.ui.unit.IntSize.Zero)}
    var preview by remember {mutableStateOf(androidx.compose.ui.unit.IntSize.Zero)}
    Box(Modifier.fillMaxSize().onSizeChanged {shell=it}) {
    Row(Modifier.offset {dragPreviewOrigin(state.position,preview,shell,RiffDesktop.rowInset.roundToPx())}
        .onSizeChanged {preview=it}
        .widthIn(max=RiffDesktop.dropTargetMaximumWidth).riffGlass(RiffGlassRole.Popup, androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)).padding(RiffSpace.rowPad),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        RiffIcon(RiffIcons.Queue)
        Column {
            RiffText(if(state.songs.size>1)"${state.songs.size} songs" else song.title,style=RiffText.subtitle)
            RiffText(state.overLabel?:DROP_HINT,style=RiffText.subtitle,color=if(state.overLabel!=null)RiffColors.white else RiffColors.muted)
        }
    }
    }
}

/** Audit F17: the preview's top-left, [gap] past the pointer, on its other side when there is no room, inside [shell]. */
internal fun dragPreviewOrigin(pointer:Offset,preview:androidx.compose.ui.unit.IntSize,shell:androidx.compose.ui.unit.IntSize,gap:Int):IntOffset {
    fun axis(at:Float,length:Int,room:Int):Int {
        val after=at.roundToInt()+gap
        val start=if(after+length<=room||room<=0) after else at.roundToInt()-gap-length
        return if(room<=0) start else start.coerceIn(0,(room-length).coerceAtLeast(0))
    }
    return IntOffset(axis(pointer.x,preview.width,shell.width),axis(pointer.y,preview.height,shell.height))
}

/** OS drops route folders to local library watching and playlist files into import preview; no file URL is opened. */
internal fun desktopDroppedFile(file:java.io.File,blendOpen:Boolean=false):DesktopCommand = when {
    file.isDirectory->DesktopCommand.RegisterLibraryRoot(file)
    blendOpen||file.extension.lowercase() in setOf("png","jpg","jpeg","bmp","gif","webp")->DesktopCommand.Blend(BlendAction.Read(BlendImage.FileImage(file)))
    file.extension.lowercase() in setOf("csv","m3u","m3u8","json")->DesktopCommand.PlaylistImport(PlaylistImportAction.Read(file))
    else->DesktopCommand.PlayFile(file)
}

/** The YouTube link in what was dropped from a browser, or null. */
internal fun droppedLink(transferable:java.awt.datatransfer.Transferable):String? = runCatching {
    if(!transferable.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.stringFlavor))return null
    (transferable.getTransferData(java.awt.datatransfer.DataFlavor.stringFlavor) as? String)?.takeIf{parseYouTubeLink(it)!=null}
}.getOrNull()
