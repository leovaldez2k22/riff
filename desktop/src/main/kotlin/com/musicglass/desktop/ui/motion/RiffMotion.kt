package com.musicglass.desktop

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.min

/**
 * Recovery R4.1: the phone's motion helpers, ported so every later step animates through them. Every animation reads
 * [LocalMotionPolicy]: reduced motion snaps, and the user's pace scales every duration.
 */

/** How long a section at [index] waits before it arrives: 35 ms a step, at most 280, and nothing when reduced. */
internal fun stagger(index: Int, policy: MotionPolicy): Long =
    if (policy.reduced) 0L
    else (min(index * GlassMotion.staggerMs, GlassMotion.staggerMaxMs) * policy.scale).toLong()

/** Spring for the artist page's record shelf; snaps when reduced motion is enabled. */
internal fun shelfSpring(policy: MotionPolicy): AnimationSpec<Float> =
    if (policy.reduced) snap() else spring(RiffMotionTokens.shelfDamping, RiffMotionTokens.shelfStiffness)

/** Smooth alpha ramps with zero slope at both ends, also safe during reversal (the phone's `motionRamp`). */
internal fun motionRamp(progress: Float, start: Float, end: Float): Float {
    val t = ((progress - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Desktop pages already animate via [RouteHost] / `AnimatedContent`; stacking per-item `riseIn` stagger coroutines
 * and `graphicsLayer` passes on top of page transitions added latency and GPU churn, so `riseIn` is a no-op here.
 */
@Suppress("UNUSED_PARAMETER")
@Composable internal fun Modifier.riseIn(order: Int, key: Any = Unit): Modifier = this

/** A counting number for Encore (M39): 0 → [target] over the ambient duration, once per [key], instantly when reduced. */
@Composable internal fun animateCountUp(target: Long, key: Any): State<Long> {
    val motion = LocalMotionPolicy.current
    val anim = remember(key) { Animatable(if (motion.reduced) target.toFloat() else 0f) }
    LaunchedEffect(key, target) {
        if (motion.reduced) anim.snapTo(target.toFloat())
        else anim.animateTo(target.toFloat(), GlassMotion.timed(GlassMotion.ambientMs, motion))
    }
    return remember(anim) { derivedStateOf { anim.value.toLong() } }
}

/** A hover wash's alpha: 0 → 6 % over `pressMs`, back over the quicker exit. */
@Suppress("UNUSED_PARAMETER")
@Composable internal fun rememberHoverWash(source: MutableInteractionSource): State<Float> =
    remember { mutableStateOf(0f) } // Owner, 20 November 2026: no hover glow anywhere.

/** Draws the white wash behind the content, reading the alpha in the draw phase only (no recomposition per frame). */
internal fun Modifier.hoverWash(alpha: () -> Float, shape: Shape): Modifier =
    clip(shape).drawWithContent {
        val value = alpha()
        if (value > 0f) drawRect(Color.White.copy(alpha = value))
        drawContent()
    }

/**
 * The catalogue's page, settings and tab transitions, with the phone's numbers from `ShellScene.kt`. Reduced motion is
 * no transition at all.
 */
internal object RiffTransitions {
    /** M1 (direction 0: dynamic scale+rise+fade), M2 (1: in from the end with depth scale) and M3 (-1: back, mirrored). */
    fun page(direction: Int, policy: MotionPolicy): ContentTransform {
        if (policy.reduced) return EnterTransition.None togetherWith ExitTransition.None
        val fadeEnter = GlassMotion.timed<Float>(GlassMotion.screenMs, policy)
        val fadeExit = GlassMotion.exit<Float>(GlassMotion.screenMs, policy)
        val slideEnter = GlassMotion.timed<androidx.compose.ui.unit.IntOffset>(GlassMotion.screenMs, policy)
        val slideExit = GlassMotion.exit<androidx.compose.ui.unit.IntOffset>(GlassMotion.screenMs, policy)
        val slide = direction * RiffMotionTokens.pageSlideFraction
        return if (direction == 0) {
            (fadeIn(fadeEnter) + scaleIn(fadeEnter, initialScale = RiffMotionTokens.routeEnterScale) +
                slideInVertically(slideEnter) { it / 48 }) togetherWith
                (fadeOut(fadeExit) + scaleOut(fadeExit, targetScale = RiffMotionTokens.routeExitScale))
        } else {
            val enterScale = if (direction > 0) RiffMotionTokens.deeperEnterScale else RiffMotionTokens.deeperExitScale
            val exitScale = if (direction > 0) RiffMotionTokens.deeperExitScale else RiffMotionTokens.deeperEnterScale
            (fadeIn(fadeEnter) + scaleIn(fadeEnter, initialScale = enterScale) +
                slideInHorizontally(slideEnter) { (it * slide).toInt() }) togetherWith
                (fadeOut(fadeExit) + scaleOut(fadeExit, targetScale = exitScale) +
                    slideOutHorizontally(slideExit) { (-it * slide).toInt() })
        }
    }

    /** M4 (deeper) and M5 (back out) between Settings' pages. */
    fun settings(deeper: Boolean, policy: MotionPolicy): ContentTransform {
        if (policy.reduced) return EnterTransition.None togetherWith ExitTransition.None
        val fadeEnter = GlassMotion.timed<Float>(GlassMotion.screenMs, policy)
        val fadeExit = GlassMotion.exit<Float>(GlassMotion.screenMs, policy)
        val riseEnter = GlassMotion.timed<androidx.compose.ui.unit.IntOffset>(GlassMotion.screenMs, policy)
        return (fadeIn(fadeEnter) + scaleIn(fadeEnter, initialScale = if (deeper) .9f else 1.05f) +
            slideInVertically(riseEnter) { if (deeper) it / 24 else -it / 40 }) togetherWith
            (fadeOut(fadeExit) + scaleOut(fadeExit, targetScale = if (deeper) 1.05f else .92f))
    }

    /** M6: a tab within a page rises and scales smoothly into place. */
    fun tab(policy: MotionPolicy): ContentTransform {
        if (policy.reduced) return EnterTransition.None togetherWith ExitTransition.None
        val enterFloat = GlassMotion.timed<Float>(GlassMotion.selectionMs, policy)
        val exitFloat = GlassMotion.exit<Float>(GlassMotion.selectionMs, policy)
        val enterOffset = GlassMotion.timed<androidx.compose.ui.unit.IntOffset>(GlassMotion.selectionMs, policy)
        return (fadeIn(enterFloat) + scaleIn(enterFloat, initialScale = RiffMotionTokens.tabEnterScale) +
            slideInVertically(enterOffset) { it / 56 }) togetherWith
            (fadeOut(exitFloat) + scaleOut(exitFloat, targetScale = RiffMotionTokens.tabExitScale))
    }
}

/**
 * Owner, 21 November 2026 (smooth transitions everywhere): a part of a page that changes what it shows (loading to the
 * loaded page, no results to results) scales & fades smoothly instead of snapping.
 */
@androidx.compose.runtime.Composable
internal fun <T> RiffSwap(value: T, key: (T) -> Any?, modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    label: String = "swap", content: @androidx.compose.runtime.Composable (T) -> Unit) {
    val policy = LocalMotionPolicy.current
    androidx.compose.animation.AnimatedContent(value, modifier, transitionSpec = {
        if (policy.reduced) EnterTransition.None togetherWith ExitTransition.None
        else {
            val enter = GlassMotion.timed<Float>(GlassMotion.screenMs, policy)
            val exit = GlassMotion.exit<Float>(GlassMotion.selectionMs, policy)
            (fadeIn(enter) + scaleIn(enter, initialScale = RiffMotionTokens.routeEnterScale)) togetherWith
                (fadeOut(exit) + scaleOut(exit, targetScale = RiffMotionTokens.tabExitScale))
        }
    }, contentKey = key, label = label) { content(it) }
}
