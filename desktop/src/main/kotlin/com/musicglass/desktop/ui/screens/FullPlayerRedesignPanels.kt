@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.ui.input.key.Key
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import com.musicglass.desktop.sync.toSyncSong
import com.musicglass.sync.RemoteCommand
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import com.musicglass.desktop.sync.WifiSyncAction
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Shared Redesign v2 top header for Full Player Lyrics & Queue panels (`10-player.html .phead`, `.group`, `.chip`).
 */
@Composable
internal fun FullPlayerRedesignPanelHeader(
    title: String,
    subtitle: String,
    compact: Boolean,
    modifier: Modifier = Modifier,
    chips: @Composable RowScope.() -> Unit,
) {
    val startPad = if (compact) RiffRedesignPlayer.panelCompactPadX else RiffRedesignPlayer.panelPadX
    val endPad = if (compact) RiffRedesignPlayer.panelHeadEndPad else RiffRedesignPlayer.panelHeadEndPad
    val topPad = if (compact) RiffRedesignPlayer.panelCompactHeadTop else RiffRedesignPlayer.panelHeadTop
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = startPad, end = endPad, top = topPad)
            .height(RiffRedesignPlayer.panelHeadHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.panelHeadGap),
    ) {
        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
            RiffText(
                text = title,
                style = RiffRedesignPlayer.panelTitleStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                RiffText(
                    text = subtitle,
                    style = RiffRedesignPlayer.panelSubStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignPlayer.byAlpha),
                    tracked = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        RedesignChipGroup(content = chips)
    }
}

/** Glass pill container `.group` for Lyrics/Queue header tools and Autoplay "New batch". */
@Composable
internal fun RedesignChipGroup(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(RiffRedesignPlayer.groupCorner)
    Row(
        modifier
            .height(RiffRedesignPlayer.groupHeight)
            .riffGlass(RiffGlassRole.Pill, shape, tint = Color.Black.copy(alpha = RiffRedesignPlayer.groupBgAlpha))
            .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignPlayer.groupRimAlpha), shape)
            .padding(horizontal = RiffRedesignPlayer.groupPadX),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun RedesignChipSep() {
    Box(
        Modifier
            .width(RiffRedesignShell.hairline)
            .height(RiffRedesignPlayer.sepHeight)
            .background(RiffColors.white.copy(alpha = RiffRedesignPlayer.sepAlpha)),
    )
}

@Composable
internal fun RedesignPanelChip(
    label: String,
    icon: ImageVector,
    active: Boolean = false,
    dimText: Boolean = false,
    enabled: Boolean = true,
    semanticLabel: String = label,
    onClick: () -> Unit,
) {
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(RiffRedesignPlayer.chipCorner)
    val contentColor = when {
        active -> accent
        !enabled -> RiffColors.white.copy(alpha = RiffRedesignPlayer.menuPlusAlpha)
        dimText -> RiffColors.white.copy(alpha = RiffRedesignPlayer.chipDimAlpha)
        else -> RiffColors.white
    }
    val iconColor = when {
        active -> accent
        !enabled -> RiffColors.white.copy(alpha = RiffRedesignPlayer.menuPlusAlpha)
        else -> RiffColors.white
    }
    Row(
        Modifier
            .height(RiffRedesignPlayer.chipHeight)
            .clip(shape)
            .background(if (active) RiffColors.white.copy(alpha = RiffRedesignPlayer.chipOnBgAlpha) else Color.Transparent, shape)
            .riffClickable(focusShape = shape, role = Role.Button, label = semanticLabel, enabled = enabled, onClick = onClick)
            .semantics {
                contentDescription = semanticLabel
                selected = active
            }
            .padding(start = RiffRedesignPlayer.chipStartPad, end = RiffRedesignPlayer.chipEndPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.chipGap),
    ) {
        RiffIcon(icon, tint = iconColor, modifier = Modifier.size(RiffRedesignPlayer.chipIcon))
        RiffText(
            text = label,
            style = if (dimText) RiffRedesignPlayer.chipStyle.copy(fontWeight = FontWeight.Medium) else RiffRedesignPlayer.chipStyle,
            color = contentColor,
            tracked = false,
            maxLines = 1,
        )
    }
}

private data class RedesignLyricsSlice(
    val lyricsState: LyricsLoadState,
    val lyricsTrackId: String?,
    val lyricsTrackScope: String?,
    val playing: Boolean,
    val currentEntryId: String?,
    val selection: LyricsSourceSelection,
    val translation: Boolean,
)

private fun formatShortLyricsOffset(offsetMs: Long): String {
    val tenths = (offsetMs / 100f).roundToInt()
    val sign = if (tenths > 0) "+" else if (tenths < 0) "\u2212" else ""
    val absT = abs(tenths)
    return "$sign${absT / 10}.${absT % 10} s"
}

/**
 * How bright a line that is not being sung stands, by its distance from the one that is. 28 December 2026: between two lines
 * the one just sung fell below its neighbours, a dark gap in the middle of the page, until the next began.
 */
internal fun restingLyricAlpha(index: Int, focus: Int): Float {
    val distance = index - focus
    return when {
        focus < 0 -> RiffRedesignPlayer.lyricsD3Alpha
        distance <= -2 -> RiffRedesignPlayer.lyricsPastAlpha
        abs(distance) <= 1 -> RiffRedesignPlayer.lyricsD1Alpha
        distance == 2 -> RiffRedesignPlayer.lyricsD2Alpha
        else -> RiffRedesignPlayer.lyricsD3Alpha
    }
}

/**
 * Locked Redesign v2 Full Player Lyrics panel (`10-player-lyrics.png`, `10-player-phone-lyrics.png`).
 * Big 40 sp / 48 sp synced lines lit as on the phone (letter lift, held-word glow), distance opacity, 3-dot gaps,
 * top/bottom edge fade, and unified top glass chip group.
 */
@Composable
internal fun FullPlayerRedesignLyricsPanel(
    state: FullPlayerState,
    position: State<Long>,
    dispatch: HostCommandSink,
    onSeek: (Long) -> Unit,
    onReturnToLocal: (() -> Unit)? = null,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val gallery = LocalFullPlayerGalleryOverride.current
    val host = LocalDesktopHost.current
    val uriHandler = LocalUriHandler.current
    val motion = LocalMotionPolicy.current
    val density = LocalDensity.current

    val track = state.track
    val remoteName = state.remoteName
    val isPhoneLyrics = gallery?.phoneLyricsBanner == true || (remoteName != null && state.projectedLyrics)

    val hostSlice = host?.let { h ->
        remember(h) {
            h.state.map { s ->
                RedesignLyricsSlice(
                    lyricsState = s.lyricsState,
                    lyricsTrackId = s.lyricsTrackId,
                    lyricsTrackScope = s.lyricsTrackScope,
                    playing = s.isPlaying && !s.isBuffering,
                    currentEntryId = s.currentEntryId,
                    selection = s.lyricsSelection,
                    translation = s.lyricsTranslation,
                )
            }.distinctUntilChanged()
        }.collectAsState(
            RedesignLyricsSlice(
                lyricsState = h.snapshot.lyricsState,
                lyricsTrackId = h.snapshot.lyricsTrackId,
                lyricsTrackScope = h.snapshot.lyricsTrackScope,
                playing = h.snapshot.isPlaying && !h.snapshot.isBuffering,
                currentEntryId = h.snapshot.currentEntryId,
                selection = h.snapshot.lyricsSelection,
                translation = h.snapshot.lyricsTranslation,
            ),
        ).value
    }

    LaunchedEffect(host, track.id, track.scope, gallery) {
        if (gallery == null && !isPhoneLyrics) {
            host?.dispatch(DesktopCommand.LoadLyrics)
        }
    }

    val lyricState = hostSlice?.lyricsState
        ?.takeIf { hostSlice.lyricsTrackId == track.id && hostSlice.lyricsTrackScope == track.scope }
        ?: LyricsLoadState.Idle
    val loaded = lyricState as? LyricsLoadState.Loaded
    val document = loaded?.document
    val lyrics = remember(document, track.lyrics) {
        document?.let { if (it.timed) withInstrumentalGaps(it.lines) else it.lines } ?: track.lyrics
    }
    val languages = remember(document) {
        lyricsTranslationOrder(document?.translationLanguages.orEmpty(), listOf(Locale.getDefault()))
    }
    var selectedLang by remember(track.scope, track.id) { mutableStateOf<String?>(null) }
    var localTranslation by remember(track.scope, track.id) { mutableStateOf(false) }
    val activeLanguage = if (hostSlice?.translation ?: localTranslation) {
        selectedLang?.takeIf { it in languages } ?: languages.firstOrNull()
    } else null

    val key = "${track.scope}:${track.id}:${loaded?.documentId.orEmpty()}"
    var sourceMenuOpen by remember(key) { mutableStateOf(false) }
    var timingOpen by remember(key) { mutableStateOf(false) }
    var sharing by remember(key) { mutableStateOf(false) }
    EscapeLayer(sharing) { sharing = false }
    var sharePopup by remember(key) { mutableStateOf(false) }
    var shareAnchor by remember(key) { mutableIntStateOf(-1) }
    var shareSelection by remember(key) { mutableStateOf<IntRange?>(null) }

    // Feature 17: Ctrl+F opens the box; Enter goes from match to match.
    val finds = LocalLyricsFind.current
    DisposableEffect(finds) { finds.shown(); onDispose { finds.gone() } }
    var findOpen by remember(track.scope, track.id) { mutableStateOf(false) }
    var findText by remember(track.scope, track.id) { mutableStateOf("") }
    var findAt by remember(findText, lyrics) { mutableIntStateOf(0) }
    val askedAtFirst = remember(finds) { finds.asked }
    LaunchedEffect(finds.asked) { if (finds.asked != askedAtFirst) findOpen = true }
    val matches = remember(lyrics, findText, findOpen, activeLanguage) { if (findOpen) lyricMatches(lyrics, findText, activeLanguage) else emptyList() }
    val matchLine = matches.getOrNull(findAt) ?: -1
    val copyText = rememberLyricsCopy(dispatch)

    val shareableIndices = remember(lyrics) { lyrics.indices.filter { lyricShareText(lyrics[it]) != null } }
    val shareable = remember(lyrics) { shareableIndices.map { lyrics[it] } }

    val playing = hostSlice?.playing == true
    val timed = document?.timed ?: lyrics.any { it.startMs >= 0 }
    val visible = LocalLyricsVisible.current
    val offsetMs = loaded?.offsetMs ?: 0L
    // Track 13 perf: drive line selection ONLY from the 10 Hz playback clock (derivedStateOf invalidates only when
    // the active line index changes, ~every 3-5 s), never from a 60-144 Hz frameNanos state in composition.
    val activeIndices by remember(lyrics, timed, offsetMs) {
        derivedStateOf { if (timed) activeLyricLinesWithGap(lyrics, position.value + offsetMs) else emptyList() }
    }
    val focusIndex by remember(lyrics, timed, offsetMs) {
        derivedStateOf {
            if (timed) activeLyricLines(lyrics, position.value + offsetMs).firstOrNull() ?: startedLyricLine(lyrics, position.value + offsetMs)
            else -1
        }
    }
    val activeSweepClock = rememberPlayerLyricClock(
        entryId = hostSlice?.currentEntryId,
        playing = playing,
        running = gallery == null && playing && timed && visible && activeIndices.isNotEmpty(),
        position = position,
        durationMs = track.durationMs,
        offsetMs = offsetMs,
    )

    val listState = rememberLazyListState()
    val follow = remember(track.scope, track.id) { LyricsFollowState() }
    val userScroll = remember(follow) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && consumed.y != 0f) follow.onUserScroll()
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(focusIndex, follow.following, motion.reduced, sharing, gallery) {
        if (gallery == null && follow.following && !sharing && focusIndex in lyrics.indices) {
            val target = (focusIndex - 2).coerceAtLeast(0)
            if (motion.reduced) listState.scrollToItem(target) else listState.animateScrollToItem(target)
        }
    }

    LaunchedEffect(matchLine, findText) {
        if (matchLine in lyrics.indices) {
            follow.onUserScroll()
            val target = (matchLine - 2).coerceAtLeast(0)
            if (motion.reduced) listState.scrollToItem(target) else listState.animateScrollToItem(target)
        }
    }

    val bodyStartEnd = if (compact) RiffRedesignPlayer.panelCompactPadX else RiffRedesignPlayer.panelPadX
    val bodyTop = if (compact) RiffRedesignPlayer.panelCompactBodyTop else RiffRedesignPlayer.panelBodyTop
    val bodyBottom = if (compact) RiffRedesignPlayer.panelCompactBodyBottom else RiffRedesignPlayer.panelBodyBottom
    val glowRadiusPx = with(density) { RiffRedesignPlayer.lyricsGlowRadius.toPx() }
    val lineStyle = if (compact) RiffRedesignPlayer.lyricLineCompactStyle else RiffRedesignPlayer.lyricLineStyle
    val nowStyle = if (compact) RiffRedesignPlayer.lyricNowCompactStyle else RiffRedesignPlayer.lyricNowStyle

    Box(
        modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                val delta = if (event.type == KeyEventType.KeyDown) lyricsOffsetKey(event.key, event.isAltPressed) else null
                if (delta != null && loaded != null) {
                    dispatch(lyricsNudgeCommand(track, loaded, delta))
                    true
                } else false
            }
            .testTag("player_lyrics_panel"),
    ) {
        val headerSubtitle = if (sharing) (if (shareSelection == null) "Pick the lines to share" else "Press Send for a picture, or Copy for the text")
            else if (isPhoneLyrics && remoteName != null) "${track.artist} \u00b7 on $remoteName" else track.artist
        FullPlayerRedesignPanelHeader(
            title = track.title,
            subtitle = headerSubtitle,
            compact = compact,
            modifier = Modifier.align(Alignment.TopStart),
        ) {
            if (isPhoneLyrics) {
                val phoneLabel = remoteName ?: gallery?.connectedPhoneName ?: "phone"
                RedesignPanelChip(
                    label = "From $phoneLabel",
                    icon = RiffIcons.Phone,
                    active = true,
                    onClick = {},
                )
                RedesignChipSep()
                RedesignPanelChip(
                    label = gallery?.lyricsSourceLabel ?: document?.source ?: "Automatic",
                    icon = RiffIcons.MusicNote,
                    onClick = { sourceMenuOpen = true },
                )
                val localTitle = gallery?.localSongTitleForPhoneLyrics
                if (!localTitle.isNullOrBlank() || onReturnToLocal != null) {
                    RedesignChipSep()
                    RedesignPanelChip(
                        label = "Back to ${localTitle ?: "This PC"}",
                        icon = RiffIcons.TwoToneLaptop,
                        onClick = { onReturnToLocal?.invoke() },
                    )
                }
            } else {
                val sourceLabel = gallery?.lyricsSourceLabel ?: document?.source ?: "Automatic"
                val timingLabel = gallery?.lyricsTimingLabel ?: formatShortLyricsOffset(loaded?.offsetMs ?: 0L)
                // While lines are picked only what is done with them stands here: in a small window the rest pushed Send off the edge.
                if (!sharing) {
                RedesignPanelChip(
                    label = sourceLabel,
                    icon = RiffIcons.MusicNote,
                    semanticLabel = "Lyrics source: $sourceLabel",
                    onClick = { sourceMenuOpen = true },
                )
                RedesignChipSep()
                RedesignPanelChip(
                    label = "Translate",
                    icon = RiffIcons.Translate,
                    active = activeLanguage != null,
                    enabled = languages.isNotEmpty() || gallery != null,
                    semanticLabel = "Translate",
                    onClick = {
                        val next = nextLyricsTranslation(languages, activeLanguage)
                        selectedLang = next
                        localTranslation = next != null
                        dispatch(DesktopCommand.SetLyricsTranslation(next != null))
                    },
                )
                RedesignChipSep()
                RedesignPanelChip(
                    label = timingLabel,
                    icon = RiffIcons.Timer,
                    dimText = true,
                    enabled = loaded != null || gallery != null,
                    semanticLabel = lyricsTimingLabel(loaded?.offsetMs ?: 0L),
                    onClick = { timingOpen = true },
                )
                } else {
                    // Feature 16: the chosen lines as text, or the whole song when none is chosen.
                    RedesignPanelChip(
                        label = if (shareSelection == null) "Copy all" else "Copy",
                        icon = RiffIcons.Copy,
                        semanticLabel = if (shareSelection == null) "Copy all lyrics as text" else "Copy the chosen lines as text",
                        onClick = { copyText(lyricsText(shareable, shareSelection)); sharing = false; shareSelection = null; shareAnchor = -1 },
                    )
                }
                RedesignChipSep()
                RedesignPanelChip(
                    label = if (!sharing) "Share" else if (shareSelection != null) "Send" else "Cancel",
                    icon = if (sharing && shareSelection == null) RiffIcons.Close else RiffIcons.Share,
                    active = sharing,
                    enabled = shareable.isNotEmpty() || gallery != null,
                    semanticLabel = "Share lyrics",
                    onClick = {
                        if (sharing && shareSelection != null) {
                            sharePopup = true
                        } else {
                            sharing = !sharing
                            shareAnchor = -1
                            shareSelection = null
                        }
                    },
                )
            }
        }

        if (findOpen) LyricsFindBox(
            findText, { findText = it }, findAt.coerceIn(0, (matches.size - 1).coerceAtLeast(0)), matches.size,
            onStep = { step -> if (matches.isNotEmpty()) findAt = (findAt + step).mod(matches.size) },
            onClose = { findOpen = false; findText = ""; follow.onResume() },
            modifier = Modifier.align(Alignment.TopStart).zIndex(1f).padding(start = bodyStartEnd, top = bodyTop),
        )

        // Lyrics body (Track 13 perf: avoid full-screen CompositingStrategy.Offscreen DstIn FBO on every frame).
        Box(
            Modifier
                .fillMaxSize()
                .padding(start = bodyStartEnd, end = bodyStartEnd, top = bodyTop, bottom = bodyBottom)
                .clipToBounds(),
        ) {
            val fixtureLines = gallery?.lyricsLines
            if (fixtureLines != null) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(unbounded = true, align = Alignment.Top)
                        .padding(top = RiffRedesignPlayer.lyricsTopPad),
                ) {
                    fixtureLines.forEach { entry ->
                        when (entry.kind) {
                            GalleryLyricKind.Dots -> RedesignLyricDots()
                            GalleryLyricKind.Now -> {
                                RedesignSweptNowLyric(
                                    sung = entry.sung,
                                    word = entry.word,
                                    rest = entry.rest,
                                    style = nowStyle,
                                    glowRadiusPx = glowRadiusPx,
                                    modifier = Modifier.padding(bottom = RiffRedesignPlayer.lyricsLineGap),
                                )
                            }
                            else -> {
                                val alpha = when (entry.kind) {
                                    GalleryLyricKind.Past -> RiffRedesignPlayer.lyricsPastAlpha
                                    GalleryLyricKind.D1 -> RiffRedesignPlayer.lyricsD1Alpha
                                    GalleryLyricKind.D2 -> RiffRedesignPlayer.lyricsD2Alpha
                                    else -> RiffRedesignPlayer.lyricsD3Alpha
                                }
                                RiffText(
                                    text = entry.text,
                                    style = lineStyle,
                                    color = RiffColors.white.copy(alpha = alpha),
                                    tracked = false,
                                    maxLines = 4,
                                    modifier = Modifier.padding(bottom = RiffRedesignPlayer.lyricsLineGap),
                                )
                            }
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    when (lyricState) {
                        LyricsLoadState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                            RiffText("Loading lyrics\u2026", style = RiffRedesignPlayer.panelSubStyle, color = RiffColors.white.copy(alpha = RiffRedesignPlayer.byAlpha), tracked = false)
                        }
                        LyricsLoadState.NoLyrics -> Column(
                            Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(RiffSpace.item, Alignment.CenterVertically),
                        ) {
                            RiffText("No lyrics found for this song.", style = RiffRedesignPlayer.panelTitleStyle, color = RiffColors.white.copy(alpha = RiffRedesignPlayer.lyricsD1Alpha), tracked = false)
                            RiffButton("Retry lyrics", { dispatch(DesktopCommand.RetryLyrics) }, icon = RiffIcons.Refresh)
                        }
                        is LyricsLoadState.Failed -> Column(
                            Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(RiffSpace.item, Alignment.CenterVertically),
                        ) {
                            RiffText(lyricState.message, style = RiffRedesignPlayer.panelSubStyle, color = RiffColors.white.copy(alpha = RiffRedesignPlayer.byAlpha), tracked = false, maxLines = 3)
                            RiffButton("Retry lyrics", { dispatch(DesktopCommand.RetryLyrics) }, icon = RiffIcons.Refresh)
                        }
                        is LyricsLoadState.Ambiguous -> Column(
                            Modifier.fillMaxSize().padding(top = RiffRedesignPlayer.lyricsTopPad),
                            verticalArrangement = Arrangement.spacedBy(RiffSpace.tight),
                        ) {
                            RiffText("Choose the matching recording (${lyricState.count})", style = RiffRedesignPlayer.panelTitleStyle, color = RiffColors.white, tracked = false)
                            lyricState.candidates.forEach { candidate ->
                                RiffButton(
                                    "${candidate.title} \u00b7 ${candidate.artist} \u00b7 ${formatDuration(candidate.durationMs)}",
                                    { dispatch(DesktopCommand.SelectLyricsCandidate(candidate.id)) },
                                    emphasis = ButtonEmphasis.Quiet,
                                )
                            }
                        }
                        else -> {
                            RiffLazyColumn(
                                state = listState,
                                onUserScroll = follow::onUserScroll,
                                contentPadding = PaddingValues(top = RiffRedesignPlayer.lyricsTopPad, bottom = RiffRedesignPlayer.lyricsTopPad),
                                modifier = Modifier.weight(RiffRedesignShell.fullFraction).fillMaxWidth().nestedScroll(userScroll),
                            ) {
                                itemsIndexed(lyrics, key = { idx, line -> "$idx-${line.startMs}" }) { index, line ->
                                    val isActive = index in activeIndices
                                    val shareIdx = shareableIndices.indexOf(index)
                                    val isChosen = sharing && shareSelection?.contains(shareIdx) == true
                                    val onTapLine = {
                                        if (sharing) {
                                            if (shareIdx >= 0) {
                                                if (shareAnchor < 0) shareAnchor = shareIdx
                                                shareSelection = lyricShareSelection(shareAnchor, shareIdx, shareable.size)
                                            }
                                        } else if (line.startMs >= 0) {
                                            follow.onLineTap()
                                            onSeek((line.startMs - (loaded?.offsetMs ?: 0L)).coerceAtLeast(0L))
                                        }
                                    }
                                    if (line.gap) {
                                        // G17: the dots open and close their own space, so the lines below glide instead of jumping.
                                        val gapMotion = LocalMotionPolicy.current
                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = isActive || focusIndex < 0,
                                            enter = androidx.compose.animation.fadeIn(GlassMotion.timed(GlassMotion.selectionMs, gapMotion)) +
                                                androidx.compose.animation.expandVertically(GlassMotion.timed(GlassMotion.selectionMs, gapMotion)),
                                            exit = androidx.compose.animation.fadeOut(GlassMotion.exit(GlassMotion.selectionMs, gapMotion)) +
                                                androidx.compose.animation.shrinkVertically(GlassMotion.exit(GlassMotion.selectionMs, gapMotion)),
                                        ) {
                                            Box(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .semantics {
                                                        selected = isActive
                                                        if (isActive) contentDescription = "Instrumental"
                                                    },
                                            ) {
                                                RedesignLyricDots()
                                            }
                                        }
                                    } else {
                                        val lineAlpha = when {
                                            index == matchLine -> RiffOpacity.opaque
                                            sharing && !isChosen -> RiffRedesignPlayer.lyricsD2Alpha
                                            !timed -> RiffOpacity.opaque
                                            isActive -> RiffOpacity.opaque
                                            else -> restingLyricAlpha(index, focusIndex)
                                        }
                                        val chosenShape = RoundedCornerShape(RiffLyrics.chosenCorner)
                                        Column(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = RiffRedesignPlayer.lyricsLineGap)
                                                // Not clipped: the round corner cut the first letter of a line's translation.
                                                .background(
                                                    if (isChosen || index == matchLine) LocalAccent.current.copy(alpha = RiffLyricCard.chosenAlpha)
                                                    else Color.Transparent,
                                                    chosenShape,
                                                )
                                                .riffClickable(
                                                    focusShape = chosenShape,
                                                    enabled = sharing || line.startMs >= 0,
                                                    onClick = onTapLine,
                                                )
                                                .semantics { selected = if (sharing) isChosen else isActive },
                                        ) {
                                            if (timed) {
                                                // Owner, 9 December 2026: lit exactly as on the phone (letters pop up as
                                                // the sweep reaches them and stay up; a held word grows and glows).
                                                KaraokeText(
                                                    text = line.text,
                                                    parts = line.parts,
                                                    active = isActive,
                                                    position = activeSweepClock,
                                                    motion = motion,
                                                    // Owner's bug round, 10 December 2026 (FP1): swapping to a
                                                    // bigger style re-wrapped the line and made the list jump; every
                                                    // line keeps one size and the sung one grows smoothly, as on the phone.
                                                    style = lineStyle,
                                                    grow = RiffLyricsPage.activeGrow,
                                                    inactiveAlpha = lineAlpha,
                                                )
                                            } else {
                                                RiffText(
                                                    text = line.text,
                                                    style = lineStyle,
                                                    color = RiffColors.white.copy(alpha = lineAlpha),
                                                    tracked = false,
                                                    maxLines = 8,
                                                )
                                            }
                                            activeLanguage?.let { lang ->
                                                line.translations[lang]?.let { tr ->
                                                    RiffText(
                                                        text = tr,
                                                        style = RiffRedesignPlayer.panelSubStyle,
                                                        color = RiffColors.white.copy(alpha = if (isActive) RiffOpacity.opaque else RiffRedesignPlayer.byAlpha),
                                                        tracked = false,
                                                        maxLines = 4,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (!follow.following) {
                                Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = RiffSpace.tight)) {
                                    RiffButton("Resume follow", { follow.onResume() }, emphasis = ButtonEmphasis.Quiet)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (sourceMenuOpen) {
        val selection = hostSlice?.selection ?: LyricsSourceSelection()
        val openPage = document?.sourceUrl?.takeIf(::lyricsSourcePage)?.let { url ->
            { runCatching { uriHandler.openUri(url) }; sourceMenuOpen = false }
        }
        RiffMenuPopup(
            lyricsSourceMenu(track, selection, openPage) { chosen ->
                dispatch(DesktopCommand.ChooseLyricsSource(chosen, track.id, track.scope))
                sourceMenuOpen = false
            },
            showDisabled = true,
        ) { sourceMenuOpen = false }
    }
    if (timingOpen && loaded != null) {
        LyricsTiming(
            loaded = loaded,
            onDismiss = { timingOpen = false },
            onNudge = { delta -> dispatch(lyricsNudgeCommand(track, loaded, delta)) },
        ) { offset ->
            dispatch(lyricsPreferenceCommand(track, loaded, offset, loaded.romanMode))
        }
    }
    if (sharePopup && shareSelection != null) {
        LyricsShareTools(shareable.slice(shareSelection!!), track) { sharePopup = false }
    }
}

@Composable
private fun RedesignSweptNowLyric(
    sung: String,
    word: String,
    rest: String,
    style: TextStyle,
    glowRadiusPx: Float,
    modifier: Modifier = Modifier,
) {
    val glow = remember(glowRadiusPx) {
        Shadow(
            color = RiffColors.white.copy(alpha = RiffRedesignPlayer.lyricsGlowAlpha),
            offset = Offset.Zero,
            blurRadius = glowRadiusPx,
        )
    }
    val dimColor = RiffColors.white.copy(alpha = RiffRedesignPlayer.lyricsNowDimAlpha)
    val annotated = remember(sung, word, rest, glow) {
        buildAnnotatedString {
            if (sung.isNotEmpty()) {
                withStyle(SpanStyle(color = RiffColors.white, shadow = glow)) { append(sung) }
            }
            if (word.isNotEmpty()) {
                val cut = (word.length * 0.45f).roundToInt().coerceIn(1, word.length)
                withStyle(SpanStyle(color = RiffColors.white, shadow = glow)) { append(word.substring(0, cut)) }
                if (cut < word.length) {
                    withStyle(SpanStyle(color = dimColor)) { append(word.substring(cut)) }
                }
            }
            if (rest.isNotEmpty()) {
                withStyle(SpanStyle(color = dimColor)) { append(rest) }
            }
        }
    }
    RiffText(
        text = annotated,
        style = style,
        color = dimColor,
        tracked = false,
        maxLines = 6,
        modifier = modifier,
    )
}

@Composable
private fun RedesignLyricDots() {
    Row(
        Modifier.padding(top = RiffRedesignPlayer.dotsTopPad, bottom = RiffRedesignPlayer.dotsBottomPad),
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.dotsGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) {
            Box(
                Modifier
                    .size(RiffRedesignPlayer.dotSize)
                    .clip(CircleShape)
                    .background(RiffColors.white.copy(alpha = RiffRedesignPlayer.lyricsD2Alpha), CircleShape),
            )
        }
    }
}

private data class RedesignQueueSlice(
    val remoteTargetPeerId: String?,
    val remoteQueue: com.musicglass.sync.QueueSnapshot?,
    val phoneQueueNotice: String?,
    val isShuffle: Boolean,
    val repeatMode: RepeatMode,
    val isPlaying: Boolean,
    val speed: Float,
    val queueSourceName: String?,
    val queueEntries: List<QueueEntry>,
    val currentEntryId: String?,
    val currentTrack: SongItem,
    val queueRevision: Long,
    val lastRemovedQueueItem: Pair<Int, QueueEntry>?,
    val stationMoods: List<StationMood> = emptyList(),
)

private val QUEUE_12H_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

private fun formatQueueClock12h(epochMs: Long): String =
    Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(QUEUE_12H_FORMAT).lowercase(Locale.US)

/**
 * Locked Redesign v2 Full Player Queue panel (`10-player-queue.png`, `10-player-phone-queue.png`).
 * Shrinking covers (80 -> 70 -> 62 -> 54 -> 48 dp in an 80 dp slot), aligned titles, start times + "in N min",
 * hover remove `×`, drag handle `=`, Autoplay section with "New batch", and top glass chip group.
 */
@Composable
internal fun FullPlayerRedesignQueuePanel(
    state: FullPlayerState,
    position: State<Long>,
    dispatch: HostCommandSink,
    compact: Boolean = false,
    onDjOrder: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val gallery = LocalFullPlayerGalleryOverride.current
    val host = LocalDesktopHost.current
    val remoteName = state.remoteName
    var showPlayed by remember { mutableStateOf(false) }

    val slice = host?.let { h ->
        remember(h, remoteName) {
            h.state.map { s ->
                val peerId = s.remoteTargetPeerId?.takeIf { remoteName != null }
                RedesignQueueSlice(
                    remoteTargetPeerId = peerId,
                    remoteQueue = peerId?.let { s.wifiSync.queueForPhone(it) },
                    phoneQueueNotice = s.wifiSync.phoneQueueNotice,
                    isShuffle = s.isShuffle,
                    repeatMode = s.repeatMode,
                    isPlaying = s.isPlaying,
                    speed = effectivePlaybackSpeed(s, s.currentTrack),
                    queueSourceName = s.queueSourcePlaylistId?.let { id -> s.libraryPlaylists.firstOrNull { it.id == id }?.name },
                    queueEntries = s.queueEntries,
                    currentEntryId = s.currentEntryId,
                    currentTrack = s.currentTrack,
                    queueRevision = s.queueRevision,
                    lastRemovedQueueItem = s.lastRemovedQueueItem,
                    stationMoods = s.stationMoods,
                )
            }.distinctUntilChanged()
        }.collectAsState(
            run {
                val s = h.snapshot
                val peerId = s.remoteTargetPeerId?.takeIf { remoteName != null }
                RedesignQueueSlice(
                    remoteTargetPeerId = peerId,
                    remoteQueue = peerId?.let { s.wifiSync.queueForPhone(it) },
                    phoneQueueNotice = s.wifiSync.phoneQueueNotice,
                    isShuffle = s.isShuffle,
                    repeatMode = s.repeatMode,
                    isPlaying = s.isPlaying,
                    speed = effectivePlaybackSpeed(s, s.currentTrack),
                    queueSourceName = s.queueSourcePlaylistId?.let { id -> s.libraryPlaylists.firstOrNull { it.id == id }?.name },
                    queueEntries = s.queueEntries,
                    currentEntryId = s.currentEntryId,
                    currentTrack = s.currentTrack,
                    queueRevision = s.queueRevision,
                    lastRemovedQueueItem = s.lastRemovedQueueItem,
                    stationMoods = s.stationMoods,
                )
            },
        ).value
    }

    val isRemote = remoteName != null
    val headTitle = if (isRemote) "Up next on $remoteName" else "Up next"
    val repeatOn = gallery?.queueRepeatOn ?: ((slice?.repeatMode ?: state.repeatMode) != RepeatMode.Off)
    val repeatIcon = if ((slice?.repeatMode ?: state.repeatMode) == RepeatMode.One) RiffIcons.RepeatOne else RiffIcons.Repeat

    // G16: a dropped row stays where it was dropped while the new order is on its way (a phone's queue is a round trip).
    var movedLocal by remember { mutableStateOf<QueueMoveInFlight?>(null) }
    var movedRemote by remember { mutableStateOf<QueueMoveInFlight?>(null) }
    LaunchedEffect(movedLocal) { if (movedLocal != null) { delay(QUEUE_MOVE_LOCAL_MS); movedLocal = null } }
    LaunchedEffect(movedRemote) { if (movedRemote != null) { delay(QUEUE_MOVE_REMOTE_MS); movedRemote = null } }
    val sentEntries = slice?.queueEntries.orEmpty()
    val entries = remember(sentEntries, movedLocal) { movedLocal.applyTo(sentEntries) { it.queueId } }
    val currentIndex = entries.indexOfFirst { it.queueId == slice?.currentEntryId }
    val earlierEntries = remember(entries, currentIndex) {
        if (currentIndex > 0) entries.subList(0, currentIndex) else emptyList()
    }
    val afterEntries = remember(entries, currentIndex) {
        if (currentIndex >= 0 && currentIndex + 1 < entries.size) entries.subList(currentIndex + 1, entries.size)
        else if (currentIndex < 0) entries
        else emptyList()
    }
    val (userUpcoming, autoplayEntries) = remember(afterEntries) { splitUpcomingAndAutoplay(afterEntries) }

    val computedSubtitle = remember(gallery?.queueSubtitle, slice, userUpcoming, autoplayEntries, remoteName) {
        gallery?.queueSubtitle ?: run {
            val remoteQ = slice?.remoteQueue
            if (isRemote && remoteQ != null) {
                val count = remoteQ.entries.size
                val length = episodeSpan((remoteQ.entries.sumOf { it.song.durationMs.coerceAtLeast(0L) } / 1_000L).toInt())
                "$count songs, $length \u00b7 changes go to the phone"
            } else {
                val src = slice?.queueSourceName?.takeIf { it.isNotBlank() }
                    // The album names the queue only when what comes next is of it (28 December 2026).
                    ?: state.track.album.takeIf { album -> album.isNotBlank() && userUpcoming.isNotEmpty() && userUpcoming.all { it.song.album == album } }
                val count = userUpcoming.size
                val totalMs = userUpcoming.sumOf { it.song.durationMs.coerceAtLeast(0L) }
                val length = episodeSpan((totalMs / 1_000L).toInt())
                buildList {
                    if (src != null) add("From $src")
                    if (count > 0) add("$count ${if (count == 1) "song" else "songs"}, $length")
                }.joinToString(" \u00b7 ").ifBlank { if (autoplayEntries.isNotEmpty()) "Autoplay goes on from here" else "Nothing after this song" }
            }
        }
    }

    val bodyPadX = if (compact) RiffRedesignPlayer.panelCompactPadX else RiffRedesignPlayer.queueOuterPadX
    val bodyTop = if (compact) RiffRedesignPlayer.panelCompactBodyTop else RiffRedesignPlayer.panelBodyTop
    val bodyBottom = if (compact) RiffRedesignPlayer.panelCompactBodyBottom else RiffRedesignPlayer.panelBodyBottom

    Box(modifier.fillMaxSize().testTag("player_queue_panel")) {
        FullPlayerRedesignPanelHeader(
            title = headTitle,
            subtitle = computedSubtitle,
            compact = compact,
            modifier = Modifier.align(Alignment.TopStart),
        ) {
            if (!isRemote) {
                RedesignPanelChip(
                    label = "Played",
                    icon = RiffIcons.History,
                    active = showPlayed,
                    onClick = { showPlayed = !showPlayed },
                )
                RedesignChipSep()
            }
            RedesignPanelChip(
                label = "Shuffle again",
                icon = RiffIcons.Shuffle,
                onClick = {
                    if (slice?.isShuffle == true) dispatch(DesktopCommand.ReshuffleQueue)
                    else dispatch(DesktopCommand.ToggleShuffle)
                },
            )
            RedesignChipSep()
            RedesignPanelChip(
                label = "Repeat",
                icon = repeatIcon,
                active = repeatOn,
                semanticLabel = if (repeatOn) "Repeat on" else "Repeat",
                onClick = { dispatch(DesktopCommand.ToggleRepeat) },
            )
            if (!isRemote) {
                RedesignChipSep()
                QueueMoreChip(sentEntries, slice?.queueSourceName, dispatch, onDjOrder)
            }
        }

        // Queue body (matches Lyrics panel: avoid full-height CompositingStrategy.Offscreen DstIn FBO on every frame).
        Box(
            Modifier
                .fillMaxSize()
                .padding(start = bodyPadX, end = bodyPadX, top = bodyTop, bottom = bodyBottom)
                .clipToBounds(),
        ) {
            val fixtureItems = gallery?.queueItems
            if (fixtureItems != null) {
                Column(Modifier.fillMaxSize()) {
                    fixtureItems.forEachIndexed { idx, row ->
                        val coverSize = RiffRedesignPlayer.queueCoverSizes[idx.coerceAtMost(RiffRedesignPlayer.queueCoverSizes.lastIndex)]
                        RedesignQueueItemRow(
                            title = row.title,
                            artist = row.artist,
                            artworkUrl = row.artworkUrl,
                            coverSize = coverSize,
                            startTime = row.startTime,
                            inLabel = row.inLabel,
                            forceHovered = row.hovered,
                            onPlay = {},
                            onRemove = {},
                        )
                    }
                    val autoRows = gallery.autoplayItems.orEmpty()
                    if (autoRows.isNotEmpty()) {
                        RedesignAutoplayHeader(
                            subtitle = gallery.autoplaySubtitle ?: "Songs like this, after the album",
                            onNewBatch = { dispatch(DesktopCommand.RefreshSuggestions) },
                        )
                        val autoSize = RiffRedesignPlayer.queueCoverSizes.last()
                        autoRows.forEach { row ->
                            RedesignQueueItemRow(
                                title = row.title,
                                artist = row.artist,
                                artworkUrl = row.artworkUrl,
                                coverSize = autoSize,
                                startTime = row.startTime,
                                inLabel = null,
                                forceHovered = row.hovered,
                                onPlay = {},
                                onRemove = {},
                            )
                        }
                    }
                }
            } else if (isRemote && slice?.remoteTargetPeerId != null && slice.remoteQueue != null) {
                val peerId = slice.remoteTargetPeerId
                val rQueue = remember(slice.remoteQueue, movedRemote) {
                    slice.remoteQueue.copy(entries = movedRemote.applyTo(slice.remoteQueue.entries) { it.entryId })
                }
                val reqCounter = remember(peerId) { java.util.concurrent.atomic.AtomicLong(1L) }
                fun sendEdit(build: (String) -> com.musicglass.sync.QueueEdit) {
                    val reqId = "pc-${reqCounter.getAndIncrement()}"
                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.EditPhoneQueue(peerId, build(reqId))))
                }
                val rCurrentIdx = rQueue.entries.indexOfFirst { it.entryId == rQueue.currentEntryId }
                val rUpcoming = if (rCurrentIdx >= 0 && rCurrentIdx + 1 < rQueue.entries.size) {
                    rQueue.entries.subList(rCurrentIdx + 1, rQueue.entries.size)
                } else rQueue.entries
                val rDraggableRows = remember(rQueue.entries, rUpcoming) {
                    val fullIndexById = rQueue.entries.indices.associateBy { rQueue.entries[it].entryId }
                    rUpcoming.mapIndexed { idx, entry ->
                        RedesignDraggableRow(
                            id = entry.entryId,
                            title = entry.song.title,
                            artist = entry.song.artist,
                            artworkUrl = entry.song.artworkUrl,
                            coverSize = RiffRedesignPlayer.queueCoverSizes[idx.coerceAtMost(RiffRedesignPlayer.queueCoverSizes.lastIndex)],
                            queueIndex = fullIndexById[entry.entryId] ?: idx,
                        )
                    }
                }
                val queueTick by remember(position) { derivedStateOf { position.value / 30_000L } }
                val (nowMs, positionMs) = remember(queueTick) {
                    System.currentTimeMillis() to Snapshot.withoutReadObservation { position.value }
                }
                val endsAt = queuePlaybackEndsAt(state.playing, state.repeatMode == RepeatMode.One, state.track.durationMs, positionMs, nowMs, 1f)
                val remoteStartTimes = remember(rUpcoming, endsAt) {
                    var cursor = endsAt
                    rUpcoming.map { entry ->
                        val start = cursor
                        cursor = cursor?.let { t -> entry.song.durationMs.takeIf { it > 0 }?.let { t + it } }
                        start
                    }
                }
                val remoteListState = rememberRiffLazyListState()
                val latestRemoteQueue by rememberUpdatedState(rQueue)
                RedesignDraggableQueueBox(
                    listState = remoteListState,
                    draggableRows = rDraggableRows,
                    onMove = { draggedId, _, targetId, _ ->
                        val q = latestRemoteQueue
                        val ids = q.entries.map { it.entryId }
                        val fromIdx = ids.indexOf(draggedId)
                        val toIdx = ids.indexOf(targetId)
                        if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                            val afterId = remoteQueueMoveAfterId(ids, fromIdx, toIdx)
                            movedRemote = QueueMoveInFlight(ids, fromIdx, toIdx)
                            sendEdit { com.musicglass.sync.QueueEdit.Move(it, q.revision, draggedId, afterId) }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                ) { draggingId, draggedHeightPx, registerRowBounds, registerHandleBounds, registerRemoveBounds, clearBounds ->
                    val rowMotion = LocalMotionPolicy.current
                    RiffLazyColumn(
                        Modifier.fillMaxSize(),
                        state = remoteListState,
                        userScrollEnabled = draggingId == null,
                    ) {
                        itemsIndexed(rUpcoming, key = { _, e -> e.entryId }) { idx, entry ->
                            val startMs = remoteStartTimes.getOrNull(idx)
                            val coverSize = RiffRedesignPlayer.queueCoverSizes[idx.coerceAtMost(RiffRedesignPlayer.queueCoverSizes.lastIndex)]
                            DisposableEffect(entry.entryId) { onDispose { clearBounds(entry.entryId) } }
                            if (draggingId == entry.entryId) {
                                RedesignQueueGhostSlot(
                                    heightPx = draggedHeightPx,
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = GlassMotion.timed(GlassMotion.selectionMs, rowMotion),
                                        placementSpec = GlassMotion.settle(rowMotion),
                                        fadeOutSpec = GlassMotion.exit(GlassMotion.selectionMs, rowMotion),
                                    ),
                                )
                            } else {
                                RedesignQueueItemRow(
                                    title = entry.song.title,
                                    artist = entry.song.artist,
                                    artworkUrl = entry.song.artworkUrl,
                                    coverSize = coverSize,
                                    startTime = startMs?.let(::formatQueueClock12h).orEmpty(),
                                    inLabel = queueInLabel(startMs, nowMs),
                                    forceHovered = false,
                                    onPlay = { sendEdit { com.musicglass.sync.QueueEdit.Jump(it, rQueue.revision, entry.entryId) } },
                                    onRemove = { sendEdit { com.musicglass.sync.QueueEdit.Remove(it, rQueue.revision, entry.entryId) } },
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = GlassMotion.timed(GlassMotion.selectionMs, rowMotion),
                                        placementSpec = GlassMotion.settle(rowMotion),
                                        fadeOutSpec = GlassMotion.exit(GlassMotion.selectionMs, rowMotion),
                                    ),
                                    onRowBounds = { registerRowBounds(entry.entryId, it) },
                                    onHandleBounds = { registerHandleBounds(entry.entryId, it) },
                                    onRemoveBounds = { registerRemoveBounds(entry.entryId, it) },
                                )
                            }
                        }
                    }
                }
            } else {
                // Quantised in derivedStateOf: remember(position.value / 30 s) still read the clock every tick.
                val queueTick by remember(position) { derivedStateOf { position.value / 30_000L } }
                val (nowMs, positionMs) = remember(queueTick) {
                    System.currentTimeMillis() to Snapshot.withoutReadObservation { position.value }
                }
                val endsAt = queuePlaybackEndsAt(
                    isPlaying = slice?.isPlaying ?: state.playing,
                    repeatOne = (slice?.repeatMode ?: state.repeatMode) == RepeatMode.One,
                    durationMs = state.track.durationMs,
                    positionMs = positionMs,
                    nowMs = nowMs,
                    speed = slice?.speed ?: 1f,
                )
                val allAfterStarts = remember(afterEntries, endsAt, slice?.speed) {
                    queueStartTimes(afterEntries, endsAt, slice?.speed ?: 1f)
                }
                val startById = remember(afterEntries, allAfterStarts) {
                    afterEntries.indices.associate { afterEntries[it].queueId to allAfterStarts[it] }
                }
                val rev = slice?.queueRevision ?: 0L
                val localDraggableRows = remember(entries, userUpcoming, autoplayEntries) {
                    val fullIndexById = entries.indices.associateBy { entries[it].queueId }
                    val autoSize = RiffRedesignPlayer.queueCoverSizes.last()
                    buildList(userUpcoming.size + autoplayEntries.size) {
                        userUpcoming.forEachIndexed { idx, entry ->
                            add(
                                RedesignDraggableRow(
                                    id = entry.queueId,
                                    title = entry.song.title,
                                    artist = entry.song.artist,
                                    artworkUrl = entry.song.artworkUrl,
                                    coverSize = RiffRedesignPlayer.queueCoverSizes[idx.coerceAtMost(RiffRedesignPlayer.queueCoverSizes.lastIndex)],
                                    queueIndex = fullIndexById[entry.queueId] ?: idx,
                                ),
                            )
                        }
                        autoplayEntries.forEach { entry ->
                            add(
                                RedesignDraggableRow(
                                    id = entry.queueId,
                                    title = entry.song.title,
                                    artist = entry.song.artist,
                                    artworkUrl = entry.song.artworkUrl,
                                    coverSize = autoSize,
                                    queueIndex = fullIndexById[entry.queueId] ?: 0,
                                ),
                            )
                        }
                    }
                }
                val latestEntries by rememberUpdatedState(entries)
                val latestCurrentIndex by rememberUpdatedState(currentIndex)
                val latestRevision by rememberUpdatedState(rev)

                Column(Modifier.fillMaxSize()) {
                    if (slice?.lastRemovedQueueItem != null) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = RiffRedesignPlayer.queueRowPadX, vertical = RiffRedesignPlayer.queueRowPadY)
                                .clip(RoundedCornerShape(RiffRedesignPlayer.queueRowCorner))
                                .background(RiffColors.white.copy(alpha = RiffRedesignPlayer.queueRowHoverAlpha))
                                .padding(horizontal = RiffRedesignPlayer.queueRowGap, vertical = RiffSpace.tight),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            RiffText("Removed from queue", style = RiffRedesignPlayer.queueSubStyle, color = RiffColors.white, tracked = false)
                            RiffButton("Undo", { dispatch(DesktopCommand.UndoQueueAction) }, emphasis = ButtonEmphasis.Quiet)
                        }
                    }
                    if (userUpcoming.isEmpty() && autoplayEntries.isEmpty() && (!showPlayed || earlierEntries.isEmpty())) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                            RiffText(
                                if (showPlayed) "Nothing was played before this song, and nothing comes after it." else "Nothing else in the queue.",
                                style = RiffRedesignPlayer.panelSubStyle,
                                color = RiffColors.white.copy(alpha = RiffRedesignPlayer.byAlpha),
                                tracked = false,
                                maxLines = 2,
                                modifier = Modifier.padding(horizontal = RiffRedesignPlayer.queueRowPadX),
                            )
                        }
                    } else {
                        // Owner, 11 December 2026: the played songs sit above Up next, out of sight, so pressing Played
                        // takes the list to their top; turning it off goes back to the top of Up next.
                        val queueListState = rememberRiffLazyListState()
                        LaunchedEffect(showPlayed) { queueListState.scrollToItem(0) }
                        RedesignDraggableQueueBox(
                            listState = queueListState,
                            draggableRows = localDraggableRows,
                            onMove = { draggedId, _, targetId, _ ->
                                val live = latestEntries
                                val fromIdx = live.indexOfFirst { it.queueId == draggedId }
                                val toIdx = live.indexOfFirst { it.queueId == targetId }
                                val minTarget = (latestCurrentIndex + 1).coerceAtLeast(0)
                                if (fromIdx >= 0 && toIdx >= 0) {
                                    val clamped = toIdx.coerceIn(minTarget, live.lastIndex)
                                    if (clamped != fromIdx) {
                                        movedLocal = QueueMoveInFlight(live.map { it.queueId }, fromIdx, clamped)
                                        dispatch(DesktopCommand.MoveQueueEntryToPosition(draggedId, clamped, latestRevision))
                                    }
                                }
                            },
                            modifier = Modifier.weight(RiffRedesignShell.fullFraction).fillMaxWidth(),
                        ) { draggingId, draggedHeightPx, registerRowBounds, registerHandleBounds, registerRemoveBounds, clearBounds ->
                            val rowMotion = LocalMotionPolicy.current
                            RiffLazyColumn(
                                Modifier.fillMaxSize(),
                                state = queueListState,
                                userScrollEnabled = draggingId == null,
                            ) {
                                if (showPlayed) {
                                    item(key = "played_heading") {
                                        RiffText(
                                            if (earlierEntries.isEmpty()) "Nothing was played before this song" else "Played",
                                            style = RiffRedesignPlayer.queueSecStyle,
                                            color = RiffColors.white.copy(alpha = RiffRedesignPlayer.byAlpha),
                                            tracked = false,
                                            modifier = Modifier.padding(
                                                horizontal = RiffRedesignPlayer.queueRowPadX,
                                                vertical = RiffRedesignPlayer.queueRowPadY,
                                            ),
                                        )
                                    }
                                    itemsIndexed(earlierEntries, key = { _, e -> "earlier:${e.queueId}" }) { _, entry ->
                                        RedesignQueueItemRow(
                                            title = entry.song.title,
                                            artist = entry.song.artist,
                                            artworkUrl = entry.song.artworkUrl,
                                            coverSize = RiffRedesignPlayer.queueCoverSizes.last(),
                                            startTime = "",
                                            inLabel = null,
                                            forceHovered = false,
                                            draggable = false,
                                            onPlay = { dispatch(DesktopCommand.PlayQueueEntry(entry.queueId, rev)) },
                                            onRemove = { dispatch(DesktopCommand.RemoveQueueEntry(entry.queueId)) },
                                            song = entry.song,
                                        )
                                    }
                                }
                                itemsIndexed(userUpcoming, key = { _, e -> e.queueId }) { idx, entry ->
                                    val coverSize = RiffRedesignPlayer.queueCoverSizes[idx.coerceAtMost(RiffRedesignPlayer.queueCoverSizes.lastIndex)]
                                    val startMs = startById[entry.queueId]
                                    DisposableEffect(entry.queueId) { onDispose { clearBounds(entry.queueId) } }
                                    if (draggingId == entry.queueId) {
                                        RedesignQueueGhostSlot(
                                            heightPx = draggedHeightPx,
                                            modifier = Modifier.animateItem(
                                                fadeInSpec = GlassMotion.timed(GlassMotion.selectionMs, rowMotion),
                                                placementSpec = GlassMotion.settle(rowMotion),
                                                fadeOutSpec = GlassMotion.exit(GlassMotion.selectionMs, rowMotion),
                                            ),
                                        )
                                    } else {
                                        RedesignQueueItemRow(
                                            title = entry.song.title,
                                            artist = entry.song.artist,
                                            artworkUrl = entry.song.artworkUrl,
                                            coverSize = coverSize,
                                            startTime = startMs?.let(::formatQueueClock12h).orEmpty(),
                                            inLabel = queueInLabel(startMs, nowMs),
                                            forceHovered = false,
                                            onPlay = { dispatch(DesktopCommand.PlayQueueEntry(entry.queueId, rev)) },
                                            onRemove = { dispatch(DesktopCommand.RemoveQueueEntry(entry.queueId)) },
                                            song = entry.song,
                                            onMove = { by ->
                                                val live = latestEntries
                                                val from = live.indexOfFirst { it.queueId == entry.queueId }
                                                val to = (from + by).coerceIn((latestCurrentIndex + 1).coerceAtLeast(0), live.lastIndex.coerceAtLeast(latestCurrentIndex + 1))
                                                if (from >= 0 && to != from) dispatch(DesktopCommand.MoveQueueEntryToPosition(entry.queueId, to, latestRevision))
                                            },
                                            modifier = Modifier.animateItem(
                                                fadeInSpec = GlassMotion.timed(GlassMotion.selectionMs, rowMotion),
                                                placementSpec = GlassMotion.settle(rowMotion),
                                                fadeOutSpec = GlassMotion.exit(GlassMotion.selectionMs, rowMotion),
                                            ),
                                            onRowBounds = { registerRowBounds(entry.queueId, it) },
                                            onHandleBounds = { registerHandleBounds(entry.queueId, it) },
                                            onRemoveBounds = { registerRemoveBounds(entry.queueId, it) },
                                        )
                                    }
                                }
                                if (autoplayEntries.isNotEmpty()) {
                                    item(key = "autoplay_heading") {
                                        RedesignAutoplayHeader(
                                            subtitle = "Songs like this",
                                            onNewBatch = { dispatch(DesktopCommand.RefreshSuggestions) },
                                        )
                                        StationMoodChips(slice?.stationMoods.orEmpty(), dispatch)
                                    }
                                    val autoSize = RiffRedesignPlayer.queueCoverSizes.last()
                                    itemsIndexed(autoplayEntries, key = { _, e -> e.queueId }) { _, entry ->
                                        val startMs = startById[entry.queueId]
                                        DisposableEffect(entry.queueId) { onDispose { clearBounds(entry.queueId) } }
                                        if (draggingId == entry.queueId) {
                                            RedesignQueueGhostSlot(
                                                heightPx = draggedHeightPx,
                                                modifier = Modifier.animateItem(
                                                    fadeInSpec = GlassMotion.timed(GlassMotion.selectionMs, rowMotion),
                                                    placementSpec = GlassMotion.settle(rowMotion),
                                                    fadeOutSpec = GlassMotion.exit(GlassMotion.selectionMs, rowMotion),
                                                ),
                                            )
                                        } else {
                                            RedesignQueueItemRow(
                                                title = entry.song.title,
                                                artist = entry.song.artist,
                                                artworkUrl = entry.song.artworkUrl,
                                                coverSize = autoSize,
                                                startTime = startMs?.let(::formatQueueClock12h).orEmpty(),
                                                inLabel = null,
                                                forceHovered = false,
                                                onPlay = { dispatch(DesktopCommand.PlayQueueEntry(entry.queueId, rev)) },
                                                onRemove = { dispatch(DesktopCommand.RemoveQueueEntry(entry.queueId)) },
                                                song = entry.song,
                                                onMove = { by ->
                                                    val live = latestEntries
                                                    val from = live.indexOfFirst { it.queueId == entry.queueId }
                                                    val to = (from + by).coerceIn((latestCurrentIndex + 1).coerceAtLeast(0), live.lastIndex.coerceAtLeast(latestCurrentIndex + 1))
                                                    if (from >= 0 && to != from) dispatch(DesktopCommand.MoveQueueEntryToPosition(entry.queueId, to, latestRevision))
                                                },
                                                modifier = Modifier.animateItem(
                                                    fadeInSpec = GlassMotion.timed(GlassMotion.selectionMs, rowMotion),
                                                    placementSpec = GlassMotion.settle(rowMotion),
                                                    fadeOutSpec = GlassMotion.exit(GlassMotion.selectionMs, rowMotion),
                                                ),
                                                onRowBounds = { registerRowBounds(entry.queueId, it) },
                                                onHandleBounds = { registerHandleBounds(entry.queueId, it) },
                                                onRemoveBounds = { registerRemoveBounds(entry.queueId, it) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** What else can be done with the whole queue: a DJ's order (feature 6), and keeping it as a playlist (feature 11). */
@Composable
private fun QueueMoreChip(entries: List<QueueEntry>, source: String?, dispatch: HostCommandSink, onDjOrder: () -> Unit) {
    val placed = rememberPlacedBounds()
    var open by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    val songs = remember(entries) { entries.map { it.song }.filterNot { it.isLive } }
    Box(Modifier.placedBounds(placed)) {
        RedesignPanelChip(label = "More", icon = RiffIcons.More, semanticLabel = "More for the queue", onClick = { open = true })
        RiffMenuPopup(
            listOf(
                MenuAction("dj-order", "DJ order", RiffIcons.EncoreBars, enabled = songs.size > 2) { dispatch(DesktopCommand.Dj(DjAction.Open)); onDjOrder() },
                MenuAction("save-queue", "Save as a playlist", RiffIcons.Add, enabled = songs.isNotEmpty()) { naming = true },
            ),
            showDisabled = true, buttonAnchor = if (open) placed.inWindow() else null, expanded = open, onDismiss = { open = false },
        )
    }
    if (naming) NameDialog("Save the queue as a playlist", source ?: "Queue, ${java.time.LocalDate.now().format(QUEUE_DAY_FORMAT)}", { naming = false }) { name ->
        naming = false; dispatch(DesktopCommand.CreatePlaylistFromTracks(name, songs))
    }
}
private val QUEUE_DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM", Locale.US)

/** Feature 27: other directions for the radio, as YouTube Music names them for the song that plays. */
@Composable
private fun StationMoodChips(moods: List<StationMood>, dispatch: HostCommandSink) {
    if (moods.size < 2) return
    Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = RiffRedesignPlayer.queueRowPadX).padding(bottom = RiffSpace.item).testTag("station_moods"),
        horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap)) {
        moods.forEach { mood -> RiffChip(mood.label, mood.selected, { if (!mood.selected) dispatch(DesktopCommand.SteerRadio(mood)) }) }
    }
}

@Composable
private fun RedesignAutoplayHeader(
    subtitle: String,
    onNewBatch: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(
                start = RiffRedesignPlayer.queueRowPadX,
                end = RiffRedesignPlayer.queueRowPadX,
                top = RiffRedesignPlayer.queueSecTop,
                bottom = RiffRedesignPlayer.queueSecBottom,
            )
            .height(RiffRedesignPlayer.queueSecHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            Modifier.weight(RiffRedesignShell.fullFraction),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.queueSecSpanGap),
        ) {
            RiffText("Autoplay", style = RiffRedesignPlayer.queueSecStyle, color = RiffColors.white, tracked = false, maxLines = 1)
            RiffText(
                subtitle,
                style = RiffRedesignPlayer.queueSubStyle.copy(fontWeight = FontWeight.Medium),
                color = RiffColors.white.copy(alpha = RiffRedesignPlayer.queueSubAlpha),
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        RedesignChipGroup {
            RedesignPanelChip(
                label = "New batch",
                icon = RiffIcons.Refresh,
                onClick = onNewBatch,
            )
        }
    }
}

/**
 * Splits [afterEntries] into Up next and trailing Autoplay while preserving true playback order when the user drags an
 * Autoplay track up into Up next.
 */
internal fun splitUpcomingAndAutoplay(afterEntries: List<QueueEntry>): Pair<List<QueueEntry>, List<QueueEntry>> {
    val split = afterEntries.indexOfLast { !it.automatic } + 1
    return afterEntries.subList(0, split) to afterEntries.subList(split, afterEntries.size)
}

/**
 * Computes the `afterEntryId` anchor for [com.musicglass.sync.QueueEdit.Move] when dragging the entry at [draggedIndex]
 * onto [targetIndex]. Moving down lands after [targetIndex]; moving up lands before [targetIndex] (`null` for index 0).
 */
internal fun remoteQueueMoveAfterId(entryIds: List<String>, draggedIndex: Int, targetIndex: Int): String? {
    require(draggedIndex in entryIds.indices && targetIndex in entryIds.indices && draggedIndex != targetIndex)
    return when {
        targetIndex > draggedIndex -> entryIds[targetIndex]
        targetIndex == 0 -> null
        else -> entryIds[targetIndex - 1]
    }
}

/** G16: a queue move that was asked for and not answered yet: the order it was made in, and what moves where. */
internal data class QueueMoveInFlight(val order: List<String>, val from: Int, val to: Int)

/** The rows as they will be, while they still stand in the order the move was made in; the real order as soon as it comes. */
internal fun <T> QueueMoveInFlight?.applyTo(rows: List<T>, id: (T) -> String): List<T> {
    if (this == null || rows.size != order.size || from !in rows.indices || to !in rows.indices) return rows
    if (rows.indices.any { id(rows[it]) != order[it] }) return rows
    return rows.toMutableList().apply { add(to, removeAt(from)) }
}

private const val QUEUE_MOVE_LOCAL_MS = 3_000L
private const val QUEUE_MOVE_REMOTE_MS = 6_000L

private data class RedesignDraggableRow(
    val id: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val coverSize: Dp,
    val queueIndex: Int,
)

private class RedesignQueueDragSession(
    val row: RedesignDraggableRow,
    val grabOffsetY: Float,
    val rowHeightPx: Float,
    initialPointerY: Float,
) {
    var pointerYInViewport by mutableFloatStateOf(initialPointerY)
}

@Composable
private fun RedesignQueueGhostSlot(heightPx: Float, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val heightDp = with(density) { heightPx.coerceAtLeast(1f).toDp() }
    Box(
        modifier
            .fillMaxWidth()
            .height(heightDp)
            .padding(horizontal = RiffRedesignPlayer.queueRowPadX, vertical = RiffRedesignPlayer.queueRowPadY)
            .clip(RoundedCornerShape(RiffRedesignPlayer.queueRowCorner))
            .background(RiffColors.white.copy(alpha = RiffOpacity.border)),
    )
}

/**
 * Container-level drag-to-reorder host for Redesign queue lists. Intercepts on [PointerEventPass.Initial] so neither
 * `LazyColumn` scroll nor row clicks steal the drag, tracks pointer Y in viewport coordinates even if the original slot
 * scrolls off-screen, auto-scrolls near the top/bottom edges, and renders a live insertion bar + floating dragged row.
 */
@Composable
private fun RedesignDraggableQueueBox(
    listState: LazyListState,
    draggableRows: List<RedesignDraggableRow>,
    onMove: (draggedId: String, draggedQueueIndex: Int, targetId: String, targetQueueIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (
        draggingId: String?,
        draggedHeightPx: Float,
        registerRowBounds: (String, Rect) -> Unit,
        registerHandleBounds: (String, Rect) -> Unit,
        registerRemoveBounds: (String, Rect?) -> Unit,
        clearBounds: (String) -> Unit,
    ) -> Unit,
) {
    var dragSession by remember { mutableStateOf<RedesignQueueDragSession?>(null) }
    val density = LocalDensity.current
    val edgeZonePx = with(density) { RiffQueuePanel.edgeScrollZone.toPx() }
    val viewportBoundsInWindow = remember { AtomicReference(Rect.Zero) }
    var viewportHeightPx by remember { mutableFloatStateOf(0f) }
    val rowRectsInWindow = remember { HashMap<String, Rect>() }
    val handleRectsInWindow = remember { HashMap<String, Rect>() }
    val removeRectsInWindow = remember { HashMap<String, Rect>() }
    val latestRows by rememberUpdatedState(draggableRows)
    val latestOnMove by rememberUpdatedState(onMove)

    LaunchedEffect(draggableRows, dragSession) {
        val active = dragSession ?: return@LaunchedEffect
        if (draggableRows.none { it.id == active.row.id }) dragSession = null
    }

    LaunchedEffect(dragSession, edgeZonePx) {
        val session = dragSession ?: return@LaunchedEffect
        var lastFrameNanos = 0L
        var fractionalPx = 0f
        while (isActive && dragSession === session) {
            val frameNanos = withFrameNanos { it }
            if (lastFrameNanos == 0L) {
                lastFrameNanos = frameNanos
                continue
            }
            val dtSec = ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, REDESIGN_DRAG_EDGE_MAX_DT_SEC)
            lastFrameNanos = frameNanos
            if (dtSec <= 0f) continue
            val velocityPxPerSec = queueEdgeScrollVelocityPxPerSec(
                pointerYInViewport = session.pointerYInViewport,
                viewportHeightPx = viewportHeightPx,
                edgeZonePx = edgeZonePx,
                density = density.density,
            )
            if (velocityPxPerSec == 0f) {
                fractionalPx = 0f
                continue
            }
            val canScroll = if (velocityPxPerSec < 0f) listState.canScrollBackward else listState.canScrollForward
            if (!canScroll) {
                fractionalPx = 0f
                continue
            }
            val desired = velocityPxPerSec * dtSec + fractionalPx
            var consumed = 0f
            listState.scroll(MutatePriority.UserInput) {
                consumed = scrollBy(desired)
            }
            fractionalPx = if (consumed == 0f && abs(desired) >= 1f) 0f else desired - consumed
        }
    }

    fun visibleDraggablePlaces(): List<QueueRowPlace> {
        val byId = latestRows.associateBy { it.id }
        val viewportStart = listState.layoutInfo.viewportStartOffset
        return listState.layoutInfo.visibleItemsInfo
            .filter { it.key is String && it.key in byId }
            .map { QueueRowPlace(it.key as String, it.offset - viewportStart, it.size) }
    }

    fun commitDrop(session: RedesignQueueDragSession) {
        val byId = latestRows.associateBy { it.id }
        val draggedRow = byId[session.row.id] ?: return
        val placed = visibleDraggablePlaces()
        val draggedTopY = queueDraggedRowTopPx(
            pointerYInViewport = session.pointerYInViewport,
            grabOffsetY = session.grabOffsetY,
            viewportHeightPx = viewportHeightPx,
        )
        val draggedCentreY = draggedTopY + session.rowHeightPx / 2f
        val targetId = queueDropTargetAtViewportY(session.row.id, draggedCentreY, placed) ?: return
        val targetRow = byId[targetId] ?: return
        if (targetRow.queueIndex != draggedRow.queueIndex) {
            latestOnMove(draggedRow.id, draggedRow.queueIndex, targetRow.id, targetRow.queueIndex)
        }
    }

    Box(
        modifier
            .onGloballyPositioned { coords ->
                val bounds = coords.boundsInWindow()
                viewportBoundsInWindow.set(bounds)
                viewportHeightPx = bounds.height
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val initialEvent = currentEvent
                    if (initialEvent.buttons.isSecondaryPressed ||
                        (initialEvent.button != null && initialEvent.button != PointerButton.Primary)
                    ) return@awaitEachGesture
                    val vp = viewportBoundsInWindow.get()
                    if (vp == Rect.Zero) return@awaitEachGesture
                    val downWindow = Offset(vp.left + down.position.x, vp.top + down.position.y)
                    val hitRemove = removeRectsInWindow.values.any { rect ->
                        downWindow.x in rect.left..rect.right && downWindow.y in rect.top..rect.bottom
                    }
                    if (hitRemove) return@awaitEachGesture

                    val handleHitId = handleRectsInWindow.entries.firstOrNull { (_, rect) ->
                        downWindow.x in rect.left..rect.right && downWindow.y in rect.top..rect.bottom
                    }?.key
                    val hitId = handleHitId ?: rowRectsInWindow.entries.firstOrNull { (_, rect) ->
                        downWindow.x in rect.left..rect.right && downWindow.y in rect.top..rect.bottom
                    }?.key ?: return@awaitEachGesture
                    val onHandle = handleHitId != null
                    val hitRow = latestRows.firstOrNull { it.id == hitId } ?: return@awaitEachGesture
                    val rowRect = rowRectsInWindow[hitId] ?: return@awaitEachGesture

                    val rowHeightPx = rowRect.height.coerceAtLeast(1f)
                    val grabOffsetY = (downWindow.y - rowRect.top).coerceIn(0f, rowHeightPx)
                    val touchSlop = viewConfiguration.touchSlop
                    var activeSession: RedesignQueueDragSession? = null

                    if (onHandle) {
                        // Grabbing the drag handle lifts the row immediately and prevents accidental play-on-release.
                        down.consume()
                        activeSession = RedesignQueueDragSession(
                            row = hitRow,
                            grabOffsetY = grabOffsetY,
                            rowHeightPx = rowHeightPx,
                            initialPointerY = down.position.y,
                        )
                        dragSession = activeSession
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            if (activeSession != null && dragSession !== activeSession) break
                            if (!change.pressed) {
                                if (activeSession != null) {
                                    change.consume()
                                    activeSession.pointerYInViewport = change.position.y
                                    commitDrop(activeSession)
                                }
                                break
                            }
                            val currentY = change.position.y
                            if (activeSession == null) {
                                if (abs(currentY - down.position.y) >= touchSlop) {
                                    change.consume()
                                    activeSession = RedesignQueueDragSession(
                                        row = hitRow,
                                        grabOffsetY = grabOffsetY,
                                        rowHeightPx = rowHeightPx,
                                        initialPointerY = currentY,
                                    )
                                    dragSession = activeSession
                                }
                            } else {
                                change.consume()
                                activeSession.pointerYInViewport = currentY
                            }
                        }
                    } finally {
                        if (activeSession != null && dragSession === activeSession) {
                            dragSession = null
                        }
                    }
                }
            }
            .testTag("redesign_queue_list"),
    ) {
        content(
            dragSession?.row?.id,
            dragSession?.rowHeightPx ?: 0f,
            { id, rect -> rowRectsInWindow[id] = rect },
            { id, rect -> handleRectsInWindow[id] = rect },
            { id, rect -> if (rect == null) removeRectsInWindow.remove(id) else removeRectsInWindow[id] = rect },
            { id ->
                rowRectsInWindow.remove(id)
                handleRectsInWindow.remove(id)
                removeRectsInWindow.remove(id)
            },
        )

        val activeDrag = dragSession
        if (activeDrag != null) {
            val accent = LocalAccent.current
            val dropIndicatorY by remember(activeDrag) {
                derivedStateOf {
                    val placed = visibleDraggablePlaces()
                    val draggedTopY = queueDraggedRowTopPx(
                        pointerYInViewport = activeDrag.pointerYInViewport,
                        grabOffsetY = activeDrag.grabOffsetY,
                        viewportHeightPx = viewportHeightPx,
                    )
                    val draggedCentreY = draggedTopY + activeDrag.rowHeightPx / 2f
                    val targetId = queueDropTargetAtViewportY(activeDrag.row.id, draggedCentreY, placed)
                        ?: return@derivedStateOf null
                    val targetPlace = placed.firstOrNull { it.id == targetId } ?: return@derivedStateOf null
                    val draggedIndex = latestRows.firstOrNull { it.id == activeDrag.row.id }?.queueIndex
                    val targetIndex = latestRows.firstOrNull { it.id == targetId }?.queueIndex
                    val rawY = if (draggedIndex != null && targetIndex != null && targetIndex > draggedIndex) {
                        (targetPlace.top + targetPlace.height).toFloat()
                    } else {
                        targetPlace.top.toFloat()
                    }
                    val barH = with(density) { RiffQueuePanel.dropIndicatorHeight.toPx() }
                    rawY.coerceIn(0f, (viewportHeightPx - barH).coerceAtLeast(0f))
                }
            }
            dropIndicatorY?.let { yPx ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .zIndex(5f)
                        .offset { IntOffset(0, yPx.roundToInt()) }
                        .padding(horizontal = RiffRedesignPlayer.queueRowPadX)
                        .height(RiffQueuePanel.dropIndicatorHeight)
                        .clip(RoundedCornerShape(RiffQueuePanel.dropIndicatorHeight))
                        .background(accent),
                )
            }

            val rowShape = RoundedCornerShape(RiffRedesignPlayer.queueRowCorner)
            Box(
                Modifier
                    .fillMaxWidth()
                    .zIndex(10f)
                    .offset {
                        val topY = queueDraggedRowTopPx(
                            pointerYInViewport = activeDrag.pointerYInViewport,
                            grabOffsetY = activeDrag.grabOffsetY,
                            viewportHeightPx = viewportHeightPx,
                        )
                        IntOffset(0, topY.roundToInt())
                    }
                    .graphicsLayer {
                        scaleX = 1.015f
                        scaleY = 1.015f
                    }
                    .shadow(RiffRedesignPlayer.queueCoverShadow, rowShape)
                    .clip(rowShape)
                    .background(RiffColors.ink.copy(alpha = RiffRedesignPlayer.queueDragRowBgAlpha), rowShape)
                    .background(RiffColors.white.copy(alpha = RiffRedesignPlayer.queueRowHoverAlpha), rowShape)
                    .border(RiffDesktop.focusStroke, accent, rowShape),
            ) {
                RedesignQueueItemRow(
                    title = activeDrag.row.title,
                    artist = activeDrag.row.artist,
                    artworkUrl = activeDrag.row.artworkUrl,
                    coverSize = activeDrag.row.coverSize,
                    startTime = "",
                    inLabel = null,
                    forceHovered = false,
                    isDragged = true,
                    onPlay = {},
                    onRemove = {},
                )
            }
        }
    }
}

private const val REDESIGN_DRAG_EDGE_MAX_DT_SEC = 0.05f

@Composable
private fun RedesignQueueItemRow(
    title: String,
    artist: String,
    artworkUrl: String?,
    coverSize: Dp,
    startTime: String,
    inLabel: String?,
    forceHovered: Boolean,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    draggable: Boolean = true,
    isDragged: Boolean = false,
    onRowBounds: ((Rect) -> Unit)? = null,
    onHandleBounds: ((Rect) -> Unit)? = null,
    onRemoveBounds: ((Rect?) -> Unit)? = null,
    song: SongItem? = null,
    /** Moves the row by so many places; null where it has no place to move to. */
    onMove: ((Int) -> Unit)? = null,
) {
    var pointerHovered by remember { mutableStateOf(false) }
    val hovered = forceHovered || pointerHovered
    val rowShape = RoundedCornerShape(RiffRedesignPlayer.queueRowCorner)
    val coverShape = RoundedCornerShape(RiffRedesignPlayer.queueCoverCorner)
    val titleStyle = when {
        coverSize >= RiffRedesignPlayer.queueCoverSizes[1] -> RiffRedesignPlayer.queueTitleLarge
        coverSize >= RiffRedesignPlayer.queueCoverSizes[3] -> RiffRedesignPlayer.queueTitleMed
        else -> RiffRedesignPlayer.queueTitleSmall
    }
    val trackStub = remember(title, artworkUrl) {
        EmptyDesktopTrack.copy(id = "qrow:$title", title = title, artworkUrl = artworkUrl)
    }

    val keys = Modifier.onPreviewKeyEvent { event ->
        when {
            event.type != KeyEventType.KeyDown -> false
            event.key == Key.Delete -> { onRemove(); true }
            event.isAltPressed && event.key == Key.DirectionUp && onMove != null -> { onMove(-1); true }
            event.isAltPressed && event.key == Key.DirectionDown && onMove != null -> { onMove(1); true }
            else -> false
        }
    }
    val compact = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } < RiffRedesignPlayer.queueCompactWindow
    val row = @Composable {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onRowBounds != null) Modifier.onGloballyPositioned { onRowBounds(it.boundsInWindow()) } else Modifier)
            .clip(rowShape)
            .background(
                if (hovered && !isDragged) RiffColors.white.copy(alpha = RiffRedesignPlayer.queueRowHoverAlpha)
                else Color.Transparent,
                rowShape,
            )
            .onPointerEvent(PointerEventType.Enter) { pointerHovered = true }
            .onPointerEvent(PointerEventType.Exit) { pointerHovered = false }
            .then(
                if (!isDragged) Modifier.riffClickable(
                    focusShape = rowShape,
                    role = Role.Button,
                    label = "Play $title",
                    onClick = onPlay,
                ) else Modifier,
            )
            .padding(horizontal = RiffRedesignPlayer.queueRowPadX, vertical = RiffRedesignPlayer.queueRowPadY),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) RiffRedesignPlayer.queueCompactGap else RiffRedesignPlayer.queueRowGap),
    ) {
        Box(
            Modifier.width(if (compact) RiffRedesignPlayer.queueCompactSlot else RiffRedesignPlayer.queueSlotWidth),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(if (compact) minOf(coverSize, RiffRedesignPlayer.queueCompactSlot) else coverSize)
                    .shadow(RiffRedesignPlayer.queueCoverShadow, coverShape)
                    .clip(coverShape)
                    .background(RiffPageColour.slot),
            ) {
                Box(Modifier.fillMaxSize().trackArtwork(trackStub, requestPixels = 160))
            }
        }
        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
            RiffText(
                text = title,
                style = titleStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (artist.isNotBlank()) {
                RiffText(
                    text = artist,
                    style = RiffRedesignPlayer.queueSubStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignPlayer.queueSubAlpha),
                    tracked = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (startTime.isNotBlank() || !inLabel.isNullOrBlank()) {
            Column(
                Modifier.width(RiffRedesignPlayer.queueAtWidth),
                horizontalAlignment = Alignment.End,
            ) {
                if (startTime.isNotBlank()) {
                    RiffText(
                        text = startTime,
                        style = RiffRedesignPlayer.queueSubStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignPlayer.queueSubAlpha),
                        textAlign = TextAlign.End,
                        tracked = false,
                        maxLines = 1,
                    )
                }
                if (!inLabel.isNullOrBlank()) {
                    RiffText(
                        text = inLabel,
                        style = RiffRedesignPlayer.queueInStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignPlayer.queueInAlpha),
                        textAlign = TextAlign.End,
                        tracked = false,
                        maxLines = 1,
                    )
                }
            }
        }
        // The two buttons stand side by side: a gap between them only took room from the name.
        Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(RiffRedesignPlayer.queueIconSlot)
                .clip(CircleShape)
                .then(
                    if (hovered && !isDragged) Modifier
                        .then(if (onRemoveBounds != null) Modifier.onGloballyPositioned { onRemoveBounds(it.boundsInWindow()) } else Modifier)
                        .riffClickable(
                            focusShape = CircleShape,
                            role = Role.Button,
                            label = "Remove $title from queue",
                            onClick = onRemove,
                        ) else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (hovered && !isDragged) {
                if (onRemoveBounds != null) {
                    DisposableEffect(Unit) { onDispose { onRemoveBounds(null) } }
                }
                RiffIcon(
                    RiffIcons.Close,
                    tint = RiffColors.white.copy(alpha = RiffRedesignPlayer.cellsIconAlpha),
                    modifier = Modifier.size(RiffRedesignPlayer.queueIconSize),
                )
            }
        }
        if (draggable) {
            Box(
                Modifier
                    .size(RiffRedesignPlayer.queueIconSlot)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .then(if (onHandleBounds != null) Modifier.onGloballyPositioned { onHandleBounds(it.boundsInWindow()) } else Modifier)
                    .semantics { contentDescription = "Reorder $title" },
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(
                    RiffIcons.DragHandle,
                    tint = if (isDragged) LocalAccent.current
                    else RiffColors.white.copy(
                        alpha = if (hovered) RiffRedesignPlayer.cellsIconAlpha else RiffRedesignPlayer.queueHandleAlpha,
                    ),
                    modifier = Modifier.size(RiffRedesignPlayer.queueIconSize),
                )
            }
        } else {
            Spacer(Modifier.size(RiffRedesignPlayer.queueIconSlot))
        }
        }
    }
    }
    Box(modifier.then(keys)) {
        if (song == null || isDragged) row()
        else RiffSongContextMenu(song, extraActions = buildList {
            // The row's own place in the queue; the general Play starts the song anew and leaves the queue behind.
            add(MenuAction("play", "Play", RiffIcons.Play, "Enter") { onPlay() })
            if (onMove != null) {
                add(MenuAction("move-up", "Move up", RiffIcons.ArrowUp, "Alt+Up") { onMove(-1) })
                add(MenuAction("move-down", "Move down", RiffIcons.ArrowDown, "Alt+Down") { onMove(1) })
            }
            add(MenuAction("remove", "Remove from queue", RiffIcons.Close, "Delete") { onRemove() })
        }, content = row)
    }
}

/**
 * Locked Redesign v2 slim glass transport strip at the bottom of Lyrics & Queue panels (`10-player.html .strip`).
 */
@Composable
internal fun FullPlayerRedesignSlimStrip(
    state: FullPlayerState,
    position: State<Long>,
    panel: PlayerPanel,
    onPanel: (PlayerPanel) -> Unit,
    onSeek: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val gallery = LocalFullPlayerGalleryOverride.current
    val accent = LocalAccent.current
    val remoteName = state.remoteName
    val isPhoneLyrics = gallery?.phoneLyricsBanner == true || (remoteName != null && state.projectedLyrics)
    val padX = if (compact) RiffRedesignPlayer.panelCompactPadX else RiffRedesignPlayer.panelPadX
    val bottomPad = if (compact) RiffRedesignPlayer.stripCompactBottom else RiffRedesignPlayer.stripBottom
    val stripHeight = if (compact) RiffRedesignPlayer.stripCompactHeight else RiffRedesignPlayer.stripHeight
    val shape = RoundedCornerShape(RiffRedesignPlayer.stripCorner)

    val stripPos = gallery?.stripPositionMsOverride
    val effectivePosState = if (stripPos != null) remember(stripPos) { mutableStateOf(stripPos) } else position
    val ms by remember(effectivePosState) { derivedStateOf { effectivePosState.value / 1000L * 1000L } }
    val durationMs = (gallery?.stripDurationMsOverride ?: state.track.durationMs).coerceAtLeast(0L)
    val live = state.track.isLive && gallery?.stripDurationMsOverride == null
    val timeColor = RiffColors.white.copy(alpha = RiffRedesignPlayer.queueSubAlpha)

    Box(
        modifier
            .fillMaxWidth()
            .padding(start = padX, end = padX, bottom = bottomPad),
    ) {
        RiffGlassSurface(
            role = RiffGlassRole.Chrome,
            modifier = Modifier
                .fillMaxWidth()
                .height(stripHeight)
                .testTag("player_slim_strip"),
            shape = shape,
        ) {
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(start = RiffRedesignPlayer.stripStartPad, end = RiffRedesignPlayer.stripEndPad),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.stripGap),
            ) {
                Box(
                    Modifier
                        .size(RiffRedesignPlayer.stripSkipIcon)
                        .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Previous", hover = HoverKind.Icon, onClick = onPrevious)
                        .semantics { contentDescription = "Previous" },
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(RiffIcons.Previous, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignPlayer.stripSkipIcon))
                }
                Box(
                    Modifier
                        .size(RiffRedesignPlayer.stripPlayIcon)
                        .riffClickable(
                            focusShape = CircleShape,
                            role = Role.Button,
                            label = if (state.playing) "Pause" else "Play",
                            hover = HoverKind.None,
                            onClick = onTogglePlay,
                        )
                        .semantics { contentDescription = if (state.playing) "Pause" else "Play" },
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(
                        if (state.playing) RiffIcons.Pause else RiffIcons.Play,
                        tint = RiffColors.white,
                        modifier = Modifier.size(RiffRedesignPlayer.stripPlayIcon),
                    )
                }
                Box(
                    Modifier
                        .size(RiffRedesignPlayer.stripSkipIcon)
                        .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Next", hover = HoverKind.Icon, onClick = onNext)
                        .semantics { contentDescription = "Next" },
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(RiffIcons.Next, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignPlayer.stripSkipIcon))
                }

                // Elapsed + 5 dp seek bar + remaining.
                Row(
                    Modifier.weight(RiffRedesignShell.fullFraction),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.stripSeekGap),
                ) {
                    RiffText(
                        text = if (live) LIVE_TIME_LABEL else formatDuration(ms.coerceIn(0L, durationMs)),
                        style = RiffRedesignPlayer.stripTimeStyle,
                        color = timeColor,
                        tracked = false,
                        maxLines = 1,
                    )
                    Box(Modifier.weight(RiffRedesignShell.fullFraction)) {
                        PlayerTimeline(
                            position = effectivePosState,
                            durationMs = durationMs,
                            onSeek = onSeek,
                            probeName = "strip-time",
                            showTimes = false,
                            barIdle = RiffRedesignPlayer.stripTrackHeight,
                            barHeld = RiffImmersive.seekHeld,
                            hitHeight = RiffRedesignPlayer.stripHitHeight,
                            playedAlpha = RiffOpacity.opaque,
                            restAlpha = RiffRedesignPlayer.seekTrackAlpha,
                            zoom = 1f,
                        )
                    }
                    RiffText(
                        text = if (live) "" else "\u2212" + formatDuration((durationMs - ms).coerceAtLeast(0L)),
                        style = RiffRedesignPlayer.stripTimeStyle,
                        color = timeColor,
                        tracked = false,
                        maxLines = 1,
                    )
                }

                // T8.3 remote phone or local song indicator inside strip.
                if (isPhoneLyrics) {
                    val localTitle = gallery?.localSongTitleForPhoneLyrics
                    if (!localTitle.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.stripOnGap),
                        ) {
                            val hintColor = RiffColors.white.copy(alpha = RiffRedesignPlayer.stripLocalHintAlpha)
                            RiffIcon(RiffIcons.TwoToneLaptop, tint = hintColor, modifier = Modifier.size(RiffRedesignPlayer.stripOnIcon))
                            RiffText(
                                "Here: $localTitle",
                                style = RiffRedesignPlayer.stripTimeStyle.copy(fontWeight = FontWeight.SemiBold),
                                color = hintColor,
                                tracked = false,
                                maxLines = 1,
                            )
                        }
                    }
                } else if (remoteName != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.stripOnGap),
                    ) {
                        RiffIcon(RiffIcons.Phone, tint = accent, modifier = Modifier.size(RiffRedesignPlayer.stripOnIcon))
                        RiffText(
                            remoteName,
                            style = RiffRedesignPlayer.stripTimeStyle.copy(fontWeight = FontWeight.SemiBold),
                            color = accent,
                            tracked = false,
                            maxLines = 1,
                        )
                    }
                }

                // Lyrics & Queue toggles (clicking the active toggle returns to Controls).
                RedesignStripPanelToggle(
                    icon = RiffIcons.TwoToneLyrics,
                    label = if (panel == PlayerPanel.Lyrics) "Back to the controls" else "Lyrics",
                    active = panel == PlayerPanel.Lyrics,
                    onClick = { onPanel(if (panel == PlayerPanel.Lyrics) PlayerPanel.Controls else PlayerPanel.Lyrics) },
                )
                RedesignStripPanelToggle(
                    icon = RiffIcons.TwoToneQueue,
                    label = if (panel == PlayerPanel.Queue) "Back to the controls" else "Queue",
                    active = panel == PlayerPanel.Queue,
                    onClick = { onPanel(if (panel == PlayerPanel.Queue) PlayerPanel.Controls else PlayerPanel.Queue) },
                )
            }
        }
    }
}

@Composable
private fun RedesignStripPanelToggle(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(RiffRedesignPlayer.stripToggleSize)
            .clip(CircleShape)
            .background(
                if (active) RiffColors.white.copy(alpha = RiffRedesignPlayer.stripToggleOnBgAlpha) else Color.Transparent,
                CircleShape,
            )
            .riffClickable(focusShape = CircleShape, role = Role.Button, label = label, hover = HoverKind.Icon, onClick = onClick)
            .semantics {
                contentDescription = label
                selected = active
            },
        contentAlignment = Alignment.Center,
    ) {
        RiffIcon(
            icon,
            tint = RiffColors.white.copy(alpha = if (active) RiffOpacity.opaque else RiffRedesignPlayer.stripToggleOffAlpha),
            modifier = Modifier.size(RiffRedesignPlayer.stripToggleIcon),
        )
    }
}

/**
 * Locked Redesign v2 top-left remote control pill (`10-player.html .where`, `10-player-phone.png`,
 * `10-player-phone-queue.png`): sits beside the Close button at `(104, 34)` while this PC controls a phone.
 */
@Composable
internal fun FullPlayerRemoteControlPill(
    phoneName: String,
    onPlayHereInstead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val pillShape = RoundedCornerShape(RiffRedesignPlayer.whereCorner)
    val btnShape = RoundedCornerShape(RiffRedesignPlayer.whereBtnCorner)
    RiffGlassSurface(
        role = RiffGlassRole.Pill,
        modifier = modifier
            .height(RiffRedesignPlayer.whereHeight)
            .border(RiffRedesignPlayer.whereRimWidth, accent.copy(alpha = RiffRedesignPlayer.whereRimAlpha), pillShape)
            .testTag("player_remote_where_pill"),
        shape = pillShape,
    ) {
        Row(
            Modifier
                .height(RiffRedesignPlayer.whereHeight)
                .padding(start = RiffRedesignPlayer.whereStartPad, end = RiffRedesignPlayer.whereEndPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.whereGap),
        ) {
            RiffIcon(RiffIcons.Phone, tint = accent, modifier = Modifier.size(RiffRedesignPlayer.whereIcon))
            RiffText(
                text = "Controlling $phoneName",
                style = RiffRedesignPlayer.whereStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
            )
            Row(
                Modifier
                    .height(RiffRedesignPlayer.whereBtnHeight)
                    .clip(btnShape)
                    .background(accent.copy(alpha = RiffRedesignPlayer.whereBtnBgAlpha), btnShape)
                    .riffClickable(
                        focusShape = btnShape,
                        role = Role.Button,
                        label = "Play here instead",
                        onClick = onPlayHereInstead,
                    )
                    .semantics { contentDescription = "Play here instead" }
                    .padding(horizontal = RiffRedesignPlayer.whereBtnPadX),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.whereBtnGap),
            ) {
                RiffIcon(RiffIcons.TwoToneLaptop, tint = accent, modifier = Modifier.size(RiffRedesignPlayer.whereBtnIcon))
                RiffText(
                    text = "Play here instead",
                    style = RiffRedesignPlayer.whereStyle.copy(fontWeight = FontWeight.Bold),
                    color = accent,
                    tracked = false,
                    maxLines = 1,
                )
            }
        }
    }
}

private data class RedesignDeviceSheetSlice(
    val wifiSync: com.musicglass.desktop.sync.WifiSyncUiState,
    val remoteTargetPeerId: String?,
    val projectingLyricsToPeerId: String?,
    val currentTrack: SongItem,
    val outputDevices: OutputDeviceState,
    val outputDeviceId: String?,
    val routeEndpointId: String? = null,
)

/**
 * Locked Redesign v2 460 dp Device & Output Sheet (`10-player.html .sheet`, `10-player-devices.png`,
 * `19-wifi-sync-sheet.png`). Anchored centered above the Output cell (or PlayerBar output button).
 */
@Composable
internal fun FullPlayerRedesignDeviceSheetOverlay(
    open: Boolean,
    anchor: Rect,
    onDismiss: () -> Unit,
    dispatch: HostCommandSink,
) {
    val gallery = LocalFullPlayerGalleryOverride.current
    val effectiveOpen = open || gallery?.devicesSheetOpen == true
    if (!effectiveOpen) return
    EscapeLayer(onEscape = onDismiss)

    val accent = LocalAccent.current
    val density = LocalDensity.current
    val slice = collectHostSlice<RedesignDeviceSheetSlice?>(null) { s ->
        RedesignDeviceSheetSlice(s.wifiSync, s.remoteTargetPeerId, s.projectingLyricsToPeerId, s.currentTrack, s.outputDevices, s.outputDeviceId, s.outputRouteState?.endpointId)
    }

    val connectedPhones = slice?.wifiSync?.pairedPhones.orEmpty()
        .filter { it.id in slice?.wifiSync?.connectedPhoneIds.orEmpty() }
    val primaryPhone = connectedPhones.firstOrNull()
    val phoneName = gallery?.deviceSheetPhoneName ?: primaryPhone?.name
    val initialRemoteSelected = slice?.remoteTargetPeerId != null && primaryPhone?.id == slice.remoteTargetPeerId
    var selectedPhoneTab by remember(effectiveOpen, initialRemoteSelected) { mutableStateOf(initialRemoteSelected) }
    var sheetHeightPx by remember { mutableIntStateOf(0) }

    BoxWithConstraints(
        Modifier
            .comesAndGoes(sheet = true, grows = false)
            .fillMaxSize()
            .background(Color.Black.copy(alpha = RiffRedesignPlayer.sheetDimmerAlpha))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .testTag("player_device_sheet_dimmer"),
    ) {
        val sheetW = with(density) { RiffRedesignPlayer.sheetWidth.toPx() }
        val gapPx = with(density) { RiffRedesignPlayer.sheetGapFromAnchor.toPx() }
        val maxW = with(density) { maxWidth.toPx() }
        val maxH = with(density) { maxHeight.toPx() }
        val edgePx = with(density) { RiffRedesignPlayer.sheetPad.toPx() }

        val anchorValid = anchor.width > 0f
        val leftPx = if (anchorValid) {
            (anchor.left + anchor.width / 2f - sheetW / 2f).coerceIn(edgePx, (maxW - sheetW - edgePx).coerceAtLeast(edgePx))
        } else {
            ((maxW - sheetW) / 2f).coerceAtLeast(edgePx)
        }
        val topPx = if (anchorValid && sheetHeightPx > 0) {
            (anchor.top - sheetHeightPx - gapPx).coerceIn(edgePx, (maxH - sheetHeightPx - edgePx).coerceAtLeast(edgePx))
        } else {
            (maxH - sheetHeightPx - edgePx * 4f).coerceAtLeast(edgePx)
        }
        val sheetShape = RoundedCornerShape(RiffRedesignPlayer.sheetCorner)

        RedesignDeviceSheetCard(
            phoneName = phoneName,
            selectedPhoneTab = selectedPhoneTab,
            onSelectPhoneTab = { wantPhone ->
                selectedPhoneTab = wantPhone
                if (!wantPhone) {
                    dispatch(DesktopCommand.SetRemoteTarget(null))
                } else {
                    primaryPhone?.let { phone ->
                        if (slice?.wifiSync?.nowPlayingFor(phone.id)?.phoneTrack() != null) {
                            dispatch(DesktopCommand.SetRemoteTarget(phone.id))
                        }
                    }
                }
            },
            pcCanMove = slice?.currentTrack?.takeIf { it.id.isNotBlank() }?.toSyncSong() != null || gallery != null,
            phoneCanPull = primaryPhone?.let { slice?.wifiSync?.nowPlayingFor(it.id) != null } == true,
            onMoveToPhone = {
                onDismiss()
                primaryPhone?.let { dispatch(DesktopCommand.WifiSync(WifiSyncAction.HandOffToPhone(it.id))) }
            },
            onPullToPc = {
                onDismiss()
                primaryPhone?.let { dispatch(DesktopCommand.WifiSync(WifiSyncAction.SendRemote(it.id, RemoteCommand.RequestHandoff))) }
            },
            projectLyricsAsSwitch = false,
            projectLyricsOn = slice?.projectingLyricsToPeerId != null && slice.projectingLyricsToPeerId == primaryPhone?.id,
            onProjectLyrics = {
                onDismiss()
                primaryPhone?.let { phone ->
                    val on = slice?.projectingLyricsToPeerId == phone.id
                    dispatch(
                        DesktopCommand.WifiSync(
                            if (on) WifiSyncAction.StopProjectingLyricsToPhone(phone.id)
                            else WifiSyncAction.ProjectLyricsToPhone(phone.id),
                        ),
                    )
                }
            },
            fixtureOutputs = gallery?.deviceSheetOutputs,
            outputDevices = slice?.outputDevices,
            chosenOutputId = slice?.let { heardOutputId(it.outputDeviceId, it.routeEndpointId, it.outputDevices.endpoints) },
            onSelectOutput = { id ->
                onDismiss()
                dispatch(DesktopCommand.SetOutputDevice(id))
            },
            onDismiss = onDismiss,
            modifier = Modifier
                .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                .onGloballyPositioned { sheetHeightPx = it.size.height },
        )
    }
}

/**
 * Shared locked Redesign v2 460 dp Device & Output Sheet card (`10-player-devices.png` & `19-wifi-sync-sheet.png`).
 */
@Composable
internal fun RedesignDeviceSheetCard(
    phoneName: String?,
    selectedPhoneTab: Boolean,
    onSelectPhoneTab: (Boolean) -> Unit,
    pcCanMove: Boolean,
    phoneCanPull: Boolean,
    onMoveToPhone: () -> Unit,
    onPullToPc: () -> Unit,
    projectLyricsAsSwitch: Boolean,
    projectLyricsOn: Boolean,
    onProjectLyrics: () -> Unit,
    fixtureOutputs: List<GalleryDeviceOutput>?,
    outputDevices: OutputDeviceState?,
    chosenOutputId: String?,
    onSelectOutput: (String?) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetShape = RoundedCornerShape(RiffRedesignPlayer.sheetCorner)
    Column(
        modifier
            .width(RiffRedesignPlayer.sheetWidth)
            .shadow(RiffRedesignPlayer.sheetShadow, sheetShape)
            .riffGlass(RiffGlassRole.Popup, sheetShape, tint = RiffRedesignPlayer.sheetSurface)
            .border(RiffRedesignShell.hairline, RiffRedesignPlayer.menuRim, sheetShape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
            .padding(RiffRedesignPlayer.sheetPad)
            .testTag("player_device_sheet"),
    ) {
        if (phoneName != null) {
            RiffText(
                text = "Listen on",
                style = RiffRedesignPlayer.sheetLabStyle,
                color = RiffColors.muted,
                tracked = false,
                modifier = Modifier.padding(
                    start = RiffRedesignPlayer.sheetLabPadX,
                    end = RiffRedesignPlayer.sheetLabPadX,
                    top = RiffRedesignPlayer.sheetLabTop,
                    bottom = RiffRedesignPlayer.sheetLabBottom,
                ),
            )
            // Gemini concept, change 4 (owner, 10 December 2026): one tap on a device instead of a tab and a slide.
            // Tapping the device that is not playing moves the music there; tapping the phone while it plays (and this
            // PC has nothing to move) controls it from here.
            RedesignDeviceOutputRow(
                label = "This PC",
                detail = if (selectedPhoneTab && phoneCanPull) "Bring the music here" else "",
                icon = RiffIcons.TwoToneLaptop,
                selected = !selectedPhoneTab,
                tag = "device-bridge-pc",
            ) { if (selectedPhoneTab && phoneCanPull) onPullToPc() else onSelectPhoneTab(false) }
            RedesignDeviceOutputRow(
                label = phoneName,
                detail = when {
                    !selectedPhoneTab && pcCanMove -> "Move the music there"
                    selectedPhoneTab -> "Controlling"
                    else -> "Control"
                },
                icon = RiffIcons.Phone,
                selected = selectedPhoneTab,
                tag = "device-bridge-phone",
            ) { if (!selectedPhoneTab && pcCanMove) onMoveToPhone() else onSelectPhoneTab(true) }

            RedesignSheetDivider()
            if (projectLyricsAsSwitch) {
                RedesignDeviceSwitchRow(
                    label = "Project lyrics to $phoneName",
                    icon = RiffIcons.TwoToneLyrics,
                    checked = projectLyricsOn,
                    onClick = onProjectLyrics,
                )
            } else {
                RedesignDeviceOutputRow(
                    label = "Project lyrics",
                    detail = phoneName,
                    icon = RiffIcons.TwoToneLyrics,
                    selected = projectLyricsOn,
                    onClick = onProjectLyrics,
                )
            }
            RedesignSheetDivider()
        }

        RiffText(
            text = "Play on",
            style = RiffRedesignPlayer.sheetLabStyle,
            color = RiffColors.muted,
            tracked = false,
            modifier = Modifier.padding(
                start = RiffRedesignPlayer.sheetLabPadX,
                end = RiffRedesignPlayer.sheetLabPadX,
                bottom = RiffRedesignPlayer.sheetLabBottom,
            ),
        )

        if (fixtureOutputs != null) {
            fixtureOutputs.forEach { out ->
                val icon = when (out.iconKind) {
                    "headphones" -> RiffIcons.TwoToneHeadphones
                    "cast" -> RiffIcons.TwoToneCast
                    else -> RiffIcons.TwoToneSpeaker
                }
                RedesignDeviceOutputRow(
                    label = out.name,
                    detail = out.detail,
                    icon = icon,
                    selected = out.selected,
                    onClick = onDismiss,
                )
            }
        } else {
            val endpoints = outputDevices?.endpoints.orEmpty()
            RedesignDeviceOutputRow(
                label = "This PC (Windows default)",
                detail = "This PC",
                icon = RiffIcons.TwoToneLaptop,
                selected = chosenOutputId == null,
            ) { onSelectOutput(null) }
            endpoints.forEach { ep ->
                RedesignDeviceOutputRow(
                    label = ep.name,
                    detail = if (ep.isDefault) "Default" else "This PC",
                    icon = RiffIcons.Volume,
                    selected = ep.id == chosenOutputId,
                ) { onSelectOutput(ep.id) }
            }
        }
    }
}

@Composable
private fun RedesignDeviceSwitchRow(
    label: String,
    icon: ImageVector,
    checked: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(RiffRedesignPlayer.sheetRowCorner)
    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignPlayer.sheetRowHeight)
            .clip(shape)
            .riffClickable(focusShape = shape, role = Role.Switch, label = label, onClick = onClick)
            .semantics {
                contentDescription = label
                stateDescription = if (checked) "On" else "Off"
            }
            .padding(horizontal = RiffRedesignPlayer.sheetRowPadX),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.sheetRowGap),
    ) {
        RiffIcon(icon, tint = RiffColors.white.copy(alpha = RiffRedesignPlayer.menuIconAlpha), modifier = Modifier.size(RiffRedesignPlayer.sheetRowIcon))
        RiffText(
            text = label,
            style = RiffRedesignPlayer.menuRowStyle,
            color = RiffColors.white,
            tracked = false,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(RiffRedesignShell.fullFraction),
        )
        RiffLiquidSwitch(checked = checked, onCheckedChange = { if (it != checked) onClick() })
    }
}

@Composable
private fun RedesignDeviceOutputRow(
    label: String,
    detail: String,
    icon: ImageVector,
    selected: Boolean,
    tag: String? = null,
    onClick: () -> Unit,
) {
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(RiffRedesignPlayer.sheetRowCorner)
    val fg = if (selected) accent else RiffColors.white
    val iconColor = if (selected) accent else RiffColors.white.copy(alpha = RiffRedesignPlayer.menuIconAlpha)
    Row(
        Modifier
            .fillMaxWidth()
            .height(RiffRedesignPlayer.sheetRowHeight)
            .clip(shape)
            .background(if (selected) RiffColors.white.copy(alpha = RiffRedesignPlayer.sheetRowOnBgAlpha) else Color.Transparent, shape)
            .riffClickable(focusShape = shape, role = Role.Button, label = label, onClick = onClick)
            .semantics {
                contentDescription = label
                this.selected = selected
            }
            .let { m -> tag?.let { m.testTag(it) } ?: m }
            .padding(horizontal = RiffRedesignPlayer.sheetRowPadX),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.sheetRowGap),
    ) {
        RiffIcon(icon, tint = iconColor, modifier = Modifier.size(RiffRedesignPlayer.sheetRowIcon))
        RiffText(
            text = label,
            style = if (selected) RiffRedesignPlayer.menuRowStyle.copy(fontWeight = FontWeight.SemiBold) else RiffRedesignPlayer.menuRowStyle,
            color = fg,
            tracked = false,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(RiffRedesignShell.fullFraction),
        )
        if (detail.isNotBlank()) {
            RiffText(
                text = detail,
                style = RiffRedesignPlayer.sheetLabStyle.copy(fontWeight = FontWeight.Normal),
                color = RiffColors.muted,
                tracked = false,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RedesignSheetDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = RiffRedesignPlayer.sheetDividerPadX, vertical = RiffRedesignPlayer.sheetDividerPadY)
            .height(RiffRedesignShell.hairline)
            .background(RiffRedesignPlayer.menuDividerColor),
    )
}
