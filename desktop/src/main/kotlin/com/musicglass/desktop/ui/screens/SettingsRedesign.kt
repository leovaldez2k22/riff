@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
import kotlinx.coroutines.launch
import kotlin.math.PI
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
    val glassIntensityOverride: Int? = null,
    val frostedGlassOverride: Boolean? = null,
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

private data class SettingsSearchEntry(val label: String, val tile: SettingsTile)

private val redesignSearchEntries = listOf(
    SettingsSearchEntry("Volume booster", SettingsTile.Sound),
    SettingsSearchEntry("Equalizer", SettingsTile.Sound),
    SettingsSearchEntry("Normalize volume", SettingsTile.Sound),
    SettingsSearchEntry("Boost level", SettingsTile.Sound),
    SettingsSearchEntry("Blend between songs", SettingsTile.Playback),
    SettingsSearchEntry("Automix", SettingsTile.Playback),
    SettingsSearchEntry("Crossfade", SettingsTile.Playback),
    SettingsSearchEntry("Get downloads ready while idle", SettingsTile.Playback),
    SettingsSearchEntry("Pause when muted", SettingsTile.Playback),
    SettingsSearchEntry("Skip silence at the end of songs", SettingsTile.Playback),
    SettingsSearchEntry("Skip all silence", SettingsTile.Playback),
    SettingsSearchEntry("Wi-Fi sync", SettingsTile.Devices),
    SettingsSearchEntry("Bluetooth resume", SettingsTile.Devices),
    SettingsSearchEntry("Glass intensity", SettingsTile.Look),
    SettingsSearchEntry("Frosted glass", SettingsTile.Look),
    SettingsSearchEntry("Calm transitions", SettingsTile.Look),
    SettingsSearchEntry("Reduce motion", SettingsTile.Look),
    SettingsSearchEntry("High-contrast controls", SettingsTile.Look),
    SettingsSearchEntry("Blur other lyric lines", SettingsTile.Lyrics),
    SettingsSearchEntry("Lyric line in player", SettingsTile.Lyrics),
    SettingsSearchEntry("Lyrics translation", SettingsTile.Lyrics),
    SettingsSearchEntry("Downloads folder", SettingsTile.Downloads),
    SettingsSearchEntry("Stream quality", SettingsTile.Downloads),
    SettingsSearchEntry("Data saver", SettingsTile.Downloads),
    SettingsSearchEntry("Listening history", SettingsTile.Library),
    SettingsSearchEntry("Blocked songs", SettingsTile.Library),
    SettingsSearchEntry("Search suggestions", SettingsTile.Library),
    SettingsSearchEntry("Scrobbling", SettingsTile.Library),
    SettingsSearchEntry("Diagnostics", SettingsTile.About),
    SettingsSearchEntry("Stats for nerds", SettingsTile.About),
    SettingsSearchEntry("Close to tray", SettingsTile.About),
    SettingsSearchEntry("Always on top", SettingsTile.About),
    SettingsSearchEntry("Global shortcuts", SettingsTile.About),
)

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
    SettingsTile.Look -> "Glass ${(state.glassIntensity * 100f).roundToInt().coerceIn(0, 150)}%"
    SettingsTile.Lyrics -> if (state.playerLyricLine) "Line in the player" else if (state.lyricsBlur) "Blur on" else "Default"
    SettingsTile.Downloads -> if (state.dataSaver) "Data saver on" else "${state.unmeteredQuality.name} quality"
    SettingsTile.Library -> if (neverPlayCount > 0) "$neverPlayCount not interested" else "History & privacy"
    SettingsTile.About -> DesktopBuildIdentity.version()?.toString() ?: "0.50.0"
}

/**
 * Locked Redesign v2 Settings screen (`09-settings-sound.png`, `09-settings-playback.png`,
 * `09-settings-search.png`, `LOCKED.md` "Settings").
 * Left 600 dp column = opening page (account, Quick 4-up, search, Moods, 2×4 section tiles, build line).
 * Right column = continuous 3-column bento of all 8 sections; left tiles scroll to and highlight the top section.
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
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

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

    val rightScroll = rememberScrollState()
    val sectionOffsets = remember { HashMap<SettingsTile, Int>() }
    val scrollTargetTopPx = with(density) { RiffRedesignSettings.scrollTargetTop.toPx() }.roundToInt()

    // Jump to requested section (from gallery, search match, or deep-link SettingsSection).
    var initialScrollDone by remember(gallery?.initialSection, section) { mutableStateOf(false) }
    LaunchedEffect(activeTile, sectionOffsets.size, initialScrollDone) {
        if (!initialScrollDone && activeTile != SettingsTile.Sound) {
            val y = sectionOffsets[activeTile]
            if (y != null && y > 0) {
                rightScroll.scrollTo((y - scrollTargetTopPx).coerceAtLeast(0))
                initialScrollDone = true
            }
        }
    }

    // Track which section sits near the top while scrolling manually.
    LaunchedEffect(rightScroll.value) {
        if (sectionOffsets.isNotEmpty() && rightScroll.isScrollInProgress) {
            val probeY = rightScroll.value + scrollTargetTopPx + 40
            val best = SettingsTile.entries
                .mapNotNull { t -> sectionOffsets[t]?.let { t to it } }
                .lastOrNull { (_, y) -> y <= probeY }?.first
            if (best != null) activeTile = best
        }
    }

    val trimmedQuery = query.trim()
    val searching = trimmedQuery.isNotEmpty()
    val matchedByTile = remember(trimmedQuery) {
        if (trimmedQuery.isBlank()) emptyMap()
        else SettingsTile.entries.associateWith { tile ->
            redesignSearchEntries.firstOrNull { it.tile == tile && it.label.contains(trimmedQuery, ignoreCase = true) }?.label
                ?: tile.label.takeIf { it.contains(trimmedQuery, ignoreCase = true) }
        }.filterValues { it != null }.mapValues { it.value!! }
    }
    LaunchedEffect(trimmedQuery, matchedByTile) {
        if (trimmedQuery.isNotEmpty()) {
            val firstTile = matchedByTile.keys.firstOrNull()
            if (firstTile != null) {
                activeTile = firstTile
                val y = sectionOffsets[firstTile]
                if (y != null) rightScroll.scrollTo((y - scrollTargetTopPx).coerceAtLeast(0))
            }
        }
    }

    val soundMoods = remember(state.savedSoundMoods) { desktopSoundMoods + state.savedSoundMoods }
    val activeSoundMood = activeSoundMood(state)
    val moodSubtitle = gallery?.activeMoodLabel
        ?: activeSoundMood?.let { "Mood on: ${it.name}" }
        ?: "Pick a sound mood"
    val buildLine = gallery?.buildLineOverride ?: run {
        val ver = DesktopBuildIdentity.version()?.toString() ?: "0.50.0"
        "${DesktopBuildIdentity.displayName} $ver \u00b7 ${DesktopBuildIdentity.platformName}"
    }

    fun jumpToTile(tile: SettingsTile) {
        activeTile = tile
        dispatch(DesktopCommand.SetSettingsSection(tile.section))
        val y = sectionOffsets[tile]
        if (y != null) {
            scope.launch { rightScroll.scrollTo((y - scrollTargetTopPx).coerceAtLeast(0)) }
        }
    }

    @Composable
    fun LeftOpeningColumn(colModifier: Modifier) {
        Column(colModifier.testTag("settings_left_column")) {
            // 1. Title (.top)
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

            // 2. Account card (.tile.acct)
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

            // 3. QUICK 4-up switches (.hd + .quick)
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
                    icon = RiffIcons.Shuffle,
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
                    label = "Saver",
                    icon = RiffIcons.Add,
                    on = state.dataSaver,
                    modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                ) {
                    dispatch(
                        DesktopCommand.SetStreamingPolicy(
                            DesktopStreamingPolicy(state.unmeteredQuality, state.meteredQuality, !state.dataSaver, state.cacheSizeBytes),
                        ),
                    )
                }
                SettingsQuickButton(
                    label = "At sign-in",
                    icon = RiffIcons.Timer,
                    on = false,
                    enabled = false,
                    modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                ) {}
            }

            // 4. Search settings field (.find)
            val findShape = RoundedCornerShape(RiffRedesignSettings.findCorner)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = RiffRedesignSettings.findTop)
                    .height(RiffRedesignSettings.findHeight)
                    .clip(findShape)
                    .background(RiffColors.white.copy(alpha = RiffRedesignSettings.tileBgAlpha), findShape)
                    .border(
                        if (searching) RiffRedesignSettings.tileLitRimWidth else RiffRedesignShell.hairline,
                        RiffColors.white.copy(alpha = if (searching) RiffRedesignSettings.findTypedRimAlpha else RiffRedesignSettings.tileRimAlpha),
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

            // 5. Moods lavender tile (.tile.moods)
            val moodsShape = RoundedCornerShape(RiffRedesignSettings.tileCorner)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = RiffRedesignSettings.moodsTop)
                    .alpha(if (searching) RiffRedesignSettings.tileDimAlpha else RiffOpacity.opaque)
                    .clip(moodsShape)
                    .background(RiffColors.white.copy(alpha = RiffRedesignSettings.tileBgAlpha), moodsShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                RiffRedesignSettings.lavender.copy(alpha = RiffRedesignSettings.moodsGradTopAlpha),
                                RiffRedesignSettings.lavender.copy(alpha = RiffRedesignSettings.moodsGradBotAlpha),
                            ),
                        ),
                        moodsShape,
                    )
                    .border(
                        RiffRedesignSettings.tileLitRimWidth,
                        RiffRedesignSettings.lavender.copy(alpha = RiffRedesignSettings.moodsRimAlpha),
                        moodsShape,
                    )
                    .riffClickable(focusShape = moodsShape, role = Role.Button, label = "Moods") { moodsOpen = !moodsOpen }
                    .padding(RiffRedesignSettings.tilePad)
                    .testTag("settings_moods_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.acctGap),
            ) {
                SettingsIconBadge(RiffIcons.StarFilled, RiffRedesignSettings.lavender)
                Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                    RiffText("Moods", style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                    Spacer(Modifier.height(RiffRedesignSettings.helpTop))
                    RiffText(moodSubtitle, style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
                }
                RiffIcon(RiffIcons.ChevronRight, tint = RiffColors.muted, modifier = Modifier.size(RiffRedesignSettings.chevSize))
            }

            if (moodsOpen) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = RiffRedesignSettings.bentoGap)
                        .clip(moodsShape)
                        .background(RiffColors.white.copy(alpha = RiffRedesignSettings.tileBgAlpha), moodsShape)
                        .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignSettings.tileRimAlpha), moodsShape)
                        .padding(RiffRedesignSettings.tileTogglePadY),
                    verticalArrangement = Arrangement.spacedBy(RiffRedesignSettings.bentoGap),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.bentoGap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        soundMoods.take(4).forEach { value ->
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

            // 6. Eight section tiles in two columns (4 rows × 2 cols, equalized row heights).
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
                            val tileShape = RoundedCornerShape(RiffRedesignSettings.tileCorner)
                            Row(
                                Modifier
                                    .weight(RiffRedesignShell.fullFraction)
                                    .fillMaxHeight()
                                    .heightIn(min = RiffRedesignSettings.secMinHeight)
                                    .alpha(if (dimmed) RiffRedesignSettings.tileDimAlpha else RiffOpacity.opaque)
                                    .clip(tileShape)
                                    .background(
                                        RiffColors.white.copy(
                                            alpha = if (isSelected) RiffRedesignSettings.secOnBgAlpha else RiffRedesignSettings.tileBgAlpha,
                                        ),
                                        tileShape,
                                    )
                                    .border(
                                        if (isSelected) RiffRedesignSettings.tileLitRimWidth else RiffRedesignShell.hairline,
                                        RiffColors.white.copy(
                                            alpha = if (isSelected) RiffRedesignSettings.secOnRimAlpha else RiffRedesignSettings.tileRimAlpha,
                                        ),
                                        tileShape,
                                    )
                                    .riffClickable(focusShape = tileShape, role = Role.Button, label = tile.label) {
                                        jumpToTile(tile)
                                    }
                                    .padding(
                                        start = RiffRedesignSettings.secPadStart,
                                        end = RiffRedesignSettings.secPadEnd,
                                        top = RiffRedesignSettings.secPadY,
                                        bottom = RiffRedesignSettings.secPadY,
                                    )
                                    .testTag("settings_tile:${tile.label}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap),
                            ) {
                                SettingsIconBadge(settingsRedesignIcon(tile), tileColor)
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

            // 7. Build version line (.build)
            RiffText(
                text = buildLine,
                style = RiffRedesignSettings.buildStyle,
                color = RiffColors.muted,
                textAlign = TextAlign.Center,
                tracked = false,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth().padding(top = RiffRedesignSettings.buildTop),
            )
        }
    }

    @Composable
    fun RightContinuousSections(colModifier: Modifier, compactBento: Boolean) {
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
        val glassPct = gallery?.glassIntensityOverride ?: (state.glassIntensity * 100f).roundToInt().coerceIn(0, 100)
        val frostedOn = gallery?.frostedGlassOverride ?: (state.glassQuality == GlassQuality.Frost || state.glassQuality == GlassQuality.Full)
        val calmOn = motionPaceFrom(state.motionPace) == MotionPace.Calm && gallery == null
        val highContrastOn = state.glassQuality == GlassQuality.Solid

        Box(colModifier.testTag("settings_right_column")) {
            Column(
                Modifier
                    .fillMaxSize()
                    .riffVerticalScroll(rightScroll),
            ) {
                // === 1. SOUND ===
                SettingsSectionHeader(
                    tile = SettingsTile.Sound,
                    first = true,
                    onPositioned = { sectionOffsets[SettingsTile.Sound] = it },
                )
                if (compactBento) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
                        VolumeBoosterTile(state.volumeBoost, boostPct, { dispatch(DesktopCommand.SetVolumeBoost(it)) }, Modifier.fillMaxWidth())
                        EqualizerTile(eqSummary, eqBars, { activeDialog = "eq" }, Modifier.fillMaxWidth())
                        SettingsToggleTile("Normalize volume", "Every song at the same loudness", RiffIcons.GraphicEq, state.normalizationEnabled, trimmedQuery, { dispatch(DesktopCommand.SetNormalization(it)) }, Modifier.fillMaxWidth())
                        SettingsSliderTile("Boost level", RiffIcons.Volume, "$boostPct%", ((boostPct - 100f) / 200f).coerceIn(0f, 1f), listOf("100%", "200%", "300%"), { frac -> dispatch(DesktopCommand.SetBoostPercent((100 + (frac * 200f).roundToInt()).coerceIn(100, 300))) }, Modifier.fillMaxWidth())
                    }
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
                                    icon = RiffIcons.GraphicEq,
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
                                    onFractionChange = { frac ->
                                        dispatch(DesktopCommand.SetBoostPercent((100 + (frac * 200f).roundToInt()).coerceIn(100, 300)))
                                    },
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                            }
                        }
                    }
                }

                // === 2. PLAYBACK ===
                SettingsSectionHeader(
                    tile = SettingsTile.Playback,
                    first = false,
                    onPositioned = { sectionOffsets[SettingsTile.Playback] = it },
                )
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    if (compactBento) {
                        BlendBetweenSongsTile(
                            enabled = state.crossfadeEnabled,
                            mode = state.blendMode,
                            onToggle = { dispatch(DesktopCommand.SetBlend(state.blendMode, state.blendLengthMs, it)) },
                            onSelectMode = { dispatch(DesktopCommand.SetBlend(it, state.blendLengthMs, true)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        SettingsToggleTile("Get downloads ready while idle", "Reads each song's start and end ahead", RiffIcons.Download, state.analyseAhead, trimmedQuery, { dispatch(DesktopCommand.SetAnalyseAhead(it)) }, Modifier.fillMaxWidth())
                        SettingsToggleTile("Pause when muted", "Muting Windows pauses; unmuting plays", RiffIcons.VolumeDown, state.pauseOnMute, trimmedQuery, { dispatch(DesktopCommand.SetRouteOptions(state.resumeOutput, it)) }, Modifier.fillMaxWidth())
                        SettingsToggleTile("Skip silence at the end of songs", "", RiffIcons.Next, state.skipEndSilence, trimmedQuery, { dispatch(DesktopCommand.SetSkipEndSilence(it)) }, Modifier.fillMaxWidth())
                        SettingsToggleTile("Skip all silence", "Cuts quiet gaps inside songs too", RiffIcons.Sort, state.skipAllSilence, trimmedQuery, { dispatch(DesktopCommand.SetSkipAllSilence(it)) }, Modifier.fillMaxWidth())
                    } else {
                        Row(
                            Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(gap),
                        ) {
                            BlendBetweenSongsTile(
                                enabled = state.crossfadeEnabled,
                                mode = state.blendMode,
                                onToggle = { dispatch(DesktopCommand.SetBlend(state.blendMode, state.blendLengthMs, it)) },
                                onSelectMode = { dispatch(DesktopCommand.SetBlend(it, state.blendLengthMs, true)) },
                                modifier = Modifier.weight(2f).fillMaxHeight(),
                            )
                            Column(
                                Modifier.weight(1f).fillMaxHeight(),
                                verticalArrangement = Arrangement.spacedBy(gap),
                            ) {
                                SettingsToggleTile(
                                    title = "Get downloads ready while idle",
                                    help = "Reads each song's start and end ahead",
                                    icon = RiffIcons.Download,
                                    checked = state.analyseAhead,
                                    query = trimmedQuery,
                                    onCheckedChange = { dispatch(DesktopCommand.SetAnalyseAhead(it)) },
                                    modifier = Modifier.fillMaxWidth().weight(1f),
                                )
                                SettingsToggleTile(
                                    title = "Pause when muted",
                                    help = "Muting Windows pauses; unmuting plays",
                                    icon = RiffIcons.VolumeDown,
                                    checked = state.pauseOnMute,
                                    query = trimmedQuery,
                                    onCheckedChange = { dispatch(DesktopCommand.SetRouteOptions(state.resumeOutput, it)) },
                                    modifier = Modifier.fillMaxWidth().weight(1f),
                                )
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(gap),
                        ) {
                            SettingsToggleTile(
                                title = "Skip silence at the end of songs",
                                help = "",
                                icon = RiffIcons.Next,
                                checked = state.skipEndSilence,
                                query = trimmedQuery,
                                onCheckedChange = { dispatch(DesktopCommand.SetSkipEndSilence(it)) },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                            SettingsToggleTile(
                                title = "Skip all silence",
                                help = "Cuts quiet gaps inside songs too",
                                icon = RiffIcons.Sort,
                                checked = state.skipAllSilence,
                                query = trimmedQuery,
                                onCheckedChange = { dispatch(DesktopCommand.SetSkipAllSilence(it)) },
                                modifier = Modifier.weight(2f).fillMaxHeight(),
                            )
                        }
                    }
                }

                // === 3. DEVICES ===
                SettingsSectionHeader(
                    tile = SettingsTile.Devices,
                    first = false,
                    onPositioned = { sectionOffsets[SettingsTile.Devices] = it },
                )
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
                        icon = RiffIcons.Shuffle,
                        checked = state.resumeOutput,
                        query = trimmedQuery,
                        onCheckedChange = { dispatch(DesktopCommand.SetRouteOptions(it, state.pauseOnMute)) },
                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                    )
                }

                // === 4. LOOK & FEEL ===
                SettingsSectionHeader(
                    tile = SettingsTile.Look,
                    first = false,
                    onPositioned = { sectionOffsets[SettingsTile.Look] = it },
                )
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    SettingsBentoRow(compact = compactBento, gap = gap) {
                        SettingsSliderTile(
                            title = "Glass intensity",
                            icon = RiffIcons.Palette,
                            valueLabel = "$glassPct%",
                            fraction = (glassPct / 100f).coerceIn(0f, 1f),
                            ticks = listOf("0%", "50%", "100%"),
                            onFractionChange = { frac -> dispatch(DesktopCommand.SetGlassIntensity(frac)) },
                            modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(2f).fillMaxHeight(),
                        )
                        SettingsToggleTile(
                            title = "Frosted glass",
                            help = "Blur behind the glass",
                            icon = RiffIcons.Palette,
                            checked = frostedOn,
                            query = trimmedQuery,
                            onCheckedChange = { on ->
                                dispatch(DesktopCommand.SetGlassQuality(if (on) GlassQuality.Full else GlassQuality.Solid))
                            },
                            modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                    SettingsBentoRow(compact = compactBento, gap = gap) {
                        SettingsToggleTile(
                            title = "Calm transitions",
                            help = "",
                            icon = RiffIcons.Shuffle,
                            checked = calmOn,
                            query = trimmedQuery,
                            onCheckedChange = { on ->
                                dispatch(DesktopCommand.SetMotionPace(if (on) MotionPace.Calm.key else MotionPace.Quick.key))
                            },
                            modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                        )
                        SettingsToggleTile(
                            title = "Reduce motion",
                            help = "",
                            icon = RiffIcons.Shuffle,
                            checked = state.reducedMotion,
                            query = trimmedQuery,
                            onCheckedChange = { dispatch(DesktopCommand.SetReducedMotion(it)) },
                            modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                        )
                        SettingsToggleTile(
                            title = "High-contrast controls",
                            help = "",
                            icon = RiffIcons.Info,
                            checked = highContrastOn,
                            query = trimmedQuery,
                            onCheckedChange = { on ->
                                dispatch(DesktopCommand.SetGlassQuality(if (on) GlassQuality.Solid else GlassQuality.Full))
                            },
                            modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }

                // === 5. LYRICS ===
                SettingsSectionHeader(
                    tile = SettingsTile.Lyrics,
                    first = false,
                    onPositioned = { sectionOffsets[SettingsTile.Lyrics] = it },
                )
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
                        icon = RiffIcons.Lyrics,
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

                // === 6. DOWNLOADS & DATA ===
                SettingsSectionHeader(
                    tile = SettingsTile.Downloads,
                    first = false,
                    onPositioned = { sectionOffsets[SettingsTile.Downloads] = it },
                )
                SettingsBentoRow(compact = compactBento, gap = gap) {
                    SettingsToggleTile(
                        title = "Data saver",
                        help = "Use lower stream quality on metered links",
                        icon = RiffIcons.Download,
                        checked = state.dataSaver,
                        query = trimmedQuery,
                        onCheckedChange = {
                            dispatch(
                                DesktopCommand.SetStreamingPolicy(
                                    DesktopStreamingPolicy(state.unmeteredQuality, state.meteredQuality, it, state.cacheSizeBytes),
                                ),
                            )
                        },
                        modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                    )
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

                // === 7. LIBRARY & PRIVACY ===
                SettingsSectionHeader(
                    tile = SettingsTile.Library,
                    first = false,
                    onPositioned = { sectionOffsets[SettingsTile.Library] = it },
                )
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

                // === 8. ABOUT ===
                SettingsSectionHeader(
                    tile = SettingsTile.About,
                    first = false,
                    onPositioned = { sectionOffsets[SettingsTile.About] = it },
                )
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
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
                            title = "Stats for nerds",
                            help = "Show Diagnostics option in player menu",
                            icon = RiffIcons.EncoreBars,
                            checked = state.showStatsForNerds,
                            query = trimmedQuery,
                            onCheckedChange = { dispatch(DesktopCommand.SetShowStatsForNerds(it)) },
                            modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                    SettingsBentoRow(compact = compactBento, gap = gap) {
                        SettingsToggleTile(
                            title = "Audio format line",
                            help = "Show codec and bitrate above the title",
                            icon = RiffIcons.GraphicEq,
                            checked = state.playerStats,
                            query = trimmedQuery,
                            onCheckedChange = { dispatch(DesktopCommand.SetPlayerStats(it)) },
                            modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(1f).fillMaxHeight(),
                        )
                        SettingsLinkTile(
                            title = "Diagnostics",
                            help = "Logs, audio route, sync and build info",
                            icon = RiffIcons.Info,
                            onClick = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Diagnostics)) },
                            modifier = if (compactBento) Modifier.fillMaxWidth() else Modifier.weight(2f).fillMaxHeight(),
                        )
                    }
                }

                Spacer(Modifier.height(RiffRedesignSettings.rightBottomPad))
            }

            // Top fade over right column when scrolled past top (`09-settings.html .fade-top`).
            if (rightScroll.value > 0 || activeTile != SettingsTile.Sound) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(RiffRedesignSettings.fadeTopHeight)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(RiffRedesignSettings.fadeTopColor, Color.Transparent),
                            ),
                        ),
                )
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
                RightContinuousSections(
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
                RightContinuousSections(Modifier.fillMaxWidth().height(RiffRedesignSettings.wideBreakpoint), compactBento = true)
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
                else -> "Scrobbling"
            },
        ) {
            when (dlg) {
                "eq" -> Box(Modifier.fillMaxWidth().padding(RiffSpace.block)) { CanonicalEqualizerPanel() }
                "transfer" -> Box(Modifier.fillMaxWidth().height(RiffDesktop.dialogMaximumHeight)) {
                    DataTransferStage(transfer, dispatch, Modifier.fillMaxSize())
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
    onPositioned: (Int) -> Unit = {},
) {
    val accent = LocalAccent.current
    val color = settingsRedesignColor(tile, accent)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(
                top = if (first) RiffRedesignSettings.secHeadFirstTop else RiffRedesignSettings.secHeadTop,
                bottom = RiffRedesignSettings.secHeadBottom,
            )
            .onGloballyPositioned { onPositioned(it.positionInParent().y.roundToInt()) },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(RiffRedesignSettings.secHeadHeight)
                .testTag("settings_section_header:${tile.label}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secHeadGap),
        ) {
            SettingsIconBadge(settingsRedesignIcon(tile), color)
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

@Composable
private fun SettingsIconBadge(
    icon: ImageVector,
    tint: Color,
    bgAlpha: Float = RiffRedesignSettings.badgeTintAlpha,
) {
    Box(
        Modifier
            .size(RiffRedesignSettings.badgeSize)
            .clip(CircleShape)
            .background(tint.copy(alpha = bgAlpha), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        RiffIcon(icon, tint = tint, modifier = Modifier.size(RiffRedesignSettings.badgeIcon))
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
    val shape = RoundedCornerShape(RiffRedesignSettings.tileCorner)
    Column(
        modifier
            .height(RiffRedesignSettings.quickHeight)
            .clip(shape)
            .background(if (on) accent else RiffColors.white.copy(alpha = RiffRedesignSettings.tileBgAlpha), shape)
            .then(
                if (on) Modifier
                else Modifier.border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignSettings.tileRimAlpha), shape),
            )
            .riffClickable(focusShape = shape, role = Role.Switch, label = label, enabled = enabled, onClick = onClick)
            .semantics {
                contentDescription = label
                stateDescription = if (on) "On" else "Off"
                toggleableState = ToggleableState(on)
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(RiffRedesignSettings.quickGap, Alignment.CenterVertically),
    ) {
        RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignSettings.quickIcon))
        RiffText(label, style = RiffRedesignSettings.quickLabelStyle, color = RiffColors.white, tracked = false, maxLines = 1)
    }
}

@Composable
private fun SettingsGlassTile(
    lit: Boolean = false,
    padX: androidx.compose.ui.unit.Dp = RiffRedesignSettings.tilePad,
    padY: androidx.compose.ui.unit.Dp = RiffRedesignSettings.tilePad,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    modifier: Modifier = Modifier,
    semanticLabel: String? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(RiffRedesignSettings.tileCorner)
    Column(
        modifier
            .clip(shape)
            .background(RiffColors.white.copy(alpha = RiffRedesignSettings.tileBgAlpha), shape)
            .then(
                if (lit) Modifier.background(
                    Brush.verticalGradient(
                        listOf(
                            accent.copy(alpha = RiffRedesignSettings.tileLitGradTopAlpha),
                            accent.copy(alpha = RiffRedesignSettings.tileLitGradBotAlpha),
                        ),
                    ),
                    shape,
                ) else Modifier,
            )
            .border(
                if (lit) RiffRedesignSettings.tileLitRimWidth else RiffRedesignShell.hairline,
                if (lit) accent.copy(alpha = RiffRedesignSettings.tileLitRimAlpha) else RiffColors.white.copy(alpha = RiffRedesignSettings.tileRimAlpha),
                shape,
            )
            .then(
                if (onClick != null) Modifier.riffClickable(focusShape = shape, role = Role.Button, label = semanticLabel, onClick = onClick)
                else Modifier,
            )
            .padding(horizontal = padX, vertical = padY),
        verticalArrangement = verticalArrangement,
        content = content,
    )
}

@Composable
private fun SettingsSwitchPill(
    checked: Boolean,
    label: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(RiffRedesignSettings.switchCorner)
    Box(
        Modifier
            .size(RiffRedesignSettings.switchWidth, RiffRedesignSettings.switchHeight)
            .clip(shape)
            .background(if (checked) accent else RiffColors.white.copy(alpha = RiffRedesignSettings.switchOffBgAlpha), shape)
            .riffClickable(focusShape = shape, role = Role.Switch, label = label) { onCheckedChange(!checked) }
            .semantics {
                role = Role.Switch
                contentDescription = label
                stateDescription = if (checked) "On" else "Off"
                toggleableState = ToggleableState(checked)
            }
            .padding(RiffRedesignSettings.switchInset),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .size(RiffRedesignSettings.switchThumb)
                .clip(CircleShape)
                .background(if (checked) RiffColors.white else RiffRedesignSettings.switchOffThumb, CircleShape),
        )
    }
}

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
        padX = RiffRedesignSettings.tileTogglePadX,
        padY = RiffRedesignSettings.tileTogglePadY,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = RiffRedesignSettings.tileToggleMinHeight)
            .semantics { toggleableState = ToggleableState(checked) },
        semanticLabel = title,
        onClick = { onCheckedChange(!checked) },
    ) {
        Row(
            Modifier.fillMaxWidth().weight(RiffRedesignShell.fullFraction, fill = false),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap),
        ) {
            if (checked) {
                SettingsIconBadge(icon, accent, RiffRedesignSettings.badgeOnAlpha)
            } else {
                SettingsIconBadge(icon, RiffColors.muted, RiffRedesignSettings.badgeOffAlpha)
            }
            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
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
            SettingsSwitchPill(checked, title, onCheckedChange)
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
            SettingsIconBadge(icon, accent, RiffRedesignSettings.badgeOnAlpha)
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

@Composable
private fun SettingsSliderTile(
    title: String,
    icon: ImageVector,
    valueLabel: String,
    fraction: Float,
    ticks: List<String>,
    onFractionChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val pillShape = RoundedCornerShape(RiffRedesignSettings.sliderCorner)
    var localFrac by remember(fraction) { mutableFloatStateOf(fraction) }

    SettingsGlassTile(modifier = modifier) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap),
        ) {
            SettingsIconBadge(icon, accent, RiffRedesignSettings.badgeOnAlpha)
            RiffText(
                title,
                style = RiffRedesignSettings.tileTitleStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
                modifier = Modifier.weight(RiffRedesignShell.fullFraction),
            )
            RiffText(valueLabel, style = RiffRedesignSettings.valueStyle, color = RiffColors.white, tracked = false, maxLines = 1)
        }
        Spacer(Modifier.height(RiffRedesignSettings.sliderTop))
        Box(
            Modifier
                .fillMaxWidth()
                .height(RiffRedesignSettings.sliderHeight)
                .clip(pillShape)
                .background(RiffColors.white.copy(alpha = RiffRedesignSettings.sliderTrackAlpha), pillShape)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val next = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        localFrac = next
                        onFractionChange(next)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val next = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        localFrac = next
                        onFractionChange(next)
                    }
                }
                .semantics { contentDescription = title },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .fillMaxWidth(localFrac.coerceIn(0.04f, 1f))
                    .fillMaxHeight()
                    .clip(pillShape)
                    .background(
                        Brush.horizontalGradient(
                            listOf(accent.copy(alpha = RiffRedesignSettings.sliderFillStartAlpha), accent),
                        ),
                        pillShape,
                    ),
            )
            Row(
                Modifier.fillMaxSize().padding(horizontal = RiffRedesignSettings.sliderTickPadX),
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

@Composable
private fun VolumeBoosterTile(
    enabled: Boolean,
    percent: Int,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val frac = ((percent - 100f) / 200f).coerceIn(0f, 1f)
    SettingsGlassTile(lit = enabled, modifier = modifier) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap),
        ) {
            SettingsIconBadge(RiffIcons.Volume, accent, RiffRedesignSettings.badgeOnAlpha)
            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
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
            SettingsSwitchPill(enabled, "Volume booster", onToggle)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = RiffRedesignSettings.dialTop, bottom = RiffRedesignSettings.dialBottom),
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
                        style = Stroke(width = strokeW),
                    )
                    if (enabled && frac > 0f) {
                        drawArc(
                            color = accent,
                            startAngle = 135f,
                            sweepAngle = 270f * frac,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokeW),
                        )
                    }
                    drawCircle(
                        color = RiffRedesignSettings.dialCore,
                        radius = (size.minDimension - strokeW * 2f) / 2f,
                    )
                }
                RiffText("$percent%", style = RiffRedesignSettings.dialValueStyle, color = RiffColors.white, tracked = false)
                RiffText(
                    "Boost",
                    style = RiffRedesignSettings.dialLabelStyle,
                    color = RiffColors.muted,
                    tracked = false,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = RiffRedesignSettings.dialSubBottom),
                )
            }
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
            SettingsIconBadge(RiffIcons.GraphicEq, accent, RiffRedesignSettings.badgeOnAlpha)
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

@Composable
private fun BlendBetweenSongsTile(
    enabled: Boolean,
    mode: BlendMode,
    onToggle: (Boolean) -> Unit,
    onSelectMode: (BlendMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val outerShape = RoundedCornerShape(RiffRedesignSettings.segOuterCorner)
    val innerShape = RoundedCornerShape(RiffRedesignSettings.segInnerCorner)
    val modes = listOf(BlendMode.Crossfade to "Crossfade", BlendMode.Smart to "Smart", BlendMode.Automix to "Automix")
    val helpLine = when {
        !enabled -> "Songs play back to back with no blend"
        mode == BlendMode.Automix -> "The ending song and the next one, mixed by Automix"
        mode == BlendMode.Smart -> "The ending song and the next one, blended cleanly"
        else -> "Fade out the ending song into the next one"
    }

    SettingsGlassTile(lit = enabled, modifier = modifier) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.secGap),
        ) {
            SettingsIconBadge(RiffIcons.Shuffle, accent, RiffRedesignSettings.badgeOnAlpha)
            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                RiffText("Blend between songs", style = RiffRedesignSettings.tileTitleStyle, color = RiffColors.white, tracked = false)
                Spacer(Modifier.height(RiffRedesignSettings.helpTop))
                RiffText(helpLine, style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
            }
            SettingsSwitchPill(enabled, "Blend between songs", onToggle)
        }
        Spacer(Modifier.height(RiffRedesignSettings.segTop))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(outerShape)
                .background(Color.Black.copy(alpha = RiffRedesignSettings.segBgAlpha), outerShape)
                .padding(RiffRedesignSettings.segPad),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignSettings.segGap),
        ) {
            modes.forEach { (m, label) ->
                val active = m == mode
                Box(
                    Modifier
                        .weight(RiffRedesignShell.fullFraction)
                        .height(RiffRedesignSettings.segItemHeight)
                        .clip(innerShape)
                        .background(
                            if (active) RiffColors.white.copy(alpha = RiffRedesignSettings.segOnBgAlpha) else Color.Transparent,
                            innerShape,
                        )
                        .then(
                            if (active) Modifier.border(
                                RiffRedesignShell.hairline,
                                RiffColors.white.copy(alpha = RiffRedesignSettings.segOnRimAlpha),
                                innerShape,
                            ) else Modifier,
                        )
                        .riffClickable(focusShape = innerShape, role = Role.Tab, label = label) {
                            onSelectMode(m)
                            if (!enabled) onToggle(true)
                        }
                        .semantics {
                            contentDescription = label
                            selected = active
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText(
                        label,
                        style = RiffRedesignSettings.segLabelStyle,
                        color = if (active) RiffColors.white else RiffColors.muted,
                        tracked = false,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(RiffRedesignSettings.waveTop))
        Canvas(Modifier.fillMaxWidth().height(RiffRedesignSettings.waveHeight)) {
            val w = size.width
            val h = size.height
            val midY = h / 2f
            val amp = h * 0.34f
            val strokePx = RiffRedesignSettings.waveStroke.toPx()
            val overlapLeft = w * 0.40f
            val overlapWidth = w * 0.20f
            drawRoundRect(
                color = accent.copy(alpha = RiffRedesignSettings.waveBoxAlpha),
                topLeft = Offset(overlapLeft, 0f),
                size = Size(overlapWidth, h),
                cornerRadius = CornerRadius(RiffRedesignSettings.waveBoxCorner.toPx()),
            )
            val endPath = Path()
            val steps = 72
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                val x = w * 0.60f * t
                val y = midY - sin(t * 5f * PI).toFloat() * amp
                if (i == 0) endPath.moveTo(x, y) else endPath.lineTo(x, y)
            }
            drawPath(endPath, RiffColors.white.copy(alpha = RiffRedesignSettings.waveEndAlpha), style = Stroke(width = strokePx, cap = StrokeCap.Round))

            val nextPath = Path()
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                val x = w * 0.40f + w * 0.60f * t
                val y = midY + sin(t * 5f * PI).toFloat() * amp
                if (i == 0) nextPath.moveTo(x, y) else nextPath.lineTo(x, y)
            }
            drawPath(nextPath, accent, style = Stroke(width = strokePx, cap = StrokeCap.Round))
        }
        Spacer(Modifier.height(RiffRedesignSettings.helpTop))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            RiffText("Ending song", style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false)
            RiffText("Length from each song", style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false)
            RiffText("Next song", style = RiffRedesignSettings.tileHelpStyle, color = RiffColors.muted, tracked = false)
        }
    }
}
