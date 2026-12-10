package com.musicglass.personal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil3.request.ImageRequest
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage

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
