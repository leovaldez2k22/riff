package com.musicglass.personal.watch

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.musicglass.personal.HapticCue
import com.musicglass.personal.R
import com.musicglass.personal.keep.KeepState
import com.musicglass.personal.keep.Keeping
import com.musicglass.personal.keep.keptOf
import com.musicglass.personal.mediaIdOf
import com.musicglass.personal.ownServer
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic

/* Beside a live video: the button that begins to record it, and that ends it. */

/** "Record this stream", and while it is being recorded the way to end that. */
@Composable internal fun WatchTapeAction(video: WatchVideo, model: WatchModel, onDone: () -> Unit = {}, draw: @Composable (ImageVector, String, String, () -> Unit) -> Unit) { if (ownServer(video.id)) return; val context = LocalContext.current; val id = mediaIdOf(video.id); val now = keptOf(id).firstOrNull { it.tape }
    if (now != null && now.moving) draw(WatchSigns.Tick, string(R.string.watch_tape_end_x, clock(now.seconds)), "tape_end") { uiHaptic(HapticCue.Confirm); onDone(); Tapes.finish(now.id); model.notice(string(R.string.watch_tape_ends)) }
    else draw(WatchSigns.Load, string(R.string.watch_tape), "tape_begin") { onDone(); if (now?.state == KeepState.Done) model.notice(string(R.string.keep_there)) else { uiHaptic(HapticCue.Download); Tapes.begin(id); val high = model.choices.pick(WatchPick.KeepQuality).takeIf { it > 0 } ?: TAPE_HIGH
        Keeping.add(context, listOf(video.copy(live = false, seconds = 0).toKeep(high).copy(tape = true))); model.notice(string(R.string.watch_tape_begins)) } } }
private const val TAPE_HIGH = 1080
