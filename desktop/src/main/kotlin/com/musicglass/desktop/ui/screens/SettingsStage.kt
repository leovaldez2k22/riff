package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

internal enum class SettingsSection(val label:String) { Appearance("Appearance"),Sound("Sound"),Playback("Playback"),Privacy("Privacy"),Desktop("Desktop"),Shortcuts("Shortcuts"),About("About") }

@Composable internal fun SettingsStage(state:DesktopSettings,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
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
            RiffLazyColumn(modifier,verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                item{RiffText(section.label,style=RiffText.largeTitle)}
                when(section) {
                    SettingsSection.Appearance->{
                        item{SettingsCard("Glass quality") {GlassQuality.entries.forEach{quality->DataAction(quality.name,selected=quality==glassQuality){onSetGlassQuality(quality)}}}}
                        item{SettingsCard("Motion") {SettingsToggle("Reduced motion",reducedMotion){onSetReducedMotion(it)}}}
                        item{SettingsCard("Home") {SettingsToggle("Mood filters",state.moodFiltersEnabled){dispatch(DesktopCommand.SetMoodFilters(it))}}}
                    }
                    SettingsSection.Sound->{
                        item{SettingsCard("Equalizer") {CanonicalEqualizerPanel()}}
                        item{SettingsCard("Volume") {
                            SettingsToggle("Volume boost",volumeBoost,onSetVolumeBoost)
                            SettingsToggle("Normalize provider volume",state.normalizationEnabled){dispatch(DesktopCommand.SetNormalization(it))}
                            RiffText("Normalization attenuates known provider loudness. Unknown and local recordings keep their level.",color=RiffColors.muted,maxLines=3)
                        }}
                    }
                    SettingsSection.Playback->{
                        item{SettingsCard("Transitions") {TransitionTile(crossfadeEnabled,state.blendMode,state.blendLengthMs){enabled,mode,length->dispatch(DesktopCommand.SetBlend(mode,length,enabled))}}}
                        item{SettingsCard("End silence") {
                            SettingsToggle("Skip silence at the end of songs",state.skipEndSilence){dispatch(DesktopCommand.SetSkipEndSilence(it))}
                            RiffText("Leaves pauses within songs alone. Keeps classical music, podcasts, repeat-one and sleep playback unchanged.",color=RiffColors.muted,maxLines=4)
                        }}
                        item{SettingsCard("Playback speed") {PlaybackSpeedControls()}}
                        item{SettingsCard("Sleep timer") {SleepTimerTools()}}
                    }
                    SettingsSection.Privacy->{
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
