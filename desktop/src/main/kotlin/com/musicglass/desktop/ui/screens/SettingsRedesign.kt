@file:OptIn(
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)
package com.musicglass.desktop

import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.focusable
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import com.musicglass.desktop.automix.BlendMode
import com.musicglass.desktop.sync.WifiSyncAction
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Deterministic gallery override for `09-settings-sound`, `09-settings-playback`, `09-settings-search`. */
internal data class SettingsGalleryOverride(
    val initialQuery: String = "",
    val initialSection: SettingsTile = SettingsTile.Sound,
    val accountTitle: String? = null,
    val accountSub: String? = null,
    val accountInitial: String? = null,
    val activeMoodLabel: String? = null,
    val sectionSummaries: Map<SettingsTile, String> = emptyMap(),
    val buildLineOverride: String? = null,
    val eqSummaryOverride: String? = null,
    val eqBarsOverride: List<Float>? = null,
    val wifiSummaryOverride: String? = null,
)

internal val LocalSettingsGalleryOverride = androidx.compose.runtime.staticCompositionLocalOf<SettingsGalleryOverride?> { null }

private fun settingsRedesignColor(tile: SettingsTile, accent: Color): Color = when (tile) {
    SettingsTile.Sound -> accent
    SettingsTile.Playback -> RiffRedesignSettings.lavender
    SettingsTile.Devices -> RiffRedesignSettings.sky
    SettingsTile.Look -> RiffRedesignSettings.lavender
    SettingsTile.Lyrics -> RiffRedesignSettings.mint
    SettingsTile.Downloads -> RiffRedesignSettings.sky
    SettingsTile.Library -> RiffRedesignSettings.coral
    SettingsTile.About -> RiffRedesignSettings.stone
}

private fun settingsRedesignIcon(tile: SettingsTile): ImageVector = when (tile) {
    SettingsTile.Sound -> RiffIcons.GraphicEq
    SettingsTile.Playback -> RiffIcons.Shuffle
    SettingsTile.Devices -> RiffIcons.Phone
    SettingsTile.Look -> RiffIcons.Palette
    SettingsTile.Lyrics -> RiffIcons.SpeakerNotes
    SettingsTile.Downloads -> RiffIcons.Download
    SettingsTile.Library -> RiffIcons.Lock
    SettingsTile.About -> RiffIcons.Info
}

/** [words]: other names someone may look for it by (problem 51). */
private data class SettingsSearchEntry(val label: String, val tile: SettingsTile, val words: String = "") {
    fun answers(query: String): Boolean = "$label $words ${tile.label}".let { all -> query.split(' ').all { it.isBlank() || all.contains(it, ignoreCase = true) } }
}

private val redesignSearchEntries = listOf(
    SettingsSearchEntry("Volume booster", SettingsTile.Sound, "louder loud amplify quiet"),
    SettingsSearchEntry("Equalizer", SettingsTile.Sound, "eq bass treble mids presets tone sound headphone profile"),
    SettingsSearchEntry("Normalize volume", SettingsTile.Sound, "loudness same level replaygain"),
    SettingsSearchEntry("Boost level", SettingsTile.Sound),
    SettingsSearchEntry("Night mode", SettingsTile.Sound, "quiet late loud parts compressor dynamic range"),
    SettingsSearchEntry("Vocal clarity", SettingsTile.Sound, "voice words speech dialogue singing"),
    SettingsSearchEntry("3D sound on headphones", SettingsTile.Sound, "spatial surround binaural"),
    SettingsSearchEntry("Audio output", SettingsTile.Sound, "speaker device headphones usb exclusive bluetooth sound card"),
    SettingsSearchEntry("Blend between songs", SettingsTile.Playback, "gapless transition mix fade"),
    SettingsSearchEntry("Automix", SettingsTile.Playback, "dj transition beat mix"),
    SettingsSearchEntry("Crossfade", SettingsTile.Playback, "fade overlap transition"),
    SettingsSearchEntry("Blend length", SettingsTile.Playback, "fade seconds"),
    SettingsSearchEntry("Get downloads ready while idle", SettingsTile.Playback, "analyse automix background"),
    SettingsSearchEntry("Pause when muted", SettingsTile.Playback, "mute silent"),
    SettingsSearchEntry("Skip silence", SettingsTile.Playback, "gap quiet silent"),
    SettingsSearchEntry("Skip talking in music videos", SettingsTile.Playback, "sponsorblock intro speech talk"),
    SettingsSearchEntry("Playback speed", SettingsTile.Playback, "tempo slow fast rate pitch"),
    SettingsSearchEntry("Sleep timer", SettingsTile.Playback, "stop after minutes bedtime"),
    SettingsSearchEntry("Wi-Fi sync", SettingsTile.Devices, "phone android pair devices remote qr"),
    SettingsSearchEntry("Bluetooth resume", SettingsTile.Devices, "headphones reconnect"),
    SettingsSearchEntry("Background", SettingsTile.Look, "theme wallpaper colour color dark"),
    SettingsSearchEntry("Artwork wash", SettingsTile.Look, "theme cover colour color"),
    SettingsSearchEntry("Dark glow", SettingsTile.Look, "theme colour color"),
    SettingsSearchEntry("Gradient", SettingsTile.Look, "theme colour color"),
    SettingsSearchEntry("Accent", SettingsTile.Look, "theme colour color pink highlight"),
    SettingsSearchEntry("App icon", SettingsTile.Look, "logo design"),
    SettingsSearchEntry("Living player background", SettingsTile.Look, "moving animated colour color"),
    SettingsSearchEntry("Mood filters", SettingsTile.Look, "home photos picture"),
    SettingsSearchEntry("Animations", SettingsTile.Look, "motion reduce movement smooth speed"),
    SettingsSearchEntry("High-contrast controls", SettingsTile.Look, "accessibility contrast readable"),
    SettingsSearchEntry("Blur other lyric lines", SettingsTile.Lyrics, "words"),
    SettingsSearchEntry("Lyric line in player", SettingsTile.Lyrics, "words text"),
    SettingsSearchEntry("Lyrics translation", SettingsTile.Lyrics, "language translate romanise"),
    SettingsSearchEntry("Open lyrics", SettingsTile.Lyrics, "words"),
    SettingsSearchEntry("Downloads folder", SettingsTile.Downloads, "location storage path move offline limit space"),
    SettingsSearchEntry("Stream quality", SettingsTile.Downloads, "bitrate opus aac kbps high low"),
    SettingsSearchEntry("Unmetered networks", SettingsTile.Downloads, "quality wifi ethernet"),
    SettingsSearchEntry("Metered networks", SettingsTile.Downloads, "quality hotspot data limit mobile"),
    SettingsSearchEntry("Video quality", SettingsTile.Downloads, "resolution 1080p 720p 4k"),
    SettingsSearchEntry("Animated covers", SettingsTile.Downloads, "moving artwork video album motion"),
    SettingsSearchEntry("Storage & cache", SettingsTile.Downloads, "space disk clear free size"),
    SettingsSearchEntry("Data saver", SettingsTile.Downloads, "low data internet bandwidth"),
    SettingsSearchEntry("Import & export backup", SettingsTile.Downloads, "restore save copy move file"),
    SettingsSearchEntry("Listening history", SettingsTile.Library, "privacy delete clear forget keep days retention"),
    SettingsSearchEntry("Blocked songs", SettingsTile.Library, "never play hide hidden artist"),
    SettingsSearchEntry("Not interested", SettingsTile.Library, "hide hidden suggestions"),
    SettingsSearchEntry("Search suggestions", SettingsTile.Library, "privacy typing autocomplete"),
    SettingsSearchEntry("Scrobbling", SettingsTile.Library, "last.fm listenbrainz"),
    SettingsSearchEntry("Jellyfin", SettingsTile.Library, "server own music media home"),
    SettingsSearchEntry("Tell YouTube what I play", SettingsTile.Library, "privacy history recommendations account"),
    SettingsSearchEntry("Diagnostics", SettingsTile.About, "log report problem error support"),
    SettingsSearchEntry("Keyboard shortcuts", SettingsTile.About, "keys hotkeys"),
    SettingsSearchEntry("Stats for nerds", SettingsTile.About, "codec bitrate details"),
    SettingsSearchEntry("Audio format line", SettingsTile.About, "codec bitrate"),
    SettingsSearchEntry("Check for updates", SettingsTile.About, "new version upgrade release download"),
    SettingsSearchEntry("Close to tray", SettingsTile.About, "minimise minimize background quit exit"),
    SettingsSearchEntry("Start with Windows", SettingsTile.About, "startup boot launch autostart"),
    SettingsSearchEntry("Always on top", SettingsTile.About, "window pin"),
    SettingsSearchEntry("Global shortcuts", SettingsTile.About, "media keys hotkeys"),
)

/** Per section, the name of the setting that answers [query]: by its own name first, then by other words for it. */
internal fun settingsMatches(query: String): Map<SettingsTile, String> = if (query.isBlank()) emptyMap() else SettingsTile.entries.mapNotNull { tile ->
    val here = redesignSearchEntries.filter { it.tile == tile }
    val label = here.firstOrNull { it.label.contains(query, ignoreCase = true) }?.label ?: tile.label.takeIf { it.contains(query, ignoreCase = true) }
        ?: here.firstOrNull { it.answers(query) }?.label
    label?.let { tile to it }
}.toMap()

private fun highlightMatch(text: String, query: String, accent: Color): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(text)
    val idx = text.indexOf(query, ignoreCase = true)
    if (idx < 0) return AnnotatedString(text)
    val end = idx + query.length
    return buildAnnotatedString {
        append(text.substring(0, idx))
        withStyle(SpanStyle(background = accent.copy(alpha = RiffRedesignSettings.markBgAlpha))) {
            append(text.substring(idx, end))
        }
        append(text.substring(end))
    }
}

private fun liveSectionSummary(
    tile: SettingsTile,
    state: DesktopSettings,
    wifiSync: com.musicglass.desktop.sync.WifiSyncUiState,
    neverPlayCount: Int,
): String = when (tile) {
    SettingsTile.Sound -> when {
        state.volumeBoost -> "Boost ${state.boostPercent}%"
        state.equalizer.enabled -> state.eqPreset
        state.normalizationEnabled -> "Normalize on"
        else -> "Default"
    }
    SettingsTile.Playback -> when {
        state.crossfadeEnabled -> state.blendMode.name
        state.skipAllSilence || state.skipEndSilence -> "Skip silence"
        else -> "Off"
    }
    SettingsTile.Devices -> {
        val connected = wifiSync.pairedPhones.firstOrNull { it.id in wifiSync.connectedPhoneIds }
        when {
            connected != null -> "Linked to ${connected.name}"
            wifiSync.pairedPhones.isNotEmpty() -> counted(wifiSync.pairedPhones.size, "phone") + " paired"
            state.resumeOutput -> "Bluetooth resume on"
            else -> "Not linked"
        }
    }
    SettingsTile.Look -> "${ShellBackground.of(state.shellBackground).label} \u00b7 ${accentDisplayName(resolvedDesktopIconPreset(state.accent, state.accentMode, state.customAccentColor))}"
    SettingsTile.Lyrics -> if (state.playerLyricLine) "Line in the player" else if (state.lyricsBlur) "Blur on" else "Default"
    SettingsTile.Downloads -> if (state.dataSaver) "Data saver on" else "${state.unmeteredQuality.name} quality"
    SettingsTile.Library -> if (neverPlayCount > 0) "$neverPlayCount blocked" else "History & privacy"
    SettingsTile.About -> DesktopBuildIdentity.version()?.toString() ?: "0.51.0"
}

/** About's button and what it found: **Check now**, then **Download** once a newer version is known. */
@Composable
internal fun AboutUpdates(updates: WindowsUpdateChecker?, say: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var found by remember { mutableStateOf<DesktopUpdateNotice?>(null) }
    val newer = updates?.available
    val text = if (updates?.checking == true) "Checking\u2026" else (newer ?: found)?.let(UpdateNoticePolicy::text)
    if (text != null) RiffText(text, style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false, maxLines = 2,
        modifier = Modifier.widthIn(max = RiffDialog.width).testTag("about_update_status").semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite })
    if (newer != null) RiffButton("Download", { scope.launch { if (!openReleasePage(newer.page)) say("Windows couldn't open the download page") } },
        emphasis = ButtonEmphasis.Primary, modifier = Modifier.testTag("about_update_download"))
    else RiffButton("Check now", { scope.launch { found = updates?.checkNow() } }, emphasis = ButtonEmphasis.Secondary,
        enabled = updates != null && !updates.checking, modifier = Modifier.testTag("about_update_check"))
}

/**
 * Settings screen with phone-parity Kyant liquid glass bento tiles.
 * Left column = opening overview (account, Quick 4-up, search, Moods, 2x4 section tiles, build line).
 * Right column = ONLY the currently selected category with animated phone-style bento tiles and full settings parity.
 */
@Composable
internal fun SettingsRedesignPage(
    state: DesktopSettings,
    dispatch: HostCommandSink,
    account: AccountState,
    moods: List<HomeMood>,
    mood: HomeMood?,
    outputDevices: OutputDeviceState,
    transfer: DataTransferState,
    neverPlay: List<com.musicglass.data.NeverPlayEntry>,
    neverPlayToken: AccountToken?,
    scrobbling: ScrobblingState,
    wifiSync: com.musicglass.desktop.sync.WifiSyncUiState,
    section: SettingsSection?,
    modifier: Modifier = Modifier,
) {
    val gallery = LocalSettingsGalleryOverride.current
    val accent = LocalAccent.current
    val motion = LocalMotionPolicy.current
    val host = LocalDesktopHost.current
    val token = host?.accounts?.token?.collectAsState()?.value ?: neverPlayToken
    val hidden = collectHostSlice(emptyList<NotInterestedEntry>()) { it.notInterestedEntries }

    var query by remember(gallery?.initialQuery) { mutableStateOf(gallery?.initialQuery.orEmpty()) }
    var activeTile by remember(gallery?.initialSection, section) {
        mutableStateOf(
            gallery?.initialSection
                ?: section?.let { s -> SettingsTile.entries.firstOrNull { it.section == s } }
                ?: SettingsTile.Sound,
        )
    }
    var moodsOpen by remember { mutableStateOf(false) }
    var keepingMood by remember { mutableStateOf(false) }
    var activeDialog by remember { mutableStateOf<String?>(null) }

    val trimmedQuery = query.trim()
    val searching = trimmedQuery.isNotEmpty()
    val matchedByTile = remember(trimmedQuery) { settingsMatches(trimmedQuery) }
    LaunchedEffect(trimmedQuery, matchedByTile) {
        if (trimmedQuery.isNotEmpty()) {
            val firstTile = matchedByTile.keys.firstOrNull()
            if (firstTile != null) {
                activeTile = firstTile
            }
        }
    }

    val soundMoods = remember(state.savedSoundMoods) { desktopSoundMoods + state.savedSoundMoods }
    val activeSoundMood = activeSoundMood(state)
    val moodSubtitle = gallery?.activeMoodLabel
        ?: activeSoundMood?.let { "Mood on: ${it.name}" }
        ?: "Pick a sound mood"
    val buildLine = gallery?.buildLineOverride ?: run {
        val ver = DesktopBuildIdentity.version()?.toString() ?: "0.51.0"
        "${DesktopBuildIdentity.displayName} $ver \u00b7 ${DesktopBuildIdentity.platformName}"
    }

    fun selectTile(tile: SettingsTile) {
        activeTile = tile
        dispatch(DesktopCommand.SetSettingsSection(tile.section))
    }

    @Composable
    fun LeftOpeningColumn(colModifier: Modifier) {
        Column(colModifier.testTag("settings_left_column")) {
            // 1. Title
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = RiffRedesignSettings.titleTop)
                    .height(RiffRedesignSettings.titleHeight),
                contentAlignment = Alignment.CenterStart,
            ) {
                RiffText(
                    "Settings",
                    style = RiffRedesignSettings.pageTitleStyle,
                    color = RiffColors.white,
                    tracked = false,
                    modifier = Modifier.semantics { heading() },
                )
            }

            // 2. Account card
            val acctName = gallery?.accountTitle ?: when (account) {
                is AccountState.SignedIn -> account.profile.name.ifBlank { "Your account" }
                is AccountState.Expired -> account.profile?.name ?: "Your account"
                else -> "Your account"
            }
            val acctHelp = gallery?.accountSub ?: when (account) {
                is AccountState.SignedIn -> "Manage account"
                is AccountState.Expired -> "Sign in again"
                else -> "Manage account"
            }
            SettingsGlassTile(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = RiffRedesignSettings.acctTop)
                    .testTag("settings_account_row"),
                onClick = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Account)) },
                semanticLabel = "Manage account",
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.acctGap),
                ) {
                    val initial = gallery?.accountInitial
                        ?: (account as? AccountState.SignedIn)?.profile?.name?.firstOrNull()?.uppercaseChar()?.toString()
                        ?: "R"
                    Box(
                        Modifier
                            .size(RiffRedesignSettings.acctAvatar)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(listOf(accent, RiffRedesignSettings.coral)),
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        RiffText(
                            initial,
                            style = RiffRedesignSettings.tileTitleStyle.copy(fontWeight = FontWeight.Bold),
                            color = RiffColors.white,
                            tracked = false,
                        )
                    }
                    Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                        RiffText(acctName, style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                        Spacer(Modifier.height(RiffRedesignSettings.helpTop))
                        RiffText(acctHelp, style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
                    }
                    RiffIcon(RiffIcons.ChevronRight, tint = RiffColors.muted, modifier = Modifier.size(RiffRedesignSettings.chevSize))
                }
            }

            // 3. QUICK 4-up switches
            RiffText(
                text = "QUICK",
                style = RiffRedesignSettings.eyebrowStyle,
                color = RiffColors.muted,
                tracked = false,
                modifier = Modifier.padding(
                    start = RiffRedesignSettings.hdPadX,
                    top = RiffRedesignSettings.hdTop,
                    bottom = RiffRedesignSettings.hdBottom,
                ),
            )
            val automixOn = state.crossfadeEnabled && state.blendMode == BlendMode.Automix
            Row(
                Modifier.fillMaxWidth().testTag("settings_quick_row"),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.bentoGap),
            ) {
                SettingsQuickButton(
                    label = "Automix",
                    icon = RiffIcons.ShuffleOn,
                    on = automixOn,
                    modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                ) {
                    if (automixOn) {
                        dispatch(DesktopCommand.SetBlend(state.blendMode, state.blendLengthMs, false))
                    } else {
                        dispatch(DesktopCommand.SetBlend(BlendMode.Automix, state.blendLengthMs, true))
                    }
                }
                SettingsQuickButton(
                    label = "Boost",
                    icon = RiffIcons.Volume,
                    on = state.volumeBoost,
                    modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                ) {
                    dispatch(DesktopCommand.SetVolumeBoost(!state.volumeBoost))
                }
                SettingsQuickButton(
                    label = "Equalizer",
                    icon = RiffIcons.GraphicEq,
                    on = state.equalizer.enabled,
                    modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                ) {
                    dispatch(DesktopCommand.SetEqualizer(state.equalizer.copy(enabled = !state.equalizer.enabled)))
                }
                SettingsQuickButton(
                    label = "Wi-Fi sync",
                    icon = RiffIcons.Wifi,
                    on = wifiSync.enabled,
                    modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                ) {
                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.SetEnabled(!wifiSync.enabled)))
                }
            }

            // 4. Search settings field (Kyant liquid glass field + typing suppression for Spacebar)
            val findShape = RoundedCornerShape(RiffRedesignSettings.findCorner)
            val findRim by animateColorAsState(
                RiffColors.white.copy(alpha = if (searching) RiffRedesignSettings.findTypedRimAlpha else RiffRedesignSettings.tileRimAlpha),
                GlassMotion.timed(GlassMotion.selectionMs, motion),
                label = "settings_search_rim",
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = RiffRedesignSettings.findTop)
                    .height(RiffRedesignSettings.findHeight)
                    .riffGlass(RiffGlassRole.Field, findShape)
                    .border(
                        if (searching) RiffRedesignSettings.tileLitRimWidth else RiffRedesignShell.hairline,
                        findRim,
                        findShape,
                    )
                    .padding(horizontal = RiffRedesignSettings.findPadX),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.findGap),
            ) {
                RiffIcon(RiffIcons.Search, tint = if (searching) RiffColors.white else RiffColors.muted, modifier = Modifier.size(RiffRedesignSettings.findIcon))
                Box(Modifier.weight(RiffRedesignShell.fullFraction), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        RiffText("Search settings", style = RiffRedesignSettings.findStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = RiffRedesignSettings.findStyle.copy(color = RiffColors.white),
                        cursorBrush = SolidColor(accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        modifier = Modifier
                            .fillMaxWidth()
                            .riffTypingField()
                            .testTag("settings_search")
                            .semantics { contentDescription = "Search settings" },
                    )
                }
                if (query.isNotEmpty()) {
                    Box(
                        Modifier
                            .size(RiffRedesignSettings.badgeSize)
                            .clip(CircleShape)
                            .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Clear search") { query = "" },
                        contentAlignment = Alignment.Center,
                    ) {
                        RiffIcon(RiffIcons.Close, tint = RiffColors.muted, modifier = Modifier.size(RiffRedesignSettings.findClearIcon))
                    }
                }
            }

            if (searching && matchedByTile.isEmpty()) {
                RiffText(
                    "Nothing in Settings is called \u201c$trimmedQuery\u201d",
                    style = RiffRedesignSettings.tileHelpStyle,
                    color = RiffColors.muted,
                    tracked = false,
                    maxLines = 2,
                    modifier = Modifier.padding(top = RiffRedesignSettings.helpTop, start = RiffRedesignSettings.findPadX)
                        .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }.testTag("settings_no_match"),
                )
            }

            // 5. Moods lavender Kyant glass tile
            val moodsShape = RoundedCornerShape(RiffRedesignSettings.tileCorner)
            SettingsGlassTile(
                lit = true,
                tint = RiffRedesignSettings.lavender,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = RiffRedesignSettings.moodsTop)
                    .alpha(if (searching) RiffRedesignSettings.tileDimAlpha else RiffOpacity.opaque)
                    .testTag("settings_moods_row"),
                semanticLabel = "Moods",
                onClick = { moodsOpen = !moodsOpen },
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.acctGap),
                ) {
                    SettingsIconBadge(RiffIcons.StarFilled, on = true, tint = RiffRedesignSettings.lavender)
                    Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                        RiffText("Moods", style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                        Spacer(Modifier.height(RiffRedesignSettings.helpTop))
                        RiffText(moodSubtitle, style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
                    }
                    RiffIcon(RiffIcons.ChevronRight, tint = RiffColors.muted, modifier = Modifier.size(RiffRedesignSettings.chevSize))
                }
            }

            if (moodsOpen) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = RiffRedesignSettings.bentoGap)
                        .riffGlass(RiffGlassRole.Card, moodsShape)
                        .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignSettings.tileRimAlpha), moodsShape)
                        .padding(RiffRedesignSettings.tileTogglePadY),
                    verticalArrangement = Arrangement.spacedBy(RiffRedesignSettings.bentoGap),
                ) {
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.bentoGap),
                        verticalArrangement = Arrangement.spacedBy(RiffRedesignSettings.bentoGap),
                    ) {
                        soundMoods.forEach { value ->
                            RiffChip(value.name, activeSoundMood == value, { dispatch(DesktopCommand.ApplySoundMood(value)) })
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RiffSoftPill("Keep current", RiffIcons.Add) { keepingMood = true }
                        if (state.savedSoundMoods.isNotEmpty()) {
                            RiffLink("Remove ${state.savedSoundMoods.last().name}", {
                                dispatch(DesktopCommand.RemoveSoundMood(state.savedSoundMoods.last().name))
                            })
                        }
                    }
                }
            }

            // 6. Eight section tiles in 2×4 phone order (real Kyant liquid glass + phone press/tint)
            Column(
                Modifier.fillMaxWidth().padding(top = RiffRedesignSettings.secsTop),
                verticalArrangement = Arrangement.spacedBy(RiffRedesignSettings.bentoGap),
            ) {
                val tiles = SettingsTile.entries
                for (rowIdx in 0 until 4) {
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.bentoGap),
                    ) {
                        for (colIdx in 0..1) {
                            val tile = tiles[rowIdx * 2 + colIdx]
                            val tileColor = settingsRedesignColor(tile, accent)
                            val isSelected = tile == activeTile
                            val matchedLabel = matchedByTile[tile]
                            val dimmed = searching && matchedLabel == null
                            val summaryText = matchedLabel
                                ?: gallery?.sectionSummaries?.get(tile)
                                ?: liveSectionSummary(tile, state, wifiSync, neverPlay.size)
                            SettingsGlassTile(
                                lit = isSelected,
                                tint = tileColor,
                                padX = RiffRedesignSettings.secPadStart,
                                padY = RiffRedesignSettings.secPadY,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(RiffRedesignShell.fullFraction)
                                    .fillMaxHeight()
                                    .heightIn(min = RiffRedesignSettings.secMinHeight)
                                    .alpha(if (dimmed) RiffRedesignSettings.tileDimAlpha else RiffOpacity.opaque)
                                    .testTag("settings_tile:${tile.label}"),
                                semanticLabel = tile.label,
                                onClick = { selectTile(tile) },
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap),
                                ) {
                                    SettingsIconBadge(settingsRedesignIcon(tile), on = true, tint = tileColor)
                                    Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                                        RiffText(
                                            text = tile.label,
                                            style = RiffRedesignSettings.tileTitleStyle,
                                            color = RiffColors.white,
                                            tracked = false,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(Modifier.height(RiffRedesignSettings.helpTop))
                                        RiffText(
                                            text = if (searching && matchedLabel != null) highlightMatch(summaryText, trimmedQuery, accent) else AnnotatedString(summaryText),
                                            style = RiffRedesignSettings.tileHelpStyle,
                                            color = RiffColors.muted,
                                            tracked = false,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    RiffIcon(RiffIcons.ChevronRight, tint = RiffColors.muted, modifier = Modifier.size(RiffRedesignSettings.chevSize))
                                }
                            }
                        }
                    }
                }
            }

            // 7. Build version line + bottom clearance so Library & privacy / About never clip behind PlayerBar.
            RiffText(
                text = buildLine,
                style = RiffRedesignSettings.buildStyle,
                color = RiffColors.muted,
                textAlign = TextAlign.Center,
                tracked = false,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth().padding(top = RiffRedesignSettings.buildTop),
            )
            Spacer(Modifier.height(RiffRedesignSettings.rightBottomPad))
        }
    }

    val tileAtOpen = remember { activeTile }
    @Composable
    fun RightSelectedCategory(colModifier: Modifier, compactBento: Boolean) {
        val gap = RiffRedesignSettings.bentoGap
        val eqBars = gallery?.eqBarsOverride ?: remember(state.equalizer) {
            val gains = state.equalizer.manual
            if (gains.isEmpty()) listOf(0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f)
            else List(12) { idx ->
                val g = gains[(idx * gains.size / 12).coerceIn(0, gains.lastIndex)]
                ((g + 12f) / 24f).coerceIn(0.18f, 1f)
            }
        }
        val eqSummary = gallery?.eqSummaryOverride ?: if (state.equalizer.enabled) "Manual \u00b7 ${state.eqPreset}" else "${state.eqPreset} \u00b7 Off"
        val wifiSummary = gallery?.wifiSummaryOverride ?: run {
            val connected = wifiSync.pairedPhones.firstOrNull { it.id in wifiSync.connectedPhoneIds }
            when {
                connected != null -> "Linked to ${connected.name} \u00b7 ${counted(wifiSync.pairedPhones.size, "phone")} paired"
                wifiSync.pairedPhones.isNotEmpty() -> counted(wifiSync.pairedPhones.size, "phone") + " paired"
                wifiSync.enabled -> "Ready to pair a phone"
                else -> "Off"
            }
        }
        val boostPct = state.boostPercent.coerceIn(100, 300)
        val highContrastOn = state.glassQuality == GlassQuality.Solid

        Box(colModifier.testTag("settings_right_column")) {
            AnimatedContent(
                targetState = activeTile,
                transitionSpec = {
                    if (motion.reduced) {
                        fadeIn(GlassMotion.timed(GlassMotion.pressMs, motion)) togetherWith
                            fadeOut(GlassMotion.exit(GlassMotion.pressMs, motion))
                    } else {
                        // Track 13 perf: snappy, lightweight category switch without overlapping heavy dual-scale passes.
                        val enterFloat = GlassMotion.timed<Float>(GlassMotion.selectionMs, motion)
                        val enterOffset = GlassMotion.timed<androidx.compose.ui.unit.IntOffset>(GlassMotion.selectionMs, motion)
                        val exitFloat = GlassMotion.exit<Float>(GlassMotion.pressMs, motion)
                        (fadeIn(enterFloat) + slideInVertically(enterOffset) { it / 48 }) togetherWith fadeOut(exitFloat)
                    }
                },
                label = "settings_category_pane",
            ) { selectedTile ->
                val categoryScroll = remember(selectedTile) { ScrollState(0) }
                val tileTint = settingsRedesignColor(selectedTile, accent)
                CompositionLocalProvider(LocalSettingsTint provides tileTint) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .riffVerticalScroll(categoryScroll),
                        verticalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        SettingsSectionHeader(tile = selectedTile, first = true)

                        // A11 (23 December 2026): the click moves the highlight and shows the new header in its own frame; the
                        // category's rows are built in the next one, instead of holding both back.
                        val rowsReady = remember { mutableStateOf(selectedTile == tileAtOpen || gallery != null || motion.reduced) }
                        if (!rowsReady.value) LaunchedEffect(Unit) { androidx.compose.runtime.withFrameNanos {}; rowsReady.value = true }
                        if (rowsReady.value) when (selectedTile) {
                            SettingsTile.Sound -> {
                                val presets = com.musicglass.desktop.audio.NightModePreset.entries
                                val activePreset = com.musicglass.desktop.audio.NightModePreset.of(state.nightMode)
                                val levels = com.musicglass.desktop.audio.VocalClarityLevel.entries
                                val activeLevel = com.musicglass.desktop.audio.VocalClarityLevel.of(state.vocalClarity)
                                val headphones = com.musicglass.desktop.audio.hasActiveHeadphoneOutput(outputDevices.endpoints, state.outputDeviceId)

                                if (compactBento) {
                                    VolumeBoosterTile(state.volumeBoost, boostPct, { dispatch(DesktopCommand.SetVolumeBoost(it)) }, Modifier.fillMaxWidth())
                                    EqualizerTile(eqSummary, eqBars, { activeDialog = "eq" }, Modifier.fillMaxWidth())
                                    SettingsToggleTile("Normalize volume", "Every song at the same loudness", RiffIcons.Compress, state.normalizationEnabled, trimmedQuery, { dispatch(DesktopCommand.SetNormalization(it)) }, Modifier.fillMaxWidth())
                                    SettingsSliderTile("Boost level", RiffIcons.Volume, "$boostPct%", ((boostPct - 100f) / 200f).coerceIn(0f, 1f), listOf("100%", "200%", "300%"), { frac -> dispatch(DesktopCommand.SetBoostPercent(boostPercentAt(frac))) }, Modifier.fillMaxWidth(), labelAt = { "${boostPercentAt(it)}%" })
                                } else {
                                    Row(
                                        Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                                        horizontalArrangement = Arrangement.spacedBy(gap),
                                    ) {
                                        VolumeBoosterTile(
                                            enabled = state.volumeBoost,
                                            percent = boostPct,
                                            onToggle = { dispatch(DesktopCommand.SetVolumeBoost(it)) },
                                            modifier = Modifier.weight(1f).fillMaxHeight(),
                                        )
                                        Column(
                                            Modifier.weight(2f),
                                            verticalArrangement = Arrangement.spacedBy(gap),
                                        ) {
                                            EqualizerTile(
                                                summary = eqSummary,
                                                bars = eqBars,
                                                onClick = { activeDialog = "eq" },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            Row(
                                                Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                                                horizontalArrangement = Arrangement.spacedBy(gap),
                                            ) {
                                                SettingsToggleTile(
                                                    title = "Normalize volume",
                                                    help = "Every song at the same loudness",
                                                    icon = RiffIcons.Compress,
                                                    checked = state.normalizationEnabled,
                                                    query = trimmedQuery,
                                                    onCheckedChange = { dispatch(DesktopCommand.SetNormalization(it)) },
                                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                                )
                                                SettingsSliderTile(
                                                    title = "Boost level",
                                                    icon = RiffIcons.Volume,
                                                    valueLabel = "$boostPct%",
                                                    fraction = ((boostPct - 100f) / 200f).coerceIn(0f, 1f),
                                                    ticks = listOf("100%", "200%", "300%"),
                                                    labelAt = { "${boostPercentAt(it)}%" },
                                                    onFractionChange = { frac ->
                                                        dispatch(DesktopCommand.SetBoostPercent(boostPercentAt(frac)))
                                                    },
                                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                                )
                                            }
                                        }
                                    }
                                }

                                // Night mode & Vocal clarity (phone Sound parity)
                                SettingsBentoRow(compact = compactBento, gap = gap) {
                                    SettingsGlassTile(
                                        lit = activePreset != com.musicglass.desktop.audio.NightModePreset.Off,
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    ) {
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap)) {
                                            SettingsIconBadge(RiffIcons.Timer, on = activePreset != com.musicglass.desktop.audio.NightModePreset.Off, tint = accent)
                                            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                                                RiffText(highlightMatch("Night mode", trimmedQuery, accent), style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
                                                Spacer(Modifier.height(RiffRedesignSettings.helpTop))
                                                RiffText("Gentle late-night compression", style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false)
                                            }
                                        }
                                        Spacer(Modifier.height(RiffRedesignSettings.segTop))
                                        RiffSegmented(
                                            labels = presets.map { it.label },
                                            selected = presets.indexOf(activePreset).coerceAtLeast(0),
                                            onSelect = { idx -> dispatch(DesktopCommand.SetNightMode(presets[idx].key)) },
                                            tag = "settings-night-mode",
                                        )
                                    }
                                    SettingsGlassTile(
                                        lit = activeLevel != com.musicglass.desktop.audio.VocalClarityLevel.Off,
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    ) {
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap)) {
                                            SettingsIconBadge(RiffIcons.Sing, on = activeLevel != com.musicglass.desktop.audio.VocalClarityLevel.Off, tint = accent)
                                            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                                                RiffText(highlightMatch("Vocal clarity", trimmedQuery, accent), style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
                                                Spacer(Modifier.height(RiffRedesignSettings.helpTop))
                                                RiffText("Vocal presence boost", style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false)
                                            }
                                        }
                                        Spacer(Modifier.height(RiffRedesignSettings.segTop))
                                        RiffSegmented(
                                            labels = levels.map { it.label },
                                            selected = levels.indexOf(activeLevel).coerceAtLeast(0),
                                            onSelect = { idx -> dispatch(DesktopCommand.SetVocalClarity(levels[idx].key)) },
                                            tag = "settings-vocal-clarity",
                                        )
                                    }
                                }

                                // 3D sound on headphones + Audio output selector
                                SettingsToggleTile(
                                    title = "3D sound on headphones",
                                    help = if (state.spatialAudioEnabled && !headphones) "Waiting for headphones output — bypassed on speakers" else "Headphones-only binaural spatializer",
                                    icon = RiffIcons.Headphones,
                                    checked = state.spatialAudioEnabled,
                                    query = trimmedQuery,
                                    onCheckedChange = { dispatch(DesktopCommand.SetSpatialAudio(it)) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutputDeviceControls(state.outputDeviceId, outputDevices, dispatch)
                            }

                            SettingsTile.Playback -> {
                                if (compactBento) {
                                    BlendBetweenSongsTile(
                                        enabled = state.crossfadeEnabled,
                                        mode = state.blendMode,
                                        blendLengthMs = state.blendLengthMs,
                                        onToggle = { dispatch(DesktopCommand.SetBlend(state.blendMode, state.blendLengthMs, it)) },
                                        onSelectMode = { dispatch(DesktopCommand.SetBlend(it, state.blendLengthMs, true)) },
                                        onLengthChange = { ms -> dispatch(DesktopCommand.SetBlend(state.blendMode, ms, true)) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    SettingsToggleTile("Get downloads ready while idle", "Reads each song's start and end ahead", RiffIcons.Downloading, state.analyseAhead, trimmedQuery, { dispatch(DesktopCommand.SetAnalyseAhead(it)) }, Modifier.fillMaxWidth())
                                    SettingsToggleTile("Pause when muted", "Muting Windows pauses; unmuting plays", RiffIcons.VolumeOff, state.pauseOnMute, trimmedQuery, { dispatch(DesktopCommand.SetRouteOptions(state.resumeOutput, it)) }, Modifier.fillMaxWidth())
                                    SkipSilenceTile(state, trimmedQuery, dispatch)
                                } else {
                                    Row(
                                        Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                                        horizontalArrangement = Arrangement.spacedBy(gap),
                                    ) {
                                        BlendBetweenSongsTile(
                                            enabled = state.crossfadeEnabled,
                                            mode = state.blendMode,
                                            blendLengthMs = state.blendLengthMs,
                                            onToggle = { dispatch(DesktopCommand.SetBlend(state.blendMode, state.blendLengthMs, it)) },
                                            onSelectMode = { dispatch(DesktopCommand.SetBlend(it, state.blendLengthMs, true)) },
                                            onLengthChange = { ms -> dispatch(DesktopCommand.SetBlend(state.blendMode, ms, true)) },
                                            modifier = Modifier.weight(2f).fillMaxHeight(),
                                        )
                                        Column(
                                            Modifier.weight(1f).fillMaxHeight(),
                                            verticalArrangement = Arrangement.spacedBy(gap),
                                        ) {
                                            SettingsToggleTile(
                                                title = "Get downloads ready while idle",
                                                help = "Reads each song's start and end ahead",
                                                icon = RiffIcons.Downloading,
                                                checked = state.analyseAhead,
                                                query = trimmedQuery,
                                                onCheckedChange = { dispatch(DesktopCommand.SetAnalyseAhead(it)) },
                                                modifier = Modifier.fillMaxWidth().weight(1f),
                                            )
                                            SettingsToggleTile(
                                                title = "Pause when muted",
                                                help = "Muting Windows pauses; unmuting plays",
                                                icon = RiffIcons.VolumeOff,
                                                checked = state.pauseOnMute,
                                                query = trimmedQuery,
                                                onCheckedChange = { dispatch(DesktopCommand.SetRouteOptions(state.resumeOutput, it)) },
                                                modifier = Modifier.fillMaxWidth().weight(1f),
                                            )
                                        }
                                    }
                                    SkipSilenceTile(state, trimmedQuery, dispatch)
                                }

                                SettingsToggleTile("Skip talking in music videos", "Passes over parts without music. $TALK_PARTS_CREDIT. Only part of a scrambled video code is sent.",
                                    RiffIcons.TwoToneTv, state.skipTalking, trimmedQuery, { dispatch(DesktopCommand.SetSkipTalking(it)) }, Modifier.fillMaxWidth())

                                // Playback speed & Sleep timer (phone Playback parity)
                                SettingsBentoRow(compact = compactBento, gap = gap) {
                                    SettingsGlassTile(
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    ) {
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap)) {
                                            SettingsIconBadge(RiffIcons.Play, on = true, tint = tileTint)
                                            RiffText(highlightMatch("Playback speed", trimmedQuery, accent), style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
                                        }
                                        Spacer(Modifier.height(RiffRedesignSettings.segTop))
                                        PlaybackSpeedControls()
                                    }
                                    SettingsGlassTile(
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    ) {
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap)) {
                                            SettingsIconBadge(RiffIcons.Timer, on = true, tint = tileTint)
                                            RiffText(highlightMatch("Sleep timer", trimmedQuery, accent), style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
                                        }
                                        Spacer(Modifier.height(RiffRedesignSettings.segTop))
                                        SleepTimerTools(labelled = false)
                                    }
                                }
                            }

                            SettingsTile.Devices -> {
                                SettingsBentoRow(compact = compactBento, gap = gap) {
                                    SettingsLinkTile(
                                        title = "Wi-Fi sync",
                                        help = wifiSummary,
                                        icon = RiffIcons.Phone,
                                        onClick = { dispatch(DesktopCommand.OpenWifiSync) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(2f).fillMaxHeight(),
                                    )
                                    SettingsToggleTile(
                                        title = "Bluetooth resume",
                                        help = "Plays again when headphones connect",
                                        icon = RiffIcons.Bluetooth,
                                        checked = state.resumeOutput,
                                        query = trimmedQuery,
                                        onCheckedChange = { dispatch(DesktopCommand.SetRouteOptions(it, state.pauseOnMute)) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                            }

                            SettingsTile.Look -> {
                                // 1. Background picker (Agreed Backgrounds: Artwork wash, Dark glow, and 9 Gradients)
                                val shownBg = ShellBackground.of(state.shellBackground)
                                var lastGradient by remember { mutableStateOf(if (shownBg.gradient) shownBg else ShellBackground.Nightshade) }
                                if (shownBg.gradient) lastGradient = shownBg
                                SettingsGlassTile(
                                    lit = true,
                                    tint = tileTint,
                                    modifier = Modifier.fillMaxWidth().testTag("settings_background_tile"),
                                ) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap)) {
                                        SettingsIconBadge(RiffIcons.Palette, on = true, tint = tileTint)
                                        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                                            RiffText(highlightMatch("Background", trimmedQuery, accent), style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
                                            Spacer(Modifier.height(RiffRedesignSettings.helpTop))
                                            RiffText(shownBg.label, style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false)
                                        }
                                    }
                                    Spacer(Modifier.height(RiffRedesignSettings.segTop))
                                    RiffSegmented(
                                        labels = listOf(ShellBackground.Wash.label, ShellBackground.Glow.label, "Gradient"),
                                        selected = when {
                                            shownBg.gradient -> 2
                                            shownBg == ShellBackground.Glow -> 1
                                            else -> 0
                                        },
                                        onSelect = { idx ->
                                            dispatch(
                                                DesktopCommand.SetShellBackground(
                                                    when (idx) {
                                                        1 -> ShellBackground.Glow.key
                                                        2 -> lastGradient.key
                                                        else -> ShellBackground.Wash.key
                                                    },
                                                ),
                                            )
                                        },
                                        tag = "settings_shell_background",
                                    )
                                    if (shownBg.gradient) {
                                        Spacer(Modifier.height(RiffRedesignSettings.segTop))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item),
                                            verticalArrangement = Arrangement.spacedBy(RiffSpace.tight),
                                        ) {
                                            ShellBackground.gradients.forEach { g ->
                                                GradientSwatch(g, g == shownBg) {
                                                    dispatch(DesktopCommand.SetShellBackground(g.key))
                                                }
                                            }
                                        }
                                    }
                                }

                                // 2. Owner, 10 December 2026: no glass on desktop, so no glass quality, intensity or frost.

                                // 3. Accent & App icon (phone parity)
                                val accentMode = AccentMode.of(state.accentMode)
                                val iconDesign = IconDesign.of(state.iconStyle)
                                val iconPreset = resolvedDesktopIconPreset(state.accent, state.accentMode, state.customAccentColor)
                                val previewStartup = LocalStartupPreview.current
                                SettingsGlassTile(modifier = Modifier.fillMaxWidth()) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                                        AppIconPreview(iconDesign, iconPreset, sizePx = 128, modifier = Modifier.size(RiffDesktop.mediumArtwork).testTag("settings_icon_preview"))
                                        Column(Modifier.weight(RiffRedesignShell.fullFraction), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                                            RiffText(highlightMatch("Accent", trimmedQuery, accent), style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
                                            RiffText("${iconDesign.label} \u00b7 ${accentDisplayName(iconPreset)}", style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false)
                                        }
                                        if (previewStartup != null) {
                                            RiffSoftPill("Preview startup", RiffIcons.Play, onClick = previewStartup)
                                        }
                                    }
                                    Spacer(Modifier.height(RiffRedesignSettings.segTop))
                                    RiffSegmented(
                                        labels = AccentMode.entries.map { it.label },
                                        selected = AccentMode.entries.indexOf(accentMode).coerceAtLeast(0),
                                        onSelect = { idx ->
                                            val next = AccentMode.entries[idx]
                                            dispatch(DesktopCommand.SetAccent(state.accent, state.accentTint, next.key, state.customAccentColor))
                                        },
                                        tag = "settings_accent_mode",
                                    )
                                    Spacer(Modifier.height(RiffRedesignSettings.segTop))
                                    if (accentMode == AccentMode.Preset) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                                            AccentPreset.entries.forEach { preset ->
                                                AccentSwatch(preset, preset.key == state.accent) {
                                                    dispatch(DesktopCommand.SetAccent(preset.key, state.accentTint, AccentMode.Preset.key, state.customAccentColor))
                                                }
                                            }
                                        }
                                    } else if (accentMode == AccentMode.Custom) {
                                        CustomAccentPicker(state.customAccentColor, iconPreset) { nextArgb ->
                                            dispatch(DesktopCommand.SetAccent(state.accent, state.accentTint, AccentMode.Custom.key, nextArgb))
                                        }
                                    }
                                    Spacer(Modifier.height(RiffSpace.item))
                                    RiffSwitchRow(
                                        "Use the accent for controls",
                                        state.accentTint,
                                        { dispatch(DesktopCommand.SetAccent(state.accent, it, state.accentMode, state.customAccentColor)) },
                                        enabled = accentMode != AccentMode.Preset || state.accent != "rose",
                                    )
                                }

                                SettingsGlassTile(modifier = Modifier.fillMaxWidth()) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap)) {
                                        SettingsIconBadge(RiffIcons.StarFilled, on = true, tint = tileTint)
                                        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                                            RiffText(highlightMatch("App icon", trimmedQuery, accent), style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
                                            Spacer(Modifier.height(RiffRedesignSettings.helpTop))
                                            RiffText("Window, taskbar, tray and startup icon", style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false)
                                        }
                                    }
                                    Spacer(Modifier.height(RiffRedesignSettings.segTop))
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
                                        IconDesign.entries.forEach { design ->
                                            IconDesignSwatch(design, iconPreset, design == iconDesign) {
                                                dispatch(DesktopCommand.SetIconStyle(design.key))
                                            }
                                        }
                                    }
                                }

                                // 4. Display & Motion toggles
                                SettingsBentoRow(compact = compactBento, gap = gap) {
                                    SettingsToggleTile(
                                        title = "Living player background",
                                        help = "Drifting artwork colour in the player",
                                        icon = RiffIcons.Palette,
                                        checked = state.livingBackdrop,
                                        query = trimmedQuery,
                                        onCheckedChange = { dispatch(DesktopCommand.SetLivingBackdrop(it)) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                    SettingsToggleTile(
                                        title = "Mood filters",
                                        help = "Show mood pills at the top of Home",
                                        icon = RiffIcons.StarFilled,
                                        checked = state.moodFiltersEnabled,
                                        query = trimmedQuery,
                                        onCheckedChange = { dispatch(DesktopCommand.SetMoodFilters(it)) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                                SettingsBentoRow(compact = compactBento, gap = gap) {
                                    SettingsChoiceTile(
                                        title = "Animations",
                                        help = if (state.animations == Animations.System.key) "Riff follows Windows: Settings, Accessibility, Visual effects" else "The same whatever Windows says",
                                        icon = RiffIcons.MotionPhotosOff,
                                        labels = Animations.entries.map { it.label },
                                        selected = Animations.of(state.animations).ordinal,
                                        onSelect = { dispatch(DesktopCommand.SetAnimations(Animations.entries[it].key)) },
                                        tag = "settings_animations",
                                        query = trimmedQuery,
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                    SettingsToggleTile(
                                        title = "High-contrast controls",
                                        help = "Solid opaque surfaces instead of glass",
                                        icon = RiffIcons.Contrast,
                                        checked = highContrastOn,
                                        query = trimmedQuery,
                                        onCheckedChange = { on ->
                                            dispatch(DesktopCommand.SetGlassQuality(if (on) GlassQuality.Solid else GlassQuality.Full))
                                        },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                                // Owner, 11 December 2026 ("add options in the settings to turn on/off animated artwork"):
                                // the switches stood under Downloads, beside Data saver; they belong with the look.
                                SettingsBentoRow(compact = compactBento, gap = gap) {
                                    SettingsToggleTile(
                                        title = "Animated covers",
                                        help = "Moving album art in the player and on album pages",
                                        icon = RiffIcons.MotionPhotosOn,
                                        checked = state.animatedCovers,
                                        query = trimmedQuery,
                                        onCheckedChange = { dispatch(DesktopCommand.SetAnimatedCovers(it)) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                    if (state.animatedCovers) {
                                        SettingsToggleTile(
                                            title = "Animated covers on Wi-Fi only",
                                            help = "Skip animated covers on metered connections",
                                            icon = RiffIcons.Wifi,
                                            checked = state.animatedCoversWifiOnly,
                                            query = trimmedQuery,
                                            onCheckedChange = { dispatch(DesktopCommand.SetAnimatedCoversWifiOnly(it)) },
                                            modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                        )
                                    }
                                }
                            }

                            SettingsTile.Lyrics -> {
                                // Phone LyricsSection preview tile reacting live to "Blur other lyric lines".
                                PhoneLyricsPreviewTile(blur = state.lyricsBlur, modifier = Modifier.fillMaxWidth())
                                SettingsBentoRow(compact = compactBento, gap = gap) {
                                    SettingsToggleTile(
                                        title = "Lyric line in player",
                                        help = "Swept line under the title",
                                        icon = RiffIcons.SpeakerNotes,
                                        checked = state.playerLyricLine,
                                        query = trimmedQuery,
                                        onCheckedChange = { dispatch(DesktopCommand.SetPlayerLyricLine(it)) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                    SettingsToggleTile(
                                        title = "Blur other lyric lines",
                                        help = "Soften lines away from the sung one",
                                        icon = RiffIcons.BlurOn,
                                        checked = state.lyricsBlur,
                                        query = trimmedQuery,
                                        onCheckedChange = { dispatch(DesktopCommand.SetLyricsBlur(it)) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                    SettingsToggleTile(
                                        title = "Lyrics translation",
                                        help = "Show translated lines when available",
                                        icon = RiffIcons.Translate,
                                        checked = state.lyricsTranslation,
                                        query = trimmedQuery,
                                        onCheckedChange = { dispatch(DesktopCommand.SetLyricsTranslation(it)) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                                SettingsLinkTile(
                                    title = "Open lyrics",
                                    help = "Jump straight to the full-screen lyrics view",
                                    icon = RiffIcons.SpeakerNotes,
                                    onClick = { dispatch(DesktopCommand.OpenPlayerPanel(PlayerPanel.Lyrics)) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            SettingsTile.Downloads -> {
                                val qualities = listOf(StreamQuality.Low, StreamQuality.Medium, StreamQuality.High)
                                fun changePolicy(
                                    unmetered: StreamQuality = state.unmeteredQuality,
                                    metered: StreamQuality = state.meteredQuality,
                                    saver: Boolean = state.dataSaver,
                                ) {
                                    dispatch(DesktopCommand.SetStreamingPolicy(DesktopStreamingPolicy(unmetered, metered, saver, state.cacheSizeBytes)))
                                }

                                SettingsBentoRow(compact = compactBento, gap = gap) {
                                    SettingsGlassTile(modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight()) {
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap)) {
                                            SettingsIconBadge(RiffIcons.GraphicEq, on = true, tint = tileTint)
                                            RiffText(highlightMatch("Unmetered networks", trimmedQuery, accent), style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
                                        }
                                        Spacer(Modifier.height(RiffRedesignSettings.segTop))
                                        RiffSegmented(
                                            labels = qualities.map { it.name },
                                            selected = qualities.indexOf(state.unmeteredQuality).coerceAtLeast(0),
                                            onSelect = { idx -> changePolicy(unmetered = qualities[idx]) },
                                            tag = "settings_unmetered",
                                        )
                                    }
                                    SettingsGlassTile(modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight()) {
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap)) {
                                            SettingsIconBadge(RiffIcons.GraphicEq, on = true, tint = tileTint)
                                            RiffText(highlightMatch("Metered networks", trimmedQuery, accent), style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
                                        }
                                        Spacer(Modifier.height(RiffRedesignSettings.segTop))
                                        RiffSegmented(
                                            labels = qualities.map { it.name },
                                            selected = qualities.indexOf(state.meteredQuality).coerceAtLeast(0),
                                            onSelect = { idx -> changePolicy(metered = qualities[idx]) },
                                            tag = "settings_metered",
                                        )
                                    }
                                }

                                // Video quality cap (phone parity)
                                val videoQualities = allowedQualities()
                                val selectedVideoIdx = videoQualities.indexOf(VideoQuality.of(checkedVideoQuality(state.videoQuality))).coerceAtLeast(0)
                                SettingsGlassTile(modifier = Modifier.fillMaxWidth()) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap)) {
                                        SettingsIconBadge(RiffIcons.Play, on = true, tint = tileTint)
                                        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                                            RiffText(highlightMatch("Video quality", trimmedQuery, accent), style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
                                            Spacer(Modifier.height(RiffRedesignSettings.helpTop))
                                            RiffText("Cap for Watch and Theater; Auto lets the decoder choose up to 1080p", style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false)
                                        }
                                    }
                                    Spacer(Modifier.height(RiffRedesignSettings.segTop))
                                    RiffSegmented(
                                        labels = videoQualities.map { it.label },
                                        selected = selectedVideoIdx,
                                        onSelect = { idx -> dispatch(DesktopCommand.SetVideoQuality(videoQualities[idx].label)) },
                                        tag = "settings_video_quality",
                                    )
                                }

                                // Data saver (animated covers moved to Look, owner 11 December 2026)
                                SettingsBentoRow(compact = compactBento, gap = gap) {
                                    SettingsToggleTile(
                                        title = "Data saver",
                                        help = "Lowest sound quality on every connection, and less loaded ahead",
                                        icon = RiffIcons.DataSaverOn,
                                        checked = state.dataSaver,
                                        query = trimmedQuery,
                                        onCheckedChange = { changePolicy(saver = it) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }

                                // Storage & cache + Downloads + Backup
                                val dlStats = collectHostSlice(0 to 0L) { s ->
                                    val done = s.downloads.filter { it.job.state == com.musicglass.data.DownloadState.Complete }
                                    done.size to done.sumOf { it.job.bytes }
                                }
                                StorageSettingsCard(
                                    downloadCount = dlStats.first,
                                    downloadBytes = dlStats.second,
                                    onOpenDownloads = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads)) },
                                    onClearArtwork = { host?.artworkRepository?.clear() },
                                    onClearSing = { dispatch(DesktopCommand.OpenSing) },
                                    lyricsBytes = { host?.cachedLyricsBytes() ?: 0L },
                                    onClearLyrics = { host?.clearCachedLyrics() },
                                )

                                SettingsBentoRow(compact = compactBento, gap = gap) {
                                    SettingsLinkTile(
                                        title = "Downloads",
                                        help = "Manage offline songs and folder",
                                        icon = RiffIcons.Folder,
                                        onClick = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Downloads)) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                    SettingsLinkTile(
                                        title = "Import & export backup",
                                        help = "Portable playlists, settings and history",
                                        icon = RiffIcons.Share,
                                        onClick = { activeDialog = "transfer" },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                            }

                            SettingsTile.Library -> {
                                SettingsBentoRow(compact = compactBento, gap = gap) {
                                    SettingsToggleTile(
                                        title = "Search suggestions",
                                        help = "Show suggestions while typing",
                                        icon = RiffIcons.Search,
                                        checked = state.searchSuggestionsEnabled,
                                        query = trimmedQuery,
                                        onCheckedChange = { dispatch(DesktopCommand.SetSearchSuggestions(it)) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                    SettingsLinkTile(
                                        title = "Listening history",
                                        help = "Kept on this PC only",
                                        icon = RiffIcons.History,
                                        onClick = { dispatch(DesktopCommand.OpenHistory()) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                    SettingsLinkTile(
                                        title = "Scrobbling",
                                        help = "Last.fm and ListenBrainz",
                                        icon = RiffIcons.RadioWaves,
                                        onClick = { activeDialog = "scrobbling" },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }

                                SettingsBentoRow(compact = compactBento, gap = gap) {
                                    SettingsLinkTile(
                                        title = "Jellyfin",
                                        help = "Play the music on your own server",
                                        icon = RiffIcons.Computer,
                                        onClick = { dispatch(DesktopCommand.OpenJellyfin()) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }

                                SettingsBentoRow(compact = compactBento, gap = gap) {
                                    SettingsToggleTile(
                                        title = "Tell YouTube what I play",
                                        help = "Songs count in your YouTube Music history. Needs your account and listening history on",
                                        icon = RiffIcons.Account,
                                        checked = state.tellYouTube,
                                        query = trimmedQuery,
                                        onCheckedChange = { dispatch(DesktopCommand.SetTellYouTube(it)) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }

                                // Listening history privacy tools
                                SettingsGlassTile(modifier = Modifier.fillMaxWidth()) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap)) {
                                        SettingsIconBadge(RiffIcons.History, on = true, tint = tileTint)
                                        RiffText("Listening history & privacy", style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
                                    }
                                    Spacer(Modifier.height(RiffSpace.item))
                                    HistoryPrivacyTools()
                                    Spacer(Modifier.height(RiffSpace.tight))
                                    RiffText(
                                        "Mood photos send mood words to Openverse and Wikimedia; lyrics send track details to lyrics services.",
                                        style = RiffRedesignSettings.tileHelpStyle,
                                        color = RiffColors.muted,
                                        tracked = false,
                                        maxLines = 3,
                                    )
                                }

                                // Blocked songs & Not interested (phone parity)
                                SettingsGlassTile(modifier = Modifier.fillMaxWidth()) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap)) {
                                        SettingsIconBadge(RiffIcons.RemoveCircle, on = hidden.isNotEmpty() || neverPlay.isNotEmpty(), tint = tileTint)
                                        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                                            RiffText(highlightMatch("Blocked songs & Not interested", trimmedQuery, accent), style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
                                            Spacer(Modifier.height(RiffRedesignSettings.helpTop))
                                            RiffText(
                                                if (hidden.isEmpty() && neverPlay.isEmpty()) "Nothing hidden or blocked" else "${hidden.size} hidden \u00b7 ${neverPlay.size} blocked",
                                                style = RiffRedesignSettings.tileHelpStyle,
                                                color = RiffColors.muted,
                                                tracked = false,
                                            )
                                        }
                                        RiffSoftPill("Clear Sing", RiffIcons.Sing) { dispatch(DesktopCommand.OpenSing) }
                                    }
                                    if (hidden.isNotEmpty()) {
                                        Spacer(Modifier.height(RiffSpace.item))
                                        hidden.asReversed().forEach { entry ->
                                            Row(Modifier.fillMaxWidth().padding(vertical = RiffSpace.tight), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
                                                Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                                                    RiffText(entry.title.ifBlank { if (entry.song) "Song" else "Collection" }, style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                                                    RiffText(listOf(if (entry.song) "Song" else "Album or playlist", entry.subtitle).filter(String::isNotBlank).joinToString(" \u00b7 "), style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
                                                }
                                                RiffButton("Undo", { dispatch(DesktopCommand.AccountWrite(AccountWriteAction.UndoNotInterested(entry.key, token))) }, emphasis = ButtonEmphasis.Quiet)
                                            }
                                        }
                                    }
                                    if (neverPlay.isNotEmpty()) {
                                        Spacer(Modifier.height(RiffSpace.item))
                                        neverPlay.asReversed().forEach { entry ->
                                            Row(Modifier.fillMaxWidth().padding(vertical = RiffSpace.tight), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
                                                Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                                                    RiffText(entry.name.ifBlank { entry.key }, style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                                                    RiffText(if (entry.artist) "Artist" else "Song", style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
                                                }
                                                if (token != null) {
                                                    RiffButton("Undo", { dispatch(DesktopCommand.SetNeverPlay(entry, false, token)) }, emphasis = ButtonEmphasis.Quiet)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            SettingsTile.About -> {
                                // Riff app version hero tile
                                val version = remember { DesktopBuildIdentity.version() }
                                val updates = LocalUpdateChecker.current.value
                                val updateScope = rememberCoroutineScope()
                                SettingsGlassTile(modifier = Modifier.fillMaxWidth()) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                                        Image(RiffIcons.Logo, null, Modifier.size(RiffRevamp.aboutLogo))
                                        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                                            RiffText(
                                                listOfNotNull(DesktopBuildIdentity.displayName, version).joinToString(" "),
                                                style = RiffRedesignSettings.tileTitleStyle,
                                                color = RiffColors.white,
                                                tracked = false,
                                                modifier = Modifier.testTag("about_version"),
                                            )
                                            Spacer(Modifier.height(RiffRedesignSettings.helpTop))
                                            RiffText(DesktopBuildIdentity.platformName, style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false)
                                        }
                                        AboutUpdates(updates) { dispatch(DesktopCommand.OsCapabilityNotice(it)) }
                                    }
                                }

                                SettingsBentoRow(compact = compactBento, gap = gap) {
                                    SettingsToggleTile(
                                        title = "Check for updates",
                                        help = "Once a day, asks GitHub for the newest version",
                                        icon = RiffIcons.Refresh,
                                        checked = updates?.enabled ?: UpdateNoticePolicy.ENABLED_BY_DEFAULT,
                                        query = trimmedQuery,
                                        onCheckedChange = { on -> updateScope.launch { updates?.changeEnabled(on) } },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                    SettingsToggleTile(
                                        title = "Start with Windows",
                                        help = "Riff opens on the taskbar when you sign in to Windows",
                                        icon = RiffIcons.Computer,
                                        checked = state.startWithWindows,
                                        query = trimmedQuery,
                                        onCheckedChange = { dispatch(DesktopCommand.SetStartWithWindows(it)) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }

                                SettingsBentoRow(compact = compactBento, gap = gap) {
                                    SettingsToggleTile(
                                        title = "Close to tray",
                                        help = "Keep playing in the background when closed",
                                        icon = RiffIcons.Computer,
                                        checked = state.closeToTray,
                                        query = trimmedQuery,
                                        onCheckedChange = { dispatch(DesktopCommand.SetCloseToTray(it)) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                    SettingsToggleTile(
                                        title = "Always on top",
                                        help = "Keep Riff above other windows",
                                        icon = RiffIcons.Pin,
                                        checked = state.alwaysOnTop,
                                        query = trimmedQuery,
                                        onCheckedChange = { dispatch(DesktopCommand.SetAlwaysOnTop(it)) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                    SettingsToggleTile(
                                        title = "Global shortcuts",
                                        help = "Anywhere in Windows: Ctrl+Alt+P plays or pauses, Ctrl+Alt+Left and Right change song, Ctrl+Alt+R shows Riff",
                                        icon = RiffIcons.Shuffle,
                                        checked = state.globalShortcutsEnabled,
                                        query = trimmedQuery,
                                        onCheckedChange = { dispatch(DesktopCommand.SetGlobalShortcuts(it)) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                                SettingsBentoRow(compact = compactBento, gap = gap) {
                                    SettingsToggleTile(
                                        title = "Stats for nerds",
                                        help = "Show Diagnostics option in player menu",
                                        icon = RiffIcons.EncoreBars,
                                        checked = state.showStatsForNerds,
                                        query = trimmedQuery,
                                        onCheckedChange = { dispatch(DesktopCommand.SetShowStatsForNerds(it)) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                    SettingsToggleTile(
                                        title = "Audio format line",
                                        help = "Show codec and bitrate above the title",
                                        icon = RiffIcons.GraphicEq,
                                        checked = state.playerStats,
                                        query = trimmedQuery,
                                        onCheckedChange = { dispatch(DesktopCommand.SetPlayerStats(it)) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                                SettingsBentoRow(compact = compactBento, gap = gap) {
                                    SettingsLinkTile(
                                        title = "Keyboard shortcuts",
                                        help = counted(ShortcutRegistry.helpRows().size, "shortcut"),
                                        icon = RiffIcons.Info,
                                        onClick = { activeDialog = "shortcuts" },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                    SettingsLinkTile(
                                        title = "Diagnostics",
                                        help = "Logs, audio route, sync and build info",
                                        icon = RiffIcons.Info,
                                        onClick = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Diagnostics)) },
                                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                                WhatsNew()
                            }
                        }

                        Spacer(Modifier.height(RiffRedesignSettings.rightBottomPad))
                    }
                }
            }
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val wide = maxWidth >= RiffRedesignSettings.wideBreakpoint
        if (wide) {
            Row(
                Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.colGap),
            ) {
                LeftOpeningColumn(
                    Modifier
                        .width(RiffRedesignSettings.leftColWidth)
                        .fillMaxHeight()
                        .riffVerticalScroll(rememberScrollState()),
                )
                RightSelectedCategory(
                    colModifier = Modifier.weight(RiffRedesignShell.fullFraction).fillMaxHeight(),
                    compactBento = false,
                )
            }
        } else {
            Column(
                Modifier.fillMaxSize().riffVerticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secHeadTop),
            ) {
                LeftOpeningColumn(Modifier.fillMaxWidth())
                RightSelectedCategory(Modifier.fillMaxWidth().height(RiffRedesignSettings.wideBreakpoint), compactBento = true)
            }
        }
    }

    if (keepingMood) {
        NameDialog("Keep this mood", "", { keepingMood = false }) { name ->
            dispatch(DesktopCommand.KeepSoundMood(name))
            keepingMood = false
        }
    }

    activeDialog?.let { dlg ->
        RiffGlassPopup(
            expanded = true,
            onDismissRequest = { activeDialog = null },
            anchor = null,
            veil = true,
            width = RiffToolDialog.equalizerWidth,
            paneTitle = when (dlg) {
                "eq" -> "Equalizer"
                "transfer" -> "Import & export backup"
                "shortcuts" -> "Keyboard shortcuts"
                else -> "Scrobbling"
            },
        ) {
            when (dlg) {
                "eq" -> Box(Modifier.fillMaxWidth().padding(RiffSpace.block)) { CanonicalEqualizerPanel() }
                "transfer" -> Box(Modifier.fillMaxWidth().height(RiffDesktop.dialogMaximumHeight)) {
                    DataTransferStage(transfer, dispatch, Modifier.fillMaxSize())
                }
                "shortcuts" -> Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = RiffDesktop.dialogMaximumHeight)
                        .riffVerticalScroll(rememberScrollState())
                        .padding(RiffSpace.block),
                    verticalArrangement = Arrangement.spacedBy(RiffSpace.item),
                ) {
                    RiffText("Keyboard shortcuts", style = RiffRedesignSettings.sectionHeadingStyle, color = RiffColors.white, tracked = false)
                    ShortcutRegistry.helpRows().forEach { (label, keys) ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = RiffSpace.tight),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RiffText(label, style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
                            RiffText(keys, style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false)
                        }
                    }
                }
                "scrobbling" -> Box(Modifier.fillMaxWidth().height(RiffDesktop.dialogMaximumHeight)) {
                    ScrobblingPanel(scrobbling, dispatch, Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun SettingsBentoRow(
    compact: Boolean,
    gap: androidx.compose.ui.unit.Dp,
    content: @Composable () -> Unit,
) {
    if (compact) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) { content() }
    } else {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) { content() }
    }
}

@Composable
private fun SettingsSectionHeader(
    tile: SettingsTile,
    first: Boolean,
) {
    val accent = LocalAccent.current
    val color = settingsRedesignColor(tile, accent)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(
                top = if (first) RiffRedesignSettings.secHeadFirstTop else RiffRedesignSettings.secHeadTop,
                bottom = RiffRedesignSettings.secHeadBottom,
            ),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(RiffRedesignSettings.secHeadHeight)
                .testTag("settings_section_header:${tile.label}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secHeadGap),
        ) {
            SettingsIconBadge(settingsRedesignIcon(tile), on = true, tint = color)
            RiffText(
                tile.label,
                style = RiffRedesignSettings.sectionHeadingStyle,
                color = RiffColors.white,
                tracked = false,
                modifier = Modifier.semantics { heading() },
            )
        }
    }
}

/** Phone SettingIcons.kt ON -> OFF icon pair mapping. */
private fun settingsOffIconFor(on: ImageVector): ImageVector? = when (on) {
    RiffIcons.ShuffleOn -> RiffIcons.Shuffle
    RiffIcons.Volume -> RiffIcons.VolumeDown
    RiffIcons.VolumeOff -> RiffIcons.Volume
    RiffIcons.Compress -> RiffIcons.GraphicEq
    RiffIcons.SkipNext -> RiffIcons.Play
    RiffIcons.ContentCut -> RiffIcons.HorizontalRule
    RiffIcons.BlurOn -> RiffIcons.BlurOff
    RiffIcons.SlowMotionVideo -> RiffIcons.PlayCircle
    RiffIcons.MotionPhotosOff -> RiffIcons.MotionPhotosOn
    RiffIcons.MotionPhotosOn -> RiffIcons.MotionPhotosOff
    RiffIcons.Contrast -> RiffIcons.Opacity
    RiffIcons.SpeakerNotes -> RiffIcons.SubtitlesOff
    RiffIcons.Search -> RiffIcons.SearchOff
    RiffIcons.DataSaverOn -> RiffIcons.DataSaverOff
    RiffIcons.Bluetooth -> RiffIcons.BluetoothOff
    RiffIcons.Wifi -> RiffIcons.WifiOff
    RiffIcons.GraphicEq -> RiffIcons.EqualizerOff
    RiffIcons.Headphones -> RiffIcons.HeadphonesOff
    RiffIcons.Downloading -> RiffIcons.Download
    else -> null
}

/**
 * Exact phone `SettingIcons.kt SwitchIcon`: morphs between [icon] (ON) and `settingsOffIconFor(icon)` (OFF)
 * by shrinking and rotating the outgoing glyph while springing the incoming glyph past full size.
 */
@Composable
private fun SettingsSwitchIcon(
    icon: ImageVector,
    on: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val off = settingsOffIconFor(icon)
    if (off == null) {
        RiffIcon(icon, tint = tint, modifier = modifier)
        return
    }
    val motion = LocalMotionPolicy.current
    val shown = remember { Animatable(if (on) 1f else 0f) }
    LaunchedEffect(on) {
        shown.animateTo(
            if (on) 1f else 0f,
            if (motion.reduced) GlassMotion.timed(GlassMotion.selectionMs, motion) else GlassMotion.pop(motion),
        )
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        RiffIcon(
            off,
            tint = tint,
            modifier = Modifier.matchParentSize().graphicsLayer {
                val p = shown.value
                alpha = (1f - p).coerceIn(0f, 1f)
                if (!motion.reduced) {
                    val s = (1f - RiffRedesignSettings.iconSwapShrink * p).coerceAtLeast(RiffRedesignSettings.iconSwapMinScale)
                    scaleX = s
                    scaleY = s
                    rotationZ = -RiffRedesignSettings.iconSwapTurn * p
                }
            },
        )
        RiffIcon(
            icon,
            tint = tint,
            modifier = Modifier.matchParentSize().graphicsLayer {
                val p = shown.value
                alpha = p.coerceIn(0f, 1f)
                if (!motion.reduced) {
                    val s = (1f - RiffRedesignSettings.iconSwapShrink * (1f - p)).coerceAtLeast(RiffRedesignSettings.iconSwapMinScale)
                    scaleX = s
                    scaleY = s
                    rotationZ = RiffRedesignSettings.iconSwapTurn * (1f - p)
                }
            },
        )
    }
}

/** Phone-style spring-popping icon badge (`SettingsBento.kt SettingIcon`) with animated ON/OFF glyph swap. */
@Composable
private fun SettingsIconBadge(
    icon: ImageVector,
    on: Boolean = true,
    tint: Color = LocalAccent.current,
) {
    val motion = LocalMotionPolicy.current
    val scale = remember { Animatable(1f) }
    val turn = remember { Animatable(0f) }
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(on) {
        if (!settled) {
            settled = true
            return@LaunchedEffect
        }
        if (motion.reduced) return@LaunchedEffect
        launch {
            scale.animateTo(
                if (on) RiffRedesignSettings.iconPopUpScale else RiffRedesignSettings.iconPopDownScale,
                GlassMotion.timed(GlassMotion.pressMs, motion),
            )
            scale.animateTo(1f, GlassMotion.pop(motion))
        }
        launch {
            turn.animateTo(
                if (on) RiffRedesignSettings.iconPopUpTilt else RiffRedesignSettings.iconPopDownTilt,
                GlassMotion.timed(GlassMotion.pressMs, motion),
            )
            turn.animateTo(0f, GlassMotion.pop(motion))
        }
    }
    val iconColor by animateColorAsState(
        if (on) tint else RiffColors.muted,
        GlassMotion.timed(GlassMotion.selectionMs, motion),
        label = "settings_icon_tint",
    )
    val badgeBg by animateColorAsState(
        if (on) tint.copy(alpha = RiffRedesignSettings.badgeOnAlpha) else RiffColors.white.copy(alpha = RiffRedesignSettings.badgeOffAlpha),
        GlassMotion.timed(GlassMotion.selectionMs, motion),
        label = "settings_badge_bg",
    )
    Box(
        Modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                rotationZ = turn.value
            }
            .size(RiffRedesignSettings.badgeSize)
            .clip(CircleShape)
            .background(badgeBg, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        SettingsSwitchIcon(icon, on = on, tint = iconColor, modifier = Modifier.size(RiffRedesignSettings.badgeIcon))
    }
}

@Composable
private fun SettingsQuickButton(
    label: String,
    icon: ImageVector,
    on: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val accent = LocalAccent.current
    val motion = LocalMotionPolicy.current
    val shape = RoundedCornerShape(RiffRedesignSettings.tileCorner)
    val scale = remember { Animatable(1f) }
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(on) {
        if (!settled) {
            settled = true
            return@LaunchedEffect
        }
        if (motion.reduced) return@LaunchedEffect
        scale.animateTo(if (on) RiffRedesignSettings.iconPopUpScale else RiffRedesignSettings.iconPopDownScale, GlassMotion.timed(GlassMotion.pressMs, motion))
        scale.animateTo(1f, GlassMotion.pop(motion))
    }
    val wash by animateColorAsState(
        if (on) accent.copy(alpha = RiffGlassButton.PRIMARY_TINT_ALPHA) else Color.Transparent,
        GlassMotion.timed(GlassMotion.selectionMs, motion),
        label = "quick_btn_wash",
    )
    val edge by animateColorAsState(
        if (on) accent.copy(alpha = RiffRedesignSettings.tileLitRimAlpha) else RiffColors.white.copy(alpha = RiffRedesignSettings.tileRimAlpha),
        GlassMotion.timed(GlassMotion.selectionMs, motion),
        label = "quick_btn_rim",
    )
    Column(
        modifier
            .height(RiffRedesignSettings.quickHeight)
            .riffGlass(RiffGlassRole.Card, shape)
            .background(wash, shape)
            .border(if (on) RiffRedesignSettings.tileLitRimWidth else RiffRedesignShell.hairline, edge, shape)
            .riffClickable(focusShape = shape, role = Role.Switch, label = label, enabled = enabled, onClick = onClick)
            .semantics {
                contentDescription = label
                stateDescription = if (on) "On" else "Off"
                toggleableState = ToggleableState(on)
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RiffRedesignSettings.quickGap, Alignment.CenterVertically),
    ) {
        SettingsSwitchIcon(
            icon = icon,
            on = on,
            tint = RiffColors.white,
            modifier = Modifier
                .size(RiffRedesignSettings.quickIcon)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    rotationZ = (scale.value - 1f) * -RiffRedesignSettings.iconSwapTurn
                },
        )
        RiffText(label, style = RiffRedesignSettings.quickLabelStyle, color = RiffColors.white, tracked = false, maxLines = 1)
    }
}

/** Phone-style Kyant liquid glass bento tile (`SettingsBento.kt BentoTile`) with animated lit wash/edge. */
@Composable
private fun SettingsGlassTile(
    lit: Boolean = false,
    tint: Color = LocalAccent.current,
    padX: androidx.compose.ui.unit.Dp = RiffRedesignSettings.tilePad,
    padY: androidx.compose.ui.unit.Dp = RiffRedesignSettings.tilePad,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    modifier: Modifier = Modifier,
    semanticLabel: String? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val motion = LocalMotionPolicy.current
    val shape = RoundedCornerShape(RiffRedesignSettings.tileCorner)
    val washTop by animateColorAsState(
        if (lit) tint.copy(alpha = RiffRedesignSettings.tileLitGradTopAlpha) else Color.Transparent,
        GlassMotion.timed(GlassMotion.selectionMs, motion),
        label = "settings_tile_wash_top",
    )
    val washBot by animateColorAsState(
        if (lit) tint.copy(alpha = RiffRedesignSettings.tileLitGradBotAlpha) else Color.Transparent,
        GlassMotion.timed(GlassMotion.selectionMs, motion),
        label = "settings_tile_wash_bot",
    )
    val edge by animateColorAsState(
        if (lit) tint.copy(alpha = RiffRedesignSettings.tileLitRimAlpha) else RiffColors.white.copy(alpha = RiffRedesignSettings.tileRimAlpha),
        GlassMotion.timed(GlassMotion.selectionMs, motion),
        label = "settings_tile_edge",
    )
    val washBrush = remember(washTop, washBot) { Brush.verticalGradient(listOf(washTop, washBot)) }
    Column(
        modifier
            .riffGlass(RiffGlassRole.Card, shape)
            .background(RiffColors.white.copy(alpha = RiffRedesignSettings.tileBgAlpha), shape)
            .background(washBrush, shape)
            .border(if (lit) RiffRedesignSettings.tileLitRimWidth else RiffRedesignShell.hairline, edge, shape)
            .then(
                if (onClick != null) Modifier.riffClickable(focusShape = shape, role = Role.Button, label = semanticLabel, onClick = onClick)
                else Modifier,
            )
            .padding(horizontal = padX, vertical = padY),
        verticalArrangement = verticalArrangement,
        content = content,
    )
}

/** Kyant 2.0.1 liquid glass switch with full accessibility semantics. */
@Composable
private fun SettingsSwitchPill(
    checked: Boolean,
    label: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    val shape = RoundedCornerShape(RiffRedesignSettings.switchCorner)
    Box(
        Modifier
            .riffClickable(focusShape = shape, role = Role.Switch, label = label, hover = HoverKind.None) {
                onCheckedChange(!checked)
            }
            .semantics {
                role = Role.Switch
                contentDescription = label
                stateDescription = if (checked) "On" else "Off"
                toggleableState = ToggleableState(checked)
            },
        contentAlignment = Alignment.Center,
    ) {
        RiffLiquidSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** Phone-style bento toggle tile (`SettingsBento.kt BentoToggle`): icon + Kyant liquid switch across the top, title & help full-width underneath. */
@Composable
private fun SettingsToggleTile(
    title: String,
    help: String,
    icon: ImageVector,
    checked: Boolean,
    query: String,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    SettingsGlassTile(
        lit = checked,
        tint = accent,
        padX = RiffRedesignSettings.tileTogglePadX,
        padY = RiffRedesignSettings.tileTogglePadY,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .heightIn(min = RiffRedesignSettings.tileToggleMinHeight)
            .semantics { toggleableState = ToggleableState(checked) },
        semanticLabel = title,
        onClick = { onCheckedChange(!checked) },
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SettingsIconBadge(icon, on = checked, tint = accent)
            SettingsSwitchPill(checked, title, onCheckedChange)
        }
        Spacer(Modifier.height(RiffRedesignSettings.bentoGap))
        Column(Modifier.fillMaxWidth()) {
            RiffText(
                text = highlightMatch(title, query, accent),
                style = RiffRedesignSettings.tileTitleStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 2,
            )
            if (help.isNotBlank()) {
                Spacer(Modifier.height(RiffRedesignSettings.helpTop))
                RiffText(
                    text = help,
                    style = RiffRedesignSettings.tileHelpStyle,
                    color = RiffColors.muted,
                    tracked = false,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun SettingsLinkTile(
    title: String,
    help: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    SettingsGlassTile(
        verticalArrangement = Arrangement.Center,
        modifier = modifier.heightIn(min = RiffRedesignSettings.tileToggleMinHeight),
        semanticLabel = title,
        onClick = onClick,
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap),
        ) {
            SettingsIconBadge(icon, on = true, tint = accent)
            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                RiffText(title, style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                if (help.isNotBlank()) {
                    Spacer(Modifier.height(RiffRedesignSettings.helpTop))
                    RiffText(help, style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
                }
            }
            RiffIcon(RiffIcons.ChevronRight, tint = RiffColors.muted, modifier = Modifier.size(RiffRedesignSettings.chevSize))
        }
    }
}

internal fun boostPercentAt(fraction: Float): Int = (100 + (fraction * 200f).roundToInt()).coerceIn(100, 300)

/** Kyant 2.0.1 liquid slider inside a phone-style glass bento tile. */
@Composable
internal fun SettingsSliderTile(
    title: String,
    icon: ImageVector,
    valueLabel: String,
    fraction: Float,
    ticks: List<String>,
    onFractionChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    /** Owner, 11 December 2026: the label read from the thumb, so it moves with it rather than with the saved value. */
    labelAt: ((Float) -> String)? = null,
) {
    val accent = LocalAccent.current
    var held by remember { mutableStateOf(false) }
    // Owner, 11 December 2026 (the boost slider trailed the cursor): one state for the whole life of the tile. Keyed
    // on the saved value, it was replaced on every saved step while the drag kept writing to the first one, so the thumb
    // moved only as fast as the setting was saved. The saved value now comes in only while the thumb is not held.
    var localFrac by remember { mutableFloatStateOf(fraction.coerceIn(0f, 1f)) }
    val currentOnFractionChange by rememberUpdatedState(onFractionChange)
    // Owner, later the same day (after a drag the thumb ran back and crept forward): every step was saved, and the
    // saves came back one by one after the hand let go. Sends are spaced, the last one goes on release, and saved
    // values are taken again only once the last one sent has come back.
    val sent = remember { object { var at = 0L; var value = Float.NaN } }
    fun send(next: Float, now: Boolean) {
        val time = System.nanoTime()
        if (!now && time - sent.at < RiffRedesignSettings.sliderSendEveryMs * 1_000_000L) return
        sent.at = time; sent.value = next
        currentOnFractionChange(next)
    }
    LaunchedEffect(fraction) {
        if (held) return@LaunchedEffect
        if (!sent.value.isNaN() && kotlin.math.abs(fraction - sent.value) > RiffRedesignSettings.sliderSavedSlack) return@LaunchedEffect
        sent.value = Float.NaN
        localFrac = fraction.coerceIn(0f, 1f)
    }

    SettingsGlassTile(modifier = modifier) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap),
        ) {
            SettingsIconBadge(icon, on = true, tint = accent)
            RiffText(
                title,
                style = RiffRedesignSettings.tileTitleStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
                modifier = Modifier.weight(RiffRedesignShell.fullFraction),
            )
            RiffText(labelAt?.invoke(localFrac) ?: valueLabel, style = RiffRedesignSettings.valueStyle, color = accent, tracked = false, maxLines = 1)
        }
        Spacer(Modifier.height(RiffRedesignSettings.sliderTop))
        Box(
            Modifier
                .fillMaxWidth()
                .height(RiffRedesignSettings.sliderHeight)
                // Desktop list G1: Settings is one long page, so the wheel always scrolls it and never moves a slider.
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        held = true
                        fun updateAt(x: Float) {
                            val next = liquidFractionAt(x, size.width.toFloat(), RiffLiquidSlider.thumb.width.toPx())
                            localFrac = next
                            send(next, now = false)
                        }
                        updateAt(down.position.x)
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                change.consume()
                                updateAt(change.position.x)
                            }
                        } finally {
                            held = false
                            send(localFrac, now = true)
                        }
                    }
                }
                .riffFocusRing(RiffRadius.pill)
                .semantics {
                    contentDescription = title; stateDescription = labelAt?.invoke(localFrac) ?: valueLabel
                    progressBarRangeInfo = ProgressBarRangeInfo(localFrac, 0f..1f)
                    setProgress { next -> localFrac = next.coerceIn(0f, 1f); send(localFrac, now = true); true }
                }
                .onPreviewKeyEvent { event ->
                    val by = when (event.key) {
                        Key.DirectionRight, Key.DirectionUp -> .02f
                        Key.DirectionLeft, Key.DirectionDown -> -.02f
                        Key.PageUp -> .1f
                        Key.PageDown -> -.1f
                        Key.MoveHome -> -1f
                        Key.MoveEnd -> 1f
                        else -> return@onPreviewKeyEvent false
                    }
                    if (event.type == KeyEventType.KeyDown) { localFrac = (localFrac + by).coerceIn(0f, 1f); send(localFrac, now = true) }
                    true
                }
                .focusable(),
            contentAlignment = Alignment.CenterStart,
        ) {
            LiquidSliderFace(
                fraction = localFrac,
                held = held,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (ticks.isNotEmpty()) {
            Spacer(Modifier.height(RiffRedesignSettings.helpTop))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = RiffRedesignSettings.hdPadX),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ticks.forEach { tick ->
                    RiffText(
                        tick,
                        style = RiffRedesignSettings.tickStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignSettings.sliderTickAlpha),
                        tracked = false,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Exact phone `SettingsSound.kt BoostTile`: open rounded arc ring with Lavender-Accent sweep gradient and Off/% center. */
@Composable
private fun VolumeBoosterTile(
    enabled: Boolean,
    percent: Int,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val motion = LocalMotionPolicy.current
    val fill by animateFloatAsState(
        if (enabled) ((percent - 100f) / 200f).coerceIn(0.04f, 1f) else 0f,
        GlassMotion.settle(motion),
        label = "boost_dial_fill",
    )
    val sweepBrush = remember(accent) {
        Brush.sweepGradient(listOf(RiffRedesignSettings.lavender, accent, RiffRedesignSettings.lavender))
    }
    SettingsGlassTile(
        lit = enabled,
        tint = accent,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier,
        semanticLabel = "Volume booster",
        onClick = { onToggle(!enabled) },
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SettingsIconBadge(RiffIcons.Volume, on = enabled, tint = accent)
            SettingsSwitchPill(enabled, "Volume booster", onToggle)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(vertical = RiffRedesignSettings.dialTop),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(RiffRedesignSettings.dialSize), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val strokeW = RiffRedesignSettings.dialRingWidth.toPx()
                    val inset = strokeW / 2f
                    val arcSize = Size(size.width - strokeW, size.height - strokeW)
                    drawArc(
                        color = RiffColors.white.copy(alpha = RiffRedesignSettings.dialTrackAlpha),
                        startAngle = 135f,
                        sweepAngle = 270f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round),
                    )
                    if (fill > 0.001f) {
                        drawArc(
                            brush = sweepBrush,
                            startAngle = 135f,
                            sweepAngle = 270f * fill,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round),
                        )
                    }
                }
                RiffText(
                    text = if (enabled) "$percent%" else "Off",
                    style = RiffRedesignSettings.dialValueStyle,
                    color = RiffColors.white,
                    tracked = false,
                )
            }
        }
        Column(Modifier.fillMaxWidth()) {
            RiffText("Volume booster", style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
            Spacer(Modifier.height(RiffRedesignSettings.helpTop))
            RiffText(
                "Louder than Windows allows, without clipping",
                style = RiffRedesignSettings.tileHelpStyle,
                color = RiffColors.muted,
                tracked = false,
                maxLines = 2,
            )
        }
    }
}

@Composable
private fun EqualizerTile(
    summary: String,
    bars: List<Float>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val barShape = RoundedCornerShape(RiffRedesignSettings.eqCorner)
    SettingsGlassTile(modifier = modifier, semanticLabel = "Equalizer", onClick = onClick) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap),
        ) {
            SettingsIconBadge(RiffIcons.GraphicEq, on = true, tint = accent)
            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                RiffText("Equalizer", style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
                Spacer(Modifier.height(RiffRedesignSettings.helpTop))
                RiffText(summary, style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
            }
            RiffIcon(RiffIcons.ChevronRight, tint = RiffColors.muted, modifier = Modifier.size(RiffRedesignSettings.chevSize))
        }
        Spacer(Modifier.height(RiffRedesignSettings.eqTop))
        Row(
            Modifier.fillMaxWidth().height(RiffRedesignSettings.eqHeight),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.eqGap),
            verticalAlignment = Alignment.Bottom,
        ) {
            bars.forEach { frac ->
                Box(
                    Modifier
                        .weight(RiffRedesignShell.fullFraction)
                        .fillMaxHeight(frac.coerceIn(0.15f, 1f))
                        .clip(barShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(accent, accent.copy(alpha = RiffRedesignSettings.eqBotAlpha)),
                            ),
                            barShape,
                        ),
                )
            }
        }
    }
}

/** Exact phone `SettingsSound.kt BlendTile`: live morphing crossfade / S-curve / Automix beat-ticks curves. */
@Composable
internal fun BlendBetweenSongsTile(
    enabled: Boolean,
    mode: BlendMode,
    blendLengthMs: Int,
    onToggle: (Boolean) -> Unit,
    onSelectMode: (BlendMode) -> Unit,
    onLengthChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val motion = LocalMotionPolicy.current
    val modes = listOf(BlendMode.Crossfade to "Crossfade", BlendMode.Smart to "Smart", BlendMode.Automix to "Automix")
    val helpLine = when {
        !enabled -> "Songs play back to back with no blend"
        mode == BlendMode.Automix -> "The ending song and the next one, mixed on the beat"
        mode == BlendMode.Smart -> "The ending song and the next one, blended cleanly"
        else -> "${(blendLengthMs / 1000f).roundToInt()} s crossfade on every song"
    }
    val curve by animateFloatAsState(
        if (mode == BlendMode.Crossfade) 0f else 1f,
        GlassMotion.settle(motion),
        label = "blend_curve",
    )
    val beats by animateFloatAsState(
        if (mode == BlendMode.Automix) 1f else 0f,
        GlassMotion.settle(motion),
        label = "blend_beats",
    )
    val span by animateFloatAsState(
        if (mode == BlendMode.Crossfade) ((blendLengthMs / 1000f) / 12f).coerceIn(0.15f, 1f) else 0.6f,
        GlassMotion.settle(motion),
        label = "blend_span",
    )
    val lineAlpha by animateFloatAsState(
        if (enabled) 1f else RiffRedesignSettings.blendOffAlpha,
        GlassMotion.timed(GlassMotion.selectionMs, motion),
        label = "blend_alpha",
    )

    SettingsGlassTile(lit = enabled, tint = RiffRedesignSettings.lavender, modifier = modifier) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap),
        ) {
            SettingsIconBadge(RiffIcons.ShuffleOn, on = enabled, tint = RiffRedesignSettings.lavender)
            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                RiffText("Blend between songs", style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
                Spacer(Modifier.height(RiffRedesignSettings.helpTop))
                RiffText(helpLine, style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
            }
            SettingsSwitchPill(enabled, "Blend between songs", onToggle)
        }
        Spacer(Modifier.height(RiffRedesignSettings.waveTop))
        Canvas(Modifier.fillMaxWidth().height(RiffRedesignSettings.waveHeight)) {
            val w = size.width
            val h = size.height
            val overlapW = (w * span).coerceIn(w * 0.12f, w)
            val start = (w - overlapW) / 2f
            val strokePx = RiffRedesignSettings.waveStroke.toPx()
            val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)
            fun level(x: Float, outgoing: Boolean): Float {
                val p = ((x - start) / overlapW).coerceIn(0f, 1f)
                val straight = if (outgoing) 1f - p else p
                val bent = if (outgoing) cos(p * PI.toFloat() / 2f) else sin(p * PI.toFloat() / 2f)
                return straight + (bent - straight) * curve
            }
            for (outgoing in listOf(true, false)) {
                val path = Path()
                var x = 0f
                while (x <= w) {
                    val y = h - level(x, outgoing) * h
                    if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                    x += 4f
                }
                val color = if (outgoing) accent else RiffRedesignSettings.lavender
                drawPath(path, color.copy(alpha = lineAlpha), style = stroke)
            }
            if (beats > 0.01f) {
                val tickH = RiffRedesignSettings.blendBeatTickHeight.toPx()
                for (i in 0..8) {
                    val bx = start + overlapW * i / 8f
                    drawLine(
                        color = RiffColors.white.copy(alpha = RiffRedesignSettings.blendBeatTickAlpha * beats * lineAlpha),
                        start = Offset(bx, 0f),
                        end = Offset(bx, tickH),
                        strokeWidth = strokePx / 2f,
                    )
                }
            }
        }
        Spacer(Modifier.height(RiffRedesignSettings.helpTop))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            RiffText("Ending song", style = RiffRedesignSettings.tileHelpStyle, color = accent, tracked = false)
            RiffText("Next song", style = RiffRedesignSettings.tileHelpStyle, color = RiffRedesignSettings.lavender, tracked = false)
        }
        Spacer(Modifier.height(RiffRedesignSettings.segTop))
        RiffSegmented(
            labels = modes.map { it.second },
            selected = modes.indexOfFirst { it.first == mode }.coerceAtLeast(0),
            // Choosing a mode also turns blending on; a second command here put the old mode back.
            onSelect = { idx -> onSelectMode(modes[idx].first) },
            tag = "settings_blend_mode",
        )
        if (enabled && mode == BlendMode.Crossfade) {
            Spacer(Modifier.height(RiffSpace.item))
            RiffSlider(
                label = "Blend length",
                value = (blendLengthMs / 1000f).coerceIn(1f, 12f),
                range = 1f..12f,
                onChange = { sec -> onLengthChange((sec.roundToInt().coerceIn(1, 12)) * 1000) },
                step = 1f,
                snap = { kotlin.math.round(it) },
                valueText = { "${it.roundToInt()} s" },
            )
        }
    }
}

/** One setting with a few choices, in a tile like the switches'. */
@Composable
private fun SettingsChoiceTile(title: String, help: String, icon: ImageVector, labels: List<String>, selected: Int, onSelect: (Int) -> Unit, tag: String,
    query: String, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    SettingsGlassTile(modifier = modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap)) {
            SettingsIconBadge(icon, on = true, tint = accent)
            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                RiffText(highlightMatch(title, query, accent), style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
                Spacer(Modifier.height(RiffRedesignSettings.helpTop))
                RiffText(help, style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false, maxLines = 3)
            }
        }
        Spacer(Modifier.height(RiffRedesignSettings.segTop))
        RiffSegmented(labels = labels, selected = selected, onSelect = onSelect, tag = tag)
    }
}

/** Off, only where songs begin and end, or also the gaps inside them. */
@Composable
internal fun SkipSilenceTile(state: DesktopSettings, query: String, dispatch: HostCommandSink) {
    SettingsChoiceTile(
        title = "Skip silence",
        help = "Between songs trims quiet starts and ends. Everywhere also cuts quiet gaps inside a song",
        icon = RiffIcons.ContentCut,
        labels = listOf("Off", "Between songs", "Everywhere"),
        selected = if (state.skipAllSilence) 2 else if (state.skipEndSilence) 1 else 0,
        onSelect = { choice ->
            if (state.skipEndSilence != (choice > 0)) dispatch(DesktopCommand.SetSkipEndSilence(choice > 0))
            if (state.skipAllSilence != (choice == 2)) dispatch(DesktopCommand.SetSkipAllSilence(choice == 2))
        },
        tag = "settings_skip_silence",
        query = query,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Exact phone `SettingsSound.kt LyricsPreviewTile`: Mint glass preview reacting live to "Blur other lyric lines". */
@Composable
private fun PhoneLyricsPreviewTile(
    blur: Boolean,
    modifier: Modifier = Modifier,
) {
    val otherAlpha = if (blur) RiffRedesignSettings.lyricsPreviewBlurAlpha else RiffRedesignSettings.lyricsPreviewOtherAlpha
    val otherColor = RiffColors.white.copy(alpha = otherAlpha)
    SettingsGlassTile(lit = true, tint = RiffRedesignSettings.mint, modifier = modifier) {
        RiffText("Preview", style = RiffRedesignSettings.tileHelpStyle, color = RiffRedesignSettings.mint, tracked = false)
        Column(
            Modifier.fillMaxWidth().padding(vertical = RiffSpace.item),
            verticalArrangement = Arrangement.spacedBy(RiffSpace.tight),
        ) {
            RiffText("Under the streetlights we keep driving", style = RiffRedesignSettings.tileTitleStyle, color = otherColor, tracked = false)
            RiffText("Every word lights up as the song sings it", style = RiffRedesignSettings.sectionHeadingStyle, color = RiffColors.white, tracked = false)
            RiffText("And the quiet lines soften into the glow", style = RiffRedesignSettings.tileTitleStyle, color = otherColor, tracked = false)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(RiffSpace.tight)) {
            repeat(3) {
                Box(
                    Modifier
                        .size(RiffRedesignSettings.lyricsPreviewDotSize)
                        .clip(CircleShape)
                        .background(RiffColors.white.copy(alpha = RiffRedesignSettings.lyricsPreviewDotAlpha), CircleShape),
                )
            }
        }
    }
}
