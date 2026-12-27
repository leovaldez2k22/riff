package com.musicglass.personal.watch

import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.watch.Intro.clamp
import com.musicglass.personal.watch.Intro.mix
import com.musicglass.personal.watch.Intro.out
import com.musicglass.personal.watch.Intro.seg
import com.musicglass.personal.watch.Intro.smooth
import com.musicglass.personal.watch.MeteorShow.Companion.chance
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max

/** The film over the chooser, with its words, until its two halves have flown apart. */
@Composable internal fun BoxScope.IntroFilm(motion: ChooserMotion, onSkip: () -> Unit) {
    val there by remember(motion) { derivedStateOf { motion.intro < Intro.LANDED } }; val skips by remember(motion) { derivedStateOf { motion.intro < Intro.CUT } }
    if (there) Box(Modifier.matchParentSize().cut(motion).background(Color.Black).testTag("intro_film")) { Film(motion); if (!motion.calm) Waits(); Words(motion) }
    if (skips) Box(Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(WatchLook.inset).clip(CircleShape).background(WatchLook.badge).clickable(role = Role.Button, onClick = onSkip)
        .heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.card).testTag("intro_skip"), contentAlignment = Alignment.Center) { Text(string(R.string.intro_skip), color = Color.White, style = WatchLook.introSkip) }
}
@Composable private fun Film(motion: ChooserMotion) { val context = LocalContext.current; val owner = LocalLifecycleOwner.current; val player = remember(motion) { filmPlayer(context, motion) }
    var seen by remember { mutableStateOf(true) }; val goes = motion.calm && seen
    LaunchedEffect(goes) { player.playWhenReady = goes }
    // The halves fly off with its last picture: decoding on would take from the phone what the chooser needs just then.
    val stands by remember(motion) { derivedStateOf { motion.intro > Intro.STANDS } }; LaunchedEffect(stands) { if (stands) { player.tells(); player.stop() } }
    DisposableEffect(player, owner) { val watcher = LifecycleEventObserver { _, _ -> seen = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }; owner.lifecycle.addObserver(watcher)
        onDispose { owner.lifecycle.removeObserver(watcher); player.goesLater() } }
    // It fills the screen whatever its shape is; what stands over goes at the edges.
    AndroidView({ TextureView(it).also(player::setVideoTextureView) }, Modifier.fillMaxSize().layout { film, room -> val grown = max(room.maxWidth / Intro.WIDE.toFloat(), room.maxHeight / Intro.HIGH.toFloat())
        val put = film.measure(Constraints.fixed(ceil(Intro.WIDE * grown).toInt(), ceil(Intro.HIGH * grown).toInt())); layout(room.maxWidth, room.maxHeight) { put.place((room.maxWidth - put.width) / 2, (room.maxHeight - put.height) / 2) } }.clearAndSetSemantics {}) }

/** The blade that runs along the chooser's slant, and what it leaves: two halves of the running film that fly apart, their edges aglow. */
private fun Modifier.cut(motion: ChooserMotion) = drawWithContent {
    val t = motion.intro; if (t >= Intro.CUT) { cutAt(t); return@drawWithContent }; drawContent()
    // While the film waits to run, the cut is drawn too faint to be seen: the graphics chip gets it ready then, and not in the middle of it.
    if (motion.filmed && !motion.calm && motion.ahead < AHEAD) { motion.ahead++; drawIntoCanvas { it.saveLayer(Rect(Offset.Zero, size), Paint().apply { alpha = FAINT }); cutAt(Intro.CUT + .1f); cutAt(Intro.PART + .5f); it.restore() } }
}
private fun ContentDrawScope.cutAt(t: Float) {
    val tall = size.height / size.width; val lean = chooserPlaces(tall, 1f, 0f, null, 0f, 0f); val angle = atan2(lean.nx, lean.ny) * 180 / PI.toFloat(); val apart = Intro.apart(t, tall)
    if (apart > 0f) for (up in listOf(true, false)) half(up, angle, apart, lean, tall, t) else drawContent()
    rotate(angle) { blade(t); sparks(t) }
}
/** One half: everything on its side of the slant, a little nearer and turned as it goes. It goes straight up or down, or the film's own side edges would come into sight. */
private fun ContentDrawScope.half(up: Boolean, angle: Float, apart: Float, lean: ChooserPlaces, tall: Float, t: Float) { val way = if (up) 1 else -1; val far = apart / (.5f + 1.05f * tall)
    translate(0f, -apart / lean.ny * way * size.width / 2) { rotate(-3f * far * way) { scale(1 + .22f * far) {
        rotate(angle) { val reach = size.maxDimension; clipRect(-reach, if (up) -reach else center.y, size.width + reach, if (up) center.y else size.height + reach) {
            rotate(-angle) { this@half.drawContent() }; glow(center.x - reach, center.x + reach, (1.15f - .5f * seg(t, Intro.PART, Intro.LANDED))) } } } } }
}
/** Light along the slant from [from] to [to], on a canvas turned so that the slant lies level. */
private fun DrawScope.glow(from: Float, to: Float, strong: Float) { val y = center.y
    for ((n, wide) in GLOWS.withIndex()) { val high = size.width * wide; drawRect(Brush.verticalGradient(listOf(Color.Transparent, WatchLook.introBlade[n].copy(alpha = clamp(WatchLook.introBlade[n].alpha * strong)), Color.Transparent), y - high, y + high), Offset(from, y - high), Size(to - from, high * 2), blendMode = BlendMode.Plus) } }
private fun DrawScope.blade(t: Float) { if (t > Intro.PART + .3f) return; val reach = size.width * .62f; val tip = center.x - reach + 2 * reach * Intro.blade(t); val left = 1 - seg(t, Intro.PART, Intro.PART + .3f); if (t < Intro.PART) glow(center.x - reach, tip, .9f)
    val round = size.width * .42f; drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = left), WatchLook.introBlade[1].copy(alpha = .5f * left), Color.Transparent), Offset(tip, center.y), round), round, Offset(tip, center.y), blendMode = BlendMode.Plus) }
/** Gold that the blade strikes off. */
private fun DrawScope.sparks(t: Float) { val reach = size.width * .6f
    for (n in 0 until SPARKS) { val across = chance(n); val ago = t - Intro.CUT - .2f * across; val life = .45f + .5f * chance(n + 100); if (ago <= 0 || ago > life) continue
        val away = (if (n % 2 == 0) -1 else 1) * (.25f + 1.1f * chance(n + 200)) * size.width; val on = (.2f + chance(n + 300)) * size.width; val x = center.x - reach + 2 * reach * across; val left = 1 - ago / life
        fun at(s: Float) = Offset(x + on * s * .5f, center.y + away * s * (1 - .4f * s) + size.width * .5f * s * s)
        drawLine(WatchLook.introSparks[n % WatchLook.introSparks.size].copy(alpha = left), at(max(0f, ago - .05f)), at(ago), (.002f + .005f * chance(n + 400)) * size.width * (.4f + left), StrokeCap.Round, blendMode = BlendMode.Plus) } }
private val GLOWS = floatArrayOf(.24f, .055f, .008f); private const val SPARKS = 90; private const val FAINT = .004f; private const val AHEAD = 2

/** Until the film's first picture a light breathes where it will begin. */
@Composable private fun BoxScope.Waits() { var waited by remember { mutableFloatStateOf(0f) }; LaunchedEffect(Unit) { val from = withFrameNanos { it }; while (true) withFrameNanos { waited = (it - from) / 1e9f } }
    Box(Modifier.align(Alignment.Center).size(WatchLook.introWait * 2).graphicsLayer { alpha = seg(waited, .5f, 1.1f) * (.55f - .45f * cos(max(0f, waited - .5f) * 3.4f)) }.drawBehind {
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .9f), WatchLook.accent.copy(alpha = .55f), Color.Transparent), radius = size.minDimension / 2 * .8f)) }.testTag("intro_waits")) }

/** The words that flash up letter by letter, and then the name. Their places and sizes are parts of the screen, as in the mockup. */
@Composable private fun BoxScope.Words(motion: ChooserMotion) = BoxWithConstraints(Modifier.matchParentSize()) {
    val high = maxHeight; val unit = minOf(maxWidth, maxHeight * .4615f) / WatchLook.introWide; val shown by remember(motion) { derivedStateOf { Intro.WHEN.indexOfFirst { (from, to) -> motion.intro > from && motion.intro < to + Intro.WORD_GOES } } }; val named by remember(motion) { derivedStateOf { motion.intro > Intro.NAMED && !motion.hushed } }
    // They are part of a picture: however large the phone's letters are set, these have to fit it.
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density * unit, 1f)) {
        val word = listOf(R.string.intro_videos, R.string.intro_shorts, R.string.intro_live).getOrNull(shown)?.let { string(it) }
        if (word != null) { val n = shown; val (from, to) = Intro.WHEN[n]
            Row(Modifier.align(Alignment.TopCenter).offset(y = high * .805f / unit - WatchLook.introRise).graphicsLayer { val t = motion.intro; val g = seg(t, to, to + Intro.WORD_GOES); alpha = 1 - g; if (n == 1) translationY = -g * WatchLook.introRise.toPx() * 2.3f else { scaleX = 1 + (t - from) * .03f + g * .25f; scaleY = scaleX } }
                .semantics(mergeDescendants = true) { contentDescription = word; liveRegion = LiveRegionMode.Polite }.testTag("intro_word"), Arrangement.Center, Alignment.CenterVertically) {
                if (n == 2) Box(Modifier.padding(end = WatchLook.gap * 2).size(WatchLook.introRise).comesIn(motion, from, 0, n).background(WatchLook.introLive, CircleShape))
                word.forEachIndexed { i, letter -> Text(letter.toString(), color = Color.White, style = WatchLook.introWord, maxLines = 1, modifier = Modifier.clearAndSetSemantics {}.comesIn(motion, from, i, n)) } } }
        if (named) {
            Text(string(R.string.intro_name), color = Color.White, style = WatchLook.introName, maxLines = 1, modifier = Modifier.align(Alignment.TopCenter).offset(y = high * .745f / unit - WatchLook.introRise * .9f).semantics { liveRegion = LiveRegionMode.Polite }.testTag("intro_name").graphicsLayer {
                val c = 1 - exp(-max(0f, motion.intro - Intro.NAMED) * 7); alpha = clamp(c * 1.4f); translationY = (1 - c) * WatchLook.introRise.toPx(); scaleX = mix(1.35f, 1f, c); scaleY = scaleX; compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent { drawContent(); val x = mix(-.6f, 1.6f, smooth((max(0f, motion.intro - Intro.BURST - .8f) % 3.2f) / 3.2f)) * size.width; drawRect(Brush.linearGradient(WatchLook.introShine, Offset(x - size.width * .28f, 0f), Offset(x + size.width * .28f, size.height * .6f)), blendMode = BlendMode.SrcAtop) })
            Text(string(R.string.intro_name_more), color = Color.White, style = WatchLook.introMore, maxLines = 1, modifier = Modifier.align(Alignment.TopCenter).offset(y = high * .815f / unit).graphicsLayer { val m = out(seg(motion.intro, Intro.BURST + .85f, Intro.BURST + 1.35f)); alpha = m; translationY = (1 - m) * WatchLook.introRise.toPx() / 2 }.testTag("intro_name_more"))
        }
    }
}
/** One letter arrives: turning in, thrown up like a Short, or falling into place. */
private fun Modifier.comesIn(motion: ChooserMotion, from: Float, place: Int, word: Int) = graphicsLayer { val z = exp(-max(0f, motion.intro - from - place * .035f) * (if (word == 1) 11 else 9)); alpha = clamp((1 - z) * 1.6f)
    when (word) { 0 -> { rotationY = z * -89f; scaleX = 1 + z * .8f; scaleY = scaleX }; 1 -> { transformOrigin = TransformOrigin(.5f, .5f); translationY = z * 1.2f * size.height; scaleY = 1 + z * 1.2f }; else -> { scaleX = 1 + z * 2.2f; scaleY = scaleX } } }
