package com.musicglass.personal

import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImagePainter
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.crossfade

/*
 * The player as one surface between the bar and the whole screen (owner, 25 December 2026): the background fades in
 * whole as soon as the player leaves the bar, stays at its own size and place from there on, and the flying cover melts
 * into it at its free edges. Everything here is read in layout, drawing and layer blocks.
 */

/** Turned sideways, the cover's share of the player's width. */
internal const val WIDE_COVER_SHARE = .56f

/** How much of the player's background shows at [p]: whole long before the player is, so nothing shines through it. */
internal fun morphSurfaceAlpha(p: Float): Float = motionRamp(p, MORPH_MINI_HANDOFF_END, .18f)

/** How much of the player's rows shows at [p]: they come after the background they stand on. */
internal fun morphControlsAlpha(p: Float): Float = motionRamp(p, .08f, .63f)

/** How far the flying cover has turned from the bar's small, sharp picture into the player's melting one, at travel [t]. */
internal fun morphMelt(t: Float): Float = motionRamp(t, .04f, .3f)

/** What is left of the small picture's distance to the edges and of its round corners at travel [t]. */
internal fun morphInset(t: Float): Float = 1f - motionRamp(t, 0f, .35f)

/**
 * The first lines of the bar's small words and of the player's large ones. While one turns into the other they lie on
 * one line: each grows from its own top, so their letters stood apart and the title was seen twice half-way up.
 */
internal class MorphLine {
    var small by mutableFloatStateOf(Float.NaN)
    var large by mutableFloatStateOf(Float.NaN)
    /** How far down the words with their line at [own], drawn [scale] times their size, go at travel [t]. */
    fun shift(own: Float, scale: Float, t: Float): Float =
        if (small.isNaN() || large.isNaN()) 0f else small + (large - small) * t - own * scale
}

/** How wide the cover's free edge melts, for a [gap] to the player's edge: from nothing, so it has no first step. */
internal fun morphEdgePx(gap: Float, side: Float, melt: Float): Float =
    if (gap <= 0f || side <= 0f) 0f else minOf(gap * 4f, side * .45f) * melt.coerceIn(0f, 1f)

/** The copies in memory of the covers shown lately, by address. */
private val shownCovers = LruCache<String, MemoryCache.Key>(32)
/** Whether this cover has been on screen lately; until then nothing may count on it covering what is behind it. */
internal fun coverShown(url: String?): Boolean = url != null && shownCovers.get(url) != null

/** What a cover that is always on screen loads ([request]), and what it tells once it is there ([onSuccess]). */
internal class SteadyCover(val request: ImageRequest, val onSuccess: (AsyncImagePainter.State.Success) -> Unit)

/**
 * A cover that is never empty while the next one loads: the same picture at another size stands in for it, or the last
 * song's until the new one can fade in over it.
 */
@Composable
internal fun rememberSteadyCover(url: String?, px: Int? = null): SteadyCover {
    val context = LocalContext.current
    val motion = LocalMotionPolicy.current
    val last = remember { arrayOfNulls<MemoryCache.Key>(1) }
    return remember(url, px, context, motion) {
        val stand = url?.let(shownCovers::get) ?: last[0]
        SteadyCover(ImageRequest.Builder(context).data(url).apply { if (px != null) size(px); if (stand != null) placeholderMemoryCacheKey(stand) }
            .crossfade(if (motion.reduced) 0 else (GlassMotion.selectionMs * motion.scale).toInt()).build()) { state ->
            state.result.memoryCacheKey?.let { last[0] = it; if (url != null) shownCovers.put(url, it) }
        }
    }
}

/** Which moving cover's colours each song's background had, so a player opened again starts with them. */
private val movingCovers = LruCache<String, String>(10)
internal fun rememberMovingBackdrop(mediaId: String, key: String) { movingCovers.put(mediaId, key) }
internal fun forgetMovingBackdrop(mediaId: String) { movingCovers.remove(mediaId) }
internal fun movingBackdrop(mediaId: String): PlayerBackdropImages? = movingCovers.get(mediaId)?.let(::cachedPlayerBackdrop)
