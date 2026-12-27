package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip

internal enum class SingSongStatus {Ready,CanPrepare,Loading,Unavailable,NoModel}
internal data class SingView(val key:String="",val title:String="",val enabled:Boolean=false,val status:SingSongStatus=SingSongStatus.Unavailable,val job:SingJob?=null,val bytes:Long=0,val open:Boolean=false,val clearing:Boolean=false,val message:String?=null,
 /** 0.51.0: the model as it comes, and how much of the disk the kept one takes. */
 val fetch:SingFetch?=null,val modelBytes:Long=0)
internal sealed interface SingPanelAction {
 data class Enabled(val value:Boolean):SingPanelAction
 data object Prepare:SingPanelAction
 data object Stop:SingPanelAction
 data object Clear:SingPanelAction
 data object Fetch:SingPanelAction
 data object StopFetch:SingPanelAction
 data object DeleteModel:SingPanelAction
 data object Close:SingPanelAction
}
/** Prepare-ahead management, shared by Now Playing and Settings (R4.21, G49/M51). */
@Composable internal fun SingPanel(view:SingView,send:(SingPanelAction)->Unit) = SingPanel(view,framed=true,send=send)

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun SingPanel(view:SingView,framed:Boolean,send:(SingPanelAction)->Unit){
 var clearing by remember{mutableStateOf(false)}
 val running=view.job?.takeIf{it.running}
 val policy=LocalMotionPolicy.current
 val progress by animateFloatAsState((running?.progress ?: 0f).coerceIn(0f,1f),
     GlassMotion.timed(GlassMotion.selectionMs,policy),label="sing progress")
 val containerModifier = if (framed) {
     Modifier.width(RiffToolDialog.singWidth).riffGlass(RiffGlassRole.Popup, RoundedCornerShape(RiffRadius.card))
         .padding(RiffSpace.screenEdge)
 } else {
     Modifier.fillMaxWidth().padding(horizontal = RiffSpace.screenEdge, vertical = RiffSpace.item)
 }
 Column(containerModifier,verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
  RiffText("Sing",style=RiffText.sectionHeading)
  if(view.title.isNotBlank())RiffText(view.title,style=RiffText.body,color=RiffColors.muted,maxLines=2)
  when{
   view.clearing->RiffText("Clearing instrumentals…",color=RiffColors.muted)
   running!=null&&running.key==view.key->{
    RiffText("Separating the vocals… ${(progress*100).toInt()}%",color=RiffColors.white,maxLines=2)
    Box(Modifier.fillMaxWidth().height(SingPanelTokens.barHeight).clip(RoundedCornerShape(SingPanelTokens.barCorner))
        .background(RiffColors.white.copy(alpha=RiffOpacity.selectionWash))) {
     Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(LocalAccent.current))
    }
    RiffButton("Stop",{send(SingPanelAction.Stop)})
   }
   running!=null->RiffText("Another song is being prepared",color=RiffColors.muted)
   view.status==SingSongStatus.Ready->{
    RiffText("Ready to sing along",color=RiffColors.white,maxLines=2)
    RiffSwitchRow("Vocals off",view.enabled,{send(SingPanelAction.Enabled(it))})
   }
   view.status==SingSongStatus.CanPrepare->{
    view.job?.takeIf{!it.running&&it.key==view.key}?.failure?.let{RiffText(it,color=RiffColors.muted,maxLines=4)}
    RiffButton("Prepare this song",{send(SingPanelAction.Prepare)},emphasis=ButtonEmphasis.Primary)
   }
   view.status==SingSongStatus.Loading->RiffText("Song is still loading.",color=RiffColors.muted,maxLines=2)
   view.status==SingSongStatus.NoModel->{
    val fetch=view.fetch
    if(fetch?.running==true){
     RiffText("Getting Sing ready… ${(fetch.part*100).toInt()}%",color=RiffColors.white,maxLines=2)
     Box(Modifier.fillMaxWidth().height(SingPanelTokens.barHeight).clip(RoundedCornerShape(SingPanelTokens.barCorner))
         .background(RiffColors.white.copy(alpha=RiffOpacity.selectionWash))) {
      Box(Modifier.fillMaxWidth(fetch.part.coerceIn(0f,1f)).fillMaxHeight().background(LocalAccent.current))
     }
     RiffButton("Stop",{send(SingPanelAction.StopFetch)})
    }else{
     RiffText("Sing turns the vocals down on this PC. It needs a file of 79 MB, fetched once from GitHub.",color=RiffColors.muted,maxLines=4)
     fetch?.failure?.let{RiffText(it,color=RiffColors.muted,maxLines=4)}
     RiffButton(if(fetch?.failure==null)"Download 79 MB" else "Try again",{send(SingPanelAction.Fetch)},emphasis=ButtonEmphasis.Primary)
    }
   }
   else->RiffText("Choose a complete local or downloaded song.",color=RiffColors.muted,maxLines=2)
  }
  view.message?.let{RiffText(it,color=RiffColors.muted,maxLines=4)}
  if(view.bytes>0&&!view.clearing){
   if(clearing){
    RiffText("Clear kept instrumentals?",color=RiffColors.muted,maxLines=2)
    FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)){
     RiffButton("Clear instrumentals",{clearing=false;send(SingPanelAction.Clear)},emphasis=ButtonEmphasis.Primary)
     RiffButton("Keep instrumentals",{clearing=false},emphasis=ButtonEmphasis.Quiet)
    }
   }else RiffButton("Clear Sing instrumentals",{clearing=true})
  }
  if(view.modelBytes>0&&running==null&&!view.clearing)RiffButton("Delete Sing's file (${view.modelBytes/1_000_000} MB)",{send(SingPanelAction.DeleteModel)},emphasis=ButtonEmphasis.Quiet)
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){
   RiffButton("Done",{send(SingPanelAction.Close)},emphasis=ButtonEmphasis.Secondary)
  }
 }
}

@Composable internal fun SingOverlay(view:SingView,send:(SingPanelAction)->Unit){
 RiffGlassPopup(
     expanded=view.open,
     onDismissRequest={send(SingPanelAction.Close)},
     anchor=null,
     veil=true,
     width=RiffToolDialog.singWidth,
     paneTitle="Sing",
 ){
     SingPanel(view,framed=false,send=send)
 }
}
