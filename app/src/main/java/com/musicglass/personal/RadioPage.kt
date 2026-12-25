package com.musicglass.personal

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime

/**
 * Radio as a building: every station on air is a lit window with its live picture, every kind a floor. A tap steps in.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun RadioPage(model: ShellModel, bottom: Dp, provider: YouTubeMusicProvider, playback: PlaybackGateway, onNotice: (String) -> Unit, hour: Int = LocalTime.now().hour) {
    val context = LocalContext.current; val scope = rememberCoroutineScope(); val motion = LocalMotionPolicy.current
    val directory = remember(context) { RadioDirectory.get(context, provider) }; val kept = remember(context) { KeptRooms.get(context, provider) }
    val shared = LocalRadioRooms.current; val rooms = shared ?: remember { RadioRooms(scope) }
    val yours = string(R.string.your_rooms)
    val floors by remember(directory, yours) { derivedStateOf { radioFloors(directory.answers, kept.rooms, yours) } }
    val stations by remember { derivedStateOf { floors.filter { it.name != yours }.flatMap { it.stations } } }
    LaunchedEffect(stations) { rooms.order = stations }
    LaunchedEffect(Unit) { directory.load() }
    LaunchedEffect(rooms.tuning, rooms.trouble) { directory.hold = rooms.tuning != null && !rooms.trouble }
    DisposableEffect(directory) { onDispose { directory.hold = false } }
    var pulled by remember { mutableStateOf(false) }
    val sky = radioSky(hour); val wall = sky.colours.wall
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val list = rememberLazyListState(); val lights = remember { WindowLights() }
    val playingId by remember(playback) { derivedStateOf { playback.state.mediaId.removePrefix("yt:").takeIf { playback.state.live } } }
    fun open(station: RadioStation) { if (playingId != station.id || !playback.state.wantsPlayback) rooms.tune(station) { playStation(provider, playback, it) }; model.sheet = "mini" }
    val header = with(LocalDensity.current) { (status + RiffRadio.bar).roundToPx() }
    // The building behind an open room goes to the window of the station one is at, so that the way out leads there.
    val inside = model.sheet.isNotEmpty(); val here = rooms.here
    LaunchedEffect(inside, here) { if (!inside || here == null) return@LaunchedEffect
        // Not while the room is still opening out of its window.
        delay(GlassMotion.playerOpenMs.toLong()); val floor = floors.indexOfFirst { it.name != yours && it.stations.any { s -> s.id == here } }
        if (floor >= 0) list.scrollToItem(FIRST_FLOOR + floor, floorScroll(floors[floor], floors[floor].stations.indexOfFirst { it.id == here }, list, header)) }

    val pull = rememberPullToRefreshState()
    PullToRefreshBox(isRefreshing = pulled, state = pull, onRefresh = { uiHaptic(); pulled = true; scope.launch { directory.load(force = true); pulled = false } },
        modifier = Modifier.fillMaxSize().background(wall).testTag("radio_pull_refresh"),
        indicator = { PullToRefreshDefaults.Indicator(state = pull, isRefreshing = pulled, color = Pink, modifier = Modifier.align(Alignment.TopCenter).padding(top = status)) }) {
        // Stepping in: the building rushes past on both sides of the window.
        Box(Modifier.fillMaxSize().onGloballyPositioned { rooms.place = it.boundsInRoot() }.graphicsLayer {
            val p = rooms.progress(); val window = rooms.origin
            // Behind an open room there is nothing to draw.
            if (p >= 1f) alpha = 0f
            if (p > 0f && window != null && !motion.reduced && window.width > 0f) {
                val bounds = rooms.place; val grown = 1f + (minOf(NEAREST, size.width / window.width * 1.6f) - 1f) * p
                transformOrigin = TransformOrigin((window.center.x - bounds.left) / size.width, (window.center.y - bounds.top) / size.height)
                scaleX = grown; scaleY = grown; translationX = (bounds.center.x - window.center.x) * p; translationY = (bounds.center.y - window.center.y) * p
            }
        }) {
            // Snapshot floors and failed during composition so LazyColumn's interval list cannot shift mid-measure.
            val shownFloors = floors; val shownFailed = directory.failed
            LazyColumn(Modifier.fillMaxSize().onGloballyPositioned { rooms.building = it }.testTag("radio_list"), state = list) {
                item(key = "sky", contentType = "sky") { RadioSkyTop(sky, when { stations.isNotEmpty() -> quantity(R.plurals.stations_on_air, stations.size); directory.busy -> string(R.string.looking_for_stations); else -> string(R.string.nothing_on_air) }, status) }
                stickyHeader(key = "chips", contentType = "chips") { FloorChips(shownFloors.map { it.name }, list, header, wall, status) { index -> scope.launch { if (motion.reduced) list.scrollToItem(FIRST_FLOOR + index, -header + 1) else list.animateScrollToItem(FIRST_FLOOR + index, -header + 1) } } }
                if (shownFloors.isEmpty()) item(key = "state", contentType = "state") { Box(Modifier.fillMaxWidth().radioWall(wall, true).padding(horizontal = RiffRadio.edge, vertical = RiffSpace.section)) {
                    if (shownFailed) ContentProblem(string(R.string.no_live_stations_could_be_reached_try), onRetry = { scope.launch { directory.load(force = true) } })
                    else DarkFloors(wall)
                } }
                shownFloors.forEachIndexed { index, floor -> item(key = "floor:" + floor.name, contentType = "floor") { Lively {
                    RadioFloorView(floor, index, floor.name == yours, wall, playingId, lights, rooms, ::open) { dark ->
                        onNotice(string(R.string.x_is_off_air, dark.name)); uiHaptic() } } } }
                if (shownFloors.isNotEmpty() || shownFailed) item(key = "shop", contentType = "shop") { RadioShop(wall, bottom) { uiHaptic(); model.searchQuery = LIVE_SEARCH; model.searchFilter = "All"; model.select("Search") } }
            }
        }
    }
}
private const val FIRST_FLOOR = 2
private const val NEAREST = 4.5f
/** What the shop searches for: words for YouTube, not for the person. */
private const val LIVE_SEARCH = "live radio"

/** Plays a station without opening anything: the room is there already. False when its stream cannot be had. */
internal suspend fun playStation(provider: YouTubeMusicProvider, playback: PlaybackGateway, station: RadioStation): Boolean {
    var failed = false
    playRealTrack(provider, playback, station.track, { failed = true }, openLive = false)
    return !failed
}

/** How far into its floor the list must be for the window of station [at] to stand a little above the middle. */
private fun floorScroll(floor: RadioFloor, at: Int, list: LazyListState, header: Int): Int {
    val whole = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "floor:" + floor.name }?.size ?: return -header
    val rows = (floor.stations.size + floor.dark.size + (if (floor.stations.size > 2) 3 else 0) + 2) / 3
    val row = if (at == 0) 0 else (at + (if (floor.stations.size > 2) 3 else 0)) / 3
    return (whole * row / rows.coerceAtLeast(1) - list.layoutInfo.viewportEndOffset * 2 / 5).coerceAtLeast(-header)
}

/** One chip for each floor: a tap goes there, and the floor at the top of the page is the one that is on. */
@Composable private fun FloorChips(names: List<String>, list: LazyListState, header: Int, wall: Color, status: Dp, onGo: (Int) -> Unit) {
    val top by remember(list, header) { derivedStateOf { list.layoutInfo.visibleItemsInfo.lastOrNull { (it.key as? String)?.startsWith("floor:") == true && it.offset <= header + 2 }?.key?.toString()?.removePrefix("floor:") } }
    val on = top ?: names.firstOrNull(); val row = rememberScrollState(); val places = remember { mutableStateMapOf<String, Int>() }; val motion = LocalMotionPolicy.current
    val stuck by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    val solid by animateFloatAsState(if (stuck) 1f else 0f, GlassMotion.timed(GlassMotion.selectionMs, motion), label = "floors bar")
    val edge = with(LocalDensity.current) { RiffRadio.edge.roundToPx() }
    LaunchedEffect(on, places[on]) { places[on]?.let { if (motion.reduced) row.scrollTo(it - edge) else row.animateScrollTo(it - edge) } }
    Row(Modifier.fillMaxWidth().drawBehind { if (solid > 0f) drawRect(Brush.verticalGradient(.82f to wall.copy(alpha = solid), 1f to wall.copy(alpha = 0f))) }
        .padding(top = status + RiffSpace.item, bottom = RiffSpace.block).horizontalScroll(row).padding(horizontal = RiffRadio.edge), horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
        if (names.isEmpty()) Spacer(Modifier.height(RiffSpace.touch))
        names.forEachIndexed { i, name -> Box(Modifier.onGloballyPositioned { places[name] = it.positionInParentX() }) { ChoiceChip(name, name == on, "radio_floor", RiffRadio.chip) { uiHaptic(HapticCue.Selection); onGo(i) } } }
    }
}
private fun androidx.compose.ui.layout.LayoutCoordinates.positionInParentX(): Int = parentLayoutCoordinates?.localPositionOf(this, Offset.Zero)?.x?.toInt() ?: 0
