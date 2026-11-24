package com.musicglass.personal

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import com.musicglass.sync.CopiedSettings
import com.musicglass.sync.FrameLink
import com.musicglass.sync.HandoffState
import com.musicglass.sync.NowPlaying
import com.musicglass.sync.PhoneSync
import com.musicglass.sync.QueueEdit
import com.musicglass.sync.QueueEditResult
import com.musicglass.sync.QueueSnapshot
import com.musicglass.sync.RemoteCommand
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncPeerHandler
import com.musicglass.sync.SyncRecord
import com.musicglass.sync.SyncSession
import com.musicglass.sync.SyncSong
import org.json.JSONArray
import org.json.JSONObject

/**
 * Wi-Fi sync Phases 3 and 4 on the phone: what the laptop sends, done on the phone's player. Handoff plays the laptop's
 * queue from where it was (plan 21–24); remote commands play, pause, skip, seek, replace or add to the queue, set the
 * sleep timer and pause for a call (25–32); the latest device to press play wins (28). [post] runs on the main thread.
 */
internal class PhoneSyncHandler(private val playback: () -> PlaybackGateway?, private val post: (() -> Unit) -> Unit,
    private val laptopName: () -> String, private val onNotice: (String) -> Unit = {}, private val onSyncedData: (Int) -> Unit = {},
    private val onBackground: (String) -> Unit = {}, private val onSleepTimer: (Long) -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
    private val onSyncedRecords: (List<SyncRecord>) -> Unit = {},
    private val onLinkError: (SyncFailure) -> Unit = {},
    private val onQueueSnapshot: (QueueSnapshot) -> Unit = {},
    private val onQueueUnavailableCallback: () -> Unit = {},
    private val onQueueEditResultCallback: (QueueEditResult) -> Unit = {},
    private val onQueueWatchCallback: (Boolean) -> Boolean = { false },
    private val onQueueEditCallback: (QueueEdit) -> QueueEditResult = { QueueEditResult.off(it) },
    private val onRequestHandoff: () -> Unit = {},
    private val onSetVolume: (Float) -> Unit = {},
    private val onStartLocal: () -> Unit = {},
    private val onRemoteStopped: () -> Unit = {},
    private val onProjectLyrics: () -> Unit = {},
    private val finishHandoff: ((String, String, () -> Unit) -> Unit)? = null) : SyncPeerHandler {
    /** What the laptop plays now, for the Wi-Fi sync screen; null when it plays nothing. */
    var laptopPlaying by mutableStateOf<NowPlaying?>(null); private set
    /** Receiver monotonic timestamp when [laptopPlaying] arrived, to eliminate cross-device wall-clock skew. */
    var laptopPlayingReceivedAtNanos by mutableLongStateOf(0L); private set
    @Volatile var closed: SyncFailure? = null; private set
    /** Paused for a call that the laptop said to resume after (item 32). */
    @Volatile private var resumeAfterCall = false

    private fun player(block: PlaybackGateway.() -> Unit) = post { playback()?.block() }

    override fun onSynced(applied: List<SyncRecord>) { onSyncedData(applied.size); onSyncedRecords(applied) }

    override fun onSettingsCopied(values: Map<String, String>) {
        // A one-time copy (item 20). The equalizer, crossfade and Automix are kept in each app's own form, so only the
        // background, whose keys both apps share, is taken here.
        values[CopiedSettings.BACKGROUND]?.let { key ->
            post { onBackground(key); onNotice(string(R.string.wifi_sync_settings_received, laptopName())) }
        }
    }

    override fun onHandoff(state: HandoffState): Boolean = applyHandoff(state, null)

    override fun onHandoff(state: HandoffState, onTaken: () -> Unit) {
        if (finishHandoff == null) super.onHandoff(state, onTaken)
        else applyHandoff(state, onTaken)
    }

    private fun applyHandoff(state: HandoffState, onTaken: (() -> Unit)?): Boolean {
        val converted = state.queue.map { it.track() }
        if (converted[state.index] == null) { post { onNotice(string(R.string.wifi_sync_handoff_failed, laptopName())) }; return false }
        val tracks = converted.filterNotNull()
        val index = converted.take(state.index).count { it != null }
        player {
            val previousEntry = this.state.playback.queueItemId
            onStartLocal()
            playHandoff(tracks, index, string(R.string.wifi_sync_from_laptop, laptopName()), state.positionMs, state.shuffle, playerRepeat(state.repeat))
            if (onTaken != null && finishHandoff != null) finishHandoff(state.song.id, previousEntry) {
                onTaken()
                onNotice(string(R.string.wifi_sync_continued_here, laptopName()))
            } else onNotice(string(R.string.wifi_sync_continued_here, laptopName()))
        }
        return true
    }

    override fun onHandedOff() { player { pause() }; post { onNotice(string(R.string.wifi_sync_continued_on, laptopName())) } }

    override fun onRemote(command: RemoteCommand) {
        when (command) {
            RemoteCommand.RequestHandoff -> post(onRequestHandoff)
            is RemoteCommand.SetVolume -> post { onSetVolume(command.volume) }
            RemoteCommand.ToggleShuffle -> player { toggleShuffle() }
            RemoteCommand.CycleRepeat -> player { cycleRepeat() }
            RemoteCommand.ProjectLyrics -> post(onProjectLyrics)
            RemoteCommand.Play -> player { onStartLocal(); resume() }
            RemoteCommand.Pause -> player { pause() }
            RemoteCommand.Next -> player { next() }
            RemoteCommand.Previous -> player { previous() }
            is RemoteCommand.Seek -> player { seekTo(command.positionMs) }
            is RemoteCommand.PlayOn -> command.songs.mapNotNull { it.track() }.takeIf { it.isNotEmpty() }?.let { tracks ->
                player { onStartLocal(); playCollection(tracks, 0, string(R.string.wifi_sync_from_laptop, laptopName())) } }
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

    override fun onNowPlaying(now: NowPlaying?) {
        laptopPlayingReceivedAtNanos = if (now != null) System.nanoTime() else 0L
        laptopPlaying = now
        if (now == null) post { if (laptopPlaying == null) onRemoteStopped() }
    }

    // Owner, 24 November 2026: phone and laptop can play independently; only explicit handoff pauses the other device.
    override fun onOtherPlaying() = Unit

    override fun onQueueWatch(on: Boolean): Boolean = onQueueWatchCallback(on)

    override fun onQueue(snapshot: QueueSnapshot) { onQueueSnapshot(snapshot) }

    override fun onQueueUnavailable() { onQueueUnavailableCallback() }

    override fun onQueueEdit(edit: QueueEdit): QueueEditResult = onQueueEditCallback(edit)

    override fun onQueueEditResult(result: QueueEditResult) { onQueueEditResultCallback(result) }

    override fun onClosed(failure: SyncFailure?) { closed = failure; laptopPlaying = null; laptopPlayingReceivedAtNanos = 0L; if (failure != null) onLinkError(failure) }
}

/**
 * Plan item 20: gathers the phone's selected device settings for a one-time copy to the laptop. Device settings never
 * sync automatically; this snapshot is sent once on demand.
 */
internal fun phoneCopyableSettings(context: Context, choices: Set<String> = CopiedSettings.names): Map<String, String> = buildMap {
    val app = context.applicationContext
    if (CopiedSettings.BACKGROUND in choices) put(CopiedSettings.BACKGROUND, AccessibilitySettings(app).background.key)
    val crossfade = CrossfadeSettings.get(app)
    if (CopiedSettings.CROSSFADE in choices) put(CopiedSettings.CROSSFADE, JSONObject()
        .put("enabled", crossfade.enabled).put("seconds", crossfade.seconds).put("mode", crossfade.mode.wire).toString())
    if (CopiedSettings.AUTOMIX in choices) put(CopiedSettings.AUTOMIX, JSONObject()
        .put("enabled", crossfade.enabled && crossfade.mode == BlendMode.Automix).put("mode", crossfade.mode.wire).toString())
    if (CopiedSettings.EQUALIZER in choices) {
        val eq = EqualizerSettings.read(EqualizerSettings.prefs(app))
        put(CopiedSettings.EQUALIZER, JSONObject()
            .put("enabled", eq.enabled).put("mode", eq.mode.key).put("preset", eq.preset)
            .put("toneX", eq.toneX).put("toneY", eq.toneY).put("focused", eq.focused).put("balance", eq.balance.toDouble())
            .put("manual", JSONArray(eq.manual.map { it.toDouble() })).toString())
    }
}

/** Plan item 20: sends a one-time settings copy to [laptop] over a short-lived connection when no live link is open. */
internal fun copySettingsOnce(store: WifiSyncStore, laptop: PairedLaptop, found: FoundLaptop?, values: Map<String, String>,
    open: (String, Int) -> FrameLink = WifiSyncSocket::open) {
    val host = found?.host ?: laptop.host ?: throw SyncUnreachable(null)
    val port = found?.port ?: laptop.port ?: throw SyncUnreachable(null)
    val peer = store.peer(laptop.id) ?: throw SyncFailure.UnknownDevice()
    val link = open(host, port)
    try {
        val (channel, name) = PhoneSync.connect(link, store.identity(), peer)
        store.connected(laptop.id, name, host, port)
        val session = SyncSession(laptop.id, channel, link, store = null, handler = object : SyncPeerHandler {})
        session.copySettings(values)
        session.close()
    } catch (e: Exception) {
        store.recordError(laptop.id, wifiSyncProblem(e))
        throw e
    } finally { link.close() }
}

/**
 * Plan item 24: decides when to show the "Continue on laptop?" prompt after the phone joins Wi-Fi while playing.
 * Pure state machine so joining/leaving Wi-Fi, deduping per arrival, and non-transferable tracks are unit-tested.
 */
internal class WifiHandoffPromptState(initialOnWifi: Boolean = false, private val windowMs: Long = 2 * 60_000L) {
    private var onWifi = initialOnWifi
    private var joinedWifiAt = 0L
    private var dismissedForJoin = false
    var offered by mutableStateOf<PairedLaptop?>(null); private set

    /** Called when Android reports Wi-Fi availability changed. Joining while [playing] opens the arrival window. */
    fun wifiChanged(nowOnWifi: Boolean, playing: Boolean, now: Long = System.currentTimeMillis()) {
        if (!nowOnWifi) {
            onWifi = false; joinedWifiAt = 0L; dismissedForJoin = false; offered = null
            return
        }
        if (!onWifi) {
            onWifi = true; dismissedForJoin = false
            joinedWifiAt = if (playing) now else 0L
        }
    }

    /** Re-evaluates whether [laptop] should be offered for handoff given current playback and sync state. */
    fun update(laptop: PairedLaptop?, playing: Boolean, transferable: Boolean, syncEnabled: Boolean, now: Long = System.currentTimeMillis()) {
        if (!syncEnabled || !onWifi || laptop == null || !playing || !transferable) { offered = null; return }
        if (dismissedForJoin || joinedWifiAt <= 0L) return
        if (now - joinedWifiAt <= windowMs) offered = laptop
    }

    fun dismiss() { dismissedForJoin = true; offered = null }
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
internal fun handoffFrom(state: PlaybackUiState, account: String, positionMs: Long = state.positionMs): HandoffState? {
    if (state.live || state.queue.isEmpty()) return null
    val current = state.queue.getOrNull(state.index)?.syncSong() ?: return null
    val before = state.queue.take(state.index).mapNotNull { it.syncSong() }.takeLast(500)
    val after = state.queue.drop(state.index + 1).mapNotNull { it.syncSong() }.take(1_499)
    return HandoffState(before + current + after, before.size, positionMs.coerceAtLeast(0), state.shuffle, syncRepeat(state.repeat), account)
}

/** What this phone plays, for the laptop's remote screen and lyrics screen (items 26 and 33); null when it plays nothing. */
internal fun nowPlayingFrom(state: PlaybackUiState, now: Long, positionMs: Long = state.positionMs,
    volume: Float = -1f): NowPlaying? {
    val id = state.mediaId.removePrefix("yt:").takeIf { state.mediaId.startsWith("yt:") } ?: return null
    return NowPlaying(id, state.title, state.artist, state.artworkUrl.orEmpty(), positionMs.coerceAtLeast(0), state.durationMs, state.playing, now,
        state.shuffle, syncRepeat(state.repeat), volume)
}

internal fun syncRepeat(playerRepeat: Int) = when (playerRepeat) {
    Player.REPEAT_MODE_ONE -> HandoffState.REPEAT_ONE; Player.REPEAT_MODE_ALL -> HandoffState.REPEAT_ALL; else -> HandoffState.REPEAT_OFF
}
internal fun playerRepeat(syncRepeat: Int) = when (syncRepeat) {
    HandoffState.REPEAT_ONE -> Player.REPEAT_MODE_ONE; HandoffState.REPEAT_ALL -> Player.REPEAT_MODE_ALL; else -> Player.REPEAT_MODE_OFF
}
