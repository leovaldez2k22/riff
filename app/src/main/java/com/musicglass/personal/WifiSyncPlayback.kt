package com.musicglass.personal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import com.musicglass.sync.HandoffState
import com.musicglass.sync.NowPlaying
import com.musicglass.sync.RemoteCommand
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncPeerHandler
import com.musicglass.sync.SyncRecord
import com.musicglass.sync.SyncSong
import com.musicglass.sync.CopiedSettings

/**
 * Wi-Fi sync Phases 3 and 4 on the phone: what the laptop sends, done on the phone's player. Handoff plays the laptop's
 * queue from where it was (plan 21–24); remote commands play, pause, skip, seek, replace or add to the queue, set the
 * sleep timer and pause for a call (25–32); the latest device to press play wins (28). [post] runs on the main thread.
 */
internal class PhoneSyncHandler(private val playback: () -> PlaybackGateway?, private val post: (() -> Unit) -> Unit,
    private val laptopName: () -> String, private val onNotice: (String) -> Unit = {}, private val onSyncedData: (Int) -> Unit = {},
    private val onBackground: (String) -> Unit = {}, private val onSleepTimer: (Long) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis) : SyncPeerHandler {
    /** What the laptop plays now, for the Wi-Fi sync screen; null when it plays nothing. */
    var laptopPlaying by mutableStateOf<NowPlaying?>(null); private set
    @Volatile var closed: SyncFailure? = null; private set
    /** Paused for a call that the laptop said to resume after (item 32). */
    @Volatile private var resumeAfterCall = false

    private fun player(block: PlaybackGateway.() -> Unit) = post { playback()?.block() }

    override fun onSynced(applied: List<SyncRecord>) = onSyncedData(applied.size)

    override fun onSettingsCopied(values: Map<String, String>) {
        // A one-time copy (item 20). The equalizer, crossfade and Automix are kept in each app's own form, so only the
        // background, whose keys both apps share, is taken here.
        values[CopiedSettings.BACKGROUND]?.let { key -> post { onBackground(key) } }
    }

    override fun onHandoff(state: HandoffState): Boolean {
        val tracks = state.queue.mapNotNull { it.track() }
        val index = tracks.indexOfFirst { it.videoId == state.song.id }
        if (index < 0) { post { onNotice(string(R.string.wifi_sync_handoff_failed, laptopName())) }; return false }
        player { playHandoff(tracks, index, string(R.string.wifi_sync_from_laptop, laptopName()), state.positionMs, state.shuffle, playerRepeat(state.repeat)) }
        post { onNotice(string(R.string.wifi_sync_continued_here, laptopName())) }
        return true
    }

    override fun onHandedOff() { player { pause() }; post { onNotice(string(R.string.wifi_sync_continued_on, laptopName())) } }

    override fun onRemote(command: RemoteCommand) {
        when (command) {
            RemoteCommand.Play -> player { resume() }
            RemoteCommand.Pause -> player { pause() }
            RemoteCommand.Next -> player { next() }
            RemoteCommand.Previous -> player { previous() }
            is RemoteCommand.Seek -> player { seekTo(command.positionMs) }
            is RemoteCommand.PlayOn -> command.songs.mapNotNull { it.track() }.takeIf { it.isNotEmpty() }?.let { tracks ->
                player { playCollection(tracks, 0, string(R.string.wifi_sync_from_laptop, laptopName())) } }
            is RemoteCommand.AddToQueue -> command.songs.mapNotNull { it.track() }.takeIf { it.isNotEmpty() }?.let { tracks ->
                player { (this as? MusicPlaybackGateway)?.enqueueSongs(tracks) }
                post { onNotice(string(R.string.wifi_sync_added_from, tracks.size, laptopName())) } }
            is RemoteCommand.SleepTimer -> {
                onSleepTimer(command.endsAt)
                val minutes = if (command.endsAt <= 0) 0 else ((command.endsAt - clock() + 59_999) / 60_000).coerceIn(1, 1440).toInt()
                if (command.endsAt <= 0 || command.endsAt > clock()) player { setSleepTimer(minutes) }
            }
            is RemoteCommand.CallStarted -> post {
                val p = playback() ?: return@post
                resumeAfterCall = command.resumeAfter && p.state.playing
                if (p.state.playing) p.pause()
            }
            RemoteCommand.CallEnded -> post { if (resumeAfterCall) { resumeAfterCall = false; playback()?.resume() } }
        }
    }

    override fun onNowPlaying(now: NowPlaying?) { laptopPlaying = now }

    override fun onOtherPlaying() = player { if (state.playing) pause() }

    override fun onClosed(failure: SyncFailure?) { closed = failure; laptopPlaying = null }
}

/** A song of this phone's queue as it travels; null for one that is only on this phone (its files) or live. */
internal fun QueueEntry.syncSong(): SyncSong? = mediaId.removePrefix("yt:").takeIf { mediaId.startsWith("yt:") && it.matches(SYNC_VIDEO_ID) }
    ?.let { SyncSong(it, title.take(180), artist.take(180), artworkUrl.orEmpty().take(500), durationMs ?: 0) }

internal fun ProviderTrack.syncSong() = SyncSong(videoId, title.take(180), artist.take(180), artworkUrl.orEmpty().take(500), durationMs ?: 0)

/** The song as this phone plays it: its own stream is fetched by id; the title shows until the player's lookup answers. */
internal fun SyncSong.track(): ProviderTrack? = id.takeIf { it.matches(SYNC_VIDEO_ID) }?.let {
    ProviderTrack(it, title.take(180), artist.take(180), artworkUrl.takeIf { url -> url.startsWith("https://") } ?: providerArtworkUrl(it),
        durationMs = durationMs.takeIf { d -> d > 0 })
}

private val SYNC_VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

/**
 * What this phone hands to the laptop (item 21): its queue from YouTube Music, the current song and where it is. Null
 * when the current song cannot travel (a file on this phone, a live stream). At most 2,000 songs, around the current one.
 */
internal fun handoffFrom(state: PlaybackUiState, account: String): HandoffState? {
    if (state.live || state.queue.isEmpty()) return null
    val current = state.queue.getOrNull(state.index)?.syncSong() ?: return null
    val before = state.queue.take(state.index).mapNotNull { it.syncSong() }.takeLast(500)
    val after = state.queue.drop(state.index + 1).mapNotNull { it.syncSong() }.take(1_499)
    return HandoffState(before + current + after, before.size, state.positionMs.coerceAtLeast(0), state.shuffle, syncRepeat(state.repeat), account)
}

/** What this phone plays, for the laptop's remote screen and lyrics screen (items 26 and 33); null when it plays nothing. */
internal fun nowPlayingFrom(state: PlaybackUiState, now: Long): NowPlaying? {
    val id = state.mediaId.removePrefix("yt:").takeIf { state.mediaId.startsWith("yt:") } ?: return null
    return NowPlaying(id, state.title, state.artist, state.artworkUrl.orEmpty(), state.positionMs, state.durationMs, state.playing, now)
}

internal fun syncRepeat(playerRepeat: Int) = when (playerRepeat) {
    Player.REPEAT_MODE_ONE -> HandoffState.REPEAT_ONE; Player.REPEAT_MODE_ALL -> HandoffState.REPEAT_ALL; else -> HandoffState.REPEAT_OFF
}
internal fun playerRepeat(syncRepeat: Int) = when (syncRepeat) {
    HandoffState.REPEAT_ONE -> Player.REPEAT_MODE_ONE; HandoffState.REPEAT_ALL -> Player.REPEAT_MODE_ALL; else -> Player.REPEAT_MODE_OFF
}
