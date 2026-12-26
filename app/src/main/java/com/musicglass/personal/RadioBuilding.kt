package com.musicglass.personal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import coil3.compose.AsyncImage
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** The colours of one time of day: the wall, and the sky from the top down. */
@Immutable internal data class SkyColours(val wall: Color, val top: Color, val middle: Color, val low: Color)
/** On black pages the building is black against its sky; otherwise its wall has the colour of the hour. */
internal val RadioSky.colours get() = if (BlackPages.on) hues.copy(wall = Color.Black) else hues
private val RadioSky.hues get() = when (this) {
    RadioSky.Night -> SkyColours(Color(0xFF171B2D), Color(0xFF060A1C), Color(0xFF1C2551), Color(0xFF4B4A82))
    RadioSky.Dusk -> SkyColours(Color(0xFF2A2136), Color(0xFF241F52), Color(0xFF8D3F68), Color(0xFFE88A5C))
    RadioSky.Day -> SkyColours(Color(0xFF38435C), Color(0xFF23507F), Color(0xFF4D82B3), Color(0xFFA9C8DC))
}

/** The sky with the page's name in it, and the roofs against it. It is drawn further down than it is long: the chips stand before the roofs. */
@Composable internal fun RadioSkyTop(sky: RadioSky, line: String, inset: Dp) {
    val colours = sky.colours; val reduced = LocalMotionPolicy.current.reduced
    val roofs = remember { PathParser().parsePathString("M0 70h22V52h30v18h46l5-14h-9V28l25-15 25 15v28h-9l5 14h99V4h2.5v66h40V46h46v24h20V58h14v12h31v62H0z").toPath() }
    val lamp = if (reduced) null else rememberCalmClock()
    Box(Modifier.fillMaxWidth().height(inset + RiffRadio.sky).drawWithCache {
        val high = (inset + RiffRadio.skyAll).toPx(); val ground = Brush.verticalGradient(0f to colours.top, .58f to colours.middle, 1f to colours.low, startY = 0f, endY = high)
        val roofHigh = RiffRadio.roof.toPx(); val moon = RiffRadio.moon.toPx() / 2; val wide = size.width / ROOF_WIDE
        val at = Offset(size.width - MOON_RIGHT * density, inset.toPx() + (if (sky == RadioSky.Night) MOON_HIGH else MOON_LOW) * density)
        val halo = Brush.radialGradient(listOf(RiffRadio.moonLight.copy(alpha = .4f), Color.Transparent), at, moon * 2.6f)
        onDrawBehind {
            drawRect(ground, size = Size(size.width, high))
            if (sky != RadioSky.Day) stars(high, if (sky == RadioSky.Night) .75f else .3f)
            drawCircle(halo, moon * 2.6f, at); drawCircle(if (sky == RadioSky.Dusk) RiffRadio.sun else RiffRadio.moonLight, moon, at)
            withTransform({ translate(0f, high - roofHigh + 1); scale(wide * 1.01f, roofHigh / ROOF_HIGH, Offset.Zero) }) { drawPath(roofs, colours.wall) }
        }
    }) {
        // The lamp blinks in a layer of its own, so the sky behind it is drawn once.
        Spacer(Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.ModulateAlpha; alpha = lamp?.let { toAndFro(it.value, LAMP_MS, 1f, .25f) } ?: 1f }.drawBehind {
            drawCircle(RiffRadio.lamp, LAMP_SIZE * density, Offset(LAMP_AT * size.width / ROOF_WIDE, (inset + RiffRadio.skyAll).toPx() - RiffRadio.roof.toPx() * .96f)) })
        Column(Modifier.padding(top = inset + RiffSpace.tight, start = RiffRadio.edge)) { Text(string(R.string.radio), color = White, style = RiffRadio.title, modifier = Modifier.semantics { heading() }); Text(line, color = White.copy(alpha = .92f), style = RiffRadio.line) }
    }
}
private const val LAMP_MS = 1400; private const val LAMP_SIZE = 3.6f; private const val LAMP_AT = 240f; private const val ROOF_WIDE = 393f; private const val ROOF_HIGH = 132f
private const val MOON_RIGHT = 57f; private const val MOON_HIGH = 35f; private const val MOON_LOW = 74f
private fun DrawScope.stars(high: Float, light: Float) {
    fun field(x0: Float, y0: Float, dx: Float, dy: Float, r: Float, a: Float) { var y = y0; while (y * density < high) { var x = x0; while (x * density < size.width) { drawCircle(Color.White.copy(alpha = a * light), r * density, Offset(x * density, y * density)); x += dx }; y += dy } }
    field(12f, 18f, 97f, 71f, 1.1f, 1f); field(60f, 44f, 131f, 93f, .9f, .7f); field(31f, 61f, 173f, 119f, .7f, .8f)
}

/** The wall of the building: fine rows of brick, darker at both sides. [first]: the top floor has no ledge over it. */
internal fun Modifier.radioWall(wall: Color, first: Boolean): Modifier = drawWithCache {
    val sides = Brush.horizontalGradient(0f to Color.Black.copy(alpha = .3f), .09f to Color.Transparent, .91f to Color.Transparent, 1f to Color.Black.copy(alpha = .3f))
    // The rows of brick are one small picture, repeated: drawn one by one they were most of what this page draws.
    val step = RiffRadio.dust.roundToPx().coerceAtLeast(2); val row = ImageBitmap(1, step)
    androidx.compose.ui.graphics.Canvas(row).drawRect(0f, 0f, 1f, density, Paint().apply { color = Color.White.copy(alpha = .022f) })
    val bricks = ShaderBrush(ImageShader(row, TileMode.Repeated, TileMode.Repeated)); val ledge = RiffRadio.floorEdge.toPx(); val ledgeInk = lerp(wall, Color.White, .22f)
    val under = Brush.verticalGradient(listOf(Color.Black.copy(alpha = .35f), Color.Transparent), ledge, ledge * 2.4f)
    onDrawBehind {
        drawRect(wall); drawRect(sides)
        drawRect(bricks, Offset(0f, step.toFloat()), Size(size.width, (size.height - step).coerceAtLeast(0f)))
        if (!first) { drawRect(under, Offset(0f, ledge), Size(size.width, ledge * 1.4f)); drawRect(ledgeInk, size = Size(size.width, ledge)) }
    }
}

/**
 * One floor: its name, how many are on air, and the windows. The loudest station has a window of four, left on one floor and
 * right on the next; on the top floor, the person's own rooms, all windows are the same.
 */
@Composable internal fun RadioFloorView(floor: RadioFloor, index: Int, yours: Boolean, wall: Color, playingId: String?, light: WindowLights, rooms: RadioRooms, onOpen: (RadioStation) -> Unit, onDark: (DarkWindow) -> Unit) {
    Column(Modifier.fillMaxWidth().radioWall(wall, index == 0).padding(horizontal = RiffRadio.edge).padding(top = RiffRadio.floorTop, bottom = RiffSpace.section)) {
        Row(Modifier.fillMaxWidth().padding(top = RiffSpace.tight, bottom = RiffSpace.rowPad), verticalAlignment = Alignment.Bottom) {
            Text(floor.name, color = White, style = RiffRadio.floor, modifier = Modifier.weight(1f).semantics { heading() })
            Text(if (floor.stations.isEmpty()) string(R.string.off_air) else string(R.string.x_on_air, floor.stations.size), color = PageColour.dim, style = RiffRadio.count)
        }
        val large = !yours && floor.stations.size > 2
        WindowGrid(large, index % 2 == 1) {
            floor.stations.forEachIndexed { i, station -> key(station.id) { RadioWindow(station, large && i == 0, wall, station.id == playingId, light, rooms, yours, onOpen) } }
            floor.dark.forEach { key(it.kept?.id ?: it.name) { DarkWindowView(it, wall) { onDark(it) } } }
        }
    }
}

/** Windows of one size, the first of four when [large]; three across on a phone, more where there is room. */
@Composable private fun WindowGrid(large: Boolean, right: Boolean, content: @Composable () -> Unit) {
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    Layout(content, Modifier.fillMaxWidth()) { tiles, constraints ->
        val gap = RiffRadio.between.roundToPx(); val rows = RiffRadio.rows.roundToPx()
        val columns = (constraints.maxWidth / RiffRadio.window.roundToPx()).coerceAtLeast(3)
        val wide = (constraints.maxWidth - gap * (columns - 1)) / columns
        // The glass keeps its size; the two lines of words under it grow with the text.
        val high = RiffRadio.glass.roundToPx() + (RiffRadio.sill + RiffRadio.frame).roundToPx() + RiffSpace.chipGap.roundToPx() + (RiffRadio.name.lineHeight * 2).roundToPx()
        val places = windowPlaces(tiles.size, columns, large, right)
        val placed = tiles.mapIndexed { i, tile -> places[i].let { tile.measure(Constraints.fixed(wide * it.across + gap * (it.across - 1), high * it.down + rows * (it.down - 1))) } }
        layout(constraints.maxWidth, places.maxOfOrNull { it.row + it.down }?.let { it * high + (it - 1) * rows } ?: 0) {
            placed.forEachIndexed { i, p -> p.placeRelative(places[i].column * (wide + gap), places[i].row * (high + rows)) } }
    }
}

/** Which windows have had their light come on, so that it happens once and not again at every scroll. */
@Stable internal class WindowLights { val lit = HashSet<String>() }

@Composable private fun RadioWindow(station: RadioStation, large: Boolean, wall: Color, playing: Boolean, light: WindowLights, rooms: RadioRooms, yours: Boolean, onOpen: (RadioStation) -> Unit) {
    val glow = rememberArtworkTargetColorState(station.small); val motion = LocalMotionPolicy.current
    val on = remember { Animatable(if (motion.reduced || station.id in light.lit) 1f else 0f) }
    LaunchedEffect(Unit) { light.lit += station.id; if (on.value < 1f) { delay(FIRST_LIGHT_MS + (station.id.hashCode() and 0x7fffffff) % ALL_LIT_MS); on.animateTo(1f, GlassMotion.timed(GlassMotion.screenMs, motion)) } }
    val heard = string(R.string.x_tuned_in, listenersShort(station.listeners)); val spoken = listOf(station.title, station.channel, if (station.listeners > 0) heard else null, if (playing) string(R.string.playing_now) else null).filterNotNull().joinToString()
    val key = if (yours) TOP + station.id else station.id
    DisposableEffect(key) { onDispose { rooms.windowGone(key) } }
    Column(Modifier.clickable(role = Role.Button) { uiHaptic(); rooms.from(key); onOpen(station) }.semantics { contentDescription = spoken }.testTag("radio_window")) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(RiffRadio.frame).onGloballyPositioned { rooms.windowAt(key, it) }
            .windowFrame({ if (playing) Pink else glow.value }, playing, on::value)) {
            AsyncImage(if (large) station.middle else station.small, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(GlassTop)
                .graphicsLayer { alpha = on.value }, colorFilter = remember(station.listeners) { ColorFilter.tint(RiffRadio.night.copy(alpha = windowDim(station.listeners)), BlendMode.SrcOver) })
            Spacer(Modifier.matchParentSize().windowBars(if (large) 3 else 2))
        }
        Sill(wall)
        Column(Modifier.padding(top = RiffSpace.chipGap).clearAndSetSemantics { }) {
            if (large) { Text(station.title, color = if (playing) RiffRadio.playing else White, style = RiffRadio.largeName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (station.listeners > 0) station.channel + " · " + heard else station.channel, color = PageColour.dim, style = RiffRadio.count, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else Text(station.title, color = if (playing) RiffRadio.playing else White, style = RiffRadio.name, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
private const val FIRST_LIGHT_MS = 80L; private const val ALL_LIT_MS = 1100

/** A channel of the list, or a kept station, that is not on air: curtains drawn. */
@Composable private fun DarkWindowView(window: DarkWindow, wall: Color, onClick: () -> Unit) {
    val spoken = string(R.string.x_is_off_air, window.name)
    Column(Modifier.clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = spoken }.testTag("radio_dark")) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(RiffRadio.frame).drawBehind { val f = RiffRadio.frame.toPx()
            drawRoundRect(RiffRadio.frameInk, Offset(-f, -f), Size(size.width + 2 * f, size.height + 2 * f), CornerRadius(RiffRadio.corner.toPx() + f))
            drawRect(RiffRadio.unlit); drawRect(RiffRadio.curtain, size = Size(size.width * .2f, size.height)); drawRect(RiffRadio.curtain, Offset(size.width * .8f, 0f), Size(size.width * .2f, size.height)) }.windowBars())
        Sill(wall)
        Text(window.name, color = White.copy(alpha = .7f), style = RiffRadio.name, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = RiffSpace.chipGap).clearAndSetSemantics { })
    }
}
@Composable private fun Sill(wall: Color) = Spacer(Modifier.fillMaxWidth().height(RiffRadio.sill).drawBehind { val out = RiffRadio.sill.toPx()
    drawRect(Color.Black.copy(alpha = .28f), Offset(-out, out * .7f), Size(size.width + 2 * out, out)); drawRect(lerp(wall, Color.White, .32f), Offset(-out, 0f), Size(size.width + 2 * out, out)) })

/** Round at the top only. The outline is round all over and goes on below the picture: one that is round in places is cut with a mask, which is slow. */
private val GlassTop = object : Shape { override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
    val r = with(density) { RiffRadio.corner.toPx() }; return Outline.Rounded(RoundRect(0f, 0f, size.width, size.height + r, CornerRadius(r))) } }

/** The frame, and the light that falls on the wall around it. */
private fun Modifier.windowFrame(light: () -> Color, playing: Boolean, on: () -> Float): Modifier = drawWithCache {
    val f = RiffRadio.frame.toPx(); val corner = CornerRadius(RiffRadio.corner.toPx() + f); val glow = WindowGlow.of(RiffRadio.glow.toPx() * (if (playing) 1.2f else 1f), corner.x)
    val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG); val frame = Size(size.width + 2 * f, size.height + 2 * f)
    onDrawBehind {
        paint.color = light().copy(alpha = (if (playing) .6f else .52f) * on()).toArgb()
        drawIntoCanvas { glow.draw(it.nativeCanvas, -f, -f, frame.width, frame.height, paint) }
        drawRoundRect(if (playing) Pink else RiffRadio.frameInk, Offset(-f, -f), frame, corner)
    }
}
/**
 * The blurred edge of a round rectangle, made once for every window and coloured when it is drawn. As a shadow of each window it was blurred
 * again in every frame, which took half of what this page draws. Kept small, since it is soft: its corners are drawn as they are, its sides pulled long.
 */
internal class WindowGlow(radius: Float, corner: Float) {
    private val sigma = radius * .57735f + .5f
    /** How far it reaches out of the rectangle and into it, in pixels of the screen. */
    val out = ceil(sigma * 3 / SHRINK).toInt() * SHRINK; private val into = ceil(sigma * 2.4f / SHRINK).toInt() * SHRINK
    private val o = out / SHRINK; private val part = (out + into) / SHRINK; private val side = part * 2 + 1
    val picture: android.graphics.Bitmap = android.graphics.Bitmap.createBitmap(side, side, android.graphics.Bitmap.Config.ALPHA_8).also {
        android.graphics.Canvas(it).drawRoundRect(o.toFloat(), o.toFloat(), (side - o).toFloat(), (side - o).toFloat(), corner / SHRINK, corner / SHRINK,
            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { maskFilter = android.graphics.BlurMaskFilter(radius / SHRINK, android.graphics.BlurMaskFilter.Blur.NORMAL) }) }
    private val from = android.graphics.Rect(); private val to = android.graphics.Rect()
    fun draw(canvas: android.graphics.Canvas, x: Float, y: Float, width: Float, height: Float, paint: android.graphics.Paint) {
        val w = minOf(into, (width / 2).toInt()); val h = minOf(into, (height / 2).toInt())
        val xs = intArrayOf(x.roundToInt() - out, x.roundToInt() + w, (x + width).roundToInt() - w, (x + width).roundToInt() + out); val ys = intArrayOf(y.roundToInt() - out, y.roundToInt() + h, (y + height).roundToInt() - h, (y + height).roundToInt() + out)
        val u = intArrayOf(0, o + w / SHRINK, side - o - w / SHRINK, side); val v = intArrayOf(0, o + h / SHRINK, side - o - h / SHRINK, side)
        for (row in 0..2) for (column in 0..2) if (row != 1 || column != 1) { // The middle lies under the frame.
            from.set(u[column], v[row], u[column + 1], v[row + 1]); to.set(xs[column], ys[row], xs[column + 1], ys[row + 1]); if (!to.isEmpty) canvas.drawBitmap(picture, from, to, paint) }
    }
    companion object {
        private const val SHRINK = 4; private val made = HashMap<Pair<Float, Float>, WindowGlow>()
        fun of(radius: Float, corner: Float): WindowGlow { if (made.size > 4) made.clear(); return made.getOrPut(radius to corner) { WindowGlow(radius, corner) } }
    }
}
private fun Modifier.windowBars(panes: Int = 2): Modifier = drawWithContent { drawContent(); val w = RiffRadio.bars.toPx()
    for (i in 1 until panes) drawRect(RiffRadio.frameInk, Offset(size.width * i / panes - w / 2, 0f), Size(w, size.height))
    drawRect(RiffRadio.frameInk, Offset(0f, size.height * .34f), Size(size.width, w)) }

/** At street level: a lit shop that finds more. */
@Composable internal fun RadioShop(wall: Color, bottom: Dp, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(RiffRadio.street)) {
        Column(Modifier.fillMaxWidth().background(lerp(wall, Color.Black, .4f)).padding(horizontal = RiffRadio.edge)) {
            Spacer(Modifier.fillMaxWidth().height(RiffRadio.awning).drawBehind { val w = RiffRadio.awning.toPx(); var x = 0f; var i = 0
                while (x < size.width) { drawRect(if (i % 2 == 0) RiffRadio.awningRed else RiffRadio.awningWhite, Offset(x, 0f), Size(minOf(w, size.width - x), size.height)); x += w; i++ } })
            Row(Modifier.fillMaxWidth().heightIn(min = RiffRadio.shop - RiffRadio.awning).background(Brush.verticalGradient(listOf(RiffRadio.shopLight, RiffRadio.shopGold))).clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = RiffSpace.screenEdge).testTag("radio_search"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowPad)) {
                Icon(Icons.Rounded.Search, null, tint = RiffRadio.shopInk); Text(string(R.string.find_more_live_stations), color = RiffRadio.shopInk, style = RiffRadio.floor, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = RiffRadio.shopInk)
            }
        }
        Spacer(Modifier.height(bottom + RiffSpace.section))
    }
}

/** Before the first channel has answered: the building with its lights out. */
@Composable internal fun DarkFloors(wall: Color) {
    val none = remember { List(DARK_AT_FIRST) { DarkWindow("", "") } }; val label = string(R.string.looking_for_stations)
    Box(Modifier.fillMaxWidth().testTag("radio_loading").clearAndSetSemantics { contentDescription = label }) { WindowGrid(true, false) { none.forEach { DarkWindowView(it, wall) { } } } }
}
private const val DARK_AT_FIRST = 9
