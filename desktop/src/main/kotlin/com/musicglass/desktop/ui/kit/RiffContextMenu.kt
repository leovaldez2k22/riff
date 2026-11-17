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

internal data class MenuAction(val id:String,val label:String,val icon:ImageVector?=null,val shortcut:String?=null,val enabled:Boolean=true,val run:()->Unit)

@Composable internal fun RiffMenuPopup(actions:List<MenuAction>,offset:IntOffset=IntOffset.Zero,showDisabled:Boolean=false,onDismiss:()->Unit) {
    val available=actions.filter {it.enabled};if(available.isEmpty())return
    var selected by remember {mutableIntStateOf(0)};val focus=remember {FocusRequester()}
    val position=remember(offset) {object:PopupPositionProvider {
        override fun calculatePosition(anchorBounds:IntRect,windowSize:IntSize,layoutDirection:LayoutDirection,popupContentSize:IntSize)=IntOffset(
            (anchorBounds.left+offset.x).coerceIn(0,(windowSize.width-popupContentSize.width).coerceAtLeast(0)),
            (anchorBounds.top+offset.y).coerceIn(0,(windowSize.height-popupContentSize.height).coerceAtLeast(0)))
    }}
    Popup(popupPositionProvider=position,onDismissRequest=onDismiss,properties=PopupProperties(focusable=true)) {
        Column(Modifier.widthIn(min=RiffDesktop.menuMinimumWidth,max=RiffDesktop.menuMaximumWidth).riffGlass(RiffGlassRole.Popup, androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card))
            .focusRequester(focus).focusable().onPreviewKeyEvent {event->
                if(event.type!=KeyEventType.KeyDown)false else when(event.key) {
                    Key.DirectionDown->{selected=(selected+1)%available.size;true}
                    Key.DirectionUp->{selected=(selected+available.size-1)%available.size;true}
                    Key.MoveHome->{selected=0;true}
                    Key.MoveEnd->{selected=available.lastIndex;true}
                    Key.Enter,Key.Spacebar->{available[selected.coerceIn(available.indices)].run();onDismiss();true}
                    Key.Escape,Key.Tab->{onDismiss();true}
                    else->true
                }
            }.padding(RiffSpace.chipGap).semantics {contentDescription="Actions"}) {
            (if(showDisabled)actions else available).forEach {action->
                val index=available.indexOf(action)
                Row(Modifier.fillMaxWidth().heightIn(min=RiffDesktop.desktopRowHeight)
                    .riffClickable(enabled=action.enabled,role=Role.Button,label=action.label){action.run();onDismiss()}
                    .then(if(index==selected)Modifier.riffSelectedMenuItem() else Modifier)
                    .padding(horizontal=RiffSpace.rowPad,vertical=RiffSpace.chipGap),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(RiffSpace.rowPad)) {
                    action.icon?.let {RiffIcon(it)}
                    RiffText(action.label,style=RiffMenu.text,color=if(action.enabled)RiffColors.white else RiffColors.muted,modifier=Modifier.weight(1f))
                    action.shortcut?.let{RiffText(it,style=RiffText.subtitle,color=RiffColors.muted)}
                }
            }
        }
        LaunchedEffect(Unit){focus.requestFocus()}
    }
}
private fun Modifier.riffSelectedMenuItem()=this.then(Modifier.menuSelectionBackground())
private fun Modifier.menuSelectionBackground()=this.drawBehind {drawRect(Color.White.copy(alpha=RiffOpacity.hover))}

@Composable internal fun RiffContextMenu(actions:List<MenuAction>,content:@Composable ()->Unit) {
    var expanded by remember {mutableStateOf(false)}
    var offset by remember {mutableStateOf(IntOffset.Zero)}
    Box(Modifier.onPointerEvent(PointerEventType.Press){event->
        if(event.buttons.isSecondaryPressed && actions.any{it.enabled}) {event.changes.firstOrNull()?.position?.let{offset=IntOffset(it.x.roundToInt(),it.y.roundToInt())};expanded=true;event.changes.forEach{it.consume()}}
    }.onPreviewKeyEvent {event->
        if(event.type==KeyEventType.KeyDown&&(event.key==Key.Menu||(event.key==Key.F10&&event.isShiftPressed))&&actions.any{it.enabled}) {offset=IntOffset.Zero;expanded=true;true}else false
    }) {
        content()
        if(expanded)RiffMenuPopup(actions,offset){expanded=false}
    }
}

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
internal fun songLinkActions(song:SongItem,copyText:((String)->Unit)?):List<MenuAction> {
    val id=publicSongId(song)?:return emptyList();val copy=copyText?:return emptyList()
    return listOf(false,true).map{universal->MenuAction(if(universal)"song-link"else"song-share",if(universal)"Copy song.link"else"Copy song link",RiffIcons.Open){
        songShareText(song.title,song.artist,id,universal)?.let(copy)
    }}
}
