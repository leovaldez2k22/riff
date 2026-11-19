@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.musicglass.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction

/** R4.19: the six sections on Settings' opening page, in the phone's order. */
internal enum class SettingsTile(val label: String, val summary: String, val section: SettingsSection, val color: Color) {
    Sound("Sound", "Output, equalizer and volume", SettingsSection.Sound, RiffSettingsHome.sound),
    Look("Look & feel", "Glass strength, accent and motion", SettingsSection.Appearance, RiffSettingsHome.look),
    Lyrics("Lyrics", "Blur and translation", SettingsSection.Lyrics, RiffSettingsHome.lyrics),
    Downloads("Downloads & data", "Storage, transfers and streaming", SettingsSection.Downloads, RiffSettingsHome.downloads),
    Library("Library & privacy", "History, search and blocked songs", SettingsSection.Privacy, RiffSettingsHome.library),
    About("About", "Build, diagnostics and what's new", SettingsSection.About, RiffSettingsHome.about),
}

internal data class SettingsTerm(val name: String, val tile: SettingsTile)

/** The terms the search finds, mapped to the tile that holds them. */
internal val settingsTerms = listOf(
    SettingsTerm("Glass strength", SettingsTile.Look), SettingsTerm("Frosted glass", SettingsTile.Look),
    SettingsTerm("Accent colour", SettingsTile.Look), SettingsTerm("Reduce motion", SettingsTile.Look),
    SettingsTerm("Motion pace", SettingsTile.Look), SettingsTerm("Visualizer", SettingsTile.Look),
    SettingsTerm("Output device", SettingsTile.Sound), SettingsTerm("Crossfade", SettingsTile.Sound),
    SettingsTerm("Playback speed", SettingsTile.Sound), SettingsTerm("Sleep timer", SettingsTile.Sound),
    SettingsTerm("Skip silence", SettingsTile.Sound), SettingsTerm("Equalizer", SettingsTile.Sound),
    SettingsTerm("Volume boost", SettingsTile.Sound), SettingsTerm("Normalization", SettingsTile.Sound),
    SettingsTerm("Blur other lyric lines", SettingsTile.Lyrics), SettingsTerm("Lyrics translation", SettingsTile.Lyrics),
    SettingsTerm("Downloads folder", SettingsTile.Downloads), SettingsTerm("Stream quality", SettingsTile.Downloads),
    SettingsTerm("Data saver", SettingsTile.Downloads), SettingsTerm("Stream cache", SettingsTile.Downloads),
    SettingsTerm("Listening history", SettingsTile.Library), SettingsTerm("Blocked songs", SettingsTile.Library),
    SettingsTerm("Search suggestions", SettingsTile.Library), SettingsTerm("Close to tray", SettingsTile.About),
    SettingsTerm("Always on top", SettingsTile.About), SettingsTerm("Global shortcuts", SettingsTile.About), SettingsTerm("Diagnostics", SettingsTile.About),
)

/**
 * Recovery R4.19 (vision 4.3): Settings opens as search, the thick account row, the thin expanding Moods row and six
 * tinted 3 x 2 tiles. A section opens the existing setting controls with the phone's transitions and a Back chevron;
 * no setting was removed.
 */
@Composable
internal fun SettingsPage(state: DesktopSettings, dispatch: HostCommandSink, account: AccountState,
    moods: List<HomeMood> = emptyList(), mood: HomeMood? = null, modifier: Modifier = Modifier,
    outputDevices: OutputDeviceState = OutputDeviceState(), transfer: DataTransferState = DataTransferState(),
    neverPlay: List<com.musicglass.data.NeverPlayEntry> = emptyList(), neverPlayToken: AccountToken? = null,
    scrobbling: ScrobblingState = ScrobblingState()) {
    var open by remember { mutableStateOf<SettingsSection?>(null) }
    val policy=LocalMotionPolicy.current
    AnimatedContent(targetState=open,transitionSpec={RiffTransitions.settings(targetState!=null,policy)},label="settings section") { section->
    if (section != null) {
        Column(modifier.fillMaxSize().padding(horizontal = RiffSpace.screenEdge, vertical = RiffSpace.screenEdge),
            verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            RiffLink("\u2039 Settings", { open = null })
            Box(Modifier.weight(1f)) {
                SettingsStage(state, dispatch, Modifier.fillMaxSize(), outputDevices, transfer, neverPlay,
                    neverPlayToken, scrobbling, section, embedded = true)
            }
        }
    } else SettingsHome(state, dispatch, account, moods, mood, { open = it }, modifier)
    }
}

@Composable
private fun SettingsHome(state: DesktopSettings, dispatch: HostCommandSink, account: AccountState,
    moods: List<HomeMood>, mood: HomeMood?, onSection: (SettingsSection) -> Unit, modifier: Modifier) {
    var query by remember { mutableStateOf("") }
    var moodsOpen by remember { mutableStateOf(false) }
    var keepingMood by remember { mutableStateOf(false) }
    val soundMoods=desktopSoundMoods+state.savedSoundMoods
    val activeMood=activeSoundMood(state)
    val tiles = remember(query) {
        if (query.isBlank()) SettingsTile.entries
        else SettingsTile.entries.filter { tile ->
            tile.label.contains(query, true) || settingsTerms.any {
                it.tile == tile && it.name.contains(query, true)
            }
        }
    }
    RiffLazyColumn(modifier.fillMaxSize().padding(horizontal = RiffSpace.screenEdge, vertical = RiffSpace.screenEdge),
        verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        item(key = "settings-title") { RiffText("Settings", style = RiffPage.title, modifier = Modifier.riseIn(0)) }
        item(key = "settings-search") {
            Box(Modifier.fillMaxWidth().riseIn(1).height(RiffDesktop.iconTarget)
                .clip(RoundedCornerShape(RiffRadius.pill)).riffGlass(RiffGlassRole.Field, RoundedCornerShape(RiffRadius.pill))
                .padding(horizontal = RiffDesktop.rowInset), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) RiffText("Search settings", style = RiffText.subtitle, color = RiffColors.muted)
                BasicTextField(query, { query = it }, singleLine = true,
                    textStyle = RiffText.subtitle.copy(color = RiffColors.white), cursorBrush = SolidColor(RiffColors.pink),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth().testTag("settings_search").semantics { contentDescription = "Search settings" })
            }
        }
        item(key = "settings-account") {
            Box(Modifier.fillMaxWidth().height(RiffSettingsHome.accountRow).riseIn(2).testTag("settings_account_row")
                .clip(RoundedCornerShape(RiffRadius.card)).riffGlass(RiffGlassRole.Card, RoundedCornerShape(RiffRadius.card))
                .riffClickable(role = Role.Button, label = "Account settings") {
                    dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))
                }.padding(horizontal = RiffSpace.block), contentAlignment = Alignment.CenterStart) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    AccountPortrait(account,Modifier.size(RiffDesktop.iconTarget))
                    Column(Modifier.weight(1f)) {
                        RiffText(accountSummary(account), style = RiffText.rowTitle)
                        RiffText(if (account is AccountState.SignedIn) "YouTube Music account connected" else "Not signed in",
                            style = RiffText.subtitle, color = RiffColors.muted)
                    }
                    RiffIcon(RiffIcons.ChevronRight, tint = RiffColors.muted)
                }
            }
        }
        item(key = "settings-moods") {
            Column(Modifier.fillMaxWidth().riseIn(3).animateContentSize(GlassMotion.settle(LocalMotionPolicy.current))
                .clip(RoundedCornerShape(RiffRadius.card)).riffGlass(RiffGlassRole.Card, RoundedCornerShape(RiffRadius.card))) {
                Row(Modifier.fillMaxWidth().height(RiffSettingsHome.moodsRow).testTag("settings_moods_row")
                    .riffClickable(role = Role.Button, label = "Moods") { moodsOpen = !moodsOpen }
                    .padding(horizontal = RiffSpace.block), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    RiffIcon(RiffIcons.Encore, tint = RiffColors.pink)
                    RiffText("Moods", style = RiffText.rowTitle, modifier = Modifier.weight(1f))
                    RiffText(activeMood?.name ?: "Custom", style = RiffText.subtitle, color = RiffColors.muted)
                    val rotation by animateFloatAsState(if (moodsOpen) 180f else 0f,
                        GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "moods chevron")
                    Box(Modifier.graphicsLayer { rotationZ = rotation }) {
                        RiffIcon(RiffIcons.ArrowDown, tint = RiffColors.muted)
                    }
                }
                AnimatedVisibility(moodsOpen, enter = fadeIn(GlassMotion.timed(GlassMotion.selectionMs,LocalMotionPolicy.current)) + scaleIn(GlassMotion.pop(LocalMotionPolicy.current),initialScale = .96f)) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = RiffSpace.block).padding(bottom = RiffSpace.block),
                        verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        FlowRow(horizontalArrangement=Arrangement.spacedBy(RiffSpace.tight),verticalArrangement=Arrangement.spacedBy(RiffSpace.tight)) {
                            soundMoods.forEach { value->RiffChip(value.name,activeMood==value,
                                {dispatch(DesktopCommand.ApplySoundMood(value))}) }
                        }
                        RiffLink("Keep what's set now as a mood",{keepingMood=true})
                        state.savedSoundMoods.forEach { saved->
                            RiffLink("Remove ${saved.name}",{dispatch(DesktopCommand.RemoveSoundMood(saved.name))})
                        }
                    }
                }
            }
        }
        item(key="settings-tiles") { BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns=if(maxWidth>=RiffRevamp.bentoBreak)3 else if(maxWidth>=RiffDesktop.tableDurationWidth*5)2 else 1
        Column(verticalArrangement=Arrangement.spacedBy(RiffSettingsHome.tileGap)) {
        repeat((tiles.size+columns-1)/columns) { row ->
            Row(Modifier.fillMaxWidth().riseIn(4 + row), horizontalArrangement = Arrangement.spacedBy(RiffSettingsHome.tileGap)) {
                repeat(columns) { column ->
                    val tile = tiles.getOrNull(row * columns + column)
                    Box(Modifier.weight(1f)) {
                        if (tile != null) SettingsTileCard(tile, state, onSection)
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

@Composable
private fun SettingsTileCard(tile: SettingsTile, state:DesktopSettings, onOpen: (SettingsSection) -> Unit) {
    Box(Modifier.fillMaxWidth().height(RiffSettingsHome.tileMin).testTag("settings_tile:${tile.label}")
        .clip(RoundedCornerShape(RiffRadius.card))
        .riffGlass(RiffGlassRole.Card, RoundedCornerShape(RiffRadius.card))
        .riffClickable(role = Role.Button, label = tile.label) { onOpen(tile.section) }) {
        // The tint sits above the glass surface; icon and words sit above the tint.
        Box(Modifier.matchParentSize().background(tile.color.copy(alpha = RiffSettingsHome.tileTint)))
        Column(Modifier.fillMaxSize().padding(RiffSpace.block), verticalArrangement = Arrangement.SpaceBetween) {
            RiffIcon(if (tile == SettingsTile.Sound) RiffIcons.Volume else if (tile == SettingsTile.About) RiffIcons.Settings
            else if (tile == SettingsTile.Downloads) RiffIcons.Download else RiffIcons.Library, tint = tile.color,
                modifier = Modifier.size(RiffSettingsHome.icon))
            Column {
                RiffText(tile.label, style = RiffText.rowTitle)
                RiffText(settingsTileSummary(tile,state), style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
            }
        }
    }
}

internal fun settingsTileSummary(tile:SettingsTile,state:DesktopSettings):String=when(tile) {
    SettingsTile.Sound->"${if(state.crossfadeEnabled)state.blendMode.name else "No blend"} · ${if(state.normalizationEnabled)"Even loudness"else "Output & equalizer"}"
    SettingsTile.Look->"Glass ${(state.glassIntensity*100).toInt()}% · ${if(state.frostedGlass)"Frosted"else "Clear"}"
    SettingsTile.Lyrics->"${if(state.lyricsBlur)"Blur on"else "Blur off"} · Translation ${if(state.lyricsTranslation)"on"else "off"}"
    SettingsTile.Downloads->"${if(state.dataSaver)"Data saver on"else "Data saver off"} · Whole songs load ahead"
    SettingsTile.Library->"History, Never play & scrobbling"
    SettingsTile.About->"Window, shortcuts & diagnostics"
}
