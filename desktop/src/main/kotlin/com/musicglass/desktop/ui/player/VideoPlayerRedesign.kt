@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal enum class VideoPlayerMode { Watch, Theater }
internal enum class VideoSideTab { UpNext, Lyrics, Related }

private const val VIDEO_AUTOHIDE_POLL_MS = 250L

internal data class VideoGalleryQueueRow(
    val title: String,
    val artist: String,
    val duration: String,
    val artworkKey: String,
    val isVideo: Boolean,
    val playing: Boolean = false,
    /** A podcast episode is labelled as one (10 December bug hunt: it said SONG). */
    val isEpisode: Boolean = false,
)

internal data class VideoGalleryLyricLine(
    val text: String,
    val state: String, // "past" | "cur" | "future"
)

/**
 * Optional gallery-only visual override for deterministic `16-video-*` renders.
 * Production code never populates this; live values come from [HostSnapshot] and [PlaybackModeController].
 */
internal data class VideoGalleryOverride(
    val mode: VideoPlayerMode = VideoPlayerMode.Watch,
    val sideTab: VideoSideTab = VideoSideTab.UpNext,
    val cleanMode: Boolean = false,
    val settingsOpen: Boolean = false,
    val showStoryboardPreview: Boolean = false,
    val showModeToggle: Boolean = true,
    val title: String? = null,
    val artist: String? = null,
    val metaLine: String? = null,
    val theaterSub: String? = null,
    val likeCount: String? = null,
    val timeLabel: String? = null,
    val chapterLabel: String? = null,
    val progressFraction: Float? = null,
    val bufferedFraction: Float? = null,
    val chapterFractions: List<Float>? = null,
    val previewFraction: Float = 140f / 261f,
    val previewTimeLabel: String = "2:20",
    val previewChapterLabel: String = "Chorus",
    val captionSung: String? = null,
    val captionRest: String? = null,
    val playingFrom: String? = null,
    val queueRows: List<VideoGalleryQueueRow>? = null,
    val lyricLines: List<VideoGalleryLyricLine>? = null,
    val qualityLabel: String = "1080p",
    val useStagePlaceholder: Boolean = true,
)

internal val LocalVideoGalleryOverride = compositionLocalOf<VideoGalleryOverride?> { null }

/**
 * Locked Redesign v2 Video player (`16-video.html`, `LOCKED.md` "Video player", owner decisions G3 & G4).
 * One player at two sizes (Watch and Theater), keeping `FullScreenPlayer.kt`'s keyboard & auto-hide rules.
 */
@Composable
internal fun VideoPlayerRedesignPage(
    snapshot: HostSnapshot,
    position: State<Long>,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
) {
    val gallery = LocalVideoGalleryOverride.current
    val motion = LocalMotionPolicy.current
    val track = snapshot.currentTrack
    val focus = remember { FocusRequester() }
    val autohide = remember { ControlsAutoHide() }

    var mode by remember(gallery?.mode) { mutableStateOf(gallery?.mode ?: VideoPlayerMode.Watch) }
    var sideTab by remember(gallery?.sideTab) { mutableStateOf(gallery?.sideTab ?: VideoSideTab.UpNext) }
    var settingsOpen by remember(gallery?.settingsOpen) { mutableStateOf(gallery?.settingsOpen ?: false) }
    var captionMode by remember(gallery?.cleanMode) { mutableStateOf("Lyrics") }
    var qualityKey by remember(snapshot.videoQuality, gallery?.qualityLabel) {
        mutableStateOf(gallery?.qualityLabel ?: VideoQuality.of(snapshot.videoQuality).label)
    }
    var soundOnly by remember { mutableStateOf(false) }
    var speed by remember(snapshot.musicPlaybackRate) { mutableFloatStateOf(snapshot.musicPlaybackRate) }
    var sleepChoice by remember { mutableStateOf("Off") }
    var autoplayOn by remember { mutableStateOf(true) }
    var tick by remember { mutableIntStateOf(0) }
    var volume by remember(snapshot.volume) { mutableFloatStateOf(snapshot.volume.coerceIn(0f, 1f)) }

    // Owner, 10 December 2026: full screen fills the screen, as YouTube does; leaving the player leaves it too.
    val setWindowFull = LocalWindowFullScreen.current
    LaunchedEffect(mode) { setWindowFull(mode == VideoPlayerMode.Theater) }
    DisposableEffect(Unit) { onDispose { setWindowFull(false) } }
    val cleanMode = gallery?.cleanMode ?: (mode == VideoPlayerMode.Theater && !autohide.visible && !motion.reduced && !settingsOpen)
    val durationMs = track.durationMs.coerceAtLeast(1L)
    // The clock ticks ten times a second: the page reads it only through a whole-second derived state (the time
    // label) and the bars read it while drawing, so playback does not rebuild the player.
    val posSecondMs by remember(position, durationMs) { derivedStateOf { position.value.coerceIn(0L, durationMs) / 1000L * 1000L } }
    val progressFrac: () -> Float = { gallery?.progressFraction ?: (position.value.coerceIn(0L, durationMs).toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) }
    val bufferedFrac: () -> Float = { gallery?.bufferedFraction ?: (progressFrac() + 0.18f).coerceAtMost(1f) }
    val timeText = gallery?.timeLabel ?: "${formatDuration(posSecondMs)} / ${formatDuration(durationMs)}"
    val titleText = gallery?.title ?: track.title.ifBlank { "Video" }
    val artistText = gallery?.artist ?: track.artist
    val theaterSubText = gallery?.theaterSub ?: listOfNotNull(artistText.takeIf { it.isNotBlank() }, track.album.takeIf { it.isNotBlank() }).joinToString(" \u00b7 ")
    val chapterFractions = gallery?.chapterFractions ?: emptyList()
    val chapterText = gallery?.chapterLabel
    val showModeToggle = gallery?.showModeToggle ?: false // G3: only shown when an item supports Song/Video switching or in fixture.
    // Owner, 9 December 2026 ("add the ability to stream videos in Riff"): the moving picture, in step with the sound.
    // One picture for the page, so switching between Watch and Theater does not open it again.
    val soundClock = rememberSoundClock(position)
    // Owner, 12 December 2026 ("the video player keeps playing audio even if a video isnt loaded"; "add a loading
    // spinning line, similar to youtube music"): the sound waits for the picture's first frame, and a ring turns while
    // the picture comes or stalls.
    val hold = remember(track.id) { VideoSoundHold() }
    val pictureWanted = gallery == null && !soundOnly && !track.isLive && track.scope !in setOf(com.musicglass.data.Scopes.LOCAL)
    val picture = rememberVideoPicture(
        videoId = track.id,
        enabled = pictureWanted,
        playing = snapshot.isPlaying || hold.held,
        maxHeight = VideoQuality.of(qualityKey).maxHeight,
        positionMs = soundClock,
    )
    val pictureWaiting by rememberPictureWaiting(picture, pictureWanted, snapshot.isPlaying || hold.held)
    DriveVideoSoundHold(hold, track.id, picture, pictureWanted, stalled = pictureWaiting && picture.status.value == VideoPictureStatus.Showing,
        playWhenReady = snapshot.playWhenReady, dispatch = dispatch)
    val playingShown = snapshot.playWhenReady || hold.held

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(mode, snapshot.playWhenReady, settingsOpen, autohide.visible, tick, gallery) {
        if (gallery != null || mode != VideoPlayerMode.Theater || !autohide.visible) return@LaunchedEffect
        autohide.interaction(System.nanoTime() / 1_000_000)
        while (autohide.visible) {
            delay(VIDEO_AUTOHIDE_POLL_MS) // motion: auto-hide poll
            autohide.update(System.nanoTime() / 1_000_000, snapshot.playWhenReady, scrubbing = false, panelOpen = settingsOpen)
        }
    }

    fun seekBy(deltaSec: Int) {
        tick++
        val target = (position.value.coerceIn(0L, durationMs) + deltaSec * 1000L).coerceIn(0L, durationMs)
        dispatch(DesktopCommand.SeekTo(target))
    }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .focusable()
            // Owner, 12 December 2026 ("make sure the controls appear if the cursor is moved, not only when its clicked").
            .onPointerEvent(PointerEventType.Move) {
                if (mode == VideoPlayerMode.Theater) { if (!autohide.visible) tick++; autohide.interaction(System.nanoTime() / 1_000_000) }
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (theaterAction(event.key)) {
                    TheaterAction.PlayPause -> { tick++; hold.toggle(dispatch); true }
                    TheaterAction.SeekBack -> { seekBy(-FS_BACK_SECONDS); true }
                    TheaterAction.SeekForward -> { seekBy(FS_FORWARD_SECONDS); true }
                    TheaterAction.Exit -> {
                        if (settingsOpen) settingsOpen = false
                        else if (mode == VideoPlayerMode.Theater) mode = VideoPlayerMode.Watch
                        else dispatch(DesktopCommand.NavigateBack)
                        true
                    }
                    TheaterAction.ToggleFill -> {
                        mode = if (mode == VideoPlayerMode.Theater) VideoPlayerMode.Watch else VideoPlayerMode.Theater
                        true
                    }
                    TheaterAction.ToggleCaptions -> {
                        captionMode = if (captionMode == "Off") "Lyrics" else "Off"
                        true
                    }
                    TheaterAction.ToggleSoundOnly -> { soundOnly = !soundOnly; true }
                    TheaterAction.VolumeUp -> {
                        volume = (volume + 0.05f).coerceAtMost(1f)
                        dispatch(DesktopCommand.SetVolume(volume))
                        true
                    }
                    TheaterAction.VolumeDown -> {
                        volume = (volume - 0.05f).coerceAtLeast(0f)
                        dispatch(DesktopCommand.SetVolume(volume))
                        true
                    }
                    else -> false
                }
            }
            .testTag("video_player_redesign"),
    ) {
        val wide = maxWidth >= RiffRedesignVideo.wideBreakpoint

        if (mode == VideoPlayerMode.Watch) {
            // === WATCH MODE (16-video-watch, 16-video-lyrics) ===
            if (wide) {
                // Exact 1920x1080 proportions; scales cleanly on widths between 1120 and 1920.
                val sideW = (maxWidth - RiffRedesignVideo.watchSideLeft - RiffRedesignVideo.edge)
                    .coerceIn(RiffRedesignVideo.sheetWidth * 0.82f, RiffRedesignVideo.sheetWidth + RiffRedesignVideo.edge * 1.5f)
                val videoW = (maxWidth - RiffRedesignVideo.edge * 2 - sideW - RiffRedesignVideo.watchSideGap)
                    .coerceAtMost(RiffRedesignVideo.watchVideoWidth)
                val videoH = (videoW * 9f / 16f).coerceAtMost(RiffRedesignVideo.watchVideoHeight)
                val exact1920 = abs(maxWidth.value - 1920f) < 2f && abs(maxHeight.value - 1080f) < 2f
                val effectiveVideoW = if (exact1920) RiffRedesignVideo.watchVideoWidth else videoW
                val effectiveVideoH = if (exact1920) RiffRedesignVideo.watchVideoHeight else videoH
                val tlTop = if (exact1920) RiffRedesignVideo.watchTlTop else RiffRedesignVideo.watchTop + effectiveVideoH + RiffRedesignVideo.watchInfoGap
                val ctlTop = if (exact1920) RiffRedesignVideo.watchControlsTop else tlTop + RiffRedesignVideo.watchInfoGap
                val infoTop = if (exact1920) RiffRedesignVideo.watchInfoTop else ctlTop + RiffRedesignVideo.playBtnSize + RiffRedesignVideo.watchInfoGap

                // Video surface (.v).
                val vShape = RoundedCornerShape(RiffRedesignVideo.watchVideoCorner)
                Box(
                    Modifier
                        .offset(x = RiffRedesignVideo.edge, y = RiffRedesignVideo.watchTop)
                        .size(effectiveVideoW, effectiveVideoH)
                        .clip(vShape)
                        .testTag("video_watch_surface"),
                ) {
                    VideoPictureSurface(
                        track = track,
                        useStagePlaceholder = gallery?.useStagePlaceholder == true,
                        soundOnly = soundOnly,
                        picture = picture,
                        loading = pictureWaiting,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Timeline (.tl).
                VideoTimelineBar(
                    progress = progressFrac,
                    buffered = bufferedFrac,
                    chapters = chapterFractions,
                    onSeekFraction = { f -> dispatch(DesktopCommand.SeekTo((f * durationMs).toLong())) },
                    modifier = Modifier
                        .offset(x = RiffRedesignVideo.edge, y = tlTop)
                        .width(effectiveVideoW),
                )

                // Left & Right controls row (y = 868).
                val showVolumeInWatch = effectiveVideoW >= RiffRedesignVideo.watchControlsCompactThreshold
                VideoLeftControls(
                    playing = playingShown,
                    timeText = timeText,
                    chapterLabel = chapterText.takeIf { showVolumeInWatch },
                    volume = if (showVolumeInWatch) volume else -1f,
                    onPrevious = { dispatch(DesktopCommand.PreviousTrack) },
                    onTogglePlay = { hold.toggle(dispatch) },
                    onNext = { dispatch(DesktopCommand.NextTrack) },
                    onVolumeChange = { v -> volume = v; dispatch(DesktopCommand.SetVolume(v)) },
                    modifier = Modifier.offset(x = RiffRedesignVideo.watchControlsLeft, y = ctlTop),
                )
                val rightEndInset = if (exact1920) RiffRedesignVideo.watchControlsRight else maxWidth - RiffRedesignVideo.edge - effectiveVideoW
                VideoRightControls(
                    theater = false,
                    captionsOn = if (gallery != null) gallery.cleanMode else captionMode != "Off",
                    qualityLabel = if (soundOnly) "Audio" else qualityKey,
                    onLyrics = { sideTab = VideoSideTab.Lyrics },
                    onCaptions = { captionMode = if (captionMode == "Off") "Lyrics" else "Off" },
                    onSettings = { settingsOpen = !settingsOpen },
                    onToggleTheater = { mode = VideoPlayerMode.Theater },
                    onFullScreen = { mode = VideoPlayerMode.Theater },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = ctlTop, end = rightEndInset),
                )

                // Info & actions bar (.info, y = 944).
                VideoInfoRow(
                    title = titleText,
                    artist = artistText,
                    metaLine = gallery?.metaLine ?: track.album,
                    likeCount = gallery?.likeCount,
                    liked = snapshot.isCurrentTrackSaved,
                    onLike = { if (track.id.isNotBlank()) dispatch(DesktopCommand.ToggleSavedTrack(track)) },
                    onSave = { if (track.id.isNotBlank()) dispatch(DesktopCommand.ToggleSavedTrack(track)) },
                    downloaded = isSongDownloaded(snapshot, track),
                    onDownload = {
                        if (track.id.isBlank()) Unit
                        else if (isSongDownloaded(snapshot, track)) dispatch(DesktopCommand.RemoveDownload(com.musicglass.data.Scopes.GUEST, track.id))
                        else dispatch(DesktopCommand.DownloadTrack(track))
                    },
                    onShare = {},
                    onMore = { settingsOpen = true },
                    modifier = Modifier
                        .offset(x = RiffRedesignVideo.edge, y = infoTop)
                        .width(effectiveVideoW),
                )

                // Right side panel (.side).
                val sideStart = if (exact1920) RiffRedesignVideo.watchSideLeft else RiffRedesignVideo.edge + effectiveVideoW + RiffRedesignVideo.watchSideGap
                VideoSidePanel(
                    tab = sideTab,
                    onTab = { sideTab = it },
                    autoplayOn = autoplayOn,
                    onToggleAutoplay = { autoplayOn = !autoplayOn },
                    snapshot = snapshot,
                    gallery = gallery,
                    dispatch = dispatch,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = sideStart,
                            end = RiffRedesignVideo.edge,
                            top = RiffRedesignVideo.watchTop,
                            bottom = RiffRedesignVideo.edge,
                        ),
                )
            } else {
                // Stacked responsive Watch layout (< 1120 dp, e.g. @800).
                val scroll = rememberScrollState()
                Column(
                    Modifier
                        .fillMaxSize()
                        .riffVerticalScroll(scroll)
                        .padding(
                            start = RiffRedesignVideo.edge,
                            end = RiffRedesignVideo.edge,
                            top = RiffRedesignVideo.watchTop,
                            bottom = RiffRedesignVideo.edge,
                        ),
                    verticalArrangement = Arrangement.spacedBy(RiffRedesignVideo.watchInfoGap),
                ) {
                    val vShape = RoundedCornerShape(RiffRedesignVideo.watchVideoCorner)
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(vShape)) {
                        VideoPictureSurface(track, gallery?.useStagePlaceholder == true, soundOnly, Modifier.fillMaxSize(), picture, pictureWaiting)
                    }
                    VideoTimelineBar(
                        progress = progressFrac,
                        buffered = bufferedFrac,
                        chapters = chapterFractions,
                        onSeekFraction = { f -> dispatch(DesktopCommand.SeekTo((f * durationMs).toLong())) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        VideoLeftControls(
                            playing = playingShown,
                            timeText = timeText,
                            chapterLabel = null,
                            volume = -1f,
                            onPrevious = { dispatch(DesktopCommand.PreviousTrack) },
                            onTogglePlay = { hold.toggle(dispatch) },
                            onNext = { dispatch(DesktopCommand.NextTrack) },
                            onVolumeChange = {},
                        )
                        VideoRightControls(
                            theater = false,
                            captionsOn = if (gallery != null) gallery.cleanMode else captionMode != "Off",
                            qualityLabel = if (soundOnly) "Audio" else qualityKey,
                            onLyrics = { sideTab = VideoSideTab.Lyrics },
                            onCaptions = { captionMode = if (captionMode == "Off") "Lyrics" else "Off" },
                            onSettings = { settingsOpen = !settingsOpen },
                            onToggleTheater = { mode = VideoPlayerMode.Theater },
                            onFullScreen = { mode = VideoPlayerMode.Theater },
                        )
                    }
                    VideoInfoRow(
                        title = titleText,
                        artist = artistText,
                        metaLine = gallery?.metaLine ?: track.album,
                        likeCount = gallery?.likeCount,
                        liked = snapshot.isCurrentTrackSaved,
                        onLike = { if (track.id.isNotBlank()) dispatch(DesktopCommand.ToggleSavedTrack(track)) },
                        onSave = { if (track.id.isNotBlank()) dispatch(DesktopCommand.ToggleSavedTrack(track)) },
                        downloaded = isSongDownloaded(snapshot, track),
                    onDownload = {
                        if (track.id.isBlank()) Unit
                        else if (isSongDownloaded(snapshot, track)) dispatch(DesktopCommand.RemoveDownload(com.musicglass.data.Scopes.GUEST, track.id))
                        else dispatch(DesktopCommand.DownloadTrack(track))
                    },
                        onShare = {},
                        onMore = { settingsOpen = true },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    VideoSidePanel(
                        tab = sideTab,
                        onTab = { sideTab = it },
                        autoplayOn = autoplayOn,
                        onToggleAutoplay = { autoplayOn = !autoplayOn },
                        snapshot = snapshot,
                        gallery = gallery,
                        dispatch = dispatch,
                        modifier = Modifier.fillMaxWidth().height(RiffRedesignVideo.watchVideoHeight * 0.65f),
                    )
                }
            }

            // Watch top bar (Close, optional Song|Video, Mini).
            VideoTopChrome(
                showTitle = false,
                title = titleText,
                subtitle = theaterSubText,
                showModeToggle = showModeToggle,
                onClose = { dispatch(DesktopCommand.NavigateBack) },
                onSwitchToSong = { dispatch(DesktopCommand.NavigateBack) },
                onMiniPlayer = { dispatch(DesktopCommand.SetWindowMode(WindowMode.MiniCompact)) },
            )
        } else {
            // === THEATER MODE (16-video-theater, 16-video-clean, 16-video-settings) ===
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures {
                            if (settingsOpen) settingsOpen = false
                            else autohide.toggle(System.nanoTime() / 1_000_000)
                        }
                    }
                    .testTag("video_theater_surface"),
            ) {
                VideoPictureSurface(
                    track = track,
                    useStagePlaceholder = gallery?.useStagePlaceholder == true,
                    soundOnly = soundOnly,
                    picture = picture,
                    loading = pictureWaiting,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (!cleanMode) {
                // Top & bottom gradient shades.
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(RiffRedesignVideo.shadeTopHeight)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = RiffRedesignVideo.shadeTopAlpha), Color.Transparent))),
                )
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(RiffRedesignVideo.shadeBottomHeight)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = RiffRedesignVideo.shadeBottomAlpha)))),
                )

                // Top chrome with title beside Close.
                VideoTopChrome(
                    showTitle = true,
                    title = titleText,
                    subtitle = theaterSubText,
                    showModeToggle = showModeToggle,
                    onClose = { dispatch(DesktopCommand.NavigateBack) },
                    onSwitchToSong = { dispatch(DesktopCommand.NavigateBack) },
                    onMiniPlayer = { dispatch(DesktopCommand.SetWindowMode(WindowMode.MiniCompact)) },
                )

                // Full-width bottom timeline & controls.
                val tlWidth = (maxWidth - RiffRedesignVideo.edge * 2).coerceAtLeast(RiffRedesignVideo.edge)
                val exact1080 = abs(maxHeight.value - 1080f) < 2f
                val tlTop = if (exact1080) RiffRedesignVideo.theaterTlTop else maxHeight - RiffRedesignVideo.sheetBottom + RiffRedesignVideo.tlHeight * 2
                val ctlTop = if (exact1080) RiffRedesignVideo.theaterControlsTop else tlTop + RiffRedesignVideo.watchInfoGap + RiffRedesignVideo.ctlGap

                VideoTimelineBar(
                    progress = progressFrac,
                    buffered = bufferedFrac,
                    chapters = chapterFractions,
                    onSeekFraction = { f -> dispatch(DesktopCommand.SeekTo((f * durationMs).toLong())) },
                    modifier = Modifier
                        .offset(x = RiffRedesignVideo.edge, y = tlTop)
                        .width(tlWidth),
                )
                VideoLeftControls(
                    playing = playingShown,
                    timeText = timeText,
                    chapterLabel = chapterText,
                    volume = volume,
                    onPrevious = { dispatch(DesktopCommand.PreviousTrack) },
                    onTogglePlay = { hold.toggle(dispatch) },
                    onNext = { dispatch(DesktopCommand.NextTrack) },
                    onVolumeChange = { v -> volume = v; dispatch(DesktopCommand.SetVolume(v)) },
                    modifier = Modifier.offset(x = RiffRedesignVideo.watchControlsLeft, y = ctlTop),
                )
                VideoRightControls(
                    theater = true,
                    captionsOn = if (gallery != null) gallery.cleanMode else captionMode != "Off",
                    qualityLabel = if (soundOnly) "Audio" else qualityKey,
                    onLyrics = {
                        mode = VideoPlayerMode.Watch
                        sideTab = VideoSideTab.Lyrics
                    },
                    onCaptions = { captionMode = if (captionMode == "Off") "Lyrics" else "Off" },
                    onSettings = { settingsOpen = !settingsOpen },
                    onToggleTheater = { mode = VideoPlayerMode.Watch },
                    onFullScreen = {},
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = ctlTop, end = RiffRedesignVideo.edge),
                )

                // Storyboard scrub preview (`16-video-theater.png`).
                if (gallery?.showStoryboardPreview == true) {
                    val density = LocalDensity.current
                    val tlWidthPx = with(density) { tlWidth.toPx() }
                    val edgePx = with(density) { RiffRedesignVideo.edge.toPx() }
                    val prevHalfW = with(density) { RiffRedesignVideo.previewWidth.toPx() / 2f }
                    val prevLeftPx = (edgePx + tlWidthPx * gallery.previewFraction - prevHalfW).roundToInt()
                    val prevTopPx = with(density) { RiffRedesignVideo.previewTop.toPx() }.roundToInt()
                    Column(
                        Modifier
                            .offset { IntOffset(prevLeftPx, prevTopPx) }
                            .width(RiffRedesignVideo.previewWidth)
                            .testTag("video_storyboard_preview"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val prevShape = RoundedCornerShape(RiffRedesignVideo.previewCorner)
                        Box(
                            Modifier
                                .size(RiffRedesignVideo.previewWidth, RiffRedesignVideo.previewHeight)
                                .shadow(RiffRedesignVideo.previewShadow, prevShape)
                                .clip(prevShape)
                                .border(
                                    RiffRedesignVideo.previewRimWidth,
                                    RiffColors.white.copy(alpha = RiffRedesignVideo.prevRimAlpha),
                                    prevShape,
                                ),
                        ) {
                            VideoStageCanvas(warmShift = true, modifier = Modifier.fillMaxSize())
                        }
                        RiffText(
                            gallery.previewTimeLabel,
                            style = RiffRedesignVideo.previewTimeStyle,
                            color = RiffColors.white,
                            tracked = false,
                            modifier = Modifier.padding(top = RiffRedesignVideo.previewTimeTop),
                        )
                        RiffText(
                            gallery.previewChapterLabel,
                            style = RiffRedesignVideo.previewChapStyle,
                            color = RiffColors.white.copy(alpha = RiffRedesignVideo.prevSubAlpha),
                            tracked = false,
                        )
                    }
                }
            } else {
                // Clean mode (`16-video-clean.png`): caption pill + thin pink progress line at bottom.
                val sung = gallery?.captionSung
                val rest = gallery?.captionRest
                if (captionMode != "Off" && (!sung.isNullOrBlank() || !rest.isNullOrBlank())) {
                    val capShape = RoundedCornerShape(RiffRedesignVideo.capCorner)
                    val capText = buildAnnotatedString {
                        if (!sung.isNullOrBlank()) append(sung)
                        if (!rest.isNullOrBlank()) {
                            withStyle(SpanStyle(color = RiffColors.white.copy(alpha = RiffRedesignVideo.capRestAlpha))) {
                                append(rest)
                            }
                        }
                    }
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = RiffRedesignVideo.capBottom)
                            .clip(capShape)
                            .background(Color.Black.copy(alpha = RiffRedesignVideo.capBgAlpha), capShape)
                            .padding(horizontal = RiffRedesignVideo.capPadX, vertical = RiffRedesignVideo.capPadY)
                            .testTag("video_caption_pill"),
                    ) {
                        RiffText(capText, style = RiffRedesignVideo.captionStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                    }
                }
                val accent = LocalAccent.current
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(RiffRedesignVideo.thinBarHeight)
                        .background(RiffColors.white.copy(alpha = RiffRedesignVideo.thinTrackAlpha)),
                ) {
                    Box(Modifier.fillMaxSize().drawBehind {
                        drawRect(accent, size = Size(size.width * progressFrac(), size.height))
                    })
                }
            }
        }

        // Theater settings sheet (`16-video-settings.png`, G4: VideoQuality choices only — no 1440p).
        if (settingsOpen) {
            VideoSettingsSheetOverlay(
                selectedQuality = qualityKey,
                soundOnly = soundOnly,
                selectedSpeed = speed,
                selectedCaption = captionMode,
                selectedSleep = sleepChoice,
                onSelectQuality = { q ->
                    soundOnly = false
                    qualityKey = q
                    dispatch(DesktopCommand.SetVideoQuality(q))
                },
                onSelectSoundOnly = { soundOnly = true },
                onSelectSpeed = { s ->
                    speed = s
                    dispatch(DesktopCommand.SetPlaybackSpeed(s))
                },
                onSelectCaption = { captionMode = it },
                onSelectSleep = { choice ->
                    sleepChoice = choice
                    val plan = when (choice) {
                        "15 min" -> SleepPlan(SleepMode.Deadline, deadlineMs = System.currentTimeMillis() + 15 * 60_000L)
                        "30 min" -> SleepPlan(SleepMode.Deadline, deadlineMs = System.currentTimeMillis() + 30 * 60_000L)
                        "End of video" -> SleepPlan(SleepMode.Tracks, songsLeft = 1)
                        else -> SleepPlan()
                    }
                    dispatch(DesktopCommand.SetSleepTimer(plan))
                },
                onDismiss = { settingsOpen = false },
            )
        }
    }
}

@Composable
private fun VideoTopChrome(
    showTitle: Boolean,
    title: String,
    subtitle: String,
    showModeToggle: Boolean,
    onClose: () -> Unit,
    onSwitchToSong: () -> Unit,
    onMiniPlayer: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        // Close chevron down at (38, 34).
        Box(
            Modifier
                .offset(x = RiffRedesignVideo.closeLeft, y = RiffRedesignVideo.topBarY)
                .size(RiffRedesignVideo.topBtnSize)
                .clip(CircleShape)
                .background(RiffRedesignVideo.glassPillSurface, CircleShape)
                .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignShell.glassRimAlpha), CircleShape)
                .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Close video player", onClick = onClose)
                .semantics { contentDescription = "Close video player" }
                .testTag("video_close"),
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(RiffIcons.ChevronDown, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignVideo.topBtnIcon))
        }

        if (showTitle) {
            Column(
                Modifier
                    .offset(x = RiffRedesignVideo.theaterTitleLeft, y = RiffRedesignVideo.theaterTitleTop),
            ) {
                RiffText(
                    title,
                    style = RiffRedesignVideo.theaterTitleStyle,
                    color = RiffColors.white,
                    tracked = false,
                    maxLines = 1,
                    modifier = Modifier.semantics { heading() },
                )
                if (subtitle.isNotBlank()) {
                    RiffText(
                        subtitle,
                        style = RiffRedesignVideo.theaterSubStyle,
                        color = RiffColors.white.copy(alpha = RiffRedesignVideo.switchOffTextAlpha),
                        tracked = false,
                        maxLines = 1,
                        modifier = Modifier.padding(top = RiffRedesignVideo.theaterSubTop),
                    )
                }
            }
        }

        // Centered Song | Video glass switch (G3: only when showModeToggle is true).
        if (showModeToggle) {
            val outerShape = RoundedCornerShape(RiffRedesignVideo.switchOuterCorner)
            val innerShape = RoundedCornerShape(RiffRedesignVideo.switchItemCorner)
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = RiffRedesignVideo.topBarY)
                    .clip(outerShape)
                    .background(RiffRedesignVideo.glassPillSurface, outerShape)
                    .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignShell.glassRimAlpha), outerShape)
                    .padding(RiffRedesignVideo.switchPad)
                    .testTag("video_mode_switch"),
            ) {
                Box(
                    Modifier
                        .height(RiffRedesignVideo.switchItemHeight)
                        .clip(innerShape)
                        .riffClickable(focusShape = innerShape, role = Role.Tab, label = "Song", onClick = onSwitchToSong)
                        .padding(horizontal = RiffRedesignVideo.switchItemPadX),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText("Song", style = RiffRedesignVideo.switchStyle, color = RiffColors.white.copy(alpha = RiffRedesignVideo.switchOffTextAlpha), tracked = false)
                }
                Box(
                    Modifier
                        .height(RiffRedesignVideo.switchItemHeight)
                        .clip(innerShape)
                        .background(RiffColors.white, innerShape)
                        .semantics { selected = true }
                        .padding(horizontal = RiffRedesignVideo.switchItemPadX),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText("Video", style = RiffRedesignVideo.switchStyle, color = Color.Black, tracked = false)
                }
            }
        }

        // Mini-player button at top right.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = RiffRedesignVideo.topBarY, end = RiffRedesignVideo.miniRight)
                .size(RiffRedesignVideo.topBtnSize)
                .clip(CircleShape)
                .background(RiffRedesignVideo.glassPillSurface, CircleShape)
                .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignShell.glassRimAlpha), CircleShape)
                .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Mini player", onClick = onMiniPlayer)
                .semantics { contentDescription = "Mini player" },
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(RiffIcons.Mini, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignVideo.topBtnIcon))
        }
    }
}

@Composable
private fun VideoTimelineBar(
    progress: () -> Float,
    buffered: () -> Float,
    chapters: List<Float>,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    BoxWithConstraints(
        modifier
            .height(RiffRedesignVideo.tlHitHeight)
            .offset(y = -(RiffRedesignVideo.tlHitHeight - RiffRedesignVideo.tlHeight) / 2)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onSeekFraction((offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    onSeekFraction((change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f))
                }
            }
            .semantics { contentDescription = "Video timeline" },
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val trackW = with(density) { maxWidth.toPx() }
        val knobR = with(density) { RiffRedesignVideo.tlKnobSize.toPx() / 2f }
        val corner = RoundedCornerShape(RiffRedesignVideo.tlCorner)
        Box(
            Modifier
                .fillMaxWidth()
                .height(RiffRedesignVideo.tlHeight)
                .clip(corner)
                .background(RiffColors.white.copy(alpha = RiffRedesignVideo.tlTrackAlpha), corner)
                // Read while drawing: the fills move with the clock without recomposing the bar.
                .drawBehind {
                    val radius = CornerRadius(RiffRedesignVideo.tlCorner.toPx())
                    drawRoundRect(RiffColors.white.copy(alpha = RiffRedesignVideo.tlBufAlpha),
                        size = Size(size.width * buffered().coerceIn(0f, 1f), size.height), cornerRadius = radius)
                    drawRoundRect(accent, size = Size(size.width * progress().coerceIn(0f, 1f), size.height), cornerRadius = radius)
                },
        )
        // Chapter ticks.
        chapters.forEach { frac ->
            Box(
                Modifier
                    .offset { IntOffset((trackW * frac).roundToInt(), 0) }
                    .size(RiffRedesignVideo.tlTickWidth, RiffRedesignVideo.tlTickHeight)
                    .clip(corner)
                    .background(Color.Black.copy(alpha = RiffRedesignVideo.tlTickAlpha), corner),
            )
        }
        // White knob.
        Box(
            Modifier
                .offset { IntOffset((trackW * progress().coerceIn(0f, 1f) - knobR).roundToInt(), 0) }
                .size(RiffRedesignVideo.tlKnobSize)
                .shadow(RiffRedesignVideo.tlTickHeight, CircleShape)
                .clip(CircleShape)
                .background(RiffColors.white, CircleShape),
        )
    }
}

@Composable
private fun VideoLeftControls(
    playing: Boolean,
    timeText: String,
    chapterLabel: String?,
    volume: Float,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignVideo.ctlGap),
    ) {
        VideoIconButton(RiffIcons.Previous, "Previous", onClick = onPrevious)
        val playLabel = if (playing) "Pause" else "Play"
        Box(
            Modifier
                .size(RiffRedesignVideo.playBtnSize)
                .clip(CircleShape)
                .background(RiffColors.white, CircleShape)
                .riffClickable(focusShape = CircleShape, role = Role.Button, label = playLabel, onClick = onTogglePlay)
                .semantics { contentDescription = playLabel }
                .testTag("video_play_pause"),
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(
                if (playing) RiffIcons.Pause else RiffIcons.Play,
                tint = Color.Black,
                modifier = Modifier.size(RiffRedesignVideo.playBtnGlyph),
            )
        }
        VideoIconButton(RiffIcons.Next, "Next", onClick = onNext)
        RiffText(
            timeText,
            style = RiffRedesignVideo.timeStyle,
            color = RiffColors.white.copy(alpha = RiffRedesignVideo.timeAlpha),
            tracked = false,
            modifier = Modifier.padding(horizontal = RiffRedesignVideo.timePadX),
        )
        if (!chapterLabel.isNullOrBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignVideo.chapGap),
            ) {
                RiffText(chapterLabel, style = RiffRedesignVideo.chapStyle, color = RiffColors.white, tracked = false)
                RiffIcon(RiffIcons.ChevronRight, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignVideo.chapIcon))
            }
        }
        if (volume >= 0f) {
            Row(
                Modifier.padding(start = RiffRedesignVideo.volMarginStart),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignVideo.volGap),
            ) {
                VideoIconButton(RiffIcons.Volume, "Volume", onClick = { onVolumeChange(if (volume > 0f) 0f else 0.7f) })
                val barShape = RoundedCornerShape(RiffRedesignVideo.tlCorner)
                Box(
                    Modifier
                        .size(RiffRedesignVideo.volBarWidth, RiffRedesignVideo.volBarHeight)
                        .clip(barShape)
                        .background(RiffColors.white.copy(alpha = RiffRedesignVideo.volTrackAlpha), barShape)
                        .pointerInput(Unit) {
                            detectTapGestures { o -> onVolumeChange((o.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)) }
                        },
                ) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(volume.coerceIn(0f, 1f)).background(RiffColors.white, barShape))
                }
            }
        }
    }
}

@Composable
private fun VideoRightControls(
    theater: Boolean,
    captionsOn: Boolean,
    qualityLabel: String,
    onLyrics: () -> Unit,
    onCaptions: () -> Unit,
    onSettings: () -> Unit,
    onToggleTheater: () -> Unit,
    onFullScreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignVideo.ctlGap),
    ) {
        VideoIconButton(RiffIcons.TwoToneLyrics, "Lyrics", onClick = onLyrics)
        VideoIconButton(RiffIcons.Captions, "Captions", active = captionsOn, onClick = onCaptions)
        val qShape = RoundedCornerShape(RiffRedesignVideo.qualityCorner)
        Box(
            Modifier
                .padding(horizontal = RiffRedesignVideo.qualityMarginX)
                .height(RiffRedesignVideo.qualityHeight)
                .clip(qShape)
                .background(RiffColors.white.copy(alpha = RiffRedesignVideo.qualityBgAlpha), qShape)
                .riffClickable(focusShape = qShape, role = Role.Button, label = "Video quality: $qualityLabel", onClick = onSettings)
                .padding(horizontal = RiffRedesignVideo.qualityPadX),
            contentAlignment = Alignment.Center,
        ) {
            RiffText(qualityLabel, style = RiffRedesignVideo.qualityStyle, color = RiffColors.white, tracked = false)
        }
        VideoIconButton(RiffIcons.Settings, "Theater settings", onClick = onSettings, modifier = Modifier.testTag("video_settings_button"))
        VideoIconButton(RiffIcons.Theater, if (theater) "Leave Theater" else "Theater", onClick = onToggleTheater, modifier = Modifier.testTag("video_theater_toggle"))
        VideoIconButton(RiffIcons.Maximize, "Full screen", onClick = onFullScreen)
    }
}

@Composable
private fun VideoIconButton(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val accent = LocalAccent.current
    val tint = if (active) accent else RiffColors.white.copy(alpha = RiffRedesignVideo.iconAlpha)
    Box(
        modifier
            .size(RiffRedesignVideo.iconBtnSize)
            .clip(CircleShape)
            .riffClickable(focusShape = CircleShape, role = Role.Button, label = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        RiffIcon(icon, tint = tint, modifier = Modifier.size(RiffRedesignVideo.iconBtnGlyph))
    }
}

@Composable
private fun VideoInfoRow(
    title: String,
    artist: String,
    metaLine: String,
    likeCount: String?,
    liked: Boolean,
    onLike: () -> Unit,
    onSave: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    downloaded: Boolean = false,
) {
    val accent = LocalAccent.current
    Row(
        modifier,
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignVideo.watchInfoGap),
    ) {
        Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
            RiffText(
                title,
                style = RiffRedesignVideo.watchTitleStyle,
                color = RiffColors.white,
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            val sub = buildAnnotatedString {
                if (artist.isNotBlank()) {
                    withStyle(SpanStyle(color = RiffColors.white, fontWeight = FontWeight.SemiBold)) { append(artist) }
                    if (metaLine.isNotBlank()) append(" \u00b7 ")
                }
                append(metaLine)
            }
            RiffText(
                sub,
                style = RiffRedesignVideo.watchSubStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignVideo.infoSubAlpha),
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = RiffRedesignVideo.watchInfoSubTop),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(RiffRedesignVideo.actGap)) {
            VideoActionPill(
                icon = if (liked) RiffIcons.likeFilled else RiffIcons.like,
                label = likeCount ?: "Like",
                iconTint = if (liked) accent else RiffColors.white,
                onClick = onLike,
            )
            VideoActionPill(icon = RiffIcons.Add, label = "Save", onClick = onSave)
            VideoActionPill(icon = if (downloaded) RiffIcons.Trash else RiffIcons.Download, label = if (downloaded) "Remove download" else "Download", onClick = onDownload)
            VideoActionCircle(icon = RiffIcons.Share, label = "Share", onClick = onShare)
            VideoActionCircle(icon = RiffIcons.MoreHoriz, label = "More", onClick = onMore)
        }
    }
}

@Composable
private fun VideoActionPill(
    icon: ImageVector,
    label: String,
    iconTint: Color = RiffColors.white,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(RiffRedesignVideo.actCorner)
    Row(
        Modifier
            .height(RiffRedesignVideo.actHeight)
            .riffGlass(RiffGlassRole.Pill, shape, tint = RiffColors.white.copy(alpha = RiffRedesignVideo.actBgAlpha))
            .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignVideo.actRimAlpha), shape)
            .riffClickable(focusShape = shape, role = Role.Button, label = label, onClick = onClick)
            .padding(start = RiffRedesignVideo.actPadStart, end = RiffRedesignVideo.actPadEnd),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignVideo.actGap),
    ) {
        RiffIcon(icon, tint = iconTint, modifier = Modifier.size(RiffRedesignVideo.actIcon))
        RiffText(label, style = RiffRedesignVideo.actStyle, color = RiffColors.white, tracked = false, maxLines = 1)
    }
}

@Composable
private fun VideoActionCircle(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(RiffRedesignVideo.actHeight)
            .riffGlass(RiffGlassRole.Control, CircleShape, tint = RiffColors.white.copy(alpha = RiffRedesignVideo.actBgAlpha))
            .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignVideo.actRimAlpha), CircleShape)
            .riffClickable(focusShape = CircleShape, role = Role.Button, label = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        RiffIcon(icon, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignVideo.actIcon))
    }
}

@Composable
private fun VideoSidePanel(
    tab: VideoSideTab,
    onTab: (VideoSideTab) -> Unit,
    autoplayOn: Boolean,
    onToggleAutoplay: () -> Unit,
    snapshot: HostSnapshot,
    gallery: VideoGalleryOverride?,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    val shape = RoundedCornerShape(RiffRedesignVideo.watchSideCorner)
    Column(
        modifier
            .riffGlass(RiffGlassRole.Card, shape, tint = RiffColors.white.copy(alpha = RiffRedesignVideo.sideBgAlpha))
            .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignVideo.sideRimAlpha), shape)
            .padding(RiffRedesignVideo.watchSidePad)
            .testTag("video_side_panel"),
    ) {
        // Tabs: Up next | Lyrics | Related.
        val tabsOuter = RoundedCornerShape(RiffRedesignVideo.tabsOuterCorner)
        val tabsInner = RoundedCornerShape(RiffRedesignVideo.tabsItemCorner)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(tabsOuter)
                .background(Color.Black.copy(alpha = RiffRedesignVideo.tabsBgAlpha), tabsOuter)
                .padding(RiffRedesignVideo.tabsPad),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignVideo.tabsGap),
        ) {
            listOf(
                VideoSideTab.UpNext to "Up next",
                VideoSideTab.Lyrics to "Lyrics",
                VideoSideTab.Related to "Related",
            ).forEach { (t, label) ->
                val on = t == tab
                Box(
                    Modifier
                        .weight(RiffRedesignShell.fullFraction)
                        .height(RiffRedesignVideo.tabsItemHeight)
                        .clip(tabsInner)
                        .background(if (on) RiffColors.white.copy(alpha = RiffRedesignVideo.tabsOnAlpha) else Color.Transparent, tabsInner)
                        .riffClickable(focusShape = tabsInner, role = Role.Tab, label = label) { onTab(t) }
                        .semantics { selected = on },
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText(
                        label,
                        style = RiffRedesignVideo.tabStyle,
                        color = if (on) RiffColors.white else RiffColors.white.copy(alpha = RiffRedesignVideo.tabsOffAlpha),
                        tracked = false,
                    )
                }
            }
        }

        when (tab) {
            VideoSideTab.UpNext -> {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = RiffRedesignVideo.fromPadX,
                            end = RiffRedesignVideo.fromPadX,
                            top = RiffRedesignVideo.fromTop,
                            bottom = RiffRedesignVideo.fromBottom,
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val sourceName = gallery?.playingFrom ?: snapshot.currentTrack.album.ifBlank { "Queue" }
                    val fromText = buildAnnotatedString {
                        append("Playing from ")
                        withStyle(SpanStyle(color = RiffColors.white, fontWeight = FontWeight.SemiBold)) { append(sourceName) }
                    }
                    RiffText(fromText, style = RiffRedesignVideo.fromStyle, color = RiffColors.muted, tracked = false, maxLines = 1)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignVideo.autoGap),
                    ) {
                        RiffText("Autoplay", style = RiffRedesignVideo.fromStyle.copy(fontWeight = FontWeight.SemiBold), color = RiffColors.white, tracked = false)
                        val autoShape = RoundedCornerShape(RiffRedesignVideo.autoCorner)
                        Box(
                            Modifier
                                .size(RiffRedesignVideo.autoWidth, RiffRedesignVideo.autoHeight)
                                .clip(autoShape)
                                .background(if (autoplayOn) accent else RiffColors.white.copy(alpha = RiffRedesignVideo.volTrackAlpha), autoShape)
                                .riffClickable(focusShape = autoShape, role = Role.Switch, label = "Autoplay", onClick = onToggleAutoplay)
                                .semantics { toggleableState = ToggleableState(autoplayOn) }
                                .padding(RiffRedesignVideo.autoInset),
                            contentAlignment = if (autoplayOn) Alignment.CenterEnd else Alignment.CenterStart,
                        ) {
                            Box(Modifier.size(RiffRedesignVideo.autoThumb).clip(CircleShape).background(RiffColors.white, CircleShape))
                        }
                    }
                }
                val rows = gallery?.queueRows ?: snapshot.queueEntries.map { entry ->
                    VideoGalleryQueueRow(
                        title = entry.song.title,
                        artist = entry.song.artist,
                        duration = formatDuration(entry.song.durationMs),
                        artworkKey = entry.song.artworkKey ?: entry.song.artworkUrl.orEmpty(),
                        isVideo = entry.song.isLive || entry.song.isVideo,
                        playing = entry.queueId == snapshot.currentEntryId,
                        isEpisode = entry.song.isEpisode,
                    )
                }
                val rowShape = RoundedCornerShape(RiffRedesignVideo.qrCorner)
                val picShape = RoundedCornerShape(RiffRedesignVideo.qrPicCorner)
                val durShape = RoundedCornerShape(RiffRedesignVideo.qrDurCorner)
                Column(Modifier.fillMaxWidth().riffVerticalScroll(rememberScrollState())) {
                    rows.forEachIndexed { idx, r ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(RiffRedesignVideo.qrHeight)
                                .clip(rowShape)
                                .background(if (r.playing) RiffColors.white.copy(alpha = RiffRedesignVideo.qrNowBgAlpha) else Color.Transparent, rowShape)
                                .riffClickable(focusShape = rowShape, role = Role.Button, label = r.title) {
                                    snapshot.queueEntries.getOrNull(idx)?.let { e ->
                                        dispatch(DesktopCommand.PlayQueueEntry(e.queueId, snapshot.queueRevision))
                                    }
                                }
                                .padding(horizontal = RiffRedesignVideo.qrPadX),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RiffRedesignVideo.qrGap),
                        ) {
                            val picW = if (r.isVideo) RiffRedesignVideo.qrPicVideoW else RiffRedesignVideo.qrPicH
                            Box(Modifier.size(picW, RiffRedesignVideo.qrPicH).clip(picShape).background(RiffColors.raised)) {
                                val t = remember(r.artworkKey) {
                                    EmptyDesktopTrack.copy(
                                        id = "vq:${r.title}:${r.artworkKey}",
                                        artworkKey = r.artworkKey.takeIf { gallery != null },
                                        artworkUrl = r.artworkKey.takeIf { gallery == null && it.isNotBlank() },
                                    )
                                }
                                Box(Modifier.fillMaxSize().trackArtwork(t))
                                if (r.isVideo && r.duration.isNotBlank()) {
                                    Box(
                                        Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(RiffRedesignVideo.qrDurInset)
                                            .clip(durShape)
                                            .background(Color.Black.copy(alpha = RiffRedesignVideo.qrDurBgAlpha), durShape)
                                            .padding(horizontal = RiffRedesignVideo.qrDurPadX, vertical = RiffRedesignVideo.qrDurPadY),
                                    ) {
                                        RiffText(r.duration, style = RiffRedesignVideo.qrBadgeStyle, color = RiffColors.white, tracked = false)
                                    }
                                }
                            }
                            Column(Modifier.weight(RiffRedesignShell.fullFraction)) {
                                RiffText(
                                    r.title,
                                    style = if (r.playing) RiffRedesignVideo.qrTitleStyle.copy(fontWeight = FontWeight.SemiBold) else RiffRedesignVideo.qrTitleStyle,
                                    color = if (r.playing) accent else RiffColors.white,
                                    tracked = false,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val sub = if (r.isVideo) r.artist else "${r.artist} \u00b7 ${r.duration}"
                                RiffText(
                                    sub,
                                    style = RiffRedesignVideo.qrSubStyle,
                                    color = RiffColors.white.copy(alpha = RiffRedesignVideo.qrSubAlpha),
                                    tracked = false,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            RiffText(
                                if (r.isEpisode) "EPISODE" else if (r.isVideo) "VIDEO" else "SONG",
                                style = RiffRedesignVideo.qrBadgeStyle,
                                color = RiffColors.white.copy(alpha = RiffRedesignVideo.qrKindAlpha),
                                tracked = false,
                            )
                        }
                    }
                }
            }

            VideoSideTab.Lyrics -> {
                val lines = gallery?.lyricLines ?: run {
                    val loaded = (snapshot.lyricsState as? LyricsLoadState.Loaded)?.document?.lines.orEmpty()
                    loaded.map { VideoGalleryLyricLine(it.text, "future") }
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = RiffRedesignVideo.lyrPadX, end = RiffRedesignVideo.lyrPadX, top = RiffRedesignVideo.lyrTop)
                        .riffVerticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(RiffRedesignVideo.lyrGap),
                ) {
                    if (lines.isEmpty()) {
                        RiffText("No lyrics available", style = RiffRedesignVideo.watchSubStyle, color = RiffColors.muted, tracked = false)
                    } else {
                        lines.forEach { l ->
                            val isCur = l.state == "cur"
                            val color = when (l.state) {
                                "cur" -> RiffColors.white
                                "past" -> RiffColors.white.copy(alpha = RiffRedesignVideo.lyrPastAlpha)
                                else -> RiffColors.white.copy(alpha = RiffRedesignVideo.lyrFutureAlpha)
                            }
                            RiffText(
                                l.text,
                                style = if (isCur) RiffRedesignVideo.lyrCurStyle else RiffRedesignVideo.lyrLineStyle,
                                color = color,
                                tracked = false,
                                maxLines = 3,
                            )
                        }
                        RiffText("Lyrics from the song \u00b7 synced", style = RiffRedesignVideo.lyrFootStyle, color = RiffColors.muted, tracked = false)
                    }
                }
            }

            VideoSideTab.Related -> {
                Box(Modifier.fillMaxSize().padding(RiffRedesignVideo.watchSidePad), contentAlignment = Alignment.Center) {
                    RiffText("No related videos yet", style = RiffRedesignVideo.watchSubStyle, color = RiffColors.muted, tracked = false)
                }
            }
        }
    }
}

/**
 * Locked Redesign v2 Theater settings sheet (`16-video-settings.png`, G4: VideoQuality choices only — no 1440p).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VideoSettingsSheetOverlay(
    selectedQuality: String,
    soundOnly: Boolean,
    selectedSpeed: Float,
    selectedCaption: String,
    selectedSleep: String,
    onSelectQuality: (String) -> Unit,
    onSelectSoundOnly: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectCaption: (String) -> Unit,
    onSelectSleep: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val accent = LocalAccent.current
    Box(
        Modifier
            .fillMaxSize()
            .zIndex(RiffRedesignWifiSync.dimmerZIndex)
            .background(Color.Black.copy(alpha = RiffRedesignVideo.dimmerAlpha))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
            .testTag("video_settings_dimmer"),
    )
    Box(
        Modifier
            .fillMaxSize()
            .zIndex(RiffRedesignWifiSync.overlayZIndex)
            .padding(end = RiffRedesignVideo.sheetRight, bottom = RiffRedesignVideo.sheetBottom),
        contentAlignment = Alignment.BottomEnd,
    ) {
        val shape = RoundedCornerShape(RiffRedesignVideo.sheetCorner)
        val rowShape = RoundedCornerShape(RiffRedesignVideo.sheetRowCorner)
        val chipShape = RoundedCornerShape(RiffRedesignVideo.sheetChipCorner)
        Column(
            Modifier
                .width(RiffRedesignVideo.sheetWidth)
                .shadow(RiffRedesignVideo.sheetShadow, shape)
                .riffGlass(RiffGlassRole.Popup, shape, tint = RiffRedesignVideo.sheetSurface, readPage = true)
                .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignVideo.sheetRimAlpha), shape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
                .padding(
                    start = RiffRedesignVideo.sheetPadX,
                    end = RiffRedesignVideo.sheetPadX,
                    top = RiffRedesignVideo.sheetPadTop,
                    bottom = RiffRedesignVideo.sheetPadBottom,
                )
                .testTag("video_settings_sheet"),
        ) {
            RiffText(
                "Theater",
                style = RiffRedesignVideo.sheetTitleStyle,
                color = RiffColors.white,
                tracked = false,
                modifier = Modifier.padding(
                    start = RiffRedesignVideo.sheetTitlePadX,
                    end = RiffRedesignVideo.sheetTitlePadX,
                    bottom = RiffRedesignVideo.sheetTitlePadBottom,
                ),
            )

            // G4: VideoQuality options only (Auto, 1080p, 720p, 480p, Sound only — no 1440p).
            VideoSheetLabel("Video quality")
            val qualityRows = listOf(
                Triple(VideoQuality.Auto.label, "1080p now", false),
                Triple(VideoQuality.P1080.label, null, false),
                Triple(VideoQuality.P720.label, null, false),
                Triple(VideoQuality.P480.label, null, false),
                Triple("Sound only", "no picture, less data", true),
            )
            qualityRows.forEach { (label, note, isSoundOnly) ->
                val on = if (isSoundOnly) soundOnly else (!soundOnly && selectedQuality.equals(label, ignoreCase = true))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(RiffRedesignVideo.sheetRowHeight)
                        .clip(rowShape)
                        .background(if (on) RiffColors.white.copy(alpha = RiffRedesignVideo.sheetRowOnAlpha) else Color.Transparent, rowShape)
                        .riffClickable(focusShape = rowShape, role = Role.RadioButton, label = label) {
                            if (isSoundOnly) onSelectSoundOnly() else onSelectQuality(label)
                        }
                        .semantics { selected = on }
                        .padding(horizontal = RiffRedesignVideo.sheetRowPadX),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RiffText(label, style = RiffRedesignVideo.sheetRowStyle, color = RiffColors.white, tracked = false)
                    if (note != null) {
                        RiffText(
                            note,
                            style = RiffRedesignVideo.qrSubStyle,
                            color = RiffColors.muted,
                            tracked = false,
                            modifier = Modifier.padding(start = RiffRedesignVideo.sheetRowNoteStart),
                        )
                    }
                    Spacer(Modifier.weight(RiffRedesignShell.fullFraction))
                    if (on) {
                        RiffIcon(RiffIcons.Check, tint = accent, modifier = Modifier.size(RiffRedesignVideo.sheetCheckSize))
                    }
                }
            }

            VideoSheetLabel("Playback speed")
            FlowRow(
                Modifier.padding(horizontal = RiffRedesignVideo.sheetLabPadX),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignVideo.sheetChipsGap),
                verticalArrangement = Arrangement.spacedBy(RiffRedesignVideo.sheetChipsGap),
            ) {
                listOf(0.75f to "0.75\u00d7", 1f to "1\u00d7", 1.25f to "1.25\u00d7", 1.5f to "1.5\u00d7").forEach { (v, label) ->
                    val on = abs(selectedSpeed - v) < 0.02f
                    VideoSheetChip(label, on, chipShape) { onSelectSpeed(v) }
                }
            }

            VideoSheetLabel("Captions")
            FlowRow(
                Modifier.padding(horizontal = RiffRedesignVideo.sheetLabPadX),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignVideo.sheetChipsGap),
                verticalArrangement = Arrangement.spacedBy(RiffRedesignVideo.sheetChipsGap),
            ) {
                listOf("Off", "Lyrics", "English (auto)").forEach { label ->
                    VideoSheetChip(label, selectedCaption == label, chipShape) { onSelectCaption(label) }
                }
            }

            VideoSheetLabel("Sleep timer")
            FlowRow(
                Modifier.padding(horizontal = RiffRedesignVideo.sheetLabPadX),
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignVideo.sheetChipsGap),
                verticalArrangement = Arrangement.spacedBy(RiffRedesignVideo.sheetChipsGap),
            ) {
                listOf("Off", "15 min", "30 min", "End of video").forEach { label ->
                    VideoSheetChip(label, selectedSleep == label, chipShape) { onSelectSleep(label) }
                }
            }
        }
    }
}

@Composable
private fun VideoSheetLabel(text: String) {
    RiffText(
        text,
        style = RiffRedesignVideo.sheetLabStyle,
        color = RiffColors.muted,
        tracked = false,
        modifier = Modifier.padding(
            start = RiffRedesignVideo.sheetLabPadX,
            end = RiffRedesignVideo.sheetLabPadX,
            top = RiffRedesignVideo.sheetLabPadTop,
            bottom = RiffRedesignVideo.sheetLabPadBottom,
        ),
    )
}

@Composable
private fun VideoSheetChip(label: String, selected: Boolean, shape: RoundedCornerShape, onClick: () -> Unit) {
    Box(
        Modifier
            .height(RiffRedesignVideo.sheetChipHeight)
            .clip(shape)
            .background(if (selected) RiffColors.white else RiffColors.white.copy(alpha = RiffRedesignVideo.sheetChipBgAlpha), shape)
            .riffClickable(focusShape = shape, role = Role.RadioButton, label = label, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = RiffRedesignVideo.sheetChipPadX),
        contentAlignment = Alignment.Center,
    ) {
        RiffText(label, style = RiffRedesignVideo.sheetChipStyle, color = if (selected) Color.Black else RiffColors.white, tracked = false)
    }
}

@Composable
private fun VideoPictureSurface(
    track: SongItem,
    useStagePlaceholder: Boolean,
    soundOnly: Boolean,
    modifier: Modifier = Modifier,
    picture: VideoPictureState? = null,
    loading: Boolean = false,
) {
    Box(modifier) {
        VideoPictureLayer(track, useStagePlaceholder, soundOnly, Modifier.fillMaxSize(), picture)
        if (loading && !soundOnly && !useStagePlaceholder) VideoLoadingSpinner(Modifier.align(Alignment.Center))
    }
}

@Composable
private fun VideoPictureLayer(
    track: SongItem,
    useStagePlaceholder: Boolean,
    soundOnly: Boolean,
    modifier: Modifier,
    picture: VideoPictureState?,
) {
    val frame = picture?.frame?.value
    if (useStagePlaceholder) {
        VideoStageCanvas(warmShift = false, modifier = modifier)
    } else if (!soundOnly && frame != null) {
        // The moving picture, letterboxed on black; the cover stays until its first frame.
        Box(modifier.background(Color.Black)) {
            androidx.compose.foundation.Image(frame, contentDescription = track.title, modifier = Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Fit)
        }
    } else if (!soundOnly && track.id.isNotBlank()) {
        Box(modifier.background(RiffRedesignVideo.sceneBase).trackArtwork(track))
    } else {
        Box(modifier.background(RiffRedesignVideo.sceneBase), contentAlignment = Alignment.Center) {
            if (track.id.isNotBlank()) {
                Box(Modifier.fillMaxSize().trackArtwork(track))
            }
        }
    }
}

/** Procedural concert stage scene used ONLY by gallery fixtures (`16-video.html` parity). */
@Composable
private fun VideoStageCanvas(warmShift: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier.background(RiffRedesignVideo.sceneBase)) {
        val w = size.width
        val h = size.height
        // Sky gradient.
        drawRect(
            Brush.verticalGradient(
                0f to if (warmShift) RiffRedesignVideo.previewSkyTop else RiffRedesignVideo.sceneSkyTop,
                0.55f to RiffRedesignVideo.sceneSkyMid,
                1f to RiffRedesignVideo.sceneBase,
            ),
        )
        drawCircle(
            Brush.radialGradient(
                0f to if (warmShift) RiffRedesignVideo.previewGlow else RiffRedesignVideo.sceneGlowPink,
                1f to Color.Transparent,
                center = Offset(w * 0.5f, h * 1.05f),
                radius = w * 0.45f,
            ),
            radius = w * 0.45f,
            center = Offset(w * 0.5f, h * 1.05f),
        )
        drawCircle(
            Brush.radialGradient(
                0f to RiffRedesignVideo.sceneGlowViolet,
                1f to Color.Transparent,
                center = Offset(w * 0.18f, h * 0.10f),
                radius = w * 0.30f,
            ),
            radius = w * 0.30f,
            center = Offset(w * 0.18f, h * 0.10f),
        )
        drawCircle(
            Brush.radialGradient(
                0f to RiffRedesignVideo.sceneGlowAmber,
                1f to Color.Transparent,
                center = Offset(w * 0.82f, h * 0.08f),
                radius = w * 0.30f,
            ),
            radius = w * 0.30f,
            center = Offset(w * 0.82f, h * 0.08f),
        )
        // Three stage light beams.
        val b1 = Path().apply {
            moveTo(w * 0.16f, 0f); lineTo(w * 0.24f, 0f); lineTo(w * 0.48f, h); lineTo(w * 0.12f, h); close()
        }
        drawPath(b1, Brush.verticalGradient(listOf(RiffRedesignVideo.beamLeft, Color.Transparent)))
        val b2 = Path().apply {
            moveTo(w * 0.76f, 0f); lineTo(w * 0.84f, 0f); lineTo(w * 0.88f, h); lineTo(w * 0.52f, h); close()
        }
        drawPath(b2, Brush.verticalGradient(listOf(RiffRedesignVideo.beamRight, Color.Transparent)))
        val b3 = Path().apply {
            moveTo(w * 0.47f, 0f); lineTo(w * 0.53f, 0f); lineTo(w * 0.64f, h); lineTo(w * 0.36f, h); close()
        }
        drawPath(b3, Brush.verticalGradient(listOf(RiffRedesignVideo.beamCenter, Color.Transparent)))

        // 12 ceiling bulbs.
        for (i in 0 until 12) {
            val bx = w * (0.06f + (0.88f * i / 11f))
            val by = h * 0.06f
            drawCircle(RiffRedesignVideo.bulbHalo, radius = w * 0.009f, center = Offset(bx, by))
            drawCircle(RiffRedesignVideo.bulbColor, radius = w * 0.0025f, center = Offset(bx, by))
        }

        // Centered performer silhouette.
        val figH = h * 0.40f
        val figW = figH * 0.50f
        val fx = w * 0.5f - figW * 0.5f
        val fy = h * 0.80f - figH
        drawOval(
            RiffRedesignVideo.performerInk,
            topLeft = Offset(fx + figW * 0.36f, fy + figH * 0.07f),
            size = Size(figW * 0.24f, figH * 0.145f),
        )
        drawRoundRect(
            RiffRedesignVideo.performerInk,
            topLeft = Offset(fx + figW * 0.34f, fy + figH * 0.22f),
            size = Size(figW * 0.28f, figH * 0.38f),
            cornerRadius = CornerRadius(figW * 0.12f, figW * 0.12f),
        )
        drawRoundRect(
            RiffRedesignVideo.performerInk,
            topLeft = Offset(fx + figW * 0.36f, fy + figH * 0.55f),
            size = Size(figW * 0.10f, figH * 0.42f),
            cornerRadius = CornerRadius(figW * 0.05f, figW * 0.05f),
        )
        drawRoundRect(
            RiffRedesignVideo.performerInk,
            topLeft = Offset(fx + figW * 0.50f, fy + figH * 0.55f),
            size = Size(figW * 0.10f, figH * 0.42f),
            cornerRadius = CornerRadius(figW * 0.05f, figW * 0.05f),
        )

        // Crowd silhouette at bottom.
        for (i in 0 until 26) {
            val cx = w * ((i * 40 + ((i * 37) % 17)) / 1000f)
            val cy = h * (0.78f + (34 + ((i * 53) % 22)) / 120f * 0.22f)
            val r = w * ((17 + ((i * 29) % 7)) / 1000f)
            drawCircle(RiffRedesignVideo.crowdInk, radius = r, center = Offset(cx, cy))
            drawRect(RiffRedesignVideo.crowdInk, topLeft = Offset(cx - r * 1.6f, cy + r * 0.5f), size = Size(r * 3.2f, h - cy))
        }
    }
}
