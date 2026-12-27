package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kotlinx.serialization.json.*
import kotlinx.coroutines.*
import java.awt.FileDialog
import java.io.File

/**
 * The few audio facts a listener can read at a glance, from the worker's diagnostics. Overnight wireframe, 22 November
 * 2026: the page used to open on a sentence asking for Refresh, then show every raw key as its own card.
 */
internal fun audioFacts(values:JsonObject):List<Pair<String,String>> {
    fun text(key:String)=(values[key] as? JsonPrimitive)?.takeIf{it !is JsonNull}?.contentOrNull
    fun number(key:String)=(values[key] as? JsonPrimitive)?.doubleOrNull
    if(values.isEmpty())return emptyList()
    return buildList {
        add("Output" to if(text("outputDeviceId")==null)"Windows default" else "Chosen device")
        text("primarySourceKind")?.let{add("Playing from" to it.replaceFirstChar{c->c.uppercase()})}
        text("lastRequestedQuality")?.let{add("Stream quality" to it.lowercase().replaceFirstChar{c->c.uppercase()})}
        number("underrunFrames")?.let{add("Underruns" to if(it==0.0)"None" else "${it.toLong()} frames")}
        number("playbackRate")?.takeIf{it!=1.0}?.let{add("Speed" to "${"%.2f".format(it)}×")}
        text("lastPlaybackFailure")?.let{add("Last failure" to it.replaceFirstChar{c->c.uppercase()})}
        val blend=text("blendKind")
        if(blend!=null)add("Last blend" to listOfNotNull(blend.replaceFirstChar{c->c.uppercase()},
            number("blendLengthMs")?.let{"${Math.round(it/1000)} s"},text("blendReason")).joinToString(" · "))
        text("equalizerEnabled")?.let{add("Equalizer" to if(it=="true")(text("equalizerMode")?.replaceFirstChar{c->c.uppercase()}?:"On") else "Off")}
        text("normalizationEnabled")?.let{add("Normalization" to if(it=="true")"On" else "Off")}
    }
}

@Composable internal fun DiagnosticsStage(values:JsonObject,status:String?,dispatch:HostCommandSink,modifier:Modifier=Modifier,wifiSync:com.musicglass.desktop.sync.WifiSyncUiState=com.musicglass.desktop.sync.WifiSyncUiState(),playTold:String?=null) {
    var showAll by remember{mutableStateOf(false)}
    var showNotes by remember{mutableStateOf(false)}
    var exportStatus by remember{mutableStateOf<String?>(null)}
    val scope=rememberCoroutineScope()
    // 28 December 2026: opened from Settings the page said "Reading" for good, because nothing had asked.
    val hidden=LocalPageHidden.current
    LaunchedEffect(hidden){if(!hidden)dispatch(DesktopCommand.RefreshDiagnostics)}
    val facts=remember(values){audioFacts(values)}
    val syncFacts=remember(wifiSync){com.musicglass.desktop.sync.wifiSyncDiagnosticsFacts(wifiSync)}
    RiffLazyColumn(modifier.fillMaxSize().padding(RiffSpace.screenEdge),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
        item{Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
            RiffText("Diagnostics",style=RiffPage.title)
            RiffIconButton(RiffIcons.Refresh,"Refresh audio diagnostics"){dispatch(DesktopCommand.RefreshDiagnostics)}
        }}
        item{RiffSectionCard("Audio now",Modifier.testTag("audio_facts"),tint=RiffSettingsHome.about) {
            if(facts.isEmpty())RiffText(status?:"Reading audio diagnostics…",color=RiffColors.muted,maxLines=3)
            else {
                status?.let{RiffText(it,color=RiffColors.muted,maxLines=3)}
                facts.forEach{(name,value)->FactRow(name,value)}
                RiffLink(if(showAll)"Hide every value" else "Every value",{showAll=!showAll})
            }
        }}
        item{RiffSectionCard("Wi-Fi sync",Modifier.testTag("wifi_sync_facts"),tint=RiffSettingsHome.about) {
            syncFacts.forEach{(name,value)->FactRow(name,value)}
        }}
        playTold?.let{told->item{RiffSectionCard("YouTube Music history",tint=RiffSettingsHome.about){FactRow("Last play",told)}}}
        if(showAll)item{RiffSectionCard(tint=RiffSettingsHome.about) {
            values.forEach{(key,value)->FactRow(key,redactDiagnostics(value).let{(it as? JsonPrimitive)?.contentOrNull?:it.toString()})}
        }}
        item{RiffBentoPair({m->RiffSectionCard("Export report",m,tint=RiffSettingsHome.about) {
            RiffText("Names and IDs removed",color=RiffColors.muted)
            RiffButton("Export",{java.awt.EventQueue.invokeLater {
                val picker=FileDialog(null as java.awt.Frame?,"Export diagnostics",FileDialog.SAVE)
                try{picker.file="riff-diagnostics.json";picker.isVisible=true;picker.file?.let{name->val target=File(picker.directory,name);scope.launch{try{withContext(Dispatchers.IO){target.writeText(diagnosticsReport(values,DesktopCrashStore.default().crashes()).toString(),Charsets.UTF_8)};exportStatus="Diagnostics exported"}catch(error:Exception){exportStatus="Export failed (${error.javaClass.simpleName})"}}}}finally{picker.dispose()}
            }},icon=RiffIcons.Download)
            exportStatus?.let{RiffText(it,color=RiffColors.muted)}
        }},{m->SettingsLinkCard("What’s new",remember{desktopReleaseNotes().firstOrNull()?.version}?.let{"In $it"}?:"Release notes",m){showNotes=!showNotes}})}
        if(showNotes)item{WhatsNew()}
    }
}

@Composable private fun FactRow(name:String,value:String) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        RiffText(name,color=RiffColors.muted,modifier=Modifier.width(RiffRevamp.factKeyWidth),maxLines=1)
        RiffText(value,modifier=Modifier.weight(1f),maxLines=3)
    }
}
