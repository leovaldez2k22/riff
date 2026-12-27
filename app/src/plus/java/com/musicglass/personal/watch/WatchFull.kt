package com.musicglass.personal.watch

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import com.musicglass.personal.*
import android.os.SystemClock
import com.musicglass.personal.LocalControlsStay
import com.musicglass.personal.LocalWatchedMost
import kotlin.math.abs
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.CornerRadius
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.width
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.musicglass.personal.RiffShell
import com.musicglass.personal.PlaybackGateway
import com.musicglass.personal.R
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import com.musicglass.personal.LocalControlsAsked

private const val BRIGHTNESS = "brightness"
private const val LOUDER_TOLD = "louder_times"
private const val LOUDER_TELLS = 6
private const val MARK_STAYS_MS = 700L
private const val HINT_STAYS_MS = 2_600L

/**
 * The slides of full screen: brightness on the left, volume on the right, sideways through the video, and up in the
 * middle for more videos. The brightness chosen is kept for the next videos; loudness past 100 % ends with the video.
 */
internal class WatchFullSlides(private val context: Context, private val window: Window?, private val playback: PlaybackGateway, private val choices: WatchChoices, val hold: FastHold, private val live: () -> Boolean, private val listens: Boolean = false, /** Where chapters start, in milliseconds. */ private val marks: () -> List<Long> = { emptyList() }, private val onMore: (() -> Unit)?) : FullScreenSlides {
    private val prefs = context.getSharedPreferences("watch", Context.MODE_PRIVATE)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val loudest = audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 1
    private val volume = SlidVolume()
    private var kind: Slide? = null; private var refused = false; private var idle = false; private var from = 0f; private var fromMs = 0L; private var up = 0f

    /** Null while it is the phone's own. */
    var brightness by mutableStateOf(prefs.getFloat(BRIGHTNESS, -1f).takeIf { it >= 0f && choices.on(WatchSwitch.KeepLight) }); private set
    var level by mutableStateOf(0f); private set
    var placeMs by mutableLongStateOf(0L); private set
    var speed by mutableStateOf(1f); private set
    private var onLeft by mutableStateOf(true); private var way = 1f
    override val pinches get() = choices.on(WatchSwitch.Pinch)
    override val fills get() = pinches && choices.on(WatchSwitch.Fills)
    override val felt get() = choices.on(WatchSwitch.Felt)
    override val zoomMost get() = WATCH_ZOOM_MOST
    /** A video filmed all around takes every finger. */
    var round: RoundLook? = null
    /** Listen has its own setting for more than all of it. */
    private val louder get() = !listens && choices.on(WatchSwitch.Louder)
    private fun feel(cue: HapticCue) { if (felt) uiHaptic(cue) }
    var shown by mutableStateOf<Slide?>(null); private set
    var sliding by mutableStateOf(false); private set
    private val ringWay = WatchLook.flick.value * context.resources.displayMetrics.density * RING_WAY; private var heldFrom: Float? = null
    private var snap: SeekSnap? = null
    private var hint by mutableIntStateOf(0)

    fun show() = light(brightness)
    fun leave() = light(null)
    private fun light(to: Float?) { window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = to ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } } }
    private fun phoneLight() = runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }.getOrDefault(.5f).coerceIn(.01f, 1f)
    private fun loudness() = if (screenGain.value > 1f) screenGain.value else (audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0).toFloat() / loudest

    override fun move(from: Offset, by: Offset, area: Size): Boolean {
        round?.let { it.moves(from, by); return true }
        if (refused) return false
        if (idle) return true
        if (!sliding) {
            // Along the upper and the lower edge a finger wants the phone's own bars, or to leave Riff.
            val edge = WatchLook.touch.value * context.resources.displayMetrics.density
            if (abs(by.y) > abs(by.x) && (from.y < edge || from.y > area.height - edge)) { idle = true; return true }
            kind = slideOf(from.x, by.x, by.y, area.width, live() || playback.state.durationMs <= 0, SIDES[choices.pick(WatchPick.SlideLeft)], SIDES[choices.pick(WatchPick.SlideRight)]).also { if (it == null || it == Slide.Speed && live() || it == Slide.More && onMore == null || it == Slide.Leave && choices.on(WatchSwitch.DownLeaves) || it == Slide.Place && !choices.on(WatchSwitch.Across)) { refused = true; return false } }
            sliding = true; shown = kind; up = 0f; onLeft = from.x < area.width / 2; way = SLIDES_FAR[choices.pick(WatchPick.SlideFar)]
            when (kind) { Slide.Brightness -> this.from = brightness ?: phoneLight(); Slide.Volume -> { volume.begin(loudness(), SystemClock.uptimeMillis()); level = volume.level }; Slide.Place -> { fromMs = playback.positionMs; placeMs = fromMs; snap = SeekSnap(fromMs, (minOf(ACROSS_MS, playback.state.durationMs) * SNAP_PART).toLong(), marks()) }; Slide.Speed -> { this.from = playback.state.speed; speed = this.from; hold.leaves() }; else -> Unit }
        }
        up = -by.y / area.height.coerceAtLeast(1f) * if (kind == Slide.More) 1f else way
        when (kind) {
            Slide.Brightness -> (slidBrightness(this.from, up) ?: if (choices.on(WatchSwitch.AutoLight)) null else DIMMEST).let { to -> if ((to == null) != (brightness == null)) feel(HapticCue.Selection); brightness = to; light(to) }
            Slide.Volume -> { val before = level; level = volume.move(up).let { if (louder) it else it.coerceAtMost(1f) }; if (level != before && (level > 1f || before > 1f || level == 1f)) feel(if (level == 1f && before < 1f) HapticCue.Threshold else HapticCue.Selection); sound(level) }
            Slide.Place -> placeMs = slidPlace(fromMs, by.x / area.width.coerceAtLeast(1f), playback.state.durationMs).let { to -> snap?.place(to) { feel(HapticCue.Threshold) } ?: to }
            Slide.Speed -> slidSpeed(this.from, up).let { if (listens) playbackSpeedStep(it) else it }.let { to -> if (to != speed) { speed = to; feel(HapticCue.Selection); playback.setPlaybackSpeed(to) } }
            else -> Unit
        }
        return true
    }
    private fun sound(to: Float) {
        screenGain.value = to.coerceAtLeast(1f)
        val step = (to.coerceAtMost(1f) * loudest).roundToInt()
        if (audio != null && audio.getStreamVolume(AudioManager.STREAM_MUSIC) != step) runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0) }
    }
    override fun end(cancelled: Boolean) {
        round?.let { it.ends(); return }
        when (kind) {
            Slide.Brightness -> prefs.edit().putFloat(BRIGHTNESS, brightness ?: -1f).apply()
            Slide.Volume -> if (volume.end(SystemClock.uptimeMillis()) && louder) { val told = prefs.getInt(LOUDER_TOLD, 0); if (told < LOUDER_TELLS) { prefs.edit().putInt(LOUDER_TOLD, told + 1).apply(); hint++ } }
            Slide.Speed -> if (!listens) { choices.keptSpeed = speed; PlaybackModes.watchSpeed = speed }
            Slide.Place -> if (!cancelled && snap?.held != true) { feel(HapticCue.Skip); playback.seekTo(placeMs) }
            Slide.More -> if (!cancelled && up > MORE_AT) { uiHaptic(); onMore?.invoke() }
            else -> Unit
        }
        kind = null; refused = false; idle = false; sliding = false
    }
    override fun hold(on: Boolean) { heldFrom = null; if (on && !live() && playback.state.playing && choices.on(WatchSwitch.HoldsFast)) { hold.press(); feel(HapticCue.Threshold) } else if (!on) hold.lift() }
    override fun held(by: Offset) = hold.moved((by.y - (heldFrom ?: by.y.also { heldFrom = it })) / ringWay)

    @Composable override fun BoxScope.Marks(bare: Boolean) {
        val motion = LocalMotionPolicy.current
        LaunchedEffect(sliding, shown) { if (!sliding && shown != null) { delay(MARK_STAYS_MS); shown = null } }
        LaunchedEffect(hint) { if (hint > 0) { delay(HINT_STAYS_MS); hint = 0 } }
        val fade = fadeIn(GlassMotion.timed(GlassMotion.pressMs, motion)); val away = fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion))
        // Across from the finger, whose hand would lie over it.
        val side = Modifier.align(if (onLeft) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = WatchLook.levelIn)
        AnimatedVisibility(shown == Slide.Brightness, side, enter = fade, exit = away) {
            val at = brightness; Level(WatchSigns.Sun, at ?: 1f, if (at == null) string(R.string.watch_auto) else percent(at), WatchLook.sun, WatchLook.sunLow, if (at == null) .28f else 1f, "watch_brightness") }
        AnimatedVisibility(shown == Slide.Volume, side, enter = fade, exit = away) {
            val past = level > 1f; Level(WatchSigns.Loud, if (past) level - 1f else level, percent(level), if (past) WatchLook.loud else WatchLook.sound, if (past) WatchLook.loudLow else WatchLook.soundLow, 1f, "watch_volume") }
        AnimatedVisibility(shown == Slide.Speed, side, enter = fade, exit = away) { Pill(speedWords((speed * 100).roundToInt()), "", "watch_speed") }
        AnimatedVisibility(shown == Slide.Place, Modifier.align(Alignment.Center), enter = fade, exit = away) {
            val by = ((placeMs - fromMs) / 1000).toInt()
            Pill(clock((placeMs / 1000).toInt()), (if (by < 0) "−" else "+") + clock(kotlin.math.abs(by)), "watch_place") }
        AnimatedVisibility(hint > 0, Modifier.align(Alignment.BottomCenter).padding(bottom = WatchLook.under * 3), enter = fade, exit = away) { Pill(string(R.string.watch_louder), "", "watch_louder") }
        if (bare) FastPill(hold, if (listens) listenFast(choices) else choices.pick(WatchPick.Fast), "watch_fast", Modifier.align(Alignment.TopCenter))
    }
    private fun percent(part: Float) = "${(part * 100).roundToInt()}%"
}
/** How much a slide over the whole height changes, for a short, a middle and a long way. */
private val SLIDES_FAR = listOf(2.4f, 1.7f, 1.1f)
/** A picture can be pulled much larger than in Listen: to look at something small. */
private const val WATCH_ZOOM_MOST = 8f
/** Part of the height a slide up in the middle has to go. */
private const val MORE_AT = .1f

@Composable private fun Pill(words: String, more: String, tag: String) = Row(Modifier.clip(CircleShape).background(WatchLook.badge).padding(horizontal = WatchLook.card, vertical = WatchLook.badgeRise).testTag(tag), horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
    Text(words, color = Color.White, style = WatchLook.name); if (more.isNotEmpty()) Text(more, color = fullScreenTint(), style = WatchLook.name) }

/** A round-ended glass of light: it fills from below. */
@Composable private fun Level(icon: ImageVector, part: Float, words: String, high: Color, low: Color, strength: Float, tag: String) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
    Text(words, color = Color.White, style = WatchLook.name, modifier = Modifier.clip(CircleShape).background(WatchLook.badge).padding(horizontal = WatchLook.badgeEdge, vertical = WatchLook.badgePadH).testTag(tag))
    Box(Modifier.size(WatchLook.levelWide, WatchLook.levelHigh).clip(CircleShape).background(WatchLook.badge).drawBehind {
        val top = size.height * (1f - part.coerceIn(0f, 1f)); // Round above as below, down to a drop of light.
        val tall = size.height - top; if (tall > 0f) drawRoundRect(Brush.verticalGradient(listOf(high, low), startY = top, endY = size.height), Offset(0f, top), Size(size.width, tall), CornerRadius(minOf(size.width, tall) / 2), alpha = strength) }, contentAlignment = Alignment.BottomCenter) {
        Icon(icon, null, tint = if (part > .16f && strength > .5f) WatchLook.onChosen else Color.White, modifier = Modifier.padding(bottom = WatchLook.badgeEdge).size(WatchLook.navIcon)) }
}

/** Comments under an upright video take this much of the screen. */
private const val TALK_HIGH = .62f
/** Taller than this and full screen stands upright. */
internal const val UPRIGHT = .9f

/** What a tap on a locked screen brings for a moment, the one thing there that can be touched. */
@Composable internal fun BoxScope.UnlockPill(onUnlock: () -> Unit) = Row(Modifier.align(Alignment.BottomCenter).padding(bottom = WatchLook.levelIn).clip(CircleShape).background(WatchLook.chosen).clickable(role = Role.Button) { uiHaptic(HapticCue.Confirm); onUnlock() }
    .heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.card).testTag("fs_unlock"), Arrangement.spacedBy(WatchLook.gap), Alignment.CenterVertically) {
    Icon(WatchSigns.Lock, null, tint = WatchLook.onChosen, modifier = Modifier.size(WatchLook.card)); Text(string(R.string.watch_unlock), color = WatchLook.onChosen, style = WatchLook.button) }

/** Whether something stands beside the picture: the chat of a live video, or the comments. */
internal fun talks(details: WatchDetails, video: WatchVideo) = video.live && details.chat != null || details.comments != null

/** The video over the whole screen, with its controls, Watch's slides, and more videos along the lower edge. */
@Composable internal fun WatchFull(video: WatchVideo, details: WatchDetails?, model: WatchModel, nav: WatchNav, next: List<WatchVideo>) {
    val context = LocalContext.current; val window = LocalActivity.current?.window; val playback = model.playback; val motion = LocalMotionPolicy.current
    var more by remember { mutableStateOf(false) }; var controls by remember { mutableStateOf(false) }; val locked = model.lock.on
    val slides = remember(window, playback) { WatchFullSlides(context, window, playback, model.choices, model.fast, { model.video?.live == true }, marks = { model.known?.takeIf { it.video.id == model.video?.id }?.chapters.orEmpty().map { it.startSeconds * 1000L } }) { more = true } }
    DisposableEffect(slides) { slides.show(); onDispose { slides.leave() } }
    val around = remember { RoundLook() }; val round = model.tools.round && PlaybackModes.watch; SideEffect { slides.round = if (round) around else null }; val twin = model.twin.of != null
    // The comments stand beside the picture, which makes room for them.
    var jumps by remember(video.id) { mutableIntStateOf(0) }; val jumped = remember { intArrayOf(0) }; val ahead = rememberAhead(model, jumps, playback)
    var talk by remember(video.id) { mutableStateOf(false) }; val lies = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    val upright = playback.state.videoAspectRatio < UPRIGHT && playback.state.mediaId == mediaIdOf(video.id) || model.stands && !lies
    val aside by animateDpAsState(if (talk && !upright) WatchLook.talkWide else RiffShell.none, GlassMotion.timed(GlassMotion.screenMs, motion), label = "watch full aside")
    val below by animateFloatAsState(if (talk && upright) TALK_HIGH else 0f, GlassMotion.timed(GlassMotion.screenMs, motion), label = "watch full below")
    // Nothing that takes a touch is left beside or over a locked picture.
    LaunchedEffect(locked) { if (locked) { talk = false; more = false } }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // The light of the picture, in what a picture of another shape leaves free of the screen.
        var room by remember { mutableStateOf(IntSize.Zero) }; val glow = rememberGlow(model, PlaybackModes.picture, freeBeside(room.width.toFloat(), room.height.toFloat(), playback.state.videoAspectRatio))
        Box((if (twin && !upright) Modifier.fillMaxWidth(.5f).fillMaxHeight() else Modifier.fillMaxWidth().fillMaxHeight(if (twin) .5f else 1f - below)).padding(end = aside).onSizeChanged { room = it }) {
        CompositionLocalProvider(LocalFullScreenTint provides WatchLook.accent, LocalControlsStay provides model.choices.controlsMs, LocalControlsAsked provides model.asksControls, LocalWatchedMost provides remember(details, model.choices.on(WatchSwitch.MostSeen)) { details?.let(model.choices::heatOf).orEmpty() }) { FullScreenPlayer(title = shownTitle(video.id, video.title), subtitle = video.channel, isLive = video.live, playback = remember(playback, model) { object : PlaybackGateway by playback { override fun setPlaybackSpeed(speed: Float) = model.pickSpeed(speed) } }, film = rememberFrames(model, video, if (playback.state.mediaId == mediaIdOf(video.id)) playback.state.durationMs else 0L, true), chapters = remember(details) { details?.chapters.orEmpty().map { Chapter(it.startSeconds * 1000L, it.title) } },
            onSoundOnly = { PlaybackModes.watch = false; model.full = false }, onNotice = model.notice, onClose = { model.full = false }, backSeconds = model.choices.pick(WatchPick.DoubleTap), forwardSeconds = model.choices.pick(WatchPick.DoubleTap), slides = slides, marks = model.skipper?.marks.orEmpty() + model.tools.lineMarks, upright = upright, free = model.stands, seen = !model.hands, skipMark = { total -> if (total > 0) SideEffect { if (jumped[0] != total) { jumped[0] = total; jumps++ } } else jumped[0] = 0; JumpShade(total) },
            lock = model.lock, unlock = { onUnlock -> UnlockPill(onUnlock) },
            controls = { on -> DisposableEffect(Unit) { controls = true; onDispose { controls = false } }; WatchFullControls(on, video, details, model, talk, next.firstOrNull(), { more = true }, ahead) { talk = !talk } }) { zoom -> Box(Modifier.fillMaxSize().glows(glow, aside = true)); if (round && model.full && !LocalFloats.current) RoundPicture(playback, around, Modifier.fillMaxSize()) else if (!LocalFloats.current && model.full) { if (!model.hands || lies || !turnsWide(model)) NativeSongVideo(playback, Modifier.fillMaxSize(), zoom = zoom, ground = if (glow == null) Color.Black else Color.Transparent, after = model.hands) } else if (!model.full) LeavingStill(); FirstStill(playback, video) } }
        val here = playback.state.mediaId == mediaIdOf(video.id)
        if (here && !locked) EndScreen(model, video, playback.state.durationMs, clear = !controls && !more && playback.state.playback.status != PlaybackStatus.Ended)
        if (model.choices.on(WatchSwitch.Facts)) WatchFacts(playback, video.id, Modifier.align(Alignment.TopStart).padding(top = WatchLook.nav, start = WatchLook.levelIn))
        if (!locked) SkipButton(model.skipper, playback, Modifier.align(Alignment.BottomEnd).padding(end = WatchLook.levelIn, bottom = WatchLook.levelHigh))
        if (!locked) { JumpBackPill(model, Modifier.align(Alignment.BottomStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(start = WatchLook.edge, bottom = if (controls) WatchLook.levelHigh else WatchLook.levelIn))
            ToolBar(model, Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(top = if (controls) WatchLook.nav else WatchLook.gap)) }
        // With the controls up it stands among them ([LinePanes]). Without them it is as low as the line, above the corner "Hide" may have.
        if (!locked && !controls) JumpAhead(ahead, playback, Modifier.align(Alignment.BottomEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(end = WatchLook.edge, bottom = WatchLook.levelIn))
        }
        if (twin && !locked) TwinPicture(model, (if (upright) Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.5f) else Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(.5f)))
        if (!locked && playback.state.mediaId == mediaIdOf(video.id) && playback.state.playback.status == PlaybackStatus.Ended) Coming(model)
        if (talk) BackHandler { talk = false }
        if (details != null && talks(details, video)) AnimatedVisibility(talk, Modifier.align(if (upright) Alignment.BottomCenter else Alignment.CenterEnd), enter = if (upright) slideInVertically(GlassMotion.timed(GlassMotion.screenMs, motion)) { it } else slideInHorizontally(GlassMotion.timed(GlassMotion.screenMs, motion)) { it }, exit = if (upright) slideOutVertically(GlassMotion.exit(GlassMotion.screenMs, motion)) { it } else slideOutHorizontally(GlassMotion.exit(GlassMotion.screenMs, motion)) { it }) {
            Box((if (upright) Modifier.fillMaxWidth().fillMaxHeight(TALK_HIGH) else Modifier.width(WatchLook.talkWide).fillMaxHeight()).background(WatchLook.ground).blockTouchesBelow().imePadding().testTag("watch_full_talk")) { if (video.live && details.chat != null) WatchChat(rememberChat(details.chat, model, details.channel?.id ?: video.channelId, video.id), model, nav, Modifier, video.views) { talk = false } else details.comments?.let { WatchTalk(it, model, nav, Modifier, details) { talk = false } } } }
        if (more) { BackHandler { more = false }
            Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = string(R.string.close)) { more = false }.testTag("watch_more_scrim")) }
        AnimatedVisibility(more && next.isNotEmpty(), Modifier.align(Alignment.BottomCenter), enter = if (motion.reduced) fadeIn() else fadeIn() + slideInVertically(GlassMotion.timed(GlassMotion.screenMs, motion)) { it },
            exit = if (motion.reduced) fadeOut() else fadeOut() + slideOutVertically(GlassMotion.exit(GlassMotion.screenMs, motion)) { it }) {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent, .35f to Color.Black.copy(alpha = .86f), 1f to Color.Black)).padding(top = WatchLook.under * 2, bottom = WatchLook.badgeEdge).testTag("watch_more_videos")) {
                Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { FadingLine(shownTitle(video.id, video.title), WatchLook.page); if (video.channel.isNotBlank()) Text(video.channel, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.close), "watch_more_close") { more = false }, contentAlignment = Alignment.Center) { Icon(WatchSigns.Close, null, tint = Color.White) } }
                LazyRow(contentPadding = PaddingValues(horizontal = WatchLook.edge), horizontalArrangement = Arrangement.spacedBy(WatchLook.badgeEdge)) { items(next, { it.id }) { WatchContinueCard(it, { chosen -> more = false; model.play(chosen) }, {}) } }
            }
        }
    }
}
