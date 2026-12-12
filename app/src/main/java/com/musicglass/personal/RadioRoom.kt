package com.musicglass.personal

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalTime
import kotlin.math.sin

/** A window's rectangle growing to the whole screen. */
internal class OpeningShape(private val window: Rect, private val p: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(lerp(window, Rect(Offset.Zero, size), p), CornerRadius(with(density) { RiffRadio.corner.toPx() } * (1 - p))))
}

/**
 * A station's room, in the player's place: its live picture fills the screen and drifts. Up and down are the next rooms,
 * sideways looks around. It is dark until the station is heard.
 */
@Composable internal fun RadioRoomHost(progress: () -> Float, model: ShellModel, rooms: RadioRooms, playback: PlaybackGateway, provider: YouTubeMusicProvider, miniBounds: Rect?, onFailureAction: (FailureAction) -> Unit, onNotice: (String) -> Unit) {
    val context = LocalContext.current; val motion = LocalMotionPolicy.current
    val kept = remember(context) { KeptRooms.get(context, provider) }
    val state = playback.state
    val playingStation = remember(state.mediaId, state.title, rooms.order) { state.mediaId.removePrefix("yt:").let { id -> rooms.order.firstOrNull { it.id == id } ?: RadioStation(id, radioTitle(state.title), state.artist, "", "") } }
    val first = remember { rooms.tuning ?: playingStation }
    val order = remember(rooms.order, first) { roomOrder(rooms.order, first) }
    val loop = if (order.size > 1) order.size * LAPS else 1
    val pager = rememberPagerState(initialPage = (loop / 2).let { it - it % order.size } + order.indexOfFirst { it.id == first.id }.coerceAtLeast(0)) { loop }
    val scope = rememberCoroutineScope()
    val shown = order[pager.currentPage % order.size]
    LaunchedEffect(state.mediaId, rooms.sent) { rooms.playing(state.mediaId) }
    LaunchedEffect(shown.id) { rooms.here = shown.id }
    // Another station from outside (the notification, a tap on another window): its room.
    LaunchedEffect(rooms.tuning?.id ?: state.mediaId.removePrefix("yt:")) { val wanted = rooms.tuning?.id ?: state.mediaId.removePrefix("yt:"); val at = order.indexOfFirst { it.id == wanted }
        if (at >= 0 && order[pager.settledPage % order.size].id != wanted) pager.scrollToPage(pager.settledPage - pager.settledPage % order.size + at) }
    // A quick swipe past five rooms starts one station: the one it comes to rest at.
    LaunchedEffect(pager, order) { snapshotFlow { pager.settledPage to pager.isScrollInProgress }.collectLatest { (page, moving) -> if (moving) return@collectLatest
        delay(REST_MS); val station = order[page % order.size]
        // Where something else has just been started, the room is on its way out and starts nothing.
        if ((rooms.tuning != null || playback.state.live) && station.id != (rooms.tuning?.id ?: playback.state.mediaId.removePrefix("yt:"))) rooms.tune(station) { playStation(provider, playback, it) } } }
    val heard = rooms.tuning == null && state.mediaId == "yt:" + shown.id && state.playing
    val waiting = !rooms.trouble && (rooms.tuning != null || (state.mediaId == "yt:" + shown.id && state.wantsPlayback && !state.playing))
    val full = rooms.full
    DisposableEffect(rooms) { onDispose { rooms.full = false } }
    val watch = PlaybackModes.watch
    LaunchedEffect(PlaybackModes.failures) { if (PlaybackModes.failures > 0) { onNotice(string(R.string.picture_not_available)); PlaybackModes.failures = 0 } }
    KeepScreenOn(watch && heard)

    var area by remember { mutableStateOf(Rect.Zero) }
    val sky = radioSky(LocalTime.now().hour).colours
    fun window() = (rooms.origin ?: miniBounds ?: Rect(area.left, area.bottom - 1, area.right, area.bottom)).translate(-area.left, -area.top)
    Box(Modifier.fillMaxSize().onGloballyPositioned { area = it.boundsInRoot() }.testTag("radio_room").semantics { paneTitle = shown.title }
        .graphicsLayer { val p = progress().coerceIn(0f, 1f); if (motion.reduced) alpha = p else if (p < 1f) { shape = OpeningShape(window(), p); clip = true } }.background(RiffRadio.frameInk)) {
        if (!full) Box(Modifier.fillMaxSize().graphicsLayer { val p = progress().coerceIn(0f, 1f); if (motion.reduced || p >= 1f) return@graphicsLayer
            val from = window(); val small = maxOf(from.height / size.height, from.width / (size.height * WIDE)); val s = small + (1 - small) * p
            scaleX = s; scaleY = s; translationX = (from.center.x - size.width / 2) * (1 - p); translationY = (from.center.y - size.height / 2) * (1 - p) }) {
            Rooms(order, pager, playback, false, watch, heard, waiting, sky, settled = { progress() >= .999f })
        }
        if (!full) Box(Modifier.fillMaxSize().graphicsLayer { alpha = motionRamp(progress(), .6f, 1f) }.drawBehind {
            drawRect(Brush.verticalGradient(listOf(RiffRadio.night.copy(alpha = .62f), Color.Transparent), endY = RiffRadio.shadeTop.toPx()))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, RiffRadio.night.copy(alpha = .86f)), size.height - RiffRadio.shadeBottom.toPx(), size.height)) }) {
            RoomControls(shown, order.size > 1, kept, playback, heard || waiting, rooms.trouble, watch, onFailureAction, onNotice,
                onBack = { rooms.closing(); model.sheet = "" },
                onStep = { d -> scope.launch { if (motion.reduced) pager.scrollToPage(pager.currentPage + d) else pager.animateScrollToPage(pager.currentPage + d) } },
                onPlay = { if (waiting && rooms.tuning != null) rooms.stop() else if (rooms.trouble || (rooms.tuning == null && state.mediaId != "yt:" + shown.id)) rooms.tune(shown) { playStation(provider, playback, it) } else playback.toggle() },
                onFull = { if (!watch) PlaybackModes.choose(context, station = true, watching = true); rooms.full = true },
                onEqualizer = { model.sheet = ""; model.push(Route.Settings(SettingsSection.Equalizer)) })
        }
        if (full) {
            FullScreenPlayer(
                title = shown.title, subtitle = shown.channel, isLive = true,
                playback = playback, film = null, chapters = emptyList(),
                onSoundOnly = { PlaybackModes.choose(context, station = true, watching = false); rooms.full = false },
                onNotice = onNotice, onClose = { rooms.full = false },
            ) { zoom -> RoomPicture(shown, here = true, playback = playback, full = true, watch = true, dim = 0f, moving = false, settled = { true }, zoom = zoom) }
        }
    }
}
private const val LAPS = 400
private const val REST_MS = 180L
private const val WIDE = 16f / 9f

/** The rooms one above the other with the floors between them. */
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun Rooms(order: List<RadioStation>, pager: PagerState, playback: PlaybackGateway, full: Boolean, watch: Boolean, heard: Boolean, waiting: Boolean, sky: SkyColours, settled: () -> Boolean) {
    VerticalPager(pager, Modifier.fillMaxSize(), pageSpacing = RiffRadio.slab, beyondViewportPageCount = 1, userScrollEnabled = !full && order.size > 1, key = { it }) { page ->
        val station = order[page % order.size]; val here = page == pager.currentPage
        Box(Modifier.fillMaxSize()) {
            RoomPicture(station, here, playback, full, watch, dim = when { !here -> LEAVING; waiting -> WAITING; heard -> 0f; else -> STOPPED }, moving = heard, settled = settled)
            if (order.size > 1) Slab(station, order[(page + order.size - 1) % order.size], sky)
        }
    }
}
private const val LEAVING = .35f; private const val WAITING = .62f; private const val STOPPED = .5f

/** The floor over a room, seen while one goes past it; it has a name where the kind of station changes. */
@Composable private fun BoxScope.Slab(below: RadioStation, above: RadioStation, sky: SkyColours) {
    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(RiffRadio.slab).graphicsLayer { translationY = -size.height }.drawBehind { val edge = RiffRadio.floorEdge.toPx()
        drawRect(sky.wall); drawRect(lerp(sky.wall, Color.White, .3f), size = Size(size.width, edge)); drawRect(lerp(sky.wall, Color.Black, .5f), Offset(0f, size.height - edge), Size(size.width, edge)) }
        .clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        if (below.category != above.category && below.category.isNotEmpty()) Text(below.category, color = White, style = RiffArtist.title) }
}

/**
 * The station's picture. Listening, it is as high as the screen and drifts from side to side until a finger takes over;
 * watching, all of it shows, and the moving picture lies over it once there is one.
 */
@Composable private fun RoomPicture(station: RadioStation, here: Boolean, playback: PlaybackGateway, full: Boolean, watch: Boolean, dim: Float, moving: Boolean, settled: () -> Boolean, zoom: VideoZoom? = null) {
    val motion = LocalMotionPolicy.current
    val whole by animateFloatAsState(if (watch) 1f else 0f, GlassMotion.timed(GlassMotion.screenMs, motion), label = "whole picture")
    val shade by animateFloatAsState(dim, GlassMotion.timed(if (dim == WAITING) GlassMotion.pressMs else GlassMotion.artworkMs, motion), label = "room light")
    var look by remember { mutableFloatStateOf(0f) }; var held by remember { mutableStateOf(false) }; var most by remember { mutableFloatStateOf(0f) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(here) { if (!here) { look = 0f; held = false } }
    if (here && moving && !motion.reduced && !held && !watch) LaunchedEffect(owner) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
        var last = withFrameNanos { it }; var t = kotlin.math.asin((look / (most * DRIFT).coerceAtLeast(1f)).coerceIn(-1f, 1f))
        while (isActive) withFrameNanos { now -> t = advanceDriftPhase(t, now - last); last = now; look = sin(t) * most * DRIFT } } }
    var large by remember(station.id) { mutableStateOf(station.large) }
    val ready by remember(settled) { derivedStateOf(settled) }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().draggable(rememberDraggableState { held = true; look = (look + it).coerceIn(-most, most) }, Orientation.Horizontal, enabled = here && !full && !watch)) {
        val density = LocalDensity.current
        // Only seen over and under a picture that is watched.
        val around by remember { derivedStateOf { whole > 0f } }
        if (around && !full) AsyncImage(station.small, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.12f; scaleY = 1.12f }.blur(RiffRadio.blur).drawWithContent { drawContent(); drawRect(Color.Black.copy(alpha = .45f)) })
        val wideHigh = minOf(maxWidth / WIDE, maxHeight)
        val high: Dp = if (full) wideHigh else maxHeight + (wideHigh - maxHeight) * whole; val wide = high * WIDE
        val top = if (full) (maxHeight - high) / 2 else ((maxHeight - high) * ABOVE)
        SideEffect { most = with(density) { ((wide - maxWidth) / 2).toPx() }.coerceAtLeast(0f) }
        Box(Modifier.align(Alignment.TopCenter).offset(y = top).wrapContentWidth(unbounded = true).requiredSize(wide, high).graphicsLayer { translationX = look.coerceIn(-most, most) }) {
            val moves = here && ready && watch && playback.state.video && playback.state.mediaId == "yt:" + station.id
            if (moves) NativeSongVideo(playback, Modifier.fillMaxSize(), zoom = zoom)
            if (!pictureCame(playback, station.id, moves)) AsyncImage(large, station.title, contentScale = ContentScale.Crop, onError = { if (large != station.middle) large = station.middle }, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.fillMaxSize().drawBehind { if (!full && shade > 0f) drawRect(RiffRadio.night.copy(alpha = shade)) })
    }
}
/** How far from side to side the picture drifts, of what there is, and how fast (75% slower than 0.17). */
private const val DRIFT = .8f; internal const val RADIO_DRIFT_SPEED = .0425f
/** Advances the Listen-mode drift phase by [elapsedNs] nanoseconds. */
internal fun advanceDriftPhase(phase: Float, elapsedNs: Long): Float = phase + (elapsedNs / 1e9f) * RADIO_DRIFT_SPEED
/** Where the whole picture stands when watching: a little over the middle. */
private const val ABOVE = .36f
