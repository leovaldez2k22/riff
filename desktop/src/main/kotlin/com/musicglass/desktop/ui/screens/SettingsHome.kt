@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.musicglass.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction

/** PLAN.md Task 13.17 (phone Phase S, 0.40.0): the eight sections on Settings' opening page, in the phone's order. */
internal enum class SettingsTile(val label: String, val summary: String, val section: SettingsSection, val color: Color,
    val short: String = label) {
    Sound("Sound", "Output, equalizer and volume", SettingsSection.Sound, RiffSettingsHome.sound),
    Playback("Playback", "Transitions, speed, sleep and silence", SettingsSection.Playback, RiffSettingsHome.playback),
    Devices("Devices", "Wi-Fi sync, pair a phone and output resume", SettingsSection.WifiSync, RiffSettingsHome.devices),
    Look("Look & feel", "Glass strength, accent and motion", SettingsSection.Appearance, RiffSettingsHome.look, "Look"),
    Lyrics("Lyrics", "Blur and translation", SettingsSection.Lyrics, RiffSettingsHome.lyrics),
    Downloads("Downloads & data", "Storage, transfers and streaming", SettingsSection.Downloads, RiffSettingsHome.downloads, "Downloads"),
    Library("Library & privacy", "History, search and blocked songs", SettingsSection.Privacy, RiffSettingsHome.library, "Privacy"),
    About("About", "Build, diagnostics and what's new", SettingsSection.About, RiffSettingsHome.about),
}

internal data class SettingsTerm(val name: String, val tile: SettingsTile)

/** The terms the search finds, mapped to the tile that holds them (Task 13.17: Playback and Devices moves). */
internal val settingsTerms = listOf(
    SettingsTerm("Glass quality", SettingsTile.Look),
    SettingsTerm("Glass strength", SettingsTile.Look),
    SettingsTerm("Accent colour", SettingsTile.Look), SettingsTerm("App icon", SettingsTile.Look),
    SettingsTerm("Reduce motion", SettingsTile.Look),
    SettingsTerm("Motion pace", SettingsTile.Look), SettingsTerm("Visualizer", SettingsTile.Look),
    SettingsTerm("Output device", SettingsTile.Sound), SettingsTerm("Equalizer", SettingsTile.Sound),
    SettingsTerm("Volume boost", SettingsTile.Sound), SettingsTerm("Normalization", SettingsTile.Sound),
    SettingsTerm("Night mode", SettingsTile.Sound), SettingsTerm("Vocal clarity", SettingsTile.Sound),
    SettingsTerm("3D sound", SettingsTile.Sound),
    SettingsTerm("Crossfade", SettingsTile.Playback), SettingsTerm("Automix", SettingsTile.Playback),
    SettingsTerm("Analyse ahead", SettingsTile.Playback),
    SettingsTerm("Playback speed", SettingsTile.Playback), SettingsTerm("Sleep timer", SettingsTile.Playback),
    SettingsTerm("Skip silence", SettingsTile.Playback), SettingsTerm("Sleep queue", SettingsTile.Playback),
    SettingsTerm("Pause on mute", SettingsTile.Playback),
    SettingsTerm("Wi-Fi sync", SettingsTile.Devices), SettingsTerm("Pair a phone", SettingsTile.Devices),
    SettingsTerm("Resume when the output comes back", SettingsTile.Devices),
    SettingsTerm("Blur other lyric lines", SettingsTile.Lyrics), SettingsTerm("Lyric line in player", SettingsTile.Lyrics),
    SettingsTerm("Lyrics translation", SettingsTile.Lyrics),
    SettingsTerm("Downloads folder", SettingsTile.Downloads), SettingsTerm("Stream quality", SettingsTile.Downloads),
    SettingsTerm("Data saver", SettingsTile.Downloads), SettingsTerm("Stream cache", SettingsTile.Downloads),
    SettingsTerm("Listening history", SettingsTile.Library), SettingsTerm("Blocked songs", SettingsTile.Library),
    SettingsTerm("Search suggestions", SettingsTile.Library), SettingsTerm("Close to tray", SettingsTile.About),
    SettingsTerm("Always on top", SettingsTile.About), SettingsTerm("Global shortcuts", SettingsTile.About),
    SettingsTerm("Audio format line", SettingsTile.About), SettingsTerm("Stats for nerds", SettingsTile.About),
    SettingsTerm("Diagnostics", SettingsTile.About),
)

/**
 * Recovery R4.19 (vision 4.3), rebuilt on the owner's Settings markup of 21 November 2026: the window's full width with
 * search beside the title; a slim account row with Manage account; the sound moods inline as chips with Keep current;
 * six tiles each with its own icon in a tinted badge; typing lists the matching settings themselves; and a section opens
 * under one header row - back, its title and chips to the other sections. No setting was removed.
 */
@Composable
internal fun SettingsPage(state: DesktopSettings, dispatch: HostCommandSink, account: AccountState,
    moods: List<HomeMood> = emptyList(), mood: HomeMood? = null, modifier: Modifier = Modifier,
    outputDevices: OutputDeviceState = OutputDeviceState(), transfer: DataTransferState = DataTransferState(),
    neverPlay: List<com.musicglass.data.NeverPlayEntry> = emptyList(), neverPlayToken: AccountToken? = null,
    scrobbling: ScrobblingState = ScrobblingState(),
    wifiSync: com.musicglass.desktop.sync.WifiSyncUiState = com.musicglass.desktop.sync.WifiSyncUiState(),
    section: SettingsSection? = null) {
    val openSection: (SettingsSection?) -> Unit = { dispatch(DesktopCommand.SetSettingsSection(it)) }
    val policy=LocalMotionPolicy.current
    val pageEnd = RiffSpace.screenEdge + RiffHome.pageEnd
    AnimatedContent(targetState=section,transitionSpec={RiffTransitions.settings(targetState!=null,policy)},label="settings section") { section->
    if (section != null) {
        // Combined (A+B+C) Settings layout: persistent left category rail on wide windows + Back button,
        // compact top chip switcher on narrow windows.
        BoxWithConstraints(modifier.fillMaxSize().padding(start = RiffSpace.screenEdge, end = pageEnd, top = RiffSpace.screenEdge)) {
            val useRail = maxWidth >= RiffSettingsRail.breakpoint
            if (useRail) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(RiffSettingsRail.contentGap)) {
                    SettingsInspectorRail(section, account, openSection, { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account)) })
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                            RiffText(settingsTileFor(section)?.label ?: section.label, style = RiffPage.title, modifier = Modifier.weight(1f).testTag("settings_section_title"))
                        }
                        Box(Modifier.weight(1f)) {
                            key(section) {
                                SettingsStage(state, dispatch, Modifier.fillMaxSize(), outputDevices, transfer, neverPlay,
                                    neverPlayToken, scrobbling, section, embedded = true, wifiSync = wifiSync, onSection = openSection)
                            }
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        Box(Modifier.size(RiffHome.arrow).riffGlass(RiffGlassRole.Pill, CircleShape, tint = RiffColors.white.copy(alpha = RiffHome.softFill))
                            .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Back to Settings") { openSection(null) }
                            .semantics { contentDescription = "Back to Settings" }, contentAlignment = Alignment.Center) {
                            RiffIcon(RiffIcons.ChevronLeft, tint = RiffColors.white)
                        }
                        RiffText(settingsTileFor(section)?.label ?: section.label, style = RiffPage.title, modifier = Modifier.weight(1f))
                        val shown = SettingsTile.entries
                        RiffChipGroup(shown.map { it.short }, shown.indexOfFirst { it.section == section }.coerceAtLeast(0),
                            onSelect = { openSection(shown[it].section) }, soft = true)
                    }
                    Box(Modifier.weight(1f)) {
                        key(section) {
                            SettingsStage(state, dispatch, Modifier.fillMaxSize(), outputDevices, transfer, neverPlay,
                                neverPlayToken, scrobbling, section, embedded = true, wifiSync = wifiSync, onSection = openSection)
                        }
                    }
                }
            }
        }
    } else SettingsHome(state, dispatch, account, moods, mood, wifiSync, openSection, modifier)
    }
}

/** The tile a section belongs to, for its header's title. */
private fun settingsTileFor(section: SettingsSection) = SettingsTile.entries.firstOrNull { it.section == section }

/** Change 4 & Task 13.17: each of the eight tiles has its own distinct icon. */
internal fun settingsTileIcon(tile: SettingsTile) = when (tile) {
    SettingsTile.Sound -> RiffIcons.Volume
    SettingsTile.Playback -> RiffIcons.Shuffle
    SettingsTile.Devices -> RiffIcons.Phone
    SettingsTile.Look -> RiffIcons.Palette
    SettingsTile.Lyrics -> RiffIcons.Lyrics
    SettingsTile.Downloads -> RiffIcons.Download
    SettingsTile.Library -> RiffIcons.Lock
    SettingsTile.About -> RiffIcons.Info
}

@Composable
private fun SettingsHome(state: DesktopSettings, dispatch: HostCommandSink, account: AccountState,
    moods: List<HomeMood>, mood: HomeMood?, wifiSync: com.musicglass.desktop.sync.WifiSyncUiState,
    onSection: (SettingsSection) -> Unit, modifier: Modifier) {
    var query by remember { mutableStateOf("") }
    var keepingMood by remember { mutableStateOf(false) }
    val soundMoods=desktopSoundMoods+state.savedSoundMoods
    val activeMood=activeSoundMood(state)
    val matches = remember(query) {
        if (query.isBlank()) emptyList()
        else SettingsTile.entries.filter { it.label.contains(query, true) }.map { SettingsTerm(it.label, it) } +
            settingsTerms.filter { it.name.contains(query, true) }
    }
    val pageEnd = RiffSpace.screenEdge + RiffHome.pageEnd
    RiffLazyColumn(modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = RiffSpace.screenEdge, end = pageEnd, top = RiffSpace.screenEdge,
            bottom = RiffPlayerBar.clearance),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
        item(key = "settings-title") {
            // Change 1: the window's full width, search beside the title.
            Row(Modifier.fillMaxWidth().riseIn(0), verticalAlignment = Alignment.CenterVertically) {
                RiffText("Settings", style = RiffPage.title, modifier = Modifier.weight(1f))
                Row(Modifier.width(RiffCollection.searchWidth).height(RiffDesktop.iconTarget)
                    .clip(RoundedCornerShape(RiffRadius.pill)).riffGlass(RiffGlassRole.Field, RoundedCornerShape(RiffRadius.pill))
                    .padding(horizontal = RiffDesktop.rowInset), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                    RiffIcon(RiffIcons.Search, tint = RiffColors.muted, modifier = Modifier.size(RiffLibrary.playGlyph))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) RiffText("Search settings", style = RiffText.subtitle, color = RiffColors.muted)
                        BasicTextField(query, { query = it }, singleLine = true,
                            textStyle = RiffText.subtitle.copy(color = RiffColors.white), cursorBrush = SolidColor(LocalAccent.current),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            modifier = Modifier.fillMaxWidth().testTag("settings_search").semantics { contentDescription = "Search settings" })
                    }
                }
            }
        }
        if (query.isNotBlank()) {
            // Change 5: the matching settings themselves, each opening its section.
            if (matches.isEmpty()) item(key = "settings-none") {
                RiffText("No setting matches “$query”.", color = RiffColors.muted)
            }
            items(matches, key = { "result:" + it.name }) { term -> SettingsResultRow(term) { onSection(term.tile.section) } }
            return@RiffLazyColumn
        }
        item(key = "settings-account") {
            // Change 2: a slimmer row with a bigger portrait and a Manage account pill.
            Row(Modifier.fillMaxWidth().height(RiffSettingsHome.accountRow).riseIn(1).testTag("settings_account_row")
                .clip(RoundedCornerShape(RiffRadius.card)).background(RiffColors.white.copy(alpha = RiffOpacity.hover))
                .riffClickable(role = Role.Button, label = "Account settings") {
                    dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))
                }.padding(horizontal = RiffSpace.block), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                AccountPortrait(account, Modifier.size(RiffSettingsHome.portrait))
                Column(Modifier.weight(1f)) {
                    RiffText(accountSummary(account), style = RiffText.rowTitle)
                    RiffText(if (account is AccountState.SignedIn) "YouTube Music connected" else "Not signed in",
                        style = RiffText.subtitle, color = RiffColors.muted)
                }
                RiffSoftPill(if (account is AccountState.SignedIn) "Manage account" else "Account", RiffIcons.Account) {
                    dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))
                }
            }
        }
        item(key = "settings-moods") {
            // Change 3: the sound moods inline, no bar to open first.
            Column(Modifier.fillMaxWidth().riseIn(2), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                Row(Modifier.fillMaxWidth().height(RiffSettingsHome.moodsRow).testTag("settings_moods_row"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    RiffText("Sound moods", style = RiffText.rowTitle)
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                        // "Custom" only says that what is set matches no mood; it is not something to pick.
                        if (activeMood == null) RiffChip("Custom", true, {})
                        soundMoods.forEach { value -> RiffChip(value.name, activeMood == value,
                            { dispatch(DesktopCommand.ApplySoundMood(value)) }) }
                    }
                    RiffSoftPill("Keep current", RiffIcons.Add) { keepingMood = true }
                }
                if (state.savedSoundMoods.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    state.savedSoundMoods.forEach { saved ->
                        RiffLink("Remove ${saved.name}", { dispatch(DesktopCommand.RemoveSoundMood(saved.name)) })
                    }
                }
            }
        }
        item(key="settings-tiles") { BoxWithConstraints(Modifier.fillMaxWidth()) {
            // 8 tiles divide evenly at every window width (4x2 wide, 2x4 compact, 1x8 very narrow) with equalized row heights.
            val columns=if(maxWidth>=RiffRevamp.blendMax)4 else if(maxWidth>=RiffDesktop.tableDurationWidth*5)2 else 1
            val tiles = SettingsTile.entries
            Column(verticalArrangement=Arrangement.spacedBy(RiffSettingsHome.tileGap)) {
                repeat((tiles.size+columns-1)/columns) { row ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max).riseIn(3 + row), horizontalArrangement = Arrangement.spacedBy(RiffSettingsHome.tileGap)) {
                        repeat(columns) { column ->
                            val tile = tiles.getOrNull(row * columns + column)
                            Box(Modifier.weight(1f).fillMaxHeight()) {
                                if (tile != null) SettingsTileCard(tile, state, wifiSync, onSection)
                            }
                        }
                    }
                }
            }
        } }
    }
    if(keepingMood)NameDialog("Keep this mood","",{keepingMood=false}) { name->
        dispatch(DesktopCommand.KeepSoundMood(name));keepingMood=false
    }
}

/** A search result: the setting's name, the section that holds it, and the way there. */
@Composable
private fun SettingsResultRow(term: SettingsTerm, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(RiffCollection.row).clip(RoundedCornerShape(RiffRadius.artwork))
        .riffClickable(role = Role.Button, label = term.name, onClick = onOpen).padding(horizontal = RiffSpace.item)
        .testTag("settings_result:${term.name}"), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        SettingsBadge(term.tile, RiffDesktop.iconTarget)
        RiffText(term.name, style = RiffText.body)
        RiffText("· ${term.tile.label}", style = RiffText.body, color = RiffColors.muted, modifier = Modifier.weight(1f))
        RiffIcon(RiffIcons.ChevronRight, tint = RiffColors.muted)
    }
}

/** A tile's icon in a round badge of its own colour. */
@Composable
private fun SettingsBadge(tile: SettingsTile, size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(tile.color.copy(alpha = RiffOpacity.quiet)),
        contentAlignment = Alignment.Center) {
        RiffIcon(settingsTileIcon(tile), tint = tile.color, modifier = Modifier.size(RiffLibrary.playGlyph))
    }
}

@Composable
private fun SettingsTileCard(tile: SettingsTile, state:DesktopSettings, wifiSync:com.musicglass.desktop.sync.WifiSyncUiState, onOpen: (SettingsSection) -> Unit) {
    Box(Modifier.fillMaxWidth().fillMaxHeight().heightIn(min = RiffSettingsHome.tileMin).testTag("settings_tile:${tile.label}")
        .clip(RoundedCornerShape(RiffRadius.card))
        .riffGlass(RiffGlassRole.Card, RoundedCornerShape(RiffRadius.card))
        .riffClickable(role = Role.Button, label = tile.label) { onOpen(tile.section) }) {
        // The tint sits above the glass surface; icon and words sit above the tint.
        Box(Modifier.matchParentSize().background(tile.color.copy(alpha = RiffSettingsHome.tileTint)))
        // The badge added height; the tile grows to fit rather than clipping its summary.
        Column(Modifier.fillMaxWidth().padding(RiffSpace.block), verticalArrangement = Arrangement.spacedBy(RiffSettingsHome.tileGap)) {
            SettingsBadge(tile, RiffSettingsHome.badge)
            Column {
                RiffText(tile.label, style = RiffText.rowTitle)
                RiffText(settingsTileSummary(tile,state,wifiSync), style = RiffText.subtitle, color = RiffColors.muted, maxLines = 2)
            }
        }
    }
}

internal fun settingsTileSummary(tile:SettingsTile,state:DesktopSettings,wifiSync:com.musicglass.desktop.sync.WifiSyncUiState=com.musicglass.desktop.sync.WifiSyncUiState()):String=when(tile) {
    SettingsTile.Sound->"${if(state.volumeBoost)"Boost ${state.boostPercent}%"else if(state.equalizer.enabled)"Equalizer on"else "Output & equalizer"} · ${if(state.normalizationEnabled)"Even loudness"else "Volume"}"
    SettingsTile.Playback->"${if(state.crossfadeEnabled)state.blendMode.name else "No blend"} · ${if(state.skipAllSilence||state.skipEndSilence)"Skip silence on"else "Speed & sleep timer"}"
    SettingsTile.Devices->when {
        wifiSync.enabled&&wifiSync.connectedPhoneIds.isNotEmpty()->"Linked · ${counted(wifiSync.connectedPhoneIds.size,"phone")}"
        wifiSync.pairedPhones.isNotEmpty()->"${counted(wifiSync.pairedPhones.size,"phone")} paired"
        state.resumeOutput->"Resume when output returns"
        else->"Wi-Fi sync & pair a phone"
    }
    SettingsTile.Look->"Glass ${(state.glassIntensity*100).toInt()}% · ${accentDisplayName(resolvedDesktopIconPreset(state.accent,state.accentMode,state.customAccentColor))}"
    SettingsTile.Lyrics->"${if(state.lyricsBlur)"Blur on"else "Blur off"} · Translation ${if(state.lyricsTranslation)"on"else "off"}"
    SettingsTile.Downloads->"${if(state.dataSaver)"Data saver on"else "Data saver off"} · Whole songs load ahead"
    SettingsTile.Library->"History, Never play & scrobbling"
    SettingsTile.About->"Window, shortcuts & diagnostics"
}

/** Persistent sleek left Settings category rail (Design A) with Back to Overview and Account footer. */
@Composable
private fun SettingsInspectorRail(
    active: SettingsSection,
    account: AccountState,
    onSelect: (SettingsSection?) -> Unit,
    onAccount: () -> Unit,
) {
    val activeTile = settingsTileFor(active)
    Row(Modifier.width(RiffSettingsRail.width).fillMaxHeight().padding(bottom = RiffPlayerBar.clearance)) {
        Column(
            Modifier.weight(1f).fillMaxHeight().padding(end = RiffSettingsRail.dividerGap),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f).riffVerticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(RiffDesktop.microInset)) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = RiffSettingsRail.headerBottomInset),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffDesktop.cardInset),
                ) {
                    Box(
                        Modifier.size(RiffHome.arrow).riffGlass(RiffGlassRole.Pill, CircleShape, tint = RiffColors.white.copy(alpha = RiffHome.softFill))
                            .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Back to Settings") { onSelect(null) }
                            .semantics { contentDescription = "Back to Settings" },
                        contentAlignment = Alignment.Center,
                    ) {
                        RiffIcon(RiffIcons.ChevronLeft, tint = RiffColors.white)
                    }
                    RiffText("Settings", style = RiffText.sectionHeading, color = RiffColors.white)
                }
                SettingsTile.entries.forEach { tile ->
                    val selected = tile == activeTile
                    val shape = RoundedCornerShape(RiffDesktop.controlRadius)
                    Row(
                        Modifier.fillMaxWidth().clip(shape)
                            .then(
                                if (selected) Modifier.background(Color.White.copy(alpha = RiffOpacity.selectionWash), shape)
                                    .border(RiffDesktop.hairline, RiffSettingsRail.selectedRim, shape)
                                else Modifier
                            )
                            .riffClickable(focusShape = shape, role = Role.Button, label = tile.label) { onSelect(tile.section) }
                            .padding(horizontal = RiffDesktop.cardInset, vertical = RiffSettingsRail.itemVerticalInset)
                            .testTag("settings_rail:${tile.label}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffDesktop.cardInset),
                    ) {
                        RiffIcon(
                            settingsTileIcon(tile),
                            tint = if (selected) LocalAccent.current else RiffColors.muted,
                            modifier = Modifier.size(RiffSettingsRail.icon),
                        )
                        RiffText(
                            tile.short,
                            style = if (selected) RiffText.rowTitle else RiffText.body,
                            color = if (selected) RiffColors.white else RiffSettingsRail.inactiveText,
                            maxLines = 1,
                        )
                    }
                }
            }
            val accountShape = RoundedCornerShape(RiffSettingsRail.accountRadius)
            Row(
                Modifier.fillMaxWidth().padding(top = RiffDesktop.cardInset).clip(accountShape)
                    .background(RiffSettingsRail.accountFill, accountShape)
                    .border(RiffDesktop.hairline, RiffSettingsRail.divider, accountShape)
                    .riffClickable(focusShape = accountShape, role = Role.Button, label = "Account settings", onClick = onAccount)
                    .padding(horizontal = RiffDesktop.cardInset, vertical = RiffSettingsRail.accountVerticalInset),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffDesktop.cardInset),
            ) {
                AccountPortrait(account, Modifier.size(RiffSettingsRail.accountPortrait))
                Column(Modifier.weight(1f)) {
                    RiffText(
                        when (account) {
                            is AccountState.SignedIn -> account.profile.name
                            is AccountState.Expired -> account.profile?.name ?: "Account"
                            else -> "Account"
                        },
                        style = RiffText.subtitle,
                        color = RiffColors.white,
                        maxLines = 1,
                    )
                    RiffText(
                        when (account) {
                            is AccountState.SignedIn -> "YouTube Music"
                            is AccountState.Expired -> "Sign in again"
                            else -> "Guest"
                        },
                        style = RiffText.subtitle,
                        color = RiffColors.muted,
                        maxLines = 1,
                    )
                }
            }
        }
        Box(Modifier.width(RiffDesktop.hairline).fillMaxHeight().background(RiffSettingsRail.divider))
    }
}
