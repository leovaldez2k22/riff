package com.musicglass.personal

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.IntOffset
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** From this many on the shelf has no end: after the last record comes the first. */
internal const val SHELF_LOOPS_FROM = 5

/** How many places record [i] stands to the right of the front, for a shelf moved by [pos] places. */
internal fun shelfOff(i: Int, pos: Float, n: Int): Float {
    val d = i - pos
    return if (n < SHELF_LOOPS_FROM) d else (d + n / 2f).mod(n.toFloat()) - n / 2f
}
internal fun shelfFront(pos: Float, n: Int): Int = if (n == 0) 0 else pos.roundToInt().mod(n)
/** Where a let-go shelf comes to rest. A short one has ends. */
internal fun shelfRest(target: Float, n: Int): Float = target.roundToInt().toFloat().let { if (n >= SHELF_LOOPS_FROM) it else it.coerceIn(0f, (n - 1).coerceAtLeast(0).toFloat()) }
/** A short shelf gives a little when pulled past an end. */
internal fun shelfPull(pos: Float, n: Int): Float = when {
    n >= SHELF_LOOPS_FROM -> pos
    pos < 0 -> pos * .3f
    pos > n - 1 -> n - 1 + (pos - n + 1) * .3f
    else -> pos
}
/** Places a flick of [velocity] places a second goes on for. */
internal fun shelfFlick(velocity: Float) = (velocity * .16f).coerceIn(-6f, 6f)

/**
 * An artist's records as one shelf: the front one shows its sleeve, its disc looking out, the others turned away beside it.
 * Dragged with a finger or the arrow keys; a tap on the front one turns it over to its songs.
 */
@Composable internal fun RecordShelf(records: List<ProviderHomeCard>, singles: Boolean, details: RecordDetails, tone: State<Color>, startAt: Int, onFront: (Int) -> Unit,
    playingId: String?, playing: Boolean, onPlay: (ProviderHomeCard, Int?) -> Unit, onOpen: (ProviderHomeCard) -> Unit) {
    val n = records.size
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val motion = LocalMotionPolicy.current
    val pos = remember(records) { Animatable(startAt.coerceIn(0, (n - 1).coerceAtLeast(0)).toFloat()) }
    val perRecord = with(density) { RiffArtist.drag.toPx() }
    val pulled = remember(records) { floatArrayOf(0f) }
    var moving by remember(records) { mutableStateOf<Job?>(null) }
    val front by remember(records) { derivedStateOf { shelfFront(pos.value, n) } }
    var turned by remember(records) { mutableStateOf(false) }
    val card = records[front]
    LaunchedEffect(card) { onFront(front); delay(SETTLE_MS); details.want(card) }
    fun go(to: Float, velocity: Float = 0f) {
        moving?.cancel()
        moving = scope.launch { pos.animateTo(to, GlassMotion.thrown(motion), velocity) }
    }
    fun step(by: Int) { if (!turned) { uiHaptic(HapticCue.Selection); go(shelfRest(pos.targetValue.roundToInt() + by.toFloat(), n)) } }
    val turn by animateFloatAsState(if (turned) 1f else 0f, GlassMotion.timed(GlassMotion.playerMs, motion), label = "turn over")
    var panelPx by remember(records) { mutableIntStateOf(0) }
    val stage = if (turned && panelPx > 0) with(density) { panelPx.toDp() } + RiffArtist.panelUnder else RiffArtist.stage
    val height by animateDpAsState(stage, GlassMotion.timed(GlassMotion.screenMs, motion), label = "stage")
    val page = details.page(card)
    val here = playingId != null && page?.albumTracks?.any { it.videoId == playingId } == true

    Box(Modifier.fillMaxWidth()) {
        // The front record's colours on the page behind it, gone at both ends of the section.
        Box(Modifier.matchParentSize()) {
            val near by remember(records) { derivedStateOf { records.indices.filter { abs(shelfOff(it, pos.value, n)) < 1f } } }
            near.forEach { i -> key(records[i].key()) { TinyCover(records[i].artworkUrl, Modifier.matchParentSize().graphicsLayer { alpha = .9f * (1f - abs(shelfOff(i, pos.value, n))).coerceIn(0f, 1f) }) } }
            Box(Modifier.matchParentSize().drawBehind { drawRect(Brush.verticalGradient(0f to tone.value, .3f to tone.value.copy(alpha = .25f), .66f to tone.value.copy(alpha = .25f), 1f to tone.value)) })
        }
        Column {
            Box(Modifier.fillMaxWidth().height(height).testTag("record_stage")
                .onPreviewKeyEvent { e -> if (e.type != KeyEventType.KeyDown || e.key != Key.DirectionLeft && e.key != Key.DirectionRight) false else { step(if (e.key == Key.DirectionRight) 1 else -1); true } }
                .draggable(rememberDraggableState { dx -> pulled[0] -= dx / perRecord; val to = shelfPull(pulled[0], n); scope.launch { pos.snapTo(to) } },
                    Orientation.Horizontal, enabled = !turned && n > 1, onDragStarted = { moving?.cancel(); pulled[0] = pos.value },
                    onDragStopped = { v -> go(shelfRest(pos.value + shelfFlick(-v / perRecord), n), -v / perRecord) })) {
                val near by remember(records) { derivedStateOf { records.indices.filter { abs(shelfOff(it, pos.value, n)) <= 2.5f } } }
                near.forEach { i -> key(records[i].key()) {
                    ShelfRecord(records[i], singles, { shelfOff(i, pos.value, n) }, { turn }, i == front, n, i, here && i == front, here && i == front && playing,
                        onStep = ::step) { if (i == front) { uiHaptic(); turned = !turned } else step(shelfOff(i, pos.value.roundToInt().toFloat(), n).roundToInt()) }
                } }
                if (turned || turn > 0f) RecordBack(card, page, details.error(card), playingId, Modifier.zIndex(ON_TOP).align(Alignment.TopCenter).padding(horizontal = RiffArtist.edge).padding(top = RiffArtist.panelTop).widthIn(max = RiffArtist.widest)
                    .wrapContentHeight(Alignment.Top, unbounded = true).onSizeChanged { panelPx = it.height }
                    .graphicsLayer { val t = ((turn - .5f) * 2f).coerceIn(0f, 1f); alpha = if (turn < .5f) 0f else 1f; rotationY = -90f * (1f - t); scaleX = .8f + .2f * t; scaleY = scaleX; cameraDistance = CAMERA },
                    tone, onClose = { uiHaptic(); turned = false }, onRetry = { scope.launch { details.want(card) } }, onPlay = { onPlay(card, it) }, onAll = { onOpen(card) })
            }
            Row(Modifier.padding(horizontal = RiffArtist.edge).padding(top = RiffSpace.item).heightIn(min = RiffArtist.info), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                    Text(card.title, color = White, style = RiffArtist.record, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("record_title"))
                    Text(recordLine(card, page), color = PageColour.dim, style = RiffArtist.small, modifier = Modifier.padding(top = RiffSpace.progressLine).testTag("record_line"))
                }
                RoundAction(if (turned) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.List, string(R.string.songs), "record_songs") { uiHaptic(); turned = !turned }
                Spacer(Modifier.width(RiffSpace.rowPad))
                RoundAction(if (here && playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, string(if (here && playing) R.string.pause else R.string.play), "record_play", light = true) { uiHaptic(); onPlay(card, null) }
            }
        }
    }
}
/** A record has to stay in front this long before its songs are asked for, so a flick through thirty asks for one or two. */
private const val SETTLE_MS = 300L
private const val CAMERA = 14f
/** Above the sleeve it belongs to, which is still there and would take the taps. */
private const val ON_TOP = 200f

@Composable private fun BoxScope.ShelfRecord(card: ProviderHomeCard, single: Boolean, off: () -> Float, turn: () -> Float, front: Boolean, count: Int, index: Int, up: Boolean, spinning: Boolean,
    onStep: (Int) -> Unit, onTap: () -> Unit) {
    val side = if (single) RiffArtist.single else RiffArtist.album
    val rise by animateDpAsState(if (up) RiffArtist.discPlaying else if (single) RiffArtist.discSingle else RiffArtist.discAlbum, GlassMotion.timed(GlassMotion.playerMs, LocalMotionPolicy.current), label = "disc")
    val next = string(R.string.next_record); val previous = string(R.string.previous_record)
    Box(Modifier.align(Alignment.TopCenter).padding(top = if (single) RiffArtist.singleTop else RiffArtist.albumTop).requiredSize(side)
        .layout { m, c -> val p = m.measure(c); layout(p.width, p.height) { p.placeWithLayer(IntOffset.Zero, 100f - (abs(off()) * 10).roundToInt()) {
            val d = off(); val a = abs(d); val k = d.coerceIn(-1f, 1f)
            translationX = k * (if (single) RiffArtist.singleStep else RiffArtist.albumStep).toPx() + (d - k) * RiffArtist.farStep.toPx()
            rotationY = -k * 56f; cameraDistance = CAMERA
            val s = 1f - minOf(a, 3f) * .06f; scaleX = s; scaleY = s
            alpha = (if (a > 1.9f) ((2.5f - a) / .6f).coerceIn(0f, 1f) else 1f) * if (front) 1f else (1f - turn() * 2f).coerceIn(0f, 1f)
        } } }) {
        // The disc belongs to the record in front: it sinks into the sleeve as the record leaves.
        if (front || up) RecordDisc(card.artworkUrl, card.key(), single, spinning, Modifier.fillMaxSize().padding(RiffSpace.tight)
            .graphicsLayer { translationY = -rise.toPx() * (1f - abs(off()) * 2.5f).coerceIn(0f, 1f); alpha = (1f - turn() * 4f).coerceIn(0f, 1f) })
        Box(Modifier.fillMaxSize().graphicsLayer { val t = (turn() * 2f).coerceIn(0f, 1f); if (front) { rotationY = 90f * t; scaleX = 1f + .15f * t; scaleY = scaleX; cameraDistance = CAMERA; alpha = if (t >= 1f) 0f else 1f } }
            .shadow(RiffRecord.lift, RoundedCornerShape(RiffRecord.corner)).clip(RoundedCornerShape(RiffRecord.corner))
            .then(if (front) Modifier.semantics {
                contentDescription = card.title; stateDescription = string(R.string.x_of_x, index + 1, count)
                customActions = listOf(CustomAccessibilityAction(next) { onStep(1); true }, CustomAccessibilityAction(previous) { onStep(-1); true })
            }.testTag("record_front") else Modifier.clearAndSetSemantics {})
            .cardPeek(card, RiffRecord.corner, onTap)) {
            CatalogArtwork(card.artworkUrl, card.key(), Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().drawBehind {
                drawRect(Brush.horizontalGradient(0f to Color.White.copy(alpha = .2f), .03f to Color.Transparent, .92f to Color.Transparent, 1f to Color.Black.copy(alpha = .28f)))
                drawRect(Color.Black.copy(alpha = (abs(off()) * .3f).coerceAtMost(.62f)))
            })
        }
    }
}

/** A record turned over: its songs, each with a bar as long as its plays beside the most played. */
@Composable private fun RecordBack(card: ProviderHomeCard, page: CatalogPage?, error: String?, playingId: String?, modifier: Modifier, tone: State<Color>,
    onClose: () -> Unit, onRetry: () -> Unit, onPlay: (Int) -> Unit, onAll: () -> Unit) {
    val songs = page?.albumTracks.orEmpty()
    val most = remember(songs) { songs.mapNotNull { it.facts?.number }.maxOrNull()?.takeIf { it > 0 && songs.size > 1 } }
    Box(modifier.fillMaxWidth().shadow(RiffRecord.lift, RoundedCornerShape(RiffArtist.songCorner)).clip(RoundedCornerShape(RiffArtist.songCorner)).drawBehind { drawRect(tone.value) }.testTag("record_back")) {
        TinyCover(card.artworkUrl, Modifier.matchParentSize()); Box(Modifier.matchParentSize().background(RECORD_SHADE))
        Column(Modifier.padding(vertical = RiffSpace.rowPad)) {
            Row(Modifier.padding(start = RiffSpace.block, end = RiffSpace.item), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(string(R.string.songs), color = White, style = RiffArtist.button)
                    songs.firstOrNull { most != null && it.facts?.number == most }?.let { Text(string(R.string.most_played_x, it.title), color = PageColour.dim, style = RiffArtist.small, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                RoundAction(Icons.Rounded.Close, string(R.string.close), "record_turn_back", onClick = onClose)
            }
            when {
                page == null && error != null -> Column(Modifier.padding(horizontal = RiffSpace.block)) {
                    Text(error, color = White, style = RiffArtist.small)
                    TextButton(hapticClick(onRetry)) { Text(string(R.string.try_again), color = White) }
                }
                page == null -> Box(Modifier.padding(horizontal = RiffSpace.block)) { ListSkeleton(string(R.string.loading), rows = 4) }
                else -> songs.take(RECORD_SONGS).forEachIndexed { i, song -> RecordSong(i + 1, song, song.facts?.number?.let { n -> most?.let { n.toFloat() / it } }, song.videoId == playingId) { uiHaptic(); onPlay(i) } }
            }
            if (songs.size > RECORD_SONGS || page != null && songs.isEmpty()) Box(Modifier.fillMaxWidth().heightIn(min = RiffSpace.touch).clickable(onClick = hapticClick(onAll)).padding(horizontal = RiffSpace.block), contentAlignment = Alignment.CenterStart) {
                Text(if (songs.isEmpty()) string(R.string.open_album) else string(R.string.all_n_songs, songs.size), color = White, style = RiffArtist.button, modifier = Modifier.testTag("record_all")) }
        }
    }
}
private const val RECORD_SONGS = 8
/** Over a bright cover's colours the words still read. */
internal val RECORD_SHADE = Color.Black.copy(alpha = .56f)

@Composable internal fun RecordSong(number: Int, song: ProviderHomeCard, share: Float?, playing: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = RiffSpace.touch).clickable(onClick = onClick).drawBehind {
        if (share != null) drawRoundRect(Color.White.copy(alpha = .17f), androidx.compose.ui.geometry.Offset(-RiffRecord.corner.toPx(), RiffSpace.progressLine.toPx()),
            Size(size.width * share + RiffRecord.corner.toPx(), size.height - 2 * RiffSpace.progressLine.toPx()), CornerRadius(RiffRecord.corner.toPx()))
    }.padding(horizontal = RiffSpace.block), verticalAlignment = Alignment.CenterVertically) {
        Text("$number", color = PageColour.dim, style = RiffArtist.small, modifier = Modifier.widthIn(min = RiffArtist.trackNumber))
        Text(song.title, color = White, style = RiffArtist.title.copy(fontWeight = if (playing) FontWeight.Bold else FontWeight.Medium, textDecoration = if (playing) TextDecoration.Underline else null),
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = RiffSpace.item))
        song.facts?.short?.let { Text(it, color = PageColour.dim, style = RiffArtist.small) }
        Text(song.durationMs?.let(::trackLength).orEmpty(), color = PageColour.dim, style = RiffArtist.small, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.widthIn(min = RiffArtist.trackLength))
    }
}
