package com.musicglass.personal.watch

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.animation.core.spring
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.requiredSize
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieComposition
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val LIKED_MS = 760
private const val FOLLOWED_MS = 1_500
private val LIKED = listOf(0xFFFF3B6B, 0xFFFFB03A, 0xFF2F8FE0, 0xFFB46BFF, 0xFF4BE38A).map(::Color)
private val FOLLOWED = listOf(0xFFFF2D75, 0xFFFF7A3C, 0xFFB14CFF, 0xFF4C8DFF, 0xFFFF2D75).map(::Color)

/** Plays once each time something is liked or followed by hand; what was so before stays still. */
@Stable internal class Cheer(private val lasts: Int) {
    /** What a video has of its own for this moment: a ball for a game, a clapperboard for a film. */
    var show by mutableStateOf<LottieComposition?>(null)
    val at = Animatable(1f); val plays by derivedStateOf { at.value < 1f }; var asked by mutableIntStateOf(0)
    fun go() { asked++ }
    suspend fun burst() { at.snapTo(0f); at.animateTo(1f, tween(show?.duration?.toInt()?.coerceIn(300, SHOW_MOST_MS) ?: lasts, easing = LinearEasing)) }
}
private const val SHOW_MOST_MS = 3_000; private const val HEART_SPRINGS = .45f; private const val HEART_STIFF = 420f
/** [address] is where the video's own animation is, when it has one; it is fetched once the page rests. */
@Composable internal fun rememberCheer(key: Any?, follows: Boolean = false, address: String? = null): Cheer { val cheer = remember(key) { Cheer(if (follows) FOLLOWED_MS else LIKED_MS) }; val still = LocalMotionPolicy.current.reduced
    LaunchedEffect(cheer, cheer.asked) { if (cheer.asked > 0 && !still) cheer.burst() }
    if (address != null && !still) LaunchedEffect(cheer, address) { cheer.show = Shows.fetched(address) }
    return cheer }
/** The animations of like buttons that came so far; there are only a few kinds. */
private object Shows { private val known = HashMap<String, LottieComposition>()
    suspend fun fetched(address: String): LottieComposition? = known[address] ?: WatchExtras.shared.drawing(address)?.let { withContext(Dispatchers.Default) { LottieCompositionFactory.fromJsonStringSync(it, address).value } }?.also { known[address] = it } }

/** 0 at both ends, 1 in the middle of [from] to [to]. */
private fun swell(at: Float, from: Float, to: Float) = if (at <= from || at >= to) 0f else sin((at - from) / (to - from) * PI).toFloat()

/** The thumb: it dips, springs up tilted, and settles. */
@Composable internal fun LikeThumb(on: Boolean, cheer: Cheer, size: Dp, tint: Color, spoken: String? = null, heart: Boolean = false) { val show = cheer.show
    // After the video's own drawing the heart springs in, a little too large at first.
    val pop = remember(cheer) { Animatable(1f) }; val still = LocalMotionPolicy.current.reduced; if (heart) LaunchedEffect(cheer, cheer.plays) { if (!cheer.plays && cheer.asked > 0 && show != null && !still) { pop.snapTo(.3f); pop.animateTo(1f, spring(HEART_SPRINGS, HEART_STIFF)) } }
    // The drawing has room around its thumb, so it is twice as large and reaches past its place.
    if (show != null && cheer.plays) Box(Modifier.size(size), contentAlignment = Alignment.Center) { LottieAnimation(show, { cheer.at.value }, Modifier.requiredSize(size * 2).testTag("watch_like_show")) }
    else Icon(if (heart) { if (on) WatchSigns.Hearted else WatchSigns.Heart } else if (on) WatchSigns.Liked else WatchSigns.Like, spoken, tint = tint, modifier = Modifier.size(size).graphicsLayer {
    val at = cheer.at.value; transformOrigin = TransformOrigin(.3f, .8f); val grown = 1f - .3f * swell(at, 0f, .22f) + .42f * swell(at, .16f, .62f); scaleX = grown * pop.value; scaleY = grown * pop.value; if (heart) { transformOrigin = TransformOrigin.Center; return@graphicsLayer }; rotationZ = -24f * swell(at, .1f, .55f) + 7f * swell(at, .5f, .8f) }) }

/** A ring and drops of light that fly from the thumb. It is drawn past its own edges, so nothing around it may cut it. */
internal fun Modifier.likeBurst(cheer: Cheer): Modifier = drawBehind {
    val at = cheer.at.value; if (at >= 1f || cheer.show != null) return@drawBehind
    val ring = ((at - .12f) / .4f).coerceIn(0f, 1f); val unit = size.minDimension
    if (ring > 0f && ring < 1f) drawCircle(LIKED[0], unit * (.35f + .75f * ring), alpha = 1f - ring, style = Stroke(unit * .16f * (1f - ring)))
    val fly = ((at - .2f) / .8f).coerceIn(0f, 1f); if (fly <= 0f) return@drawBehind; val out = 1f - (1f - fly) * (1f - fly) * (1f - fly)
    repeat(12) { i -> val angle = (i * 30f - 90f + if (i % 2 == 0) 0f else 9f) * PI.toFloat() / 180f; val far = unit * (.55f + out * if (i % 2 == 0) 1.15f else .8f)
        drawCircle(LIKED[i % LIKED.size], unit * (if (i % 2 == 0) .1f else .07f) * (1f - fly * fly), center + Offset(cos(angle) * far, sin(angle) * far)) }
}

/** Subscribe, and the bell it becomes: colours run around the button and over it, and the bell rings. The word is left to who hears the button instead of seeing it. */
@Composable internal fun FollowPill(on: Boolean, wide: Boolean = false, bell: BellTone = BellTone.Quiet, onClick: () -> Unit) {
    val cheer = rememberCheer(Unit, follows = true); val motion = LocalMotionPolicy.current; val said = followedWords(bell)
    Box((if (wide) Modifier.fillMaxWidth() else Modifier).sizeIn(minWidth = WatchLook.touch, minHeight = WatchLook.touch).clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { uiHaptic(if (on) HapticCue.Peek else HapticCue.ToggleOn); if (!on) cheer.go(); onClick() }.semantics { if (on) contentDescription = said }.testTag("watch_follow"), contentAlignment = Alignment.Center) {
        Row((if (wide) Modifier.fillMaxWidth() else Modifier).drawBehind { val at = cheer.at.value; if (at >= 1f) return@drawBehind
            // A glow of a few soft rings, turning as it fades.
            val lit = swell(at, -.12f, 1f); val turn = at * 2f; val round = size.height / 2; val brush = Brush.linearGradient(FOLLOWED, Offset(size.width * (turn - 1.4f), 0f), Offset(size.width * (turn + .6f), size.height), TileMode.Mirror)
            repeat(4) { i -> val out = (i + 1) * WatchLook.badgePadV.toPx() * .8f; drawRoundRect(brush, Offset(-out, -out), Size(size.width + out * 2, size.height + out * 2), CornerRadius(round + out), alpha = lit * (.5f - i * .11f)) }
        }.height(if (wide) WatchLook.pairHigh else WatchLook.chip).clip(CircleShape).background(if (on) WatchLook.pill else WatchLook.chosen).drawBehind { val at = cheer.at.value; if (at >= 1f) return@drawBehind
            val x = size.width * (at * 2.2f - .6f); drawRect(Brush.linearGradient(listOf(Color.Transparent, FOLLOWED[0], FOLLOWED[2], Color.Transparent), Offset(x - size.width * .5f, 0f), Offset(x + size.width * .5f, size.height)), alpha = .85f * (1f - at)) }
            .animateContentSize(GlassMotion.settle(motion)).padding(horizontal = WatchLook.chipEdge), Arrangement.Center, Alignment.CenterVertically) {
            // The pill draws itself in around the bell by its own movement, so what is in it only fades.
            AnimatedContent(on, transitionSpec = { fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) togetherWith fadeOut(GlassMotion.exit(GlassMotion.selectionMs, motion)) using null }, contentAlignment = Alignment.Center, label = "follow") { follows ->
            if (follows) BellSign(bell, Modifier.size(WatchLook.card).graphicsLayer { val at = cheer.at.value; transformOrigin = TransformOrigin(.5f, .1f); rotationZ = if (at >= 1f) 0f else sin(at * 9f * PI).toFloat() * 26f * (1f - at) }, spoken = null)
            else Text(string(R.string.watch_subscribe), color = WatchLook.onChosen, style = WatchLook.button, maxLines = 1) } }
    }
}
