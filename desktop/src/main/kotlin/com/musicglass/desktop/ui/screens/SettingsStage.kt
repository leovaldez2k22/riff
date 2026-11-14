package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

internal enum class SettingsSection(val label:String) { Appearance("Appearance"),Sound("Sound"),Playback("Playback"),Privacy("Privacy"),Library("Library"),Desktop("Desktop"),Shortcuts("Shortcuts"),About("About"),Scrobbling("Scrobbling"),DataTransfer("Data transfer") }

@Composable internal fun SettingsStage(state:DesktopSettings,dispatch:HostCommandSink,modifier:Modifier=Modifier,outputDevices:OutputDeviceState=OutputDeviceState(),transfer:DataTransferState=DataTransferState(),neverPlay:List<com.musicglass.data.NeverPlayEntry> = emptyList(),neverPlayToken:AccountToken?=null,scrobbling:ScrobblingState=ScrobblingState()) {
    val host=LocalDesktopHost.current
    val token=host?.accounts?.token?.collectAsState()?.value?:neverPlayToken
    val glassQuality=state.glassQuality;val reducedMotion=state.reducedMotion;val volumeBoost=state.volumeBoost;val crossfadeEnabled=state.crossfadeEnabled
    val onSetGlassQuality:(GlassQuality)->Unit={dispatch(DesktopCommand.SetGlassQuality(it))}
    val onSetReducedMotion:(Boolean)->Unit={dispatch(DesktopCommand.SetReducedMotion(it))}
    val onSetVolumeBoost:(Boolean)->Unit={dispatch(DesktopCommand.SetVolumeBoost(it))}
    var section by remember{mutableStateOf(SettingsSection.Appearance)}
    BoxWithConstraints(modifier.fillMaxSize().padding(RiffSpace.screenEdge)) {
        val wide=maxWidth>=RiffDesktop.tableAlbumThreshold
        @Composable fun Sections() {
            SettingsSection.entries.forEach{value->DataAction(value.label,selected=section==value){section=value}}
        }
        @Composable fun Detail(modifier:Modifier) {
            if(section==SettingsSection.Scrobbling){ScrobblingPanel(scrobbling,dispatch,modifier);return}
            if(section==SettingsSection.DataTransfer){DataTransferStage(transfer,dispatch,modifier);return}
            RiffLazyColumn(modifier,verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                item{RiffText(section.label,style=RiffText.largeTitle)}
                when(section) {
                    SettingsSection.DataTransfer,SettingsSection.Scrobbling->Unit
                    SettingsSection.Appearance->{
                        item{SettingsCard("Glass quality") {GlassQuality.entries.forEach{quality->DataAction(quality.name,selected=quality==glassQuality){onSetGlassQuality(quality)}}}}
                        item{SettingsCard("Lyrics") {SettingsToggle("Blur other lyric lines",state.lyricsBlur){dispatch(DesktopCommand.SetLyricsBlur(it))}}}
                        item{SettingsCard("Visualizer") {SettingsToggle("Show visualizer",state.visualizerShown){dispatch(DesktopCommand.SetVisualizerShown(it))}}}
                        item{SettingsCard("Motion") {SettingsToggle("Reduced motion",reducedMotion){onSetReducedMotion(it)}}}
                        item{SettingsCard("Home") {SettingsToggle("Mood filters",state.moodFiltersEnabled){dispatch(DesktopCommand.SetMoodFilters(it))}}}
                    }
                    SettingsSection.Sound->{
                        item{RouteOptions(state.resumeOutput,state.pauseOnMute,dispatch)}
                        item{OutputDeviceControls(state.outputDeviceId,outputDevices,dispatch)}
                        item{SettingsCard("Equalizer") {CanonicalEqualizerPanel()}}
                        item{SettingsCard("Volume") {
                            SettingsToggle("Volume boost",volumeBoost,onSetVolumeBoost)
                            if(volumeBoost){
                                RiffText("Boost level · ${state.boostPercent}%",color=RiffColors.muted)
                                CanonicalEqAxis(state.boostPercent.toFloat(),100f,300f,false,"Volume boost percent",{kotlin.math.round(it)},keyboardStep=10f){dispatch(DesktopCommand.SetBoostPercent(it.toInt()))}
                            }
                            SettingsToggle("Normalize provider volume",state.normalizationEnabled){dispatch(DesktopCommand.SetNormalization(it))}
                            RiffText("Normalization attenuates known provider loudness. Unknown and local recordings keep their level.",color=RiffColors.muted,maxLines=3)
                        }}
                    }
                    SettingsSection.Playback->{
                        item{SettingsCard("Transitions") {TransitionTile(crossfadeEnabled,state.blendMode,state.blendLengthMs){enabled,mode,length->dispatch(DesktopCommand.SetBlend(mode,length,enabled))}}}
                        item{SettingsCard("Streaming") {
                            fun change(unmetered:StreamQuality=state.unmeteredQuality,metered:StreamQuality=state.meteredQuality,saver:Boolean=state.dataSaver,cache:Long=state.cacheSizeBytes){
                                dispatch(DesktopCommand.SetStreamingPolicy(DesktopStreamingPolicy(unmetered,metered,saver,cache)))
                            }
                            DataAction("Unmetered networks: ${state.unmeteredQuality.name}"){change(unmetered=StreamQuality.entries[(state.unmeteredQuality.ordinal+1)%StreamQuality.entries.size])}
                            DataAction("Metered networks: ${state.meteredQuality.name}"){change(metered=StreamQuality.entries[(state.meteredQuality.ordinal+1)%StreamQuality.entries.size])}
                            SettingsToggle("Data saver",state.dataSaver){change(saver=it)}
                            DataAction("Stream cache: ${state.cacheSizeBytes/(1024*1024)} MB"){
                                val sizes=listOf(64L,128L,256L,512L,1024L,2048L).map{it*1024*1024}
                                change(cache=sizes.firstOrNull{it>state.cacheSizeBytes}?:sizes.first())
                            }
                            RiffText("Data saver uses Low. Downloads keep High. Unknown network cost uses the metered choice. Quality changes apply when a song opens; playing cache files stay pinned.",color=RiffColors.muted,maxLines=5)
                        }}
                        item{SilenceOptions(state.skipAllSilence,state.skipEndSilence,dispatch)}
                        item{SettingsCard("Playback speed") {PlaybackSpeedControls()}}
                        item{SettingsCard("Sleep timer") {SleepTimerTools()}}
                    }
                    SettingsSection.Library->{
                        item{SettingsCard("Sing") {DataAction("Clear Sing instrumentals"){dispatch(DesktopCommand.OpenSing)}}}
                        item{RiffText("Not interested",style=RiffText.sectionHeading);RiffText("Songs and artists that never play automatically for this account. A song you choose directly can play once. Kept only on this device.",color=RiffColors.muted,maxLines=4)}
                        if(neverPlay.isEmpty())item{RiffText("No songs or artists blocked")}
                        items(neverPlay.asReversed(),key={"never:${it.artist}:${it.key}"}){entry->
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)){
                                Column(Modifier.weight(1f)){RiffText(entry.name.ifBlank{entry.key});RiffText(if(entry.artist)"Artist"else"Song",color=RiffColors.muted)}
                                if(token!=null)DataAction("Undo"){dispatch(DesktopCommand.SetNeverPlay(entry,false,token))}
                            }
                        }
                    }
                    SettingsSection.Privacy->{
                        item{DataAction("Scrobbling"){section=SettingsSection.Scrobbling}}
                        item{SettingsCard("Listening history") {HistoryPrivacyTools()}}
                        item{SettingsCard("Search") {SettingsToggle("Provider suggestions",state.searchSuggestionsEnabled){dispatch(DesktopCommand.SetSearchSuggestions(it))}}}
                        item{RiffText("Mood photographs send mood words to Openverse and Wikimedia Commons. Image attribution appears on the mood header. Lyrics lookup sends the playing track’s title, artist, album and duration to the approved lyrics services.",color=RiffColors.muted,maxLines=8)}
                    }
                    SettingsSection.Desktop->{
                        item{SettingsCard("Window") {
                            SettingsToggle("Close to tray",state.closeToTray){dispatch(DesktopCommand.SetCloseToTray(it))}
                            SettingsToggle("Always on top",state.alwaysOnTop){dispatch(DesktopCommand.SetAlwaysOnTop(it))}
                            SettingsToggle("Global shortcuts",state.globalShortcutsEnabled){dispatch(DesktopCommand.SetGlobalShortcuts(it))}
                        }}
                    }
                    SettingsSection.Shortcuts->items(ShortcutRegistry.all){shortcut->SettingsCard(shortcut.label){RiffText(ShortcutRegistry.describe(shortcut),color=RiffColors.muted)}}
                    SettingsSection.About->{
                        item{SettingsCard(DesktopBuildIdentity.displayName){RiffText(DesktopBuildIdentity.platformName,color=RiffColors.muted)
                            DataAction("Diagnostics"){dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Diagnostics))}
                        }}
                        item{WhatsNew()}
                    }
                }
            }
        }
        if(wide)Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
            Column(Modifier.width(RiffDesktop.providerTileWidth),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){RiffText("Settings",style=RiffText.sectionHeading);Sections()}
            Detail(Modifier.weight(1f).fillMaxHeight())
        }else Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
            RiffLazyRow(Modifier.fillMaxWidth().height(RiffDesktop.desktopRowHeight),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
                items(SettingsSection.entries){value->DataAction(value.label,selected=section==value){section=value}}
            }
            Detail(Modifier.weight(1f))
        }
    }
}
@Composable private fun SettingsCard(title:String,content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().riffGlassPanel().padding(RiffSpace.block),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)) {RiffText(title,style=RiffText.rowTitle);content()}
}
@Composable private fun SettingsToggle(label:String,checked:Boolean,onChange:(Boolean)->Unit) {
    DataAction("$label: ${if(checked)"On"else"Off"}"){onChange(!checked)}
}


@Composable internal fun OutputDeviceControls(selected:String?,devices:OutputDeviceState,dispatch:HostCommandSink) {
    SettingsCard("Audio output") {
        DataAction("Follow Windows default",selected=selected==null){dispatch(DesktopCommand.SetOutputDevice(null))}
        devices.endpoints.forEach{endpoint->
            DataAction(endpoint.name+if(endpoint.isDefault)" · Windows default"else "",selected=selected==endpoint.id){dispatch(DesktopCommand.SetOutputDevice(endpoint.id))}
        }
        if(selected!=null&&devices.endpoints.none{it.id==selected})RiffText(
            if(devices.enumerated)"Selected device is unavailable. Riff will wait for it when you play."else "An audio output is saved. Refresh to see available devices.",color=RiffColors.muted,maxLines=3)
        DataAction(if(devices.loading)"Refreshing outputs…"else "Refresh audio outputs"){dispatch(DesktopCommand.RefreshOutputDevices)}
        devices.error?.let{RiffText(it,color=RiffColors.muted,maxLines=3)}
        RiffText("Uses Windows shared mode. Changing output briefly pauses playback and restores the last heard position.",color=RiffColors.muted,maxLines=4)
    }
}

@Composable internal fun RouteOptions(resume:Boolean,mute:Boolean,dispatch:HostCommandSink){
    SettingsCard("Output behavior"){
        SettingsToggle("Resume when the output comes back",resume){dispatch(DesktopCommand.SetRouteOptions(it,mute))}
        RiffText("Only the same device, within ten minutes, after Riff paused it. Manual playback changes cancel the wait.",color=RiffColors.muted,maxLines=4)
        SettingsToggle("Pause on mute",mute){dispatch(DesktopCommand.SetRouteOptions(resume,it))}
        RiffText("Windows output mute or zero volume pauses. Unmuting resumes what the mute paused, with no time limit, unless you changed playback.",color=RiffColors.muted,maxLines=4)
    }
}

/** Shared actual controls for playback settings and headless gallery verification. */
@Composable internal fun SilenceOptions(skipAll:Boolean,skipEnd:Boolean,dispatch:HostCommandSink){
    Column(verticalArrangement=Arrangement.spacedBy(RiffSpace.block)){
        SettingsCard("All silence"){
            SettingsToggle("Skip all silence",skipAll){dispatch(DesktopCommand.SetSkipAllSilence(it))}
            RiffText("Shortens quiet sections throughout playback, including pauses within songs and episodes. Off by default.",color=RiffColors.muted,maxLines=4)
        }
        SettingsCard("End silence"){
            SettingsToggle("Skip silence at the end of songs",skipEnd){dispatch(DesktopCommand.SetSkipEndSilence(it))}
            RiffText("Leaves pauses within songs alone. Keeps classical music, podcasts, repeat-one and sleep playback unchanged.",color=RiffColors.muted,maxLines=4)
        }
    }
}
