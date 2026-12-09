@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import com.musicglass.desktop.sync.toSyncSong
import com.musicglass.sync.RemoteCommand
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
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
import kotlinx.coroutines.isActive
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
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
 * Locked Redesign v2 Full Player Lyrics panel (`10-player-lyrics.png`, `10-player-phone-lyrics.png`).
 * Big 50 sp / 60 sp synced lines with soft glow, word-by-word sweep, distance opacity, 3-dot gaps,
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
    var sharePopup by remember(key) { mutableStateOf(false) }
    var shareAnchor by remember(key) { mutableIntStateOf(-1) }
    var shareSelection by remember(key) { mutableStateOf<IntRange?>(null) }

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
        val headerSubtitle = if (isPhoneLyrics && remoteName != null) "${track.artist} \u00b7 on $remoteName" else track.artist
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
                        icon = RiffIcons.Computer,
                        onClick = { onReturnToLocal?.invoke() },
                    )
                }
            } else {
                val sourceLabel = gallery?.lyricsSourceLabel ?: document?.source ?: "Automatic"
                val timingLabel = gallery?.lyricsTimingLabel ?: formatShortLyricsOffset(loaded?.offsetMs ?: 0L)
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
                RedesignChipSep()
                RedesignPanelChip(
                    label = if (sharing && shareSelection != null) "Send" else "Share",
                    icon = RiffIcons.Share,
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
                                edgeFade = false,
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
                                        if (isActive || focusIndex < 0) {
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
                                        val distance = if (focusIndex >= 0) index - focusIndex else 0
                                        val lineAlpha = when {
                                            sharing && !isChosen -> RiffRedesignPlayer.lyricsD2Alpha
                                            !timed -> RiffOpacity.opaque
                                            isActive -> RiffOpacity.opaque
                                            distance <= -2 -> RiffRedesignPlayer.lyricsPastAlpha
                                            abs(distance) == 1 -> RiffRedesignPlayer.lyricsD1Alpha
                                            distance == 2 -> RiffRedesignPlayer.lyricsD2Alpha
                                            else -> RiffRedesignPlayer.lyricsD3Alpha
                                        }
                                        val chosenShape = RoundedCornerShape(RiffLyrics.chosenCorner)
                                        Column(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = RiffRedesignPlayer.lyricsLineGap)
                                                .clip(chosenShape)
                                                .background(
                                                    if (isChosen) LocalAccent.current.copy(alpha = RiffLyricCard.chosenAlpha)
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
                                            if (isActive && timed) {
                                                RedesignActiveSweptLyric(
                                                    line = line,
                                                    style = nowStyle,
                                                    position = activeSweepClock,
                                                    glowRadiusPx = glowRadiusPx,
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

/**
 * Track 13 perf: zero-recomposition draw-phase lyric sweep for the active line in Full Player Lyrics.
 * Reads the high-frequency [position] lambda ONLY inside `drawWithContent`, so playing timed lyrics causes
 * zero recompositions and zero text re-layout per frame.
 */
@Composable
private fun RedesignActiveSweptLyric(
    line: LyricLine,
    style: TextStyle,
    position: () -> Long,
    glowRadiusPx: Float,
    modifier: Modifier = Modifier,
) {
    val dimColor = RiffColors.white.copy(alpha = RiffRedesignPlayer.lyricsNowDimAlpha)
    val litColor = RiffColors.white
    // The same soft glow as [RedesignSweptNowLyric] on the sung text.
    val glow = remember(glowRadiusPx) {
        Shadow(
            color = RiffColors.white.copy(alpha = RiffRedesignPlayer.lyricsGlowAlpha),
            offset = Offset.Zero,
            blurRadius = glowRadiusPx,
        )
    }
    var layout by remember(line.text, style) { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    val parts = line.parts
    val wordClips = remember(layout, parts) {
        val measured = layout ?: return@remember emptyList<Triple<LyricPart, androidx.compose.ui.graphics.Path, androidx.compose.ui.geometry.Rect>>()
        val end = measured.layoutInput.text.length
        parts.mapNotNull { part ->
            val from = part.from.coerceIn(0, end)
            val to = part.to.coerceIn(from, end)
            if (from == to) null else {
                val p = measured.getPathForRange(from, to)
                Triple(part, p, p.getBounds())
            }
        }
    }
    androidx.compose.foundation.text.BasicText(
        text = line.text,
        style = style.copy(color = dimColor, platformStyle = RiffClearType),
        maxLines = 6,
        onTextLayout = { layout = it },
        modifier = modifier.drawWithContent {
            drawContent()
            val measured = layout ?: return@drawWithContent
            val now = position()
            val soft = RiffLyrics.sweepEdge.toPx().coerceAtLeast(1f)
            if (wordClips.isNotEmpty()) {
                val sungPath = Path()
                var anySung = false
                for ((part, path, _) in wordClips) {
                    if (playerLyricSweep(part, now) >= 1f) {
                        sungPath.addPath(path)
                        anySung = true
                    }
                }
                if (anySung) {
                    clipPath(sungPath) {
                        drawText(measured, color = litColor, shadow = glow)
                    }
                }
                for ((part, path, bounds) in wordClips) {
                    val f = playerLyricSweep(part, now)
                    if (f <= 0f || f >= 1f) continue
                    val edge = bounds.left + bounds.width * f
                    val brush = Brush.horizontalGradient(
                        listOf(litColor, Color.Transparent),
                        startX = edge - soft / 2f,
                        endX = edge + soft / 2f,
                    )
                    clipPath(path) {
                        drawText(measured, brush = brush, shadow = glow)
                    }
                }
            } else {
                val lineFrac = if (line.endMs > line.startMs) {
                    ((now - line.startMs).toFloat() / (line.endMs - line.startMs)).coerceIn(0f, 1f)
                } else 1f
                val count = measured.lineCount.coerceAtLeast(1)
                val totalChars = line.text.length.coerceAtLeast(1)
                val targetChar = lineFrac * totalChars
                for (i in 0 until count) {
                    val lineStart = measured.getLineStart(i)
                    val lineEnd = measured.getLineEnd(i).coerceAtLeast(lineStart + 1)
                    val top = measured.getLineTop(i)
                    val bottom = measured.getLineBottom(i)
                    val left = measured.getLineLeft(i)
                    val right = measured.getLineRight(i)
                    if (targetChar >= lineEnd) {
                        clipRect(left, top, right, bottom) {
                            drawText(measured, color = litColor, shadow = glow)
                        }
                    } else if (targetChar > lineStart) {
                        val subFrac = ((targetChar - lineStart) / (lineEnd - lineStart).toFloat()).coerceIn(0f, 1f)
                        val edge = left + (right - left) * subFrac
                        val brush = Brush.horizontalGradient(
                            listOf(litColor, Color.Transparent),
                            startX = edge - soft / 2f,
                            endX = edge + soft / 2f,
                        )
                        clipRect(left, top, (edge + soft).coerceAtMost(right), bottom) {
                            drawText(measured, brush = brush, shadow = glow)
                        }
                    }
                }
            }
        },
    )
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
                )
            },
        ).value
    }

    val isRemote = remoteName != null
    val headTitle = if (isRemote) "Up next on $remoteName" else "Up next"
    val repeatOn = gallery?.queueRepeatOn ?: ((slice?.repeatMode ?: state.repeatMode) != RepeatMode.Off)
    val repeatIcon = if ((slice?.repeatMode ?: state.repeatMode) == RepeatMode.One) RiffIcons.RepeatOne else RiffIcons.Repeat

    val entries = slice?.queueEntries.orEmpty()
    val currentIndex = entries.indexOfFirst { it.queueId == slice?.currentEntryId }
    val earlierEntries = remember(entries, currentIndex) {
        if (currentIndex > 0) entries.subList(0, currentIndex) else emptyList()
    }
    val afterEntries = remember(entries, currentIndex) {
        if (currentIndex >= 0 && currentIndex + 1 < entries.size) entries.subList(currentIndex + 1, entries.size)
        else if (currentIndex < 0) entries
        else emptyList()
    }
    val userUpcoming = remember(afterEntries) { afterEntries.filterNot { it.automatic } }
    val autoplayEntries = remember(afterEntries) { afterEntries.filter { it.automatic } }

    val computedSubtitle = remember(gallery?.queueSubtitle, slice, userUpcoming, remoteName) {
        gallery?.queueSubtitle ?: run {
            val remoteQ = slice?.remoteQueue
            if (isRemote && remoteQ != null) {
                val count = remoteQ.entries.size
                val mins = (remoteQ.entries.sumOf { it.song.durationMs.coerceAtLeast(0L) } / 60_000L).coerceAtLeast(1L)
                "$count songs, $mins min \u00b7 changes go to the phone"
            } else {
                val src = slice?.queueSourceName?.takeIf { it.isNotBlank() }
                    ?: state.track.album.takeIf { it.isNotBlank() }
                val count = userUpcoming.size
                val totalMs = userUpcoming.sumOf { it.song.durationMs.coerceAtLeast(0L) }
                val mins = ((totalMs + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
                buildList {
                    if (src != null) add("From $src")
                    if (count > 0) add("$count ${if (count == 1) "song" else "songs"}, $mins min")
                }.joinToString(" \u00b7 ").ifBlank { "From your queue" }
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
        }

        Box(
            Modifier
                .fillMaxSize()
                .padding(start = bodyPadX, end = bodyPadX, top = bodyTop, bottom = bodyBottom)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        Brush.verticalGradient(
                            0f to Color.Black,
                            RiffRedesignPlayer.queueFadeBottom to Color.Black,
                            1f to Color.Transparent,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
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
                            onDragSteps = {},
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
                                onDragSteps = {},
                            )
                        }
                    }
                }
            } else if (isRemote && slice?.remoteTargetPeerId != null && slice.remoteQueue != null) {
                val peerId = slice.remoteTargetPeerId
                val rQueue = slice.remoteQueue
                val reqCounter = remember(peerId) { java.util.concurrent.atomic.AtomicLong(1L) }
                fun sendEdit(build: (String) -> com.musicglass.sync.QueueEdit) {
                    val reqId = "pc-${reqCounter.getAndIncrement()}"
                    dispatch(DesktopCommand.WifiSync(WifiSyncAction.EditPhoneQueue(peerId, build(reqId))))
                }
                val rCurrentIdx = rQueue.entries.indexOfFirst { it.entryId == rQueue.currentEntryId }
                val rUpcoming = if (rCurrentIdx >= 0 && rCurrentIdx + 1 < rQueue.entries.size) {
                    rQueue.entries.subList(rCurrentIdx + 1, rQueue.entries.size)
                } else rQueue.entries
                val queueTick by remember(position) { derivedStateOf { position.value / 30_000L } }
                val (nowMs, positionMs) = remember(queueTick) {
                    System.currentTimeMillis() to Snapshot.withoutReadObservation { position.value }
                }
                val endsAt = queuePlaybackEndsAt(state.playing, state.repeatMode == RepeatMode.One, state.track.durationMs, positionMs, nowMs, 1f)
                var cursorMs = endsAt
                RiffLazyColumn(Modifier.fillMaxSize(), edgeFade = false) {
                    itemsIndexed(rUpcoming, key = { _, e -> e.entryId }) { idx, entry ->
                        val startMs = cursorMs
                        cursorMs = cursorMs?.let { t -> entry.song.durationMs.takeIf { it > 0 }?.let { t + it } }
                        val coverSize = RiffRedesignPlayer.queueCoverSizes[idx.coerceAtMost(RiffRedesignPlayer.queueCoverSizes.lastIndex)]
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
                            onDragSteps = { delta ->
                                val realIdx = rQueue.entries.indexOfFirst { it.entryId == entry.entryId }
                                if (realIdx >= 0) {
                                    val target = (realIdx + delta).coerceIn(0, rQueue.entries.lastIndex)
                                    if (target != realIdx) {
                                        val afterId = if (target == 0) null else rQueue.entries[target - 1].entryId
                                        sendEdit { com.musicglass.sync.QueueEdit.Move(it, rQueue.revision, entry.entryId, afterId) }
                                    }
                                }
                            },
                        )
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
                                "Nothing else in the queue.",
                                style = RiffRedesignPlayer.panelSubStyle,
                                color = RiffColors.white.copy(alpha = RiffRedesignPlayer.byAlpha),
                                tracked = false,
                            )
                        }
                    } else {
                        RiffLazyColumn(Modifier.weight(RiffRedesignShell.fullFraction).fillMaxWidth(), edgeFade = false) {
                            if (showPlayed && earlierEntries.isNotEmpty()) {
                                item(key = "played_heading") {
                                    RiffText(
                                        "Played",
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
                                        onPlay = { dispatch(DesktopCommand.PlayQueueEntry(entry.queueId, rev)) },
                                        onRemove = { dispatch(DesktopCommand.RemoveQueueEntry(entry.queueId)) },
                                        onDragSteps = {},
                                    )
                                }
                            }
                            itemsIndexed(userUpcoming, key = { _, e -> e.queueId }) { idx, entry ->
                                val coverSize = RiffRedesignPlayer.queueCoverSizes[idx.coerceAtMost(RiffRedesignPlayer.queueCoverSizes.lastIndex)]
                                val startMs = startById[entry.queueId]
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
                                    onDragSteps = { delta ->
                                        val fullIdx = entries.indexOfFirst { it.queueId == entry.queueId }
                                        if (fullIdx >= 0) {
                                            val target = (fullIdx + delta).coerceIn((currentIndex + 1).coerceAtLeast(0), entries.lastIndex)
                                            if (target != fullIdx) {
                                                dispatch(DesktopCommand.MoveQueueEntryToPosition(entry.queueId, target, rev))
                                            }
                                        }
                                    },
                                )
                            }
                            if (autoplayEntries.isNotEmpty()) {
                                item(key = "autoplay_heading") {
                                    RedesignAutoplayHeader(
                                        subtitle = "Songs like this, after the album",
                                        onNewBatch = { dispatch(DesktopCommand.RefreshSuggestions) },
                                    )
                                }
                                val autoSize = RiffRedesignPlayer.queueCoverSizes.last()
                                itemsIndexed(autoplayEntries, key = { _, e -> "auto:${e.queueId}" }) { _, entry ->
                                    val startMs = startById[entry.queueId]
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
                                        onDragSteps = { delta ->
                                            val fullIdx = entries.indexOfFirst { it.queueId == entry.queueId }
                                            if (fullIdx >= 0) {
                                                val target = (fullIdx + delta).coerceIn((currentIndex + 1).coerceAtLeast(0), entries.lastIndex)
                                                if (target != fullIdx) {
                                                    dispatch(DesktopCommand.MoveQueueEntryToPosition(entry.queueId, target, rev))
                                                }
                                            }
                                        },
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
    onDragSteps: (Int) -> Unit,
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
    val density = LocalDensity.current
    val stepPx = with(density) { (coverSize + RiffRedesignPlayer.queueRowPadY * 2).toPx() }.coerceAtLeast(1f)
    var dragAccumY by remember { mutableFloatStateOf(0f) }

    Row(
        Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(
                if (hovered) RiffColors.white.copy(alpha = RiffRedesignPlayer.queueRowHoverAlpha)
                else Color.Transparent,
                rowShape,
            )
            .onPointerEvent(PointerEventType.Enter) { pointerHovered = true }
            .onPointerEvent(PointerEventType.Exit) { pointerHovered = false }
            .riffClickable(focusShape = rowShape, role = Role.Button, label = "Play $title", onClick = onPlay)
            .padding(horizontal = RiffRedesignPlayer.queueRowPadX, vertical = RiffRedesignPlayer.queueRowPadY),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.queueRowGap),
    ) {
        Box(
            Modifier.width(RiffRedesignPlayer.queueSlotWidth),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(coverSize)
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
        Box(
            Modifier
                .size(RiffRedesignPlayer.queueIconSlot)
                .clip(CircleShape)
                .then(
                    if (hovered) Modifier.riffClickable(
                        focusShape = CircleShape,
                        role = Role.Button,
                        label = "Remove $title from queue",
                        onClick = onRemove,
                    ) else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (hovered) {
                RiffIcon(
                    RiffIcons.Close,
                    tint = RiffColors.white.copy(alpha = RiffRedesignPlayer.cellsIconAlpha),
                    modifier = Modifier.size(RiffRedesignPlayer.queueIconSize),
                )
            }
        }
        Box(
            Modifier
                .size(RiffRedesignPlayer.queueIconSlot)
                .pointerInput(title, stepPx) {
                    detectDragGestures(
                        onDragStart = { dragAccumY = 0f },
                        onDragEnd = {
                            val steps = (dragAccumY / stepPx).roundToInt()
                            if (steps != 0) onDragSteps(steps)
                            dragAccumY = 0f
                        },
                        onDragCancel = { dragAccumY = 0f },
                    ) { change, dragAmount ->
                        change.consume()
                        dragAccumY += dragAmount.y
                    }
                }
                .semantics { contentDescription = "Reorder $title" },
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(
                RiffIcons.DragHandle,
                tint = RiffColors.white.copy(alpha = RiffRedesignPlayer.queueHandleAlpha),
                modifier = Modifier.size(RiffRedesignPlayer.queueIconSize),
            )
        }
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
                            RiffIcon(RiffIcons.Computer, tint = hintColor, modifier = Modifier.size(RiffRedesignPlayer.stripOnIcon))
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
                    icon = RiffIcons.SpeakerNotes,
                    label = if (panel == PlayerPanel.Lyrics) "Back to the controls" else "Lyrics",
                    active = panel == PlayerPanel.Lyrics,
                    onClick = { onPanel(if (panel == PlayerPanel.Lyrics) PlayerPanel.Controls else PlayerPanel.Lyrics) },
                )
                RedesignStripPanelToggle(
                    icon = RiffIcons.ListBulleted,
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
                RiffIcon(RiffIcons.Computer, tint = accent, modifier = Modifier.size(RiffRedesignPlayer.whereBtnIcon))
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
    val currentTrack: SongItem,
    val outputDevices: OutputDeviceState,
    val outputDeviceId: String?,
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

    val accent = LocalAccent.current
    val density = LocalDensity.current
    val slice = collectHostSlice<RedesignDeviceSheetSlice?>(null) { s ->
        RedesignDeviceSheetSlice(s.wifiSync, s.remoteTargetPeerId, s.currentTrack, s.outputDevices, s.outputDeviceId)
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
            projectLyricsOn = false,
            onProjectLyrics = {
                onDismiss()
                primaryPhone?.let { dispatch(DesktopCommand.WifiSync(WifiSyncAction.ProjectLyricsToPhone(it.id))) }
            },
            fixtureOutputs = gallery?.deviceSheetOutputs,
            outputDevices = slice?.outputDevices,
            chosenOutputId = slice?.outputDeviceId,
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
            .riffGlass(RiffGlassRole.Popup, sheetShape, tint = RiffRedesignPlayer.sheetSurface, readPage = true)
            .border(RiffRedesignShell.hairline, RiffRedesignPlayer.menuRim, sheetShape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
            .padding(RiffRedesignPlayer.sheetPad)
            .testTag("player_device_sheet"),
    ) {
        if (phoneName != null) {
            RiffText(
                text = "Control",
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
            val swpOuter = RoundedCornerShape(RiffRedesignPlayer.sheetSwpOuterCorner)
            val swpInner = RoundedCornerShape(RiffRedesignPlayer.sheetSwpInnerCorner)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(swpOuter)
                    .background(Color.Black.copy(alpha = RiffRedesignPlayer.sheetSwpBgAlpha), swpOuter)
                    .padding(RiffRedesignPlayer.sheetSwpPad)
                    .testTag("device-bridge-switcher"),
            ) {
                RedesignDeviceSwpTab(
                    label = "This PC",
                    icon = RiffIcons.Computer,
                    selected = !selectedPhoneTab,
                    shape = swpInner,
                    modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                ) { onSelectPhoneTab(false) }
                RedesignDeviceSwpTab(
                    label = phoneName,
                    icon = RiffIcons.Phone,
                    selected = selectedPhoneTab,
                    shape = swpInner,
                    modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                ) { onSelectPhoneTab(true) }
            }

            if (!selectedPhoneTab && pcCanMove) {
                RedesignHandoffSlider(
                    label = "Slide to move the music to $phoneName",
                    onTrigger = onMoveToPhone,
                )
            } else if (selectedPhoneTab && phoneCanPull) {
                RedesignHandoffSlider(
                    label = "Slide to pull the music to This PC",
                    onTrigger = onPullToPc,
                )
            }

            RedesignSheetDivider()
            if (projectLyricsAsSwitch) {
                RedesignDeviceSwitchRow(
                    label = "Project lyrics to $phoneName",
                    icon = RiffIcons.SpeakerNotes,
                    checked = projectLyricsOn,
                    onClick = onProjectLyrics,
                )
            } else {
                RedesignDeviceOutputRow(
                    label = "Project lyrics",
                    detail = phoneName,
                    icon = RiffIcons.SpeakerNotes,
                    selected = false,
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
                    "headphones" -> RiffIcons.Headphones
                    "cast" -> RiffIcons.Cast
                    else -> RiffIcons.Volume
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
                icon = RiffIcons.Computer,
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
            .semantics { contentDescription = label }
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
        RiffLiquidSwitch(checked = checked)
    }
}

@Composable
private fun RedesignDeviceSwpTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val fg = if (selected) Color.Black else RiffColors.white.copy(alpha = RiffRedesignPlayer.sheetSwpOffAlpha)
    Row(
        modifier
            .height(RiffRedesignPlayer.sheetSwpHeight)
            .clip(shape)
            .background(if (selected) RiffColors.white else Color.Transparent, shape)
            .riffClickable(focusShape = shape, role = Role.Tab, label = label, onClick = onClick)
            .semantics {
                contentDescription = label
                this.selected = selected
            },
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.sheetSwpGap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RiffIcon(icon, tint = fg, modifier = Modifier.size(RiffRedesignPlayer.sheetSwpIcon))
        RiffText(label, style = RiffRedesignPlayer.sheetSwpStyle, color = fg, tracked = false, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RedesignHandoffSlider(
    label: String,
    onTrigger: () -> Unit,
) {
    val accent = LocalAccent.current
    val density = LocalDensity.current
    val shape = RoundedCornerShape(RiffRedesignPlayer.sheetSlideCorner)
    var dragX by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(top = RiffRedesignPlayer.sheetSlideTop)
            .height(RiffRedesignPlayer.sheetSlideHeight)
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    0f to accent.copy(alpha = RiffRedesignPlayer.sheetSlideStartAlpha),
                    0.6f to accent.copy(alpha = RiffRedesignPlayer.sheetSlideMidAlpha),
                    1f to RiffColors.white.copy(alpha = RiffRedesignPlayer.sheetSlideEndAlpha),
                ),
                shape,
            )
            .border(RiffRedesignShell.hairline, accent.copy(alpha = RiffRedesignPlayer.sheetSlideRimAlpha), shape)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val trackPx = with(density) { (maxWidth - RiffRedesignPlayer.sheetKnobSize - RiffRedesignPlayer.sheetKnobInset * 2).toPx() }
            .coerceAtLeast(1f)
        val insetPx = with(density) { RiffRedesignPlayer.sheetKnobInset.toPx() }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.sheetSlideChevGap),
        ) {
            RiffText(
                text = label,
                style = RiffRedesignPlayer.sheetSlideStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignPlayer.sheetSlideTextAlpha),
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            RiffText(
                text = "\u203a\u203a\u203a",
                style = RiffRedesignPlayer.sheetSlideStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignPlayer.sheetSlideChevAlpha),
                tracked = false,
                maxLines = 1,
            )
        }

        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset((insetPx + dragX).roundToInt(), 0) }
                .size(RiffRedesignPlayer.sheetKnobSize)
                .shadow(RiffRedesignPlayer.sheetKnobShadow, CircleShape, ambientColor = accent, spotColor = accent)
                .clip(CircleShape)
                .background(accent, CircleShape)
                .pointerInput(trackPx) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (dragX >= trackPx * 0.6f) onTrigger()
                            dragX = 0f
                        },
                        onDragCancel = { dragX = 0f },
                    ) { change, dragAmount ->
                        change.consume()
                        dragX = (dragX + dragAmount).coerceIn(0f, trackPx)
                    }
                }
                .riffClickable(focusShape = CircleShape, role = Role.Button, label = label, onClick = onTrigger),
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(
                RiffIcons.PutInSearch,
                tint = RiffColors.white,
                modifier = Modifier.size(RiffRedesignPlayer.sheetKnobIcon),
            )
        }
    }
}

@Composable
private fun RedesignDeviceOutputRow(
    label: String,
    detail: String,
    icon: ImageVector,
    selected: Boolean,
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
