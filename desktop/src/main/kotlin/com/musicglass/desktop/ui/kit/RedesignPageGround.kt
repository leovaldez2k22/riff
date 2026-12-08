package com.musicglass.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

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
    val latest by rememberUpdatedState(spec)
    SideEffect { host.spec = spec }
    DisposableEffect(host) {
        onDispose {
            if (host.spec == latest) host.spec = PageGroundSpec.DarkGlow
        }
    }
}

/**
 * Draws the animated page ground (dark glow, cover colour, fixed colour, or Home mood tint with bottom shade)
 * eased over [RiffPageColour.EASE_MS] (500 ms) respecting [LocalMotionPolicy].
 */
@Composable
internal fun PageGround(
    spec: PageGroundSpec,
    modifier: Modifier = Modifier,
    drawDarkGlow: Boolean = false,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val motion = LocalMotionPolicy.current
    val resolved = resolvePageGround(spec)
    val baseColor by animateColorAsState(
        targetValue = resolved.color ?: Color.Transparent,
        animationSpec = GlassMotion.timed(RiffPageColour.EASE_MS, motion),
        label = "page ground colour",
    )
    val shadeAlpha by animateFloatAsState(
        targetValue = resolved.bottomShadeAlpha,
        animationSpec = GlassMotion.timed(RiffPageColour.EASE_MS, motion),
        label = "page ground bottom shade",
    )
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
                    if (baseColor.alpha > RiffRedesignShell.alphaMinVisible) {
                        if (resolved.podcastMid != null) {
                            drawRect(RiffRedesignPodcasts.groundFloor)
                            drawRect(
                                Brush.verticalGradient(
                                    RiffOpacity.transparent to baseColor,
                                    resolved.podcastMidStop to resolved.podcastMid,
                                    resolved.podcastFloorStop to RiffRedesignPodcasts.groundFloor,
                                    RiffOpacity.opaque to RiffRedesignPodcasts.groundFloor,
                                ),
                            )
                        } else if (resolved.moodWash) {
                            val midColor = lerp(Color.Black, baseColor, RiffRedesignBrowse.groundMidMix)
                            drawRect(
                                Brush.verticalGradient(
                                    RiffOpacity.transparent to baseColor,
                                    RiffRedesignBrowse.groundMidStop to midColor,
                                    RiffRedesignBrowse.groundBottomStop to RiffRedesignBrowse.groundBottom,
                                    RiffOpacity.opaque to RiffRedesignBrowse.groundBottom,
                                ),
                            )
                            val highlight = lerp(baseColor, Color.White, RiffRedesignBrowse.groundHighlightWhiteMix)
                            val radius = (size.width * RiffRedesignBrowse.groundHighlightRadiusFraction).coerceAtLeast(RiffOpacity.opaque)
                            drawRect(
                                Brush.radialGradient(
                                    colors = listOf(highlight, Color.Transparent),
                                    center = Offset(size.width * RiffRedesignBrowse.groundHighlightCenterX, RiffOpacity.transparent),
                                    radius = radius,
                                ),
                            )
                        } else {
                            drawRect(baseColor)
                        }
                    }
                    if (shadeAlpha > RiffRedesignShell.alphaMinVisible) {
                        drawRect(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = shadeAlpha)),
                            ),
                        )
                    }
                }
            },
            content = content,
        )
    }
}

/** Shell-level scroll indicator so the 96 dp top fade appears only once the active page has scrolled. */
internal class PageScrollHost {
    var scrolled by mutableStateOf(false)
}

internal val LocalPageScrollHost = staticCompositionLocalOf<PageScrollHost?> { null }

/** Reports whether the current page has scrolled away from its top edge so [PageEdgeFades] can show the top fade. */
@Composable
internal fun ReportPageScrolled(scrolled: Boolean) {
    val host = LocalPageScrollHost.current ?: return
    SideEffect { host.scrolled = scrolled }
    DisposableEffect(host) {
        onDispose { host.scrolled = false }
    }
}

/**
 * Redesign v2 §6 top and bottom scroll fades drawn directly as vertical gradients (no `CompositingStrategy.Offscreen`):
 * - Top fade (`01-home.html .fade-top`): 96 dp, 72% black down to clear, visible only when [scrolled] is true.
 * - Bottom fade (`shell.css .fade-bottom`): 150 dp, 62% black up to clear, visible whenever [showBottomFade] is true.
 */
@Composable
internal fun PageEdgeFades(
    scrolled: Boolean,
    showBottomFade: Boolean,
    modifier: Modifier = Modifier,
) {
    val motion = LocalMotionPolicy.current
    val topAlpha by animateFloatAsState(
        targetValue = if (scrolled) RiffRedesignShell.fadeTopAlpha else RiffOpacity.transparent,
        animationSpec = GlassMotion.timed(GlassMotion.pressMs, motion),
        label = "page top fade",
    )
    Box(
        modifier
            .fillMaxSize()
            .drawBehind {
                if (topAlpha > RiffRedesignShell.alphaMinVisible) {
                    val topH = RiffRedesignShell.fadeTopHeight.toPx().coerceAtMost(size.height)
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = topAlpha), Color.Transparent),
                            startY = RiffOpacity.transparent,
                            endY = topH,
                        ),
                        size = androidx.compose.ui.geometry.Size(size.width, topH),
                    )
                }
                if (showBottomFade) {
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
                }
            },
    )
}
