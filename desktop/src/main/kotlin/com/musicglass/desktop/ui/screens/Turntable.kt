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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
 * on the vinyl scrubs about eight seconds a turn; a quick sideways flick skips, the record sliding out and the next one
 * in. A click on the label plays or pauses, the record slowing to a stop and spinning back up; a double-click likes,
 * with a heart rising from the record. Under reduced motion the record does not spin or slide; everything else works.
 */
@Composable
internal fun Turntable(
    track: SongItem, artwork: ImageBitmap?, playing: Boolean, liked: Boolean, position: State<Long>,
    onSeek: (Long) -> Unit, onTogglePlay: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit, onLike: () -> Unit,
    modifier: Modifier = Modifier, dust: Boolean = false,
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
    val ring = remember(track.title, track.artist) { "${track.title} · ${track.artist}".uppercase() }
    val grooves = remember { grooveRings() }
    val grain = remember { labelGrain() }
    val specks = remember { dustSpecks() }

    // 4: on play the record spins up; on pause it slows to a stop.
    LaunchedEffect(playing, motion.reduced) {
        speed.animateTo(if (playing && !motion.reduced) 1f else 0f,
            tween(if (playing) RiffTurntable.spinUpMs else RiffTurntable.spinDownMs))
    }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            if (speed.value == 0f) { last = 0L; snapshotFlow { speed.value }.first { it > 0f } }
            withFrameNanos { now ->
                if (last != 0L && hold !is DeckHold.Vinyl)
                    angle = (angle + speed.value * RiffTurntable.degreesPerSecond * (now - last) / 1e9f) % 360f
                last = now
            }
        }
    }
    // 3: a new song's record slides in from the right (the old one slid out on a flick).
    var firstTrack by remember { mutableStateOf(true) }
    LaunchedEffect(track.id) {
        if (firstTrack) { firstTrack = false; return@LaunchedEffect }
        if (motion.reduced || width == 0f) { slide.snapTo(0f); return@LaunchedEffect }
        if (slide.value == 0f) slide.snapTo(width)
        else slide.snapTo(-slide.value)
        slide.animateTo(0f, tween(RiffTurntable.slideMs))
    }

    BoxWithConstraints(modifier.semantics { contentDescription = "Turntable" }) {
        val density = LocalDensity.current
        Canvas(Modifier.fillMaxSize().pointerInput(track.id, playing, liked) {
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
                val startedAt = down.uptimeMillis
                var dragging = false
                var turned = 0f
                var lastAngle = atan2(start.y - deck.centre.y, start.x - deck.centre.x)
                var point = start
                var endedAt = startedAt
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    endedAt = change.uptimeMillis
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
                val moved = point - start
                when {
                    held is DeckHold.Arm -> {
                        // 1: dropped on the grooves it seeks there; lifted off the record it pauses.
                        val share = deck.progressForRing((point - deck.centre).getDistance())
                        if (share != null) onSeek((share * duration).toLong()) else if (playing) onTogglePlay()
                    }
                    dragging && onVinyl && !onArm && abs(moved.x) > deck.radius * RiffTurntable.flickShare &&
                        abs(moved.x) > abs(moved.y) * 2 && endedAt - startedAt < RiffTurntable.flickMs -> {
                        // 3: a quick sideways flick skips; the record slides out the way it was thrown.
                        val next = moved.x < 0
                        scope.launch {
                            if (!motion.reduced) slide.animateTo(if (next) -size.width.toFloat() else size.width.toFloat(),
                                tween(RiffTurntable.slideMs / 2))
                            if (next) onNext() else onPrevious()
                        }
                    }
                    held is DeckHold.Vinyl -> onSeek(held.previewMs)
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
            val duration = track.durationMs.coerceAtLeast(1L)
            val shownMs = (hold as? DeckHold.Vinyl)?.previewMs ?: position.value
            translate(left = slide.value) {
                drawRecord(deck, angle, artwork, track.dominantColor, grooves, grain, if (dust) specks else null) {
                    drawLabelText(deck, ring, measurer, labelStyle)
                }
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
                RiffLikeIcon(true, RiffColors.pink, Modifier.fillMaxSize())
            }
        }
    }
}

/** The grooves' radii (shares of R) and brightness, slightly uneven like real pressing. */
private fun grooveRings(): List<Pair<Float, Float>> {
    val random = java.util.Random(33)
    return List(RiffTurntable.grooveCount) { index ->
        val share = RiffTurntable.grooveInner + (RiffTurntable.grooveOuter - RiffTurntable.grooveInner) *
            index / (RiffTurntable.grooveCount - 1f)
        share to (RiffTurntable.grooveDim + (RiffTurntable.grooveBright - RiffTurntable.grooveDim) * random.nextFloat())
    }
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

/** The platter, the record's shadow, the vinyl, its grooves and sheen, and the label turned by [angle]. */
private fun DrawScope.drawRecord(deck: DeckGeometry, angle: Float, artwork: ImageBitmap?, fallback: Color,
    grooves: List<Pair<Float, Float>>, grain: List<Triple<Float, Float, Boolean>>, dust: List<Pair<Float, Float>>?,
    labelText: DrawScope.() -> Unit) {
    val c = deck.centre; val r = deck.radius
    val shadowCentre = c + Offset(r * RiffTurntable.shadowDx, r * RiffTurntable.shadowDy)
    // Depth: the platter's soft shadow, then its dark rubber mat edge peeking out under the record.
    drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = RiffTurntable.recordShadow),
        .9f to Color.Black.copy(alpha = RiffTurntable.recordShadow), 1f to Color.Transparent,
        center = shadowCentre, radius = r * RiffTurntable.matEdge * 1.06f), r * RiffTurntable.matEdge * 1.06f, shadowCentre)
    drawCircle(RiffTurntable.mat, r * RiffTurntable.matEdge, c)
    drawCircle(RiffTurntable.matRim, r * RiffTurntable.matEdge, c, style = Stroke(r * .006f))
    drawCircle(Brush.radialGradient(0f to RiffTurntable.vinylBody, 1f to RiffTurntable.vinylDeep, center = c, radius = r), r, c)
    // Grooves: fine rings of uneven brightness, and a smooth run-out before the label.
    grooves.forEach { (share, light) ->
        drawCircle(Color.White.copy(alpha = light), r * share, c, style = Stroke(1f))
    }
    drawCircle(Color.White.copy(alpha = RiffTurntable.runOutSheen), r * (RiffTurntable.runOut + RiffTurntable.grooveInner) / 2f, c,
        style = Stroke(r * (RiffTurntable.grooveInner - RiffTurntable.runOut)))
    // Glints in the grooves turn with the record, so it reads as spinning under the still light.
    rotate(angle, c) {
        val glint = Color.White.copy(alpha = RiffTurntable.grooveGlint)
        for (index in 0 until 7) {
            val share = RiffTurntable.grooveInner + (RiffTurntable.grooveOuter - RiffTurntable.grooveInner) * (index * 2 + 1) / 14f
            drawArc(glint, index * 53f, 18f + index * 4f, false, c - Offset(r * share, r * share),
                Size(r * share * 2, r * share * 2), style = Stroke(1.2f))
        }
        dust?.forEach { (deg, share) -> drawCircle(Color.White.copy(alpha = RiffTurntable.dust), 1.1f, polar(c, deg, r * share)) }
    }
    // The sheen: two soft light bands fixed to the window, not the record.
    val a = RiffTurntable.sheenAngle / 360f; val s = RiffTurntable.sheenSpread / 360f; val b = (a + .5f) % 1f
    val clear = Color.White.copy(alpha = RiffTurntable.clear)
    val sheen = Brush.sweepGradient(0f to clear, (b - s) to clear,
        b to Color.White.copy(alpha = RiffTurntable.sheenOpposite), (b + s) to clear, (a - s) to clear,
        a to Color.White.copy(alpha = RiffTurntable.sheen), (a + s) to clear, 1f to clear, center = c)
    drawCircle(sheen, r * (RiffTurntable.grooveOuter + RiffTurntable.runOut) / 2f, c,
        style = Stroke(r * (RiffTurntable.grooveOuter - RiffTurntable.runOut)))
    // The raised lip at the edge, lit from the top left.
    drawCircle(Brush.linearGradient(listOf(Color.White.copy(alpha = RiffTurntable.lipLight), Color.Black.copy(alpha = RiffTurntable.lipDark)),
        start = c - Offset(r, r), end = c + Offset(r, r)), r * (RiffTurntable.lip + 1f) / 2f, c, style = Stroke(r * (1f - RiffTurntable.lip)))
    // The label: the artwork, printed slightly matte with a paper grain, and the text curving round it.
    val labelRadius = r * RiffTurntable.label
    rotate(angle, c) {
        val circle = Path().apply { addOval(Rect(c, labelRadius)) }
        clipPath(circle) {
            if (artwork != null) {
                val side = minOf(artwork.width, artwork.height)
                drawImage(artwork, IntOffset((artwork.width - side) / 2, (artwork.height - side) / 2), IntSize(side, side),
                    IntOffset((c.x - labelRadius).roundToInt(), (c.y - labelRadius).roundToInt()),
                    IntSize((labelRadius * 2).roundToInt(), (labelRadius * 2).roundToInt()))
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
    // The spindle: brushed metal through a small hole.
    val spindle = r * RiffTurntable.spindle
    drawCircle(Color.Black.copy(alpha = RiffTurntable.armShadow), spindle * 1.6f, c + Offset(spindle * .3f, spindle * .4f))
    drawCircle(Brush.radialGradient(listOf(RiffTurntable.metalLight, RiffTurntable.metalMid, RiffTurntable.metalDark),
        center = c - Offset(spindle * .4f, spindle * .4f), radius = spindle * 1.4f), spindle, c)
}

/** The title and artist printed round the label's edge, centred at the top. */
private fun DrawScope.drawLabelText(deck: DeckGeometry, text: String, measurer: androidx.compose.ui.text.TextMeasurer,
    style: TextStyle) {
    val radius = deck.radius * (RiffTurntable.label - RiffTurntable.textBand / 2f)
    // The text scales with the record, and is left off when the record is too small to read it.
    val fontPx = deck.radius * RiffTurntable.labelTextShare
    if (fontPx < RiffTurntable.labelTextMinPx) return
    val sized = style.copy(fontSize = fontPx.toSp())
    val layouts = text.map { measurer.measure(it.toString(), sized) }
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
    // The bearing's base plate.
    drawCircle(Color.Black.copy(alpha = RiffTurntable.armShadow), r * RiffTurntable.bearingBase, p + Offset(r * RiffTurntable.shadowDx, r * RiffTurntable.shadowDy))
    drawCircle(Brush.radialGradient(listOf(RiffTurntable.metalMid, RiffTurntable.metalShadow), center = p - Offset(r * .04f, r * .04f),
        radius = r * RiffTurntable.bearingBase * 1.3f), r * RiffTurntable.bearingBase, p)
    for (index in 0 until 3) drawCircle(RiffTurntable.screwColour, r * RiffTurntable.screw,
        polar(p, 30f + index * 120f, r * (RiffTurntable.bearingBase + RiffTurntable.bearing) / 2f))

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
        val weight = if (shadow) metal else Brush.verticalGradient(0f to RiffTurntable.metalLight, .4f to RiffTurntable.metalMid,
            1f to RiffTurntable.metalShadow, startY = p.y - cw / 2f, endY = p.y + cw / 2f)
        drawRoundRect(weight, Offset(cwStart, p.y - cw / 2f), Size(cwEnd - cwStart, cw), androidx.compose.ui.geometry.CornerRadius(cw * .12f))
        if (!shadow) for (k in 1 until RiffTurntable.knurls) {
            val x = cwStart + (cwEnd - cwStart) * k / RiffTurntable.knurls
            drawLine(RiffTurntable.metalShadow.copy(alpha = RiffTurntable.lipDark), Offset(x, p.y - cw / 2f), Offset(x, p.y + cw / 2f), 1f)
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
    withTransform({ rotate(degrees, p) }) { armBody(false) }
    // The bearing housing on top, with a highlight from the top left.
    drawCircle(Brush.radialGradient(listOf(RiffTurntable.metalLight, RiffTurntable.metalMid, RiffTurntable.metalDark),
        center = p - Offset(r * .03f, r * .03f), radius = r * RiffTurntable.bearing * 1.2f), r * RiffTurntable.bearing, p)
    drawCircle(RiffTurntable.metalShadow, r * RiffTurntable.bearing, p, style = Stroke(1f))
}
