@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.focusable
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import com.musicglass.desktop.automix.SongSection
import com.musicglass.desktop.sync.WifiSyncAction
import com.musicglass.desktop.sync.toSyncSong
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Up next preview item for the bottom of the Full Player controls column (`10-player.html .peek`). */
internal data class FullPlayerUpNext(
    val title: String,
    val artist: String,
    val artworkUrl: String? = null,
    val startTimeLabel: String = "",
    val eyebrow: String = "UP NEXT",
)

/** Gallery fixture lyric line for `10-player-lyrics` and `10-player-phone-lyrics`. */
internal enum class GalleryLyricKind { Past, D1, Now, D2, D3, Dots }

internal data class GalleryLyricLine(
    val kind: GalleryLyricKind,
    val text: String = "",
    val sung: String = "",
    val word: String = "",
    val rest: String = "",
)

/** Gallery fixture queue row for `10-player-queue` and `10-player-phone-queue`. */
internal data class GalleryQueueRow(
    val title: String,
    val artist: String,
    val startTime: String,
    val inLabel: String? = null,
    val artworkUrl: String? = null,
    val hovered: Boolean = false,
)

/** Gallery fixture output row for `10-player-devices`. */
internal data class GalleryDeviceOutput(
    val name: String,
    val detail: String,
    val iconKind: String,
    val selected: Boolean = false,
)

/** Deterministic gallery override for all 9 `10-player-*` states. */
internal data class FullPlayerGalleryOverride(
    val formatLineOverride: String? = null,
    val sweptLyricSung: String? = null,
    val sweptLyricWord: String? = null,
    val sweptLyricRest: String? = null,
    val qualityLabelOverride: String? = null,
    val outputNameOverride: String? = null,
    val upNext: FullPlayerUpNext? = null,
    val menuOpen: Boolean = false,
    val toolsSubmenuOpen: Boolean = false,
    val hoveredMenuItem: String? = null,
    val playbackToolsValues: Map<String, String> = emptyMap(),
    val connectedPhoneName: String? = null,
    val sections: List<SongSection>? = null,
    val devicesSheetOpen: Boolean = false,
    val deviceSheetPhoneName: String? = null,
    val deviceSheetOutputs: List<GalleryDeviceOutput>? = null,
    val likedOverride: Boolean? = null,
    val lyricsLines: List<GalleryLyricLine>? = null,
    val lyricsSourceLabel: String? = null,
    val lyricsTimingLabel: String? = null,
    val phoneLyricsBanner: Boolean = false,
    val localSongTitleForPhoneLyrics: String? = null,
    val stripPositionMsOverride: Long? = null,
    val stripDurationMsOverride: Long? = null,
    val queueSubtitle: String? = null,
    val queueItems: List<GalleryQueueRow>? = null,
    val autoplayItems: List<GalleryQueueRow>? = null,
    val autoplaySubtitle: String? = null,
    val queueRepeatOn: Boolean? = null,
)

internal val LocalFullPlayerGalleryOverride = staticCompositionLocalOf<FullPlayerGalleryOverride?> { null }

/**
 * Redesign v2 Full Player controls column (`10-player.html .ctl`):
 * 600 dp wide column with format line, title/artist + like star & More circles, swept lyric line, seek bar +
 * "High quality" times, 5 transport controls, volume bar, 3 equal labelled cells (Lyrics / Output / Queue), and the
 * Up next peek card.
 */
@Composable
internal fun FullPlayerRedesignControlsColumn(
    state: FullPlayerState,
    position: State<Long>,
    dispatch: HostCommandSink,
    onSeek: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onVolume: (Float) -> Unit,
    onLike: () -> Unit,
    onLyrics: () -> Unit,
    onQueue: () -> Unit,
    onMore: (Rect) -> Unit,
    onMoreAnchor: (Rect) -> Unit = {},
    onOpenDevices: (Rect) -> Unit = {},
    onOutputAnchor: (Rect) -> Unit = {},
    onClose: () -> Unit,
    settled: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val gallery = LocalFullPlayerGalleryOverride.current
    val accent = LocalAccent.current
    val motion = LocalMotionPolicy.current
    val host = LocalDesktopHost.current

    val nextInfo = remember(gallery, state.entryId, state.track.id) { gallery?.upNext } ?: run {
        val nextTuple = collectHostSlice<Pair<SongItem?, Long>?>(null) { snap ->
            val idx = snap.queueEntries.indexOfFirst { it.queueId == snap.currentEntryId }
            val next = if (idx >= 0) snap.queueEntries.getOrNull(idx + 1)?.song else null
            next to snap.currentTrack.durationMs
        }
        val nextSong = nextTuple?.first
        if (nextSong != null) {
            // Minute-quantised, so the ten-a-second clock does not rebuild the controls column.
            val nextDurationMs = nextTuple.second
            val remMinute by remember(position, nextDurationMs) {
                derivedStateOf { (nextDurationMs - position.value).coerceAtLeast(0L) / 60_000L }
            }
            val atTime = remember(nextSong.id, remMinute) {
                val remMs = (nextDurationMs - Snapshot.withoutReadObservation { position.value }).coerceAtLeast(0L)
                val target = Instant.ofEpochMilli(System.currentTimeMillis() + remMs)
                    .atZone(ZoneId.systemDefault())
                DateTimeFormatter.ofPattern("h:mm a", Locale.US).format(target).lowercase(Locale.US)
            }
            FullPlayerUpNext(
                title = nextSong.title,
                artist = nextSong.artist,
                artworkUrl = nextSong.artworkUrl,
                startTimeLabel = atTime,
                eyebrow = if (state.remoteName != null) "UP NEXT ON ${state.remoteName.uppercase(Locale.US)}" else "UP NEXT",
            )
        } else null
    }

    val remoteName = state.remoteName
    val positionSecondMs by remember(position) { derivedStateOf { position.value / 1000L * 1000L } }
    val formatText = gallery?.formatLineOverride ?: when {
        remoteName != null -> "Playing on $remoteName \u00b7 ${formatDuration(positionSecondMs)} / ${formatDuration(state.track.durationMs)}"
        state.playerStats && state.formatLine != null -> state.formatLine
        state.playerStats -> if (state.track.sourcePath != null) "Local file" else "YouTube Music"
        else -> null
    }

    val spaceFactor = if (compact) 0.65f else 1f
    Column(
        modifier = modifier.testTag("player_controls_column"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. Format / remote playback header (.fmt).
        if (formatText != null) {
            if (remoteName != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = formatText },
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.qualGap, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RiffIcon(RiffIcons.Phone, tint = accent, modifier = Modifier.size(RiffRedesignPlayer.qualIcon))
                    RiffText(formatText, style = RiffRedesignPlayer.fmtPhoneStyle, color = accent, tracked = false, maxLines = 1)
                }
            } else {
                RiffText(
                    text = formatText,
                    style = RiffRedesignPlayer.fmtStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignPlayer.fmtAlpha),
                    tracked = false,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Audio format" },
                )
            }
        }

        // 2. Title & artist + Like Star circle + More circle (.info).
        Spacer(Modifier.height(RiffRedesignPlayer.infoTop * spaceFactor))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.infoGap),
        ) {
            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                val still = motion.reduced || !settled
                RiffText(
                    text = state.track.title,
                    style = RiffRedesignPlayer.titleStyle,
                    color = RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                    overflow = if (still) TextOverflow.Ellipsis else TextOverflow.Clip,
                    modifier = Modifier
                        .playerTitleMarquee(!still)
                        .semantics { contentDescription = "Player title" },
                )
                Spacer(Modifier.height(RiffRedesignPlayer.byTop))
                RiffText(
                    text = state.track.artist,
                    style = RiffRedesignPlayer.artistStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignPlayer.byAlpha),
                    tracked = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .riffClickable(role = Role.Button, label = "View artist", hover = HoverKind.None) {
                            onClose()
                            dispatch(DesktopCommand.OpenArtistDetail(state.track.artistId ?: "artist:${state.track.artist}"))
                        }
                        .semantics { contentDescription = "Player artist" },
                )
            }
            val isSaved = gallery?.likedOverride ?: state.saved
            PlayerCircleAction(
                icon = if (isSaved) RiffIcons.StarFilled else RiffIcons.Star,
                label = if (isSaved) "Remove like" else "Like",
                tint = if (isSaved) accent else RiffColors.white,
                onClick = onLike,
            )
            var moreAnchor by remember { mutableStateOf(Rect.Zero) }
            PlayerCircleAction(
                icon = RiffIcons.MoreHoriz,
                label = "More song options",
                tint = RiffColors.white,
                onClick = { onMore(moreAnchor) },
                modifier = Modifier
                    .onGloballyPositioned {
                        moreAnchor = it.boundsInRoot()
                        onMoreAnchor(moreAnchor)
                    }
                    .testTag("player_more_button"),
            )
        }

        // 3. Swept current lyric line (.lline).
        val peak = state.replay?.takeIf { it.positionMs in 0 until state.track.durationMs }
        if (state.playerLyricLine) {
            Spacer(Modifier.height(RiffRedesignPlayer.llineTop * spaceFactor))
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = RiffRedesignPlayer.llineHeight)
                    .riffClickable(role = Role.Button, label = "Lyrics", hover = HoverKind.None, onClick = onLyrics),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.llineGap),
            ) {
                if (gallery?.sweptLyricSung != null) {
                    val word = gallery.sweptLyricWord.orEmpty()
                    val splitAt = (word.length / 2).coerceAtLeast(1).coerceAtMost(word.length)
                    val annotated = remember(gallery.sweptLyricSung, word, gallery.sweptLyricRest) {
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = RiffColors.white)) {
                                append(gallery.sweptLyricSung)
                                append(word.take(splitAt))
                            }
                            withStyle(SpanStyle(color = RiffColors.white.copy(alpha = RiffRedesignPlayer.llineDimAlpha))) {
                                append(word.drop(splitAt))
                                append(gallery.sweptLyricRest.orEmpty())
                            }
                        }
                    }
                    RiffText(
                        text = annotated,
                        style = RiffRedesignPlayer.llineStyle,
                        color = RiffColors.white,
                        tracked = false,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(RiffRedesignShell.fullFraction)
                            .semantics { contentDescription = "Current lyric" },
                    )
                    RiffText(
                        text = "\u203a",
                        style = RiffRedesignPlayer.llineStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignPlayer.llineGoAlpha),
                        tracked = false,
                        maxLines = 1,
                    )
                } else {
                    val (row, lyricOffset) = currentPlayerLyricRow(state.track.id, position)
                    val swept = (row as? PlayerLyricRow.Line)?.takeIf { !it.past && it.parts.isNotEmpty() }
                    val entryId = collectHostSlice<String?>(null) { it.currentEntryId }
                    val sweepClock = rememberPlayerLyricClock(entryId, state.playing, swept != null, position, state.track.durationMs, lyricOffset)
                    Box(Modifier.weight(RiffRedesignShell.fullFraction), contentAlignment = Alignment.CenterStart) {
                        when {
                            swept != null -> SweptPlayerLyric(
                                swept.text,
                                swept.parts,
                                RiffRedesignPlayer.llineStyle,
                                sweepClock,
                                Modifier.semantics { contentDescription = "Current lyric" },
                            )
                            row is PlayerLyricRow.Line -> RiffText(
                                text = row.text,
                                style = RiffRedesignPlayer.llineStyle,
                                color = RiffColors.white.copy(
                                    alpha = if (row.past) RiffRedesignPlayer.llineDimAlpha else RiffColors.white.alpha,
                                ),
                                tracked = false,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.semantics { contentDescription = "Current lyric" },
                            )
                            row is PlayerLyricRow.Gap -> Canvas(
                                Modifier
                                    .width(RiffImmersive.lyricDot * (LYRIC_GAP_DOTS * 2 - 1))
                                    .height(RiffImmersive.lyricDot)
                                    .semantics { contentDescription = "Instrumental" },
                            ) {
                                val radius = size.height / 2f
                                repeat(LYRIC_GAP_DOTS) { dot ->
                                    drawCircle(
                                        Color.White.copy(
                                            alpha = RiffImmersive.lyricDotDim + RiffImmersive.lyricDotLit * lyricGapDotFill(row.progress, dot),
                                        ),
                                        radius,
                                        Offset(radius + dot * radius * 4, size.height / 2f),
                                    )
                                }
                            }
                            else -> Unit
                        }
                    }
                    // The pill arrives seconds into a song. On a row of its own it pushed the record, the title and their
                    // buttons up at that moment; here it takes the arrow's place in a row that is always there.
                    if (peak != null) ReplayPeakPill(peak.positionMs) { dispatch(DesktopCommand.JumpToReplayPeak(peak)) }
                    else if (row != null) {
                        RiffText(
                            text = "\u203a",
                            style = RiffRedesignPlayer.llineStyle,
                            color = RiffColors.white.copy(alpha = RiffRedesignPlayer.llineGoAlpha),
                            tracked = false,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // 4. Seek bar + elapsed / quality / remaining times (.seek).
        Spacer(Modifier.height(RiffRedesignPlayer.seekTop * spaceFactor))
        Column(Modifier.fillMaxWidth()) {
            PlayerTimeline(
                position = position,
                durationMs = state.track.durationMs,
                onSeek = onSeek,
                probeName = "player-time",
                showTimes = false,
                peakMs = state.replay?.positionMs,
                onReplayJump = state.replay?.let { peak -> { dispatch(DesktopCommand.JumpToReplayPeak(peak)) } },
                seekLyric = { ms ->
                    val s = host?.state?.value
                    seekLyricLine((s?.lyricsState as? LyricsLoadState.Loaded)?.takeIf { s.lyricsTrackId == state.track.id }, ms)
                },
                barIdle = RiffRedesignPlayer.seekTrackHeight,
                barHeld = RiffImmersive.seekHeld,
                hitHeight = RiffRedesignPlayer.seekHitHeight,
                playedAlpha = RiffOpacity.opaque,
                restAlpha = RiffRedesignPlayer.seekTrackAlpha,
                zoom = 1f,
                replayPill = !state.playerLyricLine,
            )
            Spacer(Modifier.height(RiffRedesignPlayer.timesTop))
            RedesignPlayerTimes(
                position = position,
                durationMs = state.track.durationMs,
                live = state.track.isLive,
                remoteName = remoteName,
                qualityOverride = gallery?.qualityLabelOverride,
            )
        }

        // 5. Transport buttons (.trans): Shuffle, Previous, Play/Pause, Next, Repeat.
        Spacer(Modifier.height(RiffRedesignPlayer.transTop * spaceFactor))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RedesignTransportToggle(
                icon = RiffIcons.Shuffle,
                label = if (state.shuffle) "Shuffle on" else "Shuffle",
                on = state.shuffle,
                onClick = onToggleShuffle,
            )
            Box(
                Modifier
                    .size(RiffRedesignPlayer.transSkipIcon)
                    .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Previous", hover = HoverKind.Icon, onClick = onPrevious)
                    .semantics { contentDescription = "Previous" },
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(RiffIcons.Previous, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignPlayer.transSkipIcon))
            }
            Box(
                Modifier
                    .size(RiffRedesignPlayer.transPlayIcon)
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
                    modifier = Modifier.size(RiffRedesignPlayer.transPlayIcon),
                )
            }
            Box(
                Modifier
                    .size(RiffRedesignPlayer.transSkipIcon)
                    .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Next", hover = HoverKind.Icon, onClick = onNext)
                    .semantics { contentDescription = "Next" },
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(RiffIcons.Next, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignPlayer.transSkipIcon))
            }
            RedesignTransportToggle(
                icon = if (state.repeatMode == RepeatMode.One) RiffIcons.RepeatOne else RiffIcons.Repeat,
                label = if (state.repeatMode == RepeatMode.Off) "Repeat" else "Repeat on",
                on = state.repeatMode != RepeatMode.Off,
                onClick = onToggleRepeat,
            )
        }

        // 6. Volume row (.volrow). Always show while targeting a phone so remote volume stays controllable even if
        // the phone has not yet reported a non-negative stream volume.
        if (state.volume >= 0f || remoteName != null) {
            Spacer(Modifier.height(RiffRedesignPlayer.volTop * spaceFactor))
            RedesignPlayerVolumeRow(
                value = if (state.volume >= 0f) state.volume else 0.5f,
                remote = remoteName != null,
                onChange = onVolume,
            )
        }

        // 7. Three equal labelled cells (.cells): Lyrics, Output (This PC · Speakers / phone), Queue.
        Spacer(Modifier.height(RiffRedesignPlayer.cellsTop * spaceFactor))
        val outputLabel = gallery?.outputNameOverride ?: state.outputName
        val remotePair = if (remoteName != null) {
            collectHostSlice<Pair<String?, com.musicglass.sync.QueueSnapshot?>>(null to null) { s ->
                val peerId = s.remoteTargetPeerId
                peerId to peerId?.let { s.wifiSync.queueForPhone(it) }
            }
        } else null to null
        val remotePeerId = remotePair.first
        val remoteQueue = remotePair.second
        LaunchedEffect(remotePeerId) {
            if (remotePeerId != null) {
                dispatch(DesktopCommand.WifiSync(WifiSyncAction.WatchPhoneQueue(remotePeerId, true)))
            }
        }
        val queueEnabled = remoteName == null || remoteQueue != null || gallery != null
        val queueLabel = if (queueEnabled) "Queue" else "Queue control is off"
        var outputAnchor by remember { mutableStateOf(Rect.Zero) }
        val cellShape = RoundedCornerShape(RiffRedesignPlayer.cellsCorner)
        Row(
            Modifier.fillMaxWidth().height(RiffRedesignPlayer.cellsHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                Modifier
                    .weight(RiffRedesignShell.fullFraction)
                    .fillMaxHeight()
                    .clip(cellShape)
                    .riffClickable(focusShape = cellShape, role = Role.Button, label = "Lyrics", hover = HoverKind.Icon, onClick = onLyrics)
                    .semantics { contentDescription = "Lyrics" },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.cellsGap, Alignment.CenterVertically),
            ) {
                RiffIcon(
                    RiffIcons.TwoToneLyrics,
                    tint = RiffColors.white.copy(alpha = RiffRedesignPlayer.cellsIconAlpha),
                    modifier = Modifier.size(RiffRedesignPlayer.cellsIcon),
                )
                RiffText(
                    "Lyrics",
                    style = RiffRedesignPlayer.cellLabelStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignPlayer.cellsLabelAlpha),
                    tracked = false,
                    maxLines = 1,
                )
            }

            val outputOn = gallery?.devicesSheetOpen == true
            val outputTint = when {
                remoteName != null -> accent
                outputOn -> RiffColors.white
                else -> RiffColors.white.copy(alpha = RiffRedesignPlayer.cellsIconAlpha)
            }
            val outputTextColor = when {
                remoteName != null -> accent
                else -> RiffColors.white.copy(alpha = RiffRedesignPlayer.cellsLabelAlpha)
            }
            Column(
                Modifier
                    .weight(RiffRedesignShell.fullFraction)
                    .fillMaxHeight()
                    .onGloballyPositioned {
                        val b = it.boundsInWindow()
                        outputAnchor = b
                        onOutputAnchor(b)
                    }
                    .clip(cellShape)
                    .background(if (outputOn) RiffColors.white.copy(alpha = RiffRedesignPlayer.cellsOnBgAlpha) else Color.Transparent, cellShape)
                    .riffClickable(focusShape = cellShape, role = Role.Button, label = outputLabel, hover = HoverKind.Icon) {
                        dispatch(DesktopCommand.RefreshOutputDevices)
                        onOpenDevices(outputAnchor)
                    }
                    .semantics { contentDescription = outputLabel }
                    .testTag("player_output_cell"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.cellsGap, Alignment.CenterVertically),
            ) {
                // Owner, 11 December 2026: the phone's two-tone icons, the output's showing what plays the sound.
                val outputKind = collectHostSlice(OutputDeviceKind.Laptop) { snap -> activeOutputKind(snap) }
                RiffIcon(
                    if (remoteName != null) RiffIcons.TwoTonePhone else outputKind.outputIcon(),
                    tint = outputTint,
                    modifier = Modifier.size(RiffRedesignPlayer.cellsIcon),
                )
                RiffText(
                    text = outputLabel,
                    style = if (remoteName != null) RiffRedesignPlayer.cellLabelStyle.copy(fontWeight = FontWeight.SemiBold) else RiffRedesignPlayer.cellLabelStyle,
                    color = outputTextColor,
                    tracked = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(
                Modifier
                    .weight(RiffRedesignShell.fullFraction)
                    .fillMaxHeight()
                    .clip(cellShape)
                    .riffClickable(
                        focusShape = cellShape,
                        role = Role.Button,
                        label = queueLabel,
                        hover = HoverKind.Icon,
                        enabled = queueEnabled,
                        onClick = onQueue,
                    )
                    .semantics { contentDescription = queueLabel },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.cellsGap, Alignment.CenterVertically),
            ) {
                RiffIcon(
                    RiffIcons.TwoToneQueue,
                    tint = if (queueEnabled) RiffColors.white.copy(alpha = RiffRedesignPlayer.cellsIconAlpha) else RiffColors.muted,
                    modifier = Modifier.size(RiffRedesignPlayer.cellsIcon),
                )
                RiffText(
                    "Queue",
                    style = RiffRedesignPlayer.cellLabelStyle,
                    color = if (queueEnabled) RiffColors.white.copy(alpha = RiffRedesignPlayer.cellsLabelAlpha) else RiffColors.muted,
                    tracked = false,
                    maxLines = 1,
                )
            }
        }

        // 8. Up next peek card (.peek).
        if (nextInfo != null) {
            Spacer(Modifier.height(RiffRedesignPlayer.peekTop * spaceFactor))
            val peekShape = RoundedCornerShape(RiffRedesignPlayer.peekCorner)
            val coverShape = RoundedCornerShape(RiffRedesignPlayer.peekCoverCorner)
            val nextTrack = remember(nextInfo.title, nextInfo.artworkUrl) {
                EmptyDesktopTrack.copy(id = "upnext:${nextInfo.title}", title = nextInfo.title, artworkUrl = nextInfo.artworkUrl)
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(RiffRedesignPlayer.peekHeight)
                    .riffGlass(RiffGlassRole.Card, peekShape, tint = Color.Black.copy(alpha = RiffRedesignPlayer.circBgAlpha))
                    .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignPlayer.circRimAlpha), peekShape)
                    .riffClickable(focusShape = peekShape, role = Role.Button, label = "Up next: ${nextInfo.title}", onClick = onQueue)
                    .padding(start = RiffRedesignPlayer.peekStartPad, end = RiffRedesignPlayer.peekEndPad)
                    .testTag("player_up_next_peek"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.peekGap),
            ) {
                Box(
                    Modifier
                        .size(RiffRedesignPlayer.peekCoverSize)
                        .clip(coverShape)
                        .background(RiffPageColour.slot),
                ) {
                    Box(Modifier.fillMaxSize().trackArtwork(nextTrack, requestPixels = 128))
                }
                Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                    RiffText(
                        text = nextInfo.eyebrow,
                        style = RiffRedesignPlayer.peekEyebrowStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignPlayer.peekEyebrowAlpha),
                        tracked = false,
                        maxLines = 1,
                    )
                    val line = remember(nextInfo.title, nextInfo.artist) {
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = RiffColors.white, fontWeight = FontWeight.SemiBold)) {
                                append(nextInfo.title)
                            }
                            if (nextInfo.artist.isNotBlank()) {
                                withStyle(SpanStyle(color = RiffColors.white.copy(alpha = RiffRedesignPlayer.peekArtistAlpha), fontWeight = FontWeight.Normal)) {
                                    append(" \u00b7 ")
                                    append(nextInfo.artist)
                                }
                            }
                        }
                    }
                    RiffText(
                        text = line,
                        style = RiffRedesignPlayer.peekBodyStyle,
                        color = RiffColors.white,
                        tracked = false,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (nextInfo.startTimeLabel.isNotBlank()) {
                    RiffText(
                        text = nextInfo.startTimeLabel,
                        style = RiffRedesignPlayer.peekAtStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignPlayer.peekAtAlpha),
                        tracked = false,
                        maxLines = 1,
                    )
                }
                RiffIcon(
                    RiffIcons.ChevronRight,
                    tint = RiffColors.white.copy(alpha = RiffRedesignPlayer.peekEyebrowAlpha),
                    modifier = Modifier.size(RiffRedesignPlayer.peekChevron),
                )
            }
        }
    }
}

@Composable
private fun PlayerCircleAction(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(RiffRedesignPlayer.circSize)
            .riffGlass(RiffGlassRole.Control, CircleShape, tint = Color.Black.copy(alpha = RiffRedesignPlayer.circBgAlpha))
            .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignPlayer.circRimAlpha), CircleShape)
            .riffClickable(focusShape = CircleShape, role = Role.Button, label = label, hover = HoverKind.Icon, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        RiffIcon(icon, tint = tint, modifier = Modifier.size(RiffRedesignPlayer.circIcon))
    }
}

@Composable
private fun RedesignPlayerTimes(
    position: State<Long>,
    durationMs: Long,
    live: Boolean,
    remoteName: String?,
    qualityOverride: String?,
) {
    recompositionProbe("player-times")
    val ms by remember(position) { derivedStateOf { position.value / 1000L * 1000L } }
    val tone = RiffColors.white.copy(alpha = RiffRedesignPlayer.timesAlpha)
    val qualTone = RiffColors.white.copy(alpha = RiffRedesignPlayer.qualAlpha)
    val qualText = qualityOverride ?: if (remoteName != null) "$remoteName's stream" else "High quality"
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RiffText(
            text = if (live) LIVE_TIME_LABEL else formatDuration(ms.coerceIn(0L, durationMs.coerceAtLeast(0L))),
            style = RiffRedesignPlayer.timeStyle,
            color = tone,
            tracked = false,
            maxLines = 1,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.qualGap),
        ) {
            RiffIcon(
                if (remoteName != null) RiffIcons.Phone else RiffIcons.Headphones,
                tint = qualTone,
                modifier = Modifier.size(RiffRedesignPlayer.qualIcon),
            )
            RiffText(qualText, style = RiffRedesignPlayer.timeStyle, color = qualTone, tracked = false, maxLines = 1)
        }
        RiffText(
            text = if (live) "" else "\u2212" + formatDuration((durationMs - ms).coerceAtLeast(0L)),
            style = RiffRedesignPlayer.timeStyle,
            color = tone,
            tracked = false,
            maxLines = 1,
        )
    }
}

@Composable
private fun RedesignTransportToggle(
    icon: ImageVector,
    label: String,
    on: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(RiffRedesignPlayer.transToggleSize)
            .riffClickable(focusShape = CircleShape, role = Role.Button, label = label, hover = HoverKind.Icon, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        RiffIcon(
            icon,
            tint = RiffColors.white.copy(alpha = if (on) RiffOpacity.opaque else RiffRedesignPlayer.transToggleOffAlpha),
            modifier = Modifier.size(RiffRedesignPlayer.transToggleIcon),
        )
        if (on) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = RiffRedesignPlayer.transDotBottom)
                    .size(RiffRedesignPlayer.transDotSize)
                    .clip(CircleShape)
                    .background(RiffColors.white, CircleShape),
            )
        }
    }
}

/** The player's liquid glass volume slider; the episode player and the radio room use it too, as the phone's. */
@Composable
internal fun RedesignPlayerVolumeRow(
    value: Float,
    remote: Boolean,
    onChange: (Float) -> Unit,
) {
    val tone = RiffColors.white.copy(alpha = RiffRedesignPlayer.volIconAlpha)
    var holding by remember { mutableStateOf(false) }
    val follow = rememberSliderFollow(value, holding)
    val shown = (follow.value ?: value).coerceIn(0f, 1f)
    val latestOnChange by rememberUpdatedState(onChange)
    fun set(next: Float) {
        val v = next.coerceIn(0f, 1f)
        follow.value = v
        latestOnChange(v)
    }

    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.volGap),
    ) {
        RiffIcon(RiffIcons.VolumeDown, tint = tone, modifier = Modifier.size(RiffRedesignPlayer.volIcon))
        Box(
            Modifier
                .weight(RiffRedesignShell.fullFraction)
                .height(RiffRedesignPlayer.volHitHeight)
                .onPointerEvent(PointerEventType.Scroll) { event ->
                    val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                    if (delta != 0f) {
                        set(shown - (if (delta < 0f) -1f else 1f) * RiffPlayerBar.WHEEL_STEP)
                        event.changes.forEach { it.consume() }
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        fun at(x: Float) = x / size.width.coerceAtLeast(1)
                        holding = true
                        set(at(down.position.x))
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                change.consume()
                                set(at(change.position.x))
                            }
                        } finally {
                            holding = false
                        }
                    }
                }
                .semantics {
                    contentDescription = "Volume"
                    stateDescription = "${(shown * 100).roundToInt()} percent"
                    progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
                    setProgress { set(it); true }
                }
                .riffFocusRing(RiffRadius.pill)
                .onPreviewKeyEvent { event ->
                    val by = when (event.key) {
                        Key.DirectionRight, Key.DirectionUp -> RiffPlayerBar.WHEEL_STEP
                        Key.DirectionLeft, Key.DirectionDown -> -RiffPlayerBar.WHEEL_STEP
                        else -> return@onPreviewKeyEvent false
                    }
                    if (event.type == KeyEventType.KeyDown) set(shown + by)
                    true
                }
                .focusable(),
            contentAlignment = Alignment.CenterStart,
        ) {
            LiquidSliderFace(
                fraction = shown,
                held = holding,
                modifier = Modifier.fillMaxSize(),
            )
        }
        RiffIcon(RiffIcons.Volume, tint = tone, modifier = Modifier.size(RiffRedesignPlayer.volIcon))
        if (remote) {
            RiffText("Phone volume", style = RiffRedesignPlayer.peekAtStyle, color = tone, tracked = false, maxLines = 1)
        }
    }
}

@Composable
private fun currentPlayerLyricRow(trackId: String, position: State<Long>): Pair<PlayerLyricRow?, Long> {
    val host = LocalDesktopHost.current ?: return null to 0L
    val loaded by host.collectSlice(trackId) { state ->
        (state.lyricsState as? LyricsLoadState.Loaded)?.takeIf { state.lyricsTrackId == trackId }
    }
    val prepared = remember(loaded?.document) { PlayerLyrics.of(loaded?.document) } ?: return null to 0L
    val row by remember(prepared, loaded?.offsetMs) { derivedStateOf { prepared.rowAt(position.value + (loaded?.offsetMs ?: 0L)) } }
    return row to (loaded?.offsetMs ?: 0L)
}

/**
 * Locked Redesign v2 Full Player More menu & Playback tools submenu (`10-player-menu.png`, `10-player-handoff.png`).
 * Opens to the left of the More button; Playback tools opens its own 262 dp pop-out further left.
 */
@Composable
internal fun FullPlayerRedesignMoreOverlay(
    song: SongItem,
    menuOpen: Boolean,
    menuAnchor: Rect,
    onDismissMenu: () -> Unit,
    dispatch: HostCommandSink,
    remoteName: String?,
    sleepText: String?,
    showStatsForNerds: Boolean,
    onNavigateAway: () -> Unit,
    externalAddingTo: Boolean,
    onDismissExternalAddingTo: () -> Unit,
) {
    val gallery = LocalFullPlayerGalleryOverride.current
    val effectiveMenuOpen = menuOpen || gallery?.menuOpen == true
    var toolsOpen by remember(effectiveMenuOpen, gallery?.toolsSubmenuOpen) {
        mutableStateOf(gallery?.toolsSubmenuOpen == true)
    }
    var sheet by remember { mutableStateOf<String?>(null) }
    var menuAddingTo by remember { mutableStateOf(false) }
    val copyLink = rememberSongLinkCopy(dispatch)
    val host = LocalDesktopHost.current
    val density = LocalDensity.current
    val accent = LocalAccent.current

    val effectiveSleepText = sleepText ?: collectHostSlice<String?>(null) { sleepRemainingLabel(it.sleep) }
    val effectiveShowStats = collectHostSlice(showStatsForNerds) { it.showStatsForNerds }
    val speedValue = gallery?.playbackToolsValues?.get("Playback speed") ?: collectHostSlice(speedLabel(1f)) { speedLabel(it.musicPlaybackRate) }
    val singValue = gallery?.playbackToolsValues?.get("Sing") ?: collectHostSlice("Off") { if (it.singEnabled) "Voice down" else "Off" }
    val eqValue = gallery?.playbackToolsValues?.get("Equalizer") ?: collectHostSlice("Off") { if (it.equalizerConfig.enabled) it.eqPreset else "Off" }
    val sleepValue = gallery?.playbackToolsValues?.get("Sleep timer") ?: effectiveSleepText ?: "Off"

    // Escape: the tools beside the menu first, then the menu; the player under them stays.
    EscapeLayer(effectiveMenuOpen, onDismissMenu)
    EscapeLayer(effectiveMenuOpen && toolsOpen) { toolsOpen = false }
    if (effectiveMenuOpen) {
        val hostSnapshot = host?.snapshot
        val videoId = publicSongId(song)
        val downloadKey = com.musicglass.data.Scopes.GUEST to song.id
        val isDownloaded = hostSnapshot?.downloads?.any {
            it.job.state == com.musicglass.data.DownloadState.Complete &&
                it.job.scope == downloadKey.first && it.job.trackId == downloadKey.second
        } == true && hostSnapshot.pendingDownloadRemoval != downloadKey
        val connectedPhones = if (remoteName == null && song.toSyncSong() != null) {
            hostSnapshot?.wifiSync?.pairedPhones.orEmpty().filter { it.id in hostSnapshot?.wifiSync?.connectedPhoneIds.orEmpty() }
        } else emptyList()
        val pinCard = videoId?.let { id ->
            ProviderHomeCard(
                song.title,
                song.artist,
                song.artworkUrl,
                videoId = id,
                kind = CatalogKind.Song,
                artistId = song.artistId,
                albumId = song.albumId,
                album = song.album,
                durationMs = song.durationMs.takeIf { it > 0 },
            )
        }
        val isPinned = pinCard != null && hostSnapshot?.speedDialPins.orEmpty().any { it.key() == pinCard.key() }
        val neverPlays = neverPlayActions(
            song,
            hostSnapshot?.neverPlayEntries.orEmpty(),
            hostSnapshot?.accountToken ?: host?.accounts?.token?.value,
            dispatch,
        )

        var menuHeightPx by remember { mutableIntStateOf(0) }
        var toolsTopPx by remember { mutableFloatStateOf(0f) }

        BoxWithConstraints(
            Modifier
                .comesAndGoes(grows = false)
                .fillMaxSize()
                .background(Color.Black.copy(alpha = RiffRedesignPlayer.menuDimmerAlpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissMenu,
                )
                .testTag("player_more_dimmer"),
        ) {
            val menuWidthPx = with(density) { RiffRedesignPlayer.menuWidth.toPx() }
            val subWidthPx = with(density) { RiffRedesignPlayer.subMenuWidth.toPx() }
            val gapPx = with(density) { RiffRedesignPlayer.menuGapFromAnchor.toPx() }
            val subGapPx = with(density) { RiffRedesignPlayer.subMenuGap.toPx() }
            val minTopPx = with(density) { RiffRedesignPlayer.menuMinTop.toPx() }
            val maxW = with(density) { maxWidth.toPx() }
            val maxH = with(density) { maxHeight.toPx() }

            val anchorValid = menuAnchor.width > 0f
            val mainLeftPx = if (anchorValid) {
                (menuAnchor.left - menuWidthPx - gapPx).coerceIn(16f, (maxW - menuWidthPx - 16f).coerceAtLeast(16f))
            } else {
                (maxW - menuWidthPx - with(density) { RiffRedesignShell.edge.toPx() }).coerceAtLeast(16f)
            }
            val mainTopPx = if (anchorValid && menuHeightPx > 0) {
                (menuAnchor.bottom - menuHeightPx).coerceIn(minTopPx, (maxH - menuHeightPx - 16f).coerceAtLeast(minTopPx))
            } else {
                minTopPx
            }
            val menuShape = RoundedCornerShape(RiffRedesignPlayer.menuCorner)
            val hoveredItem = gallery?.hoveredMenuItem

            // Main 300 dp More menu (.menu).
            Column(
                Modifier
                    .offset { IntOffset(mainLeftPx.roundToInt(), mainTopPx.roundToInt()) }
                    .arrives(TransformOrigin(1f, 1f))
                    .width(RiffRedesignPlayer.menuWidth)
                    // It ends inside the window and scrolls; in a small window its last rows were past the edge.
                    .heightIn(max = with(density) { (maxH - minTopPx - 16f).coerceAtLeast(0f).toDp() })
                    .onGloballyPositioned { menuHeightPx = it.size.height }
                    .shadow(RiffRedesignPlayer.menuShadow, menuShape)
                    .riffGlass(RiffGlassRole.Popup, menuShape, tint = RiffRedesignPlayer.menuSurface)
                    .border(RiffRedesignShell.hairline, RiffRedesignPlayer.menuRim, menuShape)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                    .testTag("player_more_menu")
                    .riffVerticalScroll(rememberScrollState())
                    .padding(vertical = RiffRedesignPlayer.menuPadY),
            ) {
                // Group 1: About this song, Add to playlist, Watch video, Share song
                PlayerMenuRow("About this song", RiffIcons.Info, hovered = hoveredItem == "About this song") {
                    onDismissMenu(); sheet = "about"
                }
                PlayerMenuRow("Add to playlist", RiffIcons.Add, hovered = hoveredItem == "Add to playlist") {
                    onDismissMenu(); menuAddingTo = true
                }
                if (gallery == null && remoteName == null && videoId != null && !song.isEpisode && !song.isLive) PlayerMenuRow("Start radio", RiffIcons.Radio) {
                    onDismissMenu()
                    dispatch(DesktopCommand.PlayStation(songStation(videoId), "${song.title} radio", song.scope))
                }
                // Owner, 9 December 2026 ("add the ability to stream videos in Riff"); since 0.51.0 its official video, and
                // not the still picture of the song itself.
                if (gallery == null && remoteName == null && videoId != null && !song.isEpisode && !song.isLive) {
                    PlayerMenuRow("Watch video", RiffIcons.TwoToneTv, hovered = hoveredItem == "Watch video") {
                        onDismissMenu(); dispatch(DesktopCommand.WatchMusicVideo(song))
                    }
                }
                PlayerMenuRow(
                    label = "Share song",
                    icon = RiffIcons.Share,
                    enabled = videoId != null || gallery != null,
                    hovered = hoveredItem == "Share song",
                ) {
                    onDismissMenu()
                    videoId?.let { id -> songShareText(song.title, song.artist, id, false)?.let(copyLink) }
                }

                PlayerMenuDivider()

                // Group 2: View album, View artist
                PlayerMenuRow("View album", RiffIcons.AlbumDisc, enabled = song.album.isNotBlank() || gallery != null) {
                    onDismissMenu(); onNavigateAway()
                    dispatch(DesktopCommand.OpenAlbumDetail(song.albumId ?: "album:${song.album}:${song.artist}"))
                }
                PlayerMenuRow("View artist", RiffIcons.Account, enabled = song.artist.isNotBlank() || gallery != null) {
                    onDismissMenu(); onNavigateAway()
                    dispatch(DesktopCommand.OpenArtistDetail(song.artistId ?: "artist:${song.artist}"))
                }

                PlayerMenuDivider()

                // Group 3: Playback tools, Stats for nerds, Pin to speed dial, Never play this song
                PlayerMenuRow(
                    label = "Playback tools",
                    icon = RiffIcons.Settings,
                    hovered = toolsOpen || hoveredItem == "Playback tools",
                    leadingChevronLeft = toolsOpen,
                    modifier = Modifier
                        .onGloballyPositioned { toolsTopPx = it.boundsInRoot().top }
                        .testTag("player_menu_playback_tools"),
                ) {
                    toolsOpen = !toolsOpen
                }
                if (remoteName == null && effectiveShowStats) {
                    PlayerMenuRow("Stats for nerds", RiffIcons.EncoreBars) {
                        onDismissMenu(); sheet = "stats"; dispatch(DesktopCommand.RefreshDiagnostics)
                    }
                }
                if (pinCard != null || gallery != null) {
                    PlayerMenuRow(
                        label = if (isPinned) "Unpin from speed dial" else "Pin to speed dial",
                        icon = RiffIcons.Pin,
                    ) {
                        onDismissMenu()
                        pinCard?.let { dispatch(DesktopCommand.PinHomeCard(it, !isPinned)) }
                    }
                }
                if (neverPlays.isNotEmpty()) {
                    neverPlays.forEach { action ->
                        PlayerMenuRow(action.label, RiffIcons.RemoveCircle) {
                            onDismissMenu(); action.run()
                        }
                    }
                } else {
                    PlayerMenuRow("Never play this song", RiffIcons.RemoveCircle, enabled = false, onClick = {})
                }

                PlayerMenuDivider()

                // Group 4: Download, Continue on phone / Continue on <phone>, History in Encore
                if (canDownloadSong(song) || gallery != null) {
                    val dlLabel = if (isDownloaded) "Remove download" else "Download"
                    PlayerMenuRow(dlLabel, RiffIcons.Download) {
                        onDismissMenu()
                        if (isDownloaded) dispatch(DesktopCommand.RemoveDownload(downloadKey.first, downloadKey.second))
                        else dispatch(DesktopCommand.DownloadTrack(song))
                    }
                }
                if (connectedPhones.isNotEmpty()) {
                    connectedPhones.forEach { phone ->
                        val label = "Continue on ${phone.name}"
                        PlayerMenuRow(label, RiffIcons.Phone, hovered = hoveredItem == label) {
                            onDismissMenu()
                            dispatch(DesktopCommand.WifiSync(WifiSyncAction.HandOffToPhone(phone.id)))
                        }
                    }
                } else {
                    // H11: with no phone connected, this opens the page that connects one.
                    val phoneLabel = gallery?.connectedPhoneName?.let { "Continue on $it" } ?: "Connect a phone"
                    PlayerMenuRow(
                        label = phoneLabel,
                        icon = RiffIcons.Phone,
                        hovered = hoveredItem == phoneLabel,
                        onClick = {
                            onDismissMenu()
                            onNavigateAway()
                            dispatch(DesktopCommand.SetRoute(WorkspaceRoute.WifiSync))
                        },
                    )
                }
                PlayerMenuRow("History in Encore", RiffIcons.EncoreBars) {
                    onDismissMenu()
                    dispatch(DesktopCommand.ShowSongHistory(song))
                }
            }

            // Playback tools 262 dp submenu (.menu.sub), opening to the left of the Playback tools row.
            if (toolsOpen) {
                val padYPx = with(density) { RiffRedesignPlayer.menuPadY.toPx() }
                val subLeftPx = (mainLeftPx - subWidthPx - subGapPx).coerceAtLeast(16f)
                val subTopPx = (if (toolsTopPx > 0f) toolsTopPx - padYPx else mainTopPx + with(density) { RiffRedesignPlayer.menuRowHeight.toPx() } * 6)
                    .coerceIn(minTopPx, (maxH - 260f).coerceAtLeast(minTopPx))
                Column(
                    Modifier
                        .offset { IntOffset(subLeftPx.roundToInt(), subTopPx.roundToInt()) }
                        .width(RiffRedesignPlayer.subMenuWidth)
                        .shadow(RiffRedesignPlayer.menuShadow, menuShape)
                        .riffGlass(RiffGlassRole.Popup, menuShape, tint = RiffRedesignPlayer.menuSurface)
                        .border(RiffRedesignShell.hairline, RiffRedesignPlayer.menuRim, menuShape)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                        .padding(vertical = RiffRedesignPlayer.menuPadY)
                        .testTag("player_tools_submenu"),
                ) {
                    PlayerMenuRow("Sleep timer", RiffIcons.Timer, trailingValue = sleepValue) {
                        onDismissMenu(); sheet = "sleep"
                    }
                    if (remoteName == null) {
                        PlayerMenuRow("Playback speed", RiffIcons.Play, trailingValue = speedValue) {
                            onDismissMenu(); sheet = "speed"
                        }
                        PlayerMenuRow("Sing", RiffIcons.Sing, trailingValue = singValue) {
                            onDismissMenu(); dispatch(DesktopCommand.OpenSing)
                        }
                        PlayerMenuRow("Equalizer", RiffIcons.GraphicEq, trailingValue = eqValue) {
                            onDismissMenu(); sheet = "eq"
                        }
                    }
                }
            }
        }
    }

    if (menuAddingTo || externalAddingTo) {
        PlaylistChooser(song, onDismiss = { menuAddingTo = false; onDismissExternalAddingTo() }, dispatch = dispatch)
    }

    sheet?.let { which ->
        val title = when (which) {
            "sleep" -> "Sleep timer"
            "speed" -> "Playback speed"
            "eq" -> "Equalizer"
            "about" -> "About this song"
            "stats" -> "Stats for nerds"
            else -> "Player"
        }
        val dialogWidth = when (which) {
            "sleep", "speed" -> RiffToolDialog.compactWidth
            "eq" -> RiffToolDialog.equalizerWidth
            else -> RiffToolDialog.wideWidth
        }
        RiffGlassPopup(
            expanded = true,
            onDismissRequest = { sheet = null },
            anchor = null,
            veil = true,
            width = dialogWidth,
            paneTitle = title,
        ) {
            when (which) {
                "sleep" -> Box(Modifier.fillMaxWidth().padding(horizontal = RiffSpace.screenEdge, vertical = RiffSpace.item)) {
                    SleepTimerTools(remote = remoteName != null)
                }
                "speed" -> Box(Modifier.fillMaxWidth().padding(horizontal = RiffSpace.screenEdge, vertical = RiffSpace.item)) {
                    PlaybackSpeedControls()
                }
                "eq" -> Box(Modifier.fillMaxWidth().padding(horizontal = RiffSpace.screenEdge, vertical = RiffSpace.item)) {
                    CanonicalEqualizerPanel()
                }
                "about" -> Box(Modifier.fillMaxWidth().height(RiffDesktop.dialogMaximumHeight).padding(RiffSpace.block)) {
                    SongBackgroundPanel(song)
                }
                "stats" -> {
                    val current = collectHostSlice<Pair<kotlinx.serialization.json.JsonObject, String?>?>(null) { it.diagnostics to it.diagnosticsStatus }
                    if (current != null) Box(Modifier.fillMaxWidth().height(RiffDesktop.dialogMaximumHeight)) {
                        DiagnosticsStage(current.first, current.second, dispatch)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerMenuRow(
    label: String,
    icon: ImageVector,
    enabled: Boolean = true,
    hovered: Boolean = false,
    plusOnly: Boolean = false,
    leadingChevronLeft: Boolean = false,
    trailingValue: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val accent = LocalAccent.current
    val dimmed = plusOnly || !enabled
    val textColor = if (dimmed) RiffColors.white.copy(alpha = RiffRedesignPlayer.menuPlusAlpha) else RiffColors.white
    val iconColor = if (dimmed) RiffColors.white.copy(alpha = RiffRedesignPlayer.menuPlusAlpha) else RiffColors.white.copy(alpha = RiffRedesignPlayer.menuIconAlpha)
    Row(
        modifier
            .fillMaxWidth()
            .height(RiffRedesignPlayer.menuRowHeight)
            .background(if (hovered) RiffRedesignPlayer.menuHoverBg else Color.Transparent)
            .riffClickable(role = Role.Button, label = label, enabled = !dimmed, onClick = onClick)
            .padding(horizontal = RiffRedesignPlayer.menuRowPadX),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignPlayer.menuRowGap),
    ) {
        if (leadingChevronLeft) {
            RiffIcon(
                RiffIcons.ChevronLeft,
                tint = RiffColors.white.copy(alpha = RiffRedesignPlayer.peekEyebrowAlpha),
                modifier = Modifier.size(RiffRedesignPlayer.menuChevronSize),
            )
        }
        RiffIcon(icon, tint = iconColor, modifier = Modifier.size(RiffRedesignPlayer.menuIconSize))
        RiffText(
            text = label,
            style = RiffRedesignPlayer.menuRowStyle,
            color = textColor,
            tracked = false,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(RiffRedesignShell.fullFraction),
        )
        if (plusOnly) {
            RiffText("Riff+", style = RiffRedesignPlayer.menuPlusStyle, color = accent, tracked = false, maxLines = 1)
        } else if (trailingValue != null) {
            RiffText(
                text = trailingValue,
                style = RiffRedesignPlayer.menuValStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignPlayer.menuValAlpha),
                tracked = false,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PlayerMenuDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = RiffRedesignPlayer.menuDividerPadY)
            .height(RiffRedesignShell.hairline)
            .background(RiffRedesignPlayer.menuDividerColor),
    )
}
