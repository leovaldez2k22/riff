package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextMeasurer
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

/**
 * Owner, 27 December 2026 (a blue square behind the record, now and then): Intel's driver can show a stray colour
 * where 8 x 8 pixels of a picture are fully clear (see [com.musicglass.desktop.skiaGpuCacheBytes]). The record's pictures are therefore drawn inside their
 * own round outline, so their clear corners never reach the screen.
 */
internal fun DeckGeometry.recordOutline(): Rect =
    Rect(centre + Offset(radius * RiffTurntable.shadowDx, radius * RiffTurntable.shadowDy), radius * RiffTurntable.matEdge * SHADOW_REACH)
private const val SHADOW_REACH = 1.06f
/** The record's picture goes this many of its pixels past the outline, so smoothing at the edge finds no clear ones. */
private const val OUTLINE_SPARE_PX = 2f
/** Black at one 255th: not seen, but not a fully clear pixel. */
private val BARELY_THERE = Color(red = 0, green = 0, blue = 0, alpha = 1)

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
    /** Draw-phase flight opacity so the turntable fades in/out without allocating an offscreen saveLayer FBO. */
    flightAlpha: () -> Float = { RiffOpacity.opaque },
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
    val preview by produceState(TurntablePreview.loaded()) {
        if (value == null) value = withContext(Dispatchers.Default) { TurntablePreview.image.value }
    }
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
        // UI-02/03: one 440-square raster per (grooves, sections), reused at every size and split; hover is drawn as a
        // live overlay instead of re-rasterizing. The last good bitmap is retained while a new one renders, so a resize,
        // a split or a shape change never flashes the neutral preview.
        val vinyl = remember { mutableStateOf(TurntableBitmapCache.peekVinyl(VINYL_CAP_PX, grooves, sections)) }
        LaunchedEffect(VINYL_CAP_PX, grooves, sections) {
            val cached = TurntableBitmapCache.peekVinyl(VINYL_CAP_PX, grooves, sections)
            if (cached != null) {
                vinyl.value = cached
                return@LaunchedEffect
            }
            vinyl.value = withContext(Dispatchers.Default) {
                TurntableBitmapCache.vinyl(VINYL_CAP_PX, grooves, sections) {
                    TurntableRasterStats.vinylRasterized()
                    vinylRaster(grooves, sections, density, layoutDirection)
                }
            }
        }
        val labelSidePx = remember(cachedDeck.radius) { (cachedDeck.radius * RiffTurntable.label * 2f).roundToInt().coerceIn(1, 280) }
        val fontResolver = LocalFontFamilyResolver.current
        val cachedLabel = key(labelSidePx, artwork, track.dominantColor, ring, density, layoutDirection, fontResolver) {
            val cached = remember {
                TurntableBitmapCache.peekLabel(labelSidePx, artwork, track.dominantColor, ring)
            }
            val label by produceState(cached) {
                if (value == null && labelSidePx >= 8) {
                    value = withContext(Dispatchers.Default) {
                        TurntableBitmapCache.label(labelSidePx, artwork, track.dominantColor, ring) {
                            val side = labelSidePx.toFloat()
                            val localDeck = DeckGeometry(Offset(side / 2f, side / 2f), side / (2f * RiffTurntable.label))
                            val workerMeasurer = TextMeasurer(fontResolver, density, layoutDirection, cacheSize = 0)
                            ImageBitmap(labelSidePx, labelSidePx).also { bmp ->
                                CanvasDrawScope().draw(density, layoutDirection, Canvas(bmp), Size(side, side)) {
                                    drawRecordLabel(localDeck, artwork, track.dominantColor, grain) {
                                        drawLabelText(localDeck, ring, workerMeasurer, labelStyle)
                                    }
                                }
                                bmp.asSkiaBitmap().setImmutable()
                            }
                        }
                    }
                }
            }
            label
        }
        val canAssemble = (vinyl.value != null && cachedLabel != null) || labelSidePx < 8
        // When both vinyl and label are already cached (warm opens), start assembled so the record glides in with the
        // column's alpha instead of triggering a second 180 ms fade-in + tonearm layer pass on the settle frame.
        val live = remember { Animatable(if (!animating || (vinyl.value != null && cachedLabel != null)) 1f else 0f) }
        LaunchedEffect(animating, canAssemble, motion.reduced) {
            if (!animating && canAssemble && live.value < 1f) {
                if (motion.reduced) live.snapTo(1f)
                else live.animateTo(1f, GlassMotion.timed(RiffTurntable.assembleMs, motion))
            }
        }
        // G3: only a new song restarts the hand's handler, and a restart always lets go of the record.
        val nowPlaying by rememberUpdatedState(playing)
        val nowLiked by rememberUpdatedState(liked)
        val nowSections by rememberUpdatedState(sections)
        val latestSeek by rememberUpdatedState(onSeek)
        val latestToggle by rememberUpdatedState(onTogglePlay)
        val latestLike by rememberUpdatedState(onLike)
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
        }.pointerInput(track.id, track.durationMs) {
            var lastTap = 0L
            try { awaitEachGesture {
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
                        if (share != null) latestSeek((share * duration).toLong()) else if (nowPlaying) latestToggle()
                    }
                    held is DeckHold.Vinyl -> latestSeek(held.previewMs)
                    // 6: a click on a section's ring jumps to where that part begins.
                    !dragging && !onLabel && ringAt(nowSections, deck, start) != null -> latestSeek(checkNotNull(ringAt(nowSections, deck, start)).startMs)
                    !dragging && onLabel -> {
                        // 4 and 11: one click plays or pauses; a double-click likes, with a heart.
                        val tapAt = down.uptimeMillis
                        // G18: the first click plays or pauses at once; a second one puts that back and likes the song.
                        if (tapAt - lastTap < doubleTapMs) {
                            latestToggle()
                            if (!nowLiked) latestLike()
                            scope.launch { heart.snapTo(0f); heart.animateTo(1f, tween(RiffTurntable.heartMs)); heart.snapTo(0f) }
                            lastTap = 0L
                        } else {
                            latestToggle()
                            lastTap = tapAt
                        }
                    }
                }
            } } finally { hold = DeckHold.None }
        }.drawWithCache {
            // UI-13: everything size-dependent is built once per deck size; a spinning frame allocates no brushes or paths.
            val deck = DeckGeometry.of(size)
            val art = VinylFrameArt(deck)
            onDrawBehind {
                width = size.width
                val fAlpha = flightAlpha().coerceIn(0f, 1f)
                if (fAlpha <= 0.001f) return@onDrawBehind
                // The part under the hand: the hovered ring, or where the held arm would drop.
                val held = hold
                val named = hovered ?: (held as? DeckHold.Arm)?.let { arm ->
                    deck.progressForRing((arm.point - deck.centre).getDistance())?.let { share ->
                        sections.lastOrNull { it.startMs <= share * duration } } }
                translate(left = slide.value) {
                    val rawLive = live.value
                    val detail = rawLive * fAlpha
                    val bitmap = vinyl.value
                    if (rawLive < 1f || bitmap == null) clipPath(art.outline) { drawRecordPreview(deck, preview, fAlpha) }
                    if (detail > 0.001f) {
                        if (bitmap != null) {
                            // The cap raster is square with centre at VINYL_CAP_DECK.centre (offset left of 0.5 for the arm).
                            // Align the raster's own record centre onto deck.centre so vinyl, grooves, label and spindle match.
                            val scale = deck.radius / VINYL_CAP_DECK.radius
                            val side = (VINYL_CAP_PX * scale).roundToInt().coerceAtLeast(1)
                            val dstX = (deck.centre.x - VINYL_CAP_DECK.centre.x * scale).roundToInt()
                            val dstY = (deck.centre.y - VINYL_CAP_DECK.centre.y * scale).roundToInt()
                            clipPath(art.outline) { drawImage(bitmap,
                                dstOffset = IntOffset(dstX, dstY),
                                dstSize = IntSize(side, side), alpha = detail, filterQuality = FilterQuality.Low) }
                        }
                        // Hovering (or holding the arm over) a section draws its lit ring live: two strokes, no raster.
                        if (named != null) drawSectionRingHighlight(deck, named, detail)
                        if (cachedLabel != null) {
                            drawRecordSpinning(deck, angle, cachedLabel, if (dust) specks else null, detail, art)
                        } else if (rawLive >= 1f) {
                            drawRecordLabelFace(deck, artwork, track.dominantColor, fAlpha)
                        }
                    }
                    if (rawLive >= 1f && fAlpha >= 0.99f && named != null) drawSectionName(deck, named, measurer, labelStyle)
                }
            }
        }) { }
        Canvas(Modifier.matchParentSize().graphicsLayer {
            val armAlpha = (live.value * flightAlpha()).coerceIn(0f, 1f)
            alpha = armAlpha
        }.drawWithCache {
            val deck = DeckGeometry.of(size)
            val art = TonearmArt(deck)
            onDrawBehind {
                if (live.value * flightAlpha() <= 0.001f) return@onDrawBehind
                val shownMs = (hold as? DeckHold.Vinyl)?.previewMs ?: position.value
                val arm = hold
                val needle = when {
                    arm is DeckHold.Arm -> {
                        val r = (arm.point - deck.centre).getDistance()
                        if (deck.progressForRing(r) != null) deck.needleOnRing(r) else deck.pivot +
                            (arm.point - deck.pivot) * (deck.armLength / (arm.point - deck.pivot).getDistance().coerceAtLeast(1f))
                    }
                    else -> deck.needleAt(shownMs.toFloat() / duration)
                }
                drawTonearm(deck, needle, art)
            }
        }) { }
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
        // Owner, 13 December 2026 (#4): persistent Intro/Verse/Chorus section tag pills removed from the turntable.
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
    sections: List<SectionRing>) {
    val c = deck.centre; val r = deck.radius
    val outline = deck.recordOutline()
    val shadowCentre = outline.center
    val shadowRadius = outline.width / 2f
    drawCircle(BARELY_THERE, shadowRadius + OUTLINE_SPARE_PX, shadowCentre)
    // Depth: the platter's soft shadow, then its dark rubber mat edge peeking out under the record.
    drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = RiffTurntable.recordShadow),
        .9f to Color.Black.copy(alpha = RiffTurntable.recordShadow), 1f to Color.Transparent,
        center = shadowCentre, radius = shadowRadius), shadowRadius, shadowCentre)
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
        drawCircle(Color.White.copy(alpha = RiffTurntable.ringEdge),
            r * ring.share + band / 2f, c, style = Stroke(1f))
        drawCircle(Color.White.copy(alpha = RiffTurntable.ringSheen),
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
    drawRecordLabelFace(deck, artwork, fallback)
    clipPath(Path().apply { addOval(Rect(c, labelRadius)) }) {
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

private fun DrawScope.drawRecordLabelFace(deck: DeckGeometry, artwork: ImageBitmap?, fallback: Color, faceAlpha: Float = RiffOpacity.opaque) {
    val centre = deck.centre
    val radius = deck.radius * RiffTurntable.label
    if (artwork == null) {
        drawCircle(fallback, radius, centre, alpha = faceAlpha)
    } else {
        val side = minOf(artwork.width, artwork.height)
        val diameter = (radius * 2f).roundToInt().coerceAtLeast(1)
        clipPath(Path().apply { addOval(Rect(centre, radius)) }) {
            drawImage(artwork, IntOffset((artwork.width - side) / 2, (artwork.height - side) / 2), IntSize(side, side),
                IntOffset((centre.x - radius).roundToInt(), (centre.y - radius).roundToInt()),
                IntSize(diameter, diameter), alpha = faceAlpha, filterQuality = FilterQuality.High)
        }
    }
}

/** Per-frame fast path: glints, dust, cached rotating label bitmap, and the pre-built spindle. */
private fun DrawScope.drawRecordSpinning(deck: DeckGeometry, angle: Float, labelBitmap: ImageBitmap,
    dust: List<Pair<Float, Float>>?, alpha: Float, art: VinylFrameArt) {
    val c = deck.centre; val r = deck.radius
    rotate(angle, c) {
        val glint = Color.White.copy(alpha = RiffTurntable.grooveGlint * alpha)
        for (index in 0 until 7) {
            val share = RiffTurntable.grooveInner + (RiffTurntable.grooveOuter - RiffTurntable.grooveInner) * (index * 2 + 1) / 14f
            drawArc(glint, index * 53f, 18f + index * 4f, false, c - Offset(r * share, r * share),
                Size(r * share * 2, r * share * 2), style = Stroke(1.2f))
        }
        dust?.forEach { (deg, share) -> drawCircle(Color.White.copy(alpha = RiffTurntable.dust * alpha), 1.1f, polar(c, deg, r * share)) }
        val labelDiam = (r * RiffTurntable.label * 2f).roundToInt().coerceAtLeast(1)
        clipPath(art.label) { drawImage(labelBitmap,
            dstOffset = IntOffset((c.x - labelDiam / 2f).roundToInt(), (c.y - labelDiam / 2f).roundToInt()),
            dstSize = IntSize(labelDiam, labelDiam),
            alpha = alpha, filterQuality = FilterQuality.Low) }
    }
    drawCircle(Color.Black.copy(alpha = RiffTurntable.armShadow * alpha), art.spindle * 1.6f, art.spindleShadow)
    drawCircle(art.spindleBrush, art.spindle, c, alpha = alpha)
}

/** A section's lit ring while it is hovered or under the held arm: the two strokes the static raster leaves unlit. */
private fun DrawScope.drawSectionRingHighlight(deck: DeckGeometry, ring: SectionRing, alpha: Float) {
    val c = deck.centre; val r = deck.radius
    val band = r * RiffTurntable.ringBand
    drawCircle(Color.White.copy(alpha = RiffTurntable.ringLit * alpha), r * ring.share + band / 2f, c, style = Stroke(1f))
    drawCircle(Color.White.copy(alpha = RiffTurntable.ringSheen * alpha), r * ring.share, c,
        style = Stroke(band * RiffTurntable.ringGloss))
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
private fun DrawScope.drawTonearm(deck: DeckGeometry, needle: Offset, art: TonearmArt) {
    val r = deck.radius; val p = deck.pivot; val arm = deck.armLength
    // Static parts first: the arm rest and the cueing lever.
    drawCircle(RiffTurntable.metalShadow, art.restShadowRadius, art.restShadowCentre)
    drawCircle(art.restBrush, art.restRadius, art.restCentre)
    drawRoundRect(art.leverBrush, art.leverTopLeft, art.leverSize, art.leverCorners)
    // The flush mount stays fixed while the gimbal and arm swing across the record.
    drawRoundRect(art.shadowColour, art.tabTopLeft + art.mountShadow, art.tabSize, art.tabCorners)
    drawRoundRect(art.tabBrush, art.tabTopLeft, art.tabSize, art.tabCorners)
    art.screws.forEach { screw ->
        drawCircle(RiffTurntable.metalDark, art.screwRadius, screw)
        drawCircle(RiffTurntable.metalShadow, art.screwRadius * .72f, screw)
        drawLine(RiffTurntable.metalMid.copy(alpha = RiffTurntable.screwSlotHighlight), screw - Offset(art.screwRadius * .44f, 0f),
            screw + Offset(art.screwRadius * .44f, 0f), r * .003f)
    }
    drawCircle(art.shadowColour, art.base, p + art.mountShadow)
    drawCircle(art.bevel, art.base, p)
    drawCircle(RiffTurntable.graphite, art.base * .95f, p)
    drawCircle(RiffTurntable.metalShadow, art.base * .87f, p, style = Stroke(r * .003f))

    val degrees = atan2(needle.y - p.y, needle.x - p.x) * 180f / PI.toFloat()
    fun DrawScope.armBody(shadow: Boolean) {
        drawRect(if (shadow) art.shadowMetal else art.tubeMetal, Offset(art.behind, p.y - art.tube / 2f),
            Size(art.shellStart - art.behind, art.tube))
        // The knurled counterweight behind the pivot.
        drawRoundRect(if (shadow) art.shadowMetal else art.weightMetal, Offset(art.cwStart, p.y - art.cw / 2f),
            Size(art.cwEnd - art.cwStart, art.cw), androidx.compose.ui.geometry.CornerRadius(art.cw * .07f))
        if (!shadow) {
            drawRect(RiffTurntable.metalShadow.copy(alpha = RiffTurntable.knurlShadow),
                Offset(art.bandStart, p.y - art.cw / 2f), Size(art.bandWidth, art.cw))
            for (k in 1 until RiffTurntable.knurls) {
                val x = art.bandStart + art.bandWidth * k / RiffTurntable.knurls
                drawLine(RiffTurntable.metalMid.copy(alpha = RiffTurntable.knurlHighlight),
                    Offset(x, p.y - art.cw * .44f), Offset(x, p.y + art.cw * .44f), r * .0025f)
            }
        }
        // The tapered headshell, its finger lift, and the cartridge with its stylus at the needle.
        drawPath(art.shell, if (shadow) art.shadowMetal else art.shellMetal)
        drawLine(if (shadow) art.shadowColour else RiffTurntable.metalMid,
            Offset(p.x + arm, p.y - art.shellWidth / 2f),
            Offset(p.x + arm + r * RiffTurntable.fingerLift * .4f, p.y - art.shellWidth / 2f - r * RiffTurntable.fingerLift),
            r * .01f, StrokeCap.Round)
        if (!shadow) {
            drawRect(RiffTurntable.cartridge, art.cartridgeTopLeft, art.cartridgeSize)
            drawRect(RiffTurntable.cartridgeEdge, art.cartridgeTopLeft, art.cartridgeSize, style = Stroke(1f))
            drawCircle(RiffTurntable.metalLight, r * .006f, Offset(p.x + arm, p.y))
        }
    }
    // The arm's shadow on the record, then the arm itself.
    withTransform({ translate(r * RiffTurntable.shadowDx, r * RiffTurntable.shadowDy); rotate(degrees, p) }) { armBody(true) }
    withTransform({ rotate(degrees, p) }) {
        armBody(false)
        // In plan view the gimbal's crossbar sits between two graphite shoulders.
        drawRoundRect(art.axleBrush, p - Offset(art.bearingWidth / 2f, art.axle / 2f), Size(art.bearingWidth, art.axle),
            androidx.compose.ui.geometry.CornerRadius(art.bearingWidth * .22f))
        for (side in SIDES) {
            val edge = p.y + side * art.axle / 2f
            drawRoundRect(art.shoulderBrush, Offset(p.x - art.shoulder / 2f, edge - art.bearingWidth / 2f),
                Size(art.shoulder, art.bearingWidth), androidx.compose.ui.geometry.CornerRadius(art.bearingWidth * .18f))
            drawOval(RiffTurntable.metalDark,
                Offset(p.x - art.bearingWidth / 3f, edge + side * art.bearingWidth / 2f - art.bearingWidth / 6f),
                Size(art.bearingWidth * 2f / 3f, art.bearingWidth / 3f))
        }
    }
}

/** The tonearm's gradients and headshell path at one deck size: built when the draw cache invalidates, never per frame. */
private class TonearmArt(val deck: DeckGeometry) {
    val r = deck.radius
    val p = deck.pivot
    val arm = deck.armLength

    val restCentre = deck.centre + Offset(r * RiffTurntable.armRestX, r * RiffTurntable.armRestY)
    val restShadowCentre = restCentre + Offset(r * .01f, r * .015f)
    val restRadius = r * RiffTurntable.armRest
    val restShadowRadius = restRadius * 1.3f
    val restBrush = Brush.radialGradient(listOf(RiffTurntable.metalLight, RiffTurntable.metalDark),
        center = restCentre - Offset(r * .01f, r * .01f), radius = restRadius * 1.4f)

    val leverTopLeft = deck.centre + Offset(r * RiffTurntable.cueLeverX, r * RiffTurntable.cueLeverY)
    val leverSize = Size(r * RiffTurntable.cueLeverWidth, r * RiffTurntable.cueLeverLength)
    val leverCorners = androidx.compose.ui.geometry.CornerRadius(r * RiffTurntable.cueLeverWidth / 2f)
    val leverBrush = Brush.horizontalGradient(listOf(RiffTurntable.metalMid, RiffTurntable.metalLight, RiffTurntable.metalDark),
        startX = leverTopLeft.x, endX = leverTopLeft.x + r * RiffTurntable.cueLeverWidth)

    val base = r * RiffTurntable.bearingBase
    val tabWidth = r * RiffTurntable.mountTabWidth
    val tabLength = r * RiffTurntable.mountTabLength
    val tabTopLeft = p - Offset(0f, tabWidth / 2f)
    val tabSize = Size(tabLength, tabWidth)
    val tabCorners = androidx.compose.ui.geometry.CornerRadius(tabWidth / 2f)
    val mountShadow = Offset(r * .014f, r * .024f)
    val shadowColour = Color.Black.copy(alpha = RiffTurntable.armShadow)
    val tabBrush = Brush.verticalGradient(listOf(RiffTurntable.graphite, RiffTurntable.metalShadow),
        startY = tabTopLeft.y, endY = tabTopLeft.y + tabWidth)
    val screwRadius = r * RiffTurntable.screw
    val screws = listOf(.62f, .87f).map { share -> p + Offset(tabLength * share, 0f) }
    val bevel = Brush.linearGradient(listOf(RiffTurntable.metalMid, RiffTurntable.metalShadow),
        start = p - Offset(base, base), end = p + Offset(base, base))

    val tube = r * RiffTurntable.armTube
    val behind = p.x - r * RiffTurntable.armBehind
    val shellStart = p.x + arm * RiffTurntable.headshellStart
    val shadowMetal = Brush.linearGradient(listOf(shadowColour, shadowColour))
    val tubeMetal = Brush.verticalGradient(0f to RiffTurntable.metalLight, .35f to RiffTurntable.metalMid, 1f to RiffTurntable.metalDark,
        startY = p.y - tube / 2f, endY = p.y + tube / 2f)
    val cwStart = p.x - r * RiffTurntable.counterweightEnd
    val cwEnd = p.x - r * RiffTurntable.counterweightStart
    val cw = r * RiffTurntable.counterweightThickness
    val weightMetal = Brush.verticalGradient(
        0f to RiffTurntable.metalDark, .28f to RiffTurntable.metalMid,
        .55f to RiffTurntable.metalDark, 1f to RiffTurntable.metalShadow,
        startY = p.y - cw / 2f, endY = p.y + cw / 2f,
    )
    val bandWidth = (cwEnd - cwStart) * RiffTurntable.knurlBand
    val bandStart = cwStart + (cwEnd - cwStart) * .10f
    val shellWidth = r * RiffTurntable.headshellWidth
    val shell = Path().apply {
        moveTo(shellStart, p.y - tube / 2f); lineTo(p.x + arm + r * .01f, p.y - shellWidth / 2f)
        lineTo(p.x + arm + r * .01f, p.y + shellWidth / 2f); lineTo(shellStart, p.y + tube / 2f); close()
    }
    val shellMetal = Brush.verticalGradient(0f to RiffTurntable.metalLight, .5f to RiffTurntable.metalMid,
        1f to RiffTurntable.metalDark, startY = p.y - shellWidth / 2f, endY = p.y + shellWidth / 2f)
    val cartridgeTopLeft = Offset(p.x + arm - r * RiffTurntable.cartridgeLength * .8f, p.y - r * RiffTurntable.cartridgeWidth / 2f)
    val cartridgeSize = Size(r * RiffTurntable.cartridgeLength, r * RiffTurntable.cartridgeWidth)

    val axle = r * RiffTurntable.bearingAxle
    val bearingWidth = r * RiffTurntable.bearingThickness
    val shoulder = r * RiffTurntable.bearingShoulder
    val axleBrush = Brush.horizontalGradient(
        0f to RiffTurntable.metalShadow, .36f to RiffTurntable.metalMid, 1f to RiffTurntable.metalDark,
        startX = p.x - bearingWidth / 2f, endX = p.x + bearingWidth / 2f,
    )
    val shoulderBrush = Brush.horizontalGradient(listOf(RiffTurntable.metalDark, RiffTurntable.graphite, RiffTurntable.metalShadow),
        startX = p.x - shoulder / 2f, endX = p.x + shoulder / 2f)
}

private val SIDES = floatArrayOf(-1f, 1f)

/** The spinning frame's spindle gradient at one deck size: built with the vinyl cache, reused by every frame. */
private class VinylFrameArt(deck: DeckGeometry) {
    /** The round outlines the record's and the label's pictures are drawn inside (see [recordOutline]). */
    val outline = Path().apply { addOval(deck.recordOutline()) }
    val label = Path().apply { addOval(Rect(deck.centre, (deck.radius * RiffTurntable.label - .5f).coerceAtLeast(.5f))) }
    val spindle = deck.radius * RiffTurntable.spindle
    val spindleShadow = deck.centre + Offset(spindle * .3f, spindle * .4f)
    val spindleBrush = Brush.radialGradient(listOf(RiffTurntable.metalLight, RiffTurntable.metalMid, RiffTurntable.metalDark),
        center = deck.centre - Offset(spindle * .4f, spindle * .4f), radius = spindle * 1.4f)
}

/** UI-02/03: one square cap raster per song shape, scaled to any deck instead of one raster per exact pixel size. */
private const val VINYL_CAP_PX = 440
private val VINYL_CAP_DECK = DeckGeometry.of(Size(VINYL_CAP_PX.toFloat(), VINYL_CAP_PX.toFloat()))

/** The record's still parts as one square picture, drawn at any size inside [recordOutline]. */
internal fun vinylRaster(grooves: List<Pair<Float, Float>>, sections: List<SectionRing>,
    density: androidx.compose.ui.unit.Density = androidx.compose.ui.unit.Density(1f),
    direction: androidx.compose.ui.unit.LayoutDirection = androidx.compose.ui.unit.LayoutDirection.Ltr): ImageBitmap =
    ImageBitmap(VINYL_CAP_PX, VINYL_CAP_PX).also { bmp ->
        val side = VINYL_CAP_PX.toFloat()
        CanvasDrawScope().draw(density, direction, Canvas(bmp), Size(side, side)) { drawVinylStatic(VINYL_CAP_DECK, grooves, sections) }
        bmp.asSkiaBitmap().setImmutable()
    }

/** UI-02/03: counts vinyl rasters for tests; hovering a ring or animating a split must not add one. */
internal object TurntableRasterStats {
    private val vinyls = java.util.concurrent.atomic.AtomicInteger()
    val vinylRasters: Int get() = vinyls.get()
    fun reset() { vinyls.set(0) }
    internal fun vinylRasterized() { vinyls.incrementAndGet() }
}

/** The first visible deck is the neutral, pre-rendered vinyl in the live deck's geometry. */
private fun DrawScope.drawRecordPreview(deck: DeckGeometry, preview: ImageBitmap?, previewAlpha: Float = RiffOpacity.opaque) {
    val centre = deck.centre
    val radius = deck.radius
    if (preview == null) {
        drawCircle(RiffTurntable.mat, radius * RiffTurntable.matEdge, centre, alpha = previewAlpha)
        drawCircle(RiffTurntable.vinylDeep, radius, centre, alpha = previewAlpha)
    } else {
        val side = (radius * RiffTurntable.previewSidePerRadius).roundToInt().coerceAtLeast(1)
        drawImage(preview, dstOffset = IntOffset((centre.x - side / 2f).roundToInt(), (centre.y - side / 2f).roundToInt()),
            dstSize = IntSize(side, side), alpha = previewAlpha, filterQuality = FilterQuality.Low)
    }
}

internal object TurntablePreview {
    val image = lazy {
        checkNotNull(TurntablePreview::class.java.getResourceAsStream("/turntable-preview.png"))
            .use { it.readBytes().decodeToImageBitmap() }
            .also { it.asSkiaBitmap().setImmutable() }
    }
    fun loaded(): ImageBitmap? = if (image.isInitialized()) image.value else null
}

/** Warm the bundled vinyl preview, default vinyl platter raster, and turntable resources off the UI thread. */
internal fun prewarmTurntableRuntime() {
    TurntablePreview.image.value
    val defaultGrooves = grooveRings(null)
    labelGrain()
    dustSpecks()
    DeckGeometry.of(Size(360f, 360f))
    if (TurntableBitmapCache.peekVinyl(VINYL_CAP_PX, defaultGrooves, emptyList()) == null) {
        TurntableBitmapCache.vinyl(VINYL_CAP_PX, defaultGrooves, emptyList()) {
            vinylRaster(defaultGrooves, emptyList())
        }
    }
}

/** Small 2-entry LRU cache so reopening the Full Player reuses already-rendered vinyl and label bitmaps in 0ms. */
private object TurntableBitmapCache {
    // UI-02/03: one cap-sized entry per song shape. Size and hover are not part of the key: the raster is scaled to the
    // deck and the hovered ring is drawn live, so resizing, splitting and hovering never rasterize again.
    private data class VinylKey(val side: Int, val grooves: List<Pair<Float, Float>>, val sections: List<SectionRing>)
    private data class LabelKey(val side: Int, val artworkId: Int, val fallback: Int, val ring: String)
    private val vinyls = object : LinkedHashMap<VinylKey, ImageBitmap>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<VinylKey, ImageBitmap>?) = size > 2
    }
    private val labels = object : LinkedHashMap<LabelKey, ImageBitmap>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<LabelKey, ImageBitmap>?) = size > 4
    }
    fun peekVinyl(side: Int, grooves: List<Pair<Float, Float>>, sections: List<SectionRing>): ImageBitmap? {
        val key = VinylKey(side, grooves, sections)
        return synchronized(vinyls) { vinyls[key] }
    }
    fun vinyl(side: Int, grooves: List<Pair<Float, Float>>, sections: List<SectionRing>, build: () -> ImageBitmap): ImageBitmap {
        val key = VinylKey(side, grooves, sections)
        synchronized(vinyls) { vinyls[key] }?.let { return it }
        // A worker rasterizing a cold record must never hold the lock used by UI cache reads.
        val bitmap = build()
        return synchronized(vinyls) { vinyls.getOrPut(key) { bitmap } }
    }
    fun peekLabel(side: Int, artwork: ImageBitmap?, fallback: Color, ring: String): ImageBitmap? {
        val key = LabelKey(side, System.identityHashCode(artwork), fallback.toArgb(), ring)
        return synchronized(labels) { labels[key] }
    }
    fun label(side: Int, artwork: ImageBitmap?, fallback: Color, ring: String, build: () -> ImageBitmap): ImageBitmap {
        val key = LabelKey(side, System.identityHashCode(artwork), fallback.toArgb(), ring)
        synchronized(labels) { labels[key] }?.let { return it }
        val bitmap = build()
        return synchronized(labels) { labels.getOrPut(key) { bitmap } }
    }
}
