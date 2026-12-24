package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import kotlin.math.ceil

/**
 * Redesign v2 §10 `PageGround` specifications:
 * - [DarkGlow]: default dark glow drawn by `ShellBackdrop` (or directly when `drawDarkGlow = true`).
 * - [CoverTone]: cover-derived readable tone (`pageTone`) for Album, Playlist, Artist (`RiffPageColour.DEEP`), Encore (`RiffPageColour.ENCORE`).
 * - [FixedTone]: fixed colour for Downloads (`RiffPageColour.downloadsTeal`), Podcasts (`RiffPageColour.podcastsFloor`), Mood/Genre tiles.
 * - [MoodTint]: Home mood ground (`pageTone` plus 30% black bottom gradient eased over 500 ms).
 */
internal sealed interface PageGroundSpec {
    data object DarkGlow : PageGroundSpec
    data class CoverTone(
        val cover: Color,
        val contrast: Double = RiffPageColour.CONTRAST,
        val bottomShadeAlpha: Float = RiffOpacity.transparent,
    ) : PageGroundSpec
    data class FixedTone(
        val color: Color,
        val bottomShadeAlpha: Float = RiffOpacity.transparent,
    ) : PageGroundSpec
    data class MoodTint(
        val cover: Color,
        val contrast: Double = RiffPageColour.CONTRAST,
    ) : PageGroundSpec
    data class MoodWash(
        val color: Color,
    ) : PageGroundSpec
    data class PodcastGround(
        val top: Color,
        val mid: Color,
        val midStop: Float = RiffRedesignPodcasts.stageMidStop,
        val floorStop: Float = RiffRedesignPodcasts.stageFloorStop,
    ) : PageGroundSpec
}

internal data class ResolvedPageGround(
    val color: Color?,
    val bottomShadeAlpha: Float,
    val moodWash: Boolean = false,
    val podcastMid: Color? = null,
    val podcastMidStop: Float = RiffRedesignPodcasts.stageMidStop,
    val podcastFloorStop: Float = RiffRedesignPodcasts.stageFloorStop,
)

/** Pure resolution of a [PageGroundSpec] into its target base tone (null for [PageGroundSpec.DarkGlow]) and bottom shade alpha. */
internal fun resolvePageGround(spec: PageGroundSpec): ResolvedPageGround = when (spec) {
    PageGroundSpec.DarkGlow -> ResolvedPageGround(null, RiffOpacity.transparent)
    is PageGroundSpec.CoverTone -> ResolvedPageGround(pageTone(spec.cover, spec.contrast), spec.bottomShadeAlpha)
    is PageGroundSpec.FixedTone -> ResolvedPageGround(spec.color, spec.bottomShadeAlpha)
    is PageGroundSpec.MoodTint -> ResolvedPageGround(
        pageTone(spec.cover, spec.contrast),
        RiffPageColour.moodBottomShadeAlpha,
    )
    is PageGroundSpec.MoodWash -> ResolvedPageGround(spec.color, RiffOpacity.transparent, moodWash = true)
    is PageGroundSpec.PodcastGround -> ResolvedPageGround(
        color = spec.top,
        bottomShadeAlpha = RiffOpacity.transparent,
        podcastMid = spec.mid,
        podcastMidStop = spec.midStop,
        podcastFloorStop = spec.floorStop,
    )
}

/** Shell-level holder allowing framed pages to paint a full-window ground behind the rail and margins. */
internal class ShellPageGroundHost {
    var spec by mutableStateOf<PageGroundSpec>(PageGroundSpec.DarkGlow)
}

internal val LocalShellPageGround = staticCompositionLocalOf<ShellPageGroundHost?> { null }

/** Publishes [spec] to the enclosing shell ground while this composable is active, resetting to [PageGroundSpec.DarkGlow] on exit. */
@Composable
internal fun ProvidePageGround(spec: PageGroundSpec) {
    val host = LocalShellPageGround.current ?: return
    // Owner, 10 December 2026: the main sections stay built while another one shows; only the page on screen sets
    // the ground (it composes again when it is shown, since it reads LocalPageHidden).
    if (LocalPageHidden.current) {
        val leave = LocalHiddenPageGround.current
        if (leave != null) SideEffect { leave(spec) }
        return
    }
    val latest by rememberUpdatedState(spec)
    SideEffect { host.spec = spec }
    DisposableEffect(host) {
        onDispose {
            if (host.spec == latest) host.spec = PageGroundSpec.DarkGlow
        }
    }
}

private const val MAX_GROUNDS = 4

/** One finished ground and how much of it has arrived. */
private class ShownGround(val ground: ResolvedPageGround, val alpha: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>)

/**
 * The grounds from the oldest up. Each covers what is under it as it arrives; [PageGroundSpec.DarkGlow] has no picture of its
 * own (the shell's glow is under this), so as it arrives the ones under it fade away instead.
 */
private fun DrawScope.drawGrounds(grounds: List<ShownGround>) {
    grounds.forEachIndexed { index, shown ->
        if (shown.ground.color == null) return@forEachIndexed
        var alpha = shown.alpha.value
        for (above in index + 1 until grounds.size) if (grounds[above].ground.color == null) alpha *= 1f - grounds[above].alpha.value
        if (alpha <= RiffRedesignShell.alphaMinVisible) return@forEachIndexed
        drawFading(shown.ground, alpha)
    }
}

/** One ground at [alpha] of its strength. */
internal fun DrawScope.drawFading(ground: ResolvedPageGround, alpha: Float) {
    if (alpha >= 1f || ground.fadesAsOneRect) drawGround(ground, alpha)
    else {
        groundPaint.alpha = alpha
        drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(Offset.Zero, size), groundPaint)
        drawGround(ground)
        drawContext.canvas.restore()
    }
}

private val groundPaint = androidx.compose.ui.graphics.Paint()

/**
 * Whether nothing in this ground overlaps, so it can fade by its own alpha. One made of layers would show what is under it
 * through each of them, so it fades as a layer; a layer the size of the window costs too much to use on every page switch.
 */
internal val ResolvedPageGround.fadesAsOneRect: Boolean
    get() = !moodWash && !podcastNeedsFloor && bottomShadeAlpha <= RiffRedesignShell.alphaMinVisible

private val ResolvedPageGround.podcastNeedsFloor: Boolean
    get() = podcastMid != null && (color?.alpha != 1f || podcastMid.alpha != 1f)

/** [alpha] is for a ground that [fadesAsOneRect]; any other is drawn whole. */
private fun DrawScope.drawGround(ground: ResolvedPageGround, alpha: Float = 1f) {
    val base = ground.color
    if (base != null) {
        if (ground.podcastMid != null) {
            if (ground.podcastNeedsFloor) drawRect(RiffRedesignPodcasts.groundFloor)
            // Under its last stop the gradient is one flat colour, so that part is a plain rectangle: a gradient over the whole
            // window was a third of the cost of drawing Podcasts. They meet on a whole pixel and never overlap, so they fade as one.
            val floorTop = ceil(size.height * ground.podcastFloorStop).coerceIn(0f, size.height)
            drawRect(
                topLeft = Offset.Zero,
                size = Size(size.width, floorTop),
                alpha = alpha,
                brush = Brush.verticalGradient(
                    RiffOpacity.transparent to base,
                    ground.podcastMidStop to ground.podcastMid,
                    ground.podcastFloorStop to RiffRedesignPodcasts.groundFloor,
                    RiffOpacity.opaque to RiffRedesignPodcasts.groundFloor,
                    startY = 0f,
                    endY = size.height,
                ),
            )
            drawRect(RiffRedesignPodcasts.groundFloor, Offset(0f, floorTop), Size(size.width, size.height - floorTop), alpha = alpha)
        } else if (ground.moodWash) {
            val midColor = lerp(Color.Black, base, RiffRedesignBrowse.groundMidMix)
            drawRect(
                Brush.verticalGradient(
                    RiffOpacity.transparent to base,
                    RiffRedesignBrowse.groundMidStop to midColor,
                    RiffRedesignBrowse.groundBottomStop to RiffRedesignBrowse.groundBottom,
                    RiffOpacity.opaque to RiffRedesignBrowse.groundBottom,
                ),
            )
            val highlight = lerp(base, Color.White, RiffRedesignBrowse.groundHighlightWhiteMix)
            val radius = (size.width * RiffRedesignBrowse.groundHighlightRadiusFraction).coerceAtLeast(RiffOpacity.opaque)
            drawRect(
                Brush.radialGradient(
                    colors = listOf(highlight, Color.Transparent),
                    center = Offset(size.width * RiffRedesignBrowse.groundHighlightCenterX, RiffOpacity.transparent),
                    radius = radius,
                ),
            )
        } else {
            drawRect(base, alpha = alpha)
        }
    }
    if (ground.bottomShadeAlpha > RiffRedesignShell.alphaMinVisible) {
        drawRect(
            Brush.verticalGradient(
                listOf(Color.Transparent, Color.Black.copy(alpha = ground.bottomShadeAlpha)),
            ),
        )
    }
}

/**
 * Draws the animated page ground (dark glow, cover colour, fixed colour, or Home mood tint with bottom shade)
 * eased over [RiffPageColour.EASE_MS] respecting [LocalMotionPolicy].
 *
 * A7 (23 December 2026): each ground is a finished picture of its own, and a change fades the new one in over the old one.
 * Easing the colour while the shape switched at once made the middle of the window flash when leaving Podcasts.
 */
@Composable
internal fun PageGround(
    spec: PageGroundSpec,
    modifier: Modifier = Modifier,
    drawDarkGlow: Boolean = false,
    /** The window's own ground, under every page: it tells the shell when nothing of its glow can be seen. */
    coversShell: Boolean = false,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val motion = LocalMotionPolicy.current
    val resolved = resolvePageGround(spec)
    val grounds = remember { androidx.compose.runtime.mutableStateListOf(ShownGround(resolved, Animatable(1f))) }
    val shell = LocalShellPageTint.current
    LaunchedEffect(resolved, motion.reduced) {
        if (coversShell && grounds.last().ground != resolved) shell?.covered = false
        if (grounds.last().ground != resolved) {
            if (grounds.size >= MAX_GROUNDS) grounds.removeAt(0)
            grounds += ShownGround(resolved, Animatable(if (motion.reduced) 1f else 0f))
        }
        grounds.last().alpha.animateTo(1f, GlassMotion.timed(RiffPageColour.EASE_MS, motion))
        while (grounds.size > 1) grounds.removeAt(0)
        if (coversShell) shell?.covered = resolved.color?.alpha == 1f
    }
    if (coversShell && shell != null) DisposableEffect(shell) { onDispose { shell.covered = false } }
    val providedTint = resolved.color ?: LocalPageTint.current
    CompositionLocalProvider(LocalPageTint provides providedTint) {
        Box(
            modifier.drawWithCache {
                val glowBrushes = if (drawDarkGlow) {
                    LivingGlowBrushes(
                        LivingGlow(ambientPalettes.first(), RiffOpacity.opaque),
                        size.width.coerceAtLeast(RiffOpacity.opaque),
                        size.height.coerceAtLeast(RiffOpacity.opaque),
                    )
                } else null
                onDrawBehind {
                    if (glowBrushes != null) {
                        drawRect(Color.Black)
                        glowBrushes.draw(this)
                    }
                    drawGrounds(grounds)
                }
            },
            content = content,
        )
    }
}

/**
 * Redesign v2 §6 bottom fade (`shell.css .fade-bottom`), drawn as a gradient: 150 dp, 62% black up to clear, visible whenever
 * [showBottomFade] is true. The top fade was removed at the owner's request.
 */
@Composable
internal fun PageEdgeFades(
    showBottomFade: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!showBottomFade) return
    Box(
        modifier
            .fillMaxSize()
            .drawBehind {
                val bottomH = RiffRedesignShell.fadeBottomHeight.toPx().coerceAtMost(size.height)
                val startY = (size.height - bottomH).coerceAtLeast(RiffOpacity.transparent)
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = RiffRedesignShell.fadeBottomAlpha)),
                        startY = startY,
                        endY = size.height,
                    ),
                    topLeft = androidx.compose.ui.geometry.Offset(RiffOpacity.transparent, startY),
                    size = androidx.compose.ui.geometry.Size(size.width, bottomH),
                )
            },
    )
}
