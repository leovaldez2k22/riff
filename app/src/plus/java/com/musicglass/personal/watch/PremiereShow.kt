package com.musicglass.personal.watch

import android.graphics.Bitmap
import android.graphics.Paint
import android.opengl.GLES20
import android.opengl.GLUtils
import android.util.Log
import android.view.Surface
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.viewinterop.AndroidView
import com.musicglass.personal.HapticCue
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import com.musicglass.personal.watch.Premiere.clamp
import com.musicglass.personal.watch.Premiere.mix
import com.musicglass.personal.watch.Premiere.out
import com.musicglass.personal.watch.Premiere.seg
import com.musicglass.personal.watch.Premiere.smooth
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** How far the premiere is: moved on by the screen, read by the thread that draws it. */
@Stable internal class PremiereMotion {
    var at by mutableFloatStateOf(0f)
    /** Everything is prepared and the first picture is up. */
    var fresh by mutableStateOf(false)
    /** The drawing stopped, or never could begin. */
    var dark by mutableStateOf(false)
    /** From 1 to 0 as Watch comes out from under it. */
    var left by mutableFloatStateOf(1f)
}

/** Plays the premiere again, over whatever shows. Null where it cannot be shown. */
internal val LocalPremiere = staticCompositionLocalOf<(() -> Unit)?> { null }

/** The opening of Watch, the first time it is seen: it covers the page until it is over, or passed over, and then says so. A phone that cannot draw it goes straight on. */
@Composable internal fun PremiereShow(light: Boolean, motion: PremiereMotion = remember { PremiereMotion() }, onGone: () -> Unit) {
    val gone by rememberUpdatedState(onGone); var ends by remember { mutableStateOf(false) }; var waited by remember { mutableFloatStateOf(0f) }
    /** To the hall first, whose sight is the best of it, and then out. */
    fun on() { uiHaptic(HapticCue.Selection); if (motion.fresh && motion.at < Premiere.BURST - .1f) motion.at = Premiere.BURST - .1f else ends = true }
    LaunchedEffect(motion) { var before = withFrameNanos { it }
        while (motion.left > 0f) withFrameNanos { now -> val dt = ((now - before) / 1e9f).coerceAtMost(.05f); before = now
            if (motion.fresh) { val was = motion.at; motion.at += dt; if (was < Premiere.BURST && motion.at >= Premiere.BURST) uiHaptic(HapticCue.PlayerOpen) } else waited += dt
            if (motion.dark || waited > WAITS_S || motion.at >= Premiere.END) ends = true
            if (ends) motion.left = if (motion.fresh) (motion.left - dt / GOES_S).coerceAtLeast(0f) else (motion.left - dt / QUICK_S).coerceAtLeast(0f) }
        gone() }
    BackHandler { on() }
    val name = string(R.string.premiere_name); val sign = name.uppercase()
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = smooth(motion.left); val near = 1 + .06f * (1 - motion.left); scaleX = near; scaleY = near }.background(Color.Black).semantics { paneTitle = name }.testTag("premiere").pointerInput(motion) { detectTapGestures { if (motion.at > Premiere.BURST + 1f) on() } }) {
        AndroidView({ LightView(it, if (light) LIGHTS_FEW else LIGHTS_FULL, first = {}) { window, release, w, h -> PremierePainter(window, release, w, h, motion, light, sign) } }, Modifier.fillMaxSize().clearAndSetSemantics {})
        if (!motion.fresh) Waits { waited }
        PremiereWords(motion)
        Box(Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(WatchLook.inset).clip(CircleShape).background(WatchLook.badge).clickable(role = Role.Button, onClick = ::on).heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.card).testTag("premiere_skip"), contentAlignment = Alignment.Center) {
            Text(string(R.string.intro_skip), color = Color.White, style = WatchLook.introSkip) }
    }
}

/** While the phone prepares the pictures a light breathes where the sign will be. */
@Composable private fun BoxScope.Waits(waited: () -> Float) = Box(Modifier.align(Alignment.Center).size(WatchLook.premiereWait * 2).graphicsLayer { val t = waited(); alpha = seg(t, .3f, .9f) * (.55f + .45f * -cos(max(0f, t - .3f) * 3.4f)).coerceAtLeast(.1f) }.drawBehind {
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .9f), WatchLook.accent.copy(alpha = .55f), Color.Transparent), radius = size.minDimension / 2 * .8f)) }.testTag("premiere_waits"))

/** The hints that flash up letter by letter, and then the name. Their places and sizes are parts of the screen, as in the mockup. */
@Composable private fun BoxScope.PremiereWords(motion: PremiereMotion) = BoxWithConstraints(Modifier.matchParentSize()) {
    val high = maxHeight; val unit = minOf(maxWidth, maxHeight * .4615f) / WatchLook.premiereWide; val shown by remember(motion) { derivedStateOf { Premiere.WHEN.indexOfFirst { (from, to) -> motion.at > from && motion.at < to + Premiere.WORD_GOES } } }; val named by remember(motion) { derivedStateOf { motion.at > Premiere.BURST + .42f } }
    // They are part of a picture: however large the phone's letters are set, these have to fit it.
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density * unit, 1f)) {
        val word = listOf(R.string.premiere_videos, R.string.premiere_shorts, R.string.premiere_live).getOrNull(shown)?.let { string(it) }
        if (word != null) { val n = shown; val (from, to) = Premiere.WHEN[n]
            Row(Modifier.align(Alignment.TopCenter).offset(y = high * .805f / unit - WatchLook.premiereRise).graphicsLayer { val t = motion.at; val g = seg(t, to, to + Premiere.WORD_GOES); alpha = 1 - g; if (n == 1) translationY = -g * WatchLook.premiereRise.toPx() * 2.3f else { scaleX = 1 + (t - from) * .03f + g * .25f; scaleY = scaleX } }
                .semantics(mergeDescendants = true) { contentDescription = word; liveRegion = LiveRegionMode.Polite }.testTag("premiere_word"), Arrangement.Center, Alignment.CenterVertically) {
                if (n == 2) Box(Modifier.padding(end = WatchLook.gap * 2).size(WatchLook.premiereRise).comesIn(motion, from, 0, n).background(WatchLook.premiereLive, CircleShape))
                word.forEachIndexed { i, letter -> Text(letter.toString(), color = Color.White, style = WatchLook.premiere, maxLines = 1, modifier = Modifier.clearAndSetSemantics {}.comesIn(motion, from, i, n)) } } }
        if (named) {
            Text(string(R.string.premiere_name), color = Color.White, style = WatchLook.premiereName, maxLines = 1, modifier = Modifier.align(Alignment.TopCenter).offset(y = high * .745f / unit - WatchLook.premiereRise * .9f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("premiere_name").graphicsLayer {
                val c = 1 - exp(-max(0f, motion.at - Premiere.BURST - .42f) * 7); alpha = clamp(c * 1.4f); translationY = (1 - c) * WatchLook.premiereRise.toPx(); scaleX = mix(1.35f, 1f, c); scaleY = scaleX; compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent { drawContent(); val x = mix(-.6f, 1.6f, smooth((max(0f, motion.at - Premiere.BURST - .8f) % 3.2f) / 3.2f)) * size.width; drawRect(Brush.linearGradient(WatchLook.premiereShine, Offset(x - size.width * .28f, 0f), Offset(x + size.width * .28f, size.height * .6f)), blendMode = BlendMode.SrcAtop) })
            Text(string(R.string.premiere_more), color = Color.White, style = WatchLook.premiereMore, maxLines = 1, modifier = Modifier.align(Alignment.TopCenter).offset(y = high * .815f / unit).graphicsLayer { val m = out(seg(motion.at, Premiere.BURST + .85f, Premiere.BURST + 1.35f)); alpha = m; translationY = (1 - m) * WatchLook.premiereRise.toPx() / 2 }.testTag("premiere_more"))
        }
    }
}
/** One letter arrives: turning in, thrown up like a Short, or falling into place. */
private fun Modifier.comesIn(motion: PremiereMotion, from: Float, place: Int, word: Int) = graphicsLayer { val z = exp(-max(0f, motion.at - from - place * .035f) * (if (word == 1) 11 else 9)); alpha = clamp((1 - z) * 1.6f)
    when (word) { 0 -> { rotationY = z * -89f; scaleX = 1 + z * .8f; scaleY = scaleX }; 1 -> { transformOrigin = TransformOrigin(.5f, .5f); translationY = z * 1.2f * size.height; scaleY = 1 + z * 1.2f }; else -> { scaleX = 1 + z * 2.2f; scaleY = scaleX } } }

/** So long the pictures may take to be prepared; then Watch simply opens. */
private const val WAITS_S = 9f
private const val GOES_S = .7f; private const val QUICK_S = .25f
/** The pictures are worked out many times over for each dot, so at most this wide; the camera's own work is done on all of the screen. */
private const val MOST_WIDE = 760; private const val MOST_WIDE_FEW = 520

private class PremierePainter(window: Surface, private val release: () -> Unit, width: Int, height: Int, private val motion: PremiereMotion, few: Boolean, private val sign: String) : LightThread("riff-premiere", window, width, height) {
    private val widest = min(width, if (few) MOST_WIDE_FEW else MOST_WIDE); private val wide = width.toFloat() / height
    override fun ended() { motion.dark = true; release() }

    /** A program and where its numbers go. */
    private inner class Pass(text: String, vertex: String = MeteorShaders.PLAIN_VERTEX, vararg names: String) { val id = program(vertex, text, *(if (names.isEmpty()) arrayOf("a") else names)); private val spots = HashMap<String, Int>()
        fun spot(name: String) = spots.getOrPut(name) { GLES20.glGetUniformLocation(id, name) }
        fun one(name: String, v: Float) = GLES20.glUniform1f(spot(name), v); fun two(name: String, a: Float, b: Float) = GLES20.glUniform2f(spot(name), a, b); fun of(name: String, n: Int) = GLES20.glUniform1i(spot(name), n) }
    /** Something that is drawn into and then looked at. */
    private inner class Sheet { val picture = texture(); private val frame = IntArray(1).also { GLES20.glGenFramebuffers(1, it, 0) }; var w = 0; private set; var h = 0; private set
        fun size(wide: Int, high: Int) { val a = wide.coerceAtLeast(1); val b = high.coerceAtLeast(1); if (a == w && b == h) return; w = a; h = b; GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, picture); GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, a, b, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
            into(); GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, picture, 0) }
        fun into() = GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frame[0]) }
    private fun looks(vararg at: Int) { at.forEachIndexed { n, one -> GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + n); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, one) }; GLES20.glActiveTexture(GLES20.GL_TEXTURE0) }
    private inline fun draw(pass: Pass, to: Sheet?, set: Pass.() -> Unit) { val w = to?.w ?: width; val h = to?.h ?: height; if (to != null) to.into() else GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0); full(pass.id, w, h) { pass.two("R", w.toFloat(), h.toFloat()); pass.set() } }

    /** The words that run round the hall. */
    private fun ribbon(): Int { val made = Bitmap.createBitmap(1024, 64, Bitmap.Config.ARGB_8888); val on = android.graphics.Canvas(made); on.drawColor(android.graphics.Color.BLACK); on.scale(1f, -1f, 0f, 32f)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textSize = 44f; typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, 900, false) }; val words = min(1f, 330f / ink.measureText(sign)); ink.textScaleX = words
        for (n in 0..1) { on.drawText(sign, 40f + n * 512, 34 - (ink.ascent() + ink.descent()) / 2, ink); on.drawPath(android.graphics.Path().apply { moveTo(388f + n * 512, 16f); lineTo(420f + n * 512, 33f); lineTo(388f + n * 512, 50f); close() }, ink) }
        return texture().also { GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, made, 0); GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D); GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR); made.recycle() } }

    override fun paint() {
        val begun = System.nanoTime(); val little = Pass(PremiereShaders.SHEET); val pre = Pass(PremiereShaders.PRE); val blur = Pass(PremiereShaders.BLUR); val last = Pass(PremiereShaders.LAST); val loose = Pass(PremiereShaders.BITS, PremiereShaders.BIT_PLACES, "a", "b", "c")
        val scenes = HashMap<PremiereScene, Pass>(); for (one in PremiereScene.entries) { if (stopped) return; scenes[one] = Pass(PremiereShaders.SPACE + "\n" + one.text) }
        val words = ribbon(); val pictures = Sheet().also { it.size(960, 556) }; val main = Sheet(); val b1 = Sheet(); val b2 = Sheet(); val g1 = Sheet(); val g2 = Sheet(); val now = Premiere.Moment(); val bits = Premiere.Bits(); val numbers = floats(Premiere.Bits.MOST * 6 * Premiere.Bits.STRIDE)
        fun sizes(w: Int) { val h = (w / wide).toInt(); main.size(w, h); b1.size(w / 4, h / 4); b2.size(w / 4, h / 4); g1.size(w / 12, h / 12); g2.size(w / 12, h / 12) }
        fun picture(t: Float) {
            now.at(t, wide); GLES20.glDisable(GLES20.GL_BLEND); if (now.scene.sheet) draw(little, pictures) { one("T", t) }
            looks(words, pictures.picture); draw(scenes.getValue(now.scene), main) { one("s", t); one("T", t); of("W", 0); of("Q", 1); GLES20.glUniform3fv(spot("E"), 1, now.eye.from, 0); GLES20.glUniformMatrix3fv(spot("M"), 1, false, now.eye.turn, 0); one("F", now.eye.far); for (n in 0 until now.count) one(now.names[n]!!, now.values[n]); if (now.scene == PremiereScene.Hall) GLES20.glUniform4fv(spot("A"), 1, now.sign, 0) }
            bits.at(now, t, wide); if (bits.count > 0) { val many = bits.count * 6; numbers.position(0); numbers.put(bits.data, 0, many * Premiere.Bits.STRIDE); main.into(); GLES20.glEnable(GLES20.GL_BLEND); GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA); GLES20.glUseProgram(loose.id); var from = 0
                intArrayOf(2, 2, 4).forEachIndexed { n, size -> numbers.position(from); GLES20.glEnableVertexAttribArray(n); GLES20.glVertexAttribPointer(n, size, GLES20.GL_FLOAT, false, Premiere.Bits.STRIDE * 4, numbers); from += size }
                GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, many); GLES20.glDisableVertexAttribArray(1); GLES20.glDisableVertexAttribArray(2); GLES20.glDisable(GLES20.GL_BLEND) }
            looks(main.picture); draw(pre, b1) { of("S", 0) }; looks(b1.picture); draw(blur, b2) { of("S", 0); two("D", 1.2f / b1.w, 0f) }; looks(b2.picture); draw(blur, b1) { of("S", 0); two("D", 0f, 1.2f / b1.h) }
            looks(b1.picture); draw(blur, g1) { of("S", 0); two("D", 1.6f / g1.w, 0f) }; looks(g1.picture); draw(blur, g2) { of("S", 0); two("D", 0f, 1.6f / g1.h) }
            looks(main.picture, b1.picture, g2.picture); draw(last, null) { of("S", 0); of("B", 1); of("G", 2); one("T", t); one("Z", now.zoom); two("V", now.smear[0], now.smear[1]); two("C", .5f, .5f); one("fl", now.flash); one("dark", now.dark); one("ab", now.split) }
        }
        // Each picture once, small and unseen: a program is only then made ready to run, and would stop the show for it otherwise.
        sizes(96); for (one in listOf(Premiere.HALL + 2, Premiere.GATES + .5f, Premiere.LENS + 1, Premiere.TOWER + 1, Premiere.GEM + 1)) { if (stopped) return; picture(one); GLES20.glFinish() }
        var fine = 1f; var slow = 0f; var before = 0L; sizes(widest); picture(0f); if (!swap()) return; Log.i("RiffLights", "premiere ready in ${(System.nanoTime() - begun) / 1_000_000} ms"); motion.fresh = true
        var frames = 0; var shown = PremiereScene.Wall; var since = System.nanoTime()
        while (!stopped && motion.left > 0f) {
            val t = motion.at.coerceAtMost(Premiere.END + 1); picture(t); if (!swap()) break; val time = System.nanoTime(); frames++
            if (now.scene != shown) { Log.i("RiffLights", "premiere $shown ${(frames * 1e9 / (time - since)).toInt()} a second at ${main.w}"); shown = now.scene; frames = 0; since = time }
            // A slower phone draws it a little coarser, and stays smooth.
            if (before > 0) { if (time - before > SLOW_NS) { slow += 1f; if (slow > 6 && fine > .42f) { fine *= .82f; slow = 0f; sizes((widest * fine).toInt()) } } else slow = max(0f, slow - .3f) }; before = time
        }
    }
}
