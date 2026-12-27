package com.musicglass.personal.watch

import android.content.res.Configuration
import android.view.OrientationEventListener
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import com.musicglass.personal.Chapter
import com.musicglass.personal.FullFilm
import com.musicglass.personal.FullScreenAudioControls
import com.musicglass.personal.FullScreenControls
import com.musicglass.personal.FullScreenPlayer
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.GoLiveButton
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalControlsStay
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.R
import com.musicglass.personal.SPEED_MAX
import com.musicglass.personal.TapCount
import com.musicglass.personal.VideoZoom
import com.musicglass.personal.formatBehindLive
import com.musicglass.personal.playbackSpeedLabel
import com.musicglass.personal.quickTaps
import com.musicglass.personal.shouldShowGoLive
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Watch's player for what Listen shows a picture of: episodes, videos that are not songs, and stations (owner, 25 December
 * 2026). The gestures are Watch's and follow Watch's settings; colour, speed and quality stay Listen's own.
 */
internal object ListenFilm {
    val hold = FastHold()
    /** Full screen came by turning the phone, so turning it back leaves it. */
    var turned = false
    /** As [FastWhile], for the page and full screen in turn. A repeat keeps the speed here by itself; the next film would too, so it gets the one from before. */
    @Composable fun Runs(playback: PlaybackGateway, speed: Float) = LaunchedEffect(hold.on) {
        if (!hold.on) { hold.goesBack(playback); return@LaunchedEffect }
        if (hold.of == null) { hold.begins(playback); playback.setPlaybackSpeed(speed) }
        fun other() = playback.state.mediaId.let { it.isNotBlank() && it != hold.of }
        snapshotFlow { other() || near(playback.state.speed, speed) }.first { it }; snapshotFlow { other() || !near(playback.state.speed, speed) }.first { it }
        // Another speed was picked, or a song came with its own: that one holds from here on.
        delay(FAST_SETTLES_MS); if (other() && near(playback.state.speed, speed)) hold.before?.let(playback::setPlaybackSpeed); hold.leaves()
    }
}
/** Listen's own speed control ends here, so holding does too. */
internal fun listenFast(choices: WatchChoices): Int = minOf(choices.pick(WatchPick.Fast), (SPEED_MAX * 100).toInt())

@Composable internal fun ListenFull(of: FullFilm, picture: @Composable BoxScope.(VideoZoom) -> Unit) {
    val context = LocalContext.current; val window = LocalActivity.current?.window; val choices = remember(context) { WatchChoices(context) }; val live by rememberUpdatedState(of.isLive); val chapters by rememberUpdatedState(of.chapters)
    val slides = remember(window, of.playback) { WatchFullSlides(context, window, of.playback, choices, ListenFilm.hold, { live }, onMore = null, listens = true, marks = { chapters.map { it.startMs } }) }
    DisposableEffect(slides) { slides.show(); onDispose { slides.leave() } }
    ListenFilm.Runs(of.playback, listenFast(choices) / 100f); if (ListenFilm.turned) TurnedBack(of.onClose); DisposableEffect(Unit) { onDispose { ListenFilm.turned = false } }
    val step = choices.pick(WatchPick.DoubleTap)
    CompositionLocalProvider(LocalControlsStay provides choices.controlsMs) {
        FullScreenPlayer(of.title, of.subtitle, of.isLive, of.playback, of.film, of.chapters, onSoundOnly = of.onSoundOnly, onNotice = of.onNotice, onClose = of.onClose, backSeconds = step, forwardSeconds = step,
            slides = slides, skipMark = { JumpShade(it) }, controls = { on -> ListenFullControls(on, of, step) }, videoContent = picture)
    }
}

/** Only as much as Listen's own films have: no likes, no comments and nothing more to watch along the edge. */
@Composable private fun BoxScope.ListenFullControls(on: FullScreenControls, of: FullFilm, step: Int) {
    WordsRise(WatchLook.wordsOverFull); val playback = of.playback
    val clear by animateFloatAsState(if (on.scrubbing) 0f else 1f, GlassMotion.timed(GlassMotion.selectionMs, LocalMotionPolicy.current), label = "listen full clear"); val away = Modifier.graphicsLayer { alpha = clear }
    Row(Modifier.align(Alignment.TopCenter).then(away).fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.gap), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
        PaneButton(WatchSigns.Down, string(R.string.leave_full_screen), "fs_back", plain = true, onClick = on.leave)
        Column(Modifier.weight(1f).padding(start = WatchLook.headingTop)) { FadingLine(of.title, WatchLook.page); if (of.subtitle.isNotBlank()) Text(of.subtitle, color = Color.White.copy(alpha = .8f), style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        FullScreenAudioControls(of.onNotice, { playback.state.playing }, onInteraction = on.touched, onPickerOpenChange = on.busy, brief = true, sign = WatchSigns.Cast, ground = Modifier)
        PaneButton(if (PlaybackModes.captions) WatchSigns.WordsOn else WatchSigns.Words, string(R.string.fs_captions), "listen_full_captions", plain = true) { uiHaptic(HapticCue.Selection); on.touched(); PlaybackModes.captions = !PlaybackModes.captions }
        PaneButton(WatchSigns.Gear, string(R.string.fs_settings), "fs_settings", plain = true, onClick = on.settings)
        PaneButton(WatchSigns.Close, string(R.string.watch_hide_controls), "listen_full_hide", plain = true, onClick = on.hide)
    }
    PlayRow(listenWays(playback, on.isLive), step, Modifier.align(Alignment.Center).then(away), WatchLook.bigPlay, if (LocalConfiguration.current.screenWidthDp < WatchLook.wideFrom) WatchLook.playGapNarrow else WatchLook.playGapWide, on.touched, if (on.isLive) null else on.skip) { size ->
        Box(size.overPicture().clickable(role = Role.Button, onClick = on.toggle).testTag("fs_play"), contentAlignment = Alignment.Center) { Icon(if (on.playing) WatchSigns.Pause else WatchSigns.Play, string(if (on.playing) R.string.pause else R.string.play), tint = Color.White, modifier = Modifier.size(WatchLook.bigPlayIcon)) } }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.headingTop)) {
        Row(Modifier.fillMaxWidth().then(away), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            if (on.isLive) { if (shouldShowGoLive(on.behindMs)) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { Text(formatBehindLive(on.behindMs), color = Color.White, style = WatchLook.button); GoLiveButton(on.goLive) } else LivePane() }
            else TimePane(on.at, on.durationMs, rememberParts(of.chapters), Modifier.weight(1f, fill = false).padding(end = WatchLook.gap), onChapters = on.chapters)
            Row {
                if (!on.isLive) WordPane(playbackSpeedLabel(on.speed), string(R.string.playback_speed), "fs_speed", on.settings)
                WordPane(string(PlaybackModes.quality.labelRes), string(R.string.fs_quality), "listen_full_quality", on.settings)
                PaneButton(WatchSigns.Lock, string(R.string.fs_lock), "fs_lock", Modifier.padding(start = WatchLook.gap), onClick = on.lock)
                PaneButton(WatchSigns.Narrow, string(R.string.leave_full_screen), "room_full_close", Modifier.padding(start = WatchLook.gap * 2), onClick = on.leave)
            }
        }
        on.timeline()
    }
}
@Composable private fun rememberParts(chapters: List<Chapter>) = remember(chapters) { chapters.map { WatchChapter(it.title, (it.startMs / 1000).toInt()) } }

/** The ones before and after in Listen's queue; a station has none. */
@Composable private fun listenWays(playback: PlaybackGateway, live: Boolean): PlayWays? {
    val many by remember(playback) { derivedStateOf { playback.state.queue.size } }; val here by remember(playback) { derivedStateOf { playback.state.index } }
    return if (live || many < 2) null else PlayWays(if (here > 0) playback::previousSong else null, if (here < many - 1) playback::next else null)
}

/**
 * What a finger does with a film in its page: a tap brings the controls, two at a side skip and each one after them goes
 * further, and holding plays faster. The line to move along stands under the picture already.
 */
@Composable internal fun BoxScope.ListenOver(playback: PlaybackGateway, onFull: () -> Unit) {
    val context = LocalContext.current; val choices = remember(context) { WatchChoices(context) }; val motion = LocalMotionPolicy.current; val hold = ListenFilm.hold
    val id by remember(playback) { derivedStateOf { playback.state.mediaId } }; val length by remember(playback) { derivedStateOf { playback.state.durationMs } }; val wants by remember(playback) { derivedStateOf { playback.state.wantsPlayback } }
    var controls by remember(id) { mutableStateOf(false) }; var touched by remember { mutableIntStateOf(0) }; var skipped by remember(id) { mutableIntStateOf(0) }; var skips by remember(id) { mutableIntStateOf(0) }
    val step = choices.pick(WatchPick.DoubleTap); val wait = LocalViewConfiguration.current.doubleTapTimeoutMillis; val taps = remember(id) { TapCount(wait) }; val before = remember(id) { booleanArrayOf(false) }
    LaunchedEffect(controls, touched, wants) { if (controls && wants) choices.controlsMs?.let { delay(it); controls = false } }
    LaunchedEffect(skips) { if (skips > 0) { delay(SKIPPED_SHOWS_MS); skipped = 0 } }
    ListenFilm.Runs(playback, listenFast(choices) / 100f); TurnedOver(onFull)
    fun jump(seconds: Int) { uiHaptic(if (seconds > 0) HapticCue.Skip else HapticCue.SkipBack); playback.seekTo((playback.currentPositionMs() + seconds * 1000L).coerceIn(0, (length - 500).coerceAtLeast(0))) }
    fun skip(by: Int) { skipped = if (skipped > 0 == by > 0) skipped + by else by; skips++; jump(by) }
    fun further(at: Offset, area: IntSize) = skipped != 0 && (at.x > area.width / 2f) == (skipped > 0)
    Box(Modifier.matchParentSize().locksFast(hold).pointerInput(id, length, step) {
        quickTaps(taps, chains = ::further, onHold = { if (playback.state.playing) { hold.press(); controls = false; uiHaptic(HapticCue.Threshold) } }) { at, area, count ->
            val side = if (at.x < area.width / 3f) -1 else if (at.x > area.width * 2 / 3f) 1 else 0
            if (further(at, area)) skip(if (skipped > 0) step else -step) else if (count == 2) { controls = before[0]; if (side == 0) playback.toggle() else skip(side * step) }
            else { before[0] = controls; controls = !controls; touched++ } } }.testTag("listen_over")) {
        AnimatedVisibility(controls, enter = fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)), exit = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))) {
            WordsRise(WatchLook.wordsOver)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .38f))) {
                PaneButton(if (PlaybackModes.captions) WatchSigns.WordsOn else WatchSigns.Words, string(R.string.fs_captions), "listen_captions", Modifier.align(Alignment.TopEnd), plain = true) { uiHaptic(HapticCue.Selection); touched++; PlaybackModes.captions = !PlaybackModes.captions }
                PlayRow(listenWays(playback, false), step, Modifier.align(Alignment.Center).fillMaxWidth(), WatchLook.bigPlay, null, { touched++ }, ::jump) { size ->
                    Box(size.overPicture().clickable(role = Role.Button) { touched++; uiHaptic(if (wants) HapticCue.Pause else HapticCue.Play); playback.toggle() }.testTag("listen_play"), contentAlignment = Alignment.Center) { Icon(if (wants) WatchSigns.Pause else WatchSigns.Play, string(if (wants) R.string.pause else R.string.play), tint = Color.White, modifier = Modifier.size(WatchLook.bigPlayIcon)) } }
            }
        }
        JumpShade(skipped)
        if (!controls) FastPill(hold, listenFast(choices), "listen_fast", Modifier.align(Alignment.TopCenter))
    }
    PaneButton(WatchSigns.Wide, string(R.string.full_screen), "episode_full_open", Modifier.align(Alignment.BottomEnd).padding(WatchLook.badgePadH), onClick = onFull)
}
/** As in Watch: how long the mark of a skip stands, and with it the taps that go on. */
private const val SKIPPED_SHOWS_MS = 1_100L

/** The window over other apps, or half a screen, is often wider than tall while the phone stands upright: that is not a turned phone. */
internal fun android.app.Activity?.fillsTheScreen() = this?.isInMultiWindowMode != true
/** A phone turned on its side while a film is watched shows it in full screen. Where the phone does not turn by itself, nothing happens. */
@Composable private fun TurnedOver(onFull: () -> Unit) {
    val shape = LocalConfiguration.current; val lying = shape.smallestScreenWidthDp < WIDE_SCREEN && shape.orientation == Configuration.ORIENTATION_LANDSCAPE; val was = remember { booleanArrayOf(lying) }; val full by rememberUpdatedState(onFull); val activity = LocalActivity.current
    LaunchedEffect(lying) { if (lying && !was[0] && activity.fillsTheScreen()) { ListenFilm.turned = true; full() }; was[0] = lying }
}
/** Tells once that the phone stands upright again after it lay on its side. */
@Composable internal fun TurnedBack(onUpright: () -> Unit) {
    val context = LocalContext.current; val told by rememberUpdatedState(onUpright)
    DisposableEffect(context) {
        // Upright has to come after lying: the first readings may still be from before the turn.
        var lay = false; var done = false
        val sense = object : OrientationEventListener(context) { override fun onOrientationChanged(degrees: Int) { if (done || degrees == ORIENTATION_UNKNOWN) return
            if (degrees in 60..120 || degrees in 240..300) lay = true else if (lay && (degrees <= UPRIGHT_WITHIN || degrees >= 360 - UPRIGHT_WITHIN)) { done = true; told() } } }
        if (sense.canDetectOrientation()) sense.enable()
        onDispose { sense.disable() }
    }
}
internal const val WIDE_SCREEN = 600; private const val UPRIGHT_WITHIN = 20
