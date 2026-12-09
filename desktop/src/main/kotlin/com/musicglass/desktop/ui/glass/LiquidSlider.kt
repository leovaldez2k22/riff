package com.musicglass.desktop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlin.math.roundToInt

/** Recovery R4.4: a slider lies along its track (the kit) or stands up it (the volume pill, Step 7). */
internal enum class LiquidSliderOrientation { Horizontal, Vertical }

/**
 * Where the thumb's leading edge sits along a [track]-long slider with a [thumb]-long thumb: 0 at the start and
 * `track − thumb` at the end, in both orientations. The pure part of the drawing, so the mapping is testable.
 */
internal fun liquidThumbOffset(fraction: Float, track: Float, thumb: Float): Float =
    ((track - thumb).coerceAtLeast(0f) * fraction.coerceIn(0f, 1f))

/**
 * Audit S16 (owner, 20 November): the value under a pointer [at] this far along the track. The thumb's centre travels
 * from half a thumb in to half a thumb short of the end, and so does the input, so the thumb sits under the pointer;
 * a click in either outer half-thumb picks that end. A track no longer than the thumb reads its middle.
 */
internal fun liquidFractionAt(at: Float, track: Float, thumb: Float): Float {
    val travel = track - thumb
    if (travel <= 0f) return .5f
    return ((at - thumb / 2f) / travel).coerceIn(0f, 1f)
}

/** The filled share of the track: up to the thumb's centre, so fill, thumb and pointer meet. */
internal fun liquidFillShare(fraction: Float, track: Float, thumb: Float): Float =
    if (track <= 0f) 0f else ((thumb / 2f + liquidThumbOffset(fraction, track, thumb)) / track).coerceIn(0f, 1f)

/**
 * Recovery R4.4: the phone's slider, drawn as Kyant glass. A 6 dp track, grey at 36 % with the accent filled up to
 * [fraction], and a `Control`-glass thumb 40×24 (24×40 when vertical). While [held] the thumb grows
 * ×[RiffLiquidSlider.PRESSED_SCALE] from its centre; the swell happens in a graphics layer, so the track never moves.
 * Reduced motion and Solid keep the thumb at rest.
 *
 * The caller owns the gesture and the semantics, as the kit's `RiffSlider` does.
 */
@Composable
internal fun LiquidSliderFace(fraction: Float, held: Boolean,
    orientation: LiquidSliderOrientation = LiquidSliderOrientation.Horizontal, modifier: Modifier = Modifier) {
    val motion = LocalMotionPolicy.current
    val accent = LocalAccent.current
    val quality = LocalGlassStyle.current.quality
    val solid = quality == GlassQuality.Solid
    // UI-16: only Full draws Kyant's thumb; Frost and Reduced use the lightweight face, Solid the opaque one.
    val kyantThumb = liquidThumbUsesKyant(quality)
    val press by animateFloatAsState(if (held && !motion.reduced && !solid) 1f else 0f,
        GlassMotion.settle(motion), label = "liquid slider thumb")
    val horizontal = orientation == LiquidSliderOrientation.Horizontal
    val thumb = if (horizontal) RiffLiquidSlider.thumb else RiffLiquidSlider.thumb.flipped()
    val capsule = RoundedCornerShape(50)
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val trackLength: Dp = if (horizontal) maxWidth else maxHeight
        val thumbLength: Dp = if (horizontal) thumb.width else thumb.height
        val trackPx = with(density) { trackLength.toPx() }
        val thumbPx = with(density) { thumbLength.toPx() }
        // Audit A1: standing up, the value grows upward, so the thumb's offset from the top is the remaining share.
        val travel = liquidThumbOffset(if (horizontal) fraction else 1f - fraction.coerceIn(0f, 1f), trackPx, thumbPx)
        val f = liquidFillShare(fraction, trackPx, thumbPx)
        // Track 13 perf: only allocate per-slider offscreen FBO and Kyant lens shader while held/pressed.
        val liveLens = kyantThumb && (press > 0.01f || held)
        val trackBackdrop = if (liveLens) rememberLayerBackdrop() else null
        val shellBackdrop = if (liveLens) LocalRiffBackdrop.current?.kyant else null
        val thumbBackdrop = if (trackBackdrop != null && shellBackdrop != null) {
            rememberCombinedBackdrop(
                shellBackdrop,
                rememberBackdrop(trackBackdrop) { drawBackdrop ->
                    val sX = 0.67f + 0.33f * press
                    val sY = press.coerceAtLeast(0.15f)
                    scale(sX, sY) { drawBackdrop() }
                },
            )
        } else {
            trackBackdrop
        }
        Box(Modifier.matchParentSize().then(if (trackBackdrop != null) Modifier.layerBackdrop(trackBackdrop) else Modifier)) {
            Box(
                Modifier.align(Alignment.Center)
                    .then(if (horizontal) Modifier.fillMaxWidth().height(RiffLiquidSlider.track)
                    else Modifier.fillMaxHeight().width(RiffLiquidSlider.track))
                    .background(RiffLiquidSlider.trackColour, capsule),
            )
            Box(
                Modifier.align(if (horizontal) Alignment.CenterStart else Alignment.BottomCenter)
                    .then(if (horizontal) Modifier.fillMaxWidth(f).height(RiffLiquidSlider.track)
                    else Modifier.fillMaxHeight(f).width(RiffLiquidSlider.track))
                    .background(accent, capsule),
            )
        }
        val grow = 1f + (RiffLiquidSlider.PRESSED_SCALE - 1f) * press
        val place = if (horizontal) Modifier.align(Alignment.CenterStart).offset { IntOffset(travel.roundToInt(), 0) }
        else Modifier.align(Alignment.TopCenter).offset { IntOffset(0, travel.roundToInt()) }
        Box(place.size(thumb).graphicsLayer { scaleX = grow; scaleY = grow }) {
            when {
                solid -> Box(Modifier.matchParentSize().background(RiffColors.white, capsule))
                !liveLens -> Box(Modifier.matchParentSize()
                    .riffLightweightGlass(RiffGlassRole.Control, capsule, tint = RiffLiquidThumb.surfaceColor(press)))
                else -> {
                    // Authentic Kyant 2.0.1 LiquidSlider thumb (Full only, D18): refracts the glowing accent rail + shell.
                    Box(
                        Modifier.matchParentSize().drawBackdrop(
                            backdrop = checkNotNull(thumbBackdrop),
                            shape = { capsule },
                            effects = {
                                blur(RiffLiquidSlider.blur.toPx() * (1f - press))
                                val lensFactor = 0.35f + 0.65f * press
                                lens(
                                    RiffLiquidSlider.lensHeight.toPx() * lensFactor,
                                    RiffLiquidSlider.lensAmount.toPx() * lensFactor,
                                    depthEffect = true,
                                    chromaticAberration = true,
                                )
                            },
                            highlight = {
                                Highlight.Ambient.copy(
                                    width = Highlight.Ambient.width / 1.5f,
                                    blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                                    alpha = RiffLiquidThumb.highlightAlpha(press),
                                )
                            },
                            shadow = {
                                Shadow(
                                    radius = RiffLiquidSlider.shadow,
                                    color = RiffLiquidThumb.shadowColor,
                                )
                            },
                            innerShadow = {
                                InnerShadow(
                                    radius = RiffLiquidSlider.shadow * press,
                                    alpha = press,
                                )
                            },
                            onDrawSurface = {
                                drawRect(RiffLiquidThumb.surfaceColor(press))
                            },
                        ),
                    )
                }
            }
        }
    }
}
/** The same capsule, standing up: 40×24 becomes 24×40. */
private fun DpSize.flipped() = DpSize(height, width)
