package com.musicglass.personal.watch

import android.content.Context
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import com.musicglass.personal.HapticCue
import com.musicglass.personal.R
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.CoroutineScope

/** A second video beside the one that plays, in a small player of its own. One of the two is heard. */
@Stable internal class WatchTwin(private val context: Context, private val model: WatchModel, private val scope: CoroutineScope) {
    private var made: WatchPreview? = null
    var of by mutableStateOf<WatchVideo?>(null); private set
    val player: WatchPreview? get() = of?.let { made }
    /** The one beside is heard, and the first is not. */
    var heard by mutableStateOf(false); private set
    var stands by mutableStateOf(false); private set

    fun open(video: WatchVideo) { val now = made ?: WatchPreview(context, model.provider, scope, beside = true).also { made = it }; of = video; stands = false; hear(false); now.show(video.id, video.live); if (model.video != null) model.open = true }
    fun hear(on: Boolean) { heard = on; made?.hush(!on); model.tools.hush(on) }
    fun toggle() { stands = !stands; made?.stand(stands) }
    /** The two change places. */
    fun swap() { val beside = of ?: return; val first = model.video ?: return; val at = made?.atMs ?: 0; val was = model.playback.currentPositionMs(); val sound = heard; close(); model.play(beside, at.coerceAtLeast(1)); open(first); made?.begin(was); if (sound) hear(false) }
    fun close() { of = null; if (heard) hear(false); made?.close(); made = null }
}

/** The picture of the second video, with the few things that can be done to it. */
@Composable internal fun TwinPicture(model: WatchModel, modifier: Modifier) { val twin = model.twin; val video = twin.of ?: return; val player = twin.player ?: return
    Box(modifier.background(Color.Black).testTag("watch_twin"), contentAlignment = Alignment.Center) {
        WatchStill(video.id, Modifier.fillMaxSize(), large = false)
        AndroidView({ TextureView(it).also(player::onto) }, Modifier.aspectRatio(player.ratio.coerceIn(.4f, 3f)), onRelease = player::off)
        DisposableEffect(player) { onDispose { } }
        Row(Modifier.align(Alignment.TopEnd).padding(WatchLook.badgePadH), Arrangement.spacedBy(WatchLook.badgePadH)) {
            PaneButton(if (twin.stands) WatchSigns.Play else WatchSigns.Pause, string(if (twin.stands) R.string.play else R.string.pause), "watch_twin_play") { uiHaptic(); twin.toggle() }
            PaneButton(if (twin.heard) WatchSigns.Loud else WatchSigns.Quiet, string(if (twin.heard) R.string.watch_twin_hear_first else R.string.watch_twin_hear), "watch_twin_sound") { uiHaptic(HapticCue.Selection); twin.hear(!twin.heard) }
            PaneButton(WatchSigns.Swap, string(R.string.watch_twin_swap), "watch_twin_swap") { uiHaptic(HapticCue.Confirm); twin.swap() }
            PaneButton(WatchSigns.Close, string(R.string.watch_twin_close), "watch_twin_close") { uiHaptic(); twin.close() } } } }
