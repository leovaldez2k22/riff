@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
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
            .riffClickable(enabled=enabled,role=Role.Button,label=text,onClick=onClick)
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

/** Section tabs (Library's Songs/Albums/…). Wraps the glass segmented control for now. */
@Composable internal fun RiffTabs(labels:List<String>,selected:Int,onSelect:(Int)->Unit,tag:String,modifier:Modifier=Modifier) {
    SegmentedFace(labels,selected,onSelect,tag,null,null,modifier)
}

/** Inline navigation ("See all", "Open in Downloads"): accent text, underlined on hover. */
@Composable internal fun RiffLink(text:String,onClick:()->Unit,modifier:Modifier=Modifier) {
    var hovered by remember{mutableStateOf(false)}
    val accent=LocalAccent.current
    Box(modifier.riffClickable(role=Role.Button,label=text,onClick=onClick)
        .onPointerEvent(PointerEventType.Enter){hovered=true}.onPointerEvent(PointerEventType.Exit){hovered=false},contentAlignment=Alignment.Center) {
        RiffText(text,style=if(hovered)RiffText.subtitle.copy(textDecoration=androidx.compose.ui.text.style.TextDecoration.Underline)else RiffText.subtitle,color=accent)
    }
}

@Composable private fun ChipControl(text:String,selected:Boolean,enabled:Boolean,role:Role,onClick:()->Unit,
    modifier:Modifier) {
    var hovered by remember{mutableStateOf(false)}
    Box(modifier.height(RiffDesktop.iconTarget).clip(RoundedCornerShape(RiffRadius.pill))
        .onPointerEvent(PointerEventType.Enter){hovered=true}.onPointerEvent(PointerEventType.Exit){hovered=false}
        .riffClickable(enabled=enabled,role=role,label=text,onClick=onClick)
        .then(if(enabled)Modifier else Modifier.alpha(RiffOpacity.quiet))
        .semantics{this.selected=selected;if(!enabled)disabled()}) {
        ChipFace(selected,hovered) {
            Row(Modifier.animateContentSize(GlassMotion.timed(GlassMotion.selectionMs,LocalMotionPolicy.current)).padding(horizontal=RiffDesktop.compactInset),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(RiffDesktop.microInset)) {
                // Room for the tick only while it shows: kept empty, it pushed every name off the middle.
                if(selected)RiffIcon(RiffIcons.Check,tint=RiffColors.ink,modifier=Modifier.size(RiffDesktop.rowInset))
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
