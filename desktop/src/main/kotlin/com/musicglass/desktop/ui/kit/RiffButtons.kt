@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics

/**
 * Recovery R3.1: the control kit's buttons, chips, tabs and links. Each control keeps its input and semantics here;
 * the drawn part lives in a face at the bottom, which R3.22-R3.26 replace with Kyant glass without touching a screen.
 */
internal enum class ButtonEmphasis { Primary, Secondary, Quiet }

/** An action: does something now. Primary = accent fill with dark text; Secondary = glass wash; Quiet = text only. */
@Composable internal fun RiffButton(text:String,onClick:()->Unit,modifier:Modifier=Modifier,
    emphasis:ButtonEmphasis=ButtonEmphasis.Secondary,icon:ImageVector?=null,enabled:Boolean=true,
    tooltip:String?=null,shortcut:String?=null) {
    var hovered by remember{mutableStateOf(false)}
    val body:@Composable ()->Unit = {
        Box(modifier.height(RiffDesktop.iconTarget).clip(RiffGlassButton.shape)
            .onPointerEvent(PointerEventType.Enter){hovered=true}.onPointerEvent(PointerEventType.Exit){hovered=false}
            .riffClickable(enabled=enabled,role=Role.Button,label=text,onClick=onClick).focusable()
            .then(if(enabled)Modifier else Modifier.alpha(RiffOpacity.quiet))
            .semantics{if(!enabled)disabled()}) {
            ButtonFace(emphasis,enabled,hovered,pressed=false) {
                Row(Modifier.padding(horizontal=RiffDesktop.cardInset),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(RiffDesktop.microInset)) {
                    icon?.let{RiffIcon(it,tint=when(emphasis){ButtonEmphasis.Primary->RiffColors.ink;ButtonEmphasis.Secondary->RiffColors.white;ButtonEmphasis.Quiet->if(hovered)RiffColors.white else RiffColors.muted},modifier=Modifier.size(RiffDesktop.rowInset))}
                    RiffText(text,style=RiffText.subtitle,color=when(emphasis){
                        ButtonEmphasis.Primary->RiffColors.ink
                        ButtonEmphasis.Secondary->RiffColors.white
                        ButtonEmphasis.Quiet->if(hovered)RiffColors.white else RiffColors.muted})
                }
            }
        }
    }
    if(tooltip!=null||shortcut!=null)RiffTooltip(tooltip?:text,shortcut){body()}else body()
}

/** A choice that stays chosen: shows a check when selected; a checkbox alone, a radio button inside [RiffChipGroup]. */
@Composable internal fun RiffChip(text:String,selected:Boolean,onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true) {
    ChipControl(text,selected,enabled,Role.Checkbox,onClick,modifier)
}

/**
 * Several chips where at most one is selected (radio semantics; arrow keys move while the group has focus). [soft] is
 * Home's look (owner, 21 November 2026, Home markup change 3): softly filled chips with no glass lens and no check slot,
 * the chosen one white with dark text. A [selected] outside the labels chooses none.
 */
@Composable internal fun RiffChipGroup(labels:List<String>,selected:Int,onSelect:(Int)->Unit,modifier:Modifier=Modifier,soft:Boolean=false) {
    // R4.4: one Control lens glides behind the chips, carrying the selected chip's white face; the chips keep their own
    // Chip glass, and the chosen one skips its face so the lens shows through it.
    val bounds=remember{androidx.compose.runtime.mutableStateMapOf<Int,androidx.compose.ui.geometry.Rect>()}
    val chosen=if(soft)selected else selected.coerceIn(0,labels.lastIndex.coerceAtLeast(0))
    Box(modifier.onPreviewKeyEvent{event->
            if(event.type!=KeyEventType.KeyDown||labels.isEmpty())false else when(event.key){
                Key.DirectionRight,Key.DirectionDown->{onSelect((selected+1)%labels.size);true}
                Key.DirectionLeft,Key.DirectionUp->{onSelect(if(selected<0)labels.lastIndex else (selected-1+labels.size)%labels.size);true}
                else->false
            }
        }.focusable()) {
        // R4.11/13: one row that scrolls when the chips outgrow the width, as the phone's does.
        Box(Modifier.horizontalScroll(rememberScrollState())) {
        if(!soft)RiffChipLens(bounds[chosen])
        Row(horizontalArrangement=Arrangement.spacedBy(RiffDesktop.microInset),verticalAlignment=Alignment.CenterVertically) {
            labels.forEachIndexed{index,label->
                val on=index==chosen
                Box(Modifier.height(RiffDesktop.iconTarget).clip(RoundedCornerShape(RiffRadius.pill))
                    .onGloballyPositioned{coords->bounds[index]=coords.boundsInParent()}
                    .riffClickable(role=Role.RadioButton,label=label){onSelect(index)}.focusable()
                    .semantics{this.selected=on;role=Role.RadioButton}) {
                    if(soft)Box(Modifier.riffGlass(RiffGlassRole.Chip,RoundedCornerShape(RiffRadius.pill),
                        tint=if(on)RiffColors.white else RiffColors.white.copy(alpha=RiffHome.softFill))
                        .padding(horizontal=RiffDesktop.compactInset).fillMaxHeight(),contentAlignment=Alignment.Center) {
                        RiffText(label,style=RiffText.subtitle,color=if(on)RiffColors.ink else RiffColors.white)
                    } else ChipFace(on,hovered=false) {
                        Row(Modifier.padding(horizontal=RiffDesktop.compactInset),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(RiffDesktop.microInset)) {
                            // Audit S14: every chip keeps the check slot, so selecting one never moves its neighbours.
                            Box(Modifier.size(RiffDesktop.rowInset)){if(on)RiffIcon(RiffIcons.Check,tint=RiffColors.ink,modifier=Modifier.size(RiffDesktop.rowInset))}
                            RiffText(label,style=RiffText.subtitle,color=if(on)RiffColors.ink else RiffColors.white)
                        }
                    }
                }
            }
        }
        }
    }
}

/** Section tabs (Library's Songs/Albums/…). Wraps the glass segmented control for now. */
@Composable internal fun RiffTabs(labels:List<String>,selected:Int,onSelect:(Int)->Unit,tag:String,modifier:Modifier=Modifier) {
    SegmentedFace(labels,selected,onSelect,tag,null,null,modifier)
}

/** Inline navigation ("See all", "Open in Downloads"): accent text, underlined on hover. */
@Composable internal fun RiffLink(text:String,onClick:()->Unit,modifier:Modifier=Modifier) {
    var hovered by remember{mutableStateOf(false)}
    val accent=LocalAccent.current
    Box(modifier.riffClickable(role=Role.Button,label=text,onClick=onClick).focusable()
        .onPointerEvent(PointerEventType.Enter){hovered=true}.onPointerEvent(PointerEventType.Exit){hovered=false}
        .drawWithContent{drawContent();if(hovered)drawLine(accent,Offset(0f,size.height),Offset(size.width,size.height),RiffDesktop.hairline.toPx())}) {
        RiffText(text,style=RiffText.subtitle,color=accent)
    }
}

@Composable private fun ChipControl(text:String,selected:Boolean,enabled:Boolean,role:Role,onClick:()->Unit,
    modifier:Modifier) {
    var hovered by remember{mutableStateOf(false)}
    Box(modifier.height(RiffDesktop.iconTarget).clip(RoundedCornerShape(RiffRadius.pill))
        .onPointerEvent(PointerEventType.Enter){hovered=true}.onPointerEvent(PointerEventType.Exit){hovered=false}
        .riffClickable(enabled=enabled,role=role,label=text,onClick=onClick).focusable()
        .then(if(enabled)Modifier else Modifier.alpha(RiffOpacity.quiet))
        .semantics{this.selected=selected;if(!enabled)disabled()}) {
        ChipFace(selected,hovered) {
            Row(Modifier.padding(horizontal=RiffDesktop.compactInset),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(RiffDesktop.microInset)) {
                Box(Modifier.size(RiffDesktop.rowInset)){if(selected)RiffIcon(RiffIcons.Check,tint=RiffColors.ink,modifier=Modifier.size(RiffDesktop.rowInset))}
                RiffText(text,style=RiffText.subtitle,color=if(selected)RiffColors.ink else RiffColors.white)
            }
        }
    }
}

// --- Faces: the drawn part of each control. R3.22-R3.26 replace only these. ---

/**
 * Owner, 20 November 2026 ("make them glass"): every kit button is a Kyant liquid-glass pill. Secondary is clear glass;
 * Primary is the same glass tinted with the accent, so its dark text still reads; Quiet stays text until the pointer is
 * on it, then shows the glass pill. Solid quality draws each as an opaque pill, as every glass role does.
 */
@Composable internal fun ButtonFace(emphasis:ButtonEmphasis,enabled:Boolean,hovered:Boolean,pressed:Boolean,content:@Composable ()->Unit) {
    val accent=LocalAccent.current
    val glass=when(emphasis){
        ButtonEmphasis.Primary->Modifier.riffGlass(RiffGlassRole.Pill,RiffGlassButton.shape,
            tint=accent.copy(alpha=RiffGlassButton.PRIMARY_TINT_ALPHA))
        ButtonEmphasis.Secondary->Modifier.riffGlass(RiffGlassRole.Pill,RiffGlassButton.shape)
        ButtonEmphasis.Quiet->if(hovered&&enabled)Modifier.riffGlass(RiffGlassRole.Pill,RiffGlassButton.shape) else Modifier
    }
    Box(Modifier.fillMaxHeight().clip(RiffGlassButton.shape).then(glass),contentAlignment=Alignment.Center){content()}
}



@Composable internal fun SwitchFace(checked:Boolean,onCheckedChange:((Boolean)->Unit)?=null)=RiffLiquidSwitch(checked,onCheckedChange=onCheckedChange)

@Composable internal fun SliderFace(fraction:Float,held:Boolean,modifier:Modifier=Modifier)=LiquidSliderFace(fraction,held,modifier=modifier)

@Composable internal fun SegmentedFace(labels:List<String>,selected:Int,onSelect:(Int)->Unit,tag:String,
    onLongPress:((Int)->Unit)?,tags:List<String>?,modifier:Modifier=Modifier) {
    RiffSegmented(labels,selected,onSelect,tag,onLongPress,tags,modifier)
}
