@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.unit.dp
import java.awt.Rectangle

internal data class TitleBarState(val route:String,val mini:Boolean,val maximized:Boolean,val query:String="",val canGoBack:Boolean=false,val canGoForward:Boolean=false)
internal enum class CaptionAction { RestoreMain,Minimize,Maximize,Close,Search,Back,Forward }

@Composable internal fun TitleBar(
    state:TitleBarState,onCaption:(CaptionAction)->Unit,
    onCaptionBounds:(Rectangle)->Unit={},onMaximizeBounds:(Rectangle)->Unit={},
    onQuery:(String)->Unit={},onSubmit:()->Unit={},searchFocus:FocusRequester=remember {FocusRequester()},
    onSearchQuery:(String)->Unit={onQuery(it)},suggestions:SearchSuggestions=SearchSuggestions(),onSuggestion:(ProviderHomeCard)->Unit={},
    dragArea:@Composable (Modifier,@Composable ()->Unit)->Unit={modifier,body->Box(modifier){body()}}
) {
    Row(Modifier.fillMaxWidth().height(RiffDesktop.titleBarHeight).riffGlassPanel(),verticalAlignment=Alignment.CenterVertically) {
        // Recovery R3.10 (finding F6): the history buttons sit outside the drag area, so a click never starts a drag.
        if(!state.mini){
            RiffIconButton(RiffIcons.Back,"Back",shortcut="Alt+Left",enabled=state.canGoBack){onCaption(CaptionAction.Back)}
            RiffIconButton(RiffIcons.Forward,"Forward",shortcut="Alt+Right",enabled=state.canGoForward){onCaption(CaptionAction.Forward)}
        }
        dragArea(Modifier.weight(1f).fillMaxHeight().onGloballyPositioned {at->val b=at.boundsInWindow();onCaptionBounds(Rectangle(b.left.toInt(),b.top.toInt(),b.width.toInt(),b.height.toInt()))}) {
            Box(Modifier.fillMaxSize().padding(start=RiffSpace.screenEdge),contentAlignment=Alignment.CenterStart) {
                RiffText("RIFF  /  ${state.route.uppercase()}",style=RiffText.subtitle,color=RiffColors.muted)
            }
        }
        if(!state.mini) {
            var focused by remember{mutableStateOf(false)}
            var selected by remember(state.query,suggestions){mutableIntStateOf(-1)}
            var dismissedFor by remember{mutableStateOf<String?>(null)}
            val count=suggestions.queries.size+suggestions.results.size
            fun activate() {
                val query=suggestions.queries.getOrNull(selected)
                if(query!=null)onSearchQuery(query)
                else suggestions.results.getOrNull(selected-suggestions.queries.size)?.let(onSuggestion)?:onSubmit()
                dismissedFor=query?:state.query
            }
            Box {
            Row(Modifier.widthIn(min=RiffDesktop.searchMinimum,max=RiffDesktop.searchMaximum).padding(end=RiffSpace.rowGap),verticalAlignment=Alignment.CenterVertically) {
                RiffTooltip("Search","Ctrl+K") {RiffIcon(RiffIcons.Search,"Search",modifier=Modifier.riffClickable(label="Search"){onCaption(CaptionAction.Search)})}
                BasicTextField(state.query,onQuery,Modifier.weight(1f).padding(start=RiffSpace.item).focusRequester(searchFocus).onFocusChanged{focused=it.isFocused}.riffTypingField()
                    .onPreviewKeyEvent {event->if(event.type!=KeyEventType.KeyDown)false else when(event.key) {
                        Key.DirectionDown->if(count>0){selected=(selected+1)%count;dismissedFor=null;true}else false
                        Key.DirectionUp->if(count>0){selected=if(selected<=0)count-1 else selected-1;dismissedFor=null;true}else false
                        Key.Enter->{activate();true}
                        Key.Escape->{dismissedFor=state.query;true}
                        else->false
                    }},
                    textStyle=RiffText.body.copy(color=Color.White),singleLine=true,cursorBrush=SolidColor(RiffColors.pink),
                    decorationBox={inner->Box {if(state.query.isEmpty())RiffText("Search music",style=RiffText.subtitle,color=RiffColors.muted);inner()}})
            }
            if(focused&&dismissedFor!=state.query&&count>0)Popup(alignment=Alignment.TopStart,offset=IntOffset(0,48),properties=PopupProperties(focusable=false)) {
                Column(Modifier.width(RiffDesktop.searchMaximum).riffGlassPanel().padding(RiffSpace.item)) {
                    suggestions.queries.forEachIndexed{index,query->RiffButton((if(selected==index)"› "else "")+query,{onSearchQuery(query);dismissedFor=query},emphasis=ButtonEmphasis.Quiet)}
                    suggestions.results.forEachIndexed{index,card->RiffButton((if(selected==index+suggestions.queries.size)"› "else "")+card.title,{onSuggestion(card);dismissedFor=state.query},emphasis=ButtonEmphasis.Quiet)}
                }
            }
            }
        }
        if(state.mini)CaptionButton("Restore main",RiffIcons.Restore){onCaption(CaptionAction.RestoreMain)}
        CaptionButton("Minimize",RiffIcons.Minimize){onCaption(CaptionAction.Minimize)}
        if(!state.mini)CaptionButton(if(state.maximized)"Restore" else "Maximize",if(state.maximized)RiffIcons.Restore else RiffIcons.Maximize,
            Modifier.onGloballyPositioned {at->val b=at.boundsInWindow();onMaximizeBounds(Rectangle(b.left.toInt(),b.top.toInt(),b.width.toInt(),b.height.toInt()))}) {onCaption(CaptionAction.Maximize)}
        CaptionButton("Close",RiffIcons.Close,close=true){onCaption(CaptionAction.Close)}
    }
}
@Composable private fun CaptionButton(label:String,icon:androidx.compose.ui.graphics.vector.ImageVector,modifier:Modifier=Modifier,close:Boolean=false,onClick:()->Unit) {
    var hovered by remember {mutableStateOf(false)}
    RiffTooltip(label) {
        Box(modifier.width(RiffDesktop.captionWidth).fillMaxHeight().onPointerEvent(PointerEventType.Enter){hovered=true}.onPointerEvent(PointerEventType.Exit){hovered=false}
            .drawBehind {if(hovered)drawRect(if(close)RiffColors.captionClose else Color.White.copy(alpha=RiffDesktop.hoverIcon))}
            .riffClickable(label=label,onClick=onClick),contentAlignment=Alignment.Center) {RiffIcon(icon)}
    }
}
