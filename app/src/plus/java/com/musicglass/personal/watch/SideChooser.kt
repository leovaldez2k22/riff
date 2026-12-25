package com.musicglass.personal.watch

import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.GlassMotion
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.Crossfade
import com.musicglass.personal.tintFromBlue
import android.opengl.GLES20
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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
    @Volatile var time = 3f; @Volatile var flash = 0f; 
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
    fun skip() { if (motion.intro < Intro.TO_BOTH) { uiHaptic(HapticCue.Selection); motion.time += Intro.TO_BOTH - motion.intro; motion.intro = Intro.TO_BOTH } }
    LaunchedEffect(motion) { if (motion.intro < Intro.DONE) {
        // A phone that cannot draw it goes straight to the question.
        motion.open = 1f; withTimeoutOrNull(INTRO_DRAWS_MS) { snapshotFlow { motion.fresh || motion.dark }.first { it } }; if (!motion.fresh) { motion.dark = true; motion.intro = Intro.DONE }
        snapshotFlow { motion.intro >= Intro.LANDED || motion.dark }.first { it }; if (motion.dark) motion.intro = Intro.DONE; motion.busy = false; return@LaunchedEffect }
        withTimeoutOrNull(DRAWS_MS) { snapshotFlow { motion.fresh || motion.dark }.first { it } } ?: run { motion.dark = true }; if (last != null) motion.open = 1f else run(OPENS_MS) { p -> motion.open = 1 - (1 - p).pow(3.2f) }; motion.busy = false; if (!still) run(FLASHES_MS) { p -> motion.flash = (1 - p) * (1 - p) } }
    LaunchedEffect(motion) { var before = withFrameNanos { it }
        while (true) withFrameNanos { now -> val dt = ((now - before) / 1e9f).coerceAtMost(.06f); before = now; if (!still) { motion.time += dt; if (motion.intro < Intro.DONE && motion.fresh && gone()) motion.intro += dt }; val k = if (still) 1f else 1 - exp(-dt / .09f)
            motion.heatListen += ((if (motion.hot == AppSide.Listen) 1f else 0f) - motion.heatListen) * k; motion.heatWatch += ((if (motion.hot == AppSide.Watch) 1f else 0f) - motion.heatWatch) * k } }
    BackHandler(enabled = last == null || plays) { if (motion.intro < Intro.TO_BOTH) skip() else close() }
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
        AndroidView({ LightView(it, if (light) LIGHTS_FEW else LIGHTS_CHOOSER, first = { motion.fresh = true }) { window, release, w, h -> ChooserPainter(window, release, w, h, motion, light) } }, Modifier.fillMaxSize())
        for (side in AppSide.entries) Column(Modifier.align(Alignment.Center).graphicsLayer { val at = motion.places(motion.tall).of(side); val half = motion.half
            translationX = at[0] * half; translationY = -(at[1] - at[2] * .93f) * half + size.height / 2; val grown = 1 + .08f * if (side == AppSide.Listen) motion.heatListen else motion.heatWatch; scaleX = grown; scaleY = grown
            alpha = (motion.open * 2 - 1).coerceIn(0f, 1f) * if (motion.won == null) 1f else 1 - MeteorShow.seg(motion.fill, 0f, .45f); alpha *= Intro.names(motion.intro) }
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { choose(side) }.padding(horizontal = WatchLook.inset).testTag("choose_${side.name}"), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(string(if (side == AppSide.Listen) R.string.watch_side_listen else R.string.watch_side_watch), color = Color.White, style = WatchLook.choose, maxLines = 1); Text(if (side == here) string(R.string.watch_you_are_here) else "", color = Color.White, style = WatchLook.chooseMore) }
        val shown = Modifier.graphicsLayer { alpha = (motion.open * 2 - 1).coerceIn(0f, 1f) * if (motion.won == null) 1f else 1 - MeteorShow.seg(motion.fill, 0f, .3f); alpha *= Intro.names(motion.intro) }
        if (last == null) Box(Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(WatchLook.gap).then(shown)) { GlassRound(Icons.Rounded.Close, string(R.string.close), "choose_close", onClick = ::close) }
        else Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = WatchLook.inset).then(shown).clip(CircleShape).background(WatchLook.badge).toggleable(last, role = Role.Checkbox) { uiHaptic(HapticCue.Selection); onLast(it) }.heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.inset).testTag("choose_last"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.gap)) { Ticks(last, still); Text(string(R.string.watch_choose_last), color = Color.White, style = WatchLook.chooseMore) }
        if (plays) IntroWords(motion, ::skip)
    }
}
/** The box springs a little as it is ticked. */
@Composable private fun Ticks(on: Boolean, still: Boolean) { val policy = LocalMotionPolicy.current; val grown = remember { Animatable(1f) }; var began by remember { mutableStateOf(false) }
    LaunchedEffect(on) { if (!began) { began = true; return@LaunchedEffect }; if (!still) { grown.animateTo(.78f, GlassMotion.timed(GlassMotion.pressMs, policy)); grown.animateTo(1f, GlassMotion.pop(policy)) } }
    Crossfade(on, Modifier.graphicsLayer { scaleX = grown.value; scaleY = grown.value }, if (still) snap() else GlassMotion.timed(GlassMotion.pressMs, policy), label = "tick") { Icon(if (it) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank, null, tint = Color.White) } }
/** What stands over the intro: the dark it comes out of, one line at a time, and the way past it. */
@Composable private fun BoxScope.IntroWords(motion: ChooserMotion, onSkip: () -> Unit) {
    val line by remember(motion) { derivedStateOf { IntroLine.at(motion.intro) } }; val skips by remember(motion) { derivedStateOf { motion.intro < Intro.TO_BOTH + .4f } }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1 - MeteorShow.seg(motion.intro, .1f, .9f) }.background(Color.Black))
    line?.let { now -> Column(Modifier.fillMaxSize()) { Spacer(Modifier.weight(now.rise))
        Column(Modifier.weight(1 - now.rise).fillMaxWidth().graphicsLayer { val went = now.went(motion.intro); alpha = 1 - went; scaleX = 1 + .12f * went; scaleY = scaleX; transformOrigin = TransformOrigin(.5f, 0f) }
            .padding(horizontal = WatchLook.introEdge).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.testTag("intro_line"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(WatchLook.gap)) {
            Text(string(now.title), color = Color.White, style = WatchLook.intro, textAlign = TextAlign.Center, modifier = Modifier.comes { now.came(motion.intro) }); Text(string(now.more), color = Color.White, style = WatchLook.introMore, textAlign = TextAlign.Center, modifier = Modifier.comes { now.came(motion.intro - MORE_WAITS) }) } } }
    if (skips) Box(Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(WatchLook.inset).graphicsLayer { alpha = 1 - MeteorShow.seg(motion.intro, Intro.TO_BOTH, Intro.TO_BOTH + .4f) }.clip(CircleShape).background(WatchLook.badge).clickable(role = Role.Button, onClick = onSkip)
        .heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.card).testTag("intro_skip"), contentAlignment = Alignment.Center) { Text(string(R.string.intro_skip), color = Color.White, style = WatchLook.introSkip) }
}
/** Rises into place and draws together as [came] goes from 0 to 1. */
private fun Modifier.comes(came: () -> Float) = graphicsLayer { val at = came(); alpha = at; translationY = (1 - at) * WatchLook.introRise.toPx(); scaleX = 1.06f - .06f * at; scaleY = scaleX }
private const val MORE_WAITS = .18f
/** Until its first picture, at most. */
private const val DRAWS_MS = 700L
/** The intro has more to prepare, and stands before a dark screen meanwhile. */
private const val INTRO_DRAWS_MS = 8_000L
private const val OPENS_MS = 620; private const val CLOSES_MS = 420; private const val FILLS_MS = 520; private const val FADES_MS = 380; private const val FLASHES_MS = 520
/** Every dot of the chooser is worked out many times over, so it is drawn a little coarser than the meteors. */
private const val LIGHTS_CHOOSER = 720

private class ChooserPainter(window: Surface, private val release: () -> Unit, width: Int, height: Int, private val motion: ChooserMotion, private val few: Boolean) : LightThread("riff-chooser", window, width, height) {
    override fun ended() { motion.dark = true; release() }
    override fun paint() {
        val halves = program(MeteorShaders.PLAIN_VERTEX, CHOOSER_SHADER, "a"); val copy = program(MeteorShaders.PLAIN_VERTEX, COPY, "a")
        val spots = listOf("R", "N", "H", "T", "O", "sh", "F", "A", "B", "W").associateWith { GLES20.glGetUniformLocation(halves, it) }; val tall = height.toFloat() / width; val page = texture(); val frame = IntArray(1); GLES20.glGenFramebuffers(1, frame, 0)
        // One look at the colour is enough: it is chosen on another page.
        val opening = if (motion.intro < Intro.TO_BOTH) IntroPainter() else null; val tint = tintFromBlue(WatchLook.accent)
        var fine = 1f; var held = 0; var last = System.nanoTime(); var slow = 0
        while (!stopped) {
            val now = System.nanoTime(); if (now - last > SLOW_NS) { if (++slow == 8 && fine > .4f) { fine *= .75f; slow = 0 } }; last = now
            val w = (width * fine).toInt().coerceAtLeast(1); val h = (height * fine).toInt().coerceAtLeast(1)
            if (fine < 1f && held != w) { held = w; GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, page); GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame[0]); GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, page, 0) }
            val into = if (fine < 1f) frame[0] else 0; val at = motion.intro; val played = if (at < Intro.DONE) opening else null; val flash = max(motion.flash, Intro.flash(at)); val places = motion.places(tall)
            GLES20.glDisable(GLES20.GL_BLEND); if (played != null && Intro.inSky(at)) played.sky(at, into, w, h) else { GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, into); full(halves, w, h) { GLES20.glUniform2f(spots.getValue("R"), w.toFloat(), h.toFloat()); GLES20.glUniform2f(spots.getValue("N"), places.nx, places.ny); GLES20.glUniform2f(spots.getValue("H"), motion.heatListen, motion.heatWatch); GLES20.glUniform1f(spots.getValue("T"), motion.time); GLES20.glUniform1f(spots.getValue("O"), motion.open)
                GLES20.glUniform1f(spots.getValue("sh"), places.shift); GLES20.glUniform1f(spots.getValue("F"), flash); GLES20.glUniform3fv(spots.getValue("A"), 1, places.listen, 0); GLES20.glUniform3fv(spots.getValue("B"), 1, places.watch, 0); GLES20.glUniformMatrix3fv(spots.getValue("W"), 1, false, tint, 0) } }
            played?.meteors(at, tall)
            GLES20.glDisable(GLES20.GL_BLEND); if (fine < 1f) { GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, page); full(copy, width, height) { GLES20.glUniform2f(GLES20.glGetUniformLocation(it, "R"), width.toFloat(), height.toFloat()) } }
            if (!swap()) break
        }
    }
    /** What only the intro needs: the sky and the meteors. */
    private inner class IntroPainter {
        private val soft = program(MeteorShaders.PLAIN_VERTEX, IntroShaders.SOFT, "a"); private val sharp = program(MeteorShaders.PLAIN_VERTEX, IntroShaders.SHARP, "a"); private val glow = GlowPainter()
        private val low = texture(); private val frame = IntArray(1).also { GLES20.glGenFramebuffers(1, it, 0) }; private var lowWide = 0; private var lowHigh = 0; private val world = Intro.World(); private val lights = MeteorLights()
        private fun set(program: Int, w: Int, h: Int) { fun at(name: String) = GLES20.glGetUniformLocation(program, name)
            GLES20.glUniform2f(at("R"), w.toFloat(), h.toFloat()); GLES20.glUniform1f(at("T"), world.time); GLES20.glUniform1f(at("m"), 1f); GLES20.glUniform1f(at("au"), world.aurora); GLES20.glUniform1f(at("pl"), 1f); GLES20.glUniform3fv(at("C"), 1, world.planet, 0); GLES20.glUniform1f(at("ro"), world.roll)
            GLES20.glUniform1f(at("st"), world.stars); GLES20.glUniform1f(at("lv"), world.awake); GLES20.glUniform1f(at("bt"), world.beat); GLES20.glUniform1f(at("up"), world.rush); GLES20.glUniform3fv(at("N"), 1, world.pole, 0); GLES20.glUniform4fv(at("I"), 4, world.hit, 0); GLES20.glUniform1i(at("S"), 0) }
        fun sky(t: Float, into: Int, w: Int, h: Int) {
            if (lowWide != w / 3) { lowWide = w / 3; lowHigh = h / 3; GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, low); GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, lowWide, lowHigh, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame[0]); GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, low, 0) }
            world.at(t); GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame[0]); full(soft, lowWide, lowHigh) { set(it, lowWide, lowHigh) }
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, into); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, low); full(sharp, w, h) { set(it, w, h) }
        }
        fun meteors(t: Float, tall: Float) { lights.clear(); lights.high = 360 * tall; Intro.lights(lights, t, few); glow.draw(lights, soft = true) }
    }
    private companion object { const val COPY = "precision highp float;uniform vec2 R;uniform sampler2D S;void main(){gl_FragColor=texture2D(S,gl_FragCoord.xy/R);}" }
}
