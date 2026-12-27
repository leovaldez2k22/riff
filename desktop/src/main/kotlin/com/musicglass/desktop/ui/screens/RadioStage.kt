package com.musicglass.desktop

import androidx.compose.ui.layout.ContentScale
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import com.musicglass.data.PageState
import com.musicglass.data.RadioRoomRecord
import com.musicglass.data.Scopes
import java.time.LocalTime
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The building's own name for the top floor. */
internal const val YOUR_ROOMS = "Your rooms"

/** Locked floor pill order (`04-radio.html`, `LOCKED.md` "Radio"). */
internal val radioBuildingFloors = listOf(YOUR_ROOMS) + radioFloorOrder

/** One window cell (lit station or dark curtained channel) on a Radio building floor. */
internal data class RadioWindowEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String? = null,
    val dark: Boolean = false,
    val station: RadioStation? = null,
)

/** Feature 22: how many listen to the station [id] now, and since when it is on air, asked again each minute while the page shows. */
@Composable
private fun rememberStationNow(id: String?): StationNow? {
    val host = LocalDesktopHost.current
    val hidden = LocalPageHidden.current
    var now by remember(id) { mutableStateOf<StationNow?>(null) }
    LaunchedEffect(id, hidden, host) {
        if (id != null && host != null && !hidden) while (true) {
            host.stationNow(id)?.let { now = StationNow(it.listeners ?: now?.listeners, it.since ?: now?.since) }
            delay(LISTENERS_EVERY_MS) // motion: loop
        }
    }
    return now
}

/** "3.7K tuned in \u00b7 On air since November", or "Live" while the number is not known. */
internal fun stationNowLine(now: StationNow?, listeners: Long): String =
    listOfNotNull((now?.listeners ?: listeners).let { if (it > 0) "${listenersShort(it)} tuned in" else "Live" }, now?.since).joinToString(" \u00b7 ")

/**
 * Owner, 9 December 2026 ("radio should function exactly like the phone"): a live station is played in its room, as
 * the phone's `RadioRoomHost` does for every live track, wherever it was started. The station is read from the playing
 * track; room above and below step through the building's stations, Your rooms first.
 */
@Composable
internal fun LiveRadioPlayer(snapshot: HostSnapshot, dispatch: HostCommandSink, modifier: Modifier = Modifier) {
    val track = snapshot.currentTrack
    val owner = snapshot.accountToken?.scope ?: Scopes.GUEST
    val id = track.id.removePrefix("youtube:").removePrefix("yt:")
    val station = remember(id, track.title, track.artist, track.album) {
        RadioStation(id, track.title, track.artist, id, track.album)
    }
    val rooms = snapshot.radioRooms
    val kept = rooms.any { it.handle == id }
    // Room above and below step through every station in the building, Your rooms first, as the phone's room pager
    // (owner, 9 December 2026: with no room kept they did nothing). The building's list is loaded if it is not yet.
    val feed = snapshot.radioFeed
    LaunchedEffect(feed == PageState.Empty) { if (feed == PageState.Empty) dispatch(DesktopCommand.LoadPublicFeed(false, snapshot.radioCategory)) }
    val answers = remember(feed, snapshot.radioCategory) {
        if (feed is PageState.Ready) radioAnswers(feed.items.flatMap { it.cards }, snapshot.radioCategory) else emptyMap()
    }
    val order = remember(answers, rooms) {
        val yours = rooms.map { RadioStation(it.handle, it.title, "", it.handle, "") }
        (yours + radioFloors(answers, rooms, YOUR_ROOMS).flatMap { it.stations }).distinctBy { it.id }
    }
    val known = remember(answers, id) { answers.values.firstNotNullOfOrNull { list -> list.firstOrNull { it.id == id } } }
    val state = RadioRoomViewState(
        station = station,
        artworkUrl = track.artworkUrl ?: station.large,
        // Opened from the player bar the page said only "Live"; from the building it named the listeners and the room.
        listenersLabel = stationNowLine(rememberStationNow(id), known?.listeners ?: 0L),
        floorName = track.album.ifBlank { known?.category.orEmpty() },
        kept = kept,
        // A station that is still starting counts as playing, so its button stops it (28 December 2026).
        playing = snapshot.isPlaying || snapshot.playWhenReady,
    )
    RadioRedesignRoom(
        state = state,
        owner = owner,
        liveOffsetMs = 0L,
        onClose = { dispatch(DesktopCommand.CloseFocusedPlayer) },
        onKeep = { if (kept) dispatch(DesktopCommand.RemoveRadioRoom(id)) else dispatch(DesktopCommand.KeepRadioRoom(station)) },
        onStepStation = { delta ->
            val playable = order.filter { PLAYABLE_ID.matches(it.id) }
            if (playable.isNotEmpty()) {
                val at = playable.indexOfFirst { it.id == id }
                val next = playable[(if (at < 0) (if (delta > 0) 0 else -1) else at + delta).mod(playable.size)]
                if (next.id != id) dispatch(DesktopCommand.PlayTrack(next.card.song(owner).copy(isLive = true)))
            }
        },
        dispatch = dispatch,
        modifier = modifier,
    )
}

/** One floor of the Radio building. */
internal data class RadioBuildingFloorData(
    val name: String,
    val onAirCount: Int,
    val items: List<RadioWindowEntry>,
)

/** Render state for the Radio room (`04-radio-room.png`). */
internal data class RadioRoomViewState(
    val station: RadioStation,
    val artworkUrl: String? = null,
    val listenersLabel: String = "",
    val floorName: String = "",
    val kept: Boolean = false,
    val playing: Boolean = true,
    val mode: PlaybackMode = PlaybackMode.Listen,
    val outputName: String? = null,
    val volumeOverride: Float? = null,
)

/** Optional deterministic gallery override for `04-radio-building`, `04-radio-scroll`, `04-radio-room`. */
internal data class RadioGalleryOverride(
    val sky: RadioSky = RadioSky.Dusk,
    val totalOnAir: Int = 38,
    val pillNames: List<String> = radioBuildingFloors.take(9),
    val floors: List<RadioBuildingFloorData> = emptyList(),
    val playingStationId: String? = null,
    val room: RadioRoomViewState? = null,
    val account: AccountState = AccountState.SignedIn(AccountProfile("L")),
    val accountName: String? = "L",
)

internal val LocalRadioGalleryOverride = staticCompositionLocalOf<RadioGalleryOverride?> { null }

/**
 * Redesign v2 Radio building & room (`docs/desktop/redesign-v2/04-radio.html`, `LOCKED.md` "Radio").
 *
 * Full-bleed time-of-day sky with title, live count, sun/moon, floor pills, and roof silhouette; fine brick wall with
 * darker edges, floor ledges, 8-across windows with alternating 2x2 featured rooms, pink border on the playing station,
 * drawn curtains on off-air channels, and the street-level "Find more live stations" shop. Opening a window enters the
 * full-window drifting Radio Room and hides the bottom player bar.
 */
@Composable
internal fun RadioStage(
    feed: PageState<ProviderHomeSection>,
    category: String,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
    account: AccountState = AccountState.SignedOut,
    accountName: String? = null,
    avatarKey: String? = null,
    onRoomOpenChanged: (Boolean) -> Unit = {},
) {
    val gallery = LocalRadioGalleryOverride.current
    LaunchedEffect(category, gallery) {
        if (gallery == null && feed == PageState.Empty) {
            dispatch(DesktopCommand.LoadPublicFeed(false, category))
        }
    }
    val owner = collectHostSlice(Scopes.GUEST) { it.accountToken?.scope ?: Scopes.GUEST }
    val rooms = collectHostSlice(emptyList<RadioRoomRecord>()) { it.radioRooms }
    val playing = collectHostSlice(RadioPlaying(false, "", false)) {
        // RA1 follow-up (10 December 2026): a station that is still starting counts as playing, as in the full player.
        // The room showed Play during the lookup, and pressing it started the station a second time.
        RadioPlaying(it.isPlaying || it.playWhenReady, it.currentTrack.id.removePrefix("youtube:"), it.currentTrack.isLive)
    }
    val hour = remember { LocalTime.now().hour }
    val sky = gallery?.sky ?: radioSky(hour)
    val wallColor = when (sky) {
        RadioSky.Night -> RiffRedesignRadio.wallNight
        RadioSky.Dusk -> RiffRedesignRadio.wallDusk
        RadioSky.Day -> RiffRedesignRadio.wallDay
    }

    val cards = remember(feed) { (feed as? PageState.Ready)?.items.orEmpty().flatMap { it.cards } }
    // Feature 42: a channel that has not answered, or could not be asked, is not one that is off air.
    val check = collectHostSlice(ANSWERED_ALL) { it.radioCheck ?: ANSWERED_ALL }.takeIf { it !== ANSWERED_ALL }
    val notes = remember(check, category) { channelsForRadio(category).mapNotNull { c -> check?.note(c.handle)?.let { c.handle to it } }.toMap() }
    val answers = remember(feed, cards, category) {
        if (feed is PageState.Ready) radioAnswers(cards, category) else emptyMap()
    }
    val liveFloors = remember(feed, answers, rooms, notes) {
        if (feed is PageState.Ready) radioFloors(answers, rooms, YOUR_ROOMS, notes = notes) else emptyList()
    }
    val kept = remember(rooms) { rooms.mapTo(HashSet<String>()) { it.handle } }

    var activeRoom by remember { mutableStateOf<RadioStation?>(null) }
    // Feature 22: while a room is open its listeners are asked again each minute.
    val roomNow = rememberStationNow(activeRoom?.id)
    val effectiveRoom = gallery?.room ?: activeRoom?.let { st ->
        RadioRoomViewState(
            station = st,
            artworkUrl = st.large,
            listenersLabel = stationNowLine(roomNow, st.listeners),
            floorName = st.category,
            kept = st.id in kept,
            playing = playing.id == st.id && playing.playing,
        )
    }

    // The Radio section stays built while another one shows, and the shell forgets the room when it leaves Radio, so
    // the room is reported again each time the page comes back on screen.
    val pageHidden = LocalPageHidden.current
    LaunchedEffect(effectiveRoom != null, pageHidden) {
        if (!pageHidden) onRoomOpenChanged(effectiveRoom != null)
    }
    DisposableEffect(Unit) {
        onDispose { onRoomOpenChanged(false) }
    }

    ProvidePageGround(PageGroundSpec.FixedTone(wallColor))

    fun keep(station: RadioStation) {
        if (station.id in kept) dispatch(DesktopCommand.RemoveRadioRoom(station.id))
        else dispatch(DesktopCommand.KeepRadioRoom(station))
    }

    val allLiveStations = remember(liveFloors, gallery) {
        if (gallery != null) gallery.floors.flatMap { f -> f.items.mapNotNull { it.station } }
        else liveFloors.flatMap { it.stations }.distinctBy { it.id }
    }

    if (effectiveRoom != null) {
        RadioRedesignRoom(
            state = effectiveRoom,
            owner = owner,
            liveOffsetMs = 0L,
            onClose = { activeRoom = null },
            onKeep = { keep(effectiveRoom.station) },
            onStepStation = { delta ->
                if (allLiveStations.size > 1) {
                    val idx = allLiveStations.indexOfFirst { it.id == effectiveRoom.station.id }.coerceAtLeast(0)
                    val next = allLiveStations[(idx + delta).mod(allLiveStations.size)]
                    activeRoom = next
                    dispatch(DesktopCommand.PlayTrack(next.card.song(owner).copy(isLive = true)))
                }
            },
            dispatch = dispatch,
            modifier = modifier,
        )
        return
    }

    val floorsData = remember(gallery, liveFloors) {
        gallery?.floors ?: liveFloors.map { floor ->
            RadioBuildingFloorData(
                name = floor.name,
                onAirCount = floor.stations.size,
                items = floor.stations.map { st ->
                    val sub = listOf(
                        st.channel,
                        st.listeners.takeIf { it > 0L }?.let(::listenersShort),
                    ).filterNotNull().filter { it.isNotBlank() }.joinToString(" \u00b7 ")
                    RadioWindowEntry(
                        id = st.id,
                        title = st.title,
                        subtitle = sub,
                        artworkUrl = st.middle,
                        dark = false,
                        station = st,
                    )
                } + floor.dark.map { dark ->
                    RadioWindowEntry(
                        id = "dark:${floor.name}:${dark.channel}",
                        title = dark.name,
                        subtitle = dark.note,
                        dark = true,
                    )
                },
            )
        }
    }

    val totalOnAir = gallery?.totalOnAir ?: liveFloors.filter { it.name != YOUR_ROOMS }.sumOf { it.stations.size }
    val pillNames = gallery?.pillNames ?: floorsData.map { it.name }.ifEmpty { radioBuildingFloors }
    val playingId = gallery?.playingStationId ?: playing.id.takeIf { playing.live }

    var worldOpen by remember { mutableStateOf(false) }
    val worldHost = LocalDesktopHost.current
    if (worldOpen && worldHost != null) WorldRadioDialog(worldHost.worldRadio, dispatch) { worldOpen = false }
    RadioRedesignBuilding(
        sky = sky,
        wallColor = wallColor,
        totalOnAir = totalOnAir,
        pillNames = pillNames,
        floors = floorsData,
        playingId = playingId,
        feed = feed,
        category = category,
        owner = owner,
        account = gallery?.account ?: account,
        accountName = gallery?.accountName ?: accountName,
        avatarKey = avatarKey,
        onOpenStation = { st ->
            activeRoom = st
            dispatch(DesktopCommand.PlayTrack(st.card.song(owner).copy(isLive = true)))
        },
        onRequestFloor = { floorName ->
            if (floorName != YOUR_ROOMS) dispatch(DesktopCommand.LoadPublicFeed(false, floorName))
        },
        onSearchLive = {
            dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search))
            dispatch(DesktopCommand.SubmitSearch("live music"))
        },
        onWorldRadio = { worldOpen = true },
        onAccount = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings)) },
        modifier = modifier,
    )
}

private val ANSWERED_ALL = RadioCheck(done = true)
private const val LISTENERS_EVERY_MS = 60_000L

private data class RadioPlaying(val playing: Boolean, val id: String, val live: Boolean)

@Composable
private fun RadioRedesignBuilding(
    sky: RadioSky,
    wallColor: Color,
    totalOnAir: Int,
    pillNames: List<String>,
    floors: List<RadioBuildingFloorData>,
    playingId: String?,
    feed: PageState<ProviderHomeSection>,
    category: String,
    owner: String,
    account: AccountState,
    accountName: String?,
    avatarKey: String?,
    onOpenStation: (RadioStation) -> Unit,
    onRequestFloor: (String) -> Unit,
    onSearchLive: () -> Unit,
    onWorldRadio: () -> Unit,
    onAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clearance = LocalSidebarClearance.current
    val listState = rememberRiffLazyListState()
    val scope = rememberCoroutineScope()
    val galleryScroll = LocalRedesignScrollOffset.current
    LaunchedEffect(galleryScroll) {
        if (galleryScroll > 0) {
            listState.scrollBy(galleryScroll.toFloat())
        }
    }

    val activeFloorIndex by remember(floors) {
        derivedStateOf {
            // Item 0 is the Sky; item (i + 1) is floors[i].
            val firstIdx = listState.firstVisibleItemIndex
            (firstIdx - 1).coerceIn(0, (floors.size - 1).coerceAtLeast(0))
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .background(wallColor)
            .drawWithCache {
                // Darker side vignette at both window edges (.building). Only the two edges are drawn: the middle of the
                // gradient is clear, and blending it over the whole window was almost half the cost of drawing this page.
                val shade = Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = RiffRedesignRadio.wallSideShadeAlpha),
                    RiffRedesignRadio.wallSideShadeStop to Color.Transparent,
                    RiffRedesignRadio.wallSideShadeRightStop to Color.Transparent,
                    1f to Color.Black.copy(alpha = RiffRedesignRadio.wallSideShadeAlpha),
                    startX = 0f,
                    endX = size.width,
                )
                val leftEnd = ceil(size.width * RiffRedesignRadio.wallSideShadeStop)
                val rightStart = floor(size.width * RiffRedesignRadio.wallSideShadeRightStop)
                onDrawBehind {
                    drawRect(shade, Offset.Zero, Size(leftEnd, size.height))
                    drawRect(shade, Offset(rightStart, 0f), Size(size.width - rightStart, size.height))
                }
            }
            .testTag("radio_building"),
    ) {
        RiffLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = RiffRedesignRadio.bottomClearance),
        ) {
            item(key = "radio-sky") {
                RadioSkyHeader(
                    sky = sky,
                    wallColor = wallColor,
                    totalOnAir = totalOnAir,
                    pillNames = pillNames,
                    activeFloorName = floors.getOrNull(activeFloorIndex)?.name ?: pillNames.firstOrNull().orEmpty(),
                    clearance = clearance,
                    account = account,
                    accountName = accountName,
                    avatarKey = avatarKey,
                    onPickFloor = { name ->
                        val targetIdx = floors.indexOfFirst { it.name == name }
                        if (targetIdx >= 0) {
                            scope.launch { listState.animateScrollToItem(targetIdx + 1) }
                        } else {
                            onRequestFloor(name)
                        }
                    },
                    onAccount = onAccount,
                )
            }

            if (floors.isEmpty()) {
                softItem(key = "radio-empty") {
                    Box(Modifier.fillMaxWidth().padding(start = clearance, end = RiffRedesignShell.edge, top = RiffRedesignRadio.floorPadTop)) {
                        when (feed) {
                            PageState.Loading -> RiffText("Looking for stations\u2026", style = RiffRedesignRadio.subStyle, color = RiffColors.muted, tracked = false)
                            is PageState.Failed -> RiffEmptyState(
                                icon = RiffIcons.Refresh,
                                heading = "Could not load stations",
                                line = feed.message,
                                button = "Retry",
                                onButton = { onRequestFloor(category) },
                                alignStart = true,
                            )
                            else -> RiffEmptyState(
                                icon = RiffIcons.RadioWaves,
                                heading = "No stations on air",
                                line = "Try another floor, or search for live music.",
                                button = "Search live music",
                                onButton = onSearchLive,
                                alignStart = true,
                            )
                        }
                    }
                }
            } else {
                floors.forEachIndexed { idx, floor ->
                    softItem(key = "radio-floor-${floor.name}") {
                        RadioFloorSection(
                            floor = floor,
                            index = idx,
                            playingId = playingId,
                            clearance = clearance,
                            owner = owner,
                            onOpenStation = onOpenStation,
                        )
                    }
                }
            }

            // Street-level shop ("Find more live stations"), and feature 57's shop next door.
            item(key = "radio-shop") {
                RadioStreetShop(
                    clearance = clearance,
                    onClick = onSearchLive,
                )
            }
            item(key = "radio-world-shop") {
                RadioStreetShop(
                    clearance = clearance,
                    onClick = onWorldRadio,
                    text = "Radio stations of the world",
                    tag = "radio_world_shop",
                )
            }
        }
    }
}

@Composable
private fun RadioSkyHeader(
    sky: RadioSky,
    wallColor: Color,
    totalOnAir: Int,
    pillNames: List<String>,
    activeFloorName: String,
    clearance: androidx.compose.ui.unit.Dp,
    account: AccountState,
    accountName: String?,
    avatarKey: String?,
    onPickFloor: (String) -> Unit,
    onAccount: () -> Unit,
) {
    val topColor = when (sky) {
        RadioSky.Dusk -> RiffRedesignRadio.skyDuskTop
        RadioSky.Night -> RiffRedesignRadio.skyNightTop
        RadioSky.Day -> RiffRedesignRadio.skyDayTop
    }
    val midColor = when (sky) {
        RadioSky.Dusk -> RiffRedesignRadio.skyDuskMid
        RadioSky.Night -> RiffRedesignRadio.skyNightMid
        RadioSky.Day -> RiffRedesignRadio.skyDayMid
    }
    val lowColor = when (sky) {
        RadioSky.Dusk -> RiffRedesignRadio.skyDuskLow
        RadioSky.Night -> RiffRedesignRadio.skyNightLow
        RadioSky.Day -> RiffRedesignRadio.skyDayLow
    }
    val orbColor = when (sky) {
        RadioSky.Dusk -> RiffRedesignRadio.sunDusk
        RadioSky.Night -> RiffRedesignRadio.moonNight
        RadioSky.Day -> RiffRedesignRadio.sunDay
    }

    Box(Modifier.fillMaxWidth().height(RiffRedesignRadio.skyHeight)) {
        // Sky gradient, stars, sun/moon, roofline and the red tower lamp, cached once per size/sky change. The lamp stays lit:
        // its pulse redrew the whole window for as long as Radio was open (owner, 23 December 2026).
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val skyBrush = Brush.verticalGradient(
                    0f to topColor,
                    RiffRedesignRadio.skyMidStop to midColor,
                    1f to lowColor,
                )
                val starAlpha = if (sky == RadioSky.Night) RiffRedesignRadio.starAlphaNight else RiffRedesignRadio.starAlphaDusk
                val starColor = RiffColors.white.copy(alpha = starAlpha)
                val starBandH = size.height * 0.60f
                val starPositions = if (sky != RadioSky.Day) {
                    listOf(
                        Triple(size.width * 0.12f, starBandH * 0.20f, 1.2f * density),
                        Triple(size.width * 0.34f, starBandH * 0.12f, 1.0f * density),
                        Triple(size.width * 0.56f, starBandH * 0.28f, 1.4f * density),
                        Triple(size.width * 0.71f, starBandH * 0.09f, 1.0f * density),
                        Triple(size.width * 0.88f, starBandH * 0.24f, 1.0f * density),
                        Triple(size.width * 0.46f, starBandH * 0.06f, 1.2f * density),
                    )
                } else emptyList()
                val sunR = RiffRedesignRadio.sunSize.toPx() / 2f
                val sunCenter = Offset(size.width - RiffRedesignRadio.sunRight.toPx() - sunR, RiffRedesignRadio.sunTop.toPx() + sunR)
                val glowR = RiffRedesignRadio.sunGlowRadius.toPx()
                val sunGlowBrush = Brush.radialGradient(
                    listOf(orbColor.copy(alpha = RiffRedesignRadio.sunGlowAlpha), Color.Transparent),
                    center = sunCenter,
                    radius = glowR,
                )
                val sunRingColor = orbColor.copy(alpha = RiffRedesignRadio.sunRingAlpha)
                val sunRingR = sunR + RiffRedesignRadio.sunRingExpand.toPx()
                val roofH = RiffRedesignRadio.roofsHeight.toPx()
                val roofTopY = size.height - roofH
                val sx = size.width / 1920f
                val sy = roofH / 132f
                val roofPath = Path().apply {
                    fun pt(x: Float, y: Float) = Offset(x * sx, roofTopY + y * sy)
                    val pts = listOf(
                        0f to 70f, 110f to 70f, 110f to 52f, 260f to 52f, 260f to 70f,
                        490f to 70f, 515f to 56f, 470f to 56f, 470f to 28f, 595f to 13f,
                        720f to 28f, 720f to 56f, 675f to 56f, 700f to 70f, 1195f to 70f,
                        1195f to 4f, 1207f to 4f, 1207f to 70f, 1407f to 70f, 1407f to 46f,
                        1637f to 46f, 1637f to 70f, 1737f to 70f, 1737f to 58f, 1807f to 58f,
                        1807f to 70f, 1920f to 70f, 1920f to 133f, 0f to 133f,
                    )
                    val p0 = pt(pts.first().first, pts.first().second)
                    moveTo(p0.x, p0.y)
                    for (i in 1 until pts.size) {
                        val p = pt(pts[i].first, pts[i].second)
                        lineTo(p.x, p.y)
                    }
                    close()
                }
                val lampR = RiffRedesignRadio.lampSize.toPx() / 2f
                val lampCenter = Offset(size.width * RiffRedesignRadio.lampXFraction + lampR, RiffRedesignRadio.lampTop.toPx() + lampR)
                val lampGlowR = RiffRedesignRadio.lampGlowRadius.toPx()
                val lampGlowColor = RiffRedesignRadio.lampColor.copy(alpha = RiffRedesignRadio.lampGlowAlpha)
                onDrawBehind {
                    drawRect(skyBrush)
                    for ((sxPos, syPos, sr) in starPositions) drawCircle(starColor, sr, Offset(sxPos, syPos))
                    drawCircle(sunGlowBrush, radius = glowR, center = sunCenter)
                    drawCircle(sunRingColor, radius = sunRingR, center = sunCenter)
                    drawCircle(orbColor, radius = sunR, center = sunCenter)
                    drawPath(roofPath, wallColor)
                    drawCircle(lampGlowColor, radius = lampGlowR, center = lampCenter)
                    drawCircle(RiffRedesignRadio.lampColor, radius = lampR, center = lampCenter)
                }
            },
        )

        // Title & count (.words: left 140, top 34).
        Column(
            Modifier
                .align(Alignment.TopStart)
                .padding(start = clearance, top = RiffRedesignRadio.wordsTop),
        ) {
            RiffText(
                text = "Radio",
                style = RiffRedesignRadio.titleStyle,
                color = RiffColors.white,
                tracked = false,
                isPageTitle = true,
                maxLines = 1,
                modifier = Modifier.pageTitleFocus(),
            )
            val line = when (totalOnAir) {
                0 -> "Looking for stations"
                1 -> "1 station on air"
                else -> "$totalOnAir stations on air"
            }
            Spacer(Modifier.height(RiffRedesignRadio.wordsSubTop))
            RiffText(
                text = line,
                style = RiffRedesignRadio.subStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignRadio.wordsSubAlpha),
                tracked = false,
                maxLines = 1,
            )
        }

        // Account picture (.avatar: right 40, top 42).
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(end = RiffRedesignShell.edge, top = RiffRedesignRadio.avatarTop),
        ) {
            AccountButton(
                account = account,
                accountName = accountName,
                accountColor = LocalAccent.current,
                avatarKey = avatarKey,
                onClick = onAccount,
            )
        }

        // Floor pills (.chips: left 140, top 122, gap 8).
        Row(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(start = clearance, end = RiffRedesignShell.edge, top = RiffRedesignRadio.chipsTop)
                .horizontalScroll(rememberScrollState())
                .testTag("radio_floor_pills"),
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignRadio.chipsGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val chipShape = RoundedCornerShape(RiffRedesignRadio.chipCorner)
            pillNames.forEach { name ->
                val on = name == activeFloorName
                Box(
                    Modifier
                        .height(RiffRedesignRadio.chipHeight)
                        .clip(chipShape)
                        .background(if (on) RiffColors.white else Color.Black.copy(alpha = RiffRedesignRadio.chipBgAlpha), chipShape)
                        .then(
                            if (!on) Modifier.border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignRadio.chipRimAlpha), chipShape)
                            else Modifier,
                        )
                        .riffClickable(focusShape = chipShape, role = Role.Tab, label = name) { onPickFloor(name) }
                        .semantics { selected = on }
                        .padding(horizontal = RiffRedesignRadio.chipPadX)
                        .testTag("radio_floor_pill:$name"),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffText(
                        text = name,
                        style = RiffRedesignRadio.chipStyle,
                        color = if (on) Color.Black else RiffColors.white,
                        tracked = false,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun RadioFloorSection(
    floor: RadioBuildingFloorData,
    index: Int,
    playingId: String?,
    clearance: androidx.compose.ui.unit.Dp,
    owner: String,
    onOpenStation: (RadioStation) -> Unit,
) {
    val isYourRooms = floor.name == YOUR_ROOMS
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val pitch = RiffRedesignRadio.brickPitch.toPx()
                val lineColor = RiffColors.white.copy(alpha = RiffRedesignRadio.brickLineAlpha)
                var y = 0f
                while (y < size.height) {
                    drawRect(lineColor, Offset(0f, y), Size(size.width, 1f))
                    y += pitch
                }
            }
            .padding(start = clearance, end = RiffRedesignShell.edge)
            .testTag("radio_floor:${floor.name}"),
    ) {
        if (index > 0) {
            Box(Modifier.fillMaxWidth().height(RiffRedesignShell.hairline).background(RiffColors.white.copy(alpha = RiffRedesignRadio.ledgeHighlightAlpha)))
            Box(Modifier.fillMaxWidth().height(RiffRedesignRadio.ledgeHeight).background(Color.Black.copy(alpha = RiffRedesignRadio.ledgeDarkAlpha)))
        }
        Spacer(Modifier.height(RiffRedesignRadio.floorPadTop))
        Row(
            Modifier.fillMaxWidth().padding(bottom = RiffRedesignRadio.floorHeadBottom),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignRadio.floorHeadGap),
        ) {
            RiffText(
                text = floor.name,
                style = RiffRedesignRadio.floorTitleStyle,
                color = RiffColors.white,
                tracked = false,
                isHeading = true,
                maxLines = 1,
            )
            RiffText(
                text = "${floor.onAirCount} on air",
                style = RiffRedesignRadio.floorCountStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignRadio.floorCountAlpha),
                tracked = false,
                maxLines = 1,
                modifier = Modifier.padding(bottom = RiffRedesignRadio.winSubTop),
            )
        }

        BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = RiffRedesignRadio.floorPadBottom).testTag("radio_windows")) {
            val columns = when {
                maxWidth >= RiffRedesignRadio.wideBreakpoint -> RiffRedesignRadio.wideColumns
                maxWidth >= RiffRedesignRadio.mediumBreakpoint -> RiffRedesignRadio.mediumColumns
                else -> RiffRedesignRadio.narrowColumns
            }
            val allowBig = !isYourRooms && columns >= RiffRedesignRadio.mediumColumns && floor.items.firstOrNull()?.dark == false
            val rightHero = allowBig && index % 2 == 0
            val places = remember(floor.items.size, columns, allowBig, rightHero) {
                windowPlaces(floor.items.size, columns, large = allowBig, right = rightHero)
            }
            RadioWindowsGrid(
                columns = columns,
                places = places,
            ) {
                floor.items.forEachIndexed { i, entry ->
                    val big = places[i].across > 1
                    val isPlaying = !entry.dark && entry.id == playingId
                    RadioWindowCell(
                        entry = entry,
                        big = big,
                        playing = isPlaying,
                        owner = owner,
                        onClick = { entry.station?.let(onOpenStation) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RadioWindowsGrid(
    columns: Int,
    places: List<WindowPlace>,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = Modifier.fillMaxWidth()) { measurables, constraints ->
        val totalW = constraints.maxWidth
        val colGapPx = RiffRedesignRadio.windowColGap.roundToPx()
        val rowGapPx = RiffRedesignRadio.windowRowGap.roundToPx()
        val colW = ((totalW - colGapPx * (columns - 1)).coerceAtLeast(1)) / columns.toFloat()

        val placeables = measurables.mapIndexed { i, m ->
            val p = places[i]
            val itemW = (colW * p.across + colGapPx * (p.across - 1)).roundToInt().coerceAtLeast(1)
            m.measure(Constraints.fixedWidth(itemW))
        }

        val maxRow = places.maxOfOrNull { it.row + it.down } ?: 0
        val rowHeights = IntArray(maxRow)
        placeables.forEachIndexed { i, pl ->
            val p = places[i]
            if (p.down == 1) {
                rowHeights[p.row] = max(rowHeights[p.row], pl.height)
            }
        }
        // Ensure a 2-row hero fits even if row 0/1 has no single-row siblings.
        placeables.forEachIndexed { i, pl ->
            val p = places[i]
            if (p.down > 1) {
                val combined = (p.row until p.row + p.down).sumOf { rowHeights[it] } + rowGapPx * (p.down - 1)
                if (combined < pl.height) {
                    rowHeights[p.row + p.down - 1] += pl.height - combined
                }
            }
        }
        val rowY = IntArray(maxRow + 1)
        for (r in 0 until maxRow) {
            rowY[r + 1] = rowY[r] + rowHeights[r] + if (r < maxRow - 1) rowGapPx else 0
        }
        val totalH = rowY[maxRow]
        layout(totalW, totalH) {
            placeables.forEachIndexed { i, pl ->
                val p = places[i]
                val x = (p.column * (colW + colGapPx)).roundToInt()
                pl.placeRelative(x, rowY[p.row])
            }
        }
    }
}

@Composable
private fun RadioWindowCell(
    entry: RadioWindowEntry,
    big: Boolean,
    playing: Boolean,
    owner: String,
    onClick: () -> Unit,
) {
    val accent = LocalAccent.current
    val glassShape = RoundedCornerShape(
        topStart = RiffRedesignRadio.glassTopCorner,
        topEnd = RiffRedesignRadio.glassTopCorner,
        bottomStart = RiffRedesignRadio.glassBottomCorner,
        bottomEnd = RiffRedesignRadio.glassBottomCorner,
    )
    val track = remember(entry.id, entry.artworkUrl, entry.title, owner) {
        EmptyDesktopTrack.copy(id = "radio:${entry.id}", title = entry.title, artworkUrl = entry.artworkUrl, scope = owner)
    }
    val cellTag = when {
        entry.dark -> "radio_dark"
        big -> "radio_window_hero"
        else -> "radio_window"
    }

    Column(
        Modifier
            .fillMaxWidth()
            .then(
                if (!entry.dark) Modifier.riffClickable(focusShape = glassShape, role = Role.Button, label = entry.title, onClick = onClick)
                else Modifier,
            )
            .semantics { contentDescription = entry.title }
            .testTag(cellTag),
    ) {
        // Window glass pane + warm/pink glow + frame border + center bar + LIVE badge.
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(RiffRedesignRadio.windowAspect)
                // Lag audit (11 December 2026): the glow's gradient is made once per size and colour, not on every draw.
                .drawWithCache {
                    if (entry.dark) return@drawWithCache onDrawBehind {}
                    val glowColor = if (playing) accent.copy(alpha = RiffRedesignRadio.playingGlowAlpha)
                    else RiffRedesignRadio.warmGlowColor.copy(alpha = RiffRedesignRadio.warmGlowAlpha)
                    val spread = RiffRedesignRadio.glowSpread.toPx()
                    val glow = Brush.radialGradient(
                        colors = listOf(glowColor, Color.Transparent),
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = max(size.width, size.height) * 0.65f + spread,
                    )
                    val glowTopLeft = Offset(-spread, -spread)
                    val glowSize = Size(size.width + spread * 2f, size.height + spread * 2f)
                    val glowCorner = CornerRadius(spread)
                    onDrawBehind { drawRoundRect(brush = glow, topLeft = glowTopLeft, size = glowSize, cornerRadius = glowCorner) }
                }
                .clip(glassShape)
                .background(if (entry.dark) RiffRedesignRadio.darkBg else RiffPageColour.slot)
                .border(
                    width = RiffRedesignRadio.glassBorder,
                    color = if (playing) accent else RiffRedesignRadio.frameColor,
                    shape = glassShape,
                ),
        ) {
            if (entry.dark) {
                // Pre-multiply curtainAlpha onto stripe colours instead of Modifier.alpha(<1f), avoiding one
                // offscreen Direct3D FBO per dark window.
                Box(
                    Modifier.fillMaxSize().drawWithCache {
                        val stripe = RiffRedesignRadio.curtainStripe.toPx().coerceAtLeast(1f)
                        val colorA = RiffRedesignRadio.curtainA.copy(alpha = RiffRedesignRadio.curtainAlpha)
                        val colorB = RiffRedesignRadio.curtainB.copy(alpha = RiffRedesignRadio.curtainAlpha)
                        onDrawBehind {
                            var x = 0f
                            var toggle = false
                            while (x < size.width) {
                                drawRect(if (toggle) colorB else colorA, Offset(x, 0f), Size(stripe, size.height))
                                x += stripe
                                toggle = !toggle
                            }
                        }
                    },
                )
            } else {
                Box(Modifier.fillMaxSize().trackArtwork(track, requestPixels = 256))
            }

            // Center vertical mullion bar.
            Box(
                Modifier
                    .align(Alignment.Center)
                    .width(RiffRedesignRadio.mullionWidth)
                    .fillMaxHeight()
                    .background(RiffRedesignRadio.frameColor),
            )

            // LIVE badge on lit windows.
            if (!entry.dark) {
                val liveShape = RoundedCornerShape(RiffRedesignRadio.liveCorner)
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(RiffRedesignRadio.liveInset)
                        .clip(liveShape)
                        .background(RiffRedesignRadio.liveBg, liveShape)
                        .padding(horizontal = RiffRedesignRadio.livePadX, vertical = RiffRedesignRadio.livePadY)
                        .testTag("live_badge:${entry.title}"),
                ) {
                    RiffText("LIVE", style = RiffRedesignRadio.liveStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                }
            }
        }

        // Window sill extending 4 dp past both sides.
        Canvas(Modifier.fillMaxWidth().height(RiffRedesignRadio.sillHeight)) {
            val overhang = RiffRedesignRadio.sillOverhang.toPx()
            val sillR = CornerRadius(RiffRedesignRadio.sillCorner.toPx())
            val shadowH = RiffRedesignRadio.sillShadowHeight.toPx()
            drawRoundRect(
                Color.Black.copy(alpha = RiffRedesignRadio.sillShadowAlpha),
                topLeft = Offset(-overhang, shadowH),
                size = Size(size.width + overhang * 2f, size.height),
                cornerRadius = sillR,
            )
            drawRoundRect(
                RiffRedesignRadio.sillColor,
                topLeft = Offset(-overhang, 0f),
                size = Size(size.width + overhang * 2f, size.height),
                cornerRadius = sillR,
            )
        }

        // Station title & channel/listeners.
        val textAlpha = if (entry.dark) RiffRedesignRadio.darkTextAlpha else RiffOpacity.opaque
        Spacer(Modifier.height(RiffRedesignRadio.winTitleTop))
        RiffText(
            text = entry.title,
            style = if (big) RiffRedesignRadio.winBigTitleStyle else RiffRedesignRadio.winTitleStyle,
            color = RiffColors.white.copy(alpha = textAlpha),
            tracked = false,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (entry.subtitle.isNotBlank()) {
            Spacer(Modifier.height(RiffRedesignRadio.winSubTop))
            RiffText(
                text = inRiffDots(entry.subtitle),
                style = if (big) RiffRedesignRadio.winBigSubStyle else RiffRedesignRadio.winSubStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignRadio.winSubAlpha * textAlpha),
                tracked = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RadioStreetShop(
    clearance: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    text: String = "Find more live stations",
    tag: String = "radio_shop",
) {
    val awningShape = RoundedCornerShape(
        topStart = RiffRedesignRadio.awningCorner,
        topEnd = RiffRedesignRadio.awningCorner,
    )
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = clearance, end = RiffRedesignShell.edge, top = RiffRedesignRadio.shopTop)
            .height(RiffRedesignRadio.shopHeight)
            .riffClickable(focusShape = awningShape, role = Role.Button, label = text, onClick = onClick)
            .testTag(tag),
    ) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(RiffRedesignRadio.awningHeight)
                .clip(awningShape),
        ) {
            val stripe = RiffRedesignRadio.awningStripe.toPx()
            var x = 0f
            var cream = false
            while (x < size.width) {
                drawRect(if (cream) RiffRedesignRadio.awningCream else RiffRedesignRadio.awningRed, Offset(x, 0f), Size(stripe, size.height))
                x += stripe
                cream = !cream
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(RiffRedesignRadio.shopFrontHeight)
                .background(Brush.verticalGradient(listOf(RiffRedesignRadio.shopGradTop, RiffRedesignRadio.shopGradBottom)))
                .padding(horizontal = RiffRedesignRadio.shopPadX),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignRadio.shopGap),
        ) {
            RiffIcon(RiffIcons.Search, tint = RiffRedesignRadio.shopInk, modifier = Modifier.size(RiffRedesignRadio.shopIcon))
            RiffText(
                text = text,
                style = RiffRedesignRadio.shopStyle,
                color = RiffRedesignRadio.shopInk,
                tracked = false,
                maxLines = 1,
                modifier = Modifier.weight(RiffRedesignShell.fullFraction),
            )
            RiffIcon(RiffIcons.ChevronRight, tint = RiffRedesignRadio.shopInk, modifier = Modifier.size(RiffRedesignRadio.shopIcon))
        }
    }
}

/**
 * Full-window Radio Room (`04-radio-room.png`, `LOCKED.md` "Radio — The room").
 * Player bar is suppressed while this view is active because the room IS the player.
 */
@Composable
internal fun RadioRedesignRoom(
    state: RadioRoomViewState,
    owner: String,
    liveOffsetMs: Long,
    onClose: () -> Unit,
    onKeep: () -> Unit,
    onStepStation: (Int) -> Unit,
    dispatch: HostCommandSink,
    modifier: Modifier = Modifier,
) {
    EscapeLayer(onEscape = onClose)
    val accent = LocalAccent.current
    val clearance = LocalSidebarClearance.current

    // Kept from one station to the next: the next station in Watch opened in Listen.
    var mode by remember(state.mode) { mutableStateOf(state.mode) }
    var moreOpen by remember { mutableStateOf(false) }
    var moreAnchor by remember { mutableStateOf<Rect?>(null) }

    val livePicture = rememberLivePicture(state.station.id, enabled = mode == PlaybackMode.Watch, playing = state.playing,
        maxHeight = RiffRedesignRadio.livePictureHeight)

    val loaded = collectHostSlice(false) { it.currentTrack.isLive && it.currentTrack.id.removePrefix("youtube:").removePrefix("yt:") == state.station.id }
    // Owner's bug round, 10 December 2026 (RA3): the room's Go live shows once a pause has put the station behind.
    val heardId = collectHostSlice("") { it.currentTrack.id }
    val pausedBehind by rememberLiveOffset(heardId)
    val behindMs = if (loaded) maxOf(liveOffsetMs, pausedBehind) else liveOffsetMs
    val roomTrack = remember(state.station, state.artworkUrl, owner) {
        state.station.card.song(owner).copy(artworkUrl = state.artworkUrl ?: state.station.large, isLive = true)
    }
    // The station already loaded resumes; another one starts.
    val playPause: () -> Unit = {
        if (state.playing) dispatch(DesktopCommand.SetPlaying(false))
        else if (loaded) dispatch(DesktopCommand.SetPlaying(true))
        else dispatch(DesktopCommand.PlayTrack(roomTrack))
    }
    // Owner, 10 December 2026: full screen is the moving picture filling the screen, not a switch to Watch.
    var full by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black).testTag("radio_room")) {
        val wide = maxWidth >= RiffRedesignRadio.wideBreakpoint
        // The station's picture fills the room and stays still (owner, 9 December 2026: the drift slid it into black
        // at the edges).
        Box(
            Modifier
                .fillMaxSize()
                .testTag("radio_room_picture"),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.fillMaxSize().trackArtwork(roomTrack, requestPixels = 1024))
            // Watch: the station's moving picture over its still, once the first frame is in.
            if (mode == PlaybackMode.Watch && rememberHasVideoFrame(livePicture.frame)) {
                VideoFrameImage(livePicture.frame, state.station.title, Modifier.fillMaxSize().testTag("radio_room_live_picture"),
                    contentScale = ContentScale.Crop)
            }
        }

        // Top & bottom shade gradient (.room .shade).
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = RiffRedesignRadio.roomShadeTopAlpha),
                        RiffRedesignRadio.roomShadeTopStop to Color.Transparent,
                        RiffRedesignRadio.roomShadeMidStop to Color.Transparent,
                        RiffRedesignRadio.roomShadeWordsStop to Color.Black.copy(alpha = RiffRedesignRadio.roomShadeWordsAlpha),
                        1f to Color.Black.copy(alpha = RiffRedesignRadio.roomShadeBottomAlpha),
                    ),
                ),
        )

        // Top-left back-to-building down arrow (.room .tl).
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(start = clearance, top = RiffRedesignRadio.roomTopBtnTop)
                .size(RiffRedesignRadio.roomTopBtnSize)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = RiffRedesignRadio.roomTopBtnBgAlpha), CircleShape)
                .riffClickable(focusShape = CircleShape, role = Role.Button, label = "Close the room", onClick = onClose)
                .testTag("radio_room_close"),
            contentAlignment = Alignment.Center,
        ) {
            RiffIcon(RiffIcons.ChevronDown, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignRadio.roomTopBtnIcon))
        }

        // Top-right More button (.room .tr).
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(end = RiffRedesignShell.edge, top = RiffRedesignRadio.roomTopBtnTop),
        ) {
            Box(
                Modifier
                    .size(RiffRedesignRadio.roomTopBtnSize)
                    .onGloballyPositioned { moreAnchor = it.boundsInWindow() }
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = RiffRedesignRadio.roomTopBtnBgAlpha), CircleShape)
                    .riffClickable(focusShape = CircleShape, role = Role.Button, label = "More options") { moreOpen = !moreOpen }
                    .testTag("radio_room_more"),
                contentAlignment = Alignment.Center,
            ) {
                RiffIcon(RiffIcons.MoreHoriz, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignRadio.roomTopBtnIcon))
            }
            if (moreOpen) {
                PopOutMenu(
                    expanded = true,
                    onDismissRequest = { moreOpen = false },
                    anchor = moreAnchor,
                    paneTitle = "Radio station options",
                    entries = listOf(
                        PopOutMenuEntry.Action(
                            label = if (state.kept) "Remove from Your rooms" else "Keep in Your rooms",
                            icon = if (state.kept) RiffIcons.likeFilled else RiffIcons.like,
                            onClick = { onKeep(); moreOpen = false },
                        ),
                        PopOutMenuEntry.Action(
                            label = "Back to Radio building",
                            icon = RiffIcons.ChevronDown,
                            onClick = { moreOpen = false; onClose() },
                        ),
                    ),
                )
            }
        }

        // Bottom-center controls (.ctrl). Clear the floating rail at narrow widths (< 1240 dp).
        val ctrlOffsetX = if (wide) RiffRedesignRadio.roomCtrlRightBias else RiffDesktop.zero
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .offset(x = ctrlOffsetX)
                .padding(
                    bottom = RiffRedesignRadio.roomCtrlBottom,
                    start = if (wide) RiffDesktop.zero else clearance,
                    end = if (wide) RiffDesktop.zero else RiffRedesignShell.edge,
                )
                .widthIn(max = RiffRedesignRadio.roomCtrlWidth)
                .fillMaxWidth(),
        ) {
            // Live dot + listeners + floor (.ctrl .now).
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffRedesignRadio.roomNowGap),
            ) {
                Canvas(Modifier.size(RiffRedesignRadio.roomNowDot)) {
                    drawCircle(
                        Brush.radialGradient(
                            listOf(RiffRedesignRadio.liveBg, Color.Transparent),
                            center = center,
                            radius = RiffRedesignRadio.roomNowDotGlow.toPx(),
                        ),
                        radius = RiffRedesignRadio.roomNowDotGlow.toPx(),
                    )
                    drawCircle(RiffRedesignRadio.liveBg)
                }
                val nowLine = listOf(state.listenersLabel, state.floorName).filter { it.isNotBlank() }.joinToString(" \u00b7 ")
                RiffText(
                    text = nowLine,
                    style = RiffRedesignRadio.roomNowStyle,
                    color = RiffColors.white.copy(alpha = RiffRedesignRadio.roomNowAlpha),
                    tracked = false,
                    maxLines = 1,
                )
                if (shouldGoLive(behindMs)) {
                    Spacer(Modifier.width(RiffRedesignRadio.roomNowGap))
                    RoundPillButton(
                        label = "Go live",
                        variant = RoundPillVariant.Pink,
                        // A seek on the live stream timed the audio engine out; the station starts again instead.
                        onClick = { goLive(roomTrack, dispatch, heardId) },
                        modifier = Modifier.testTag("radio_go_live"),
                    )
                }
            }

            // Station title & channel.
            Spacer(Modifier.height(RiffRedesignRadio.roomTitleTop))
            RiffText(
                text = state.station.title,
                style = RiffRedesignRadio.roomTitleStyle.copy(
                    shadow = Shadow(color = Color.Black.copy(alpha = RiffRedesignRadio.roomNowAlpha), blurRadius = 8f),
                ),
                color = RiffColors.white,
                tracked = false,
                isPageTitle = true,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pageTitleFocus(),
            )
            Spacer(Modifier.height(RiffRedesignRadio.roomChTop))
            RiffText(
                text = state.station.channel,
                style = RiffRedesignRadio.roomChStyle,
                color = RiffColors.white.copy(alpha = RiffRedesignRadio.roomNowAlpha),
                tracked = false,
                maxLines = 1,
            )

            // Five transport / room buttons: heart, room above, play/pause, room below, full screen.
            Spacer(Modifier.height(RiffRedesignRadio.roomRowTop))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoomRoundControl(
                    icon = if (state.kept) RiffIcons.likeFilled else RiffIcons.like,
                    label = if (state.kept) "Remove from Your rooms" else "Keep this room",
                    tint = if (state.kept) accent else RiffColors.white,
                    onClick = onKeep,
                    modifier = Modifier.testTag("radio_room_keep"),
                )
                RoomRoundControl(
                    icon = RiffIcons.ExpandUp,
                    label = "Room above",
                    onClick = { onStepStation(-1) },
                    modifier = Modifier.testTag("radio_room_prev"),
                )
                Box(
                    Modifier
                        .size(RiffRedesignRadio.roomPlaySize)
                        .clip(CircleShape)
                        .background(RiffColors.white, CircleShape)
                        .riffClickable(focusShape = CircleShape, role = Role.Button, label = if (state.playing) "Pause" else "Play", onClick = playPause)
                        .testTag("radio_room_play"),
                    contentAlignment = Alignment.Center,
                ) {
                    RiffIcon(
                        if (state.playing) RiffIcons.Pause else RiffIcons.Play,
                        tint = Color.Black,
                        modifier = Modifier.size(RiffRedesignRadio.roomPlayIcon),
                    )
                }
                RoomRoundControl(
                    icon = RiffIcons.ChevronDown,
                    label = "Room below",
                    onClick = { onStepStation(1) },
                    modifier = Modifier.testTag("radio_room_next"),
                )
                RoomRoundControl(
                    icon = RiffIcons.Maximize,
                    label = "Full screen",
                    onClick = { mode = PlaybackMode.Watch; full = true },
                    modifier = Modifier.testTag("radio_room_fullscreen"),
                )
            }

            // Listen / Watch pill (.lw).
            Spacer(Modifier.height(RiffRedesignRadio.roomLwTop))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ListenWatchPill(mode) { watch -> mode = if (watch) PlaybackMode.Watch else PlaybackMode.Listen }
            }

            // Output device + liquid glass volume slider (.out), as the phone's AudioOutputControls.
            Spacer(Modifier.height(RiffRedesignRadio.roomOutTop))
            PlayerOutputRow(dispatch, outputName = state.outputName, volumeOverride = state.volumeOverride)
        }
        if (full) PictureFullScreen(
            picture = livePicture.frame, title = state.station.title, playing = state.playing,
            onPlay = playPause, onClose = { full = false },
            fallback = { Box(Modifier.fillMaxSize().trackArtwork(roomTrack, requestPixels = 1024)) },
        )
    }
}

/**
 * Owner, 9 December 2026 (the podcast player was missing "liquid glass sliders"): the phone's AudioOutputControls on
 * Windows. The output device, which opens the chooser, and the player's liquid glass volume slider.
 */
@Composable
internal fun PlayerOutputRow(dispatch: HostCommandSink, modifier: Modifier = Modifier, outputName: String? = null, volumeOverride: Float? = null) {
    val hostVolume = collectHostSlice(0.64f) { it.volume }
    val volume = volumeOverride ?: hostVolume
    val hostOutput = collectHostSlice("Speakers (this PC)") { snap ->
        heardOutputId(snap.outputDeviceId, snap.outputRouteState?.endpointId, snap.outputDevices.endpoints)
            ?.let { id -> snap.outputDevices.endpoints.firstOrNull { it.id == id }?.name } ?: "Speakers (this PC)"
    }
    val name = outputName ?: hostOutput
    var devicesOpen by remember { mutableStateOf(false) }
    var deviceAnchor by remember { mutableStateOf(Rect.Zero) }
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(RiffRedesignRadio.roomOutGap),
    ) {
        val devShape = RoundedCornerShape(RiffRedesignRadio.roomDevCorner)
        Row(
            Modifier
                .height(RiffRedesignRadio.roomDevHeight)
                .onGloballyPositioned { deviceAnchor = it.boundsInWindow() }
                .clip(devShape)
                .background(Color.Black.copy(alpha = RiffRedesignRadio.roomDevBgAlpha), devShape)
                .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignRadio.roomDevRimAlpha), devShape)
                .riffClickable(focusShape = devShape, role = Role.Button, label = "Output device: $name") {
                    dispatch(DesktopCommand.RefreshOutputDevices)
                    devicesOpen = !devicesOpen
                }
                .padding(start = RiffRedesignRadio.roomDevStartPad, end = RiffRedesignRadio.roomDevEndPad)
                .testTag("radio_output_device"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(RiffRedesignRadio.roomDevGap),
        ) {
            RiffIcon(RiffIcons.Computer, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignRadio.roomDevIcon))
            RiffText(name, style = RiffRedesignRadio.roomDevStyle, color = RiffColors.white, tracked = false, maxLines = 1)
        }
        Box(Modifier.weight(RiffRedesignShell.fullFraction).testTag("radio_volume")) {
            RedesignPlayerVolumeRow(value = volume.coerceIn(0f, 1f), remote = false, onChange = { dispatch(DesktopCommand.SetVolume(it)) })
        }
    }
    if (devicesOpen) OutputChooser(deviceAnchor, dispatch) { devicesOpen = false }
}

@Composable
private fun RoomRoundControl(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = RiffColors.white,
) {
    Box(
        modifier
            .size(RiffRedesignRadio.roomBtnSize)
            .clip(CircleShape)
            .background(RiffColors.white.copy(alpha = RiffRedesignRadio.roomBtnBgAlpha), CircleShape)
            .riffClickable(focusShape = CircleShape, role = Role.Button, label = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        RiffIcon(icon, tint = tint, modifier = Modifier.size(RiffRedesignRadio.roomBtnIcon))
    }
}

/**
 * Draggable glass `Listen / Watch` pill (`04-radio.html .lw`): active half has a bright translucent capsule and pink
 * icon/text; supports drag and click.
 */
@Composable
private fun ListenWatchPill(mode: PlaybackMode, onChoose: (Boolean) -> Unit) {
    val accent = LocalAccent.current
    val outerShape = RoundedCornerShape(RiffRedesignRadio.roomLwCorner)
    val itemShape = RoundedCornerShape(RiffRedesignRadio.roomLwItemCorner)
    val chosen = if (mode == PlaybackMode.Watch) 1f else 0f
    val nowChosen by rememberUpdatedState(chosen)
    val choose by rememberUpdatedState(onChoose)
    var width by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(chosen) }
    val settled by animateFloatAsState(chosen, spring(stiffness = 900f), label = "listen watch") // motion: gesture
    LaunchedEffect(chosen) { fraction = chosen }
    val lens = if (dragging) fraction else settled

    Box(
        Modifier
            .size(RiffRedesignRadio.roomLwWidth, RiffRedesignRadio.roomLwHeight)
            .clip(outerShape)
            .background(RiffColors.white.copy(alpha = RiffRedesignRadio.roomLwBgAlpha), outerShape)
            .border(RiffRedesignShell.hairline, RiffColors.white.copy(alpha = RiffRedesignRadio.roomLwRimAlpha), outerShape)
            .testTag("listen_watch_pill")
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = {
                        dragging = false
                        fraction = if (fraction >= RiffRedesignPodcasts.halfFraction) 1f else 0f
                        choose(fraction >= RiffRedesignPodcasts.halfFraction)
                    },
                    onDragCancel = { dragging = false; fraction = nowChosen },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        fraction = (fraction + amount / width).coerceIn(0f, 1f)
                    },
                )
            }
            .riffClickable(
                focusShape = outerShape,
                role = Role.Button,
                label = if (mode == PlaybackMode.Watch) "Watch" else "Listen",
                onClick = { onChoose(mode != PlaybackMode.Watch) },
            ),
    ) {
        Box(Modifier.fillMaxSize().padding(RiffRedesignRadio.roomLwPad)) {
            Box(
                Modifier
                    .offset { IntOffset((width * RiffRedesignPodcasts.halfFraction * lens).roundToInt(), 0) }
                    .fillMaxHeight()
                    .fillMaxWidth(RiffRedesignPodcasts.halfFraction)
                    .background(RiffColors.white.copy(alpha = RiffRedesignRadio.roomLwActiveBgAlpha), itemShape),
            )
            Row(Modifier.fillMaxSize()) {
                val options = listOf("Listen" to RiffIcons.Headphones, "Watch" to RiffIcons.TwoToneTv)
                options.forEachIndexed { index, (label, icon) ->
                    val on = index == (if (mode == PlaybackMode.Watch) 1 else 0)
                    val fg = if (on) accent else RiffColors.white
                    Row(
                        Modifier.weight(RiffRedesignShell.fullFraction).fillMaxHeight(),
                        horizontalArrangement = Arrangement.spacedBy(RiffRedesignRadio.roomLwGap, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RiffIcon(icon, tint = fg, modifier = Modifier.size(RiffRedesignRadio.roomLwIcon))
                        RiffText(label, style = RiffRedesignRadio.roomLwStyle, color = fg, tracked = false, maxLines = 1)
                    }
                }
            }
        }
    }
}
