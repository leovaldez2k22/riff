package com.musicglass.personal.watch

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import com.musicglass.personal.PlaybackModes
import com.musicglass.personal.R
import com.musicglass.personal.SoundTrack
import com.musicglass.personal.SoundTracks
import com.musicglass.personal.historyEnabled
import com.musicglass.personal.string

/** The language that plays: the one picked for this video, else the dub the settings ask for, else the original. */
internal fun soundNow(all: List<SoundTrack>, picked: String?, dub: String?): SoundTrack? = all.firstOrNull { it.id == picked }
    ?: dub?.let { language -> all.firstOrNull { it.id.substringBefore('.').substringBefore('-') == language } } ?: all.firstOrNull { it.original } ?: all.firstOrNull()

/** Which language was picked for which video, on this phone alone; the last [MOST] of them. */
internal class KeptSounds(private val prefs: SharedPreferences) {
    /** The oldest first. */
    fun all(): Map<String, SoundTracks.Pick> = prefs.getString(KEY, null).orEmpty().split('\n').mapNotNull { line -> line.split('\t').takeIf { it.size == 3 && isVideoId(it[0]) && it[1].isNotBlank() }?.let { it[0] to SoundTracks.Pick(it[1], it[2] == "1") } }.toMap()
    fun keep(videoId: String, pick: SoundTracks.Pick) = write(all() - videoId + (videoId to pick))
    fun drop(videoId: String) { val now = all(); if (videoId in now) write(now - videoId) }
    private fun write(all: Map<String, SoundTracks.Pick>) = prefs.edit().putString(KEY, all.entries.toList().takeLast(MOST).joinToString("\n") { (id, pick) -> "$id\t${pick.id}\t${if (pick.original) 1 else 0}" }).apply()
    private companion object { const val KEY = "picked_sounds"; const val MOST = 100 }
}

/** Another language for [video], from where it is. It is remembered for this video, unless nothing is to be remembered. */
internal fun WatchModel.pickSound(context: Context, video: WatchVideo, track: SoundTrack) {
    SoundTracks.pick(video.id, track); if (keepsHistory(context) && historyEnabled(context)) sounds.keep(video.id, SoundTracks.Pick(track.id, track.original)) }

/**
 * Every language the video is spoken in, the original first. The answer it plays from mostly names them already; if it named
 * no more than one, YouTube is asked once, for this list alone.
 */
@Composable internal fun SoundChoices(model: WatchModel, video: WatchVideo, context: Context, onClose: () -> Unit) {
    var known by remember(video.id) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(video.id) { if (SoundTracks.of(video.id).orEmpty().size < 2) known = model.learnSounds(video.id) }
    val all = SoundTracks.of(video.id).orEmpty(); val now = soundNow(all, SoundTracks.picked(video.id)?.id, PlaybackModes.wishes?.language)
    if (all.size > 1) Column(Modifier.selectableGroup().testTag("watch_sounds")) { all.forEach { one ->
        WatchChoiceRow(one.name, one == now, "watch_sound:${one.id}", if (one.original) string(R.string.watch_sound_original) else "") { if (one != now) model.pickSound(context, video, one); onClose() } } }
    else if (known == null) { val said = string(R.string.watch_loading)
        Column(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge, vertical = WatchLook.badgeEdge).clearAndSetSemantics { contentDescription = said; liveRegion = LiveRegionMode.Polite }.testTag("watch_sounds_wait"), Arrangement.spacedBy(WatchLook.under)) {
            listOf(.5f, .34f, .42f).forEach { Box(Modifier.fillMaxWidth(it).height(WatchLook.barHigh).background(WatchLook.soft, RoundedCornerShape(WatchLook.barCorner))) } } }
    else Text(string(if (known == true) R.string.watch_sound_one else R.string.watch_sound_unknown), color = WatchLook.dim, style = WatchLook.body, modifier = Modifier.padding(horizontal = WatchLook.card, vertical = WatchLook.badgeEdge).testTag("watch_sound_one"))
}

/** Says it when a language could not be had after all, and forgets that it was picked. */
@Composable internal fun SoundLost(model: WatchModel) { val lost = SoundTracks.lost
    LaunchedEffect(lost) { if (lost != null) { model.sounds.drop(lost); SoundTracks.lost = null; model.notice(string(R.string.watch_sound_lost)) } } }
