package com.musicglass.personal.watch

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.media3.common.Player
import com.musicglass.personal.CapsuleSlider
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.R
import com.musicglass.personal.WATCH_SPEED_MAX
import com.musicglass.personal.WATCH_SPEED_MIN
import com.musicglass.personal.SleepTimerDialog
import com.musicglass.personal.SoundTracks
import com.musicglass.personal.SliderHaptics
import com.musicglass.personal.VideoQuality
import com.musicglass.personal.ownServer
import com.musicglass.personal.playbackSpeedLabel
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic

/** The pages of the options; the buttons for quality and speed open theirs at once. */
internal enum class WatchOption { All, Quality, Speed, Words, Sound, Tools, More }

/** Quality, speed, captions, sleep timer, sound only and repeat: a sheet that comes up from below, whose rows open in place. */
@Composable internal fun OptionsSheet(model: WatchModel, video: WatchVideo, first: WatchOption = WatchOption.All, onClose: () -> Unit) {
    val playback = model.playback; var page by remember { mutableStateOf(first) }; var timer by remember { mutableStateOf(false) }
    if (timer) { SleepTimerDialog(playback) { timer = false; onClose() }; return }
    // How tall the picture is that plays now, for what "Auto" came to.
    var high by remember { mutableIntStateOf(0) }; LaunchedEffect(video.id) { model.learnSizes(video); playback.nerdStats()?.let { high = minOf(it.getInt("width"), it.getInt("height")) } }
    WatchPanel(onClose, full = true) { Column(Modifier.fillMaxWidth().animateContentSize(GlassMotion.settle(LocalMotionPolicy.current)).verticalScroll(rememberScrollState()).padding(bottom = WatchLook.badgeEdge).testTag("watch_options_sheet")) {
        val back = { if (first == WatchOption.All) page = WatchOption.All else onClose() }
        when (page) {
            WatchOption.Quality -> { Named(R.string.fs_quality, back); Qualities(model, video, high, onClose) }
            WatchOption.Speed -> { Named(R.string.playback_speed, back); Speeds(model) }
            WatchOption.Words -> { Named(R.string.fs_captions, back); WordChoices(video, model, onClose) }
            WatchOption.Sound -> { Named(R.string.watch_sound_track, back); SoundChoices(model, video, LocalContext.current, onClose) }
            WatchOption.All -> {
                // The file of the user's own server plays as it is.
                if (!ownServer(video.id)) WatchMenuRow(WatchSigns.Sliders, string(R.string.fs_quality), "watch_option_quality", qualityWords(model, video, high)) { page = WatchOption.Quality }
                SendRow(model, video, onClose)
                if (!video.live) WatchMenuRow(WatchSigns.Speed, string(R.string.playback_speed), "watch_option_speed", playbackSpeedLabel(playback.state.speed)) { page = WatchOption.Speed }
                WatchMenuRow(WatchSigns.Words, string(R.string.fs_captions), "watch_option_captions", string(if (PlaybackModes.captions) R.string.watch_on else R.string.watch_off)) { page = WatchOption.Words }
                // A live video has one language, and so has a file on the phone or on the user's own server.
                if (!video.live && !ownServer(video.id) && model.qualities(video)?.isEmpty() != true) WatchMenuRow(WatchSigns.Voice, string(R.string.watch_sound_track), "watch_option_language",
                    SoundTracks.of(video.id)?.takeIf { it.size > 1 }?.let { soundNow(it, SoundTracks.picked(video.id)?.id, PlaybackModes.wishes?.language)?.name }.orEmpty()) { page = WatchOption.Sound }
                if (model.open && PlaybackModes.watch) WatchMenuRow(WatchSigns.Lock, string(R.string.watch_lock), "watch_option_lock") { onClose(); model.lock.close(); model.full = true }
                if (model.open) WatchMenuRow(WatchSigns.Ears, string(R.string.watch_listening), "watch_option_listening") { onClose(); model.full = false; model.listening = true }
                WatchMenuRow(WatchSigns.Sound, string(R.string.watch_sound_only), "watch_option_sound", string(if (PlaybackModes.watch) R.string.watch_off else R.string.watch_on)) { PlaybackModes.watch = !PlaybackModes.watch; onClose() }
                if (model.endsHidden == video.id) WatchMenuRow(WatchSigns.Before, string(R.string.watch_end_show), "watch_option_ends") { model.endsHidden = null; onClose() }
                WatchMenuRow(WatchSigns.Star, string(R.string.watch_tools), "watch_option_tools") { page = WatchOption.Tools }
                WatchMenuRow(WatchSigns.Dots, string(R.string.watch_more_short), "watch_option_more") { page = WatchOption.More }
            }
            WatchOption.Tools -> { Named(R.string.watch_tools, back); ToolRows(model, video, onClose) }
            WatchOption.More -> { Named(R.string.watch_more_short, back)
                val repeats = playback.state.repeat
                if (!video.live) WatchMenuRow(WatchSigns.Loop, string(R.string.watch_repeat), "watch_option_repeat", string(if (repeats == Player.REPEAT_MODE_OFF) R.string.watch_off else R.string.watch_on)) { model.repeats(repeats == Player.REPEAT_MODE_OFF) }
                val follows = model.choices.on(WatchSwitch.Autoplay)
                if (model.tuned == null) WatchMenuRow(WatchSigns.Next, string(R.string.watch_set_autoplay), "watch_option_autoplay", string(if (follows) R.string.watch_on else R.string.watch_off)) { model.choices.set(WatchSwitch.Autoplay, !follows) }
                WatchMenuRow(WatchSigns.Moon, string(R.string.sleep_timer), "watch_option_timer") { timer = true }
                if (musicKind(model, video) == MusicKind.Official) WatchMenuRow(WatchSigns.Note, string(R.string.watch_play_album_song), "watch_option_album_song") { onClose(); model.music.playAlbum(video.id) { model.notice(string(R.string.watch_no_album_song)) } }
            }
        }
    } }
}
/** "Auto · 720p", or the quality picked as far as the video has it. */
private fun qualityWords(model: WatchModel, video: WatchVideo, high: Int): String { val now = model.qualityNow(video, PlaybackModes.quality); val all = model.qualities(video)
    return if (all != null && all.isEmpty()) if (high > 0) "${high}p" else "" else if (now == VideoQuality.Auto) if (high > 0) string(R.string.watch_quality_auto_x, "${high}p") else string(now.labelRes) else string(now.labelRes) }

@Composable private fun Named(name: Int, onBack: () -> Unit) = Row(Modifier.fillMaxWidth().padding(start = WatchLook.gap, end = WatchLook.edge), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.back), "watch_options_back", onBack), contentAlignment = Alignment.Center) { Icon(WatchSigns.Back, null, tint = White) }
    Text(string(name), color = White, style = WatchLook.heading, modifier = Modifier.semantics { heading() }) }

/** Only what the video has, the largest first. */
@Composable private fun ColumnScope.Qualities(model: WatchModel, video: WatchVideo, high: Int, onClose: () -> Unit) {
    val all = model.qualities(video); val now = model.qualityNow(video, PlaybackModes.quality)
    if (all == null) Box(Modifier.fillMaxWidth().padding(WatchLook.under), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(WatchLook.menuIcon), color = WatchLook.accent, strokeWidth = WatchLook.badgePadV) }
    else if (all.isEmpty()) Text(string(R.string.watch_quality_here), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.badgeEdge))
    else all.forEach { (one, name) -> WatchMenuRow(null, if (one == VideoQuality.Auto && now == one && high > 0) string(R.string.watch_quality_auto_x, "${high}p") else name, "watch_quality:${one.key}", if (now == one) "✓" else "") { PlaybackModes.quality = one; onClose() } }
}

@Composable private fun ColumnScope.Speeds(model: WatchModel) {
    val playback = model.playback; var speed by remember { mutableFloatStateOf(playback.state.speed) }; val name = string(R.string.playback_speed)
    fun choose(to: Float) { if (to != speed) { speed = to; model.pickSpeed(to) } }
    Text(playbackSpeedLabel(speed), color = White, style = WatchLook.title, modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = WatchLook.gap).testTag("watch_speed_value"))
    CapsuleSlider(speedPlace(speed), { choose(speedAt(it)) }, speedPlace(WATCH_SPEED_MIN)..speedPlace(WATCH_SPEED_MAX), Modifier.fillMaxWidth().padding(horizontal = WatchLook.under).testTag("watch_speed_slider"), haptics = SliderHaptics.Intensity, label = name, spokenValue = playbackSpeedLabel(speed), tint = WatchLook.accent)
    SpeedChoices(speed, ::choose)
}

/** How many of [count] stand beside each other in [room] when each takes [each] and [gap] lies between: as many as make two rows, or as many as there is room for. */
internal fun inRow(room: Float, each: Float, gap: Float, count: Int): Int = ((room + gap) / (each + gap)).toInt().coerceIn(1, (count + 1) / 2)
/** All speeds at once, in two rows. Where the letters are too large for that they give way a little, and then there are more rows. */
@Composable private fun SpeedChoices(speed: Float, onChoose: (Float) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).selectableGroup().testTag("watch_speeds")) {
    val measurer = rememberTextMeasurer(); val density = LocalDensity.current; val room = constraints.maxWidth.toFloat()
    val (style, each) = remember(room, density, measurer) { with(density) { listOf(WatchLook.button, WatchLook.length).map { style ->
        style to inRow(room, WATCH_SPEEDS.maxOf { measurer.measure(playbackSpeedLabel(it), style, softWrap = false, maxLines = 1).size.width } + (WatchLook.badgePadV * 2).toPx(), WatchLook.dot.toPx(), WATCH_SPEEDS.size) }.let { all -> all.firstOrNull { it.second * 2 >= WATCH_SPEEDS.size } ?: all.first() } } }
    Column { WATCH_SPEEDS.chunked(each).forEach { row -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(WatchLook.dot)) {
        row.forEach { one -> val chosen = one == speed
            Box(Modifier.weight(1f).heightIn(min = WatchLook.touch).selectable(chosen, remember { MutableInteractionSource() }, null, role = Role.RadioButton) { uiHaptic(HapticCue.Selection); onChoose(one) }.testTag("watch_speed:$one"), contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth().heightIn(min = WatchLook.chip).clip(RoundedCornerShape(WatchLook.chipCorner)).background(if (chosen) WatchLook.chosen else WatchLook.pill), contentAlignment = Alignment.Center) { Text(playbackSpeedLabel(one), color = if (chosen) WatchLook.onChosen else White, style = style, maxLines = 1, softWrap = false) } } }
        repeat(each - row.size) { Spacer(Modifier.weight(1f)) } } } }
}
