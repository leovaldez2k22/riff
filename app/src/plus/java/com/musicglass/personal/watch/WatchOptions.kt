package com.musicglass.personal.watch

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.media3.common.Player
import com.musicglass.personal.CapsuleSlider
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.GlassSheet
import com.musicglass.personal.HapticCue
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.R
import com.musicglass.personal.SPEED_CHIPS
import com.musicglass.personal.SPEED_MAX
import com.musicglass.personal.SPEED_MIN
import com.musicglass.personal.SPEED_STEP
import com.musicglass.personal.SleepTimerDialog
import com.musicglass.personal.SliderHaptics
import com.musicglass.personal.VideoQuality
import com.musicglass.personal.White
import com.musicglass.personal.ownServer
import com.musicglass.personal.playbackSpeedLabel
import com.musicglass.personal.playbackSpeedStep
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic

/** The pages of the options; the buttons for quality and speed open theirs at once. */
internal enum class WatchOption { All, Quality, Speed, Words }

/** Quality, speed, captions, sleep timer, sound only and repeat: a sheet that comes up from below, whose rows open in place. */
@Composable internal fun OptionsSheet(model: WatchModel, video: WatchVideo, first: WatchOption = WatchOption.All, onClose: () -> Unit) {
    val playback = model.playback; var page by remember { mutableStateOf(first) }; var timer by remember { mutableStateOf(false) }
    if (timer) { SleepTimerDialog(playback) { timer = false; onClose() }; return }
    // How tall the picture is that plays now, for what "Auto" came to.
    var high by remember { mutableIntStateOf(0) }; LaunchedEffect(video.id) { model.learnSizes(video); playback.nerdStats()?.let { high = minOf(it.getInt("width"), it.getInt("height")) } }
    GlassSheet(onClose, full = true) { Column(Modifier.fillMaxWidth().animateContentSize(GlassMotion.settle(LocalMotionPolicy.current)).verticalScroll(rememberScrollState()).padding(bottom = WatchLook.badgeEdge).testTag("watch_options_sheet")) {
        val back = { if (first == WatchOption.All) page = WatchOption.All else onClose() }
        when (page) {
            WatchOption.Quality -> { Named(R.string.fs_quality, back); Qualities(model, video, high, onClose) }
            WatchOption.Speed -> { Named(R.string.playback_speed, back); Speeds(model) }
            WatchOption.Words -> { Named(R.string.fs_captions, back); WordChoices(video, model, onClose) }
            WatchOption.All -> {
                // The file of the user's own server plays as it is.
                if (!ownServer(video.id)) WatchMenuRow(Icons.Rounded.HighQuality, string(R.string.fs_quality), "watch_option_quality", qualityWords(model, video, high)) { page = WatchOption.Quality }
                if (!video.live) WatchMenuRow(Icons.Rounded.Speed, string(R.string.playback_speed), "watch_option_speed", playbackSpeedLabel(playback.state.speed)) { page = WatchOption.Speed }
                WatchMenuRow(Icons.Rounded.ClosedCaption, string(R.string.fs_captions), "watch_option_captions", string(if (PlaybackModes.captions) R.string.watch_on else R.string.watch_off)) { page = WatchOption.Words }
                WatchMenuRow(Icons.Rounded.Bedtime, string(R.string.sleep_timer), "watch_option_timer") { timer = true }
                WatchMenuRow(Icons.Rounded.Headphones, string(R.string.watch_sound_only), "watch_option_sound", string(if (PlaybackModes.watch) R.string.watch_off else R.string.watch_on)) { PlaybackModes.watch = !PlaybackModes.watch; onClose() }
                if (model.open) WatchMenuRow(Icons.Rounded.DirectionsWalk, string(R.string.watch_listening), "watch_option_listening") { onClose(); model.full = false; model.listening = true }
                val repeats = playback.state.repeat
                if (!video.live) WatchMenuRow(Icons.Rounded.Repeat, string(R.string.watch_repeat), "watch_option_repeat", string(if (repeats == Player.REPEAT_MODE_OFF) R.string.watch_off else R.string.watch_on)) {
                    // Off, all, one, off: with a single video both of the others repeat it.
                    playback.cycleRepeat(); if (repeats == Player.REPEAT_MODE_ALL) playback.cycleRepeat() }
                val follows = model.choices.on(WatchSwitch.Autoplay)
                if (model.tuned == null) WatchMenuRow(Icons.Rounded.SkipNext, string(R.string.watch_set_autoplay), "watch_option_autoplay", string(if (follows) R.string.watch_on else R.string.watch_off)) { model.choices.set(WatchSwitch.Autoplay, !follows) }
            }
        }
    } }
}
/** "Auto · 720p", or the quality picked as far as the video has it. */
private fun qualityWords(model: WatchModel, video: WatchVideo, high: Int): String { val now = model.qualityNow(video, PlaybackModes.quality); val all = model.qualities(video)
    return if (all != null && all.isEmpty()) if (high > 0) "${high}p" else "" else if (now == VideoQuality.Auto) if (high > 0) string(R.string.watch_quality_auto_x, "${high}p") else string(now.labelRes) else string(now.labelRes) }

@Composable private fun Named(name: Int, onBack: () -> Unit) = Row(Modifier.fillMaxWidth().padding(start = WatchLook.gap, end = WatchLook.edge), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(WatchLook.touch).clickableRound(string(R.string.back), "watch_options_back", onBack), contentAlignment = Alignment.Center) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = White) }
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
    fun choose(to: Float) { speed = playbackSpeedStep(to); model.pickSpeed(speed) }
    Text(playbackSpeedLabel(speed), color = White, style = WatchLook.title, modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = WatchLook.gap).testTag("watch_speed_value"))
    CapsuleSlider(speed, ::choose, SPEED_MIN..SPEED_MAX, Modifier.fillMaxWidth().padding(horizontal = WatchLook.under).testTag("watch_speed_slider"), haptics = SliderHaptics.Intensity, steps = ((SPEED_MAX - SPEED_MIN) / SPEED_STEP).toInt() - 1, label = name, spokenValue = playbackSpeedLabel(speed))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).heightIn(min = WatchLook.touch).padding(horizontal = WatchLook.edge), Arrangement.spacedBy(WatchLook.gap, Alignment.CenterHorizontally)) {
        SPEED_CHIPS.forEach { one -> WatchChip(playbackSpeedLabel(one), speed == one, "watch_speed:$one") { uiHaptic(HapticCue.Selection); choose(one) } } }
}
