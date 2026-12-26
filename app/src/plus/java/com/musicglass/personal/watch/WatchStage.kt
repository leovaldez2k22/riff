package com.musicglass.personal.watch

import androidx.compose.foundation.layout.BoxScope
import com.musicglass.personal.EpisodeFilm
import kotlinx.coroutines.flow.collectLatest
import com.musicglass.personal.*
import androidx.compose.foundation.layout.safeDrawing
import com.musicglass.personal.quickTaps
import com.musicglass.personal.TapCount
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalViewConfiguration
import com.musicglass.personal.VideoQuality
import com.musicglass.personal.ownServer
import com.musicglass.personal.playbackSpeedLabel
import com.musicglass.personal.FullScreenAudioControls
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.activity.compose.LocalActivity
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
import androidx.compose.ui.graphics.drawscope.translate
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
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The one video of Watch: shrunk to the bar, over its page, or on its way between the two under a finger. */
@Stable internal class WatchStage(at: MiniCorner = MiniCorner.BottomEnd, private val onCorner: (MiniCorner) -> Unit = {}) {
    val moves = PlayerPresentationState()
    /** 0 in the bar, 1 on its page. */
    val at: Float get() = moves.morph.position.value
    /** How far the tabs have gone down, 0 to 1; the shrunk video sinks into their place. */
    var folded by mutableStateOf<() -> Float>({ 0f })
    /** The corner the shrunk video stays in, and how far from there a finger, or the way back, has it (owner, 25 December). */
    var corner by mutableStateOf(at); private set
    var shift by mutableStateOf(Offset.Zero)
    /** From here on it belongs to [to], [left] away from it. */
    fun stays(to: MiniCorner, left: Offset) { if (to != corner) { corner = to; onCorner(to) }; shift = left }
    /** Where the picture stands once nothing moves, and the screen it stands on; for the window over other apps, which waits for it to change. */
    var stands by mutableStateOf<() -> Pair<Rect, Size>?>({ null })
    /** The picture pulled up on its page: at 1 letting go opens full screen. */
    var pulled by mutableFloatStateOf(0f)
    /** The way to full screen: 0 on its page, 1 over the whole screen, and in between ([Widens], [PullsWide]). */
    var wide by mutableFloatStateOf(0f)
    /** Which way the picture turns on that way: 1 to the right, -1 to the left, 0 not at all. */
    var quarter by mutableIntStateOf(0)
    /** How far the picture was pulled larger in full screen; 0 is as it opens. */
    var grown by mutableFloatStateOf(0f)
    /** A finger's whole way for that: as far as the page has to go. */
    var wideReach: () -> Float = { 1f }
    /** How large the back gesture left the page; it shrinks on from there. */
    var leftAt by mutableStateOf<Float?>(null)
    /** The finger's whole way between bar and page, as Listen's player counts it. */
    var reach: () -> Int = { 1 }
}

/** The page grows out of [now], with its corners. */
private class StageShape(private val now: Rect, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rounded(RoundRect(now, CornerRadius(corner)))
}
/** The picture never takes more of a wide screen's height than this. */
private const val PICTURE_MOST = .6f
/** On a tablet lying down what comes next stands beside the picture, which may then be higher. */
private const val SIDE_PART = .34f; private const val PICTURE_BESIDE = .74f
/** How much the back gesture shrinks the page before it is let go, and how much pulling up enlarges the picture. */
internal const val BACK_SHRINKS = .16f; private const val PULL_GROWS = .07f
internal const val HERE = .001f; internal const val SETTLED = .999f

/** What a finger that moves up or down does to the video. */
private enum class Pull { Shrinks, Lifts }
/**
 * Pulls the video by its picture: down shrinks its page into the corner, up opens full screen. What it is stays decided
 * from the first move to the last. The shrunk video is carried instead ([carriesVideo]).
 */
@Composable internal fun Modifier.pullsVideo(stage: WatchStage, model: WatchModel): Modifier {
    val motion = LocalMotionPolicy.current; val scope = rememberCoroutineScope(); val touch = LocalWatchTouch.current
    return pointerInput(stage, model, motion) {
        var pull: Pull? = null; var up = 0f
        fun end(cancelled: Boolean) { val was = pull ?: return; pull = null; when (was) {
            Pull.Shrinks -> stage.moves.releaseFull(0f, model.open, motion, stage.reach()) { model.open = false }
            Pull.Lifts -> { if (!cancelled && up > WatchLook.flick.toPx()) { uiHaptic(HapticCue.PlayerOpen); model.full = true }; scope.launch { animate(stage.pulled, 0f, animationSpec = GlassMotion.settle(motion)) { value, _ -> stage.pulled = value } } } } }
        detectVerticalDragGestures(onDragStart = { pull = null; up = 0f }, onDragEnd = { end(false) }, onDragCancel = { end(true) }) { change, by ->
            val now = pull ?: (if (by < 0 && stage.at >= SETTLED) Pull.Lifts else Pull.Shrinks).also { pull = it; if (it != Pull.Lifts) touch.from = null }
            when (now) {
                Pull.Shrinks -> stage.moves.dragFull(by, change.uptimeMillis, stage.reach())
                Pull.Lifts -> if (model.choices.on(WatchSwitch.UpOpens)) { up = (up - by).coerceAtLeast(0f); stage.pulled = (up / (WatchLook.flick.toPx() * 2)).coerceAtMost(1f) } }
            change.consume() } }
}

/**
 * The video over everything else of Watch. One picture serves the page and the bar, so it never starts anew between them:
 * it grows out of the still that was tapped or out of the bar, and goes back into the bar under the finger.
 */
@Composable internal fun WatchPlayer(stage: WatchStage, model: WatchModel, nav: WatchNav, back: PredictiveBackState, hidden: Boolean, onMenu: (WatchVideo) -> Unit) {
    val video = model.video ?: return; val touch = LocalWatchTouch.current; val density = LocalDensity.current; val rightToLeft = LocalLayoutDirection.current == LayoutDirection.Rtl
    val bars = WindowInsets.navigationBars.getBottom(density).toFloat(); val under = WindowInsets.safeDrawing.getTop(density).toFloat()
    val there by remember(model, stage) { derivedStateOf { model.open || stage.at > HERE } }; val waits = model.shortPlays && nav.onShorts
    val playing by remember(model) { derivedStateOf { model.playback.state.watch && model.playback.state.playing } }; KeepScreenOn(playing && PlaybackModes.watch)
    // Shorts have the whole screen: a video that waits for them comes back to the bar afterwards.
    if (waits && !there) return
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The picture begins at the very top, behind the camera.
        val wide = constraints.maxWidth.toFloat(); val high = constraints.maxHeight.toFloat(); val side = if (model.choices.on(WatchSwitch.TwoPanes) && maxWidth >= WatchLook.twoWide && maxHeight >= WatchLook.twoHigh && maxWidth > maxHeight) wide * SIDE_PART else 0f; val room = wide - side
        val across = minOf(room, high * (if (side > 0) PICTURE_BESIDE else PICTURE_MOST) * WIDE)
        val full = Rect(Offset((room - across) / 2, 0f), Size(across, across / WIDE)); val all = Rect(0f, 0f, wide, high)
        fun corner(of: MiniCorner): Rect = with(density) { val card = Size(WatchLook.miniWide.toPx(), WatchLook.mini.toPx()); val edge = maxOf(WatchLook.gap.toPx(), (wide - WatchLook.barMost.toPx()) / 2)
            cornerPlace(of, wide, high, card, edge, under + (WatchLook.bar + WatchLook.gap).toPx(), bars + WatchLook.gap.toPx() + (WatchLook.navRise + WatchLook.nav).toPx() * (1f - stage.folded()), rightToLeft) }
        val across360 = (LocalPictureLook.current?.quarters ?: 0) % 2 != 0; val ratio by remember(model, video.id, across360) { derivedStateOf { model.playback.state.let { if (it.mediaId == mediaIdOf(video.id)) it.videoAspectRatio.coerceIn(.3f, 4f) else WIDE }.let { if (across360) 1f / it else it } } }
        // A phone that has turned already shows the picture as it lies.
        fun quarter() = if (high > wide) stage.quarter else 0
        fun wideScale(box: Size) = widePlace(box, all.size, ratio, quarter() != 0).let { it.scale * if (stage.grown > 0f) stage.grown else fillsBy(it, model) }
        fun bar(): Rect = corner(stage.corner).translate(stage.shift)
        fun seat(): Rect = touch.from?.takeIf { model.open || stage.at > HERE } ?: bar()
        fun at() = minOf(stage.at * (1f - if (model.open) back.progress.value * BACK_SHRINKS else 0f), stage.leftAt ?: 1f)
        SideEffect { stage.wideReach = { (high - full.bottom).coerceAtLeast(high * .3f) }; stage.reach = { ((seat().top - full.top).coerceAtLeast(high * .3f) / .55f).toInt() }; stage.stands = { (if (model.full) all else if (model.open) full else corner(stage.corner)) to all.size } }
        if (there) Box(Modifier.fillMaxSize().graphicsLayer { val m = at(); if (m < 1f) { val from = touch.from?.takeIf { model.open } ?: bar(); shape = StageShape(between(from, all, m), lerp(WatchLook.miniPictureCorner.toPx(), 0f, m)); clip = true; alpha = motionRamp(m, 0f, .2f) } }
            .blockTouchesBelow().testTag("watch_video").semantics { paneTitle = video.title }) {
            WatchVideoPage(model, nav, with(density) { full.bottom.toDp() }, with(density) { side.toDp() }, if (side > 0) null else rememberPullsWide(stage, model), 
                // Moved only as it is drawn: the list in it measures the finger that pulls it, which has to be done on something that stands.
                Modifier.graphicsLayer { alpha = 1f - motionRamp(stage.wide, .2f, 1f) }.drawWithContent { translate(top = stage.wide * stage.wideReach()) { this@drawWithContent.drawContent() } }, Modifier.graphicsLayer { val m = at(); translationY = lerp(seat().bottom, full.bottom, m) - full.bottom; alpha = motionRamp(m, .35f, .95f) }, { model.options = WatchOption.All }, onMenu) }
        WatchPicture(video, model, stage, there, { model.options = it }, Modifier.offset { IntOffset(full.left.roundToInt(), full.top.roundToInt()) }.size(with(density) { full.width.toDp() }, with(density) { full.height.toDp() })
            .drawWithContent { if (there || !hidden) drawContent() }.graphicsLayer {
                val m = at(); val seat = seat(); val part = lerp(seat.width / size.width, 1f, m); val grown = part * (1f + stage.pulled * PULL_GROWS); val w = stage.wide
                // From wherever it stands it goes to the middle of the screen, around its own middle.
                val large = if (w > 0f) lerp(grown, wideScale(size), w) else grown; scaleX = large; scaleY = large; rotationZ = 90f * quarter() * w
                translationX = lerp(lerp(seat.left, full.left, m) + part * size.width / 2, wide / 2, w) - full.left - size.width / 2; translationY = lerp(lerp(seat.top, full.top, m) + part * size.height / 2, high / 2, w) - full.top - size.height / 2
                if (m < 1f) { shape = RoundedCornerShape(lerp(WatchLook.miniPictureCorner.toPx(), 0f, m) / part); clip = true } })
        if (!hidden) MiniParts(video, model, stage, ::corner, Modifier.offset { val seat = bar(); IntOffset(seat.left.roundToInt(), seat.top.roundToInt()) }.size(WatchLook.miniWide, WatchLook.mini).graphicsLayer { alpha = 1f - motionRamp(stage.at, 0f, .3f) })
    }
}

private const val BEGINS_MS = 600L; private const val SKIP_SHOWS_MS = 1_100L

/**
 * The picture with its controls. One tap shows or hides them, also while it is paused; a double tap at the sides skips,
 * and holding plays faster. Pulled up it opens in full screen, pulled down it shrinks into the bar, where a tap opens it.
 */
@Composable private fun WatchPicture(video: WatchVideo, model: WatchModel, stage: WatchStage, there: Boolean, onOptions: (WatchOption) -> Unit, modifier: Modifier) {
    val playback = model.playback; val motion = LocalMotionPolicy.current; val touch = LocalWatchTouch.current
    val mine by remember(playback, video.id) { derivedStateOf { playback.state.mediaId == mediaIdOf(video.id) } }
    val wants by remember(playback, video.id) { derivedStateOf { mine && playback.state.wantsPlayback } }
    val status by remember(playback) { derivedStateOf { playback.state.playback.status } }
    // Until the video itself plays, the player still holds what played before it.
    val length by remember(playback, video.id) { derivedStateOf { if (playback.state.mediaId == mediaIdOf(video.id)) playback.state.durationMs else 0L } }
    val waiting = model.starting || (mine && wants && status in setOf(PlaybackStatus.Resolving, PlaybackStatus.Buffering, PlaybackStatus.Recovering))
    val ended = mine && status == PlaybackStatus.Ended; val still = ended || !wants && !waiting
    var controls by remember(video.id) { mutableStateOf(false) }; var touched by remember { mutableIntStateOf(0) }
    // Where the finger is on the line is read only by what shows it; the controls ask no more than whether one is there.
    val scrubs = remember(video.id) { mutableStateOf<Long?>(null) }; var scrub by scrubs; val scrubbing by remember(scrubs) { derivedStateOf { scrubs.value != null } }
    // Stopping brings the controls up; from then on a tap puts them away, as it does while the video plays.
    // A video that is about to begin is still for a moment too: that is not stopping.
    // Once it is over they stay, to begin it again: also after the card with the next video was put away.
    LaunchedEffect(video.id, still, ended && model.coming == null) { if (still) { if (!mine || length == 0L) delay(BEGINS_MS); controls = true } }
    var picking by remember { mutableStateOf(false) }
    LaunchedEffect(controls, wants, ended, scrubbing, picking, model.options) { if (controls && wants && !ended && !scrubbing && !picking && model.options == null) snapshotFlow { touched }.collectLatest { model.choices.controlsMs?.let { delay(it); controls = false } } }
    val step = model.choices.pick(WatchPick.DoubleTap) * 1000L; var skipped by remember(video.id) { mutableStateOf(0L) }; var skips by remember(video.id) { mutableIntStateOf(0) }
    // Skips one after another are counted together, as long as the mark of the last one stands.
    LaunchedEffect(skips) { if (skips > 0) { delay(SKIP_SHOWS_MS); skipped = 0 } }
    var aheads by remember(video.id) { mutableIntStateOf(0) }; val ahead = rememberAhead(model, aheads, playback)
    fun skip(by: Long) { skipped = if (skipped > 0 == by > 0) skipped + by else by; skips++; if (by > 0) aheads++; uiHaptic(if (by > 0) HapticCue.Skip else HapticCue.SkipBack); playback.seekTo((playback.positionMs + by).coerceIn(0, (length - 500).coerceAtLeast(0))) }
    val wait = LocalViewConfiguration.current.doubleTapTimeoutMillis; val taps = remember(video.id) { TapCount(wait) }; val before = remember(video.id) { booleanArrayOf(false) }
    fun sideOf(at: Offset, area: IntSize) = if (at.x < area.width / 3f) -1 else if (at.x > area.width * 2 / 3f) 1 else 0
    // While a skip stands on the picture, each single tap on that half of it goes further (owner, 25 December 2026).
    fun goesFurther(at: Offset, area: IntSize) = skipped != 0L && (at.x > area.width / 2f) == (skipped > 0)
    val hold = model.fast; val film = rememberFrames(model, video, length, controls); val chapters = model.known?.takeIf { it.video.id == video.id }?.chapters.orEmpty(); val heat = remember(model.known, video.id, model.choices.on(WatchSwitch.MostSeen)) { model.known?.takeIf { it.video.id == video.id }?.let(model.choices::heatOf).orEmpty() }
    val came = pictureCame(playback, mediaIdOf(video.id), mine && PlaybackModes.picture)
    val gestures = Modifier.locksFast(hold).pullsVideo(stage, model).pointerInput(video.id, length, step, model.open) {
        if (!model.open) detectTapGestures { uiHaptic(HapticCue.PlayerOpen); touch.from = null; model.open = true }
        else quickTaps(taps, chains = ::goesFurther, onHold = { if (!video.live && playback.state.playing && model.choices.on(WatchSwitch.HoldsFast)) { hold.press(); controls = false; uiHaptic(HapticCue.Threshold) } }) { at, area, count ->
            // The controls answer at once; a second tap takes that back and does what two taps do.
            val side = sideOf(at, area); if (goesFurther(at, area)) skip(if (skipped > 0) step else -step) else if (count == 2) { controls = before[0]; if (!video.live) { if (side == 0) playback.toggle() else skip(side * step) } }
            else { before[0] = controls; controls = !controls; touched++ } } }
    Box(modifier.background(Color.Black).testTag("watch_picture").then(gestures)) {
        if (mine && PlaybackModes.watch && !LocalFloats.current && (!model.full || model.hands)) key(model.retaken) { NativeSongVideo(playback, Modifier.fillMaxSize(), words = there, blends = true) }
        // One surface serves the bar and the page, so the picture goes on moving both ways. Where that surface is new, as after
        // Shorts or a while of sound alone, the video's still stands until it has a picture, also while the bar grows into the page.
        val bare = pictureBare(playback); if (!came || bare && !model.full) WatchStill(video.id, Modifier.fillMaxSize())
        if (!there) return@Box
        // On the way to full screen, too, only the picture is seen.
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - motionRamp(stage.wide, 0f, .15f) }) {
        // On the way to the bar only the picture is left.
        val settled by remember(stage) { derivedStateOf { stage.at >= SETTLED } }
        if (settled && mine && !model.full) EndScreen(model, video, length, clear = !controls && !ended && !scrubbing)
        AnimatedVisibility(controls && settled && !(ended && model.coming != null), enter = fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)), exit = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))) {
            WordsRise(WatchLook.wordsOver)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .38f))) {
                // Two halves, so that nothing stands in the middle, where many phones have their camera.
                Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(top = WatchLook.badgePadV)) { Row(Modifier.weight(1f), Arrangement.SpaceEvenly) {
                    Over(WatchSigns.Down, string(R.string.watch_shrink), "watch_shrink", Modifier) { touch.from = null; model.open = false }
                    if (video.live) WatchTapeAction(video, model) { icon, words, tag, onClick -> Over(icon, words, "watch_over_$tag", Modifier) { touched++; onClick() } }
                    if (!video.live && !video.upcoming) WatchKeepAction(video, model) { icon, words, tag, onClick -> Over(icon, words, "watch_over_$tag", Modifier) { touched++; onClick() } }
                    if (!video.live && !ownServer(video.id)) AutoplaySwitch(model.choices.on(WatchSwitch.Autoplay), "watch_autoplay") { touched++; model.choices.set(WatchSwitch.Autoplay, it); model.notice(string(if (it) R.string.watch_autoplay_on else R.string.watch_autoplay_off)) } }
                Row(Modifier.weight(1f), Arrangement.SpaceEvenly) {
                    FullScreenAudioControls(model.notice, { playback.state.playing }, onInteraction = { touched++ }, onPickerOpenChange = { picking = it }, brief = true, sign = WatchSigns.Cast, ground = Modifier.clip(CircleShape))
                    Over(if (PlaybackModes.captions) WatchSigns.WordsOn else WatchSigns.Words, string(R.string.fs_captions), "watch_captions", Modifier) { touched++; PlaybackModes.captions = !PlaybackModes.captions }
                    Over(WatchSigns.Gear, string(R.string.watch_options), "watch_options", Modifier) { onOptions(WatchOption.All) }
                    Over(WatchSigns.Close, string(R.string.watch_hide_controls), "watch_hide_controls", Modifier) { controls = false } } }
                if (!scrubbing) PlayRow(model, Modifier.align(Alignment.Center).fillMaxWidth(), WatchLook.bigPlay, null, { touched++ }, if (video.live || length == 0L) null else { seconds -> uiHaptic(if (seconds > 0) HapticCue.Skip else HapticCue.SkipBack); playback.seekTo((playback.positionMs + seconds * 1000L).coerceIn(0, (length - 500).coerceAtLeast(0))) }) { size -> if (waiting) Box(size) else Box(size.overPicture().clickable(role = Role.Button) {
                    touched++; uiHaptic(if (wants) HapticCue.Pause else HapticCue.Play); if (ended) playback.again() else if (!mine) model.play(video) else playback.toggle() }.testTag("watch_play"), contentAlignment = Alignment.Center) {
                    Icon(if (ended) WatchSigns.Again else if (wants) WatchSigns.Pause else WatchSigns.Play, string(if (ended) R.string.watch_replay else if (wants) R.string.pause else R.string.play), tint = Color.White, modifier = Modifier.size(WatchLook.bigPlayIcon)) } }
                if (scrubbing) Scrubbed(scrubs, film, length, chapters)
                if (!scrubbing) Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = WatchLook.edge, end = WatchLook.edge - WatchLook.gap, bottom = WatchLook.badgePadH), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f)) { if (video.live) LivePane() else if (length > 0) TimePane({ playback.positionMs }, length, chapters, Modifier, "watch_clock", model.skipper?.takeIf { model.choices.on(WatchSwitch.PartsLength) }?.lengthWithout(length)) { uiHaptic(); model.asksParts = true } }
                    if (!ownServer(video.id)) LaunchedEffect(video.id) { model.learnSizes(video) }
                    LinePanes(ahead, playback, {
                    if (!video.live) { val speed by remember(playback) { derivedStateOf { playback.state.speed } }; WordPane(playbackSpeedLabel(speed), string(R.string.playback_speed), "watch_speed_pane") { uiHaptic(); onOptions(WatchOption.Speed) } }
                    if (!ownServer(video.id)) { val now = model.qualityNow(video, PlaybackModes.quality)
                        // A video on the phone has only itself.
                        if (model.qualities(video)?.isEmpty() != true) WordPane(if (now == VideoQuality.Auto) string(now.labelRes) else "${now.maxHeight}", string(R.string.fs_quality), "watch_quality_pane") { uiHaptic(); onOptions(WatchOption.Quality) } }
                    }) { Box(Modifier.size(WatchLook.touch).clickable(role = Role.Button) { uiHaptic(); model.full = true }.testTag("watch_full"), contentAlignment = Alignment.Center) { Box(Modifier.size(WatchLook.chip).overPicture().testTag("watch_full:seen"), contentAlignment = Alignment.Center) { Icon(WatchSigns.Wide, string(R.string.watch_full_screen), tint = Color.White, modifier = Modifier.size(WatchLook.roundIcon)) } } } }
            }
        }
        if (ended) Coming(model)
        JumpShade((skipped / 1000).toInt())
        if (model.failed) Text(string(R.string.watch_could_not_play), color = Color.White, style = WatchLook.small, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = WatchLook.touch).padding(top = WatchLook.bigPlay * 2).testTag("watch_failed"))
        if (waiting) CircularProgressIndicator(Modifier.align(Alignment.Center).size(WatchLook.bigPlayIcon), color = Color.White, strokeWidth = WatchLook.line)
        if (!controls) FastPill(hold, model.choices.pick(WatchPick.Fast), "watch_fast", Modifier.align(Alignment.TopCenter))
        if (mine && model.choices.on(WatchSwitch.Facts)) WatchFacts(playback, video.id, Modifier.align(Alignment.TopStart).padding(top = WatchLook.touch, start = WatchLook.badgeEdge))
        // Below the buttons that may stand over the picture, for it reaches as high as they do.
        val said = if (video.live) emptyList() else rememberSaidMarks(video, length, model)
        if (!video.live && length > 0) SeekLine(playback, length, model.skipper?.marks.orEmpty() + said + model.tools.lineMarks, chapters, heat, controls, { scrub }, { scrub = it; controls = true; touched++ }, { moved -> if (moved) scrub?.let(playback::seekTo); scrub = null })
        // Over the last seconds "Hide" may have this corner: then both stand a step higher.
        val ends by remember(playback, video.id) { derivedStateOf { !controls && mine && model.endsHidden != video.id && WatchEndings.of(video.id)?.over(playback.positionMs)?.isNotEmpty() == true } }
        SkipButton(model.skipper, playback, Modifier.align(Alignment.BottomEnd).padding(end = WatchLook.badgeEdge, bottom = if (ends && ahead.to != null) WatchLook.nav + WatchLook.touch else WatchLook.nav))
        JumpBackPill(model, Modifier.align(Alignment.BottomStart).padding(start = WatchLook.badgeEdge, bottom = if (controls) WatchLook.nav else WatchLook.badgeRise))
        if (model.tools.round && !controls) Text("360°", color = Color.White, style = WatchLook.length, modifier = Modifier.align(Alignment.TopEnd).padding(top = WatchLook.touch, end = WatchLook.badgeEdge).clip(CircleShape).background(WatchLook.badge).clickable(role = Role.Button) { uiHaptic(); model.full = true }.padding(horizontal = WatchLook.badgeEdge, vertical = WatchLook.badgePadH).testTag("watch_round_open"))
        if (!controls) JumpAhead(ahead, playback, Modifier.align(Alignment.BottomEnd).padding(end = WatchLook.badgeEdge, bottom = if (ends) WatchLook.nav else WatchLook.badgeRise))
        } }
}

/** What the finger on the line passes, made anew for each of its moves without the controls around it. */
@Composable private fun BoxScope.Scrubbed(at: State<Long?>, film: EpisodeFilm?, length: Long, chapters: List<WatchChapter>) { at.value?.let { ScrubLook(film, it, length, chapters) } }

/** A phone turned on its side while a video is open shows it in full screen, and turned back shows the page again. Where the phone does not turn by itself, nothing happens. */
@Composable private fun TurnsFull(model: WatchModel) {
    val context = LocalContext.current; val shape = LocalConfiguration.current; val lying = shape.smallestScreenWidthDp < WIDE_SCREEN && shape.orientation == Configuration.ORIENTATION_LANDSCAPE
    val was = remember { booleanArrayOf(lying) }; val activity = LocalActivity.current
    LaunchedEffect(lying) { if (lying && !was[0] && model.choices.on(WatchSwitch.TurnOpens) && activity.fillsTheScreen() && model.open && !model.full && model.video != null && model.playback.state.videoAspectRatio >= 1f) { model.full = true; model.turned = true }; was[0] = lying }
    if (model.full) { if (model.turned && !model.lock.on) TurnedBack { model.turned = false; model.full = false }; DisposableEffect(model) { onDispose { model.turned = false } } }
}

/** What the video does while it moves in and out of its page. */
@Composable internal fun StageMoves(stage: WatchStage, model: WatchModel) {
    val motion = LocalMotionPolicy.current; val touch = LocalWatchTouch.current
    TurnsFull(model); Widens(stage, model); SoundLost(model); FastWhile(model.fast, model.playback, model.choices.pick(WatchPick.Fast) / 100f)
    LaunchedEffect(stage) { stage.moves.morph.run() }
    LaunchedEffect(model, model.open, motion) { val left = stage.leftAt; if (!model.open && left != null) stage.moves.morph.settle(false, motion, fromDrag = left) else { stage.leftAt = null; stage.moves.sheetChanged(model.open && model.video != null, motion) } }
    LaunchedEffect(stage) { snapshotFlow { stage.at < HERE }.collect { if (it) stage.leftAt = null } }
    // Once its page is full, the way back is into the bar; a tap that opened no video leaves nothing behind.
    LaunchedEffect(stage, touch) { snapshotFlow { touch.from != null && (stage.at >= SETTLED || !model.open && stage.at < HERE) }.collect { if (it) touch.from = null } }
}
