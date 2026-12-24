package com.musicglass.personal.watch

import com.musicglass.personal.mediaIdOf
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.musicglass.personal.CapsuleSlider
import com.musicglass.personal.HapticCue
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.ownServer
import com.musicglass.personal.playbackSpeedLabel
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic

/** For walking, running and driving with someone else at the wheel: few buttons, each large enough to hit without looking. */
@Composable internal fun ColumnScope.ListeningControls(video: WatchVideo, details: WatchDetails?, model: WatchModel, pulls: Modifier, onClose: () -> Unit) {
    val playback = model.playback; val mine by remember(playback, video.id) { derivedStateOf { playback.state.mediaId == mediaIdOf(video.id) } }; val playing by remember(playback, video.id) { derivedStateOf { mine && playback.state.wantsPlayback } }
    val length by remember(playback, video.id) { derivedStateOf { if (playback.state.mediaId == mediaIdOf(video.id)) playback.state.durationMs else 0L } }; val step = model.choices.pick(WatchPick.DoubleTap)
    fun skip(seconds: Int) { uiHaptic(if (seconds > 0) HapticCue.Skip else HapticCue.SkipBack); playback.seekTo((playback.positionMs + seconds * 1000L).coerceIn(0, (length - 500).coerceAtLeast(0))) }
    SheetHeading(string(R.string.watch_listening), "watch_listening_close", pulls, onClose)
    Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = WatchLook.edge).padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + WatchLook.edge).testTag("watch_listening"), Arrangement.SpaceEvenly, Alignment.CenterHorizontally) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(shownTitle(video.id, video.title), color = White, style = WatchLook.page, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center); Text(video.channel, color = WatchLook.dim, style = WatchLook.body, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        if (!video.live && length > 0) Place(model, length)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(WatchLook.under)) {
            if (!video.live) JumpButton(-step, "watch_listening_back", WatchLook.goJump, mine) { skip(-step) }
            Box(Modifier.size(WatchLook.goPlay).clip(CircleShape).background(WatchLook.chosen).clickable(role = Role.Button) { uiHaptic(if (playing) HapticCue.Pause else HapticCue.Play); if (mine) playback.toggle() else model.play(video) }.testTag("watch_listening_play"), contentAlignment = Alignment.Center) {
                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, string(if (playing) R.string.pause else R.string.play), tint = WatchLook.onChosen, modifier = Modifier.size(WatchLook.goPlay * .56f)) }
            if (!video.live) JumpButton(step, "watch_listening_ahead", WatchLook.goJump, mine) { skip(step) } }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Large(Icons.Rounded.SkipPrevious, string(R.string.watch_previous), "watch_listening_previous", enabled = model.hasPrevious) { model.previous() }
            if (!video.live) { val speed = playback.state.speed; Large(Icons.Rounded.Speed, playbackSpeedLabel(speed), "watch_listening_speed") { model.options = WatchOption.Speed } }
            val rating = model.mine.rating(details); if (watchActs && !ownServer(video.id)) Large(Icons.Rounded.ThumbUp, string(R.string.watch_like), "watch_listening_like", rating == Rating.Up) { if (!model.signedIn) model.notice(string(R.string.watch_sign_in_like)) else details?.let { model.mine.rate(it, if (rating == Rating.Up) Rating.None else Rating.Up) } }
            if (!ownServer(video.id) && (watchActs || !model.signedIn)) Large(Icons.Rounded.Add, string(R.string.watch_save), "watch_listening_save") { model.saving = video }
            Large(Icons.Rounded.Headphones, string(R.string.watch_sound_only), "watch_listening_sound", !PlaybackModes.watch) { PlaybackModes.watch = !PlaybackModes.watch }
            Large(Icons.Rounded.SkipNext, string(R.string.watch_next), "watch_listening_next", enabled = model.following != null) { model.next() } }
    }
}
@Composable private fun Place(model: WatchModel, length: Long) { val playback = model.playback; var to by remember { mutableStateOf<Float?>(null) }; val name = string(R.string.position)
    val second by remember(playback) { derivedStateOf { (playback.positionMs / 1000).toInt() } }; val at = to ?: (second * 1000f / length).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth()) { CapsuleSlider(at, { to = it }, 0f..1f, Modifier.fillMaxWidth().testTag("watch_listening_line"), onValueChangeFinished = { to?.let { playback.seekTo((it * length).toLong()) }; to = null }, label = name, spokenValue = clock((at * length / 1000).toInt()), tint = WatchLook.accent)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Text(clock((at * length / 1000).toInt()), color = WatchLook.dim, style = WatchLook.button); Text(clock((length / 1000).toInt()), color = WatchLook.dim, style = WatchLook.button) } } }
@Composable private fun Large(icon: ImageVector, label: String, tag: String, on: Boolean = false, enabled: Boolean = true, size: Dp = WatchLook.goSmall, onClick: () -> Unit) =
    Box(Modifier.size(size).alpha(if (enabled) 1f else .4f).clip(CircleShape).background(if (on) WatchLook.chosen else WatchLook.pill).clickable(enabled, role = Role.Button) { uiHaptic(); onClick() }.semantics { contentDescription = label }.testTag(tag), contentAlignment = Alignment.Center) { Icon(icon, null, tint = if (on) WatchLook.onChosen else Color.White, modifier = Modifier.size(WatchLook.menuIcon)) }
