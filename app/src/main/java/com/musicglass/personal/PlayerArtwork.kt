package com.musicglass.personal

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.platform.testTag
import coil3.compose.AsyncImage
import coil3.request.ImageRequest

/** Subtle full-bleed zoom while a song plays; pausing zooms optically out to 1f with zero borders. */
internal const val PLAYING_HERO_SCALE = 1.05f

/** True when a loaded song is playing (or buffering to play) in the settled player, so its cover/video sits at [PLAYING_HERO_SCALE]. */
internal fun heroArtworkZoomed(
    loaded: Boolean,
    interactive: Boolean,
    playing: Boolean,
    wantsPlayback: Boolean,
    queueOpen: Boolean,
): Boolean = loaded && interactive && (playing || wantsPlayback) && !queueOpen

/** Target scale for the hero cover art or video: [PLAYING_HERO_SCALE] while playing, 1f when paused or transitioning. */
internal fun heroArtworkScale(zoomed: Boolean): Float = if (zoomed) PLAYING_HERO_SCALE else 1f

/**
 * Isolates the borderless optical zoom animation around the player's hero cover art or video so transport state changes
 * never recompose the rest of [NowPlayingPanel]. The viewport stays full-bleed (`clipToBounds`) at all times: playing
 * holds at [PLAYING_HERO_SCALE] and pausing smoothly zooms out to `1f`. Native [SurfaceView] videos ([nativeSurface] = true)
 * receive the animated scale directly so SurfaceFlinger scales the video layer without reallocating buffers.
 */
@Composable
internal fun HeroPauseZoom(
    playback: PlaybackGateway,
    loaded: Boolean,
    interactive: Boolean,
    queueOpen: Boolean,
    nativeSurface: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (videoScale: Float) -> Unit,
) {
    val interactiveNow by rememberUpdatedState(interactive)
    val queueOpenNow by rememberUpdatedState(queueOpen)
    val zoomed by remember(playback, loaded) {
        derivedStateOf {
            val s = playback.state
            heroArtworkZoomed(loaded, interactiveNow, s.playing, s.wantsPlayback, queueOpenNow)
        }
    }
    val motion = LocalMotionPolicy.current
    val scaleState = animateFloatAsState(
        targetValue = heroArtworkScale(zoomed),
        animationSpec = GlassMotion.artworkPause(motion),
        visibilityThreshold = GlassMotion.ARTWORK_PAUSE_THRESHOLD,
        label = "hero pause scale",
    )
    if (nativeSurface) {
        Box(modifier.clipToBounds().testTag("player_hero_media")) {
            content(scaleState.value)
        }
    } else {
        Box(modifier.clipToBounds().testTag("player_hero_media")) {
            Box(Modifier.matchParentSize().graphicsLayer {
                val scale = scaleState.value
                scaleX = scale
                scaleY = scale
            }) {
                content(1f)
            }
        }
    }
}

/**
 * Whether the cover dissolves to its right edge instead of its bottom: the player turned sideways, where the cover fills
 * the left side and fades into the controls (owner, 10 December 2026).
 */
internal val LocalCoverFadeSideways = androidx.compose.runtime.compositionLocalOf { false }

internal fun playerBackground(color:Color=DEFAULT_ARTWORK_COLOR) = Brush.verticalGradient(
    0f to color.readableArtworkTone(), .48f to color.readableArtworkTone(), 1f to color.readableArtworkTone())

@Composable
internal fun PlayerArtwork(url: String?, modifier: Modifier = Modifier, blend: Float = 1f) = PlayerArtwork(url, modifier) { blend }

/**
 * [blend] is read only while drawing (5.2), so a morph that moves it every frame does not recompose the artwork; so is
 * [edge], how many pixels the other free edge melts over while the cover is smaller than the player around it.
 */
@Composable
internal fun PlayerArtwork(url: String?, modifier: Modifier = Modifier, edge: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Float = { 0f }, blend: () -> Float) {
    val sideways=LocalCoverFadeSideways.current
    // A morph changes layout constraints every frame; keep its bitmap request dimensions stable.
    val image=rememberSteadyCover(url,1024)
    AsyncImage(model = image.request, contentDescription = null, contentScale = ContentScale.Crop, onSuccess = image.onSuccess,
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
                    val soft = edge()
                    if (soft >= .5f) {
                        val end = if (sideways) size.height else size.width
                        val stopsAcross = arrayOf(0f to Color.White, .25f to Color.White.copy(alpha = .84f), .5f to Color.White.copy(alpha = .5f),
                            .75f to Color.White.copy(alpha = .16f), 1f to Color.Transparent)
                        drawRect(if (sideways) Brush.verticalGradient(*stopsAcross, startY = end - soft, endY = end)
                            else Brush.horizontalGradient(*stopsAcross, startX = end - soft, endX = end), blendMode = BlendMode.DstIn)
                    }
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
