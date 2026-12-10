@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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

internal enum class SettingsSection(val label:String) { Appearance("Look & feel"),Sound("Sound"),Playback("Playback"),Privacy("Privacy"),Library("Library"),Desktop("Desktop"),Shortcuts("Shortcuts"),About("About"),Scrobbling("Scrobbling"),DataTransfer("Data transfer"),WifiSync("Wi-Fi sync"),Lyrics("Lyrics"),Downloads("Downloads & data") }

internal val LocalSettingsTint=compositionLocalOf{RiffSettingsHome.look}
internal fun settingsSectionTint(section:SettingsSection)=when(section) {
    SettingsSection.Sound->RiffSettingsHome.sound
    SettingsSection.Playback->RiffSettingsHome.playback
    SettingsSection.WifiSync->RiffSettingsHome.devices
    SettingsSection.Lyrics->RiffSettingsHome.lyrics
    SettingsSection.Downloads,SettingsSection.DataTransfer->RiffSettingsHome.downloads
    SettingsSection.Privacy,SettingsSection.Library,SettingsSection.Scrobbling->RiffSettingsHome.library
    SettingsSection.About,SettingsSection.Desktop,SettingsSection.Shortcuts->RiffSettingsHome.about
    else->RiffSettingsHome.look
}

/** Recovery R3.2: a desktop settings page. Every row is a label and a kit control; nothing is a text toggle. */
@Composable internal fun SettingsStage(state:DesktopSettings,dispatch:HostCommandSink,modifier:Modifier=Modifier,outputDevices:OutputDeviceState=OutputDeviceState(),transfer:DataTransferState=DataTransferState(),neverPlay:List<com.musicglass.data.NeverPlayEntry> = emptyList(),neverPlayToken:AccountToken?=null,scrobbling:ScrobblingState=ScrobblingState(),initialSection:SettingsSection=SettingsSection.Appearance,embedded:Boolean=false,wifiSync:com.musicglass.desktop.sync.WifiSyncUiState=com.musicglass.desktop.sync.WifiSyncUiState(),onSection:((SettingsSection)->Unit)?=null) {
    val host=LocalDesktopHost.current
    val token=host?.accounts?.token?.collectAsState()?.value?:neverPlayToken
    val hidden=collectHostSlice(emptyList<NotInterestedEntry>()){it.notInterestedEntries}
    val reducedMotion=state.reducedMotion
    var standaloneSection by remember(initialSection) { mutableStateOf(initialSection) }
    val section = if (onSection == null) standaloneSection else initialSection
    val selectSection = onSection ?: { selected: SettingsSection -> standaloneSection = selected }
    @Composable fun SectionControl(value:SettingsSection,modifier:Modifier=Modifier){
        RiffChip(value.label,section==value,{selectSection(value)},modifier)
    }
    CompositionLocalProvider(LocalSettingsTint provides settingsSectionTint(section)) {
    BoxWithConstraints(modifier.fillMaxSize().padding(if(embedded)RiffDesktop.zero else RiffSpace.screenEdge)) {
        val wide=maxWidth>=RiffDesktop.tableAlbumThreshold
        @Composable fun Detail(contentModifier:Modifier) {
            if(section==SettingsSection.Scrobbling){ScrobblingPanel(scrobbling,dispatch,contentModifier);return}
            if(section==SettingsSection.DataTransfer){DataTransferStage(transfer,dispatch,contentModifier);return}
            if(section==SettingsSection.WifiSync){WifiSyncStage(wifiSync,dispatch,contentModifier,resumeOutput=state.resumeOutput,pauseOnMute=state.pauseOnMute);return}
            // Owner, 22 November 2026: compact, as on the phone: cards beside and under each other, not one per row.
            RiffCardColumns(RiffRevamp.settingsColumn,contentModifier) {
                if(!embedded)wideItem{RiffText(section.label,style=RiffPage.title,modifier=Modifier.riseIn(0))}
                when(section) {
                    SettingsSection.DataTransfer,SettingsSection.Scrobbling,SettingsSection.WifiSync->Unit
                    SettingsSection.Appearance->{
                        val shown=ShellBackground.of(state.shellBackground)
                        val qualityLabel=when(state.glassQuality){GlassQuality.Full->"Full";GlassQuality.Solid->"Solid";else->"Frost"}
                        wideItem{StudioStatusStrip(listOf(
                            StudioStat("Backdrop",shown.label),
                            StudioStat("Glass quality",qualityLabel),
                            StudioStat("Glass intensity","${(state.glassIntensity*100).roundToInt()}%",accent=true),
                            StudioStat("Motion",if(reducedMotion)"Reduced" else motionPaceFrom(state.motionPace).key.replaceFirstChar{it.uppercase()}),
                        ))}
                        wideItem{StudioPair(
                            left={
                                SettingsCard("Background & glass",Modifier.fillMaxHeight()) {
                                    var lastGradient by remember{mutableStateOf(if(shown.gradient)shown else ShellBackground.Nightshade)}
                                    if(shown.gradient)lastGradient=shown
                                    RiffSegmentedRow("Background",listOf(ShellBackground.Wash.label,ShellBackground.Glow.label,"Gradient"),
                                        when{shown.gradient->2;shown==ShellBackground.Glow->1;else->0},
                                        {dispatch(DesktopCommand.SetShellBackground(when(it){1->ShellBackground.Glow.key;2->lastGradient.key;else->ShellBackground.Wash.key}))},"settings_shell_background")
                                    if(shown.gradient)FlowRow(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
                                        ShellBackground.gradients.forEach{g->GradientSwatch(g,g==shown){dispatch(DesktopCommand.SetShellBackground(g.key))}}
                                    }
                                    Box(Modifier.fillMaxWidth().height(RiffDesktop.hairline).background(RiffSettingsStudio.rowDivider))
                                    val qualityChoices = listOf(GlassQuality.Full, GlassQuality.Frost, GlassQuality.Solid)
                                    val qualityIndex = qualityChoices.indexOf(if (state.glassQuality == GlassQuality.Reduced) GlassQuality.Frost else state.glassQuality).coerceAtLeast(0)
                                    RiffSegmentedRow("Glass quality", listOf("Full", "Frost", "Solid"), qualityIndex,
                                        { dispatch(DesktopCommand.SetGlassQuality(qualityChoices[it])) }, "settings_glass_quality")
                                    GlassPreview()
                                    RiffSlider("Glass intensity",state.glassIntensity,0f..1.5f,{dispatch(DesktopCommand.SetGlassIntensity(it))},
                                        Modifier.fillMaxWidth(),step=.05f,valueText={"${(it*100).roundToInt()} %"})
                                }
                            },
                            right={
                                SettingsCard("Motion & display",Modifier.fillMaxHeight()) {
                                    RiffSwitchRow("Reduced motion",reducedMotion,{dispatch(DesktopCommand.SetReducedMotion(it))})
                                    RiffSegmentedRow("Calm transitions",MotionPace.entries.map{it.key.replaceFirstChar{c->c.uppercase()}},
                                        MotionPace.entries.indexOf(motionPaceFrom(state.motionPace)),{dispatch(DesktopCommand.SetMotionPace(MotionPace.entries[it].key))},"motion_pace")
                                    Box(Modifier.fillMaxWidth().height(RiffDesktop.hairline).background(RiffSettingsStudio.rowDivider))
                                    RiffSwitchRow("Show visualizer",state.visualizerShown,{dispatch(DesktopCommand.SetVisualizerShown(it))})
                                    // T5.1: a segmented control, not a switch, so the Appearance card keeps its four switches.
                                    RiffSegmentedRow("Living player background",listOf("On","Off"),if(state.livingBackdrop)0 else 1,
                                        {dispatch(DesktopCommand.SetLivingBackdrop(it==0))},"settings_living_backdrop")
                                    RiffSwitchRow("Mood filters",state.moodFiltersEnabled,{dispatch(DesktopCommand.SetMoodFilters(it))})
                                    Box(Modifier.fillMaxWidth().height(RiffDesktop.hairline).background(RiffSettingsStudio.rowDivider))
                                    RiffText("App icon",style=RiffText.rowTitle)
                                    val iconDesign = IconDesign.of(state.iconStyle)
                                    val iconPreset = resolvedDesktopIconPreset(state.accent, state.accentMode, state.customAccentColor)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                                        IconDesign.entries.forEach { design ->
                                            IconDesignSwatch(design, iconPreset, design == iconDesign) {
                                                dispatch(DesktopCommand.SetIconStyle(design.key))
                                            }
                                        }
                                    }
                                }
                            },
                        )}
                        wideItem{SettingsCard("Accent") {
                            val mode = AccentMode.of(state.accentMode)
                            val iconDesign = IconDesign.of(state.iconStyle)
                            val iconPreset = resolvedDesktopIconPreset(state.accent, state.accentMode, state.customAccentColor)
                            val previewStartup = LocalStartupPreview.current
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                                AppIconPreview(iconDesign, iconPreset, sizePx = 128, modifier = Modifier.size(RiffDesktop.mediumArtwork).testTag("settings_icon_preview"))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                                    RiffText("${iconDesign.label} · ${accentDisplayName(iconPreset)}", style = RiffText.rowTitle)
                                    RiffText("Window, taskbar, tray and startup icon", style = RiffText.subtitle, color = RiffColors.muted)
                                }
                                if (previewStartup != null) {
                                    RiffSoftPill("Preview startup", RiffIcons.Play, onClick = previewStartup)
                                }
                            }
                            RiffSegmentedRow(
                                "Accent source",
                                AccentMode.entries.map { it.label },
                                AccentMode.entries.indexOf(mode),
                                { idx ->
                                    val next = AccentMode.entries[idx]
                                    dispatch(DesktopCommand.SetAccent(state.accent, state.accentTint, next.key, state.customAccentColor))
                                },
                                "settings_accent_mode",
                            )
                            if (mode == AccentMode.Preset) {
                                FlowRow(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
                                    AccentPreset.entries.forEach{preset->AccentSwatch(preset,preset.key==state.accent){dispatch(DesktopCommand.SetAccent(preset.key,state.accentTint,AccentMode.Preset.key,state.customAccentColor))}}
                                }
                            } else if (mode == AccentMode.Custom) {
                                CustomAccentPicker(state.customAccentColor, iconPreset) { nextArgb ->
                                    dispatch(DesktopCommand.SetAccent(state.accent, state.accentTint, AccentMode.Custom.key, nextArgb))
                                }
                            }
                            RiffSwitchRow(
                                "Use the accent for controls",
                                state.accentTint,
                                { dispatch(DesktopCommand.SetAccent(state.accent, it, state.accentMode, state.customAccentColor)) },
                                enabled = mode != AccentMode.Preset || state.accent != "rose",
                            )
                        }}
                    }
                    SettingsSection.Lyrics->{
                        wideItem{StudioPair(
                            left={
                                SettingsCard("Focus",Modifier.fillMaxHeight()) {
                                    RiffSwitchRow("Blur other lyric lines",state.lyricsBlur,{dispatch(DesktopCommand.SetLyricsBlur(it))})
                                    RiffSwitchRow("Lyric line in player",state.playerLyricLine,{dispatch(DesktopCommand.SetPlayerLyricLine(it))})
                                }
                            },
                            right={
                                SettingsCard("Translation & sources",Modifier.fillMaxHeight()) {
                                    RiffSwitchRow("Lyrics translation",state.lyricsTranslation,{dispatch(DesktopCommand.SetLyricsTranslation(it))})
                                    RiffButton("Open lyrics",{dispatch(DesktopCommand.OpenPlayerPanel(PlayerPanel.Lyrics))})
                                }
                            },
                        )}
                    }
                    SettingsSection.Downloads->{
                        wideItem{StudioStatusStrip(listOf(
                            StudioStat("Unmetered",state.unmeteredQuality.name),
                            StudioStat("Metered",state.meteredQuality.name),
                            StudioStat("Data saver",if(state.dataSaver)"On" else "Off",accent=state.dataSaver),
                        ))}
                        wideItem{
                            val dlStats=collectHostSlice(0 to 0L){s->
                                val done=s.downloads.filter{it.job.state==com.musicglass.data.DownloadState.Complete}
                                done.size to done.sumOf{it.job.bytes}
                            }
                            StorageSettingsCard(
                                downloadCount=dlStats.first,
                                downloadBytes=dlStats.second,
                                onOpenDownloads={dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads))},
                                onClearArtwork={host?.artworkRepository?.clear()},
                                onClearSing={dispatch(DesktopCommand.OpenSing)},
                            )
                        }
                        // T5.2: animated covers are a download/data policy and stay out of every portable backup.
                        wideItem{SettingsCard("Animated covers") {
                            RiffSwitchRow("Animated covers",state.animatedCovers,{dispatch(DesktopCommand.SetAnimatedCovers(it))})
                            if(state.animatedCovers)RiffSwitchRow("Animated covers on Wi-Fi only",state.animatedCoversWifiOnly,{dispatch(DesktopCommand.SetAnimatedCoversWifiOnly(it))})
                            RiffText("Looping sleeves from Apple Music and TIDAL, fetched without cookies after a 350 ms settle wait. Cached up to 150 MB; not included in backups.",
                                style=RiffText.subtitle,color=RiffColors.muted,maxLines=3)
                        }}
                        // T7.3: the video quality cap for Watch and the Theater; 1080p is the phone's default.
                        wideItem{SettingsCard("Video quality") {
                            val qualities=allowedQualities()
                            val selected=qualities.indexOf(VideoQuality.of(checkedVideoQuality(state.videoQuality))).coerceAtLeast(0)
                            RiffChipGroup(qualities.map{it.label},selected,onSelect={index->dispatch(DesktopCommand.SetVideoQuality(qualities[index].label))},
                                modifier=Modifier.testTag("settings_video_quality"))
                            RiffText("Applies the next time a picture plays; switching while watching flushes the old-resolution buffer at once. Auto lets the decoder choose, up to 1080p.",
                                style=RiffText.subtitle,color=RiffColors.muted,maxLines=3)
                        }}
                        wideItem{StudioPair(
                            left={
                                SettingsCard("Offline & backup",Modifier.fillMaxHeight()) {
                                    val folder=collectHostSlice<String?>(null){it.downloadFolder}
                                    RiffText(folder?.takeIf{it.isNotBlank()}?:"Choose a folder from Downloads to keep songs offline.",color=RiffColors.muted,maxLines=3)
                                    Row(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalAlignment=Alignment.CenterVertically) {
                                        RiffButton("Open Downloads",{dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads))},icon=RiffIcons.Download)
                                        RiffLink("Import & export backup",{selectSection(SettingsSection.DataTransfer)})
                                    }
                                }
                            },
                            right={StreamingSettingsCard(state,dispatch,Modifier.fillMaxHeight())},
                        )}
                    }
                    SettingsSection.Sound->{
                        // Combined (A+B+C): live Sound telemetry + balanced horizontal benches + full-width Equalizer.
                        val presets = com.musicglass.desktop.audio.NightModePreset.entries
                        val activePreset = com.musicglass.desktop.audio.NightModePreset.of(state.nightMode)
                        val levels = com.musicglass.desktop.audio.VocalClarityLevel.entries
                        val activeLevel = com.musicglass.desktop.audio.VocalClarityLevel.of(state.vocalClarity)
                        wideItem{StudioStatusStrip(listOf(
                            StudioStat("Volume boost",if(state.volumeBoost)"${state.boostPercent}%" else "Off",accent=state.volumeBoost),
                            StudioStat("Night mode",activePreset.label),
                            StudioStat("Vocal clarity",activeLevel.label),
                            StudioStat("3D sound",if(state.spatialAudioEnabled)"On" else "Off"),
                        ))}
                        wideItem{StudioPair(
                            left={
                                SettingsCard("Dynamics & clarity",Modifier.fillMaxHeight()) {
                                    RiffText("Gentle late-night compression & vocal presence boost.", style = RiffText.subtitle, color = RiffColors.muted, maxLines = 2)
                                    RiffSlider(
                                        label = "Night mode",
                                        value = presets.indexOf(activePreset).toFloat(),
                                        range = 0f..presets.lastIndex.toFloat(),
                                        onChange = { idx -> val next = presets[itIndex(idx, presets.lastIndex)]; if (next != activePreset) dispatch(DesktopCommand.SetNightMode(next.key)) },
                                        modifier = Modifier.fillMaxWidth().testTag("settings-night-mode"),
                                        step = 1f,
                                        snap = { kotlin.math.round(it) },
                                        valueText = { presets[itIndex(it, presets.lastIndex)].label },
                                    )
                                    RiffSlider(
                                        label = "Vocal clarity",
                                        value = levels.indexOf(activeLevel).toFloat(),
                                        range = 0f..levels.lastIndex.toFloat(),
                                        onChange = { idx -> val next = levels[itIndex(idx, levels.lastIndex)]; if (next != activeLevel) dispatch(DesktopCommand.SetVocalClarity(next.key)) },
                                        modifier = Modifier.fillMaxWidth().testTag("settings-vocal-clarity"),
                                        step = 1f,
                                        snap = { kotlin.math.round(it) },
                                        valueText = { levels[itIndex(it, levels.lastIndex)].label },
                                    )
                                    if(state.volumeBoost)RiffSlider("Boost level",state.boostPercent.toFloat(),100f..300f,{dispatch(DesktopCommand.SetBoostPercent(it.roundToInt()))},
                                        Modifier.fillMaxWidth(),step=10f,snap={(kotlin.math.round(it/10f)*10f)},valueText={"${it.roundToInt()}%"})
                                }
                            },
                            right={
                                SettingsCard("Volume & 3D sound",Modifier.fillMaxHeight()) {
                                    RiffSwitchRow("Volume boost",state.volumeBoost,{dispatch(DesktopCommand.SetVolumeBoost(it))})
                                    RiffTooltip("Turns down songs YouTube Music marks as loud. Local files keep their level.") {
                                        RiffSwitchRow("Normalize provider volume",state.normalizationEnabled,{dispatch(DesktopCommand.SetNormalization(it))})
                                    }
                                    Box(Modifier.fillMaxWidth().height(RiffDesktop.hairline).background(RiffSettingsStudio.rowDivider))
                                    val headphones = com.musicglass.desktop.audio.hasActiveHeadphoneOutput(outputDevices.endpoints, state.outputDeviceId)
                                    RiffSwitchRow("3D sound on headphones", state.spatialAudioEnabled, { dispatch(DesktopCommand.SetSpatialAudio(it)) })
                                    RiffText(
                                        if (state.spatialAudioEnabled && !headphones) "Waiting for headphones output — bypassed on speakers." else "Headphones-only binaural spatializer (off by default).",
                                        style = RiffText.subtitle,
                                        color = RiffColors.muted,
                                        maxLines = 2,
                                    )
                                }
                            },
                        )}
                        wideItem{OutputDeviceControls(state.outputDeviceId,outputDevices,dispatch)}
                        wideItem{SettingsCard("Equalizer") {CanonicalEqualizerPanel()}}
                    }
                    SettingsSection.Playback->{
                        // Combined (A+B+C): live status strip + height-matched horizontal studio benches + split bottom bench.
                        wideItem{
                            val livePlayback=collectHostSlice(Triple(1f,0,SleepPlan())){Triple(effectivePlaybackSpeed(it),effectivePitchSteps(it),it.sleep)}
                            val sleepChip=when(livePlayback.third.mode){
                                SleepMode.Off->"Off"
                                SleepMode.Deadline->"${((livePlayback.third.deadlineMs-System.currentTimeMillis()).coerceAtLeast(0)+59999)/60000} min"
                                SleepMode.Tracks->if(livePlayback.third.songsLeft<=1)"This song" else counted(livePlayback.third.songsLeft,"song")
                                SleepMode.Queue->"Queue end"
                            }
                            StudioStatusStrip(listOf(
                                StudioStat("Tempo & key","${speedLabel(livePlayback.first)} · ${pitchLabel(livePlayback.second)} st"),
                                StudioStat("Sleep timer",sleepChip,accent=livePlayback.third.mode!=SleepMode.Off),
                                StudioStat("Transitions",if(state.crossfadeEnabled)"${state.blendMode.name} · ${state.blendLengthMs/1000}s" else "Off"),
                                StudioStat("Stream quality","${state.unmeteredQuality.name} / ${state.meteredQuality.name}"),
                            ))
                        }
                        wideItem{StudioPair(
                            left={
                                SettingsCard("Playback speed",Modifier.fillMaxHeight()) {
                                    PlaybackSpeedControls()
                                    Box(Modifier.fillMaxWidth().height(RiffDesktop.hairline).background(RiffSettingsStudio.rowDivider))
                                    StudioSectionEyebrow("Transitions")
                                    TransitionTile(state.crossfadeEnabled,state.blendMode,state.blendLengthMs){enabled,mode,length->dispatch(DesktopCommand.SetBlend(mode,length,enabled))}
                                    if (state.crossfadeEnabled && state.blendMode != com.musicglass.desktop.automix.BlendMode.Crossfade) {
                                        RiffSwitchRow("Analyse ahead", state.analyseAhead, { dispatch(DesktopCommand.SetAnalyseAhead(it)) })
                                    }
                                }
                            },
                            right={
                                SettingsCard("Sleep timer",Modifier.fillMaxHeight()) {
                                    SleepTimerTools(labelled=false)
                                }
                            },
                        )}
                        wideItem{StudioSplitBench(
                            left={
                                val qualities=listOf(StreamQuality.Low,StreamQuality.Medium,StreamQuality.High)
                                fun change(unmetered:StreamQuality=state.unmeteredQuality,metered:StreamQuality=state.meteredQuality,saver:Boolean=state.dataSaver,cache:Long=state.cacheSizeBytes){
                                    dispatch(DesktopCommand.SetStreamingPolicy(DesktopStreamingPolicy(unmetered,metered,saver,cache)))
                                }
                                StudioSectionEyebrow("Streaming")
                                RiffSlider(
                                    label="Unmetered networks",
                                    value=qualities.indexOf(state.unmeteredQuality).coerceAtLeast(0).toFloat(),
                                    range=0f..qualities.lastIndex.toFloat(),
                                    onChange={idx->val next=qualities[itIndex(idx,qualities.lastIndex)];if(next!=state.unmeteredQuality)change(unmetered=next)},
                                    modifier=Modifier.fillMaxWidth().testTag("settings_unmetered"),
                                    step=1f,
                                    snap={kotlin.math.round(it)},
                                    valueText={qualities[itIndex(it,qualities.lastIndex)].name},
                                )
                                RiffSlider(
                                    label="Metered networks",
                                    value=qualities.indexOf(state.meteredQuality).coerceAtLeast(0).toFloat(),
                                    range=0f..qualities.lastIndex.toFloat(),
                                    onChange={idx->val next=qualities[itIndex(idx,qualities.lastIndex)];if(next!=state.meteredQuality)change(metered=next)},
                                    modifier=Modifier.fillMaxWidth().testTag("settings_metered"),
                                    step=1f,
                                    snap={kotlin.math.round(it)},
                                    valueText={qualities[itIndex(it,qualities.lastIndex)].name},
                                )
                            },
                            right={
                                StudioSectionEyebrow("Silence, mute & data")
                                RiffSwitchRow("End silence",state.skipEndSilence,{dispatch(DesktopCommand.SetSkipEndSilence(it))})
                                RiffSwitchRow("All silence",state.skipAllSilence,{dispatch(DesktopCommand.SetSkipAllSilence(it))})
                                RiffTooltip("Muting Windows pauses; unmuting resumes") {
                                    RiffSwitchRow("Pause on mute",state.pauseOnMute,{dispatch(DesktopCommand.SetRouteOptions(state.resumeOutput,it))})
                                }
                                RiffSwitchRow("Data saver",state.dataSaver,{
                                    dispatch(DesktopCommand.SetStreamingPolicy(DesktopStreamingPolicy(state.unmeteredQuality,state.meteredQuality,it,state.cacheSizeBytes)))
                                })
                            },
                        )}
                    }
                    SettingsSection.Library->{
                        item{SettingsCard("Sing") {RiffButton("Clear Sing instrumentals",{dispatch(DesktopCommand.OpenSing)},emphasis=ButtonEmphasis.Secondary)}}
                        wideItem{RiffText("Not interested",style=RiffText.sectionHeading)}
                        // Android's Not interested screen: what "Not interested" hid, each with Undo (account scope checked there).
                        if(hidden.isEmpty())wideItem{RiffText("Nothing hidden. Use \u201cNot interested\u201d in a song's options to hide it.",color=RiffColors.muted,maxLines=2)}
                        items(hidden.asReversed(),key={"hidden:${it.key}"},span={androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan.FullLine}){entry->
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalAlignment=Alignment.CenterVertically){
                                Column(Modifier.weight(1f)){
                                    RiffText(entry.title.ifBlank{if(entry.song)"Song" else "Collection"},maxLines=1)
                                    RiffText(listOf(if(entry.song)"Song" else "Album or playlist",entry.subtitle).filter(String::isNotBlank).joinToString(" \u00b7 "),color=RiffColors.muted,maxLines=1)
                                }
                                RiffButton("Undo",{dispatch(DesktopCommand.AccountWrite(AccountWriteAction.UndoNotInterested(entry.key,token)))},emphasis=ButtonEmphasis.Quiet)
                            }
                        }
                        if(neverPlay.isEmpty())wideItem{RiffText("No songs or artists blocked")}
                        items(neverPlay.asReversed(),key={"never:${it.artist}:${it.key}"},span={androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan.FullLine}){entry->
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalAlignment=Alignment.CenterVertically){
                                Column(Modifier.weight(1f)){RiffText(entry.name.ifBlank{entry.key});RiffText(if(entry.artist)"Artist"else"Song",color=RiffColors.muted)}
                                if(token!=null)RiffButton("Undo",{dispatch(DesktopCommand.SetNeverPlay(entry,false,token))},emphasis=ButtonEmphasis.Quiet)
                            }
                        }
                    }
                    SettingsSection.Privacy->{
                        wideItem{StudioPair(
                            left={SettingsLinkCard("Blocked songs",if(neverPlay.isEmpty())"None" else "${neverPlay.size}"){selectSection(SettingsSection.Library)}},
                            right={SettingsLinkCard("Scrobbling",scrobbling.services.filter{it.connected&&it.enabled}.joinToString{scrobbleServiceName(it.service)}.ifEmpty{"Off"}){selectSection(SettingsSection.Scrobbling)}},
                        )}
                        wideItem{SettingsCard("Listening history") {HistoryPrivacyTools()}}
                        wideItem{RiffText("Mood photos send mood words to Openverse and Wikimedia; lyrics send track details to lyrics services.",color=RiffColors.muted,maxLines=3)}
                    }
                    SettingsSection.Desktop->{
                        item{SettingsCard("Window") {
                            RiffSwitchRow("Close to tray",state.closeToTray,{dispatch(DesktopCommand.SetCloseToTray(it))})
                            RiffSwitchRow("Always on top",state.alwaysOnTop,{dispatch(DesktopCommand.SetAlwaysOnTop(it))})
                            RiffSwitchRow("Global shortcuts",state.globalShortcutsEnabled,{dispatch(DesktopCommand.SetGlobalShortcuts(it))})
                            RiffSwitchRow("Audio format line in player",state.playerStats,{dispatch(DesktopCommand.SetPlayerStats(it))})
                            RiffSwitchRow("Show stats for nerds",state.showStatsForNerds,{dispatch(DesktopCommand.SetShowStatsForNerds(it))})
                        }}
                    }
                    SettingsSection.Shortcuts->items(ShortcutRegistry.helpRows()){(label,keys)->SettingsCard(label){RiffText(keys,color=RiffColors.muted)}}
                    SettingsSection.About->{
                        // Overnight wireframe, 22 November 2026: the Riff card leads, with the logo and the version; the
                        // shortcuts and Diagnostics are cards; the notes are the desktop's own, for listeners.
                        wideItem{SettingsCard(null){
                            val version=remember{DesktopBuildIdentity.version()}
                            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.block)) {
                                androidx.compose.foundation.Image(RiffIcons.Logo,null,Modifier.size(RiffRevamp.aboutLogo))
                                Column(Modifier.weight(1f)) {
                                    RiffText(listOfNotNull(DesktopBuildIdentity.displayName,version).joinToString(" "),style=RiffText.sectionHeading,modifier=Modifier.testTag("about_version"))
                                    RiffText(DesktopBuildIdentity.platformName,color=RiffColors.muted)
                                }
                                // PLAN.md Task 11.5 switches updating on; until then the button is shown but cannot be pressed.
                                RiffTooltip("Updates are not switched on yet") {
                                    RiffButton("Check for updates",{},emphasis=ButtonEmphasis.Secondary,enabled=false)
                                }
                            }
                        }}
                        wideItem{StudioPair(
                            left={SettingsLinkCard("Keyboard shortcuts",counted(ShortcutRegistry.helpRows().size,"shortcut")){selectSection(SettingsSection.Shortcuts)}},
                            right={SettingsLinkCard("Diagnostics","Audio now and a report"){dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Diagnostics))}},
                        )}
                        wideItem{SettingsCard("On this desktop") {
                            RiffSwitchRow("Close to tray",state.closeToTray,{dispatch(DesktopCommand.SetCloseToTray(it))})
                            RiffSwitchRow("Always on top",state.alwaysOnTop,{dispatch(DesktopCommand.SetAlwaysOnTop(it))})
                            RiffSwitchRow("Global shortcuts",state.globalShortcutsEnabled,{dispatch(DesktopCommand.SetGlobalShortcuts(it))})
                            RiffSwitchRow("Audio format line in player",state.playerStats,{dispatch(DesktopCommand.SetPlayerStats(it))})
                            RiffSwitchRow("Show stats for nerds",state.showStatsForNerds,{dispatch(DesktopCommand.SetShowStatsForNerds(it))})
                        }}
                        wideItem{WhatsNew()}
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


/** The phone's sixteen presets by name; the swatches are settings-only, so they live here rather than in the kit. */
private fun accentName(preset:AccentPreset)=accentDisplayName(preset)

@Composable internal fun AccentSwatch(preset:AccentPreset,selected:Boolean,onClick:()->Unit) {
    Column(Modifier.semantics{this.selected=selected;role=Role.RadioButton}.riffClickable(role=Role.RadioButton,label=accentName(preset),onClick=onClick)
        .padding(RiffSpace.tight),horizontalAlignment=Alignment.CenterHorizontally) {
        Box(Modifier.size(RiffDesktop.iconTarget).clip(CircleShape).background(Color(preset.ui))
            .then(if(selected)Modifier.border(RiffRevamp.dropStroke*2,RiffColors.white,CircleShape)else Modifier))
        Spacer(Modifier.height(RiffSpace.tight))
        RiffText(accentName(preset),style=RiffText.subtitle,color=if(selected)RiffColors.white else RiffColors.muted)
    }
}

@Composable internal fun IconDesignSwatch(design: IconDesign, colour: AccentPreset, selected: Boolean, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)
    Column(
        Modifier.semantics { this.selected = selected; role = Role.RadioButton }
            .riffClickable(role = Role.RadioButton, label = design.label, onClick = onClick)
            .padding(RiffSpace.tight).testTag("settings_icon_${design.key}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(RiffDesktop.touchTarget).clip(shape)
                .then(if (selected) Modifier.border(RiffRevamp.dropStroke * 2, LocalAccent.current, shape) else Modifier),
        ) {
            AppIconPreview(design, colour, sizePx = 64, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(RiffSpace.tight))
        RiffText(design.label, style = RiffText.subtitle, color = if (selected) RiffColors.white else RiffColors.muted)
    }
}

@Composable internal fun CustomAccentPicker(argb: Long, nearest: AccentPreset, onChange: (Long) -> Unit) {
    val red = ((argb shr 16) and 0xFF).toFloat()
    val green = ((argb shr 8) and 0xFF).toFloat()
    val blue = (argb and 0xFF).toFloat()
    fun update(r: Float, g: Float, b: Float) {
        val next = 0xFF000000L or ((r.roundToInt().coerceIn(0, 255).toLong() shl 16) or
            (g.roundToInt().coerceIn(0, 255).toLong() shl 8) or b.roundToInt().coerceIn(0, 255).toLong())
        onChange(next)
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            Box(Modifier.size(RiffDesktop.iconTarget).clip(CircleShape).background(readableAppAccent(Color(argb))))
            RiffText("${formatAccentHex(argb)} · Icon uses ${accentDisplayName(nearest)}", style = RiffText.subtitle, color = RiffColors.muted)
        }
        RiffSlider("Red", red, 0f..255f, { update(it, green, blue) }, Modifier.fillMaxWidth(), step = 5f, valueText = { "${it.roundToInt()}" })
        RiffSlider("Green", green, 0f..255f, { update(red, it, blue) }, Modifier.fillMaxWidth(), step = 5f, valueText = { "${it.roundToInt()}" })
        RiffSlider("Blue", blue, 0f..255f, { update(red, green, it) }, Modifier.fillMaxWidth(), step = 5f, valueText = { "${it.roundToInt()}" })
    }
}

/** One gradient as a small rounded preview of its mesh, with its name under it. */
@Composable internal fun GradientSwatch(gradient:ShellBackground,selected:Boolean,onClick:()->Unit) {
    val image=remember(gradient){opaqueArtworkBitmap(gradient.mesh!!,6,6)}
    val shape=androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)
    Column(Modifier.semantics{this.selected=selected;role=Role.RadioButton}.riffClickable(role=Role.RadioButton,label=gradient.label,onClick=onClick)
        .padding(RiffSpace.tight),horizontalAlignment=Alignment.CenterHorizontally) {
        androidx.compose.foundation.Image(image,null,Modifier.size(RiffRevamp.gradientSwatchWidth,RiffRevamp.gradientSwatchHeight).clip(shape)
            .then(if(selected)Modifier.border(RiffRevamp.dropStroke*2,RiffColors.white,shape)else Modifier),
            contentScale=androidx.compose.ui.layout.ContentScale.FillBounds,filterQuality=androidx.compose.ui.graphics.FilterQuality.High)
        Spacer(Modifier.height(RiffSpace.tight))
        RiffText(gradient.label,style=RiffText.subtitle,color=if(selected)RiffColors.white else RiffColors.muted)
    }
}

private fun itIndex(value: Float, maxIndex: Int): Int = kotlin.math.round(value).toInt().coerceIn(0, maxIndex)

private data class StudioStat(val label: String, val value: String, val accent: Boolean = false)

/** Glanceable live-status strip across the top of a settings section (Design B). */
@Composable private fun StudioStatusStrip(items: List<StudioStat>) {
    val shape = RoundedCornerShape(RiffSettingsStudio.statusRadius)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= RiffSettingsStudio.statusBreakpoint) items.size.coerceAtLeast(1) else 2
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffSettingsStudio.labelGap)) {
            items.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(RiffDesktop.cardInset)) {
                    row.forEach { stat ->
                        Column(
                            Modifier.weight(1f)
                                .riffGlass(RiffGlassRole.Card, shape, tint = Color.White.copy(alpha = RiffOpacity.surface))
                                .border(RiffDesktop.hairline, RiffSettingsStudio.statusRim, shape)
                                .padding(horizontal = RiffDesktop.compactInset, vertical = RiffDesktop.cardInset),
                            verticalArrangement = Arrangement.spacedBy(RiffDesktop.detailGap),
                        ) {
                            RiffText(stat.label, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
                            RiffText(
                                stat.value,
                                style = RiffText.rowTitle,
                                color = if (stat.accent) LocalAccent.current else RiffColors.white,
                                maxLines = 1,
                            )
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable private fun StudioSectionEyebrow(title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSettingsStudio.labelGap)) {
        Box(Modifier.size(RiffSettingsStudio.eyebrowDot).clip(CircleShape).background(LocalAccent.current))
        RiffText(title, style = RiffText.rowTitle, color = RiffSettingsStudio.eyebrowText)
    }
}

/** Intentionally height-matched 2-column horizontal bench pair (Design B); stacks smoothly below 640dp. */
@Composable private fun StudioPair(
    left: @Composable () -> Unit,
    right: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= RiffSettingsStudio.pairBreakpoint) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(RiffDesktop.compactInset)) {
                Box(Modifier.weight(1f).fillMaxHeight()) { left() }
                Box(Modifier.weight(1f).fillMaxHeight()) { right() }
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffDesktop.compactInset)) {
                left()
                right()
            }
        }
    }
}

/** Single full-width frosted glass bench split horizontally with a hairline vertical divider (Design B + C). */
@Composable private fun StudioSplitBench(
    left: @Composable ColumnScope.() -> Unit,
    right: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(RiffDesktop.panelRadius)
    val surface = RiffSettingsStudio.benchFill
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .riffGlass(RiffGlassRole.Card, shape, tint = surface)
            .border(RiffDesktop.hairline, RiffSettingsStudio.benchRim, shape)
            .padding(RiffSettingsStudio.benchInset),
    ) {
        if (maxWidth >= RiffSettingsStudio.splitBreakpoint) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(RiffSettingsStudio.splitGap)) {
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(RiffSpace.item), content = left)
                Box(Modifier.width(RiffDesktop.hairline).fillMaxHeight().background(RiffSettingsStudio.splitDivider))
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight), content = right)
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffSpace.item), content = left)
                Box(Modifier.fillMaxWidth().height(RiffDesktop.hairline).background(RiffSettingsStudio.splitDivider))
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight), content = right)
            }
        }
    }
}

/** Frosted translucent studio bench (Design B + C): clean glass fill, hairline rim, accent eyebrow dot. */
@Composable internal fun SettingsCard(title:String?,modifier:Modifier=Modifier,content:@Composable ColumnScope.()->Unit) {
    val shape = RoundedCornerShape(RiffDesktop.panelRadius)
    val surface = RiffSettingsStudio.benchFill
    Column(
        modifier.fillMaxWidth()
            .riffGlass(RiffGlassRole.Card, shape, tint = surface)
            .border(RiffDesktop.hairline, RiffSettingsStudio.benchRim, shape)
            .padding(RiffSettingsStudio.benchInset),
        verticalArrangement=Arrangement.spacedBy(RiffSpace.item),
    ) {
        if(!title.isNullOrBlank()) StudioSectionEyebrow(title)
        content()
    }
}

private fun scrobbleServiceName(service:ScrobbleService)=when(service){ScrobbleService.ListenBrainz->"ListenBrainz";else->"Last.fm"}

/** A sleek frosted glass navigation row showing its current value beside a chevron. */
@Composable internal fun SettingsLinkCard(title:String,value:String,modifier:Modifier=Modifier,onClick:()->Unit) {
    val shape=RoundedCornerShape(RiffSettingsStudio.linkRadius)
    val surface=RiffSettingsStudio.benchFill
    Row(modifier.fillMaxWidth()
        .riffGlass(RiffGlassRole.Card, shape, tint = surface)
        .border(RiffDesktop.hairline,RiffSettingsStudio.benchRim,shape)
        .riffClickable(label="$title, $value",onClick=onClick).padding(horizontal=RiffSettingsStudio.benchInset,vertical=RiffDesktop.compactInset).testTag("settings_link:$title"),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.item)) {
        RiffText(title,style=RiffText.rowTitle,modifier=Modifier.weight(1f))
        RiffText(value,style=RiffText.subtitle,color=RiffColors.muted,maxLines=1)
        RiffIcon(RiffIcons.ChevronRight,tint=RiffColors.muted)
    }
}

/** A glass pill over the playing song's artwork and the accent colours, drawn with the settings above it. */
@Composable internal fun GlassPreview() {
    val track=collectHostSlice<SongItem?>(null){it.currentTrack}
    val surfaces=rememberSurfaceBackdrops(1)
    val shape=androidx.compose.foundation.shape.RoundedCornerShape(RiffRadius.card)
    Box(Modifier.fillMaxWidth().height(RiffRevamp.glassPreviewHeight).clip(shape).testTag("glass_preview"),contentAlignment=Alignment.Center) {
        Box(Modifier.matchParentSize().kyantBackdropSource(surfaces.parts[0])) {
            Row(Modifier.matchParentSize()) {AccentPreset.entries.forEach{Box(Modifier.weight(1f).fillMaxHeight().background(Color(it.ui)))}}
            if(track!=null&&track.artworkKey!=null)Box(Modifier.matchParentSize().trackArtwork(track))
        }
        CompositionLocalProvider(LocalSurfaceBackdrops provides surfaces) {
            Row(Modifier.riffGlass(RiffGlassRole.Pill,CircleShape).padding(horizontal=RiffSpace.block,vertical=RiffSpace.item),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
                RiffIcon(RiffIcons.Play,tint=RiffColors.white);RiffText("Glass",style=RiffText.rowTitle,color=RiffColors.white)
            }
        }
    }
}

@Composable internal fun OutputDeviceControls(selected:String?,devices:OutputDeviceState,dispatch:HostCommandSink) {
    SettingsCard("Audio output") {
        FlowRow(horizontalArrangement=Arrangement.spacedBy(RiffSpace.item),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
            val heard=heardOutputId(selected,null,devices.endpoints)
            RiffChip("Follow Windows default",heard==null,{dispatch(DesktopCommand.SetOutputDevice(null))})
            devices.endpoints.forEach{endpoint->RiffChip(endpoint.name+if(endpoint.isDefault)" · Windows default"else "",heard==endpoint.id,{dispatch(DesktopCommand.SetOutputDevice(endpoint.id))})}
        }
        if(selected!=null&&devices.endpoints.none{it.id==selected})RiffText(
            if(devices.enumerated)"Selected device is unavailable. Riff will wait for it when you play."else "An audio output is saved. Refresh to see available devices.",color=RiffColors.muted,maxLines=3)
        RiffButton(if(devices.loading)"Refreshing outputs…"else "Refresh audio outputs",{dispatch(DesktopCommand.RefreshOutputDevices)},emphasis=ButtonEmphasis.Secondary,enabled=!devices.loading)
        devices.error?.let{RiffText(it,color=RiffColors.muted,maxLines=3)}
    }
}

@Composable internal fun RouteOptions(resume:Boolean,mute:Boolean,dispatch:HostCommandSink){
    SettingsCard("Output behavior"){
        // Misc plan M1: one line per switch; what it does is the row's tooltip.
        RiffTooltip("The same device, within ten minutes, after Riff paused it") {
            RiffSwitchRow("Resume when the output comes back",resume,{dispatch(DesktopCommand.SetRouteOptions(it,mute))})
        }
        RiffTooltip("Muting Windows pauses; unmuting resumes") {
            RiffSwitchRow("Pause on mute",mute,{dispatch(DesktopCommand.SetRouteOptions(resume,it))})
        }
    }
}

/** Shared actual controls for playback settings and headless gallery verification. */
@Composable internal fun SilenceOptions(skipAll:Boolean,skipEnd:Boolean,dispatch:HostCommandSink){
    Column(verticalArrangement=Arrangement.spacedBy(RiffSpace.block)){AllSilenceCard(skipAll,dispatch);EndSilenceCard(skipEnd,dispatch)}
}
@Composable internal fun AllSilenceCard(skipAll:Boolean,dispatch:HostCommandSink)=SettingsCard("All silence"){
    RiffSwitchRow("Skip all silence",skipAll,{dispatch(DesktopCommand.SetSkipAllSilence(it))})
}
@Composable internal fun EndSilenceCard(skipEnd:Boolean,dispatch:HostCommandSink)=SettingsCard("End silence"){
    RiffSwitchRow("Skip silence at the end of songs",skipEnd,{dispatch(DesktopCommand.SetSkipEndSilence(it))})
}

@Composable private fun StreamingSettingsCard(state:DesktopSettings,dispatch:HostCommandSink,modifier:Modifier=Modifier) {
    val qualities=listOf(StreamQuality.Low,StreamQuality.Medium,StreamQuality.High)
    SettingsCard("Streaming",modifier) {
        fun change(unmetered:StreamQuality=state.unmeteredQuality,metered:StreamQuality=state.meteredQuality,saver:Boolean=state.dataSaver,cache:Long=state.cacheSizeBytes){
            dispatch(DesktopCommand.SetStreamingPolicy(DesktopStreamingPolicy(unmetered,metered,saver,cache)))
        }
        RiffSlider(
            label="Unmetered networks",
            value=qualities.indexOf(state.unmeteredQuality).coerceAtLeast(0).toFloat(),
            range=0f..qualities.lastIndex.toFloat(),
            onChange={idx->val next=qualities[itIndex(idx,qualities.lastIndex)];if(next!=state.unmeteredQuality)change(unmetered=next)},
            modifier=Modifier.fillMaxWidth().testTag("settings_unmetered"),
            step=1f,
            snap={kotlin.math.round(it)},
            valueText={qualities[itIndex(it,qualities.lastIndex)].name},
        )
        RiffSlider(
            label="Metered networks",
            value=qualities.indexOf(state.meteredQuality).coerceAtLeast(0).toFloat(),
            range=0f..qualities.lastIndex.toFloat(),
            onChange={idx->val next=qualities[itIndex(idx,qualities.lastIndex)];if(next!=state.meteredQuality)change(metered=next)},
            modifier=Modifier.fillMaxWidth().testTag("settings_metered"),
            step=1f,
            snap={kotlin.math.round(it)},
            valueText={qualities[itIndex(it,qualities.lastIndex)].name},
        )
        RiffSwitchRow("Data saver",state.dataSaver,{change(saver=it)})
    }
}
