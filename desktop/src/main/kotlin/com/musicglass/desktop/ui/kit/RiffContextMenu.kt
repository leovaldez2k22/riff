@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.focusable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.PopupPositionProvider
import kotlin.math.roundToInt
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

private val DANGER_ROWS=setOf("delete","remove","remove-download","remove-playlist","remove-remote","remove-local","hide")
internal data class MenuAction(val id:String,val label:String,val icon:ImageVector?=null,val shortcut:String?=null,val enabled:Boolean=true,val run:()->Unit)

@Composable internal fun RiffMenuPopup(actions:List<MenuAction>,offset:IntOffset=IntOffset.Zero,showDisabled:Boolean=false,anchor:Rect?=null,
    /** Audit S7/S8/F7: a button's whole rectangle, so the menu opens below it (or above when it does not fit). */
    buttonAnchor:Rect?=null,
    /**
     * Owner, 20 November 2026: callers keep the menu composed and pass whether it is open, so closing folds the glass
     * back into its anchor instead of cutting it away. It stays composed only for that fold.
     */
    expanded:Boolean=true,onDismiss:()->Unit) {
    var lingering by remember{mutableStateOf(false)}
    val motion=LocalMotionPolicy.current
    LaunchedEffect(expanded){
        if(expanded)lingering=true
        else if(lingering){kotlinx.coroutines.delay(if(motion.reduced)0L else GlassMotion.selectionMs.toLong()+MENU_FOLD_GRACE_MS);lingering=false}
    }
    if(!expanded&&!lingering)return
    val available=actions.filter{it.enabled};if(available.isEmpty())return
    var selected by remember{mutableIntStateOf(0)}
    fun group(action:MenuAction)=when {
        action.id.startsWith("never-")||action.id in DANGER_ROWS->3
        action.id in setOf("song-share","song-link","select")->2
        action.id in setOf("artist","album","background","history","credits")->1
        else->0
    }
    val target=buttonAnchor?:anchor?.let{Rect(it.left+offset.x,it.top+offset.y,it.left+offset.x,it.top+offset.y)}
    RiffGlassPopup(expanded,onDismiss,anchor=target,paneTitle="Actions",keyHandler={event->
        if(event.type!=KeyEventType.KeyDown)false else when(event.key){
            Key.DirectionDown->{selected=(selected+1)%available.size;true}
            Key.DirectionUp->{selected=(selected+available.size-1)%available.size;true}
            Key.MoveHome->{selected=0;true}
            Key.MoveEnd->{selected=available.lastIndex;true}
            Key.Enter,Key.Spacebar->{available[selected.coerceIn(available.indices)].run();onDismiss();true}
            Key.Escape,Key.Tab->{onDismiss();true}
            else->false
        }
    }) {
        Column(Modifier.fillMaxWidth().semantics{contentDescription="Actions"}) {
            val shown=if(showDisabled)actions else available
            shown.forEachIndexed { position,action->
                if(position>0&&group(shown[position-1])!=group(action))RiffGlassMenuDivider()
                val index=available.indexOf(action)
                val color=if(group(action)==3)RiffRevamp.destructiveText else if(action.enabled)RiffColors.white else RiffColors.muted
                Row(Modifier.fillMaxWidth().heightIn(min=RiffMenu.row)
                    .riffClickable(enabled=action.enabled,role=Role.Button,label=action.label){action.run();onDismiss()}
                    .then(if(index==selected)Modifier.riffSelectedMenuItem()else Modifier)
                    .padding(horizontal=RiffMenu.edge,vertical=RiffSpace.chipGap),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(RiffMenu.iconGap)) {
                    action.icon?.let{RiffIcon(it,tint=color)}
                    RiffText(action.label,style=RiffMenu.text,color=color,modifier=Modifier.weight(1f))
                    if(action.id in setOf("playlist","account-playlist"))RiffIcon(RiffIcons.ChevronRight,tint=RiffColors.muted)
                    action.shortcut?.let{RiffText(it,style=RiffText.subtitle,color=RiffColors.muted)}
                }
            }
        }
    }
}
private fun Modifier.riffSelectedMenuItem()=this.then(Modifier.menuSelectionBackground())
private fun Modifier.menuSelectionBackground()=this.drawBehind {drawRect(Color.White.copy(alpha=RiffOpacity.hover))}

@Composable internal fun RiffContextMenu(actions:List<MenuAction>,openRequests:Int=0,requestAnchor:Rect?=null,content:@Composable ()->Unit) =
    MenuAnchor(actions.any{it.enabled},openRequests,requestAnchor,content){offset,anchor,button,expanded,dismiss->
        RiffMenuPopup(actions,offset,anchor=anchor,buttonAnchor=button,expanded=expanded,onDismiss=dismiss)
    }

/**
 * Lag audit, 27 November 2026 (1-hour live run): every song row and tile wraps a song menu, and each one read the whole
 * host state and built its actions on every state change while closed; on the Radio page that topped the profile. This
 * form builds [actions] only from the moment the menu opens until it has folded away again.
 */
@Composable internal fun RiffLazyContextMenu(openRequests:Int=0,requestAnchor:Rect?=null,actions:@Composable ()->List<MenuAction>,content:@Composable ()->Unit) {
    var built by remember {mutableStateOf(false)}
    MenuAnchor(true,openRequests,requestAnchor,content){offset,anchor,button,expanded,dismiss->
        val motion=LocalMotionPolicy.current
        // Owner, 10 December 2026 (lag): no coroutine for a menu that is closed and folded away.
        if(expanded||built)LaunchedEffect(expanded){
            if(expanded)built=true
            else if(built){kotlinx.coroutines.delay(if(motion.reduced)0L else GlassMotion.selectionMs.toLong()+MENU_FOLD_GRACE_MS+100L);built=false}
        }
        if(built||expanded)RiffMenuPopup(actions(),offset,anchor=anchor,buttonAnchor=button,expanded=expanded,onDismiss=dismiss)
    }
}

@Composable private fun MenuAnchor(canOpen:Boolean,openRequests:Int,requestAnchor:Rect?,content:@Composable ()->Unit,
    popup:@Composable (IntOffset,Rect?,Rect?,Boolean,()->Unit)->Unit) {
    var expanded by remember {mutableStateOf(false)}
    var offset by remember {mutableStateOf(IntOffset.Zero)}
    var anchor by remember {mutableStateOf<Rect?>(null)}
    var button by remember {mutableStateOf<Rect?>(null)}
    val latestRequestAnchor by rememberUpdatedState(requestAnchor)
    val openable by rememberUpdatedState(canOpen)
    // A ⋮ button opens the same menu with a left click: each new request opens it at the button (audit S7), whose
    // rectangle the caller passes; a right click keeps the pointer's place.
    // Owner, 10 December 2026 (lag): every song row and tile has one of these. A closed menu keeps only where it was
    // placed (no state, no window lookup) and launches nothing; its bounds in the window are read as it opens, and
    // followed only while it is open.
    val placed=remember{PlacedHolder()}
    fun placedBounds()=placed.coordinates?.takeIf{it.isAttached}?.boundsInWindow()
    if(openRequests>0)LaunchedEffect(openRequests){if(openable){offset=IntOffset.Zero;anchor=placedBounds();button=latestRequestAnchor;expanded=true}}
    Box(Modifier.onPlaced{placed.coordinates=it}.then(if(expanded)Modifier.onGloballyPositioned{anchor=it.boundsInWindow()} else Modifier)
        .onPointerEvent(PointerEventType.Press){event->
        if(event.buttons.isSecondaryPressed && openable) {button=null;anchor=placedBounds();event.changes.firstOrNull()?.position?.let{offset=IntOffset(it.x.roundToInt(),it.y.roundToInt())};expanded=true;event.changes.forEach{it.consume()}}
    }.onPreviewKeyEvent {event->
        if(event.type==KeyEventType.KeyDown&&(event.key==Key.Menu||(event.key==Key.F10&&event.isShiftPressed))&&openable) {offset=IntOffset.Zero;anchor=placedBounds();button=anchor;expanded=true;true}else false
    }) {
        content()
        popup(offset,anchor,button,expanded){expanded=false}
    }
}

/** Where a closed menu's row was last placed; plain, so placing it again recomposes nothing. */
private class PlacedHolder { var coordinates: androidx.compose.ui.layout.LayoutCoordinates? = null }

/** Reused by card and player menus. Explicit token makes stale popup actions harmless. */
internal fun neverPlayActions(song:SongItem,entries:List<com.musicglass.data.NeverPlayEntry>,token:AccountToken?,dispatch:HostCommandSink):List<MenuAction> {
    if(token==null)return emptyList()
    return neverPlayEntries(song).map{entry->
        val blocked=entries.any{it.key==entry.key&&it.artist==entry.artist}
        val kind=if(entry.artist)"artist"else"song"
        MenuAction("never-$kind",if(blocked)"Play this $kind again"else"Never play this $kind"){dispatch(DesktopCommand.SetNeverPlay(entry,!blocked,token))}
    }
}

/** The platform clipboard is touched only by an explicit menu action; tests supply a local fake. */
@Composable internal fun rememberSongLinkCopy(dispatch:HostCommandSink):(String)->Unit {
    val clipboard=androidx.compose.ui.platform.LocalClipboardManager.current
    return {text->
        val message=try{clipboard.setText(androidx.compose.ui.text.AnnotatedString(text));"Song link copied"}
            catch(_:Exception){"Could not copy the song link"}
        dispatch(DesktopCommand.OsCapabilityNotice(message))
    }
}
@Composable internal fun rememberLyricsCopy(dispatch:HostCommandSink):(String)->Unit {
    val clipboard=androidx.compose.ui.platform.LocalClipboardManager.current
    return {text->
        val message=try{clipboard.setText(androidx.compose.ui.text.AnnotatedString(text));"Lyrics copied"}catch(_:Exception){"Could not copy the lyrics"}
        dispatch(DesktopCommand.OsCapabilityNotice(message))
    }
}
internal fun songLinkActions(song:SongItem,copyText:((String)->Unit)?):List<MenuAction> {
    val id=publicSongId(song)?:return emptyList();val copy=copyText?:return emptyList()
    return listOf(MenuAction("song-share","Share YouTube Music link",RiffIcons.Share){
        songShareText(song.title,song.artist,id,false)?.let(copy)
    })
}

/** How long past the fold a closed menu stays composed, so its last frame is drawn. */
private const val MENU_FOLD_GRACE_MS = 50L
