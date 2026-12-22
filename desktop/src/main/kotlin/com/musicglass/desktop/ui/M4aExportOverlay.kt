package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

@Composable internal fun M4aExportOverlay(view:M4aView,dispatch:HostCommandSink){
    val owner=LocalDesktopWindow.current
    LaunchedEffect(view.operation,view.phase){if(view.phase==M4aPhase.Choosing){
        java.awt.EventQueue.invokeLater{
            val file=runCatching{chooseDesktopM4aFile(owner,view.fileName)}.getOrNull()
            dispatch(DesktopCommand.M4aExport(M4aAction.Destination(view.operation,file)))
        }
    }}
    if(view.phase==M4aPhase.Idle||view.phase==M4aPhase.Choosing)return
    Popup(alignment=Alignment.Center,onDismissRequest={dispatch(DesktopCommand.M4aExport(M4aAction.Cancel(view.operation)))},properties=PopupProperties(focusable=true)){
        androidx.compose.foundation.layout.Box(Modifier.comesAndGoes(sheet=true)){M4aExportPanel(view,dispatch)}
    }
}
@Composable internal fun M4aExportPanel(view:M4aView,dispatch:HostCommandSink){
    fun act(action:M4aAction){dispatch(DesktopCommand.M4aExport(action))}
    var accepted by remember(view.operation){mutableStateOf(view.mode!=M4aMode.ConvertAac)}
    RiffLazyColumn(Modifier.widthIn(max=RiffDesktop.dialogWidth).fillMaxWidth().heightIn(max=RiffDesktop.dialogMaximumHeight).riffGlass(RiffGlassRole.Popup,RoundedCornerShape(RiffDesktop.panelRadius),readPage=true).padding(RiffSpace.screenEdge).testTag("m4a_export"),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)){
        item{RiffText("Export as M4A",style=RiffText.sectionHeading,color=RiffColors.white);if(view.title.isNotBlank())RiffText(view.title,maxLines=2)}
        when(view.phase){
            M4aPhase.Inspecting->item{RiffText("Checking downloaded audio…",color=RiffColors.muted)}
            M4aPhase.Asking->{
                item{RiffText(when(view.mode){M4aMode.CopyAac->"AAC audio is copied sample for sample, without re-encoding. The download stays unchanged.";M4aMode.ConvertAac->"This download uses Opus or Vorbis. Exporting converts it to AAC-LC at 256 kbps. This extra conversion loses some quality. The download stays unchanged.";M4aMode.Unsupported->"This downloaded codec cannot be exported as M4A."},color=RiffColors.muted,maxLines=8)}
                if(view.hasLyrics)item{RiffSwitchRow("Include plain lyrics",view.lyrics,{act(M4aAction.Lyrics(view.operation))})}
                if(view.mode==M4aMode.ConvertAac)item{RiffSwitchRow("I understand the conversion loses some quality",accepted,{accepted=it})}
                if(view.mode!=M4aMode.Unsupported)item{RiffButton(if(view.mode==M4aMode.ConvertAac)"Convert and choose destination…"else"Choose destination…",{act(M4aAction.Choose(view.operation))},enabled=accepted)}
            }
            M4aPhase.Replace->{
                item{RiffText("Replace ${view.destination?.file?.name}? The existing file is kept until the new export is complete.",maxLines=4)}
                item{RiffButton("Replace file",{act(M4aAction.Replace(view.operation))})}
            }
            M4aPhase.Working->item{RiffText(if(view.mode==M4aMode.ConvertAac)"Converting to AAC… ${(view.progress*100).toInt()}%"else"Copying AAC… ${(view.progress*100).toInt()}%",color=RiffColors.muted)}
            else->Unit
        }
        view.message?.let{item{RiffText(it,color=RiffColors.muted,maxLines=5)}}
        item{RiffButton(if(view.phase==M4aPhase.Result)"Close"else"Cancel",{act(M4aAction.Cancel(view.operation))})}
    }
}
