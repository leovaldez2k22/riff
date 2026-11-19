package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kotlinx.serialization.json.*
import kotlinx.coroutines.*
import java.awt.FileDialog
import java.io.File

@Composable internal fun DiagnosticsStage(values:JsonObject,status:String?,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    var showChanges by remember{mutableStateOf(false)}
    var exportStatus by remember{mutableStateOf<String?>(null)}
    val scope=rememberCoroutineScope()
    RiffLazyColumn(modifier.fillMaxSize().padding(RiffSpace.screenEdge),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
        item{RiffText("Diagnostics",style=RiffPage.title);RiffButton("Refresh audio diagnostics",{dispatch(DesktopCommand.RefreshDiagnostics)})}
        status?.let{item{RiffText(it,color=RiffColors.muted,maxLines=3)}}
        if(values.isEmpty())item{RiffText("Refresh to read the audio worker’s current device, codec, underruns and blend reason.",color=RiffColors.muted,maxLines=3)}
        values.forEach{(key,value)->item(key){RiffSectionCard(key,tint=RiffSettingsHome.about){RiffText(redactDiagnostics(value).toString(),color=RiffColors.muted,maxLines=6)}}}
        item{RiffButton("Export redacted diagnostics",{java.awt.EventQueue.invokeLater {
            val picker=FileDialog(null as java.awt.Frame?,"Export diagnostics",FileDialog.SAVE)
            try{picker.file="riff-diagnostics.json";picker.isVisible=true;picker.file?.let{name->val target=File(picker.directory,name);val redacted=redactDiagnostics(values).toString();scope.launch{try{withContext(Dispatchers.IO){target.writeText(redacted,Charsets.UTF_8)};exportStatus="Diagnostics exported"}catch(error:Exception){exportStatus="Export failed (${error.javaClass.simpleName})"}}}}finally{picker.dispose()}
        }})}
        exportStatus?.let{item{RiffText(it,color=RiffColors.muted)}}
        item{RiffButton(if(showChanges)"Hide What’s New"else"What’s New",{showChanges=!showChanges})}
        if(showChanges)item{WhatsNew()}
    }
}
