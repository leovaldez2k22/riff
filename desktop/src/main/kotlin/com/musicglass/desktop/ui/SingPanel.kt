package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

internal enum class SingSongStatus {Ready,CanPrepare,Loading,Unavailable,NoModel}
internal data class SingView(val key:String="",val title:String="",val enabled:Boolean=false,val status:SingSongStatus=SingSongStatus.Unavailable,val job:SingJob?=null,val bytes:Long=0,val open:Boolean=false,val clearing:Boolean=false,val message:String?=null)
internal sealed interface SingPanelAction {
 data class Enabled(val value:Boolean):SingPanelAction
 data object Prepare:SingPanelAction
 data object Stop:SingPanelAction
 data object Clear:SingPanelAction
 data object Close:SingPanelAction
}
/** Prepare-ahead management, shared by Now Playing and Settings. */
@Composable internal fun SingPanel(view:SingView,send:(SingPanelAction)->Unit){
 var clearing by remember{mutableStateOf(false)}
 Column(Modifier.width(RiffDesktop.inspectorOverlayWidth).riffGlass(RiffGlassRole.Popup, androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)).padding(RiffSpace.screenEdge),verticalArrangement=Arrangement.spacedBy(RiffSpace.rowGap)){
  RiffText("Sing",style=RiffText.sectionHeading)
  if(view.title.isNotBlank())RiffText(view.title,maxLines=2)
  RiffText("Remove vocals using an instrumental kept on this computer. You can switch back to the original song at the same position.",color=RiffColors.muted,maxLines=5)
  RiffSwitchRow("Remove vocals",view.enabled,{send(SingPanelAction.Enabled(it))})
  val running=view.job?.takeIf{it.running}
  when{
   view.clearing->RiffText("Clearing instrumentals…",color=RiffColors.muted)
   running!=null&&running.key==view.key->{RiffText(running.progress?.let{"Preparing instrumental: ${(it*100).toInt()}%"}?:"Preparing instrumental",color=RiffColors.muted);RiffButton("Stop preparation",{send(SingPanelAction.Stop)})}
   running!=null->RiffText("Another song is being prepared",color=RiffColors.muted)
   view.status==SingSongStatus.Ready->RiffText("Instrumental ready",color=RiffColors.muted)
   view.status==SingSongStatus.CanPrepare->{
    view.job?.takeIf{!it.running&&it.key==view.key}?.failure?.let{RiffText(it,color=RiffColors.muted,maxLines=4)}
    RiffText("Prepare this complete song once. The original stays available during preparation.",color=RiffColors.muted,maxLines=4)
    RiffButton("Prepare instrumental",{send(SingPanelAction.Prepare)})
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
 if(view.open)androidx.compose.ui.window.Popup(alignment=androidx.compose.ui.Alignment.Center,onDismissRequest={send(SingPanelAction.Close)},properties=androidx.compose.ui.window.PopupProperties(focusable=true)){SingPanel(view,send)}
}
