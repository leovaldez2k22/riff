package com.musicglass.personal.watch

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.musicglass.personal.HapticCue
import com.musicglass.personal.PlaybackStatus
import com.musicglass.personal.R
import com.musicglass.personal.mediaIdOf
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic

/** The short address of a video, which begins at [seconds] where that is more than nothing. That of a Short says that it is one, so it opens as one. */
internal fun shareAddress(id: String, seconds: Int = 0, short: Boolean = false): String = if (short) "https://www.youtube.com/shorts/$id" else "https://youtu.be/$id" + if (seconds > 0) "?t=$seconds" else ""

internal fun shareVideo(context: Context, id: String, title: String, seconds: Int = 0, short: Boolean = false) =
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "$title\n${shareAddress(id, seconds, short)}"), string(R.string.share)))

/** From where [video] can be shared, in seconds: where it plays now. 0 for another one, for one that is over, and for what has no place of its own. */
internal fun placeToShare(video: WatchVideo, playing: String, ended: Boolean, positionMs: Long): Int =
    if (ended || video.live || video.upcoming || video.short || !isVideoId(video.id) || playing != mediaIdOf(video.id)) 0 else (positionMs / 1000).toInt().coerceAtLeast(0)

/** The video that plays is asked first whether it should begin where it is; any other goes out at once. */
internal fun WatchModel.share(context: Context, video: WatchVideo) {
    val at = placeToShare(video, playback.state.mediaId, playback.state.playback.status == PlaybackStatus.Ended, playback.currentPositionMs())
    if (at > 0) sharing = video to at else shareVideo(context, video.id, video.title, short = video.short)
}

/** One step before the phone's own sheet, as YouTube has it: the video, and whether it starts where it is now. */
@Composable internal fun ShareSheet(video: WatchVideo, seconds: Int, onClose: () -> Unit) = WatchPanel(onClose) {
    val context = LocalContext.current; var from by remember(video.id) { mutableStateOf(false) }
    Text(string(R.string.share), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.gap).semantics { heading() })
    Row(Modifier.fillMaxWidth().heightIn(min = WatchLook.menuRow).toggleable(from, role = Role.Switch) { uiHaptic(if (it) HapticCue.ToggleOn else HapticCue.ToggleOff); from = it }.padding(horizontal = WatchLook.card).testTag("watch_share_from"), Arrangement.spacedBy(WatchLook.edge), Alignment.CenterVertically) {
        Box(Modifier.size(WatchLook.menuIcon).background(if (from) WatchLook.accent else WatchLook.soft, CircleShape), contentAlignment = Alignment.Center) { if (from) Icon(WatchSigns.Tick, null, tint = WatchLook.onChosen, modifier = Modifier.size(WatchLook.chipEdge)) }
        Text(string(R.string.watch_share_from_x, clock(seconds)), color = White, style = WatchLook.name, modifier = Modifier.weight(1f)) }
    Text(shareAddress(video.id, if (from) seconds else 0), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.badgeEdge).testTag("watch_share_address"))
    Box(Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.edge).fillMaxWidth().heightIn(min = WatchLook.touch).clip(CircleShape).background(WatchLook.chosen).clickable(role = Role.Button) { uiHaptic(HapticCue.Confirm); onClose(); shareVideo(context, video.id, video.title, if (from) seconds else 0) }.testTag("watch_share_go"), contentAlignment = Alignment.Center) {
        Text(string(R.string.share), color = WatchLook.onChosen, style = WatchLook.button) }
}
