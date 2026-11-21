@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import kotlin.math.roundToInt

internal enum class SettingsSection(val label:String) { Appearance("Look & feel"),Sound("Sound"),Playback("Playback"),Privacy("Privacy"),Library("Library"),Desktop("Desktop"),Shortcuts("Shortcuts"),About("About"),Scrobbling("Scrobbling"),DataTransfer("Data transfer"),Lyrics("Lyrics"),Downloads("Downloads & data") }

internal val LocalSettingsTint=compositionLocalOf{RiffSettingsHome.look}
internal fun settingsSectionTint(section:SettingsSection)=when(section) {
    SettingsSection.Sound,SettingsSection.Playback->RiffSettingsHome.sound
    SettingsSection.Lyrics->RiffSettingsHome.lyrics
    SettingsSection.Downloads,SettingsSection.DataTransfer->RiffSettingsHome.downloads
    SettingsSection.Privacy,SettingsSection.Library,SettingsSection.Scrobbling->RiffSettingsHome.library
    SettingsSection.About,SettingsSection.Desktop,SettingsSection.Shortcuts->RiffSettingsHome.about
    else->RiffSettingsHome.look
}

/** Recovery R3.2: a desktop settings page. Every row is a label and a kit control; nothing is a text toggle. */
@Composable internal fun SettingsStage(state:DesktopSettings,dispatch:HostCommandSink,modifier:Modifier=Modifier,outputDevices:OutputDeviceState=OutputDeviceState(),transfer:DataTransferState=DataTransferState(),neverPlay:List<com.musicglass.data.NeverPlayEntry> = emptyList(),neverPlayToken:AccountToken?=null,scrobbling:ScrobblingState=ScrobblingState(),initialSection:SettingsSection=SettingsSection.Appearance,embedded:Boolean=false) {
    val host=LocalDesktopHost.current
    val token=host?.accounts?.token?.collectAsState()?.value?:neverPlayToken
    val reducedMotion=state.reducedMotion
    var section by remember{mutableStateOf(initialSection)}
    @Composable fun SectionControl(value:SettingsSection,modifier:Modifier=Modifier){
        RiffChip(value.label,section==value,{section=value},modifier)
    }
    CompositionLocalProvider(LocalSettingsTint provides settingsSectionTint(section)) {
    BoxWithConstraints(modifier.fillMaxSize().padding(if(embedded)RiffDesktop.zero else RiffSpace.screenEdge)) {
        val wide=maxWidth>=RiffDesktop.tableAlbumThreshold
        @Composable fun Detail(contentModifier:Modifier) {
            if(section==SettingsSection.Scrobbling){ScrobblingPanel(scrobbling,dispatch,contentModifier);return}
            if(section==SettingsSection.DataTransfer){DataTransferStage(transfer,dispatch,contentModifier);return}
            RiffLazyColumn(contentModifier,verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                if(!embedded)item{RiffText(section.label,style=RiffPage.title,modifier=Modifier.riseIn(0))}
                when(section) {
                    SettingsSection.DataTransfer,SettingsSection.Scrobbling->Unit
                    SettingsSection.Appearance->{
                        item{SettingsCard("Background") {
                            RiffSegmentedRow("Background",ShellBackground.entries.map{it.label},
                                ShellBackground.of(state.shellBackground).ordinal,
                                {dispatch(DesktopCommand.SetShellBackground(ShellBackground.entries[it].key))},"settings_shell_background",
                                description="The artwork wash spreads the song's colours over the whole window. The dark glow keeps it darker.")
                        }}
                        item{RiffBentoPair({ m->SettingsCard("Glass",m) {
                            RiffText("How much the glass bends what's behind it.",color=RiffColors.muted,maxLines=2)
                            RiffSlider("Glass intensity",state.glassIntensity,0f..1.5f,{dispatch(DesktopCommand.SetGlassIntensity(it))},
                                Modifier.fillMaxWidth(),step=.05f,valueText={"${(it*100).roundToInt()} %"})
                        }},{m->SettingsCard("Frosted",m) {
                            RiffSwitchRow("Frosted glass",state.frostedGlass,{dispatch(DesktopCommand.SetFrostedGlass(it))})
                            if(state.frostedGlass)RiffSlider("Frost intensity",state.frostIntensity,0f..1.5f,{dispatch(DesktopCommand.SetFrostIntensity(it))},
                                Modifier.fillMaxWidth(),step=.05f,valueText={"${(it*100).roundToInt()} %"})
                        }})}
                        item{SettingsCard("Accent") {
                            RiffText("Colours actions, switches and selections. Artwork keeps its own colour.",color=RiffColors.muted,maxLines=3)
                            FlowRow(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
                                AccentPreset.entries.forEach{preset->AccentSwatch(preset,preset.key==state.accent){dispatch(DesktopCommand.SetAccent(preset.key,state.accentTint))}}
                            }
                            RiffSwitchRow("Use the accent for controls",state.accentTint,{dispatch(DesktopCommand.SetAccent(state.accent,it))},enabled=state.accent!="rose")
                        }}
                        item{RiffBentoPair({m->SettingsCard("Motion",m) {
                            RiffSwitchRow("Reduced motion",reducedMotion,{dispatch(DesktopCommand.SetReducedMotion(it))})
                            RiffSegmentedRow("Calm transitions",MotionPace.entries.map{it.key.replaceFirstChar{c->c.uppercase()}},
                                MotionPace.entries.indexOf(motionPaceFrom(state.motionPace)),{dispatch(DesktopCommand.SetMotionPace(MotionPace.entries[it].key))},"motion_pace",
                                description="Calm by default. Reduced motion takes priority.")
                        }},{m->SettingsCard("Visualizer",m) {
                            RiffSwitchRow("Show visualizer",state.visualizerShown,{dispatch(DesktopCommand.SetVisualizerShown(it))})
                            RiffText("Bars above the seek bar in the full player.",color=RiffColors.muted,maxLines=3)
                        }})}
                        item{RiffBentoPair({m->SettingsCard("Glass quality",m) {
                            RiffSegmentedRow("Glass quality",GlassQuality.entries.map{it.name},state.glassQuality.ordinal,
                                {dispatch(DesktopCommand.SetGlassQuality(GlassQuality.entries[it]))},"settings_glass_quality")
                        }},{m->SettingsCard("Home",m) {
                            RiffSwitchRow("Mood filters",state.moodFiltersEnabled,{dispatch(DesktopCommand.SetMoodFilters(it))})
                            RiffText("Show mood photographs behind Home. Category tabs remain available.",color=RiffColors.muted,maxLines=3)
                        }})}
                    }
                    SettingsSection.Lyrics->{
                        item{RiffBentoPair({m->SettingsCard("Focus",m) {
                            RiffSwitchRow("Blur other lyric lines",state.lyricsBlur,{dispatch(DesktopCommand.SetLyricsBlur(it))})
                            RiffText("Keep the current line clear while other lines fade.",color=RiffColors.muted,maxLines=3)
                        }},{m->SettingsCard("Translation",m) {
                            RiffSwitchRow("Lyrics translation",state.lyricsTranslation,{dispatch(DesktopCommand.SetLyricsTranslation(it))})
                            RiffText("Show a translation under a line when one is available.",color=RiffColors.muted,maxLines=3)
                        }})}
                        item{SettingsCard("Sources and romanisation") {
                            RiffText("Choose a source, romanisation and timing for the playing song in its lyrics view.",color=RiffColors.muted,maxLines=3)
                            RiffButton("Open lyrics",{dispatch(DesktopCommand.OpenPlayerPanel(PlayerPanel.Lyrics))})
                        }}
                    }
                    SettingsSection.Downloads->{
                        item{SettingsCard("On this PC") {
                            RiffText(host?.state?.collectAsState()?.value?.downloadFolder?.takeIf{it.isNotBlank()}?:"Choose a folder from Downloads to keep songs offline.",color=RiffColors.muted,maxLines=3)
                            RiffButton("Open Downloads",{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads))},icon=RiffIcons.Download)
                        }}
                        item{StreamingSettingsCard(state,dispatch)}
                        item{SettingsCard("Backup") {
                            RiffText("Import a phone backup, or export compatible history, playlists and settings.",color=RiffColors.muted,maxLines=3)
                            RiffLink("Import & export backup",{section=SettingsSection.DataTransfer})
                        }}
                    }
                    SettingsSection.Sound->{
                        item{SettingsCard("Blends & playback") {
                            TransitionTile(state.crossfadeEnabled,state.blendMode,state.blendLengthMs){enabled,mode,length->dispatch(DesktopCommand.SetBlend(mode,length,enabled))}
                            RiffLink("Playback tools, silence & streaming",{section=SettingsSection.Playback})
                        }}
                        item{RouteOptions(state.resumeOutput,state.pauseOnMute,dispatch)}
                        item{OutputDeviceControls(state.outputDeviceId,outputDevices,dispatch)}
                        item{SettingsCard("Equalizer") {CanonicalEqualizerPanel()}}
                        item{SettingsCard("Volume") {
                            RiffSwitchRow("Volume boost",state.volumeBoost,{dispatch(DesktopCommand.SetVolumeBoost(it))})
                            if(state.volumeBoost)RiffSlider("Boost level",state.boostPercent.toFloat(),100f..300f,{dispatch(DesktopCommand.SetBoostPercent(it.roundToInt()))},
                                Modifier.width(RiffDesktop.sliderWidth),step=10f,valueText={"${it.roundToInt()}%"})
                            RiffSwitchRow("Normalize provider volume",state.normalizationEnabled,{dispatch(DesktopCommand.SetNormalization(it))})
                            RiffText("Normalization attenuates known provider loudness. Unknown and local recordings keep their level.",color=RiffColors.muted,maxLines=3)
                        }}
                    }
                    SettingsSection.Playback->{
                        item{SettingsCard("Transitions") {TransitionTile(state.crossfadeEnabled,state.blendMode,state.blendLengthMs){enabled,mode,length->dispatch(DesktopCommand.SetBlend(mode,length,enabled))}}}
                        item{StreamingSettingsCard(state,dispatch)}
                        item{SilenceOptions(state.skipAllSilence,state.skipEndSilence,dispatch)}
                        item{SettingsCard("Playback speed") {PlaybackSpeedControls()}}
                        item{SettingsCard("Sleep timer") {SleepTimerTools()}}
                    }
                    SettingsSection.Library->{
                        item{SettingsCard("Sing") {RiffButton("Clear Sing instrumentals",{dispatch(DesktopCommand.OpenSing)},emphasis=ButtonEmphasis.Secondary)}}
                        item{RiffText("Not interested",style=RiffText.sectionHeading);RiffText("Songs and artists that never play automatically for this account. A song you choose directly can play once. Kept only on this device.",color=RiffColors.muted,maxLines=4)}
                        if(neverPlay.isEmpty())item{RiffText("No songs or artists blocked")}
                        items(neverPlay.asReversed(),key={"never:${it.artist}:${it.key}"}){entry->
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalAlignment=Alignment.CenterVertically){
                                Column(Modifier.weight(1f)){RiffText(entry.name.ifBlank{entry.key});RiffText(if(entry.artist)"Artist"else"Song",color=RiffColors.muted)}
                                if(token!=null)RiffButton("Undo",{dispatch(DesktopCommand.SetNeverPlay(entry,false,token))},emphasis=ButtonEmphasis.Quiet)
                            }
                        }
                    }
                    SettingsSection.Privacy->{
                        item{SettingsCard("Library") {RiffLink("Blocked songs and Sing storage",{section=SettingsSection.Library})}}
                        item{RiffLink("Scrobbling",{section=SettingsSection.Scrobbling})}
                        item{SettingsCard("Listening history") {HistoryPrivacyTools()}}
                        item{SettingsCard("Search") {RiffSwitchRow("Provider suggestions",state.searchSuggestionsEnabled,{dispatch(DesktopCommand.SetSearchSuggestions(it))})}}
                        item{RiffText("Mood photographs send mood words to Openverse and Wikimedia Commons. Image attribution appears on the mood header. Lyrics lookup sends the playing track’s title, artist, album and duration to the approved lyrics services.",color=RiffColors.muted,maxLines=8)}
                    }
                    SettingsSection.Desktop->{
                        item{SettingsCard("Window") {
                            RiffSwitchRow("Close to tray",state.closeToTray,{dispatch(DesktopCommand.SetCloseToTray(it))})
                            RiffSwitchRow("Always on top",state.alwaysOnTop,{dispatch(DesktopCommand.SetAlwaysOnTop(it))})
                            RiffSwitchRow("Global shortcuts",state.globalShortcutsEnabled,{dispatch(DesktopCommand.SetGlobalShortcuts(it))})
                        }}
                    }
                    SettingsSection.Shortcuts->items(ShortcutRegistry.helpRows()){(label,keys)->SettingsCard(label){RiffText(keys,color=RiffColors.muted)}}
                    SettingsSection.About->{
                        item{SettingsCard("On this desktop") {
                            RiffSwitchRow("Close to tray",state.closeToTray,{dispatch(DesktopCommand.SetCloseToTray(it))})
                            RiffSwitchRow("Always on top",state.alwaysOnTop,{dispatch(DesktopCommand.SetAlwaysOnTop(it))})
                            RiffSwitchRow("Global shortcuts",state.globalShortcutsEnabled,{dispatch(DesktopCommand.SetGlobalShortcuts(it))})
                            RiffLink("Keyboard shortcuts",{section=SettingsSection.Shortcuts})
                        }}
                        item{SettingsCard(DesktopBuildIdentity.displayName){
                            // Overnight walk, 22 November 2026: About named the platform but never the version.
                            val version=remember{DesktopBuildIdentity.version()}
                            RiffText(listOfNotNull(version?.let{"Version $it"},DesktopBuildIdentity.platformName).joinToString(" · "),
                                color=RiffColors.muted,modifier=Modifier.testTag("about_version"))
                            RiffLink("Diagnostics",{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Diagnostics))})
                        }}
                        item{WhatsNew()}
                    }
                }
            }
        }
        if(embedded)Detail(Modifier.fillMaxSize())
        else if(wide)Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
            Column(Modifier.width(RiffDesktop.providerTileWidth),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)){RiffText("Settings",style=RiffText.sectionHeading);SettingsSection.entries.forEach{SectionControl(it,Modifier.fillMaxWidth())}}
            Detail(Modifier.weight(1f).fillMaxHeight())
        }else Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
            FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
                SettingsSection.entries.forEach{SectionControl(it)}
            }
            Detail(Modifier.weight(1f))
        }
    }
    }
}


/** The phone's eight presets by name; the swatches are settings-only, so they live here rather than in the kit. */
private fun accentName(preset:AccentPreset)=when(preset){
    AccentPreset.Rose->"Rose";AccentPreset.Violet->"Violet";AccentPreset.Blue->"Blue";AccentPreset.Teal->"Teal"
    AccentPreset.Green->"Green";AccentPreset.Amber->"Amber";AccentPreset.Coral->"Coral";AccentPreset.Silver->"Silver"
}

@Composable private fun AccentSwatch(preset:AccentPreset,selected:Boolean,onClick:()->Unit) {
    Column(Modifier.semantics{this.selected=selected;role=Role.RadioButton}.riffClickable(role=Role.RadioButton,label=accentName(preset),onClick=onClick).focusable()
        .padding(RiffSpace.tight),horizontalAlignment=Alignment.CenterHorizontally) {
        Box(Modifier.size(RiffDesktop.iconTarget).clip(CircleShape).background(Color(preset.ui)))
        Spacer(Modifier.height(RiffSpace.tight))
        RiffText(accentName(preset),style=RiffText.subtitle,color=if(selected)RiffColors.white else RiffColors.muted)
    }
}

@Composable private fun SettingsCard(title:String,modifier:Modifier=Modifier,content:@Composable ColumnScope.()->Unit) {
    RiffSectionCard(title,modifier.riseIn(0),LocalSettingsTint.current,content)
}

@Composable internal fun OutputDeviceControls(selected:String?,devices:OutputDeviceState,dispatch:HostCommandSink) {
    SettingsCard("Audio output") {
        FlowRow(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
            RiffChip("Follow Windows default",selected==null,{dispatch(DesktopCommand.SetOutputDevice(null))})
            devices.endpoints.forEach{endpoint->RiffChip(endpoint.name+if(endpoint.isDefault)" · Windows default"else "",selected==endpoint.id,{dispatch(DesktopCommand.SetOutputDevice(endpoint.id))})}
        }
        if(selected!=null&&devices.endpoints.none{it.id==selected})RiffText(
            if(devices.enumerated)"Selected device is unavailable. Riff will wait for it when you play."else "An audio output is saved. Refresh to see available devices.",color=RiffColors.muted,maxLines=3)
        RiffButton(if(devices.loading)"Refreshing outputs…"else "Refresh audio outputs",{dispatch(DesktopCommand.RefreshOutputDevices)},emphasis=ButtonEmphasis.Secondary,enabled=!devices.loading)
        devices.error?.let{RiffText(it,color=RiffColors.muted,maxLines=3)}
        RiffText("Uses Windows shared mode. Changing output briefly pauses playback and restores the last heard position.",color=RiffColors.muted,maxLines=4)
    }
}

@Composable internal fun RouteOptions(resume:Boolean,mute:Boolean,dispatch:HostCommandSink){
    SettingsCard("Output behavior"){
        RiffSwitchRow("Resume when the output comes back",resume,{dispatch(DesktopCommand.SetRouteOptions(it,mute))})
        RiffText("Only the same device, within ten minutes, after Riff paused it. Manual playback changes cancel the wait.",color=RiffColors.muted,maxLines=4)
        RiffSwitchRow("Pause on mute",mute,{dispatch(DesktopCommand.SetRouteOptions(resume,it))})
        RiffText("Windows output mute or zero volume pauses. Unmuting resumes what the mute paused, with no time limit, unless you changed playback.",color=RiffColors.muted,maxLines=4)
    }
}

/** Shared actual controls for playback settings and headless gallery verification. */
@Composable internal fun SilenceOptions(skipAll:Boolean,skipEnd:Boolean,dispatch:HostCommandSink){
    Column(verticalArrangement=Arrangement.spacedBy(RiffSpace.block)){
        SettingsCard("All silence"){
            RiffSwitchRow("Skip all silence",skipAll,{dispatch(DesktopCommand.SetSkipAllSilence(it))})
            RiffText("Shortens quiet sections throughout playback, including pauses within songs and episodes. Off by default.",color=RiffColors.muted,maxLines=4)
        }
        SettingsCard("End silence"){
            RiffSwitchRow("Skip silence at the end of songs",skipEnd,{dispatch(DesktopCommand.SetSkipEndSilence(it))})
            RiffText("Leaves pauses within songs alone. Keeps classical music, podcasts, repeat-one and sleep playback unchanged.",color=RiffColors.muted,maxLines=4)
        }
    }
}

@Composable private fun StreamingSettingsCard(state:DesktopSettings,dispatch:HostCommandSink) {
    SettingsCard("Streaming") {
                            fun change(unmetered:StreamQuality=state.unmeteredQuality,metered:StreamQuality=state.meteredQuality,saver:Boolean=state.dataSaver,cache:Long=state.cacheSizeBytes){
                                dispatch(DesktopCommand.SetStreamingPolicy(DesktopStreamingPolicy(unmetered,metered,saver,cache)))
                            }
                            RiffSegmentedRow("Unmetered networks",StreamQuality.entries.map{it.name},state.unmeteredQuality.ordinal,
                                {change(unmetered=StreamQuality.entries[it])},"settings_unmetered")
                            RiffSegmentedRow("Metered networks",StreamQuality.entries.map{it.name},state.meteredQuality.ordinal,
                                {change(metered=StreamQuality.entries[it])},"settings_metered")
                            RiffSwitchRow("Data saver",state.dataSaver,{change(saver=it)})
                            // Owner, 19 November 2026: the phone's rules. A playing song loads whole in the background (Data saver:
                            // one minute ahead), and the cache has no size limit but always leaves 2 GB free on the drive.
                            RiffText("Songs load whole in the background once they start, so seeking never waits. Data saver loads one minute ahead instead and uses Low quality. Downloads keep High. Unknown network cost uses the metered choice.",color=RiffColors.muted,maxLines=5)
                            RiffText("The music cache has no size limit: it always leaves 2 GB free on this drive, removing the songs played longest ago first.",color=RiffColors.muted,maxLines=4)

    }
}
