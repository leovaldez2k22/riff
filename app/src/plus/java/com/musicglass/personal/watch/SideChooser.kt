package com.musicglass.personal.watch

import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.GlassMotion
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.Crossfade
import com.musicglass.personal.tintFromBlue
import android.opengl.GLES20
import android.util.Log
import android.view.Surface
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalLogoGone
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Where the two halves stand, in halves of the screen's width from its middle, y upward: each icon as x, y and size, and how far the divide is pushed. */
internal class ChooserPlaces(val nx: Float, val ny: Float, val listen: FloatArray, val watch: FloatArray, val shift: Float) { fun of(side: AppSide) = if (side == AppSide.Listen) listen else watch }

/** [tall]: height by width. Upright the divide is slanted; a wide screen is split down the middle. [open] and [fill] run from 0 to 1. */
internal fun chooserPlaces(tall: Float, open: Float, fill: Float, won: AppSide?, heatListen: Float, heatWatch: Float): ChooserPlaces {
    val wide = tall < 1f; val nx = if (wide) -1f else .33f; val ny = if (wide) 0f else .944f; val k = tall / 2.167f; val size = if (wide) min(.40f, tall * .5f) else .60f * min(1f, k)
    val push = .30f * (heatWatch - heatListen); val sign = if (won == AppSide.Listen) -1f else 1f; val gone = sign * 3.1f * fill
    fun place(x: Float, y: Float, side: AppSide): FloatArray {
        val out = (1 - open) * 2.75f * (if (side == AppSide.Watch) -1f else 1f) + if (won == null || won == side) push * .5f else gone
        val warm = if (side == AppSide.Listen) heatListen else heatWatch; val at = floatArrayOf(x + nx * out, y + ny * out, size * (1 + .13f * warm - .08f * (heatListen + heatWatch - warm)))
        if (won == side) { at[0] += (0 - at[0]) * fill; at[1] += (.1f - at[1]) * fill; at[2] *= 1 + .9f * fill * fill }
        return at
    }
    return ChooserPlaces(nx, ny, if (wide) place(-.5f, .1f * tall, AppSide.Listen) else place(.12f, 1.30f * k, AppSide.Listen), if (wide) place(.5f, .1f * tall, AppSide.Watch) else place(-.12f, -.88f * k, AppSide.Watch), push + if (won == null) 0f else gone)
}
/** The half under a finger at [at] on a screen [w] by [h]. */
internal fun chooserHalf(at: Offset, w: Float, h: Float): AppSide { val x = at.x / w * 2 - 1; val y = -(at.y / h * 2 - 1) * h / w; val wide = h < w
    return if (x * (if (wide) -1f else .33f) + y * (if (wide) 0f else .944f) > 0) AppSide.Listen else AppSide.Watch }

/** Where the chooser is, written by the screen and read by the thread that draws it. */
/** [intro]: how far the intro is, in seconds; from [Intro.DONE] on this is the chooser alone. */
@Stable internal class ChooserMotion(intro: Float = Intro.DONE) {
    var intro by mutableFloatStateOf(intro)
    /** The film's first picture is up; [filmless]: this phone cannot play it. */
    var filmed by mutableStateOf(false); var filmless by mutableStateOf(false)
    /** How often the cut was drawn unseen, ahead of its time. */
    var ahead = 0
    /** The last picture of the film: how far into it, in millionths of a second, and when it is shown, by the phone's clock. */
    @Volatile var filmAt = 0L; @Volatile var filmShown = 0L
    /** Skipped before the name was there: it does not come up in the cut either. */
    var hushed by mutableStateOf(false)
    /** The film may run: the app behind it has settled, so that none of it is lost. */
    var calm by mutableStateOf(false); private var even = 0; private var stood = 0f
    /** Told of every frame while the film is ready: a row of even ones, or a while of waiting, lets it go. */
    fun settles(dt: Float) { stood += dt; even = if (dt < EVEN_S) even + 1 else 0; if (even >= EVEN_ROW || stood > SETTLES_S) calm = true }
    /** How far the film is at the moment [now]; null while it tells nothing new. */
    fun told(now: Long): Float? { val ago = (now - filmShown) / 1e9f; return if (filmAt > 0 && ago in -.1f..FILM_SAYS_S) filmAt / 1e6f + ago else null }
    /** How evenly the cut went: its frames, and the longest wait between two of them. */
    private var frames = 0; private var longest = 0f; private var worst = 0f
    fun cutFrame(dt: Float) { if (intro in Intro.CUT..<Intro.DONE) { frames++; if (dt > longest) { longest = dt; worst = intro - Intro.CUT } } else if (intro >= Intro.DONE && frames > 0) { android.util.Log.i("RiffLights", "intro cut: $frames frames, longest ${(longest * 1000).toInt()} ms at ${(worst * 1000).toInt()} ms"); frames = 0 } }
    @Volatile var time = 3f; @Volatile var flash = 0f
    /** The meteors come over it: its light holds its last picture, as both share the graphics chip (measured on the owner's phone, 29 December 2026: 5 to 9 late pictures while both drew, none after). */
    @Volatile var under = false
    /** Pictures a second the screen shows. */
    @Volatile var rate = 60f
    /** Nothing of the page behind it can be seen. */
    val covers get() = open == 1f && left == 1f && (intro < Intro.LANDED || fresh || dark)
    /** The drawing thread's first picture is up. */
    var fresh by mutableStateOf(false)
    /** It has stopped, or never could. */
    var dark by mutableStateOf(false)
    var open by mutableFloatStateOf(0f); var fill by mutableFloatStateOf(0f); var left by mutableFloatStateOf(1f); var heatListen by mutableFloatStateOf(0f); var heatWatch by mutableFloatStateOf(0f)
    var won by mutableStateOf<AppSide?>(null); var hot by mutableStateOf<AppSide?>(null); var busy by mutableStateOf(true)
    /** The screen: height by width, and half its width in dots. */
    var tall by mutableFloatStateOf(2.167f); var half by mutableFloatStateOf(1f)
    fun places(tall: Float) = if (intro < Intro.LANDED) Intro.places(intro, tall) else chooserPlaces(tall, open, fill, won, heatListen, heatWatch)
}

/**
 * "Listen or Watch?": two halves that fill the screen, each with an icon of light over a moving ground. The one that is
 * chosen swallows the screen, and [onChosen] then brings that side: true when it has covered the chooser, false when this is to fade out ([onGone]).
 * [last]: on the first start there is a box for opening the last side from then on.
 */
@Composable internal fun SideChooser(here: AppSide?, still: Boolean, light: Boolean, motion: ChooserMotion, onChosen: suspend (AppSide) -> Boolean, last: Boolean? = null, onLast: (Boolean) -> Unit = {}, onGone: () -> Unit) {
    val scope = rememberCoroutineScope()
    suspend fun run(ms: Int, by: Easing = LinearEasing, to: (Float) -> Unit) { if (still) to(1f) else animate(0f, 1f, animationSpec = tween(ms, easing = by)) { v, _ -> to(v) } }
    fun choose(side: AppSide) { if (motion.busy) return; motion.busy = true; motion.hot = side; motion.won = side; uiHaptic(HapticCue.Selection)
        scope.launch { run(FILLS_MS) { p -> motion.fill = if (p < .5f) 4 * p * p * p else 1 - (2 - 2 * p).pow(3) / 2; motion.flash = .55f * sin(Math.PI.toFloat() * MeteorShow.seg(p, .45f, 1f)) }
            if (!onChosen(side)) run(FADES_MS) { p -> motion.left = 1 - p; motion.fill = 1 + p * .6f }; onGone() } }
    fun close() { if (motion.busy || last != null) return; motion.busy = true; motion.hot = null; scope.launch { run(CLOSES_MS) { p -> motion.open = 1 - p * p * (3 - 2 * p) }; onGone() } }
    val gone = LocalLogoGone.current
    val plays by remember(motion) { derivedStateOf { motion.intro < Intro.DONE } }
    // Whatever stands there is cut open at once.
    fun skip() { if (motion.intro < Intro.CUT) { uiHaptic(HapticCue.Selection); if (motion.intro < Intro.NAMED) motion.hushed = true; motion.intro = Intro.CUT } }
    LaunchedEffect(motion) { if (motion.intro < Intro.DONE) {
        // A phone that cannot draw it goes straight to the question.
        motion.open = 1f; withTimeoutOrNull(FILM_WAITS_MS) { snapshotFlow { motion.filmed || motion.filmless || motion.intro >= Intro.CUT }.first { it } }; if (!motion.filmed) skip()
        snapshotFlow { motion.intro >= Intro.LANDED }.first { it }; motion.busy = false; return@LaunchedEffect }
        withTimeoutOrNull(DRAWS_MS) { snapshotFlow { motion.fresh || motion.dark }.first { it } } ?: run { motion.dark = true }; if (last != null) motion.open = 1f else run(OPENS_MS) { p -> motion.open = 1 - (1 - p).pow(3.2f) }; motion.busy = false; if (!still) run(FLASHES_MS) { p -> motion.flash = (1 - p) * (1 - p) } }
    LaunchedEffect(motion) { var before = withFrameNanos { it }
        while (true) withFrameNanos { now -> val whole = (now - before) / 1e9f; val dt = whole.coerceAtMost(.06f); before = now; if (!motion.calm && motion.filmed && gone()) motion.settles(whole); if (!still) { motion.time += dt; if (motion.intro >= Intro.CUT || motion.calm) introGoes(motion, now, dt); motion.cutFrame(whole) }; val k = if (still) 1f else 1 - exp(-dt / .09f)
            motion.heatListen += ((if (motion.hot == AppSide.Listen) 1f else 0f) - motion.heatListen) * k; motion.heatWatch += ((if (motion.hot == AppSide.Watch) 1f else 0f) - motion.heatWatch) * k } }
    BackHandler(enabled = last == null || plays) { if (motion.intro < Intro.CUT) skip() else close() }
    val name = string(R.string.watch_choose)
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = motion.left }.semantics { paneTitle = name }.testTag("side_chooser").onSizeChanged { motion.tall = it.height.toFloat() / it.width.coerceAtLeast(1); motion.half = it.width / 2f }.pointerInput(motion) { awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        fun under(at: Offset) = chooserHalf(at, size.width.toFloat(), size.height.toFloat())
        if (!motion.busy) motion.hot = under(down.position)
        while (true) { val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) { if (change.isConsumed) { if (!motion.busy) motion.hot = null } else choose(under(change.position)); break }
            if (!motion.busy) motion.hot = under(change.position) }
    } }) {
        // Under the light, and all there is on a phone that cannot draw it.
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (motion.dark && !motion.fresh) motion.open else 0f }.drawBehind { drawRect(Brush.linearGradient(.5f to WatchLook.chooseListen, .5f to WatchLook.chooseWatch, start = Offset(size.width * .67f, 0f), end = Offset(size.width * .33f, size.height))) })
        AndroidView({ motion.rate = screenRate(it); LightView(it, if (light) LIGHTS_FEW else LIGHTS_CHOOSER, first = { motion.fresh = true }) { window, release, w, h -> ChooserPainter(window, release, w, h, motion) } }, Modifier.fillMaxSize().graphicsLayer { alpha = if (motion.fresh && motion.intro < Intro.CUT) 0f else 1f })
        for (side in AppSide.entries) Column(Modifier.align(Alignment.Center).graphicsLayer { val at = motion.places(motion.tall).of(side); val half = motion.half
            translationX = at[0] * half; translationY = -(at[1] - at[2] * .93f) * half + size.height / 2; val grown = 1 + .08f * if (side == AppSide.Listen) motion.heatListen else motion.heatWatch; scaleX = grown; scaleY = grown
            alpha = (motion.open * 2 - 1).coerceIn(0f, 1f) * if (motion.won == null) 1f else 1 - MeteorShow.seg(motion.fill, 0f, .45f); alpha *= Intro.names(motion.intro) }
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { choose(side) }.padding(horizontal = WatchLook.inset).testTag("choose_${side.name}"), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(string(if (side == AppSide.Listen) R.string.watch_side_listen else R.string.watch_side_watch), color = Color.White, style = WatchLook.choose, maxLines = 1); Text(if (side == here) string(R.string.watch_you_are_here) else "", color = Color.White, style = WatchLook.chooseMore) }
        val shown = Modifier.graphicsLayer { alpha = (motion.open * 2 - 1).coerceIn(0f, 1f) * if (motion.won == null) 1f else 1 - MeteorShow.seg(motion.fill, 0f, .3f); alpha *= Intro.names(motion.intro) }
        if (last == null) Box(Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(WatchLook.gap).then(shown)) { GlassRound(Icons.Rounded.Close, string(R.string.close), "choose_close", onClick = ::close) }
        // Over navigation buttons it stands closer to them: the name of the lower side is right above it.
        else Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() >= WatchLook.touch) WatchLook.dot else WatchLook.inset).then(shown).clip(CircleShape).background(WatchLook.badge).toggleable(last, role = Role.Checkbox) { uiHaptic(HapticCue.Selection); onLast(it) }.heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.inset).testTag("choose_last"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { Ticks(last, still); Text(string(R.string.watch_choose_last), color = Color.White, style = WatchLook.chooseMore) }
        if (plays) IntroFilm(motion, ::skip)
    }
}
/** The box springs a little as it is ticked. */
@Composable private fun Ticks(on: Boolean, still: Boolean) { val policy = LocalMotionPolicy.current; val grown = remember { Animatable(1f) }; var began by remember { mutableStateOf(false) }
    LaunchedEffect(on) { if (!began) { began = true; return@LaunchedEffect }; if (!still) { grown.animateTo(.78f, GlassMotion.timed(GlassMotion.pressMs, policy)); grown.animateTo(1f, GlassMotion.pop(policy)) } }
    Crossfade(on, Modifier.graphicsLayer { scaleX = grown.value; scaleY = grown.value }, if (still) snap() else GlassMotion.timed(GlassMotion.pressMs, policy), label = "tick") { Icon(if (it) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank, null, tint = Color.White) } }
/** Moves the intro on, with the film as long as that leads, and is felt where the hall opens and where the film is cut. */
private fun introGoes(motion: ChooserMotion, now: Long, dt: Float) { val was = motion.intro; if (was >= Intro.DONE) return; motion.intro = max(was, (if (was < Intro.CUT) motion.told(now) else null) ?: (was + dt))
    for (at in floatArrayOf(Intro.BURST, Intro.PART)) if (was < at && motion.intro >= at) uiHaptic(HapticCue.PlayerOpen) }
/** Until its first picture, at most. */
private const val DRAWS_MS = 700L
/** So long the film may take to begin, before a dark screen; then the question is asked without it. */
private const val FILM_WAITS_MS = 4_000L
/** A frame is even below this; so many in a row, or so long a wait, and the film runs. */
private const val EVEN_S = .036f; private const val EVEN_ROW = 15; private const val SETTLES_S = 3f
/** For so long after its last picture the film still leads the words. */
private const val FILM_SAYS_S = .25f
private const val OPENS_MS = 620; private const val CLOSES_MS = 420; private const val FILLS_MS = 520; private const val FADES_MS = 380; private const val FLASHES_MS = 520
/** Every dot of the chooser is worked out many times over, so it is drawn a little coarser than the meteors. */
private const val LIGHTS_CHOOSER = 720

/** The share of its dots the chooser is drawn with, where a whole picture takes [whole] billionths of a second: the page and the words need the other half of the time. */
internal fun chooserFine(whole: Float, rate: Float): Float = kotlin.math.sqrt(1e9f / rate.coerceIn(60f, 120f) * .5f / whole.coerceAtLeast(1f)).coerceIn(.4f, 1f)

private class ChooserPainter(window: Surface, private val release: () -> Unit, width: Int, height: Int, private val motion: ChooserMotion) : LightThread("riff-chooser", window, width, height) {
    override fun ended() { motion.dark = true; release() }
    override fun paint() {
        val halves = program(MeteorShaders.PLAIN_VERTEX, CHOOSER_SHADER, "a"); val copy = program(MeteorShaders.PLAIN_VERTEX, COPY, "a")
        val spots = listOf("R", "N", "H", "T", "O", "sh", "F", "A", "B", "W").associateWith { GLES20.glGetUniformLocation(halves, it) }; val tall = height.toFloat() / width; val page = texture(); val frame = IntArray(1); GLES20.glGenFramebuffers(1, frame, 0)
        // One look at the colour is enough: it is chosen on another page.
        val tint = tintFromBlue(WatchLook.accent)
        if (known == 0f) known = finest(halves, spots, tall, page, frame[0], tint)
        var fine = known; var held = 0; var last = System.nanoTime(); var slow = 0; var drawn = false
        while (!stopped) {
            // Behind the film it stands ready with one picture, and under the meteors with its last one, and costs nothing.
            if (drawn && (motion.under || motion.intro < Intro.CUT - WAKES_S)) { sleep(RESTS_MS); last = System.nanoTime(); continue }
            val now = System.nanoTime(); if (now - last > SLOW_NS && motion.intro >= Intro.DONE) { if (++slow == 8 && fine > .4f) { fine *= .75f; slow = 0 } }; last = now
            // While the halves of the film still fly over it, it is drawn coarser: everything moves, and both share the graphics chip.
            // The chosen icon grows over the screen, and with it what each picture costs.
            val share = if (motion.intro < Intro.LANDED) min(fine, FLIES) else if (motion.won != null) fine * GROWS else fine; val w = (width * share).toInt().coerceAtLeast(1); val h = (height * share).toInt().coerceAtLeast(1)
            if (share < 1f && held != w) { held = w; GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, page); GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame[0]); GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, page, 0) }
            val into = if (share < 1f) frame[0] else 0; val flash = max(motion.flash, Intro.flash(motion.intro)); val places = motion.places(tall)
            GLES20.glDisable(GLES20.GL_BLEND); GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, into); full(halves, w, h) { GLES20.glUniform2f(spots.getValue("R"), w.toFloat(), h.toFloat()); GLES20.glUniform2f(spots.getValue("N"), places.nx, places.ny); GLES20.glUniform2f(spots.getValue("H"), motion.heatListen, motion.heatWatch); GLES20.glUniform1f(spots.getValue("T"), motion.time); GLES20.glUniform1f(spots.getValue("O"), motion.open)
                GLES20.glUniform1f(spots.getValue("sh"), places.shift); GLES20.glUniform1f(spots.getValue("F"), flash); GLES20.glUniform3fv(spots.getValue("A"), 1, places.listen, 0); GLES20.glUniform3fv(spots.getValue("B"), 1, places.watch, 0); GLES20.glUniformMatrix3fv(spots.getValue("W"), 1, false, tint, 0) }
            if (share < 1f) { GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, page); full(copy, width, height) { GLES20.glUniform2f(GLES20.glGetUniformLocation(it, "R"), width.toFloat(), height.toFloat()) } }
            if (!swap()) break; drawn = true
        }
    }
    /** How finely this phone can draw it in time: found once, from a small picture nobody sees. The icons cost most, and phones differ by ten times. */
    private fun finest(halves: Int, spots: Map<String, Int>, tall: Float, page: Int, frame: Int, tint: FloatArray): Float {
        val w = (width * TRIES).toInt().coerceAtLeast(1); val h = (height * TRIES).toInt().coerceAtLeast(1); val places = chooserPlaces(tall, 1f, 0f, null, 0f, 0f)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, page); GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame); GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, page, 0); GLES20.glDisable(GLES20.GL_BLEND)
        var least = Long.MAX_VALUE
        repeat(TRIALS) { n -> val from = System.nanoTime(); full(halves, w, h) { GLES20.glUniform2f(spots.getValue("R"), w.toFloat(), h.toFloat()); GLES20.glUniform2f(spots.getValue("N"), places.nx, places.ny); GLES20.glUniform2f(spots.getValue("H"), 0f, 0f); GLES20.glUniform1f(spots.getValue("T"), 3f + n); GLES20.glUniform1f(spots.getValue("O"), 1f)
            GLES20.glUniform1f(spots.getValue("sh"), places.shift); GLES20.glUniform1f(spots.getValue("F"), 0f); GLES20.glUniform3fv(spots.getValue("A"), 1, places.listen, 0); GLES20.glUniform3fv(spots.getValue("B"), 1, places.watch, 0); GLES20.glUniformMatrix3fv(spots.getValue("W"), 1, false, tint, 0) }
            GLES20.glFinish(); least = min(least, System.nanoTime() - from) }
        return chooserFine(least / (TRIES * TRIES), motion.rate).also { Log.i("RiffLights", "chooser costs ${(least / (TRIES * TRIES) / 1e5f).toInt()} fine=${(it * 100).toInt()}") }
    }
    private companion object { @Volatile var known = 0f; const val TRIES = .3f; const val TRIALS = 4; const val GROWS = .65f; const val FLIES = .6f; const val WAKES_S = .15f; const val RESTS_MS = 15L; const val COPY = "precision highp float;uniform vec2 R;uniform sampler2D S;void main(){gl_FragColor=texture2D(S,gl_FragCoord.xy/R);}" }
}
