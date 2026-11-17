package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip

internal enum class SingSongStatus {Ready,CanPrepare,Loading,Unavailable,NoModel}
internal data class SingView(val key:String="",val title:String="",val enabled:Boolean=false,val status:SingSongStatus=SingSongStatus.Unavailable,val job:SingJob?=null,val bytes:Long=0,val open:Boolean=false,val clearing:Boolean=false,val message:String?=null)
internal sealed interface SingPanelAction {
 data class Enabled(val value:Boolean):SingPanelAction
 data object Prepare:SingPanelAction
 data object Stop:SingPanelAction
 data object Clear:SingPanelAction
 data object Close:SingPanelAction
}
/** Prepare-ahead management, shared by Now Playing and Settings (R4.21, G49/M51). */
@Composable internal fun SingPanel(view:SingView,send:(SingPanelAction)->Unit){
 var clearing by remember{mutableStateOf(false)}
 val running=view.job?.takeIf{it.running}
 val policy=LocalMotionPolicy.current
 val progress by animateFloatAsState((running?.progress ?: 0f).coerceIn(0f,1f),
     GlassMotion.timed(GlassMotion.selectionMs,policy),label="sing progress")
 Column(Modifier.width(SingPanelTokens.width).riffGlass(RiffGlassRole.Popup, RoundedCornerShape(RiffRadius.card))
     .padding(RiffSpace.screenEdge),verticalArrangement=Arrangement.spacedBy(RiffSpace.rowGap)){
  RiffText("Sing",style=RiffText.sectionHeading)
  if(view.title.isNotBlank())RiffText(view.title,maxLines=2)
  when{
   view.clearing->RiffText("Clearing instrumentals…",color=RiffColors.muted)
   running!=null&&running.key==view.key->{
    RiffText("Separating the vocals… ${(progress*100).toInt()}%",color=RiffColors.white,maxLines=2)
    Box(Modifier.fillMaxWidth().height(SingPanelTokens.barHeight).clip(RoundedCornerShape(SingPanelTokens.barCorner))
        .background(RiffColors.white.copy(alpha=RiffOpacity.selectionWash))) {
     Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(RiffColors.pink))
    }
    RiffButton("Stop",{send(SingPanelAction.Stop)})
    RiffText("Closing this panel doesn't stop preparation.",color=RiffColors.muted,maxLines=3)
   }
   running!=null->RiffText("Another song is being prepared",color=RiffColors.muted)
   view.status==SingSongStatus.Ready->{
    RiffText("This song is ready to sing along to.",color=RiffColors.white,maxLines=3)
    RiffSwitchRow("Vocals off",view.enabled,{send(SingPanelAction.Enabled(it))})
    RiffText("Singing along doesn't play on Cast.",color=RiffColors.muted,maxLines=3)
   }
   view.status==SingSongStatus.CanPrepare->{
    view.job?.takeIf{!it.running&&it.key==view.key}?.failure?.let{RiffText(it,color=RiffColors.muted,maxLines=4)}
    RiffText("Prepare this complete song once. It takes a few minutes and keeps the instrumental on this PC.",
        color=RiffColors.muted,maxLines=4)
    RiffButton("Prepare this song",{send(SingPanelAction.Prepare)},emphasis=ButtonEmphasis.Primary)
   }
   view.status==SingSongStatus.Loading->RiffText("This song is still loading. Sing can prepare it once the whole song is cached.",color=RiffColors.muted,maxLines=4)
   view.status==SingSongStatus.NoModel->RiffText("Vocal removal is unavailable in this build",color=RiffColors.muted)
   else->RiffText("Choose a complete local or downloaded song. Sing does not support live audio or episodes.",color=RiffColors.muted,maxLines=4)
  }
  view.message?.let{RiffText(it,color=RiffColors.muted,maxLines=4)}
  if(view.bytes>0&&!view.clearing){
   if(clearing){
    RiffText("Clear the kept instrumentals? Songs can be prepared again.",color=RiffColors.muted,maxLines=3)
    RiffButton("Clear instrumentals",{clearing=false;send(SingPanelAction.Clear)},emphasis=ButtonEmphasis.Primary)
    RiffButton("Keep instrumentals",{clearing=false},emphasis=ButtonEmphasis.Quiet)
   }else RiffButton("Clear Sing instrumentals",{clearing=true})
  }
  RiffButton("Done",{send(SingPanelAction.Close)},emphasis=ButtonEmphasis.Primary)
 }
}

@Composable internal fun SingOverlay(view:SingView,send:(SingPanelAction)->Unit){
 if(view.open)androidx.compose.ui.window.Popup(alignment=androidx.compose.ui.Alignment.BottomCenter,
     onDismissRequest={send(SingPanelAction.Close)},
     properties=androidx.compose.ui.window.PopupProperties(focusable=true)){
     Box(Modifier.padding(bottom=RiffDesktop.dockHeight+RiffDesktop.panelRadius)){SingPanel(view,send)}
 }
}
