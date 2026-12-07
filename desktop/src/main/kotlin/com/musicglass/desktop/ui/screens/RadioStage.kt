package com.musicglass.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.musicglass.data.PageState
import com.musicglass.data.RadioRoomRecord
import com.musicglass.data.Scopes
import java.time.LocalTime
import kotlin.math.roundToInt

/**
 * 0.50.0 Phase 7.1 (T7.1), ported from the phone's `RadioPage.kt`, `RadioBuilding.kt`, `RadioRoom.kt` and
 * `RadioRooms.kt`.
 *
 * The page is the building first: a sky that follows the clock, the roofs, and one floor at a time as a wall of lit and
 * dark windows. The floor pills are the page's own way down: choosing one loads that floor's stations, exactly as the
 * catalogue chips do, and the catalogue follows under the building so nothing the old page offered is lost. A window
 * opens a room, whose drifting picture, Listen/Watch pill, LIVE badge and Go live button are the phone's.
 */
@Composable internal fun RadioStage(feed: PageState<ProviderHomeSection>, category: String, dispatch: HostCommandSink, modifier: Modifier = Modifier) {
    val chips = radioCategories
    val selected = chips.indexOf(category).coerceAtLeast(0)
    val owner = collectHostSlice(Scopes.GUEST) { it.accountToken?.scope ?: Scopes.GUEST }
    val rooms = collectHostSlice(emptyList<RadioRoomRecord>()) { it.radioRooms }
    val hour = remember { LocalTime.now().hour }
    val cards = remember(feed) { (feed as? PageState.Ready)?.items.orEmpty().flatMap { it.cards } }
    val answers = remember(cards, category) { radioAnswers(cards, category) }
    val floors = remember(answers, rooms) { radioFloors(answers, rooms, YOUR_ROOMS) }
    var floor by remember(category) {
        mutableStateOf(category.takeIf { it in radioFloorOrder } ?: floors.firstOrNull { it.name != YOUR_ROOMS }?.name ?: LOFI)
    }
    var room by remember { mutableStateOf<RadioStation?>(null) }
    val playing = collectHostSlice(RadioPlaying(false, "", false)) {
        RadioPlaying(it.isPlaying, it.currentTrack.id.removePrefix("youtube:"), it.currentTrack.isLive)
    }
    val kept = remember(rooms) { rooms.mapTo(HashSet<String>()) { it.handle } }

    fun keep(station: RadioStation) {
        if (station.id in kept) dispatch(DesktopCommand.RemoveRadioRoom(station.id)) else dispatch(DesktopCommand.KeepRadioRoom(station))
    }

    Column(modifier.fillMaxSize()) {
        RadioBuilding(sky = radioSky(hour), floors = floors, floor = floor, kept = kept,
            playingId = playing.id.takeIf { playing.live },
            onFloor = { name ->
                floor = name
                if (name != YOUR_ROOMS) dispatch(DesktopCommand.LoadPublicFeed(false, name))
            }, onOpen = { station -> room = station }, onKeep = ::keep)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            CatalogPage(title = "Radio", subtitle = "Live now on YouTube", chips = chips, selected = selected,
                onChip = { index -> dispatch(DesktopCommand.LoadPublicFeed(false, chips[index])) },
                feed = feed, dispatch = dispatch, retry = DesktopCommand.LoadPublicFeed(false, category),
                endLink = "Find more live stations",
                onEndLink = {
                    dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search))
                    dispatch(DesktopCommand.SubmitSearch("live music"))
                }, modifier = Modifier.fillMaxSize(), owner = owner, empty = CatalogEmpty("stations", "Search live music",
                    "Try another category, or search for live music."), onAir = true)
        }
    }
    room?.let { station ->
        RadioRoom(station = station, kept = station.id in kept,
            playing = playing.id == station.id && playing.playing,
            liveOffsetMs = 0L,
            onClose = { room = null }, onKeep = { keep(station) }, dispatch = dispatch, owner = owner)
    }
}

/** What the room needs to know about the player, collected narrowly so a position tick does not recompose the page. */
private data class RadioPlaying(val playing: Boolean, val id: String, val live: Boolean)

/** The building's own name for the top floor. */
internal const val YOUR_ROOMS = "Your rooms"

/** The sky over the building, and the one floor the pills choose, as a wall of lit and dark windows. */
@Composable private fun RadioBuilding(sky: RadioSky, floors: List<RadioFloor>, floor: String, kept: Set<String>, playingId: String?,
    onFloor: (String) -> Unit, onOpen: (RadioStation) -> Unit, onKeep: (RadioStation) -> Unit) {
    val wall = when (sky) { RadioSky.Night -> Riff050.Radio.wallNight; RadioSky.Dusk -> Riff050.Radio.wallDusk; RadioSky.Day -> Riff050.Radio.wallDay }
    val shown = floors.firstOrNull { it.name == floor } ?: floors.firstOrNull { it.name != YOUR_ROOMS }
    val yours = floors.firstOrNull { it.name == YOUR_ROOMS }
    val names = listOf(YOUR_ROOMS) + radioFloorOrder.filter { name -> floors.any { it.name == name } }
    Column(Modifier.fillMaxWidth().height(RADIO_BUILDING_HEIGHT).background(wall).testTag("radio_building")) {
        Box(Modifier.fillMaxWidth().height(RADIO_SKY_HEIGHT)) {
            SkyCanvas(sky)
            Column(Modifier.fillMaxSize().padding(start = RiffSpace.screenEdge, end = RiffSpace.screenEdge, top = RiffSpace.section)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        RiffText("Radio", style = RiffPage.title, color = RiffColors.white)
                        val line = when {
                            shown == null -> "Looking for stations"
                            shown.stations.isEmpty() -> "Nothing on air"
                            else -> counted(shown.stations.size, "station") + " on air"
                        }
                        RiffText(line, style = RiffText.subtitle, color = RiffColors.white.copy(alpha = RiffOpacity.nearOpaque))
                    }
                    val count = yours?.stations?.size ?: 0
                    RiffChip(if (count > 0) "$YOUR_ROOMS · $count" else YOUR_ROOMS, floor == YOUR_ROOMS, { onFloor(YOUR_ROOMS) })
                }
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .padding(horizontal = RiffSpace.screenEdge, vertical = RiffSpace.item).testTag("radio_floor_pills"),
            horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
            names.forEach { name ->
                val count = floors.firstOrNull { it.name == name }?.stations?.size ?: 0
                RiffChip(if (count > 0) "$name · $count" else name, name == floor, { onFloor(name) })
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = RiffSpace.screenEdge)) {
            when {
                shown == null -> RiffText("Looking for stations", color = RiffColors.muted, style = RiffText.subtitle)
                shown.stations.isEmpty() && shown.dark.isEmpty() -> RiffText(
                    "Nothing on air on this floor. Try another floor, or search live music.", color = RiffColors.muted, maxLines = 2)
                else -> Row(Modifier.fillMaxSize().horizontalScroll(rememberScrollState()).testTag("radio_windows"),
                    horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                    shown.stations.forEach { station ->
                        RadioWindow(station, station.id == playingId, station.id in kept, onOpen = { onOpen(station) }, onKeep = { onKeep(station) })
                    }
                    shown.dark.forEach { dark -> DarkWindowCell(dark) }
                }
            }
        }
    }
}

/** The sky: its gradient, stars at night and dusk, the sun or moon, the roofs and one breathing lamp. */
@Composable private fun SkyCanvas(sky: RadioSky) {
    val motion = LocalMotionPolicy.current
    val top = when (sky) { RadioSky.Night -> Riff050.Radio.skyTopNight; RadioSky.Dusk -> Riff050.Radio.skyTopDusk; RadioSky.Day -> Riff050.Radio.skyTopDay }
    val middle = when (sky) { RadioSky.Night -> Riff050.Radio.skyMidNight; RadioSky.Dusk -> Riff050.Radio.skyMidDusk; RadioSky.Day -> Riff050.Radio.skyMidDay }
    val low = when (sky) { RadioSky.Night -> Riff050.Radio.skyLowNight; RadioSky.Dusk -> Riff050.Radio.skyLowDusk; RadioSky.Day -> Riff050.Radio.skyLowDay }
    val lamp = if (motion.reduced) 1f else {
        val value = remember { Animatable(1f) }
        LaunchedEffect(Unit) { while (true) { value.animateTo(.25f, tween(1400)); value.animateTo(1f, tween(1400)) } } // motion: loop
        value.value
    }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(0f to top, .58f to middle, 1f to low))
        if (sky != RadioSky.Day) {
            var y = 18f; var row = 0
            while (y < size.height * .78f) {
                var x = 12f + (row % 3) * 37f
                while (x < size.width) {
                    drawCircle(Color.White.copy(alpha = if (sky == RadioSky.Night) Riff050.Radio.starNight else Riff050.Radio.starDusk),
                        1.1f, Offset(x.dp.toPx(), y.dp.toPx()))
                    x += 97f + (row % 2) * 34f
                }
                y += 61f; row++
            }
        }
        val moon = Riff050.Radio.moonSize.toPx()
        val at = Offset(size.width - Riff050.Radio.moonRight.toPx(), Riff050.Radio.moonTop.toPx())
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = Riff050.Radio.moonHalo), Color.Transparent), at, moon * 2.6f), moon * 2.6f, at)
        drawCircle(if (sky == RadioSky.Dusk) Riff050.Radio.moonDusk else Riff050.Radio.moon, moon, at)
        val roof = Path().apply {
            val high = size.height * .82f
            moveTo(0f, size.height); lineTo(0f, high)
            lineTo(size.width * .06f, high); lineTo(size.width * .06f, high - Riff050.Radio.roofStep.toPx())
            lineTo(size.width * .12f, high - Riff050.Radio.roofStep.toPx()); lineTo(size.width * .12f, high - Riff050.Radio.roofLow.toPx())
            lineTo(size.width * .21f, high - Riff050.Radio.roofLow.toPx()); lineTo(size.width * .23f, high - Riff050.Radio.roofMid.toPx())
            lineTo(size.width * .27f, high - Riff050.Radio.roofHigh.toPx()); lineTo(size.width * .31f, high - Riff050.Radio.roofMid.toPx())
            lineTo(size.width * .33f, high - Riff050.Radio.roofLow.toPx()); lineTo(size.width * .47f, high - Riff050.Radio.roofLow.toPx())
            lineTo(size.width * .47f, high - Riff050.Radio.roofTall.toPx()); lineTo(size.width * .62f, high - Riff050.Radio.roofTall.toPx())
            lineTo(size.width * .62f, high - Riff050.Radio.roofSmall.toPx()); lineTo(size.width * .72f, high - Riff050.Radio.roofSmall.toPx())
            lineTo(size.width * .74f, high - Riff050.Radio.roofWide.toPx()); lineTo(size.width * .86f, high - Riff050.Radio.roofWide.toPx())
            lineTo(size.width * .86f, high - Riff050.Radio.roofEdge.toPx()); lineTo(size.width, high - Riff050.Radio.roofEdge.toPx())
            lineTo(size.width, size.height); close()
        }
        drawPath(roof, Riff050.Radio.roof.copy(alpha = Riff050.Radio.roofVeil))
        drawCircle(Riff050.Radio.lamp.copy(alpha = Riff050.Radio.lampGlow * lamp), Riff050.Radio.lampDot.toPx(),
            Offset(size.width * .61f, size.height * .82f - Riff050.Radio.lampLift.toPx()))
    }
}

/** One lit window: the station's live picture, dimmed by how few are listening, with its name and its heart. */
@Composable private fun RadioWindow(station: RadioStation, playing: Boolean, kept: Boolean, onOpen: () -> Unit, onKeep: () -> Unit) {
    val density = LocalDensity.current
    val pixels = remember(density.density) { artworkRequestPixels(with(density) { RADIO_WINDOW_WIDTH.toPx() }) }
    val dim = windowDim(station.listeners)
    Column(Modifier.width(RADIO_WINDOW_WIDTH).testTag("radio_window").semantics { contentDescription = station.title }) {
        Box(Modifier.fillMaxWidth().height(RADIO_WINDOW_HEIGHT).clip(RoundedCornerShape(RiffRadius.artwork))
            .background(RiffColors.white.copy(alpha = RiffOpacity.faint))
            .riffClickable(role = Role.Button, label = station.title, onClick = onOpen)) {
            Box(Modifier.matchParentSize().trackArtwork(station.card.song(), pixels))
            Box(Modifier.matchParentSize().background(Riff050.Radio.windowVeil.copy(alpha = dim)))
            Box(Modifier.fillMaxWidth().height(Riff050.Radio.windowRule).align(Alignment.TopCenter).offset(y = RADIO_WINDOW_HEIGHT * .34f)
                .background(Riff050.Radio.windowLine.copy(alpha = Riff050.Radio.ruleVeil)))
            if (playing) Box(Modifier.matchParentSize().background(LocalAccent.current.copy(alpha = Riff050.Radio.playingWash)))
            if (station.listeners > 0) Box(Modifier.align(Alignment.BottomStart).padding(RiffSpace.tight)
                .clip(RoundedCornerShape(RiffHome.liveCorner)).background(Color.Black.copy(alpha = Riff050.Radio.listenersVeil))
                .padding(horizontal = RiffHome.livePadX, vertical = RiffHome.livePadY)) {
                RiffText(listenersShort(station.listeners) + " listening",
                    style = RiffText.subtitle.copy(fontSize = RiffHome.liveSize), color = RiffColors.white)
            }
            Box(Modifier.align(Alignment.TopEnd).padding(RiffSpace.tight).size(Riff050.Radio.keepButton).clip(CircleShape)
                .background(Color.Black.copy(alpha = Riff050.Radio.keepVeil)).testTag("radio_keep:${station.title}")
                .riffClickable(role = Role.Button, label = if (kept) "Remove from your rooms" else "Keep this room",
                    hover = HoverKind.None, onClick = onKeep),
                contentAlignment = Alignment.Center) {
                RiffIcon(if (kept) RiffIcons.likeFilled else RiffIcons.like,
                    tint = if (kept) LocalAccent.current else RiffColors.white, modifier = Modifier.size(Riff050.Radio.keepGlyph))
            }
        }
        RiffText(station.title, style = RiffText.rowTitle, color = if (playing) LocalAccent.current else RiffColors.white,
            maxLines = 1, modifier = Modifier.padding(top = RiffSpace.tight))
        RiffText(station.channel, style = RiffText.subtitle, color = RiffColors.muted, maxLines = 1)
    }
}

/** A channel of the list that is not on air: curtains drawn. */
@Composable private fun DarkWindowCell(dark: DarkWindow) {
    Column(Modifier.width(RADIO_WINDOW_WIDTH).testTag("radio_dark")) {
        Box(Modifier.fillMaxWidth().height(RADIO_WINDOW_HEIGHT).clip(RoundedCornerShape(RiffRadius.artwork)).background(Riff050.Radio.darkCell)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(.2f).background(Riff050.Radio.curtain))
            Box(Modifier.fillMaxHeight().fillMaxWidth(.2f).align(Alignment.CenterEnd).background(Riff050.Radio.curtain))
            Box(Modifier.fillMaxWidth().height(Riff050.Radio.windowRule).align(Alignment.TopCenter).offset(y = RADIO_WINDOW_HEIGHT * .34f)
                .background(Riff050.Radio.windowLine.copy(alpha = Riff050.Radio.ruleVeil)))
        }
        RiffText(dark.name, style = RiffText.rowTitle, color = RiffColors.muted, maxLines = 1, modifier = Modifier.padding(top = RiffSpace.tight))
        RiffText("Off air", style = RiffText.subtitle, color = RiffColors.muted.copy(alpha = RiffOpacity.secondary))
    }
}

/**
 * A station's room: its live picture fills the pane and drifts from side to side while listening (`DRIFT_SPEED`
 * 0.0425 rad/s); Watch shows the whole 16:9 picture. The Listen/Watch pill is dragged to choose, and the player's
 * output and volume sit under it. A station more than 30 s behind its live edge offers `Go live` beside its deep-pink
 * LIVE badge.
 */
@Composable private fun RadioRoom(station: RadioStation, kept: Boolean, playing: Boolean, liveOffsetMs: Long, onClose: () -> Unit,
    onKeep: () -> Unit, dispatch: HostCommandSink, owner: String) {
    val motion = LocalMotionPolicy.current
    val density = LocalDensity.current
    val volume = collectHostSlice(0.8f) { it.volume }
    val output = collectHostSlice("This computer") { snap ->
        snap.outputDevices.endpoints.firstOrNull { it.id == snap.outputDeviceId }?.name ?: "This computer"
    }
    var mode by remember(station.id) { mutableStateOf(PlaybackMode.Listen) }
    val look = remember { mutableFloatStateOf(0f) }
    var held by remember { mutableStateOf(false) }
    val most = remember { mutableFloatStateOf(0f) }
    val pixels = remember(density.density) { artworkRequestPixels(with(density) { Riff050.Radio.roomPixels.toPx() }) }
    // The phone's drift: a slow sine, held still under a pointer and never under reduced motion.
    if (playing && mode == PlaybackMode.Listen && !motion.reduced && !held) LaunchedEffect(station.id) {
        var last = withFrameNanos { it }; var phase = 0f
        while (true) withFrameNanos { now ->
            phase = advanceDriftPhase(phase, now - last); last = now
            look.floatValue = kotlin.math.sin(phase) * most.floatValue
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = Riff050.Radio.roomVeil)).blockInputBehind().testTag("radio_room")) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(RiffSpace.section)) {
            val pictureHeight = (maxHeight - Riff050.Radio.roomChrome).coerceAtLeast(Riff050.Radio.roomLeast)
            val watchWidth = (pictureHeight * 16f / 9f).coerceAtMost(maxWidth)
            val pictureWidth = if (mode == PlaybackMode.Watch) watchWidth else maxWidth * 1.25f
            SideEffect { most.floatValue = with(density) { ((pictureWidth - maxWidth) / 2).toPx() }.coerceAtLeast(0f) }
            Box(Modifier.fillMaxWidth().height(pictureHeight).clip(RoundedCornerShape(RiffRadius.card)).background(Color.Black)
                .testTag("radio_room_picture")
                .pointerInput(mode, station.id) {
                    detectHorizontalDragGestures(onDragStart = { held = true }, onDragEnd = { held = false }, onDragCancel = { held = false },
                        onHorizontalDrag = { change, amount -> change.consume(); look.floatValue = (look.floatValue + amount).coerceIn(-most.floatValue, most.floatValue) })
                }) {
                Box(Modifier.align(Alignment.Center).size(pictureWidth, pictureHeight).graphicsLayer {
                    translationX = look.floatValue.coerceIn(-most.floatValue, most.floatValue)
                }) {
                    Box(Modifier.matchParentSize().trackArtwork(station.card.song(), pixels))
                    Box(Modifier.matchParentSize().background(
                        Brush.verticalGradient(listOf(Color.Black.copy(alpha = Riff050.Radio.pictureTop), Color.Transparent, Color.Black.copy(alpha = Riff050.Radio.pictureBottom)))))
                }
            }
            Row(Modifier.align(Alignment.TopStart).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                RoomButton("Close the room", onClose)
                Column(Modifier.weight(1f)) {
                    RiffText(station.title, style = RiffText.sectionHeading, color = RiffColors.white, maxLines = 1)
                    RiffText(station.channel + " · " + (if (station.listeners > 0) listenersShort(station.listeners) + " listening" else "Live"),
                        style = RiffText.subtitle, color = RiffColors.white.copy(alpha = RiffOpacity.secondary), maxLines = 1)
                }
                LiveBadge()
                if (shouldGoLive(liveOffsetMs)) {
                    RiffButton("Go live", { dispatch(DesktopCommand.SeekTo(0L)) }, emphasis = ButtonEmphasis.Primary,
                        modifier = Modifier.testTag("radio_go_live"))
                }
                RiffButton(if (kept) "In your rooms" else "Keep room", onKeep,
                    emphasis = if (kept) ButtonEmphasis.Quiet else ButtonEmphasis.Secondary)
            }
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(RiffSpace.item)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(RiffSpace.block)) {
                    ListenWatchPill(mode) { watch -> mode = if (watch) PlaybackMode.Watch else PlaybackMode.Listen }
                    Box(Modifier.size(RiffDesktop.transportPrimary).clip(CircleShape).background(RiffColors.white)
                        .riffClickable(role = Role.Button, label = if (playing) "Pause" else "Play", hover = HoverKind.None, onClick = {
                            if (playing) dispatch(DesktopCommand.SetPlaying(false)) else dispatch(DesktopCommand.PlayTrack(station.card.song(owner)))
                        }), contentAlignment = Alignment.Center) {
                        RiffIcon(if (playing) RiffIcons.Pause else RiffIcons.Play, tint = RiffColors.ink, modifier = Modifier.size(Riff050.Radio.playGlyph))
                    }
                    Column(Modifier.weight(1f)) {
                        RiffText("Playing on " + output, style = RiffText.subtitle,
                            color = RiffColors.white.copy(alpha = RiffOpacity.secondary), maxLines = 1)
                        RiffSlider(label = "Volume", value = volume, range = 0f..1f,
                            onChange = { dispatch(DesktopCommand.SetVolume(it)) },
                            modifier = Modifier.widthIn(max = Riff050.Radio.volumeMax).testTag("radio_volume"),
                            step = .01f, valueText = { "${(it * 100).roundToInt()}%" })
                    }
                    RiffText(if (mode == PlaybackMode.Watch) "Watching" else "Listening", style = RiffText.subtitle,
                        color = RiffColors.white.copy(alpha = RiffOpacity.secondary))
                }
            }
        }
    }
}

/** The deep-pink LIVE badge, shared by the room and the Theater. */
@Composable internal fun LiveBadge(modifier: Modifier = Modifier, tag: String = "live_badge") {
    Row(modifier.clip(CircleShape).background(Riff050.Radio.liveBadge)
        .padding(horizontal = Riff050.Radio.badgePadX, vertical = Riff050.Radio.badgePadY).testTag(tag),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Riff050.Radio.badgeGap)) {
        Box(Modifier.size(Riff050.Radio.badgeDot).clip(CircleShape).background(RiffColors.white))
        RiffText("LIVE", style = RiffText.subtitle.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = RiffColors.white)
    }
}

/**
 * The draggable Kyant liquid-glass `Listen / Watch` pill: a white lens follows the pointer sideways and settles on
 * whichever half was nearer when it lets go. A click toggles the mode, so watching is never pointer-drag-only.
 */
@Composable private fun ListenWatchPill(mode: PlaybackMode, onChoose: (Boolean) -> Unit) {
    val capsule = RoundedCornerShape(50)
    val chosen = if (mode == PlaybackMode.Watch) 1f else 0f
    var width by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(chosen) }
    val settled by animateFloatAsState(chosen, spring(stiffness = 900f), label = "listen watch") // motion: gesture
    LaunchedEffect(chosen) { fraction = chosen }
    val lens = if (dragging) fraction else settled
    Box(Modifier.width(Riff050.Radio.pillWidth).height(Riff050.Radio.pillHeight).riffGlass(RiffGlassRole.Pill, capsule).testTag("listen_watch_pill")
        .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
        .pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragStart = { dragging = true },
                onDragEnd = {
                    dragging = false
                    fraction = if (fraction >= .5f) 1f else 0f
                    onChoose(fraction >= .5f)
                },
                onDragCancel = { dragging = false; fraction = chosen },
                onHorizontalDrag = { change, amount ->
                    change.consume()
                    fraction = (fraction + amount / width).coerceIn(0f, 1f)
                },
            )
        }
        .riffClickable(role = Role.Button, label = if (mode == PlaybackMode.Watch) "Watch" else "Listen",
            hover = HoverKind.None, onClick = { onChoose(mode != PlaybackMode.Watch) })) {
        Box(Modifier.fillMaxSize().padding(Riff050.Radio.pillInset)) {
            Box(Modifier.offset { IntOffset((width * .5f * lens).roundToInt(), 0) }
                .fillMaxHeight().fillMaxWidth(.5f)
                .background(RiffColors.white.copy(alpha = RiffOpacity.nearOpaque), capsule))
            Row(Modifier.fillMaxSize()) {
                listOf("Listen", "Watch").forEachIndexed { index, label ->
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        RiffText(label, style = RiffText.rowTitle,
                            color = if (index == (if (mode == PlaybackMode.Watch) 1 else 0)) RiffColors.ink
                            else RiffColors.white.copy(alpha = RiffOpacity.secondary))
                    }
                }
            }
        }
    }
}

/** A small round glass button for the room and the Theater. */
@Composable internal fun RoomButton(label: String, onClick: () -> Unit) {
    Box(Modifier.size(Riff050.Radio.roomButton).clip(CircleShape).background(Color.Black.copy(alpha = Riff050.Radio.buttonVeil))
        .riffClickable(role = Role.Button, label = label, hover = HoverKind.None, onClick = onClick), contentAlignment = Alignment.Center) {
        RiffIcon(RiffIcons.Back, tint = RiffColors.white, modifier = Modifier.size(Riff050.Radio.roomButtonGlyph))
    }
}

private val RADIO_BUILDING_HEIGHT = Riff050.Radio.buildingHeight
private val RADIO_SKY_HEIGHT = Riff050.Radio.skyHeight
private val RADIO_WINDOW_WIDTH = Riff050.Radio.windowWidth
private val RADIO_WINDOW_HEIGHT = Riff050.Radio.windowHeight
