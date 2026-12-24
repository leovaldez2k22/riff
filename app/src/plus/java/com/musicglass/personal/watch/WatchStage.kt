package com.musicglass.personal.watch

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material.icons.rounded.Close
import com.musicglass.personal.VideoQuality
import com.musicglass.personal.ownServer
import com.musicglass.personal.playbackSpeedLabel
import com.musicglass.personal.FullScreenAudioControls
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import android.view.OrientationEventListener
import android.content.res.Configuration
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionDisabled
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp as between
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.lerp as dpBetween
import androidx.compose.ui.util.lerp
import com.musicglass.personal.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The one video of Watch: shrunk to the bar, over its page, or on its way between the two under a finger. */
@Stable internal class WatchStage {
    val moves = PlayerPresentationState()
    /** 0 in the bar, 1 on its page. */
    val at: Float get() = moves.morph.position.value
    /** How far the tabs have gone down, 0 to 1; the shrunk video sinks into their place. */
    var folded by mutableStateOf<() -> Float>({ 0f })
    /** How far the bar is pulled down, in pixels; far enough closes the video. */
    var sunk by mutableFloatStateOf(0f)
    /** The picture pulled up on its page: at 1 letting go opens full screen. */
    var pulled by mutableFloatStateOf(0f)
    /** How large the back gesture left the page; it shrinks on from there. */
    var leftAt by mutableStateOf<Float?>(null)
    /** The finger's whole way between bar and page, as Listen's player counts it. */
    var reach: () -> Int = { 1 }
}

/** The place of the shrunk video on a screen of [wide] by [high]: [edge] from its side, [above] from its lower end. */
internal fun cardPlace(wide: Float, high: Float, card: Size, edge: Float, above: Float, rightToLeft: Boolean) = Rect(Offset(if (rightToLeft) edge else wide - edge - card.width, high - above - card.height), card)
/** The page grows out of [now], with its corners. */
private class StageShape(private val now: Rect, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rounded(RoundRect(now, CornerRadius(corner)))
}
/** The picture never takes more of a wide screen's height than this. */
private const val PICTURE_MOST = .6f
/** How much the back gesture shrinks the page before it is let go, and how much pulling up enlarges the picture. */
internal const val BACK_SHRINKS = .16f; private const val PULL_GROWS = .07f
internal const val HERE = .001f; internal const val SETTLED = .999f

/** What a finger that moves up or down does to the video. */
private enum class Pull { Opens, Sinks, Shrinks, Lifts }
/**
 * Pulls the video, by its bar or its picture. The bar: up opens the page under the finger, down puts the video away. The
 * page: down shrinks it into the bar, up opens full screen. What it is stays decided from the first move to the last.
 */
@Composable internal fun Modifier.pullsVideo(stage: WatchStage, model: WatchModel): Modifier {
    val motion = LocalMotionPolicy.current; val scope = rememberCoroutineScope(); val touch = LocalWatchTouch.current
    return pointerInput(stage, model, motion) {
        var pull: Pull? = null; var up = 0f
        fun end(cancelled: Boolean) { val was = pull ?: return; pull = null; when (was) {
            Pull.Opens -> stage.moves.releaseMini(model.open, motion, stage.reach()) { model.open = true }
            Pull.Shrinks -> stage.moves.releaseFull(0f, model.open, motion, stage.reach()) { model.open = false }
            Pull.Lifts -> { if (!cancelled && up > WatchLook.flick.toPx()) { uiHaptic(HapticCue.PlayerOpen); model.full = true }; scope.launch { animate(stage.pulled, 0f, animationSpec = GlassMotion.settle(motion)) { value, _ -> stage.pulled = value } } }
            Pull.Sinks -> { val leaves = !cancelled && stage.sunk > WatchLook.flick.toPx(); if (leaves) uiHaptic(HapticCue.Dismiss)
                scope.launch { animate(stage.sunk, if (leaves) WatchLook.nav.toPx() * 4 else 0f, animationSpec = if (leaves) GlassMotion.exit(GlassMotion.selectionMs, motion) else GlassMotion.settle(motion)) { value, _ -> stage.sunk = value }; if (leaves) { model.close(); stage.sunk = 0f } } } } }
        detectVerticalDragGestures(onDragStart = { pull = null; up = 0f }, onDragEnd = { end(false) }, onDragCancel = { end(true) }) { change, by ->
            val now = pull ?: (if (!model.open && stage.at < HERE) { if (by > 0) Pull.Sinks else Pull.Opens } else if (by < 0 && stage.at >= SETTLED) Pull.Lifts else Pull.Shrinks).also { pull = it; if (it != Pull.Lifts) touch.from = null }
            when (now) {
                Pull.Opens -> stage.moves.dragMini(by, change.uptimeMillis, stage.reach())
                Pull.Shrinks -> stage.moves.dragFull(by, change.uptimeMillis, stage.reach())
                Pull.Sinks -> stage.sunk = (stage.sunk + by).coerceAtLeast(0f)
                Pull.Lifts -> if (model.choices.on(WatchSwitch.UpOpens)) { up = (up - by).coerceAtLeast(0f); stage.pulled = (up / (WatchLook.flick.toPx() * 2)).coerceAtMost(1f) } }
            change.consume() } }
}

/**
 * The video over everything else of Watch. One picture serves the page and the bar, so it never starts anew between them:
 * it grows out of the still that was tapped or out of the bar, and goes back into the bar under the finger.
 */
@Composable internal fun WatchPlayer(stage: WatchStage, model: WatchModel, nav: WatchNav, back: PredictiveBackState, hidden: Boolean, onMenu: (WatchVideo) -> Unit) {
    val video = model.video ?: return; val touch = LocalWatchTouch.current; val density = LocalDensity.current; val rightToLeft = LocalLayoutDirection.current == LayoutDirection.Rtl
    val bars = WindowInsets.navigationBars.getBottom(density).toFloat()
    val there by remember(model, stage) { derivedStateOf { model.open || stage.at > HERE } }; val waits = model.shortPlays && nav.onShorts
    val playing by remember(model) { derivedStateOf { model.playback.state.watch && model.playback.state.playing } }; KeepScreenOn(playing && PlaybackModes.watch)
    // Shorts have the whole screen: a video that waits for them comes back to the bar afterwards.
    if (waits && !there) return
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The picture begins at the very top, behind the camera.
        val wide = constraints.maxWidth.toFloat(); val high = constraints.maxHeight.toFloat(); val across = minOf(wide, high * PICTURE_MOST * WIDE)
        val full = Rect(Offset((wide - across) / 2, 0f), Size(across, across / WIDE)); val all = Rect(0f, 0f, wide, high)
        fun bar(): Rect = with(density) { val card = Size(WatchLook.miniWide.toPx(), WatchLook.mini.toPx()); val edge = maxOf(WatchLook.gap.toPx(), (wide - WatchLook.barMost.toPx()) / 2)
            cardPlace(wide, high, card, edge, bars + WatchLook.gap.toPx() + (WatchLook.navRise + WatchLook.nav).toPx() * (1f - stage.folded()), rightToLeft) }
        fun seat(): Rect = touch.from?.takeIf { model.open || stage.at > HERE } ?: bar()
        fun at() = minOf(stage.at * (1f - if (model.open) back.progress.value * BACK_SHRINKS else 0f), stage.leftAt ?: 1f)
        SideEffect { stage.reach = { ((seat().top - full.top).coerceAtLeast(high * .3f) / .55f).toInt() } }
        if (there) Box(Modifier.fillMaxSize().graphicsLayer { val m = at(); if (m < 1f) { val from = touch.from?.takeIf { model.open } ?: bar(); shape = StageShape(between(from, all, m), lerp(WatchLook.miniPictureCorner.toPx(), 0f, m)); clip = true; alpha = motionRamp(m, 0f, .2f) } }
            .blockTouchesBelow().testTag("watch_video").semantics { paneTitle = video.title }) {
            WatchVideoPage(model, nav, with(density) { full.bottom.toDp() }, Modifier.graphicsLayer { val m = at(); translationY = lerp(seat().bottom, full.bottom, m) - full.bottom; alpha = motionRamp(m, .35f, .95f) }, { model.options = WatchOption.All }, onMenu) }
        WatchPicture(video, model, stage, there, { model.options = it }, Modifier.offset { IntOffset(full.left.roundToInt(), full.top.roundToInt()) }.size(with(density) { full.width.toDp() }, with(density) { full.height.toDp() })
            .drawWithContent { if (there || !hidden) drawContent() }.graphicsLayer {
                val m = at(); val seat = seat(); val part = lerp(seat.width / size.width, 1f, m); val grown = part * (1f + stage.pulled * PULL_GROWS); transformOrigin = TransformOrigin(0f, 0f); scaleX = grown; scaleY = grown
                translationX = lerp(seat.left, full.left, m) - full.left - (grown - part) * size.width / 2; translationY = lerp(seat.top, full.top, m) - full.top - (grown - part) * size.height / 2 + stage.sunk
                if (m < 1f) { shape = RoundedCornerShape(lerp(WatchLook.miniPictureCorner.toPx(), 0f, m) / part); clip = true } })
        if (!hidden) MiniParts(video, model, stage, Modifier.offset { val seat = bar(); IntOffset(seat.left.roundToInt(), (seat.top + stage.sunk).roundToInt()) }.size(WatchLook.miniWide, WatchLook.mini).graphicsLayer { alpha = 1f - motionRamp(stage.at, 0f, .3f) })
    }
}

/** What stands on the shrunk video: play and close at its upper corners, and how far it is along its lower edge. A tap opens it. */
@Composable private fun MiniParts(video: WatchVideo, model: WatchModel, stage: WatchStage, modifier: Modifier) {
    val small by remember(stage, model) { derivedStateOf { !model.open && stage.at < HERE } }; if (!small) return
    val playback = model.playback; val touch = LocalWatchTouch.current
    // After Shorts, or before it begins, the player holds something else than this video.
    val mine by remember(playback, video.id) { derivedStateOf { playback.state.mediaId == mediaIdOf(video.id) } }; val playing by remember(playback, video.id) { derivedStateOf { mine && playback.state.watch && playback.state.wantsPlayback } }
    Box(modifier.clip(RoundedCornerShape(WatchLook.miniPictureCorner)).drawBehind {
        val length = playback.state.durationMs; val at = if (mine && length > 0) playback.positionMs.toFloat() / length else if (!mine) model.heldPart else return@drawBehind; val high = WatchLook.line.toPx(); val part = at.coerceIn(0f, 1f); val top = size.height - high
        drawRect(Color.White.copy(alpha = .28f), Offset(0f, top), Size(size.width, high)); drawRect(WatchLook.accent, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width * (1 - part) else 0f, top), Size(size.width * part, high))
    }.pullsVideo(stage, model).clickable(remember { MutableInteractionSource() }, null, onClickLabel = string(R.string.watch_open_video)) { uiHaptic(HapticCue.PlayerOpen); touch.from = null; model.open = true }.semantics { contentDescription = video.title }.testTag("watch_mini")) {
        CardButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, string(if (playing) R.string.pause else R.string.play), "watch_mini_play", Modifier.align(Alignment.TopStart)) { uiHaptic(if (playing) HapticCue.Pause else HapticCue.Play); if (mine) playback.toggle() else model.wake() }
        CardButton(Icons.Rounded.Close, string(R.string.close), "watch_mini_close", Modifier.align(Alignment.TopEnd)) { uiHaptic(HapticCue.Dismiss); model.close() }
    }
}
@Composable private fun CardButton(icon: ImageVector, label: String, tag: String, modifier: Modifier, onClick: () -> Unit) = Box(modifier.size(WatchLook.touch).clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) { Box(Modifier.size(WatchLook.chip).overPicture(), contentAlignment = Alignment.Center) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(WatchLook.roundIcon)) } }

private const val CONTROLS_MS = 3_000L; private const val BEGINS_MS = 600L; private const val SKIP_SHOWS_MS = 700L

/**
 * The picture with its controls. One tap shows or hides them, also while it is paused; a double tap at the sides skips,
 * and holding plays faster. Pulled up it opens in full screen, pulled down it shrinks into the bar, where a tap opens it.
 */
@Composable private fun WatchPicture(video: WatchVideo, model: WatchModel, stage: WatchStage, there: Boolean, onOptions: (WatchOption) -> Unit, modifier: Modifier) {
    val playback = model.playback; val motion = LocalMotionPolicy.current; val touch = LocalWatchTouch.current; val density = LocalDensity.current
    val mine by remember(playback, video.id) { derivedStateOf { playback.state.mediaId == mediaIdOf(video.id) } }
    val wants by remember(playback, video.id) { derivedStateOf { mine && playback.state.wantsPlayback } }
    val status by remember(playback) { derivedStateOf { playback.state.playback.status } }
    // Until the video itself plays, the player still holds what played before it.
    val length by remember(playback, video.id) { derivedStateOf { if (playback.state.mediaId == mediaIdOf(video.id)) playback.state.durationMs else 0L } }
    val waiting = model.starting || (mine && wants && status in setOf(PlaybackStatus.Resolving, PlaybackStatus.Buffering, PlaybackStatus.Recovering))
    val ended = mine && status == PlaybackStatus.Ended; val still = ended || !wants && !waiting
    var controls by remember(video.id) { mutableStateOf(false) }; var touched by remember { mutableIntStateOf(0) }
    var scrub by remember(video.id) { mutableStateOf<Long?>(null) }
    // Stopping brings the controls up; from then on a tap puts them away, as it does while the video plays.
    // A video that is about to begin is still for a moment too: that is not stopping.
    LaunchedEffect(video.id, still) { if (still) { if (!mine || length == 0L) delay(BEGINS_MS); controls = true } }
    var picking by remember { mutableStateOf(false) }
    LaunchedEffect(controls, touched, wants, scrub, picking, model.options) { if (controls && wants && scrub == null && !picking && model.options == null) { delay(CONTROLS_MS); controls = false } }
    val step = model.choices.pick(WatchPick.DoubleTap) * 1000L; var skipped by remember(video.id) { mutableStateOf(0L) }; var skips by remember(video.id) { mutableIntStateOf(0) }
    // Skips one after another are counted together, as long as the mark of the last one stands.
    LaunchedEffect(skips) { if (skips > 0) { delay(SKIP_SHOWS_MS); skipped = 0 } }
    var aheads by remember(video.id) { mutableIntStateOf(0) }
    fun skip(by: Long) { skipped = if (skipped > 0 == by > 0) skipped + by else by; skips++; if (by > 0) aheads++; uiHaptic(if (by > 0) HapticCue.Skip else HapticCue.SkipBack); playback.seekTo((playback.positionMs + by).coerceIn(0, (length - 500).coerceAtLeast(0))) }
    val hold = remember(video.id) { FastHold(with(density) { WatchLook.flick.toPx() }) }; val film = rememberFrames(model, video, length, controls); val chapters = model.known?.takeIf { it.video.id == video.id }?.chapters.orEmpty()
    val came = pictureCame(playback, mediaIdOf(video.id), mine && PlaybackModes.picture)
    val gestures = Modifier.locksFast(hold).pullsVideo(stage, model).pointerInput(video.id, length, step, model.open) {
        if (!model.open) detectTapGestures { uiHaptic(HapticCue.PlayerOpen); touch.from = null; model.open = true }
        else detectTapGestures(onTap = { at -> if (skipped < 0 && at.x < size.width / 3f) skip(-step) else if (skipped > 0 && at.x > size.width * 2 / 3f) skip(step) else { controls = !controls; touched++ } }, onDoubleTap = { at -> if (video.live) Unit else if (at.x < size.width / 3f) skip(-step) else if (at.x > size.width * 2 / 3f) skip(step) else { playback.toggle() } },
            onLongPress = { if (!video.live && playback.state.playing) { hold.press(); controls = false; uiHaptic(HapticCue.Threshold) } }, onPress = { tryAwaitRelease(); hold.lift() }) }
    Box(modifier.background(Color.Black).testTag("watch_picture").then(gestures)) {
        if (mine && PlaybackModes.watch && !LocalFloats.current && !model.full) NativeSongVideo(playback, Modifier.fillMaxSize(), words = there)
        if (!came) WatchStill(video.id, Modifier.fillMaxSize())
        if (!there) return@Box
        FastWhile(hold, playback, model.choices.pick(WatchPick.Fast) / 100f)
        // On the way to the bar only the picture is left.
        val settled by remember(stage) { derivedStateOf { stage.at >= SETTLED } }
        AnimatedVisibility(controls && settled && model.coming == null, enter = fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)), exit = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))) {
            WordsRise(WatchLook.wordsOver)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .38f))) {
                // Two halves, so that nothing stands in the middle, where many phones have their camera.
                Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(top = WatchLook.badgePadV)) { Row(Modifier.weight(1f), Arrangement.SpaceEvenly) {
                    Over(Icons.Rounded.KeyboardArrowDown, string(R.string.watch_shrink), "watch_shrink", Modifier) { touch.from = null; model.open = false }
                    if (!video.live && !video.upcoming) WatchKeepAction(video, model) { icon, words, tag, onClick -> Over(icon, words, "watch_over_$tag", Modifier) { touched++; onClick() } }
                    if (!video.live && !ownServer(video.id)) AutoplaySwitch(model.choices.on(WatchSwitch.Autoplay), "watch_autoplay") { touched++; model.choices.set(WatchSwitch.Autoplay, it); model.notice(string(if (it) R.string.watch_autoplay_on else R.string.watch_autoplay_off)) } }
                Row(Modifier.weight(1f), Arrangement.SpaceEvenly) {
                    FullScreenAudioControls(model.notice, { playback.state.playing }, onInteraction = { touched++ }, onPickerOpenChange = { picking = it }, brief = true, ground = Modifier.clip(CircleShape))
                    Over(if (PlaybackModes.captions) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionDisabled, string(R.string.fs_captions), "watch_captions", Modifier) { touched++; PlaybackModes.captions = !PlaybackModes.captions }
                    Over(Icons.Rounded.Settings, string(R.string.watch_options), "watch_options", Modifier) { onOptions(WatchOption.All) }
                    Over(Icons.Rounded.Close, string(R.string.watch_hide_controls), "watch_hide_controls", Modifier) { controls = false } } }
                if (scrub == null) PlayRow(model, Modifier.align(Alignment.Center).fillMaxWidth(), WatchLook.bigPlay, null, { touched++ }, if (video.live || length == 0L) null else { seconds -> uiHaptic(if (seconds > 0) HapticCue.Skip else HapticCue.SkipBack); playback.seekTo((playback.positionMs + seconds * 1000L).coerceIn(0, (length - 500).coerceAtLeast(0))) }) { size -> if (waiting) Box(size) else Box(size.overPicture().clickable(role = Role.Button) {
                    touched++; uiHaptic(if (wants) HapticCue.Pause else HapticCue.Play); if (ended) { playback.seekTo(0); playback.resume() } else if (!mine) model.play(video) else playback.toggle() }.testTag("watch_play"), contentAlignment = Alignment.Center) {
                    Icon(if (ended) Icons.Rounded.Replay else if (wants) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, string(if (ended) R.string.watch_replay else if (wants) R.string.pause else R.string.play), tint = Color.White, modifier = Modifier.size(WatchLook.bigPlayIcon)) } }
                scrub?.let { ScrubLook(film, it, length, chapters) }
                if (scrub == null) Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = WatchLook.edge, end = WatchLook.badgePadH, bottom = WatchLook.badgePadH), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f)) { if (video.live) LivePane() else if (length > 0) TimePane({ playback.positionMs }, length, chapters, Modifier, "watch_clock", model.skipper?.takeIf { model.choices.on(WatchSwitch.PartsLength) }?.lengthWithout(length)) { uiHaptic(); model.asksParts = true } }
                    if (!video.live) { val speed by remember(playback) { derivedStateOf { playback.state.speed } }; WordPane(playbackSpeedLabel(speed), string(R.string.playback_speed), "watch_speed_pane") { uiHaptic(); onOptions(WatchOption.Speed) } }
                    if (!ownServer(video.id)) { LaunchedEffect(video.id) { model.learnSizes(video) }; val now = model.qualityNow(video, PlaybackModes.quality)
                        // A video on the phone has only itself.
                        if (model.qualities(video)?.isEmpty() != true) WordPane(if (now == VideoQuality.Auto) string(now.labelRes) else "${now.maxHeight}", string(R.string.fs_quality), "watch_quality_pane") { uiHaptic(); onOptions(WatchOption.Quality) } }
                    Box(Modifier.size(WatchLook.pane, WatchLook.touch).clickable(role = Role.Button) { uiHaptic(); model.full = true }.testTag("watch_full"), contentAlignment = Alignment.Center) { Box(Modifier.size(WatchLook.chip).overPicture(), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Fullscreen, string(R.string.watch_full_screen), tint = Color.White, modifier = Modifier.size(WatchLook.roundIcon)) } } }
            }
        }
        if (ended) Coming(model)
        JumpShade((skipped / 1000).toInt())
        if (model.failed) Text(string(R.string.watch_could_not_play), color = Color.White, style = WatchLook.small, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = WatchLook.touch).padding(top = WatchLook.bigPlay * 2).testTag("watch_failed"))
        if (waiting) CircularProgressIndicator(Modifier.align(Alignment.Center).size(WatchLook.bigPlayIcon), color = Color.White, strokeWidth = WatchLook.line)
        if (!controls) FastPill(hold, model.choices.pick(WatchPick.Fast), "watch_fast", Modifier.align(Alignment.TopCenter))
        if (mine && model.choices.on(WatchSwitch.Facts)) WatchFacts(playback, video.id, Modifier.align(Alignment.TopStart).padding(top = WatchLook.touch, start = WatchLook.badgeEdge))
        SkipButton(model.skipper, playback, Modifier.align(Alignment.BottomEnd).padding(end = WatchLook.badgeEdge, bottom = WatchLook.nav))
        JumpAhead(model, aheads, playback, Modifier.align(Alignment.BottomEnd).padding(end = WatchLook.badgeEdge, bottom = if (controls) WatchLook.nav else WatchLook.badgeRise))
        if (!video.live && length > 0) SeekLine(playback, length, model.skipper?.marks.orEmpty(), chapters, controls, { scrub }, { scrub = it; controls = true; touched++ }, { moved -> if (moved) scrub?.let(playback::seekTo); scrub = null })
    }
}

/** A phone turned on its side while a video is open shows it in full screen, and turned back shows the page again. Where the phone does not turn by itself, nothing happens. */
@Composable private fun TurnsFull(model: WatchModel) {
    val context = LocalContext.current; val shape = LocalConfiguration.current; val lying = shape.smallestScreenWidthDp < WIDE_SCREEN && shape.orientation == Configuration.ORIENTATION_LANDSCAPE
    val was = remember { booleanArrayOf(lying) }
    LaunchedEffect(lying) { if (lying && !was[0] && model.open && !model.full && model.video != null && model.playback.state.videoAspectRatio >= 1f) { model.full = true; model.turned = true }; was[0] = lying }
    if (model.full) DisposableEffect(model) {
        // Upright has to come after lying: the first readings may still be from before the turn.
        var lay = false
        val sense = object : OrientationEventListener(context) { override fun onOrientationChanged(degrees: Int) { if (!model.turned || degrees == ORIENTATION_UNKNOWN) return
            if (degrees in 60..120 || degrees in 240..300) lay = true else if (lay && (degrees <= UPRIGHT_WITHIN || degrees >= 360 - UPRIGHT_WITHIN)) { model.turned = false; model.full = false } } }
        if (model.turned && sense.canDetectOrientation()) sense.enable()
        onDispose { sense.disable(); model.turned = false }
    }
}
private const val WIDE_SCREEN = 600; private const val UPRIGHT_WITHIN = 20

/** What the video does while it moves in and out of its page. */
@Composable internal fun StageMoves(stage: WatchStage, model: WatchModel) {
    val motion = LocalMotionPolicy.current; val touch = LocalWatchTouch.current
    TurnsFull(model)
    LaunchedEffect(stage) { stage.moves.morph.run() }
    LaunchedEffect(model, model.open, motion) { val left = stage.leftAt; if (!model.open && left != null) stage.moves.morph.settle(false, motion, fromDrag = left) else { stage.leftAt = null; stage.moves.sheetChanged(model.open && model.video != null, motion) } }
    LaunchedEffect(stage) { snapshotFlow { stage.at < HERE }.collect { if (it) stage.leftAt = null } }
    // Once its page is full, the way back is into the bar; a tap that opened no video leaves nothing behind.
    LaunchedEffect(stage, touch) { snapshotFlow { touch.from != null && (stage.at >= SETTLED || !model.open && stage.at < HERE) }.collect { if (it) touch.from = null } }
}
