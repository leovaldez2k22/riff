package com.musicglass.personal

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Where a cover stood when it was tapped: its middle and size on the screen in pixels, and how it lay. */
internal class CoverSpot(val middle: Offset, val size: Float, val angle: Float = 0f)

/** One period and kind on the page: the same covers and the same heap for as long as it is looked at. */
@Stable internal class Heap(val id: String, val items: List<EncoreItem>, val world: HeapWorld)

/** The heaps of one visit, so that one lies as it was left when the page is scrolled back to it. */
@Stable internal class HeapKeeper {
    var heap by mutableStateOf<Heap?>(null)
    /** Covers of the heap before, on their way out through the floor. */
    var leaving by mutableStateOf<Heap?>(null)
    /** Moves the drawing on by one picture. */
    var picture by mutableIntStateOf(0)
    var awake by mutableStateOf(false)
    fun stir() { awake = true }
}

/**
 * What was played, as a heap of covers as large as the time spent with them. A tap brings one up ([onOpen]), a sideways drag
 * picks one up, a slanted phone lets them slide. Nothing runs while they lie still.
 */
@Composable internal fun EncoreHeap(keeper: HeapKeeper, id: String, items: List<EncoreItem>, kind: String, height: Dp, atRest: Boolean, hidden: String?, scrolled: () -> Int,
    onFallen: () -> Unit, modifier: Modifier = Modifier, onOpen: (EncoreItem, CoverSpot) -> Unit) {
    val mayMove = rememberMayMove(); val density = LocalDensity.current.density
    BoxWithConstraints(modifier.fillMaxWidth().height(height).semantics { contentDescription = string(R.string.encore_heap); isTraversalGroup = true }.testTag("encore_heap")) {
        val wide = maxWidth.value; val high = height.value; val balls = kind == EncoreKind.ARTIST
        LaunchedEffect(id, wide, high) {
            val now = keeper.heap
            if (now != null && now.id == id && now.world.width == wide && now.world.height == high) return@LaunchedEffect
            val shown = items.take(heapCount(wide, high, balls)); val sizes = heapSizes(shown.map { it.listenedMs }, wide, high, balls); val world = heapFalling(sizes, wide, high, balls)
            if (atRest || !mayMove || now?.id == id) { withContext(Dispatchers.Default) { world.settle() }; keeper.leaving = null; keeper.heap = Heap(id, shown, world); keeper.picture++ }
            else { if (now != null) { open(now.world); keeper.leaving = now }; keeper.heap = Heap(id, shown, world); keeper.stir() }
            onFallen()
        }
        val heap = keeper.heap
        LaunchedEffect(heap, keeper.awake, mayMove) {
            if (heap == null || !keeper.awake) return@LaunchedEffect
            if (!mayMove) { withContext(Dispatchers.Default) { heap.world.settle() }; keeper.leaving = null; keeper.picture++; keeper.awake = false; return@LaunchedEffect }
            var before = withFrameNanos { it }; var owed = 0f
            while (!heap.world.resting || keeper.leaving != null) {
                val now = withFrameNanos { it }; owed = min(owed + (now - before) / 1e9f, MOST_STEPS * HeapWorld.DT); before = now; var steps = 0
                while (owed >= HeapWorld.DT) { owed -= HeapWorld.DT; heap.world.step(); steps++; keeper.leaving?.let { if (!leave(it.world)) keeper.leaving = null } }
                if (steps > 0) keeper.picture++
            }
            keeper.awake = false
        }
        if (mayMove && heap != null) { Tilt { heap.world.tilt(it); if (!heap.world.resting) keeper.stir() }
            LaunchedEffect(heap) { var at = scrolled(); snapshotFlow(scrolled).collect { to -> val by = (to - at) / density; at = to
                if (abs(by) > NUDGE_FROM && heap.world.resting) { heap.world.nudge(by.coerceIn(-40f, 40f)); keeper.stir() } } } }
        val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
        Box(Modifier.fillMaxSize().onGloballyPositioned { place[0] = it }
            // What falls in comes over the head of the page; what falls out goes behind the floor.
            .drawWithContent { openTop { this@drawWithContent.drawContent() } }
            .pointerInput(heap) {
                if (heap == null) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false); val from = down.position / density
                    val moved = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } ?: return@awaitEachGesture
                    val body = heap.world.at(from.x, from.y) ?: return@awaitEachGesture
                    uiHaptic(HapticCue.DragStart); heap.world.grab(body, from.x, from.y); heap.world.drag(moved.position.x / density, moved.position.y / density); keeper.stir()
                    drag(moved.id) { it.consume(); heap.world.drag(it.position.x / density, it.position.y / density); keeper.stir() }
                    heap.world.release(); keeper.stir(); uiHaptic(HapticCue.DragEnd)
                }
            }) {
            keeper.leaving?.let { old -> old.items.forEachIndexed { i, item -> key("old", item.key) { HeapCover(keeper, old.world.bodies[i], item, null, 0) } } }
            heap?.items?.forEachIndexed { i, item ->
                // A picture that came later, such as an artist's photo, is shown on the cover that lies here already.
                val latest = items.firstOrNull { it.key == item.key } ?: item; val body = heap.world.bodies[i]
                key(heap.id, item.key) { HeapCover(keeper, body, latest, hidden, i) {
                    val at = place[0]?.takeIf { it.isAttached }?.positionOnScreen() ?: Offset.Zero
                    uiHaptic(); onOpen(latest, CoverSpot(at + Offset(body.x * density, body.y * density), body.size * density, body.angle)) } }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(RiffEncorePage.floor).background(Brush.horizontalGradient(listOf(Color.Transparent, White.copy(alpha = .42f), Color.Transparent))))
    }
}
private const val MOST_STEPS = 3
private const val NUDGE_FROM = 3f

private fun ContentDrawScope.openTop(block: () -> Unit) = clipRect(left = 0f, top = -10_000f, right = size.width, bottom = size.height) { block() }

private fun open(world: HeapWorld) = world.bodies.forEachIndexed { i, b -> b.vx = ((i * 61) % 7 - 3) * 30f; b.vy = -120f - (i * 37) % 180; b.spin = ((i * 29) % 5 - 2) * .8f }
/** One step of a heap whose floor is open. False when the last of it is gone. */
private fun leave(world: HeapWorld): Boolean { for (b in world.bodies) { b.vy += 1150f * HeapWorld.DT; b.x += b.vx * HeapWorld.DT; b.y += b.vy * HeapWorld.DT; b.angle += b.spin * HeapWorld.DT }
    return world.bodies.any { it.y < world.height + it.size } }

@Composable private fun HeapCover(keeper: HeapKeeper, body: HeapBody, item: EncoreItem, hidden: String?, place: Int, onOpen: (() -> Unit)? = null) {
    val size = body.size.dp; val shape = if (body.ball) CircleShape else RoundedCornerShape(RiffEncorePage.cover); val tone = rememberArtworkTargetColorState(item.artwork); val name = string(R.string.encore_heap_cover, item.title, encoreDuration(item.listenedMs), place + 1)
    Box(Modifier.size(size).graphicsLayer {
        keeper.picture; translationX = body.x * density - this.size.width / 2; translationY = body.y * density - this.size.height / 2; rotationZ = body.angle * DEGREES; transformOrigin = TransformOrigin.Center
        alpha = if (hidden == item.key || body.y < -body.size) 0f else 1f }
        // Its thickness in its own colour and a shadow, always towards the ground however it lies.
        .drawBehind {
            keeper.picture; val a = body.angle; val thick = body.size * .035f + 2f; val down = Offset(sin(a), cos(a)) * (thick * density); val corner = if (body.ball) this.size.width / 2 else RiffEncorePage.cover.toPx()
            for (i in SHADOWS) { val out = i.first * body.size * density; drawRoundRect(Color.Black.copy(alpha = i.second), down * 2.4f - Offset(out, out), Size(this.size.width + out * 2, this.size.height + out * 2), CornerRadius(corner + out)) }
            val edge = if (item.artwork == null) RiffEncorePage.plain else tone.value; drawRoundRect(Color(edge.red * .62f, edge.green * .62f, edge.blue * .62f), down, this.size, CornerRadius(corner)) }
        .clip(shape).then(if (onOpen == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onOpen).semantics { contentDescription = name; traversalIndex = place.toFloat() }.testTag("encore_heap_$place"))
        .drawWithCache {
            val light = if (body.ball) null else Brush.verticalGradient(0f to White.copy(alpha = .2f), .4f to Color.Transparent, .58f to Color.Transparent, 1f to Color.Black.copy(alpha = .24f))
            val half = this.size.width / 2; val line = Stroke(density)
            onDrawWithContent { drawContent(); keeper.picture; val a = body.angle
                rotate(-a * DEGREES) {
                    if (light != null) drawRect(light, Offset(-half * .42f, -half * .42f), this.size * 1.42f)
                    else { drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .34f), Color.Transparent), Offset(half, half * .5f), half * .9f)); drawCircle(Brush.radialGradient(.55f to Color.Transparent, 1f to Color.Black.copy(alpha = .42f), center = Offset(half, half * .8f), radius = half * 1.25f)) } }
                if (body.ball) drawCircle(White.copy(alpha = .14f), half - density / 2, style = line) else drawRoundRect(White.copy(alpha = .14f), cornerRadius = CornerRadius(RiffEncorePage.cover.toPx()), style = line) } }, contentAlignment = Alignment.BottomStart) {
        CatalogArtwork(item.artwork, item.key, Modifier.fillMaxSize().background(RiffEncorePage.plain))
        if (item.kind == ENCORE_GENRE_KIND) Text(item.title, color = White, style = RiffEncorePage.mark, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .75f)))).padding(RiffSpace.chipGap))
    }
}
private const val DEGREES = 57.29578f
/** How far a faint shadow reaches beyond the cover, as a share of it, and how dark it is. */
private val SHADOWS = listOf(.07f to .10f, .035f to .14f, 0f to .2f)

/** How the phone is held, -1 to 1 from left to right, for as long as this is on the page. */
@Composable private fun Tilt(onLean: (Float) -> Unit) {
    val context = LocalContext.current; val tell by rememberUpdatedState(onLean)
    DisposableEffect(context) {
        val sensors = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager; val sensor = sensors?.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val listener = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            override fun onSensorChanged(event: SensorEvent) { val x = event.values[0]; val y = event.values[1]
                // The screen's own right, whichever way up it is.
                val right = when (context.display?.rotation) { Surface.ROTATION_90 -> y; Surface.ROTATION_180 -> -x; Surface.ROTATION_270 -> -y; else -> x }
                tell(-right / FULL_LEAN) } }
        if (sensor != null) sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sensors?.unregisterListener(listener) }
    }
}
/** The pull sideways, in m/s², at which gravity is all the heap feels of it. */
private const val FULL_LEAN = 5.6f
