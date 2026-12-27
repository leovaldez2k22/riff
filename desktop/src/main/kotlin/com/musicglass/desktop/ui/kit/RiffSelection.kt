@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class,androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.composed
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.launch

internal data class RowSelectionResult(val keys:Set<String>,val anchor:String?)
internal fun selectRows(order:List<String>,selected:Set<String>,anchor:String?,clicked:String,control:Boolean,shift:Boolean):RowSelectionResult {
    val at=order.indexOf(clicked);if(at<0)return RowSelectionResult(selected,anchor)
    val first=order.indexOf(anchor)
    if(shift&&first>=0){val range=order.subList(minOf(first,at),maxOf(first,at)+1).toSet();return RowSelectionResult(if(control)selected+range else range,anchor)}
    return RowSelectionResult(if(control)if(clicked in selected)selected-clicked else selected+clicked else setOf(clicked),clicked)
}
/** Occurrences in pick order, independent of subsequent sorting. Song facts survive paging/filter changes. */
@Stable internal class RowSelection(order:List<String>) {
    var order=order;private set
    var picks by mutableStateOf<List<String>>(emptyList());private set
    var selected by mutableStateOf<Set<String>>(emptySet());private set
    var focusedKey by mutableStateOf<String?>(null);private set
    var rowFocused by mutableStateOf(false);private set
    private var anchor:String?=null
    private val songs=linkedMapOf<String,SongItem>()
    private fun set(keys:List<String>){picks=keys.distinct();selected=picks.toSet()}
    fun update(keys:List<String>,retainMissing:Boolean=false){
        if(order===keys)return
        val present=keys.toHashSet();order=keys;if(!retainMissing)set(picks.filter{it in present});if(anchor !in present)anchor=null
        val keep=keys.toHashSet()+selected;songs.keys.retainAll(keep)
    }
    /** Rows of a page with several shelves say so as they are shown; the order they came in is the order of a range. */
    private var learned:LinkedHashSet<String>?=null
    fun learns(){if(learned==null)learned=LinkedHashSet(order)}
    fun seen(key:String){val all=learned?:return;if(all.add(key))order=all.toList()}
    fun rememberSongs(values:Map<String,SongItem>){songs.putAll(values)}
    fun resolve(keys:List<String>)=keys.mapNotNull(songs::get)
    fun click(key:String,control:Boolean,shift:Boolean){
        val result=selectRows(order,selected,anchor,key,control,shift)
        if(shift)set(picks+order.filter{it in result.keys})
        else if(control)set(if(key in selected)picks-key else picks+key)
        else set(listOf(key))
        anchor=result.anchor;focusedKey=key
    }
    fun toggle(key:String){if(key !in order&&key !in selected)return;set(if(key in selected)picks-key else picks+key);anchor=key;focusedKey=key}
    fun focus(key:String,active:Boolean){if(active){focusedKey=key;rowFocused=true}else if(focusedKey==key)rowFocused=false}
    fun move(direction:Int,shift:Boolean){
        if(order.isEmpty())return
        val at=order.indexOf(focusedKey).let{if(it<0)0 else it}
        val next=order[(at+direction).coerceIn(order.indices)]
        if(shift){if(anchor==null)anchor=order[at];click(next,true,true)}else focusedKey=next
    }
    fun all(){set(picks+order)}
    fun clear(){set(emptyList());anchor=null}
}
internal val LocalRowSelection=staticCompositionLocalOf<RowSelection?>{null}
internal fun songSelectionKey(song:SongItem)=song.scope+":"+song.id

@Composable internal fun RiffTrackSelectionScope(order:List<String>,songs:Map<String,SongItem> = emptyMap(),listKey:Any?=Unit,
    resolve:(suspend (List<String>)->List<SongItem>)?=null,retainMissing:Boolean=true,dispatch:HostCommandSink?=null,
    accountToken:AccountToken?=null,learns:Boolean=false,modifier:Modifier=Modifier,content:@Composable ()->Unit) {
    val host=LocalDesktopHost.current
    val token=accountToken?:host?.accounts?.token?.collectAsState()?.value?:remember{AccountToken("guest",0,"offscreen")}
    val selection=remember(listKey,token){RowSelection(order).also{if(learns)it.learns()}}
    SideEffect{if(!learns)selection.update(order,retainMissing);selection.rememberSongs(songs)}
    DisposableEffect(selection){onDispose{selection.clear()}}
    // A main section stays built when another is opened; what was picked there goes.
    val hidden=LocalPageHidden.current
    LaunchedEffect(hidden){if(hidden)selection.clear()}
    val scope=rememberCoroutineScope();val focus=LocalFocusManager.current
    var rootFocused by remember(selection){mutableStateOf(false)}
    var busy by remember(selection){mutableStateOf(false)}
    var message by remember(selection){mutableStateOf<String?>(null)}
    var choosing by remember(selection){mutableStateOf(false)}
    var creating by remember(selection){mutableStateOf(false)}
    val selectionSlice=collectHostSlice<Pair<List<PlaylistItem>,Boolean>>(emptyList<PlaylistItem>() to false){it.libraryPlaylists to (it.accountState is AccountState.SignedIn)}
    val playlists=selectionSlice.first
    val signedIn=selectionSlice.second
    val sink=dispatch?:host?.let{{command:DesktopCommand->it.dispatch(command);Unit}}
    fun act(kind:String,id:String?=null){
        val keys=selection.picks.toList()
        if(keys.isEmpty()||busy)return
        if(keys.size>5000){message="Choose up to 5,000 songs per action";return}
        busy=true
        scope.launch{
            try{
                val tracks=resolve?.invoke(keys)?:selection.resolve(keys)
                if(host!=null&&!host.accounts.isCurrent(token))return@launch
                if(tracks.size!=keys.size){message="Some selected rows are no longer available. Refresh the list and select again.";return@launch}
                val command=when(kind){"next"->DesktopCommand.QueueSelection(tracks,token);"download"->DesktopCommand.DownloadSelection(tracks,token);"never"->DesktopCommand.NeverPlaySelection(tracks,token);"account"->DesktopCommand.AccountWrite(AccountWriteAction.Playlists(tracks,token));"create"->DesktopCommand.CreatePlaylistFromTracks(checkNotNull(id),tracks,token);else->DesktopCommand.AddSelectionToPlaylist(checkNotNull(id),tracks,token)}
                sink?.invoke(command);selection.clear();choosing=false
            }catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}
            catch(_:Exception){message="Selected songs could not be read. Refresh the list and try again."}
            finally{busy=false}
        }
    }
    EscapeLayer(selection.selected.isNotEmpty()){selection.clear();choosing=false}
    CompositionLocalProvider(LocalRowSelection provides selection){
        Box(modifier.fillMaxSize().onPreviewKeyEvent{event->
            if(event.type!=KeyEventType.KeyDown||(!rootFocused&&!selection.rowFocused&&event.key!=Key.Escape))false else when{
                event.key==Key.Escape&&selection.selected.isNotEmpty()->{selection.clear();choosing=false;true}
                event.isCtrlPressed&&event.key==Key.A->{selection.all();true}
                event.isCtrlPressed&&event.key==Key.Enter->{act("next");true}
                event.isCtrlPressed&&event.isShiftPressed&&event.key==Key.B->{act("never");true}
                event.isCtrlPressed&&event.key==Key.D->{act("download");true}
                event.isCtrlPressed&&event.key==Key.P&&selection.selected.isNotEmpty()->{choosing=true;true}
                // Problem 52: a click leaves its row active, and Space then ticked that row instead of pausing. Space picks
                // once something is picked, and with Ctrl; otherwise it stays the player's key.
                event.key==Key.Spacebar&&(event.isCtrlPressed||selection.selected.isNotEmpty())->{(selection.focusedKey?:selection.order.firstOrNull())?.let(selection::toggle);true}
                event.key==Key.Spacebar&&!event.isShiftPressed&&!event.isAltPressed&&sink!=null->{sink(DesktopCommand.TogglePlayPause);true}
                event.key in listOf(Key.DirectionUp,Key.DirectionDown)&&!event.isCtrlPressed&&!event.isAltPressed->{val down=event.key==Key.DirectionDown;selection.move(if(down)1 else -1,event.isShiftPressed);focus.moveFocus(if(down)FocusDirection.Down else FocusDirection.Up);true}
                else->false
            }
        }.then(if(learns)Modifier else Modifier.onFocusChanged{rootFocused=it.isFocused}.focusable())){
            Box(Modifier.fillMaxSize()){content()}
            if(selection.selected.isNotEmpty())Popup(alignment=Alignment.BottomCenter,properties=PopupProperties(focusable=false)){
                SelectionActionBar(selection.picks.size,busy,message,{selection.clear()},{act("next")},{act("download")},{choosing=true},{act("never")},onAccountPlaylist=if(signedIn)({act("account")})else null,
                    modifier=Modifier.padding(bottom=RiffDesktop.dockHeight+RiffDesktop.panelRadius).comesAndGoes())
                if(choosing){
                    RiffMenuPopup(listOf(MenuAction("new","New playlist",RiffIcons.Add){choosing=false;creating=true})+
                        playlists.map{playlist->MenuAction(playlist.id,playlist.name){act("playlist",playlist.id)}}){choosing=false}
                }
            }
            if(creating)NameDialog("New playlist","",{creating=false}){title->creating=false;act("create",title)}
        }
    }
}
@Composable internal fun SelectionActionBar(count:Int,busy:Boolean=false,message:String?=null,onClear:()->Unit,onNext:()->Unit,onDownload:()->Unit,onPlaylist:()->Unit,onNever:()->Unit={},onAccountPlaylist:(()->Unit)?=null,modifier:Modifier=Modifier){
    // R4.21 (G50): a Chrome glass pill above the player bar. Count first, the actions below, and a clear x.
    Column(modifier.widthIn(max=RiffDesktop.selectionBarWidth).riffGlass(RiffGlassRole.Chrome,
        androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.pill)).padding(horizontal=RiffSpace.block,vertical=RiffSpace.tight),
        verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
            RiffText("$count selected",modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
            RiffIconButton(RiffIcons.Close,"Clear selection",onClick=onClear)
        }
        if(count>5000)RiffText("Choose up to 5,000 songs per action",color=RiffColors.muted)
        else if(!busy)FlowRow(horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
            RiffButton("Play next",onNext);RiffButton("Download",onDownload);RiffButton("Add to local playlist",onPlaylist)
            onAccountPlaylist?.let{account->RiffButton("Add to playlist (account)",account)}
            RiffButton("Never play · Ctrl+Shift+B",onNever)
        }else RiffText("Reading selected songs…")
        message?.let{RiffText(it,color=RiffColors.muted,maxLines=3)}
    }
}
@Composable internal fun SelectionCheckbox(key:String){
    val selection=LocalRowSelection.current?:return
    if(selection.selected.isEmpty())return
    val chosen=key in selection.selected
    val accent=LocalAccent.current
    val policy=LocalMotionPolicy.current
    val scale by androidx.compose.animation.core.animateFloatAsState(if(chosen)1f else .82f,
        GlassMotion.pop(policy),label="selection tick")
    // R4.21 (G50, M33): a pink filled box, the white tick popping in.
    Box(Modifier.size(RiffDesktop.iconTarget).background(if(chosen)accent else RiffColors.raised,
        androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card))
        .semantics{selected=chosen}.riffClickable(role=Role.Checkbox,label=if(chosen)"Unselect song"else"Select song"){selection.toggle(key)},contentAlignment=Alignment.Center){
        if(chosen)RiffIcon(RiffIcons.Check,modifier=Modifier.graphicsLayer{scaleX=scale;scaleY=scale})
    }
}
internal fun songClick(selection:RowSelection,key:String,control:Boolean,shift:Boolean,onActivate:()->Unit){
    when{
        control||shift->selection.click(key,control,shift)
        selection.selected.isNotEmpty()->selection.toggle(key)
        else->onActivate()
    }
}
internal fun Modifier.riffSelectableSong(key:String,label:String?=null,focusShape:androidx.compose.ui.graphics.Shape?=null,onActivate:()->Unit):Modifier=composed {
    val selection=LocalRowSelection.current
    var control by remember{mutableStateOf(false)};var shift by remember{mutableStateOf(false)}
    val focus=remember{FocusRequester()}
    LaunchedEffect(selection?.focusedKey){if(selection?.focusedKey==key)focus.requestFocus()}
    // Owner, 20 November: the phone's way. A click plays; holding a song starts picking; while anything is picked a click
    // ticks or unticks it. Ctrl and Shift clicks still pick ranges, as a desktop list should.
    if(selection==null)riffClickable(label=label,focusShape=focusShape,onClick=onActivate)
    else focusRequester(focus).onFocusChanged{selection.focus(key,it.isFocused)}
        .onPointerEvent(PointerEventType.Press){event->control=event.keyboardModifiers.isCtrlPressed;shift=event.keyboardModifiers.isShiftPressed}
        .onPreviewKeyEvent{event->if(event.type==KeyEventType.KeyDown&&event.key==Key.Enter&&!event.isCtrlPressed){onActivate();true}else false}
        .semantics{selected=key in selection.selected;customActions=listOf(CustomAccessibilityAction(if(key in selection.selected)"Unselect"else"Select"){selection.toggle(key);true})}
        .riffClickable(label=label,focusShape=focusShape,onLongClick={selection.toggle(key)}){songClick(selection,key,control,shift,onActivate)}
}
