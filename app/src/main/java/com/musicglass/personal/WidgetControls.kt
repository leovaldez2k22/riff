package com.musicglass.personal

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What a tap on a home widget does in the playback service. A tap can start Riff after Android has ended it: then the
 * service holds its place in the foreground and the tap waits for the saved queue.
 */
internal class WidgetControls(private val context: Context, private val scope: CoroutineScope, private val hold: MediaKeyHold, private val player: () -> Player?,
    /** Plays what is loaded, also after a failure. */ private val resume: (Player) -> Unit,
    /** Like and shuffle, as on the notification. */ private val press: (Player, String) -> Unit,
    /** Replaces the queue and plays; says when it is done. */ private val play: (List<ProviderTrack>, String, () -> Unit) -> Unit) {
    private var queueRead = false
    private val waiting = ArrayList<Bundle>()

    /** True when [intent] was a widget's. One without this install's own token, or with a command no widget has, does nothing. */
    fun received(intent: Intent?): Boolean {
        if (intent?.action != WIDGET_CONTROL) return false
        val tap = intent.extras ?: return true
        if (tap.getString("widgetToken") != RiffWidgets.token(context) || !widgetCommandAllowed(tap.getString("command").orEmpty())) return true
        val empty = (player()?.mediaItemCount ?: 0) == 0
        // The one that plays already is paused and played again, as in the app.
        if (!empty && tap.getString("command") == "play" && player()?.currentMediaItem?.mediaId.let { it != null && it == "yt:" + card(tap)?.videoId }) tap.putString("command", "toggle")
        if (empty || tap.getString("command") == "play") hold.start()
        if (empty && !queueRead) waiting += tap else { run(tap); settle(tap) }
        return true
    }

    /** The saved queue has been read and, if there was one, loaded. Returns false when no tap waited for it. */
    fun queueRead(): Boolean {
        queueRead = true
        if (waiting.isEmpty()) return false
        val taps = waiting.toList(); waiting.clear(); taps.forEach(::run); settle(taps.last())
        return true
    }
    /** The place is kept only for music: otherwise the service would stay behind with an empty notification. */
    private fun settle(tap: Bundle) { if (tap.getString("command") != "play") { if (player()?.playWhenReady == true) hold.handedOver() else hold.letGo() } }

    private fun run(tap: Bundle) {
        val command = tap.getString("command")
        if (command == "play") { play(card(tap)); return }
        val player = player()?.takeIf { it.mediaItemCount > 0 } ?: return
        when (command) {
            "toggle" -> if (toggleShouldPause(player.isPlaying, player.playWhenReady, player.playbackState == Player.STATE_IDLE, player.playbackState == Player.STATE_ENDED)) player.pause() else resume(player)
            "previous" -> { player.previousOrRestart(); go(player) }
            "next" -> { player.seekToNextMediaItem(); go(player) }
            "like" -> press(player, TOGGLE_LIKE)
            "shuffle" -> press(player, TOGGLE_SHUFFLE)
            "queue" -> player.widgetSongAt(tap.getString("entry").orEmpty(), tap.getString("media").orEmpty(), tap.getInt("ahead", 1).coerceIn(1, WIDGET_NEXT_SONGS))?.let { player.seekTo(it, 0); go(player) }
        }
    }
    private fun go(player: Player) { if (player.playbackState == Player.STATE_IDLE) player.prepare(); player.play() }

    private fun card(tap: Bundle) = tap.getString("card")?.let { key -> SpeedDialWidgets.cards(context).firstOrNull { it.key() == key } }
    /** A cover of Speed dial: a song with its radio, or all of an album, an artist or a playlist. Only one that the widget shows. */
    private fun play(card: ProviderHomeCard?) {
        if (card == null) { settled(); return }
        card.track()?.takeIf { it.isLive || !it.isMusic }?.let { PlaybackModes.start(context, it.isLive) }
        scope.launch {
            val tracks = withTimeoutOrNull(FETCH_MS) { widgetTracks(YouTubeMusicProvider.shared(context), card) }.orEmpty()
            if (tracks.isEmpty()) settled() else play(tracks, if (card.track() == null) card.title else "", ::settled)
        }
    }
    private fun settled() { if (player()?.playWhenReady == true) hold.handedOver() else hold.letGo() }
    private companion object { const val FETCH_MS = 20_000L }
}

/** What a card plays; nothing when its page could not be read. */
internal suspend fun widgetTracks(provider: YouTubeMusicProvider, card: ProviderHomeCard): List<ProviderTrack> {
    card.track()?.let { return listOf(it) }
    val id = card.browseId ?: return emptyList()
    return (if (collectionNeedsAll(id)) provider.completeCollection(id) else provider.browseCatalog(id)).map { libraryTracks(card, it) }.getOrDefault(emptyList())
}
