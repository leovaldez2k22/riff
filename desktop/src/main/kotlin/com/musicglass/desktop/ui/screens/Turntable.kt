package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.musicglass.desktop.automix.SongShape
import com.musicglass.desktop.automix.turntableRpm
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The record's place in the deck, and the tonearm's geometry around it. All in pixels. */
internal data class DeckGeometry(val centre: Offset, val radius: Float) {
    val pivot: Offset get() = centre + Offset(radius * RiffTurntable.pivotX, radius * RiffTurntable.pivotY)
    val armLength: Float get() = radius * RiffTurntable.armLength
    val labelRect: Rect get() = Rect(centre, radius * RiffTurntable.label)

    /** The needle's point for a share of the song played: the outer groove at the start, the inner one at the end. */
    fun needleAt(progress: Float): Offset = needleOnRing(radius *
        (RiffTurntable.needleStart + (RiffTurntable.needleEnd - RiffTurntable.needleStart) * progress.coerceIn(0f, 1f)))

    /** Where a straight arm of [armLength] from the pivot meets the ring of radius [ring]: the lower-right crossing. */
    fun needleOnRing(ring: Float): Offset {
        val d = pivot - centre; val dist = d.getDistance(); val arm = armLength
        val along = (ring * ring - arm * arm + dist * dist) / (2 * dist)
        val across = sqrt(max(0f, ring * ring - along * along))
        val perpendicular = Offset(-d.y, d.x) / dist
        return centre + d * (along / dist) + perpendicular * across
    }

    /** The share of the song a needle at distance [ring] from the centre stands for, or null off the grooves. */
    fun progressForRing(ring: Float): Float? {
        val share = ring / radius
        if (share > RiffTurntable.grooveOuter + (1f - RiffTurntable.grooveOuter) || share < RiffTurntable.grooveInner) return null
        return ((RiffTurntable.needleStart - share) / (RiffTurntable.needleStart - RiffTurntable.needleEnd)).coerceIn(0f, 1f)
    }

    companion object {
        fun of(size: Size): DeckGeometry {
            val diameter = minOf(size.height * RiffTurntable.heightShare, size.width * RiffTurntable.widthShare)
            return DeckGeometry(Offset(size.width * RiffTurntable.centreX, size.height * RiffTurntable.centreY), diameter / 2f)
        }
    }
}

/** What the hand is doing to the deck. */
private sealed interface DeckHold {
    data object None : DeckHold
    /** Holding the tonearm: [point] is where the hand is. */
    data class Arm(val point: Offset) : DeckHold
    /** Holding the vinyl: [previewMs] is where the song would be on release. */
    data class Vinyl(val previewMs: Long) : DeckHold
}

/**
 * The full player's record (owner, 19 November; picks 1, 3, 4, 7 and 11 here, 2's scratch sound, 6, 8, 10 and 12 later).
 * The tonearm shows the song's progress and seeks when dragged and dropped on the record; lifting it off pauses. A drag
 * on the vinyl scrubs about eight seconds a turn (owner, 20 November: no sideways flick to skip songs). A click on the label plays or pauses, the record slowing to a stop and spinning back up; a double-click likes,
 * with a heart rising from the record. Under reduced motion the record does not spin or slide; everything else works.
 */
@Composable
internal fun Turntable(
    track: SongItem, artwork: ImageBitmap?, playing: Boolean, liked: Boolean, position: State<Long>,
    onSeek: (Long) -> Unit, onTogglePlay: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit, onLike: () -> Unit,
    modifier: Modifier = Modifier, dust: Boolean = false,
    /** The song's measured shape: section rings, grooves packed tighter where it is louder, and the spin's tempo. */
    shape: SongShape? = null,
    /** True while the Full Player open/close morph is in flight: pauses spin ticks and avoids frame-0 bitmap stalls. */
    animating: Boolean = false,
) {
    val motion = LocalMotionPolicy.current
    val scope = rememberCoroutineScope()
    val doubleTapMs = LocalViewConfiguration.current.doubleTapTimeoutMillis
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val speed = remember { Animatable(0f) }
    var angle by remember { mutableFloatStateOf(0f) }
    var hold by remember { mutableStateOf<DeckHold>(DeckHold.None) }
    val slide = remember { Animatable(0f) }
    val heart = remember { Animatable(0f) }
    var width by remember { mutableFloatStateOf(0f) }
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = RiffTurntable.labelTextSize, fontWeight = FontWeight.SemiBold,
        color = RiffColors.white.copy(alpha = RiffTurntable.labelText))
    val ring = remember(track.title, track.artist) { listOf(track.title, track.artist).filter(String::isNotBlank).joinToString(" · ").uppercase() }
    val grooves = remember(shape) { grooveRings(shape?.loudnessShare()) }
    // 6: a ring where each part of the song begins (the first part starts at the edge, so it has none).
    val duration = track.durationMs.coerceAtLeast(1L)
    val sections = remember(shape, duration) {
        shape?.sections.orEmpty().drop(1).filter { it.startMs in 1 until duration }
            .map { SectionRing(it.startMs, it.name, RiffTurntable.needleStart +
                (RiffTurntable.needleEnd - RiffTurntable.needleStart) * it.startMs.toFloat() / duration) }
    }
    var hovered by remember { mutableStateOf<SectionRing?>(null) }
    // 8: one turn a bar, so faster songs spin faster; 33 1/3 rpm until the tempo is known.
    val degreesPerSecond by rememberUpdatedState(turntableRpm(shape?.bpm) * RiffTurntable.degreesPerRpmSecond)
    val grain = remember { labelGrain() }
    val specks = remember { dustSpecks() }

    // 4: on play the record spins up; on pause it slows to a stop.
    LaunchedEffect(playing, motion.reduced) {
        speed.animateTo(if (playing && !motion.reduced) 1f else 0f,
            tween(if (playing) RiffTurntable.spinUpMs else RiffTurntable.spinDownMs))
    }
    LaunchedEffect(animating) {
        if (animating) return@LaunchedEffect
        var last = 0L
        while (true) {
            if (speed.value == 0f) { last = 0L; snapshotFlow { speed.value }.first { it > 0f } }
            withFrameNanos { now ->
                if (last != 0L && hold !is DeckHold.Vinyl)
                    angle = (angle + speed.value * degreesPerSecond * (now - last) / 1e9f) % 360f
                last = now
            }
        }
    }
    // 3: a new song's record slides in from the right .
    var firstTrack by remember { mutableStateOf(true) }
    LaunchedEffect(track.id) {
        if (firstTrack) { firstTrack = false; return@LaunchedEffect }
        if (motion.reduced || width == 0f) { slide.snapTo(0f); return@LaunchedEffect }
        if (slide.value == 0f) slide.snapTo(width)
        else slide.snapTo(-slide.value)
        slide.animateTo(0f, tween(RiffTurntable.slideMs))
    }

    BoxWithConstraints(modifier.semantics {
        contentDescription = "Turntable"
        if (sections.isNotEmpty()) customActions = sections.map { ring ->
            CustomAccessibilityAction("Jump to ${ring.name} at ${formatDuration(ring.startMs)}") { onSeek(ring.startMs); true }
        }
    }) {
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val canvasWidthPx = with(density) { maxWidth.toPx().roundToInt().coerceAtLeast(1) }
        val canvasHeightPx = with(density) { maxHeight.toPx().roundToInt().coerceAtLeast(1) }
        val cachedDeck = remember(canvasWidthPx, canvasHeightPx) {
            DeckGeometry.of(Size(canvasWidthPx.toFloat(), canvasHeightPx.toFloat()))
        }
        // Cap cached offscreen vinyl size to 440px max and reuse across open/close via TurntableBitmapCache so opening
        // Full Player never spikes frame 0 on HiDPI screens.
        val vinylScale = remember(canvasWidthPx, canvasHeightPx) {
            minOf(1f, 440f / maxOf(canvasWidthPx, canvasHeightPx).coerceAtLeast(1))
        }
        val vinylW = (canvasWidthPx * vinylScale).roundToInt().coerceAtLeast(1)
        val vinylH = (canvasHeightPx * vinylScale).roundToInt().coerceAtLeast(1)
        // Build the groove-heavy static vinyl bitmap off the UI thread during the first open flight so frame 0 has 0ms
        // stall; when settled (or cached from a prior open), read synchronously for instant availability and tests.
        val peekedVinyl = remember(vinylW, vinylH, grooves, sections, hovered) {
            if (vinylW < 8 || vinylH < 8) null else TurntableBitmapCache.peekVinyl(vinylW, vinylH, grooves, sections, hovered)
        }
        val asyncVinyl by produceState(initialValue = peekedVinyl, vinylW, vinylH, grooves, sections, hovered, animating) {
            if (vinylW < 8 || vinylH < 8) { value = null; return@produceState }
            TurntableBitmapCache.peekVinyl(vinylW, vinylH, grooves, sections, hovered)?.let { value = it; return@produceState }
            if (!animating) return@produceState
            value = withContext(Dispatchers.Default) {
                TurntableBitmapCache.vinyl(vinylW, vinylH, grooves, sections, hovered) {
                    val scaledDeck = DeckGeometry.of(Size(vinylW.toFloat(), vinylH.toFloat()))
                    ImageBitmap(vinylW, vinylH).also { bmp ->
                        CanvasDrawScope().draw(density, layoutDirection, Canvas(bmp), Size(vinylW.toFloat(), vinylH.toFloat())) {
                            drawVinylStatic(scaledDeck, grooves, sections, hovered)
                        }
                    }
                }
            }
        }
        val cachedVinyl = asyncVinyl ?: if (!animating && vinylW >= 8 && vinylH >= 8) {
            remember(vinylW, vinylH, grooves, sections, hovered) {
                TurntableBitmapCache.vinyl(vinylW, vinylH, grooves, sections, hovered) {
                    val scaledDeck = DeckGeometry.of(Size(vinylW.toFloat(), vinylH.toFloat()))
                    ImageBitmap(vinylW, vinylH).also { bmp ->
                        CanvasDrawScope().draw(density, layoutDirection, Canvas(bmp), Size(vinylW.toFloat(), vinylH.toFloat())) {
                            drawVinylStatic(scaledDeck, grooves, sections, hovered)
                        }
                    }
                }
            }
        } else null
        val labelSidePx = remember(cachedDeck.radius) { (cachedDeck.radius * RiffTurntable.label * 2f).roundToInt().coerceIn(1, 280) }
        // Defer cold label text rasterization by 1 frame after landing so it never stacks on the exact frame
        // kyantBackdropSource allocates its full-window GPU layer. When already cached (or not animating on mount), ready immediately.
        var labelReady by remember { mutableStateOf(!animating) }
        LaunchedEffect(animating) {
            if (!animating && !labelReady) {
                withFrameNanos {}
                labelReady = true
            }
        }
        val cachedLabel = if (labelSidePx < 8) null else if (animating || !labelReady) {
            remember(labelSidePx, artwork, track.dominantColor, ring) {
                TurntableBitmapCache.peekLabel(labelSidePx, artwork, track.dominantColor, ring)
            }
        } else {
            remember(labelSidePx, cachedDeck.radius, artwork, track.dominantColor, ring) {
                TurntableBitmapCache.label(labelSidePx, artwork, track.dominantColor, ring) {
                    val localDeck = DeckGeometry(Offset(labelSidePx / 2f, labelSidePx / 2f), labelSidePx / (2f * RiffTurntable.label))
                    ImageBitmap(labelSidePx, labelSidePx).also { bmp ->
                        CanvasDrawScope().draw(density, layoutDirection, Canvas(bmp), Size(labelSidePx.toFloat(), labelSidePx.toFloat())) {
                            drawRecordLabel(localDeck, artwork, track.dominantColor, grain) {
                                drawLabelText(localDeck, ring, measurer, labelStyle)
                            }
                        }
                    }
                }
            }
        }
        Canvas(Modifier.fillMaxSize().pointerInput(sections) {
            // 6: hovering over a ring names its part of the song.
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.type == PointerEventType.Exit) { hovered = null; continue }
                    val at = event.changes.firstOrNull()?.position ?: continue
                    val deck = DeckGeometry.of(Size(size.width.toFloat(), size.height.toFloat()))
                    hovered = ringAt(sections, deck, at)
                }
            }
        }.pointerInput(track.id, playing, liked, sections) {
            var pendingTap: Job? = null
            var lastTap = 0L
            awaitEachGesture {
                val down = awaitFirstDown()
                val deck = DeckGeometry.of(Size(size.width.toFloat(), size.height.toFloat()))
                val start = down.position
                val fromCentre = (start - deck.centre).getDistance()
                val duration = track.durationMs.coerceAtLeast(1L)
                val needle = deck.needleAt(position.value.toFloat() / duration)
                val onArm = (start - needle).getDistance() < deck.radius * RiffTurntable.armGrab
                val onLabel = fromCentre < deck.radius * RiffTurntable.label
                val onVinyl = fromCentre < deck.radius
                var dragging = false
                var turned = 0f
                var lastAngle = atan2(start.y - deck.centre.y, start.x - deck.centre.x)
                var point = start
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    point = change.position
                    if (!dragging && (point - start).getDistance() > touchSlop && (onArm || onVinyl)) dragging = true
                    if (dragging) {
                        change.consume()
                        if (onArm) hold = DeckHold.Arm(point)
                        else {
                            val now = atan2(point.y - deck.centre.y, point.x - deck.centre.x)
                            var step = now - lastAngle
                            if (step > PI) step -= (2 * PI).toFloat()
                            if (step < -PI) step += (2 * PI).toFloat()
                            lastAngle = now; turned += step
                            angle = (angle + step * 180f / PI.toFloat()) % 360f
                            val preview = (position.value + turned / (2 * PI.toFloat()) * RiffTurntable.scrubMsPerTurn).toLong()
                            hold = DeckHold.Vinyl(preview.coerceIn(0L, duration))
                        }
                    }
                }
                val held = hold
                hold = DeckHold.None
                when {
                    held is DeckHold.Arm -> {
                        // 1: dropped on the grooves it seeks there; lifted off the record it pauses.
                        val share = deck.progressForRing((point - deck.centre).getDistance())
                        if (share != null) onSeek((share * duration).toLong()) else if (playing) onTogglePlay()
                    }
                    held is DeckHold.Vinyl -> onSeek(held.previewMs)
                    // 6: a click on a section's ring jumps to where that part begins.
                    !dragging && !onLabel && ringAt(sections, deck, start) != null -> onSeek(checkNotNull(ringAt(sections, deck, start)).startMs)
                    !dragging && onLabel -> {
                        // 4 and 11: one click plays or pauses; a double-click likes, with a heart.
                        val tapAt = down.uptimeMillis
                        if (tapAt - lastTap < doubleTapMs && pendingTap?.isActive == true) {
                            pendingTap?.cancel(); pendingTap = null
                            if (!liked) onLike()
                            scope.launch { heart.snapTo(0f); heart.animateTo(1f, tween(RiffTurntable.heartMs)); heart.snapTo(0f) }
                        } else {
                            pendingTap = scope.launch { delay(doubleTapMs); onTogglePlay() }
                        }
                        lastTap = tapAt
                    }
                }
            }
        }) {
            width = size.width
            val deck = DeckGeometry.of(size)
            val shownMs = (hold as? DeckHold.Vinyl)?.previewMs ?: position.value
            // The part under the hand: the hovered ring, or where the held arm would drop.
            val held = hold
            val named = hovered ?: (held as? DeckHold.Arm)?.let { arm ->
                deck.progressForRing((arm.point - deck.centre).getDistance())?.let { share ->
                    sections.lastOrNull { it.startMs <= share * duration } } }
            translate(left = slide.value) {
                val useCached = cachedVinyl != null && cachedLabel != null && named == hovered
                if (useCached) {
                    drawImage(cachedVinyl, dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
                        filterQuality = FilterQuality.Medium)
                    drawRecordSpinning(deck, angle, cachedLabel, if (dust) specks else null)
                } else if (animating || !labelReady) {
                    drawRecordFlightPreview(deck, cachedVinyl, cachedLabel, artwork, track.dominantColor, angle)
                } else {
                    drawRecord(deck, angle, artwork, track.dominantColor, grooves, grain, if (dust) specks else null, sections, named) {
                        drawLabelText(deck, ring, measurer, labelStyle)
                    }
                }
                if (named != null) drawSectionName(deck, named, measurer, labelStyle)
            }
            val arm = hold
            val needle = when {
                arm is DeckHold.Arm -> {
                    val r = (arm.point - deck.centre).getDistance()
                    if (deck.progressForRing(r) != null) deck.needleOnRing(r) else deck.pivot +
                        (arm.point - deck.pivot) * (deck.armLength / (arm.point - deck.pivot).getDistance().coerceAtLeast(1f))
                }
                else -> deck.needleAt(shownMs.toFloat() / duration)
            }
            drawTonearm(deck, needle)
        }
        // 11: the heart rises from the record and fades.
        val rise = heart.value
        if (rise > 0f) {
            val deck = with(density) { DeckGeometry.of(Size(maxWidth.toPx(), maxHeight.toPx())) }
            val heartPx = with(density) { RiffTurntable.heartSize.toPx() }
            Box(Modifier.offset { IntOffset((deck.centre.x - heartPx / 2).roundToInt(),
                    (deck.centre.y - heartPx / 2 - rise * deck.radius * RiffTurntable.heartRise).roundToInt()) }
                .size(RiffTurntable.heartSize)
                .graphicsLayer { val fade = 1f - rise; alpha = fade
                    scaleX = RiffTurntable.heartScale + rise * RiffTurntable.heartScale; scaleY = scaleX }) {
                RiffLikeIcon(true, LocalAccent.current, Modifier.fillMaxSize())
            }
        }
    }
}

/** A section's ring: where its part begins, its guessed name, and its distance from the centre as a share of R. */
internal data class SectionRing(val startMs: Long, val name: String, val share: Float)

/** The ring within reach of [point], if any. */
private fun ringAt(sections: List<SectionRing>, deck: DeckGeometry, point: Offset): SectionRing? {
    val distance = (point - deck.centre).getDistance()
    return sections.minByOrNull { abs(it.share * deck.radius - distance) }
        ?.takeIf { abs(it.share * deck.radius - distance) <= deck.radius * RiffTurntable.ringGrab }
}

/**
 * The grooves' radii (shares of R) and brightness, slightly uneven like real pressing. With a song's loudness (one share
 * a second), the grooves crowd together where the song is loud and spread out where it is quiet, as on a real cut.
 */
internal fun grooveRings(loudness: FloatArray?): List<Pair<Float, Float>> {
    val random = java.util.Random(33)
    fun light() = RiffTurntable.grooveDim + (RiffTurntable.grooveBright - RiffTurntable.grooveDim) * random.nextFloat()
    if (loudness == null || loudness.size < 2) return List(RiffTurntable.grooveCount) { index ->
        val share = RiffTurntable.grooveInner + (RiffTurntable.grooveOuter - RiffTurntable.grooveInner) *
            index / (RiffTurntable.grooveCount - 1f)
        share to light()
    }
    val weights = FloatArray(loudness.size) { RiffTurntable.grooveQuietWeight + loudness[it] }
    val cumulative = FloatArray(weights.size + 1).also { for (i in weights.indices) it[i + 1] = it[i] + weights[i] }
    val total = cumulative.last()
    val count = RiffTurntable.grooveCount
    var bin = 0
    val inside = List(count) { k ->
        val target = total * k / (count - 1f)
        while (bin < weights.size - 1 && cumulative[bin + 1] < target) bin++
        val within = ((target - cumulative[bin]) / weights[bin]).coerceIn(0f, 1f)
        val progress = ((bin + within) / weights.size).coerceIn(0f, 1f)
        (RiffTurntable.needleStart + (RiffTurntable.needleEnd - RiffTurntable.needleStart) * progress) to light()
    }
    // The lead-in and lead-out: a few wide grooves outside the music.
    val leadIn = List(RiffTurntable.leadGrooves) { k -> RiffTurntable.grooveOuter -
        (RiffTurntable.grooveOuter - RiffTurntable.needleStart) * k / RiffTurntable.leadGrooves to light() }
    val leadOut = List(RiffTurntable.leadGrooves) { k -> RiffTurntable.grooveInner +
        (RiffTurntable.needleEnd - RiffTurntable.grooveInner) * k / RiffTurntable.leadGrooves to light() }
    return leadIn + inside + leadOut
}

/** A faint paper grain on the label: points as (angle, share of the label's radius, light or dark). */
private fun labelGrain(): List<Triple<Float, Float, Boolean>> {
    val random = java.util.Random(45)
    return List(RiffTurntable.grainSpecks) { Triple(random.nextFloat() * 360f, sqrt(random.nextFloat()), random.nextBoolean()) }
}

private fun dustSpecks(): List<Pair<Float, Float>> {
    val random = java.util.Random(78)
    return List(RiffTurntable.dustSpecks) {
        random.nextFloat() * 360f to (RiffTurntable.grooveInner + random.nextFloat() * (RiffTurntable.grooveOuter - RiffTurntable.grooveInner))
    }
}

private fun polar(centre: Offset, degrees: Float, distance: Float): Offset {
    val radians = degrees * PI.toFloat() / 180f
    return centre + Offset(kotlin.math.cos(radians) * distance, kotlin.math.sin(radians) * distance)
}

/** Static vinyl platter, shadow, grooves, sheen, section rings and raised lip (cached into an offscreen bitmap). */
private fun DrawScope.drawVinylStatic(deck: DeckGeometry, grooves: List<Pair<Float, Float>>,
    sections: List<SectionRing>, named: SectionRing?) {
    val c = deck.centre; val r = deck.radius
    val shadowCentre = c + Offset(r * RiffTurntable.shadowDx, r * RiffTurntable.shadowDy)
    // Depth: the platter's soft shadow, then its dark rubber mat edge peeking out under the record.
    drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = RiffTurntable.recordShadow),
        .9f to Color.Black.copy(alpha = RiffTurntable.recordShadow), 1f to Color.Transparent,
        center = shadowCentre, radius = r * RiffTurntable.matEdge * 1.06f), r * RiffTurntable.matEdge * 1.06f, shadowCentre)
    drawCircle(RiffTurntable.mat, r * RiffTurntable.matEdge, c)
    drawCircle(RiffTurntable.matRim, r * RiffTurntable.matEdge, c, style = Stroke(r * .006f))
    drawCircle(Brush.radialGradient(0f to RiffTurntable.vinylBody, 1f to RiffTurntable.vinylDeep, center = c, radius = r), r, c)
    // A concentrated cool key and a faint plum bounce stay fixed as the record turns.
    val key = RiffTurntable.sheenKey
    val bounce = RiffTurntable.sheenBounce
    val a = RiffTurntable.sheenAngle / 360f
    val b = a - .5f
    val spread = RiffTurntable.sheenSpread / 360f
    val sheen = Brush.sweepGradient(
        0f to bounce.copy(alpha = RiffTurntable.noReflection),
        (b - spread * 2f) to bounce.copy(alpha = RiffTurntable.noReflection),
        b to bounce.copy(alpha = RiffTurntable.sheenOpposite),
        (b + spread * 2f) to bounce.copy(alpha = RiffTurntable.noReflection),
        (a - spread * 2f) to key.copy(alpha = RiffTurntable.noReflection),
        (a - spread) to key.copy(alpha = RiffTurntable.sheen * RiffTurntable.sheenFalloff),
        a to key.copy(alpha = RiffTurntable.sheen),
        (a + spread) to key.copy(alpha = RiffTurntable.sheen * RiffTurntable.sheenFalloff),
        (a + spread * 2f) to key.copy(alpha = RiffTurntable.noReflection),
        1f to key.copy(alpha = RiffTurntable.noReflection),
        center = c,
    )
    val reflectingRadius = r * (RiffTurntable.grooveOuter + RiffTurntable.runOut) / 2f
    val reflectingWidth = r * (RiffTurntable.grooveOuter - RiffTurntable.runOut)
    drawCircle(sheen, reflectingRadius, c, alpha = RiffTurntable.sheenSurface, style = Stroke(reflectingWidth))
    val grooveStroke = Stroke((r * .0035f).coerceIn(.45f, 1f))
    grooves.forEach { (share, light) ->
        drawCircle(Color.White.copy(alpha = light), r * share, c, style = grooveStroke)
        drawCircle(sheen, r * share, c, alpha = light / RiffTurntable.grooveBright, style = grooveStroke)
    }
    drawCircle(Color.White.copy(alpha = RiffTurntable.runOutSheen), r * (RiffTurntable.runOut + RiffTurntable.grooveInner) / 2f, c,
        style = Stroke(r * (RiffTurntable.grooveInner - RiffTurntable.runOut)))
    // 6: the smooth, glossy bands between a record's tracks, one where each part of the song begins.
    sections.forEach { ring ->
        val band = r * RiffTurntable.ringBand
        drawCircle(RiffTurntable.vinylDeep, r * ring.share, c, style = Stroke(band))
        drawCircle(Color.White.copy(alpha = if (ring == named) RiffTurntable.ringLit else RiffTurntable.ringEdge),
            r * ring.share + band / 2f, c, style = Stroke(1f))
        drawCircle(Color.White.copy(alpha = if (ring == named) RiffTurntable.ringLit else RiffTurntable.ringSheen),
            r * ring.share, c, style = Stroke(band * RiffTurntable.ringGloss))
    }
    // The raised lip at the edge, lit from the top left.
    drawCircle(Brush.linearGradient(listOf(Color.White.copy(alpha = RiffTurntable.lipLight), Color.Black.copy(alpha = RiffTurntable.lipDark)),
        start = c - Offset(r, r), end = c + Offset(r, r)), r * (RiffTurntable.lip + 1f) / 2f, c, style = Stroke(r * (1f - RiffTurntable.lip)))
}

/** The vinyl center label (artwork, grain, dark band, curved title/artist text), cached once per track/size. */
private fun DrawScope.drawRecordLabel(deck: DeckGeometry, artwork: ImageBitmap?, fallback: Color,
    grain: List<Triple<Float, Float, Boolean>>, labelText: DrawScope.() -> Unit) {
    val c = deck.centre; val r = deck.radius
    val labelRadius = r * RiffTurntable.label
    val circle = Path().apply { addOval(Rect(c, labelRadius)) }
    clipPath(circle) {
        if (artwork != null) {
            val side = minOf(artwork.width, artwork.height)
            drawImage(artwork, IntOffset((artwork.width - side) / 2, (artwork.height - side) / 2), IntSize(side, side),
                IntOffset((c.x - labelRadius).roundToInt(), (c.y - labelRadius).roundToInt()),
                IntSize((labelRadius * 2).roundToInt(), (labelRadius * 2).roundToInt()),
                filterQuality = FilterQuality.High)
        } else drawCircle(fallback, labelRadius, c)
        drawCircle(Color.Black.copy(alpha = RiffTurntable.labelMatte), labelRadius, c)
        grain.forEach { (deg, share, light) ->
            drawCircle(if (light) Color.White.copy(alpha = RiffTurntable.labelGrain) else Color.Black.copy(alpha = RiffTurntable.labelGrain),
                1f, polar(c, deg, labelRadius * share))
        }
        val band = r * RiffTurntable.textBand
        drawCircle(Color.Black.copy(alpha = RiffTurntable.labelBand), labelRadius - band / 2f, c, style = Stroke(band))
    }
    labelText()
}

/** Per-frame fast path: glints, dust, cached rotating label bitmap, and spindle. */
private fun DrawScope.drawRecordSpinning(deck: DeckGeometry, angle: Float, labelBitmap: ImageBitmap,
    dust: List<Pair<Float, Float>>?) {
    val c = deck.centre; val r = deck.radius
    rotate(angle, c) {
        val glint = Color.White.copy(alpha = RiffTurntable.grooveGlint)
        for (index in 0 until 7) {
            val share = RiffTurntable.grooveInner + (RiffTurntable.grooveOuter - RiffTurntable.grooveInner) * (index * 2 + 1) / 14f
            drawArc(glint, index * 53f, 18f + index * 4f, false, c - Offset(r * share, r * share),
                Size(r * share * 2, r * share * 2), style = Stroke(1.2f))
        }
        dust?.forEach { (deg, share) -> drawCircle(Color.White.copy(alpha = RiffTurntable.dust), 1.1f, polar(c, deg, r * share)) }
        val labelDiam = (r * RiffTurntable.label * 2f).roundToInt().coerceAtLeast(1)
        drawImage(labelBitmap,
            dstOffset = IntOffset((c.x - labelDiam / 2f).roundToInt(), (c.y - labelDiam / 2f).roundToInt()),
            dstSize = IntSize(labelDiam, labelDiam),
            filterQuality = FilterQuality.High)
    }
    val spindle = r * RiffTurntable.spindle
    drawCircle(Color.Black.copy(alpha = RiffTurntable.armShadow), spindle * 1.6f, c + Offset(spindle * .3f, spindle * .4f))
    drawCircle(Brush.radialGradient(listOf(RiffTurntable.metalLight, RiffTurntable.metalMid, RiffTurntable.metalDark),
        center = c - Offset(spindle * .4f, spindle * .4f), radius = spindle * 1.4f), spindle, c)
}

/** The platter, the record's shadow, the vinyl, its grooves and sheen, and the label turned by [angle]. */
private fun DrawScope.drawRecord(deck: DeckGeometry, angle: Float, artwork: ImageBitmap?, fallback: Color,
    grooves: List<Pair<Float, Float>>, grain: List<Triple<Float, Float, Boolean>>, dust: List<Pair<Float, Float>>?,
    sections: List<SectionRing>, named: SectionRing?, labelText: DrawScope.() -> Unit) {
    val c = deck.centre; val r = deck.radius
    drawVinylStatic(deck, grooves, sections, named)
    rotate(angle, c) {
        val glint = Color.White.copy(alpha = RiffTurntable.grooveGlint)
        for (index in 0 until 7) {
            val share = RiffTurntable.grooveInner + (RiffTurntable.grooveOuter - RiffTurntable.grooveInner) * (index * 2 + 1) / 14f
            drawArc(glint, index * 53f, 18f + index * 4f, false, c - Offset(r * share, r * share),
                Size(r * share * 2, r * share * 2), style = Stroke(1.2f))
        }
        dust?.forEach { (deg, share) -> drawCircle(Color.White.copy(alpha = RiffTurntable.dust), 1.1f, polar(c, deg, r * share)) }
        drawRecordLabel(deck, artwork, fallback, grain, labelText)
    }
    val spindle = r * RiffTurntable.spindle
    drawCircle(Color.Black.copy(alpha = RiffTurntable.armShadow), spindle * 1.6f, c + Offset(spindle * .3f, spindle * .4f))
    drawCircle(Brush.radialGradient(listOf(RiffTurntable.metalLight, RiffTurntable.metalMid, RiffTurntable.metalDark),
        center = c - Offset(spindle * .4f, spindle * .4f), radius = spindle * 1.4f), spindle, c)
}

/** A small dark tag naming [ring]'s part of the song, on the ring's left side, away from the tonearm. */
private fun DrawScope.drawSectionName(deck: DeckGeometry, ring: SectionRing, measurer: androidx.compose.ui.text.TextMeasurer,
    style: TextStyle) {
    val fontPx = (deck.radius * RiffTurntable.labelTextShare).coerceAtLeast(RiffTurntable.sectionTextMinPx)
    val layout = measurer.measure("${ring.name}  ${formatDuration(ring.startMs)}", style.copy(fontSize = fontPx.toSp()))
    val pad = fontPx * RiffTurntable.sectionPad
    val anchor = deck.centre - Offset(deck.radius * ring.share, 0f)
    val box = Rect(Offset(anchor.x - layout.size.width / 2f - pad, anchor.y - layout.size.height / 2f - pad / 2f),
        Size(layout.size.width + pad * 2, layout.size.height + pad))
    drawRoundRect(Color.Black.copy(alpha = RiffTurntable.sectionTag), box.topLeft, box.size,
        androidx.compose.ui.geometry.CornerRadius(box.height / 2f))
    drawText(layout, topLeft = Offset(box.left + pad, box.top + pad / 2f))
}

/** The title and artist printed round the label's edge, centred at the top. */
private fun DrawScope.drawLabelText(deck: DeckGeometry, text: String, measurer: androidx.compose.ui.text.TextMeasurer,
    style: TextStyle) {
    val radius = deck.radius * (RiffTurntable.label - RiffTurntable.textBand / 2f)
    // The text scales with the record, and is left off when the record is too small to read it.
    val fontPx = deck.radius * RiffTurntable.labelTextShare
    if (fontPx < RiffTurntable.labelTextMinPx) return
    val sized = style.copy(fontSize = fontPx.toSp())
    val glyphCache = HashMap<Char, androidx.compose.ui.text.TextLayoutResult>(32)
    val layouts = text.map { ch -> glyphCache.getOrPut(ch) { measurer.measure(ch.toString(), sized) } }
    val widths = layouts.map { it.size.width * RiffTurntable.labelTextLetterGap }
    val maxArc = (2 * PI * radius).toFloat() * RiffTurntable.labelTextArc
    var sum = 0f
    val shown = layouts.indices.takeWhile { sum += widths[it]; sum <= maxArc }
    val total = shown.sumOf { widths[it].toDouble() }.toFloat()
    var travelled = -total / 2f
    shown.forEach { index ->
        val layout = layouts[index]
        val mid = travelled + widths[index] / 2f
        val degrees = -90f + mid / radius * 180f / PI.toFloat()
        withTransform({ rotate(degrees + 90f, deck.centre) }) {
            drawText(layout, topLeft = Offset(deck.centre.x - layout.size.width / 2f, deck.centre.y - radius - layout.size.height / 2f))
        }
        travelled += widths[index]
    }
}

/** The straight tonearm (owner, 19 November): pivot, counterweight, polished tube, headshell, cartridge and stylus. */
private fun DrawScope.drawTonearm(deck: DeckGeometry, needle: Offset) {
    val r = deck.radius; val p = deck.pivot; val arm = deck.armLength
    // Static parts first: the arm rest and the cueing lever.
    val rest = deck.centre + Offset(r * RiffTurntable.armRestX, r * RiffTurntable.armRestY)
    drawCircle(RiffTurntable.metalShadow, r * RiffTurntable.armRest * 1.3f, rest + Offset(r * .01f, r * .015f))
    drawCircle(Brush.radialGradient(listOf(RiffTurntable.metalLight, RiffTurntable.metalDark), center = rest - Offset(r * .01f, r * .01f),
        radius = r * RiffTurntable.armRest * 1.4f), r * RiffTurntable.armRest, rest)
    val lever = deck.centre + Offset(r * RiffTurntable.cueLeverX, r * RiffTurntable.cueLeverY)
    drawRoundRect(Brush.horizontalGradient(listOf(RiffTurntable.metalMid, RiffTurntable.metalLight, RiffTurntable.metalDark),
        startX = lever.x, endX = lever.x + r * RiffTurntable.cueLeverWidth), lever,
        Size(r * RiffTurntable.cueLeverWidth, r * RiffTurntable.cueLeverLength),
        androidx.compose.ui.geometry.CornerRadius(r * RiffTurntable.cueLeverWidth / 2f))
    // The flush mount stays fixed while the gimbal and arm swing across the record.
    val base = r * RiffTurntable.bearingBase
    val tabWidth = r * RiffTurntable.mountTabWidth
    val tabLength = r * RiffTurntable.mountTabLength
    val tabTopLeft = p - Offset(0f, tabWidth / 2f)
    val tabSize = Size(tabLength, tabWidth)
    val tabCorners = androidx.compose.ui.geometry.CornerRadius(tabWidth / 2f)
    val mountShadow = Offset(r * .014f, r * .024f)
    val shadowColour = Color.Black.copy(alpha = RiffTurntable.armShadow)
    drawRoundRect(shadowColour, tabTopLeft + mountShadow, tabSize, tabCorners)
    drawRoundRect(
        Brush.verticalGradient(listOf(RiffTurntable.graphite, RiffTurntable.metalShadow),
            startY = tabTopLeft.y, endY = tabTopLeft.y + tabWidth),
        tabTopLeft, tabSize, tabCorners,
    )
    for (share in listOf(.62f, .87f)) {
        val screw = p + Offset(tabLength * share, 0f)
        val screwRadius = r * RiffTurntable.screw
        drawCircle(RiffTurntable.metalDark, screwRadius, screw)
        drawCircle(RiffTurntable.metalShadow, screwRadius * .72f, screw)
        drawLine(RiffTurntable.metalMid.copy(alpha = RiffTurntable.screwSlotHighlight), screw - Offset(screwRadius * .44f, 0f),
            screw + Offset(screwRadius * .44f, 0f), r * .003f)
    }
    drawCircle(shadowColour, base, p + mountShadow)
    val bevel = Brush.linearGradient(listOf(RiffTurntable.metalMid, RiffTurntable.metalShadow),
        start = p - Offset(base, base), end = p + Offset(base, base))
    drawCircle(bevel, base, p)
    drawCircle(RiffTurntable.graphite, base * .95f, p)
    drawCircle(RiffTurntable.metalShadow, base * .87f, p, style = Stroke(r * .003f))

    val degrees = atan2(needle.y - p.y, needle.x - p.x) * 180f / PI.toFloat()
    val tube = r * RiffTurntable.armTube
    fun DrawScope.armBody(shadow: Boolean) {
        val behind = p.x - r * RiffTurntable.armBehind
        val shellStart = p.x + arm * RiffTurntable.headshellStart
        val metal = if (shadow) Brush.linearGradient(listOf(Color.Black.copy(alpha = RiffTurntable.armShadow), Color.Black.copy(alpha = RiffTurntable.armShadow)))
            else Brush.verticalGradient(0f to RiffTurntable.metalLight, .35f to RiffTurntable.metalMid, 1f to RiffTurntable.metalDark,
                startY = p.y - tube / 2f, endY = p.y + tube / 2f)
        drawRect(metal, Offset(behind, p.y - tube / 2f), Size(shellStart - behind, tube))
        // The knurled counterweight behind the pivot.
        val cwStart = p.x - r * RiffTurntable.counterweightEnd; val cwEnd = p.x - r * RiffTurntable.counterweightStart
        val cw = r * RiffTurntable.counterweightThickness
        val weight = if (shadow) metal else Brush.verticalGradient(
            0f to RiffTurntable.metalDark, .28f to RiffTurntable.metalMid,
            .55f to RiffTurntable.metalDark, 1f to RiffTurntable.metalShadow,
            startY = p.y - cw / 2f, endY = p.y + cw / 2f,
        )
        drawRoundRect(weight, Offset(cwStart, p.y - cw / 2f), Size(cwEnd - cwStart, cw),
            androidx.compose.ui.geometry.CornerRadius(cw * .07f))
        if (!shadow) {
            val bandWidth = (cwEnd - cwStart) * RiffTurntable.knurlBand
            val bandStart = cwStart + (cwEnd - cwStart) * .10f
            drawRect(RiffTurntable.metalShadow.copy(alpha = RiffTurntable.knurlShadow),
                Offset(bandStart, p.y - cw / 2f), Size(bandWidth, cw))
            for (k in 1 until RiffTurntable.knurls) {
                val x = bandStart + bandWidth * k / RiffTurntable.knurls
                drawLine(RiffTurntable.metalMid.copy(alpha = RiffTurntable.knurlHighlight),
                    Offset(x, p.y - cw * .44f), Offset(x, p.y + cw * .44f), r * .0025f)
            }
        }
        // The tapered headshell, its finger lift, and the cartridge with its stylus at the needle.
        val shellWidth = r * RiffTurntable.headshellWidth
        val shell = Path().apply {
            moveTo(shellStart, p.y - tube / 2f); lineTo(p.x + arm + r * .01f, p.y - shellWidth / 2f)
            lineTo(p.x + arm + r * .01f, p.y + shellWidth / 2f); lineTo(shellStart, p.y + tube / 2f); close()
        }
        drawPath(shell, if (shadow) metal else Brush.verticalGradient(0f to RiffTurntable.metalLight, .5f to RiffTurntable.metalMid,
            1f to RiffTurntable.metalDark, startY = p.y - shellWidth / 2f, endY = p.y + shellWidth / 2f))
        drawLine(if (shadow) Color.Black.copy(alpha = RiffTurntable.armShadow) else RiffTurntable.metalMid,
            Offset(p.x + arm, p.y - shellWidth / 2f), Offset(p.x + arm + r * RiffTurntable.fingerLift * .4f, p.y - shellWidth / 2f - r * RiffTurntable.fingerLift),
            r * .01f, StrokeCap.Round)
        if (!shadow) {
            val cl = r * RiffTurntable.cartridgeLength; val cwid = r * RiffTurntable.cartridgeWidth
            drawRect(RiffTurntable.cartridge, Offset(p.x + arm - cl * .8f, p.y - cwid / 2f), Size(cl, cwid))
            drawRect(RiffTurntable.cartridgeEdge, Offset(p.x + arm - cl * .8f, p.y - cwid / 2f), Size(cl, cwid), style = Stroke(1f))
            drawCircle(RiffTurntable.metalLight, r * .006f, Offset(p.x + arm, p.y))
        }
    }
    // The arm's shadow on the record, then the arm itself.
    withTransform({ translate(r * RiffTurntable.shadowDx, r * RiffTurntable.shadowDy); rotate(degrees, p) }) { armBody(true) }
    withTransform({ rotate(degrees, p) }) {
        armBody(false)
        // In plan view the gimbal's crossbar sits between two graphite shoulders.
        val axle = r * RiffTurntable.bearingAxle
        val bearingWidth = r * RiffTurntable.bearingThickness
        val shoulder = r * RiffTurntable.bearingShoulder
        val axleBrush = Brush.horizontalGradient(
            0f to RiffTurntable.metalShadow, .36f to RiffTurntable.metalMid, 1f to RiffTurntable.metalDark,
            startX = p.x - bearingWidth / 2f, endX = p.x + bearingWidth / 2f,
        )
        drawRoundRect(axleBrush, p - Offset(bearingWidth / 2f, axle / 2f), Size(bearingWidth, axle),
            androidx.compose.ui.geometry.CornerRadius(bearingWidth * .22f))
        val shoulderBrush = Brush.horizontalGradient(
            listOf(RiffTurntable.metalDark, RiffTurntable.graphite, RiffTurntable.metalShadow),
            startX = p.x - shoulder / 2f, endX = p.x + shoulder / 2f,
        )
        for (side in listOf(-1f, 1f)) {
            val edge = p.y + side * axle / 2f
            drawRoundRect(shoulderBrush, Offset(p.x - shoulder / 2f, edge - bearingWidth / 2f),
                Size(shoulder, bearingWidth), androidx.compose.ui.geometry.CornerRadius(bearingWidth * .18f))
            drawOval(RiffTurntable.metalDark,
                Offset(p.x - bearingWidth / 3f, edge + side * bearingWidth / 2f - bearingWidth / 6f),
                Size(bearingWidth * 2f / 3f, bearingWidth / 3f))
        }
    }
}

/** Fast (<0.2ms) vinyl disc + label preview used only during the first open flight while full bitmaps warm up. */
private fun DrawScope.drawRecordFlightPreview(
    deck: DeckGeometry,
    vinylBitmap: ImageBitmap?,
    labelBitmap: ImageBitmap?,
    artwork: ImageBitmap?,
    fallback: Color,
    angle: Float,
) {
    val c = deck.centre; val r = deck.radius
    if (vinylBitmap != null) {
        drawImage(vinylBitmap, dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
            filterQuality = FilterQuality.Medium)
    } else {
        drawCircle(RiffTurntable.mat, r * RiffTurntable.matEdge, c)
        drawCircle(RiffTurntable.vinylDeep, r, c)
        drawCircle(Color.White.copy(alpha = RiffTurntable.grooveDim), r * 0.68f, c, style = Stroke(1f))
    }
    val labelRadius = r * RiffTurntable.label
    if (labelBitmap != null) {
        rotate(angle, c) {
            val labelDiam = (labelRadius * 2f).roundToInt().coerceAtLeast(1)
            drawImage(labelBitmap,
                dstOffset = IntOffset((c.x - labelDiam / 2f).roundToInt(), (c.y - labelDiam / 2f).roundToInt()),
                dstSize = IntSize(labelDiam, labelDiam),
                filterQuality = FilterQuality.Medium)
        }
    } else {
        val circle = Path().apply { addOval(Rect(c, labelRadius)) }
        clipPath(circle) {
            if (artwork != null) {
                val side = minOf(artwork.width, artwork.height)
                drawImage(artwork, IntOffset((artwork.width - side) / 2, (artwork.height - side) / 2), IntSize(side, side),
                    IntOffset((c.x - labelRadius).roundToInt(), (c.y - labelRadius).roundToInt()),
                    IntSize((labelRadius * 2).roundToInt(), (labelRadius * 2).roundToInt()),
                    filterQuality = FilterQuality.Low)
            } else {
                drawCircle(fallback, labelRadius, c)
            }
        }
    }
    val spindle = r * RiffTurntable.spindle
    drawCircle(RiffTurntable.metalMid, spindle, c)
}

/** Pre-loads Turntable classes and groove geometry off the UI thread during app idle so first player open has 0ms cold classload. */
internal fun prewarmTurntableRuntime() {
    grooveRings(null)
    labelGrain()
    dustSpecks()
    DeckGeometry.of(Size(360f, 360f))
}

/** Small 2-entry LRU cache so reopening the Full Player reuses already-rendered vinyl and label bitmaps in 0ms. */
private object TurntableBitmapCache {
    private data class VinylKey(val w: Int, val h: Int, val grooves: List<Pair<Float, Float>>, val sections: List<SectionRing>, val hovered: SectionRing?)
    private data class LabelKey(val side: Int, val artworkId: Int, val fallback: Int, val ring: String)
    private val vinyls = object : LinkedHashMap<VinylKey, ImageBitmap>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<VinylKey, ImageBitmap>?) = size > 2
    }
    private val labels = object : LinkedHashMap<LabelKey, ImageBitmap>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<LabelKey, ImageBitmap>?) = size > 4
    }
    fun peekVinyl(w: Int, h: Int, grooves: List<Pair<Float, Float>>, sections: List<SectionRing>, hovered: SectionRing?): ImageBitmap? {
        val key = VinylKey(w, h, grooves, sections, hovered)
        return synchronized(vinyls) { vinyls[key] }
    }
    fun vinyl(w: Int, h: Int, grooves: List<Pair<Float, Float>>, sections: List<SectionRing>, hovered: SectionRing?, build: () -> ImageBitmap): ImageBitmap {
        val key = VinylKey(w, h, grooves, sections, hovered)
        return synchronized(vinyls) { vinyls[key] ?: build().also { vinyls[key] = it } }
    }
    fun peekLabel(side: Int, artwork: ImageBitmap?, fallback: Color, ring: String): ImageBitmap? {
        val key = LabelKey(side, System.identityHashCode(artwork), fallback.toArgb(), ring)
        return synchronized(labels) { labels[key] }
    }
    fun label(side: Int, artwork: ImageBitmap?, fallback: Color, ring: String, build: () -> ImageBitmap): ImageBitmap {
        val key = LabelKey(side, System.identityHashCode(artwork), fallback.toArgb(), ring)
        return synchronized(labels) { labels[key] ?: build().also { labels[key] = it } }
    }
}
