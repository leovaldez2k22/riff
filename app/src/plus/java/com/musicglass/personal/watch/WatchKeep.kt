package com.musicglass.personal.watch

import androidx.compose.material.icons.rounded.Search
import com.musicglass.personal.PillAction
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicglass.personal.ContentEmpty
import com.musicglass.personal.GlassSheet
import com.musicglass.personal.HapticCue
import com.musicglass.personal.R
import com.musicglass.personal.White
import com.musicglass.personal.jellyfin.asFilm
import com.musicglass.personal.keep.KeepAction
import com.musicglass.personal.keep.KeepCopy
import com.musicglass.personal.keep.KeepState
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.keep.KeepSum
import com.musicglass.personal.keep.Keeping
import com.musicglass.personal.keep.Kept
import com.musicglass.personal.keep.kept
import com.musicglass.personal.keep.said
import com.musicglass.personal.keep.sizeOf
import com.musicglass.personal.mediaIdOf
import com.musicglass.personal.ownServer
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic

/** A video to keep, at most [high] lines tall; 0 is its sound alone. */
internal fun WatchVideo.toKeep(high: Int) = Kept(mediaIdOf(id), film = true, title, channel, seconds = seconds, high = high, source = channelId)
internal fun Kept.asKeptVideo() = if (ownServer(id)) asFilm().asVideo() else WatchVideo(id.removePrefix("yt:"), title, by, source, seconds = seconds)

/** The download button of a video: at the quality chosen in the settings, or after asking for one. */
@Composable internal fun WatchKeepAction(video: WatchVideo, model: WatchModel, onAdd: () -> Unit = {}, draw: @Composable (ImageVector, String, String, () -> Unit) -> Unit) {
    val context = LocalContext.current; val id = mediaIdOf(video.id); val here = kept(id); val sum = KeepSum.of(listOf(id), listOfNotNull(here).associateBy { it.id })
    KeepAction(video.title, listOf(id), sum, { val high = model.choices.pick(WatchPick.KeepQuality); onAdd(); if (high < 0) model.keeping = video else keepVideo(context, video, high, model) }, R.string.keep_remove_video_help, draw)
}
internal fun keepVideo(context: Context, video: WatchVideo, high: Int, model: WatchModel) { val playing = model.playback.state.takeIf { it.mediaId == mediaIdOf(video.id) }?.durationMs ?: 0L
    Keeping.add(context, listOf(video.copy(seconds = maxOf(video.seconds, (playing / 1000).toInt())).toKeep(high))); model.notice(string(R.string.keep_began)) }
/** Which quality to keep [video] in. */
@Composable internal fun WatchKeepSheet(video: WatchVideo, model: WatchModel, onClose: () -> Unit) { val context = LocalContext.current; GlassSheet(onClose) {
    Text(string(R.string.keep_add), color = White, style = WatchLook.page, modifier = Modifier.padding(horizontal = WatchLook.card))
    Text(string(R.string.watch_keep_up_to), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge))
    WatchPick.KeepQuality.answers.filter { it >= 0 }.forEach { high -> WatchMenuRow(if (high == 0) Icons.Rounded.Headphones else Icons.Rounded.Download, WatchPick.KeepQuality.words(high), "keep_quality:$high") { onClose(); uiHaptic(HapticCue.Confirm); keepVideo(context, video, high, model) } }
    Box(Modifier.padding(WatchLook.gap)) } }

/** Everything Watch keeps on the phone: YouTube's videos, and films of the user's own server. */
@Composable internal fun WatchKeptScreen(model: WatchModel, nav: WatchNav, padding: PaddingValues) { val context = LocalContext.current; val all = kept(); val copying by KeepCopy.going.collectAsStateWithLifecycle(); val mine = remember(all) { all.values.filter { it.film }.sortedByDescending { it.at } }; var chosen by remember { mutableStateOf<Kept?>(null) }
    WatchGround(null) { LazyColumn(Modifier.fillMaxSize().testTag("watch_kept"), contentPadding = padding) {
        item("top") { WatchTop(string(R.string.watch_downloads), "watch_kept_title", nav::back) }
        if (mine.isEmpty()) { item("empty") { ContentEmpty(string(R.string.watch_no_downloads), Modifier.padding(horizontal = WatchLook.edge)) }; item("find") { Box(Modifier.padding(horizontal = WatchLook.edge)) { PillAction(Icons.Rounded.Search, string(R.string.watch_find_videos), "watch_kept_find") { nav.choose(WatchRoot.Search) } } }; return@LazyColumn }
        item("size") { Text(string(R.string.watch_downloads_size, sizeOf(context, mine)), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.gap)) }
        items(mine, { it.id }) { one -> Column { WatchRow(one.asKeptVideo(), { if (one.state == KeepState.Done) model.play(it) else chosen = one }, { chosen = one })
            (copying[one.id]?.let { if (it < 0) string(R.string.keep_waiting) else string(R.string.keep_copying_x, (it * 100).toInt()) } ?: standing(one) ?: sizeOf(context, listOf(one)).takeIf { one.got > 0 })?.let { Text(it, color = when { one.state == KeepState.Failed -> WatchLook.record; one.state == KeepState.Done && copying[one.id] == null -> WatchLook.dim; else -> WatchLook.accent }, style = WatchLook.small, modifier = Modifier.padding(start = WatchLook.edge, bottom = WatchLook.gap).testTag("watch_kept_state")) } } }
    } }
    chosen?.let { one -> GlassSheet({ chosen = null }) {
        Text(one.title, color = White, style = WatchLook.button, modifier = Modifier.padding(horizontal = WatchLook.card).padding(bottom = WatchLook.badgeEdge))
        if (one.state == KeepState.Failed) WatchMenuRow(Icons.Rounded.Refresh, string(R.string.keep_again), "keep_again") { chosen = null; Keeping.add(context, listOf(one)) }
        if (one.state == KeepState.Done) WatchMenuRow(Icons.Rounded.SaveAlt, string(R.string.keep_copy), "keep_copy", KeepCopy.folderName(context)) { chosen = null; model.copy(one) }
        WatchMenuRow(Icons.Rounded.Close, string(if (one.state == KeepState.Done || one.state == KeepState.Failed) R.string.keep_remove else R.string.keep_stop), "keep_remove") { chosen = null; uiHaptic(HapticCue.Confirm); KeepStore.get(context).remove(listOf(one.id)) }; Box(Modifier.padding(WatchLook.gap)) } }
}
private fun standing(one: Kept): String? = when (one.state) { KeepState.Done -> null; KeepState.Waiting -> string(R.string.keep_waiting); KeepState.Running -> one.part?.let { string(R.string.keep_percent, it) } ?: string(R.string.keep_starting); KeepState.Failed -> string(one.trouble?.said() ?: R.string.keep_failed) }
