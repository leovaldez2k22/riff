package com.musicglass.personal

import android.content.Context
import android.os.HandlerThread
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.WifiLockManager

/**
 * Keeps Wi-Fi awake while something is streamed. ExoPlayer can do that itself (WAKE_MODE_NETWORK), but it asks Android on
 * the thread that plays, and before it loads anything: on the owner's phone the answer took up to 1.3 seconds, for songs
 * on the phone too (27 December 2026). Here a thread of its own waits for the answer, and playback never does.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal class StreamAwake(private val hold: (Boolean) -> Unit, private val end: () -> Unit = {}) : Player.Listener {
    private var held = false

    override fun onEvents(player: Player, events: Player.Events) {
        val next = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET && it < player.mediaItemCount }?.let(player::getMediaItemAt)
        keep(streamWanted(player.playWhenReady, player.playbackState, player.currentMediaItem, next))
    }
    private fun keep(on: Boolean) { if (on != held) { held = on; hold(on) } }
    fun release() { keep(false); end() }

    companion object {
        fun of(context: Context): StreamAwake {
            val thread = HandlerThread("riff-wifi").apply { start() }
            val lock = WifiLockManager(context.applicationContext, thread.looper, Clock.DEFAULT).apply { setEnabled(true) }
            return StreamAwake(lock::setStayAwake) { thread.quitSafely() }
        }
    }
}

/** Whether what plays, or what is loaded after it, comes over the network. */
internal fun streamWanted(playWhenReady: Boolean, state: Int, now: MediaItem?, next: MediaItem?): Boolean =
    playWhenReady && (state == Player.STATE_BUFFERING || state == Player.STATE_READY) && (streamed(now) || streamed(next))
private fun streamed(item: MediaItem?) = item?.localConfiguration?.uri?.scheme?.let { it !in ON_PHONE } == true
private val ON_PHONE = setOf("file", "content", "android.resource", "asset", "data")
