package com.musicglass.personal

import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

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
            if (sleep > 0) SleepTimerCountdown(sleep) { timer = true }
            PlaybackProblem(problem.first, problem.second, problem.third, onFailureAction)
            Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                Row(Modifier.padding(bottom = RiffSpace.item), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap)) {
                    Box(Modifier.size(RiffRadio.live).clip(CircleShape).background(if (trouble) PageColour.dim else Pink))
                    Text(when { trouble -> string(R.string.station_not_reached)
                        else -> listOfNotNull(if (station.listeners > 0) string(R.string.x_tuned_in, listenersShort(station.listeners)) else string(R.string.live), station.category.takeIf { it.isNotEmpty() }).joinToString(" · ") }, color = White, style = RiffArtist.small) }
                Text(station.title, color = White, style = RiffRadio.room, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                Text(station.channel, color = White.copy(alpha = .9f), style = RiffRadio.channel, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = RiffSpace.tight))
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
        }
    }
}
@Composable internal fun RoomButton(icon: ImageVector, label: String, tag: String, ground: Color = White.copy(alpha = .17f), tint: Color = White, size: Dp = RiffRadio.round, iconSize: Dp = RiffRadio.icon, enabled: Boolean = true, onClick: () -> Unit) =
    Box(Modifier.size(size).clip(CircleShape).background(ground).clickable(enabled = enabled, role = Role.Button, onClick = onClick).testTag(tag), contentAlignment = Alignment.Center) { Icon(icon, label, tint = tint.copy(alpha = if (enabled) 1f else .4f), modifier = Modifier.size(iconSize)) }

/** From here on the words need the place of the pictures. */
private const val LARGE_TEXT = 1.5f
/** Listening or watching: for stations and for episodes. */
@Composable internal fun ListenWatch(watch: Boolean, onChoose: (Boolean) -> Unit) {
    Row(Modifier.clip(CircleShape).background(Color.Black.copy(alpha = .4f)).padding(RiffSpace.tight)) {
        @Composable fun half(on: Boolean, label: Int, icon: ImageVector, tag: String, value: Boolean) = Row(Modifier.widthIn(min = RiffRadio.choice).heightIn(min = RiffRadio.top).clip(CircleShape).background(if (on) White else Color.Transparent).selectable(on, role = Role.Tab) { onChoose(value) }
            .padding(horizontal = RiffSpace.rowPad).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(RiffSpace.chipGap, Alignment.CenterHorizontally)) {
            if (LocalDensity.current.fontScale < LARGE_TEXT) Icon(icon, null, tint = if (on) Color.Black else White, modifier = Modifier.size(RiffRadio.choiceIcon)); Text(string(label), color = if (on) Color.Black else White, style = RiffArtist.title, maxLines = 1) }
        half(!watch, R.string.listen, Icons.Rounded.Headphones, "mode_listen", false); half(watch, R.string.watch, Icons.Rounded.Visibility, "mode_watch", true)
    }
}

/** What the player offers for a song and a station or an episode can have too: where it plays, how loud, until when. */
@Composable internal fun PlayerSheet(title: String, id: String, playback: PlaybackGateway, onNotice: (String) -> Unit, onClose: () -> Unit, onTimer: () -> Unit, onStats: () -> Unit, onEqualizer: () -> Unit, more: @Composable () -> Unit = { }) {
    val context = LocalContext.current
    GlassSheet(onClose) { Column(Modifier.verticalScroll(rememberScrollState()).testTag("station_options")) {
        Box(Modifier.padding(horizontal = RiffSpace.screenEdge)) { AudioOutputControls(null, null, onNotice) { playback.state.playing } }
        SongActionItem("Sleep timer") { uiHaptic(); onTimer() }
        SongActionItem("Equalizer") { uiHaptic(); onEqualizer() }
        more()
        SongActionItem("Share") { uiHaptic(); onClose(); context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, title + "\n" + WATCH_LINK + id), null)) }
        if (Edition.statsUi != null) SongActionItem("Stats for nerds") { uiHaptic(); onStats() }
        Spacer(Modifier.height(RiffSpace.block))
    } }
}
private const val WATCH_LINK = "https://www.youtube.com/watch?v="

/** The picture over the whole screen, the phone on its side, with nothing over it. Back, or a tap, returns. */
@Composable internal fun FullPicture(onClose: () -> Unit) {
    val activity = LocalActivity.current
    BackHandler(onBack = onClose)
    DisposableEffect(activity) {
        if (activity == null) return@DisposableEffect onDispose { }
        val before = activity.requestedOrientation; val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { activity.requestedOrientation = before; bars.show(WindowInsetsCompat.Type.systemBars()) }
    }
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = string(R.string.leave_full_screen), role = Role.Button, onClick = onClose).testTag("room_full_close"))
}
/** Keeps the screen on while a picture plays, and only then. */
@Composable internal fun KeepScreenOn(on: Boolean) { val view = LocalView.current; DisposableEffect(view, on) { view.keepScreenOn = on; onDispose { view.keepScreenOn = false } } }
/** Nobody sees a picture with the app in the background: [PlaybackModes] hears of it here. */
@Composable internal fun PictureSeen() { val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) { val watcher = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) PlaybackModes.seen = true else if (event == Lifecycle.Event.ON_STOP) PlaybackModes.seen = false }
        owner.lifecycle.addObserver(watcher); onDispose { owner.lifecycle.removeObserver(watcher); PlaybackModes.seen = false } } }
