package com.musicglass.desktop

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
    Lyrics("Lyrics", "Blur and translation", SettingsSection.Appearance, RiffSettingsHome.lyrics),
    Downloads("Downloads & data", "Storage, transfers and streaming", SettingsSection.DataTransfer, RiffSettingsHome.downloads),
    Library("Library & privacy", "History, search and blocked songs", SettingsSection.Privacy, RiffSettingsHome.library),
    About("About", "Build, diagnostics and what's new", SettingsSection.About, RiffSettingsHome.about),
}

internal data class SettingsTerm(val name: String, val tile: SettingsTile)

/** The terms the search finds, mapped to the tile that holds them. */
internal val settingsTerms = listOf(
    SettingsTerm("Glass strength", SettingsTile.Look), SettingsTerm("Frosted glass", SettingsTile.Look),
    SettingsTerm("Accent colour", SettingsTile.Look), SettingsTerm("Reduce motion", SettingsTile.Look),
    SettingsTerm("Motion pace", SettingsTile.Look), SettingsTerm("Visualizer", SettingsTile.Look),
    SettingsTerm("Output device", SettingsTile.Sound), SettingsTerm("Equalizer", SettingsTile.Sound),
    SettingsTerm("Volume boost", SettingsTile.Sound), SettingsTerm("Normalization", SettingsTile.Sound),
    SettingsTerm("Blur other lyric lines", SettingsTile.Lyrics), SettingsTerm("Lyrics translation", SettingsTile.Lyrics),
    SettingsTerm("Downloads folder", SettingsTile.Downloads), SettingsTerm("Stream quality", SettingsTile.Downloads),
    SettingsTerm("Data saver", SettingsTile.Downloads), SettingsTerm("Stream cache", SettingsTile.Downloads),
    SettingsTerm("Listening history", SettingsTile.Library), SettingsTerm("Blocked songs", SettingsTile.Library),
    SettingsTerm("Search suggestions", SettingsTile.Library), SettingsTerm("Close to tray", SettingsTile.About),
    SettingsTerm("Global shortcuts", SettingsTile.About), SettingsTerm("Diagnostics", SettingsTile.About),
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
    val section = open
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

@Composable
private fun SettingsHome(state: DesktopSettings, dispatch: HostCommandSink, account: AccountState,
    moods: List<HomeMood>, mood: HomeMood?, onSection: (SettingsSection) -> Unit, modifier: Modifier) {
    var query by remember { mutableStateOf("") }
    var moodsOpen by remember { mutableStateOf(false) }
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
                    modifier = Modifier.fillMaxWidth().testTag("settings_search"))
            }
        }
        item(key = "settings-account") {
            Box(Modifier.fillMaxWidth().height(RiffSettingsHome.accountRow).riseIn(2).testTag("settings_account_row")
                .clip(RoundedCornerShape(RiffRadius.card)).riffGlass(RiffGlassRole.Card, RoundedCornerShape(RiffRadius.card))
                .riffClickable(role = Role.Button, label = "Account settings") {
                    dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account))
                }.padding(horizontal = RiffSpace.block), contentAlignment = Alignment.CenterStart) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                    Box(Modifier.size(RiffDesktop.iconTarget).clip(CircleShape).background(RiffColors.pink),
                        contentAlignment = Alignment.Center) { RiffIcon(RiffIcons.Account, tint = RiffColors.white) }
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
                    RiffText(mood?.title ?: "All", style = RiffText.subtitle, color = RiffColors.muted)
                    val rotation by animateFloatAsState(if (moodsOpen) 180f else 0f,
                        GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "moods chevron")
                    Box(Modifier.graphicsLayer { rotationZ = rotation }) {
                        RiffIcon(RiffIcons.ArrowDown, tint = RiffColors.muted)
                    }
                }
                AnimatedVisibility(moodsOpen, enter = fadeIn() + scaleIn(initialScale = .96f)) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = RiffSpace.block).padding(bottom = RiffSpace.block),
                        verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                        if (moods.isEmpty()) RiffText("No moods from YouTube Music yet.", color = RiffColors.muted)
                        else RiffChipGroup(listOf("All") + moods.map { it.title },
                            if (mood == null) 0 else moods.indexOf(mood).coerceAtLeast(0) + 1,
                            onSelect = { index ->
                                dispatch(DesktopCommand.SelectHomeMood(if (index == 0) null else moods.getOrNull(index - 1)))
                            })
                        RiffText("Keep what's set now as a mood", color = RiffColors.pink,
                            modifier = Modifier.riffClickable(role = Role.Button, label = "Keep what's set now as a mood") {
                                dispatch(DesktopCommand.SetMoodFilters(true))
                            })
                    }
                }
            }
        }
        items((tiles.size + 2) / 3) { row ->
            Row(Modifier.fillMaxWidth().riseIn(4 + row), horizontalArrangement = Arrangement.spacedBy(RiffSettingsHome.tileGap)) {
                repeat(3) { column ->
                    val tile = tiles.getOrNull(row * 3 + column)
                    Box(Modifier.weight(1f)) {
                        if (tile != null) SettingsTileCard(tile, onSection)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTileCard(tile: SettingsTile, onOpen: (SettingsSection) -> Unit) {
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
                RiffText(tile.summary, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
            }
        }
    }
}
