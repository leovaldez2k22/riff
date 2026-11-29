package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.musicglass.desktop.automix.SongShape
import com.musicglass.desktop.automix.SongShapeStore
import com.musicglass.desktop.automix.songShapeKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The other song heard during an Automix blend: [incoming] when it is the one fading in. */
internal data class BlendPartner(val song: SongItem, val incoming: Boolean, val shape: SongShape? = null,
    val artwork: ImageBitmap? = null, val blendLengthMs: Long = 6_000)

/**
 * The song's shape, once the audio worker has measured it (it waits for the whole song to load). Read from the data
 * folder's `song-shapes`, looked for again every few seconds until it is there.
 */
/** Renders and tests hand the player their own shapes here instead of the data folder's. */
internal val LocalSongShapes = staticCompositionLocalOf<((SongItem) -> SongShape?)?> { null }

@Composable
internal fun rememberSongShape(track: SongItem?, active: Boolean = true): SongShape? {
    LocalSongShapes.current?.let { given -> return track?.let(given) }
    val key = remember(track?.playbackSource) { track?.playbackSource?.let(::songShapeKey) }
    return produceState<SongShape?>(null, key, active) {
        if (key == null) return@produceState
        val store = SongShapeStore(java.io.File(DesktopPaths.root, "song-shapes"))
        val initial = withContext(Dispatchers.IO) { store.read(key) }
        if (initial != null || !active) {
            value = initial
            return@produceState
        }
        repeat(30) {
            delay(RiffTurntable.shapePollMs)
            val shape = withContext(Dispatchers.IO) { store.read(key) }
            if (shape != null) { value = shape; return@produceState }
        }
    }.value
}

/**
 * The full player's deck (owner, 19 November, pick 10): one record, or two side by side while Automix blends one song
 * into the next, the outgoing on the left and the incoming on the right, with a crossfader between them that slides
 * across as the blend goes on. When the blend ends the outgoing record leaves and the incoming one takes the deck.
 */
@Composable
internal fun TurntableStage(
    track: SongItem, artwork: ImageBitmap?, shape: SongShape?, playing: Boolean, liked: Boolean, position: State<Long>,
    partner: BlendPartner?, partnerPosition: State<Long>,
    onSeek: (Long) -> Unit, onTogglePlay: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit, onLike: () -> Unit,
    modifier: Modifier = Modifier,
    animating: Boolean = false,
) {
    val motion = LocalMotionPolicy.current
    var leaving by remember { mutableStateOf<BlendPartner?>(null) }
    val split = remember { Animatable(if (partner != null) 1f else 0f) }
    LaunchedEffect(partner?.song?.id) {
        if (partner != null) {
            leaving = partner
            if (motion.reduced) split.snapTo(1f) else split.animateTo(1f, tween(RiffTurntable.splitMs))
        } else {
            if (motion.reduced) split.snapTo(0f) else split.animateTo(0f, tween(RiffTurntable.splitMs))
            leaving = null
        }
    }
    val other = partner ?: leaving
    // The blend's progress: the outgoing song's last [BlendPartner.blendLengthMs] run the knob from left to right.
    val blend by remember(other) {
        derivedStateOf {
            if (other == null) 0f else {
                val outgoingAt = if (other.incoming) position.value else partnerPosition.value
                val outgoing = if (other.incoming) track else other.song
                val left = (outgoing.durationMs - outgoingAt).coerceAtLeast(0L).toFloat()
                (1f - left / other.blendLengthMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
            }
        }
    }
    BoxWithConstraints(modifier) {
    // Two decks are half as wide, so the row shrinks to their height and the crossfader sits right under the records.
    val pairHeight = minOf(maxHeight - RiffTurntable.faderHeight, maxWidth / RiffTurntable.blendAspect)
    val rowHeight = maxHeight + (pairHeight - maxHeight) * split.value
    Column(Modifier.fillMaxSize(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
        Row(Modifier.height(rowHeight).fillMaxWidth()) {
            // The outgoing record first, so each keeps its side as the presented song changes mid-blend.
            val decks = buildList {
                if (other != null && !other.incoming) add(false)
                add(true)
                if (other != null && other.incoming) add(false)
            }
            decks.forEach { main ->
                val song = if (main) track else checkNotNull(other).song
                key(song.id) {
                    val share = if (main) 1f else split.value.coerceAtLeast(RiffTurntable.splitFloor)
                    Box(Modifier.weight(share).fillMaxHeight().graphicsLayer { alpha = if (main) 1f else split.value }) {
                        if (main) Turntable(track, artwork, playing, liked, position, onSeek, onTogglePlay, onNext,
                            onPrevious, onLike, Modifier.fillMaxSize(), shape = shape, animating = animating)
                        else Turntable(song, other?.artwork, playing, false, partnerPosition, onSeek = {},
                            onTogglePlay = onTogglePlay, onNext = {}, onPrevious = {}, onLike = {},
                            modifier = Modifier.fillMaxSize().semantics { contentDescription = "Blending turntable" },
                            shape = other?.shape, animating = animating)
                    }
                }
            }
        }
        if (other != null) Crossfader(blend, Modifier.fillMaxWidth().height(RiffTurntable.faderHeight)
            .graphicsLayer { alpha = split.value })
    }
    }
}

/** A DJ mixer's crossfader: its knob slides from the outgoing side (left) to the incoming side (right). */
@Composable
private fun Crossfader(progress: Float, modifier: Modifier) {
    Box(modifier.semantics { contentDescription = "Automix crossfader ${(progress * 100).toInt()}%" },
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val width = size.width * RiffTurntable.faderShare
            val left = (size.width - width) / 2f
            val mid = size.height / 2f
            val slot = size.height * RiffTurntable.faderSlot
            drawRoundRect(RiffTurntable.metalShadow, Offset(left, mid - slot / 2f), Size(width, slot), CornerRadius(slot / 2f))
            for (k in 0..RiffTurntable.faderTicks) {
                val x = left + width * k / RiffTurntable.faderTicks
                drawLine(RiffTurntable.metalDark, Offset(x, mid - slot * 2f), Offset(x, mid - slot * 1.2f), 1f)
            }
            val knobWidth = size.height * RiffTurntable.faderKnob
            val x = left + width * progress.coerceIn(0f, 1f) - knobWidth / 2f
            drawRoundRect(Brush.verticalGradient(listOf(RiffTurntable.metalLight, RiffTurntable.metalMid, RiffTurntable.metalDark),
                startY = 0f, endY = size.height), Offset(x, 0f), Size(knobWidth, size.height), CornerRadius(knobWidth * .2f))
            drawLine(RiffTurntable.metalShadow, Offset(x + knobWidth / 2f, size.height * .2f),
                Offset(x + knobWidth / 2f, size.height * .8f), 2f)
        }
    }
}
