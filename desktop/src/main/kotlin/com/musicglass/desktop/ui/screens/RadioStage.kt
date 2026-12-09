package com.musicglass.desktop

import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.musicglass.data.PageState
import com.musicglass.data.RadioRoomRecord
import com.musicglass.data.Scopes
import java.time.LocalTime
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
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

/**
 * Owner, 9 December 2026 ("radio should function exactly like the phone"): a live station is played in its room, as
 * the phone's `RadioRoomHost` does for every live track, wherever it was started. The station is read from the playing
 * track; Next and Previous step through `Your rooms`, the only stations the player knows outside the building.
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
    val state = RadioRoomViewState(
        station = station,
        artworkUrl = track.artworkUrl ?: station.large,
        listenersLabel = "Live",
        floorName = track.album,
        kept = kept,
        playing = snapshot.isPlaying,
    )
    RadioRedesignRoom(
        state = state,
        owner = owner,
        liveOffsetMs = 0L,
        onClose = { dispatch(DesktopCommand.CloseFocusedPlayer) },
        onKeep = { if (kept) dispatch(DesktopCommand.RemoveRadioRoom(id)) else dispatch(DesktopCommand.KeepRadioRoom(station)) },
        onStepStation = { delta ->
            val playable = rooms.filter { PLAYABLE_ID.matches(it.handle) }
            if (playable.isNotEmpty()) {
                val at = playable.indexOfFirst { it.handle == id }
                val next = playable[(if (at < 0) (if (delta > 0) 0 else -1) else at + delta).mod(playable.size)]
                if (next.handle != id) dispatch(DesktopCommand.PlayTrack(
                    RadioStation(next.handle, next.title, "", next.handle, "").card.song(owner).copy(isLive = true)))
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
        RadioPlaying(it.isPlaying, it.currentTrack.id.removePrefix("youtube:"), it.currentTrack.isLive)
    }
    val hour = remember { LocalTime.now().hour }
    val sky = gallery?.sky ?: radioSky(hour)
    val wallColor = when (sky) {
        RadioSky.Night -> RiffRedesignRadio.wallNight
        RadioSky.Dusk -> RiffRedesignRadio.wallDusk
        RadioSky.Day -> RiffRedesignRadio.wallDay
    }

    val cards = remember(feed) { (feed as? PageState.Ready)?.items.orEmpty().flatMap { it.cards } }
    val answers = remember(feed, cards, category) {
        if (feed is PageState.Ready) radioAnswers(cards, category) else emptyMap()
    }
    val liveFloors = remember(feed, answers, rooms) {
        if (feed is PageState.Ready) radioFloors(answers, rooms, YOUR_ROOMS) else emptyList()
    }
    val kept = remember(rooms) { rooms.mapTo(HashSet<String>()) { it.handle } }

    var activeRoom by remember { mutableStateOf<RadioStation?>(null) }
    val effectiveRoom = gallery?.room ?: activeRoom?.let { st ->
        RadioRoomViewState(
            station = st,
            artworkUrl = st.large,
            listenersLabel = if (st.listeners > 0) "${listenersShort(st.listeners)} tuned in" else "Live",
            floorName = st.category,
            kept = st.id in kept,
            playing = playing.id == st.id && playing.playing,
        )
    }

    LaunchedEffect(effectiveRoom != null) {
        onRoomOpenChanged(effectiveRoom != null)
    }
    DisposableEffect(Unit) {
        onDispose { onRoomOpenChanged(false) }
    }

    val pageScroll = LocalPageScrollHost.current
    LaunchedEffect(Unit) {
        pageScroll?.scrolled = false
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
                        subtitle = "Not on air",
                        dark = true,
                    )
                },
            )
        }
    }

    val totalOnAir = gallery?.totalOnAir ?: liveFloors.filter { it.name != YOUR_ROOMS }.sumOf { it.stations.size }
    val pillNames = gallery?.pillNames ?: floorsData.map { it.name }.ifEmpty { radioBuildingFloors }
    val playingId = gallery?.playingStationId ?: playing.id.takeIf { playing.live }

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
        onAccount = { dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Settings)) },
        modifier = modifier,
    )
}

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
            .drawBehind {
                // Darker side vignette at both window edges (.building).
                drawRect(
                    Brush.horizontalGradient(
                        0f to Color.Black.copy(alpha = RiffRedesignRadio.wallSideShadeAlpha),
                        RiffRedesignRadio.wallSideShadeStop to Color.Transparent,
                        RiffRedesignRadio.wallSideShadeRightStop to Color.Transparent,
                        1f to Color.Black.copy(alpha = RiffRedesignRadio.wallSideShadeAlpha),
                    ),
                )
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
                item(key = "radio-empty") {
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
                    item(key = "radio-floor-${floor.name}") {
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

            // Street-level shop ("Find more live stations").
            item(key = "radio-shop") {
                RadioStreetShop(
                    clearance = clearance,
                    onClick = onSearchLive,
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
    val motion = LocalMotionPolicy.current
    val lampAlpha = if (motion.reduced) 1f else {
        val anim = remember { Animatable(1f) }
        LaunchedEffect(Unit) {
            while (true) {
                anim.animateTo(0.35f, tween(1400)) // motion: loop
                anim.animateTo(1f, tween(1400)) // motion: loop
            }
        }
        anim.value
    }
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
        // Sky gradient, stars, sun/moon, roof silhouette, and tower beacon lamp.
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                Brush.verticalGradient(
                    0f to topColor,
                    RiffRedesignRadio.skyMidStop to midColor,
                    1f to lowColor,
                ),
            )
            if (sky != RadioSky.Day) {
                val starAlpha = if (sky == RadioSky.Night) RiffRedesignRadio.starAlphaNight else RiffRedesignRadio.starAlphaDusk
                val starColor = RiffColors.white.copy(alpha = starAlpha)
                val starBandH = size.height * 0.60f
                val stars = listOf(
                    Triple(0.12f, 0.20f, 1.2f),
                    Triple(0.34f, 0.12f, 1.0f),
                    Triple(0.56f, 0.28f, 1.4f),
                    Triple(0.71f, 0.09f, 1.0f),
                    Triple(0.88f, 0.24f, 1.0f),
                    Triple(0.46f, 0.06f, 1.2f),
                )
                stars.forEach { (fx, fy, r) ->
                    drawCircle(starColor, r * density, Offset(size.width * fx, starBandH * fy))
                }
            }

            // Sun / Moon (.sun: right 180, top 70, 64x64).
            val sunR = RiffRedesignRadio.sunSize.toPx() / 2f
            val sunCx = size.width - RiffRedesignRadio.sunRight.toPx() - sunR
            val sunCy = RiffRedesignRadio.sunTop.toPx() + sunR
            val center = Offset(sunCx, sunCy)
            val glowR = RiffRedesignRadio.sunGlowRadius.toPx()
            drawCircle(
                Brush.radialGradient(
                    listOf(orbColor.copy(alpha = RiffRedesignRadio.sunGlowAlpha), Color.Transparent),
                    center = center,
                    radius = glowR,
                ),
                radius = glowR,
                center = center,
            )
            drawCircle(
                orbColor.copy(alpha = RiffRedesignRadio.sunRingAlpha),
                radius = sunR + RiffRedesignRadio.sunRingExpand.toPx(),
                center = center,
            )
            drawCircle(orbColor, radius = sunR, center = center)

            // Roof silhouette (.roofs: 1920x132 SVG path anchored to bottom).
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
                pts.drop(1).forEach { (x, y) ->
                    val p = pt(x, y)
                    lineTo(p.x, p.y)
                }
                close()
            }
            drawPath(roofPath, wallColor)

            // Red tower beacon lamp (.lamp: left 1175/1920, top 202, 8x8).
            val lampR = RiffRedesignRadio.lampSize.toPx() / 2f
            val lampCenter = Offset(size.width * RiffRedesignRadio.lampXFraction + lampR, RiffRedesignRadio.lampTop.toPx() + lampR)
            val lampGlow = RiffRedesignRadio.lampGlowRadius.toPx()
            drawCircle(
                Brush.radialGradient(
                    listOf(RiffRedesignRadio.lampColor.copy(alpha = lampAlpha), Color.Transparent),
                    center = lampCenter,
                    radius = lampGlow,
                ),
                radius = lampGlow,
                center = lampCenter,
            )
            drawCircle(RiffRedesignRadio.lampColor.copy(alpha = lampAlpha), radius = lampR, center = lampCenter)
        }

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
                .drawBehind {
                    if (!entry.dark) {
                        val glowColor = if (playing) accent.copy(alpha = RiffRedesignRadio.playingGlowAlpha)
                        else RiffRedesignRadio.warmGlowColor.copy(alpha = RiffRedesignRadio.warmGlowAlpha)
                        val spread = RiffRedesignRadio.glowSpread.toPx()
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        drawRoundRect(
                            brush = Brush.radialGradient(
                                colors = listOf(glowColor, Color.Transparent),
                                center = Offset(cx, cy),
                                radius = max(size.width, size.height) * 0.65f + spread,
                            ),
                            topLeft = Offset(-spread, -spread),
                            size = Size(size.width + spread * 2f, size.height + spread * 2f),
                            cornerRadius = CornerRadius(spread),
                        )
                    }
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
                Canvas(Modifier.fillMaxSize().alpha(RiffRedesignRadio.curtainAlpha)) {
                    val stripe = RiffRedesignRadio.curtainStripe.toPx()
                    var x = 0f
                    var toggle = false
                    while (x < size.width) {
                        drawRect(if (toggle) RiffRedesignRadio.curtainB else RiffRedesignRadio.curtainA, Offset(x, 0f), Size(stripe, size.height))
                        x += stripe
                        toggle = !toggle
                    }
                }
            } else {
                Box(Modifier.fillMaxSize().trackArtwork(track, requestPixels = 512))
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
                text = entry.subtitle,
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
            .riffClickable(focusShape = awningShape, role = Role.Button, label = "Find more live stations", onClick = onClick)
            .testTag("radio_shop"),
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
                text = "Find more live stations",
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
    val accent = LocalAccent.current
    val motion = LocalMotionPolicy.current
    val density = LocalDensity.current
    val clearance = LocalSidebarClearance.current
    val hostVolume = collectHostSlice(0.64f) { it.volume }
    val volume = state.volumeOverride ?: hostVolume
    val hostOutput = collectHostSlice("Speakers (this PC)") { snap ->
        snap.outputDevices.endpoints.firstOrNull { it.id == snap.outputDeviceId }?.name ?: "Speakers (this PC)"
    }
    val outputName = state.outputName ?: hostOutput

    var mode by remember(state.station.id, state.mode) { mutableStateOf(state.mode) }
    var moreOpen by remember { mutableStateOf(false) }
    var moreAnchor by remember { mutableStateOf<Rect?>(null) }
    var devicesOpen by remember { mutableStateOf(false) }
    var deviceAnchor by remember { mutableStateOf(Rect.Zero) }

    val look = remember(state.station.id) { mutableFloatStateOf(0f) }
    var held by remember { mutableStateOf(false) }
    val most = remember { mutableFloatStateOf(0f) }

    if (state.playing && mode == PlaybackMode.Listen && !motion.reduced && !held) {
        LaunchedEffect(state.station.id) {
            var last = withFrameNanos { it }
            var phase = 0f
            while (true) withFrameNanos { now ->
                phase = advanceDriftPhase(phase, now - last)
                last = now
                look.floatValue = sin(phase) * most.floatValue
            }
        }
    }

    val livePicture = rememberLivePicture(state.station.id, enabled = mode == PlaybackMode.Watch, playing = state.playing,
        maxHeight = RiffRedesignRadio.livePictureHeight)

    val roomTrack = remember(state.station, state.artworkUrl, owner) {
        state.station.card.song(owner).copy(artworkUrl = state.artworkUrl ?: state.station.large, isLive = true)
    }

    BoxWithConstraints(modifier.fillMaxSize().background(Color.Black).testTag("radio_room")) {
        val wide = maxWidth >= RiffRedesignRadio.wideBreakpoint
        val pictureW = if (mode == PlaybackMode.Watch) maxWidth else maxWidth * RiffRedesignRadio.roomDriftWidthFactor
        SideEffect {
            most.floatValue = with(density) { ((pictureW - maxWidth) / 2).toPx() }.coerceAtLeast(0f)
        }

        // Drifting full-bleed live picture (.room .pic).
        Box(
            Modifier
                .fillMaxSize()
                .testTag("radio_room_picture")
                .pointerInput(mode, state.station.id) {
                    detectHorizontalDragGestures(
                        onDragStart = { held = true },
                        onDragEnd = { held = false },
                        onDragCancel = { held = false },
                        onHorizontalDrag = { change, amount ->
                            change.consume()
                            look.floatValue = (look.floatValue + amount).coerceIn(-most.floatValue, most.floatValue)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .width(pictureW)
                    .fillMaxHeight()
                    .graphicsLayer {
                        translationX = if (mode == PlaybackMode.Listen) look.floatValue.coerceIn(-most.floatValue, most.floatValue) else 0f
                    }
                    .trackArtwork(roomTrack, requestPixels = 1024),
            )
            // Watch: the station's moving picture over its still, once the first frame is in.
            val frame = livePicture.frame.value
            if (mode == PlaybackMode.Watch && frame != null) {
                Image(frame, contentDescription = state.station.title, modifier = Modifier.fillMaxSize().testTag("radio_room_live_picture"),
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
                if (shouldGoLive(liveOffsetMs)) {
                    Spacer(Modifier.width(RiffRedesignRadio.roomNowGap))
                    RoundPillButton(
                        label = "Go live",
                        variant = RoundPillVariant.Pink,
                        onClick = { dispatch(DesktopCommand.SeekTo(0L)) },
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
                        .riffClickable(focusShape = CircleShape, role = Role.Button, label = if (state.playing) "Pause" else "Play") {
                            if (state.playing) dispatch(DesktopCommand.SetPlaying(false))
                            else dispatch(DesktopCommand.PlayTrack(roomTrack))
                        }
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
                    onClick = { mode = if (mode == PlaybackMode.Watch) PlaybackMode.Listen else PlaybackMode.Watch },
                    modifier = Modifier.testTag("radio_room_fullscreen"),
                )
            }

            // Listen / Watch pill (.lw).
            Spacer(Modifier.height(RiffRedesignRadio.roomLwTop))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ListenWatchPill(mode) { watch -> mode = if (watch) PlaybackMode.Watch else PlaybackMode.Listen }
            }

            // Output device + volume slider (.out).
            Spacer(Modifier.height(RiffRedesignRadio.roomOutTop))
            Row(
                Modifier.fillMaxWidth(),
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
                        .riffClickable(focusShape = devShape, role = Role.Button, label = "Output device: $outputName") {
                            dispatch(DesktopCommand.RefreshOutputDevices)
                            devicesOpen = !devicesOpen
                        }
                        .padding(start = RiffRedesignRadio.roomDevStartPad, end = RiffRedesignRadio.roomDevEndPad)
                        .testTag("radio_output_device"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignRadio.roomDevGap),
                ) {
                    RiffIcon(RiffIcons.Computer, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignRadio.roomDevIcon))
                    RiffText(outputName, style = RiffRedesignRadio.roomDevStyle, color = RiffColors.white, tracked = false, maxLines = 1)
                }

                // Volume slider (.out .vol).
                Row(
                    Modifier.weight(RiffRedesignShell.fullFraction),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffRedesignRadio.roomVolGap),
                ) {
                    RiffIcon(RiffIcons.VolumeDown, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignRadio.roomDevIcon))
                    RadioRoomVolumeSlider(
                        value = volume.coerceIn(0f, 1f),
                        onChange = { dispatch(DesktopCommand.SetVolume(it)) },
                        modifier = Modifier.weight(RiffRedesignShell.fullFraction),
                    )
                    RiffIcon(RiffIcons.Volume, tint = RiffColors.white, modifier = Modifier.size(RiffRedesignRadio.roomDevIcon))
                }
            }
        }

        if (devicesOpen) {
            OutputChooser(deviceAnchor, dispatch) { devicesOpen = false }
        }
    }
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

@Composable
private fun RadioRoomVolumeSlider(
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    val trackShape = RoundedCornerShape(RiffRedesignRadio.roomVolTrackCorner)
    val thumbShape = RoundedCornerShape(RiffRedesignRadio.roomVolThumbCorner)
    val thumbHalfW = RiffRedesignRadio.roomVolThumbWidth / 2
    val density = LocalDensity.current

    Box(
        modifier
            .height(RiffRedesignRadio.roomVolHitHeight)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset -> onChange((offset.x / widthPx).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    onChange((change.position.x / widthPx).coerceIn(0f, 1f))
                }
            }
            .semantics {
                contentDescription = "Volume ${(value * 100).roundToInt()}%"
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
            }
            .testTag("radio_volume"),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(RiffRedesignRadio.roomVolTrackHeight)
                .clip(trackShape)
                .background(RiffColors.white.copy(alpha = RiffRedesignRadio.roomVolTrackAlpha), trackShape),
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(value)
                    .background(RiffColors.white, trackShape),
            )
        }
        val thumbHalfPx = with(density) { thumbHalfW.toPx() }
        Box(
            Modifier
                .offset { IntOffset((widthPx * value - thumbHalfPx).roundToInt(), 0) }
                .size(RiffRedesignRadio.roomVolThumbWidth, RiffRedesignRadio.roomVolThumbHeight)
                .shadow(RiffRedesignRadio.roomVolThumbShadow, thumbShape)
                .clip(thumbShape)
                .background(RiffColors.white.copy(alpha = RiffRedesignRadio.roomVolThumbAlpha), thumbShape),
        )
    }
}

/** The deep-pink LIVE badge, shared by the room and the Theater. */
@Composable
internal fun LiveBadge(modifier: Modifier = Modifier, tag: String = "live_badge") {
    Row(
        modifier
            .clip(CircleShape)
            .background(Riff050.Radio.liveBadge)
            .padding(horizontal = Riff050.Radio.badgePadX, vertical = Riff050.Radio.badgePadY)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Riff050.Radio.badgeGap),
    ) {
        Box(Modifier.size(Riff050.Radio.badgeDot).clip(CircleShape).background(RiffColors.white))
        RiffText("LIVE", style = RiffText.subtitle.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = RiffColors.white)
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
                        onChoose(fraction >= RiffRedesignPodcasts.halfFraction)
                    },
                    onDragCancel = { dragging = false; fraction = chosen },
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

/** A small round glass button for the room and the Theater. */
@Composable
internal fun RoomButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(Riff050.Radio.roomButton)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = Riff050.Radio.buttonVeil))
            .riffClickable(role = Role.Button, label = label, hover = HoverKind.None, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        RiffIcon(RiffIcons.Back, tint = RiffColors.white, modifier = Modifier.size(Riff050.Radio.roomButtonGlyph))
    }
}
