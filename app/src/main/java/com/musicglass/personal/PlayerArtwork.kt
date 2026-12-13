package com.musicglass.personal

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import coil3.compose.AsyncImage
import coil3.request.ImageRequest

/** Subtle zoom-out applied to the song cover art or video while playback is paused. */
internal const val PAUSED_HERO_SCALE = .94f

/** True when a loaded song is paused in the settled player, so its cover art or video gently zooms out. */
internal fun heroArtworkPaused(
    loaded: Boolean,
    interactive: Boolean,
    playing: Boolean,
    wantsPlayback: Boolean,
    queueOpen: Boolean,
): Boolean = loaded && interactive && !playing && !wantsPlayback && !queueOpen

/** Target scale for the hero cover art or video: [PAUSED_HERO_SCALE] while paused, 1f while playing or transitioning. */
internal fun heroArtworkScale(paused: Boolean): Float = if (paused) PAUSED_HERO_SCALE else 1f

/** Corner rounding fraction in 0..1 corresponding to [scale] between 1f (full bleed) and [PAUSED_HERO_SCALE]. */
internal fun heroArtworkCornerFraction(scale: Float): Float =
    ((1f - scale) / (1f - PAUSED_HERO_SCALE)).coerceIn(0f, 1f)

/**
 * Isolates the pause/play zoom-out animation around the player's hero cover art or video so transport state changes
 * never recompose the rest of [NowPlayingPanel]. Native [SurfaceView] videos ([nativeSurface] = true) receive the
 * animated scale and corner radius directly so SurfaceFlinger scales the video layer without reallocating buffers.
 */
@Composable
internal fun HeroPauseZoom(
    playback: PlaybackGateway,
    loaded: Boolean,
    interactive: Boolean,
    queueOpen: Boolean,
    nativeSurface: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (videoScale: Float, videoCornerPx: Float) -> Unit,
) {
    val interactiveNow by rememberUpdatedState(interactive)
    val queueOpenNow by rememberUpdatedState(queueOpen)
    val paused by remember(playback, loaded) {
        derivedStateOf {
            val s = playback.state
            heroArtworkPaused(loaded, interactiveNow, s.playing, s.wantsPlayback, queueOpenNow)
        }
    }
    val motion = LocalMotionPolicy.current
    val scaleState = animateFloatAsState(
        targetValue = heroArtworkScale(paused),
        animationSpec = GlassMotion.artworkPause(motion),
        label = "hero pause scale",
    )
    val maxCornerPx = with(LocalDensity.current) { RiffPlayer.pauseArtworkCorner.toPx() }
    if (nativeSurface) {
        val scale = scaleState.value
        Box(modifier.testTag("player_hero_media")) {
            content(scale, maxCornerPx * heroArtworkCornerFraction(scale))
        }
    } else {
        Box(modifier.testTag("player_hero_media").graphicsLayer {
            val scale = scaleState.value
            scaleX = scale
            scaleY = scale
            val corner = maxCornerPx * heroArtworkCornerFraction(scale)
            if (corner > .5f) {
                shape = RoundedCornerShape(corner)
                clip = true
            }
        }) {
            content(1f, 0f)
        }
    }
}

/**
 * Whether the cover dissolves to its right edge instead of its bottom: the player turned sideways, where the cover fills
 * the left side and fades into the controls (owner, 10 December 2026).
 */
internal val LocalCoverFadeSideways = androidx.compose.runtime.compositionLocalOf { false }

internal fun playerBackground(color:Color=Color(0xFF283444)) = Brush.verticalGradient(
    0f to color.readableArtworkTone(), .48f to color.readableArtworkTone(), 1f to color.readableArtworkTone())

@Composable
internal fun PlayerArtwork(url: String?, modifier: Modifier = Modifier, blend: Float = 1f) = PlayerArtwork(url, modifier) { blend }

/** [blend] is read only while drawing (5.2), so a morph that moves it every frame does not recompose the artwork. */
@Composable
internal fun PlayerArtwork(url: String?, modifier: Modifier = Modifier, blend: () -> Float) {
    val context=LocalContext.current
    val sideways=LocalCoverFadeSideways.current
    // A morph changes layout constraints every frame; keep its bitmap request dimensions stable.
    val image=remember(url,context) {ImageRequest.Builder(context).data(url).size(1024).build()}
    AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop,
        modifier = modifier.clipToBounds().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val stops = arrayOf(
                    0f to Color.White, .40f to Color.White,
                    .60f to Color.White.copy(alpha = .85f),
                    .76f to Color.White.copy(alpha = .40f),
                    .92f to Color.White.copy(alpha = .04f),
                    1f to Color.Transparent)
                val fullFade = if (sideways) Brush.horizontalGradient(*stops) else Brush.verticalGradient(*stops)
                onDrawWithContent {
                    drawContent()
                    val fade = blend().coerceIn(0f, 1f)
                    if (fade <= 0.001f) return@onDrawWithContent
                    val partial = arrayOf(
                        0f to Color.White, .40f to Color.White,
                        .60f to Color.White.copy(alpha = 1f - .15f * fade),
                        .76f to Color.White.copy(alpha = 1f - .60f * fade),
                        .92f to Color.White.copy(alpha = 1f - .96f * fade),
                        1f to Color.White.copy(alpha = 1f - fade))
                    val brush = if (fade >= 0.999f) fullFade
                        else if (sideways) Brush.horizontalGradient(*partial) else Brush.verticalGradient(*partial)
                    drawRect(brush, blendMode = BlendMode.DstIn)
                }
            })
}
