package com.musicglass.personal

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.musicglass.sync.FrameLink
import com.musicglass.sync.PhoneSync
import com.musicglass.sync.RemoteCommand
import com.musicglass.sync.SyncSession
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Wi-Fi sync on the phone, the open link (plan items 15 and 21–32): one session with one paired laptop while Riff is in
 * front or playing, carrying data changes as they happen, handoff and remote control. Network work runs on its own
 * thread; the state below is read by the screens.
 */
internal class WifiSyncLink(private val context: Context, private val playback: PlaybackGateway, onNotice: (String) -> Unit,
    onBackground: (String) -> Unit = {}, private val open: (String, Int) -> FrameLink = WifiSyncSocket::open) {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { Thread(it, "riff-wifi-link").apply { isDaemon = true } }
    private val store = WifiSyncStore.get(context)
    /** The laptop this phone is linked to now; null when there is none. */
    var connected by mutableStateOf<PairedLaptop?>(null); private set
    @Volatile private var session: SyncSession? = null
    private var data: PhoneSyncStore? = null
    val handler = PhoneSyncHandler({ playback }, { main.post(it) }, { connected?.name.orEmpty() }, onNotice,
        onSyncedData = { connected?.id?.let(store::synced) }, onBackground = onBackground, onSleepTimer = { sleepEndsAt = it })
    private var lastPlaying = false
    private var lastSentAt = 0L
    private var lastSong = ""
    /** The shared sleep timer's end as last sent or taken (item 31), so a timer the laptop set is not sent back. */
    @Volatile var sleepEndsAt = 0L

    /** Connects to [laptop] at the address it last answered on; blocking, so call on I/O. False when it is not reached. */
    fun connect(laptop: PairedLaptop): Boolean {
        if (session?.open == true) return true
        val host = laptop.host ?: return false; val port = laptop.port ?: return false
        val peer = store.peer(laptop.id) ?: return false
        val link = runCatching { open(host, port) }.getOrNull() ?: return false
        return try {
            val (channel, name) = PhoneSync.connect(link, store.identity(), peer)
            store.connected(laptop.id, name, host, port)
            val data = phoneSyncStore(context).also { it.refresh(); this.data = it }
            val s = SyncSession(laptop.id, channel, link, data, handler)
            session = s
            main.post { connected = laptop.copy(name = name) }
            Thread({
                s.run()
                main.post { if (session === s) { session = null; connected = null } }
            }, "riff-wifi-session").apply { isDaemon = true }.start()
            true
        } catch (e: Exception) { link.close(); false }
    }

    fun close() { val s = session; session = null; connected = null; if (s != null) io.execute { s.close() } }

    private fun send(block: (SyncSession) -> Unit) { val s = session ?: return; io.execute { runCatching { block(s) } } }

    /** Item 15: what changed here goes across while linked; the stores are compared again first. */
    fun pushChanges() = send { s -> data?.refresh(); s.push() }

    /** Item 21: hands this phone's queue to the laptop; it pauses here once the laptop has taken it. False when it cannot travel. */
    fun handOff(): Boolean {
        val owner = YouTubeMusicProvider.shared(context).storageScopeKey()
        val account = when (owner) { DEVICE_LOCAL_SCOPE_KEY -> SYNC_ACCOUNT_DEVICE; GUEST_SCOPE_KEY -> SYNC_ACCOUNT_GUEST; else -> exportScopeDigest(context, owner) }
        val state = handoffFrom(playback.state, account) ?: return false
        send { it.handoff(state) }
        return true
    }

    fun playOn(tracks: List<ProviderTrack>) = send { it.remote(RemoteCommand.PlayOn(tracks.map { t -> t.syncSong() })) }
    fun addToQueue(tracks: List<ProviderTrack>) = send { it.remote(RemoteCommand.AddToQueue(tracks.map { t -> t.syncSong() })) }
    fun remote(command: RemoteCommand) = send { it.remote(command) }

    /**
     * Fed the player's state on the main thread: tells the laptop when this phone starts playing, so it pauses (item 28),
     * and what it plays, on each change of song or play state and at most every 5 s otherwise (items 26 and 33).
     */
    fun onPlayback(state: PlaybackUiState, now: Long = System.currentTimeMillis()) {
        if (session == null) return
        if (state.playing && !lastPlaying) send { it.playing() }
        // Item 31: a sleep timer set here is set on the laptop too. The deadline is on the phone's own clock.
        val ends = if (state.sleepDeadlineMs > 0) now + (state.sleepDeadlineMs - android.os.SystemClock.elapsedRealtime()) else 0L
        if ((ends == 0L) != (sleepEndsAt == 0L) || kotlin.math.abs(ends - sleepEndsAt) > 90_000) { sleepEndsAt = ends; send { it.remote(RemoteCommand.SleepTimer(ends)) } }
        val changed = state.playing != lastPlaying || state.mediaId != lastSong
        lastPlaying = state.playing; lastSong = state.mediaId
        if (!changed && now - lastSentAt < 5_000) return
        lastSentAt = now
        val playing = nowPlayingFrom(state, now)
        send { it.nowPlaying(playing) }
    }

    fun shutdown() { close(); io.shutdown() }
}

/** The shell's link, for the menus that send to the laptop; null when Wi-Fi sync is hidden or nothing is linked yet. */
internal var wifiSyncLink by mutableStateOf<WifiSyncLink?>(null)

/**
 * Keeps the link while Riff is in front or playing (plan, "battery"): it connects to the most recently connected
 * paired laptop when Riff comes to the front, tries again every minute while it is not reached, sends what changed each
 * minute while linked, and closes when Riff
 * goes to the back with nothing playing.
 */
@Composable internal fun WifiSyncLinkHost(playback: PlaybackGateway, onNotice: (String) -> Unit) {
    if (!wifiSyncShown) return
    val context = LocalContext.current
    val look = LocalAccessibilitySettings.current
    val link = remember(playback) { WifiSyncLink(context, playback, onNotice, onBackground = { look.updateBackground(ShellBackground.of(it)) }) }
    var front by remember { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, link) {
        wifiSyncLink = link
        val observer = LifecycleEventObserver { _, event ->
            when (event) { Lifecycle.Event.ON_START -> front = true; Lifecycle.Event.ON_STOP -> front = false; else -> Unit }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); if (wifiSyncLink === link) wifiSyncLink = null; link.shutdown() }
    }
    val wanted = front || playback.state.playing
    LaunchedEffect(wanted, link) {
        if (!wanted) { link.close(); return@LaunchedEffect }
        while (true) {
            // Changes made here go across each minute while linked (item 15); a dropped link is tried again.
            if (link.connected != null) link.pushChanges()
            else WifiSyncStore.get(context).laptops().maxByOrNull { it.connectedAt }?.let { laptop -> withContext(Dispatchers.IO) { link.connect(laptop) } }
            delay(60_000)
        }
    }
    val state = playback.state
    LaunchedEffect(state.playing, state.mediaId, state.positionMs / 5_000, state.sleepDeadlineMs, link.connected) { link.onPlayback(state) }
    // Item 32: a call on the phone pauses the laptop, which plays on after it. Android's audio mode says so without a permission.
    DisposableEffect(link) {
        val audio = context.getSystemService(android.media.AudioManager::class.java)
        var inCall = false
        val listener = android.media.AudioManager.OnModeChangedListener { mode ->
            val now = mode == android.media.AudioManager.MODE_RINGTONE || mode == android.media.AudioManager.MODE_IN_CALL || mode == android.media.AudioManager.MODE_IN_COMMUNICATION
            if (now != inCall) { inCall = now; link.remote(if (now) RemoteCommand.CallStarted(resumeAfter = true) else RemoteCommand.CallEnded) }
        }
        audio?.addOnModeChangedListener(context.mainExecutor, listener)
        onDispose { audio?.removeOnModeChangedListener(listener) }
    }
}

/** "Continue on laptop" in the player's options (item 21), while a laptop is linked and the song can travel. */
@Composable internal fun ContinueOnLaptopAction(onNotice: (String) -> Unit, onDismiss: () -> Unit) {
    val link = wifiSyncLink ?: return
    val laptop = link.connected ?: return
    SongActionItem(string(R.string.wifi_sync_continue_on, laptop.name)) {
        onDismiss(); uiHaptic()
        if (!link.handOff()) onNotice(string(R.string.wifi_sync_cannot_hand_off))
    }
}

/** "Play on laptop" and "Add to laptop's queue" (item 25) in a song's options, while a laptop is linked. */
@Composable internal fun SendToLaptopActions(track: ProviderTrack?, onDismiss: () -> Unit) {
    val link = wifiSyncLink ?: return
    val laptop = link.connected ?: return
    if (track == null || track.isLive) return
    SongActionItem(string(R.string.wifi_sync_play_on, laptop.name)) { onDismiss(); uiHaptic(); link.playOn(listOf(track)) }
    SongActionItem(string(R.string.wifi_sync_queue_on, laptop.name)) { onDismiss(); uiHaptic(); link.addToQueue(listOf(track)) }
}
