package com.musicglass.personal

import android.content.Intent
import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs

/** Everything the room says and offers, over its picture. */
@Composable internal fun RoomControls(station: RadioStation, more: Boolean, kept: KeptRooms, playback: PlaybackGateway, playing: Boolean, trouble: Boolean, watch: Boolean, onFailureAction: (FailureAction) -> Unit, onNotice: (String) -> Unit,
    onBack: () -> Unit, onStep: (Int) -> Unit, onPlay: () -> Unit, onFull: () -> Unit, onEqualizer: () -> Unit) {
    val context = LocalContext.current
    var timer by remember { mutableStateOf(false) }; var menu by remember { mutableStateOf(false) }; var stats by remember { mutableStateOf(false) }
    if (timer) SleepTimerDialog(playback) { timer = false }
    if (stats) Edition.statsUi?.Panel(playback, onNotice) { stats = false }
    if (menu) PlayerSheet(station.title, station.id, playback, onNotice, { menu = false }, { menu = false; timer = true }, { menu = false; stats = true }, { menu = false; onEqualizer() })
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = RiffSpace.rowPad, vertical = RiffSpace.item), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            RoomButton(Icons.Rounded.KeyboardArrowDown, string(R.string.back_to_the_building), "room_back", ground = Color.Black.copy(alpha = .45f), size = RiffSpace.touch) { uiHaptic(); onBack() }
            ListenWatch(watch) { uiHaptic(HapticCue.Selection); PlaybackModes.choose(context, station = true, watching = it) }
            RoomButton(Icons.Rounded.MoreHoriz, string(R.string.more_station_options), "room_more", ground = Color.Black.copy(alpha = .45f), size = RiffSpace.touch) { uiHaptic(); menu = true }
        }
        Column(Modifier.align(Alignment.BottomCenter).widthIn(max = RiffRadio.roomWidest).fillMaxWidth().padding(horizontal = RiffRadio.edge).padding(bottom = RiffSpace.block)) {
            val sleep by remember(playback) { derivedStateOf { playback.state.sleepDeadlineMs } }
            val problem by remember(playback) { derivedStateOf { playback.state.let { Triple(it.notice, it.error, it.playback.failure) } } }
            Unfolding(sleep.takeIf { it > 0 }) { SleepTimerCountdown(it) { timer = true } }
            PlaybackProblem(problem.first, problem.second, problem.third, onFailureAction)
            val liveOffset by remember(playback) { derivedStateOf { playback.liveOffsetMs } }
            Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                Row(Modifier.padding(bottom = RiffSpace.item), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap)) {
                    Box(Modifier.size(RiffRadio.live).clip(CircleShape).background(if (trouble) PageColour.dim else RiffFullPlayer.liveBadge))
                    Text(when { trouble -> string(R.string.station_not_reached)
                        else -> listOfNotNull(if (station.listeners > 0) string(R.string.x_tuned_in, listenersShort(station.listeners)) else string(R.string.live), station.category.takeIf { it.isNotEmpty() }).joinToString(" · ") }, color = White, style = RiffArtist.small) }
                Text(station.title, color = White, style = RiffRadio.room, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                Text(station.channel, color = White.copy(alpha = .9f), style = RiffRadio.channel, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = RiffSpace.tight))
            }
            if (!trouble && shouldShowGoLive(liveOffset)) {
                Row(Modifier.padding(top = RiffSpace.item), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.rowGap)) {
                    Text(formatBehindLive(liveOffset), color = White, style = RiffFullPlayer.clock, modifier = Modifier.testTag("room_behind_live"))
                    GoLiveButton({ uiHaptic(); playback.seekToLive() })
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = RiffSpace.screenEdge), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                val mine = keeps(kept.rooms, station)
                if (station.handle.isNotEmpty()) RoomButton(if (mine) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, string(if (mine) R.string.take_out_of_your_rooms else R.string.keep_in_your_rooms), "room_keep", tint = if (mine) Pink else White) {
                    uiHaptic(HapticCue.Confirm); onNotice(string(if (kept.toggle(station)) R.string.kept_in_your_rooms else R.string.taken_out_of_your_rooms)) }
                else Spacer(Modifier.size(RiffRadio.round))
                RoomButton(Icons.Rounded.KeyboardArrowUp, string(R.string.room_above), "room_above", enabled = more) { uiHaptic(); onStep(-1) }
                RoomButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, string(if (playing) R.string.pause else R.string.play), "room_play", ground = White, tint = Color.Black, size = RiffRadio.play, iconSize = RiffRadio.playIcon) { uiHaptic(); onPlay() }
                RoomButton(Icons.Rounded.KeyboardArrowDown, string(R.string.room_below), "room_below", enabled = more) { uiHaptic(); onStep(1) }
                RoomButton(Icons.Rounded.Fullscreen, string(R.string.full_screen), "room_full") { uiHaptic(); onFull() }
            }
            Box(Modifier.padding(top = RiffSpace.rowGap)) { AudioOutputControls(null, null, onNotice) { playback.state.playing } }
        }
    }
}
@Composable internal fun RoomButton(icon: ImageVector, label: String, tag: String, ground: Color = White.copy(alpha = .17f), tint: Color = White, size: Dp = RiffRadio.round, iconSize: Dp = RiffRadio.icon, enabled: Boolean = true, onClick: () -> Unit) =
    Box(Modifier.size(size).clip(CircleShape).background(ground).clickable(enabled = enabled, role = Role.Button, onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) { Icon(icon, label, tint = tint.copy(alpha = if (enabled) 1f else .4f), modifier = Modifier.popsWith(icon).size(iconSize)) }

/** From here on the words need the place of the pictures. */
private const val LARGE_TEXT = 1.5f
internal const val LISTEN_WATCH_SCALE = 1.28f

/** Corner radius percent of the Listen/Watch pill: pure stadium/oval (50%) at rest and while lifted/dragged. */
internal fun listenWatchCornerPercent(pressProgress: Float, velocity: Float): Int = 50

/** Which mode a Listen/Watch drag settles on: past half switches, under half snaps back. */
internal fun listenWatchTarget(fraction: Float, dragged: Boolean, currentWatch: Boolean): Boolean =
    if (dragged) fraction >= .5f else currentWatch

/** Two equal-width tabs sized to the wider child, without expanding to fill the parent. */
@Composable private fun EqualHalvesRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val maxHalf = if (constraints.hasBoundedWidth) constraints.maxWidth / 2 else Constraints.Infinity
        val probe = Constraints(minWidth = 0, maxWidth = maxHalf, minHeight = constraints.minHeight, maxHeight = constraints.maxHeight)
        val firstPass = measurables.map { it.measure(probe) }
        val halfWidth = (firstPass.maxOfOrNull { it.width } ?: 0).coerceAtMost(maxHalf)
        val height = firstPass.maxOfOrNull { it.height } ?: 0
        val totalWidth = (halfWidth * firstPass.size).coerceIn(constraints.minWidth, constraints.maxWidth)
        layout(totalWidth, height) {
            firstPass.forEachIndexed { index, placeable ->
                val x = index * halfWidth + (halfWidth - placeable.width) / 2
                placeable.placeRelative(x, (height - placeable.height) / 2)
            }
        }
    }
}

/**
 * Listening or watching: for stations and for episodes (review 3.2, 4.5).
 * Draggable liquid glass pill: pops out on drag (scale 1.08 with Kyant's glass lens), follows the finger with a
 * spring, morphs its corner radius, switches when dragged past half, and snaps back on release. Android 11 and Solid
 * Controls use solid glass; TalkBack uses a plain two-tab toggle.
 */
@Composable internal fun ListenWatch(watch: Boolean, onChoose: (Boolean) -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val reduced = LocalMotionPolicy.current.reduced
    val solid = LocalGlassStyle.current.quality == GlassQuality.Solid || Build.VERSION.SDK_INT < 31
    val talkBack = remember(context) { context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true }
    val slop = LocalViewConfiguration.current.touchSlop
    val currentWatch by rememberUpdatedState(watch)
    val choose by rememberUpdatedState(onChoose)
    val scope = rememberCoroutineScope()

    var halfWidthPx by remember { mutableIntStateOf(0) }
    var pillHeightPx by remember { mutableIntStateOf(0) }
    val fallbackTravel = with(density) { RiffRadio.choice.toPx() }
    var dragged by remember { mutableStateOf(false) }
    val pulled = remember { floatArrayOf(0f) }
    var fraction by remember { mutableFloatStateOf(if (watch) 1f else 0f) }
    val motion = remember(scope, reduced, ltr, slop) {
        LiquidDrag(scope, fraction, pressedScale = if (reduced) 1f else LISTEN_WATCH_SCALE, reduced = reduced,
            onDragStopped = {
                pulled[0] = 0f
                val target = listenWatchTarget(fraction, dragged, currentWatch)
                val targetFraction = if (target) 1f else 0f
                val wasDragged = dragged
                dragged = false
                fraction = targetFraction
                updateValue(targetFraction)
                if (wasDragged && target != currentWatch) choose(target)
            },
            onDrag = { amount ->
                val travel = (if (halfWidthPx > 0) halfWidthPx.toFloat() else fallbackTravel).coerceAtLeast(1f)
                pulled[0] += amount.x
                if (!dragged && abs(pulled[0]) > slop) dragged = true
                if (dragged) {
                    val delta = amount.x / travel
                    fraction = (if (ltr) fraction + delta else fraction - delta).fastCoerceIn(0f, 1f)
                }
                dragged
            })
    }
    LaunchedEffect(motion) { snapshotFlow { fraction }.collectLatest { motion.updateValue(it) } }
    LaunchedEffect(motion, watch) {
        val target = if (watch) 1f else 0f
        if (!dragged && target != fraction) { fraction = target; motion.animateToValue(target) }
    }

    val style = LocalGlassStyle.current
    val bends = !solid && style.quality != GlassQuality.Frost
    val tabsLayer = rememberLayerBackdrop()
    val canvas = remember { CanvasProbe() }
    val thumbOffsetX = {
        val travel = if (halfWidthPx > 0) halfWidthPx.toFloat() else fallbackTravel
        if (ltr) lerp(0f, travel, motion.value) else lerp(0f, -travel, motion.value)
    }
    val glowModifier = Modifier.drawWithContent {
        val p = motion.pressProgress
        if (p > 0f && halfWidthPx > 0) {
            drawRect(White.copy(alpha = .08f * p), blendMode = BlendMode.Plus)
            val cx = (thumbOffsetX() + halfWidthPx / 2f).coerceIn(0f, size.width)
            val light = White.copy(alpha = .15f * p)
            drawRect(Brush.radialGradient(0f to light, .5f to light, 1f to Color.Transparent,
                center = Offset(cx, size.height / 2f), radius = size.minDimension * 1.5f), blendMode = BlendMode.Plus)
        }
        drawContent()
    }
    val trackSurface = if (solid) Modifier.clip(CircleShape).background(Color.Black, CircleShape).border(KyantProof.edge, White.copy(alpha = .72f), CircleShape)
        else Modifier.clip(CircleShape).background(Color.Black.copy(alpha = .56f), CircleShape).border(KyantProof.edge, White.copy(alpha = .18f), CircleShape)

    Box(Modifier.testTag("listen_watch_pill").then(if (talkBack) Modifier else motion.modifier), contentAlignment = Alignment.CenterStart) {
        // Outer stadium pill stays fixed in size on press; only the inner pill expands beyond its bounds.
        Box(Modifier.then(trackSurface).then(glowModifier).padding(RiffLiquidTabs.pillInset)) {
            EqualHalvesRow(Modifier.onSizeChanged { halfWidthPx = it.width / 2; pillHeightPx = it.height }) {
                @Composable fun half(on: Boolean, label: Int, icon: ImageVector, tag: String, value: Boolean) {
                    val ink = if (solid && on) Pink else White
                    Row(Modifier.widthIn(min = RiffRadio.choice).heightIn(min = RiffRadio.top).clip(CircleShape)
                        .selectable(on, role = Role.Tab) { if (!dragged) choose(value) }
                        .padding(horizontal = RiffSpace.rowPad).testTag(tag),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap, Alignment.CenterHorizontally)) {
                        if (LocalDensity.current.fontScale < LARGE_TEXT) Icon(icon, null, tint = ink, modifier = Modifier.size(RiffRadio.choiceIcon))
                        Text(string(label), color = ink, style = RiffArtist.title, maxLines = 1)
                    }
                }
                half(!watch, R.string.listen, Icons.Rounded.Headphones, "mode_listen", false)
                half(watch, R.string.watch, Icons.Rounded.Visibility, "mode_watch", true)
            }
        }
        // Solid fallback inner pill lives outside the clipped outer track so it also expands beyond the outer boundary on press.
        if (solid && halfWidthPx > 0 && pillHeightPx > 0) {
            Box(Modifier.clearAndSetSemantics {}.padding(RiffLiquidTabs.pillInset).layout { measurable, _ ->
                val placeable = measurable.measure(Constraints.fixed(halfWidthPx, pillHeightPx))
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }.graphicsLayer {
                translationX = thumbOffsetX(); scaleX = motion.scaleX; scaleY = motion.scaleY
                shape = CircleShape; clip = true
            }.background(White.copy(alpha = .18f), CircleShape).border(KyantProof.edge, Pink.copy(alpha = .65f), CircleShape))
        }
        // Hidden pink magnified copy recorded into tabsLayer, identical to KyantLiquidTabBar's active-tab tinting architecture.
        if (!solid && halfWidthPx > 0 && pillHeightPx > 0) {
            Box(Modifier.clearAndSetSemantics {}.alpha(0f).layerBackdrop(tabsLayer).clip(CircleShape)
                .background(Color.Black.copy(alpha = .78f), CircleShape).then(glowModifier).padding(RiffLiquidTabs.pillInset)) {
                EqualHalvesRow {
                    @Composable fun pinkHalf(label: Int, icon: ImageVector) {
                        Row(Modifier.widthIn(min = RiffRadio.choice).heightIn(min = RiffRadio.top)
                            .graphicsLayer { val s = lerp(1f, RiffLiquidTabs.MAGNIFY, motion.pressProgress); scaleX = s; scaleY = s }
                            .padding(horizontal = RiffSpace.rowPad),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap, Alignment.CenterHorizontally)) {
                            if (LocalDensity.current.fontScale < LARGE_TEXT) Icon(icon, null, tint = Pink, modifier = Modifier.size(RiffRadio.choiceIcon))
                            Text(string(label), color = Pink, style = RiffArtist.title, maxLines = 1)
                        }
                    }
                    pinkHalf(R.string.listen, Icons.Rounded.Headphones)
                    pinkHalf(R.string.watch, Icons.Rounded.Visibility)
                }
            }
            // Frosted translucent stadium pill at rest that pops out into Kyant liquid glass on press/drag.
            Box(Modifier.clearAndSetSemantics {}.padding(RiffLiquidTabs.pillInset).layout { measurable, _ ->
                val placeable = measurable.measure(Constraints.fixed(halfWidthPx, pillHeightPx))
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }.graphicsLayer {
                translationX = thumbOffsetX()
            }.probeCanvas(canvas).drawBackdrop(
                backdrop = tabsLayer,
                shape = { CircleShape },
                effects = {
                    val p = motion.pressProgress
                    if (bends && p > 0.001f) lens(RiffLiquidTabs.lensHeight.toPx() * p, RiffLiquidTabs.lensAmount.toPx() * p, chromaticAberration = true)
                },
                highlight = { canvas.highlight(Highlight.Default.copy(alpha = lerp(.35f, 1f, motion.pressProgress))) },
                shadow = { Shadow(radius = RiffLiquidSwitch.shadow, color = Color.Black.copy(alpha = .18f * motion.pressProgress)) },
                innerShadow = { val p = motion.pressProgress; InnerShadow(radius = RiffLiquidTabs.innerShadow * p, alpha = p) },
                layerBlock = {
                    scaleX = motion.scaleX
                    scaleY = motion.scaleY
                },
                onDrawSurface = {
                    val p = motion.pressProgress
                    val (_, sheen) = bottomPillSurfaceAlphas(p)
                    drawRect(White.copy(alpha = sheen))
                    drawRect(Color.Black.copy(alpha = .03f * p))
                }
            ))
        }
    }
}

/** What the player offers for a station or an episode in its overflow sheet (volume and output live on the player itself). */
@Composable internal fun PlayerSheet(title: String, id: String, playback: PlaybackGateway, onNotice: (String) -> Unit, onClose: () -> Unit, onTimer: () -> Unit, onStats: () -> Unit, onEqualizer: () -> Unit, more: @Composable () -> Unit = { }) {
    val context = LocalContext.current
    GlassSheet(onClose) { Column(Modifier.verticalScroll(rememberScrollState()).testTag("station_options")) {
        SongActionItem("Sleep timer") { uiHaptic(); onTimer() }
        SongActionItem("Equalizer") { uiHaptic(); onEqualizer() }
        more()
        SongActionItem("Share") { uiHaptic(); onClose(); context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, title + "\n" + WATCH_LINK + id), string(R.string.share))) }
        if (Edition.statsUi != null) SongActionItem("Stats for nerds") { uiHaptic(); onStats() }
        Spacer(Modifier.height(RiffSpace.block))
    } }
}
private const val WATCH_LINK = "https://www.youtube.com/watch?v="

/** Keeps the screen on while a picture plays, and only then. */
@Composable internal fun KeepScreenOn(on: Boolean) { val view = LocalView.current; DisposableEffect(view, on) { view.keepScreenOn = on; onDispose { view.keepScreenOn = false } } }
/** Nobody sees a picture with the app in the background: [PlaybackModes] hears of it here. */
@Composable internal fun PictureSeen() { val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) { val watcher = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) PlaybackModes.seen = true else if (event == Lifecycle.Event.ON_STOP) PlaybackModes.seen = false }
        owner.lifecycle.addObserver(watcher); onDispose { owner.lifecycle.removeObserver(watcher); PlaybackModes.seen = false } } }
