package com.musicglass.personal

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.provider.Settings
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.musicglass.sync.FrameLink
import com.musicglass.sync.NowPlaying
import com.musicglass.sync.PhoneSync
import com.musicglass.sync.QueueEdit
import com.musicglass.sync.QueueEditResult
import com.musicglass.sync.RemoteCommand
import com.musicglass.sync.SyncSession
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Wi-Fi sync on the phone, the open link (plan items 15 and 21–32): one session with one paired laptop while Riff is in
 * front or playing, carrying data changes as they happen, handoff and remote control. Network work runs on its own
 * thread; the state below is read by the screens.
 */
internal class WifiSyncLink(private val context: Context, private val playback: PlaybackGateway, onNotice: (String) -> Unit,
    onBackground: (String) -> Unit = {}, private val open: (String, Int) -> FrameLink = WifiSyncSocket::open,
    private val store: WifiSyncStore = WifiSyncStore.get(context),
    private val dataStore: () -> PhoneSyncStore? = { phoneSyncStore(context) }) {
    private val main = Handler(Looper.getMainLooper())
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var incomingHandoff: Job? = null
    private val io = Executors.newSingleThreadExecutor { Thread(it, "riff-wifi-link").apply { isDaemon = true } }
    /** The laptop this phone is linked to now; null when there is none. */
    var connected by mutableStateOf<PairedLaptop?>(null); private set
    /** Touch remote (plan item 34): latest laptop queue snapshot, optimistic pending edits, and availability. */
    val remoteQueue = RemoteQueueState()
    var controllingLaptop by mutableStateOf(false)
        private set
    /** True while showing lyrics projected from the laptop without pausing phone playback or taking control. */
    var projectedLyrics by mutableStateOf(false)
        private set
    var projectLyricsRequest by mutableIntStateOf(0)
        private set
    private val audio = context.getSystemService(AudioManager::class.java)

    fun controlLaptop(control: Boolean) {
        controllingLaptop = control && connected != null && handler.laptopPlaying != null
        if (controllingLaptop) projectedLyrics = false
        if (controllingLaptop && playback.state.wantsPlayback) playback.pause()
    }

    /** Whether this phone is playing now; the Wi-Fi sync page picks its main action by it. */
    val phonePlaying: Boolean get() = playback.state.playing

    fun clearProjectedLyrics() { projectedLyrics = false }

    fun openProjectedLyrics() {
        if (connected != null && handler.laptopPlaying != null) {
            projectedLyrics = true
            projectLyricsRequest++
        }
    }

    fun canProjectToLaptop(): Boolean =
        session?.open == true && !controllingLaptop && nowPlayingFrom(playback.state, 0L) != null

    /** Opens synced lyrics for this phone's current song on the laptop without pausing or handing off control. */
    fun projectLyricsToLaptop(): Boolean {
        if (!canProjectToLaptop()) return false
        onPlayback(playback.state, force = true)
        remote(RemoteCommand.ProjectLyrics)
        return true
    }

    private fun localVolume(): Float {
        val manager = audio ?: return -1f
        if (manager.isVolumeFixed) return -1f
        val stream = AudioManager.STREAM_MUSIC
        val maximum = manager.getStreamMaxVolume(stream)
        return if (maximum > 0) manager.getStreamVolume(stream).toFloat() / maximum else -1f
    }

    private fun setLocalVolume(fraction: Float) {
        val manager = audio ?: return
        if (manager.isVolumeFixed) return
        val stream = AudioManager.STREAM_MUSIC
        val steps = manager.getStreamMaxVolume(stream)
        runCatching { manager.setStreamVolume(stream, (fraction * steps).roundToInt().coerceIn(0, steps), 0) }
        onPlayback(playback.state, force = true)
    }

    fun watchLocalVolume(): () -> Unit {
        val observer = object : ContentObserver(main) {
            override fun onChange(selfChange: Boolean) { onPlayback(playback.state) }
        }
        context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
        return { context.contentResolver.unregisterContentObserver(observer) }
    }
    @Volatile private var session: SyncSession? = null
    @Volatile private var watchingQueue = false
    /** Phase 7: reverse touch remote (laptop watches and edits the phone's queue); on (owner, 26 November 2026). */
    @Volatile var reverseTouchRemoteEnabled: Boolean = true
    /** One connect at a time: a second one opened a duplicate authenticated session over the first (AND-WIFI-04). */
    private val connecting = java.util.concurrent.atomic.AtomicBoolean(false)
    /** Bumped by [close]; work that started under an older generation must not install its session. */
    private val generation = AtomicLong(0)
    private val nextEditId = AtomicLong(0)
    private var data: PhoneSyncStore? = null
    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }
    private fun <T> onMainSync(fallback: T, block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        val latch = java.util.concurrent.CountDownLatch(1)
        var result: T = fallback
        main.post { try { result = block() } finally { latch.countDown() } }
        return if (latch.await(1_500, java.util.concurrent.TimeUnit.MILLISECONDS)) result else fallback
    }
    internal val phoneQueueServer = PhoneQueueServer(
        playback = { playback },
        sendSnapshot = { snap -> send { it.sendQueue(snap) } },
        runSync = { block -> onMainSync(QueueEditResult("", QueueEditResult.Status.REFUSED, -1L), block) },
        enabled = { reverseTouchRemoteEnabled },
        blendLocked = { st, pos -> isBlendLockedForQueueEdit(st, pos, CrossfadeSettings.get(context).enabled) },
        scheduleFlush = { delayMs, action -> main.postDelayed(action, delayMs) },
    )
    val handler = PhoneSyncHandler({ playback }, { main.post(it) }, { connected?.name.orEmpty() }, onNotice,
        onBackground = onBackground, onSleepTimer = { sleepEndsAt = it },
        onSyncedRecords = { applied ->
            connected?.id?.let { id ->
                store.recordSync(id, 0, applied.size, syncChangeSummary(0, applied.size, applied.map { it.kind }))
            }
        },
        onLinkError = { failure -> connected?.id?.let { id -> store.recordError(id, wifiSyncProblem(failure)) } },
        onQueueSnapshot = { snap ->
            main.post {
                remoteQueue.onSnapshot(snap)
                if (!watchingQueue) send { it.watchQueue(false) }
            }
        },
        onQueueUnavailableCallback = { main.post { remoteQueue.onUnavailable() } },
        onQueueEditResultCallback = { res ->
            main.post {
                when (remoteQueue.onEditResult(res)) {
                    QueueEditResult.Status.GONE -> onNotice(string(R.string.wifi_sync_remote_edit_gone))
                    QueueEditResult.Status.REFUSED -> onNotice(string(R.string.wifi_sync_remote_edit_refused))
                    QueueEditResult.Status.OFF -> onNotice(string(R.string.wifi_sync_remote_queue_off, connected?.name.orEmpty()))
                    else -> Unit
                }
            }
        },
        onQueueWatchCallback = { on -> phoneQueueServer.onQueueWatch(on) },
        onQueueEditCallback = { edit -> phoneQueueServer.onQueueEdit(edit) },
        onRequestHandoff = { handOff() },
        onSetVolume = ::setLocalVolume,
        onStartLocal = { controlLaptop(false) },
        onRemoteStopped = { controlLaptop(false); clearProjectedLyrics() },
        onProjectLyrics = { openProjectedLyrics() },
        finishHandoff = if (playback is MusicPlaybackGateway) { id, prior, taken ->
            incomingHandoff?.cancel()
            incomingHandoff = mainScope.launch {
                val accepted = withTimeoutOrNull(30_000) {
                    snapshotFlow { playback.state }.first {
                        it.playing && it.mediaId == "yt:$id" &&
                            it.playback.queueItemId.isNotBlank() && it.playback.queueItemId != prior
                    }
                }
                if (accepted != null) taken() else onNotice(string(R.string.wifi_sync_handoff_failed, connected?.name.orEmpty()))
            }
        } else null)
    private var lastPlaying = false
    private var lastSent: NowPlaying? = null
    /** The shared sleep timer's end as last sent or taken (item 31), so a timer the laptop set is not sent back. */
    @Volatile var sleepEndsAt = 0L

    /** Connects to [laptop] at [hostOverride]:[portOverride] or its saved address; blocking, so call on I/O. */
    fun connect(laptop: PairedLaptop, hostOverride: String? = null, portOverride: Int? = null): Boolean {
        if (!store.canSync(laptop.id)) return false
        if (session?.open == true) return true
        // Single-flight: the caller runs on I/O and is not interrupted by a cancelled coroutine, so two of them could
        // authenticate over each other and leave the loser's reader running (AND-WIFI-04).
        if (!connecting.compareAndSet(false, true)) return false
        val ticket = generation.get()
        fun superseded() = generation.get() != ticket
        try {
            val host = hostOverride?.takeIf(String::isNotBlank) ?: laptop.host ?: return false
            val port = portOverride?.takeIf { it in 1..65535 } ?: laptop.port ?: return false
            val peer = store.peer(laptop.id) ?: return false
            val link = runCatching { open(host, port) }.getOrNull() ?: return false
            if (superseded()) { link.close(); return false }
            return try {
                val (channel, name) = PhoneSync.connect(link, store.identity(), peer)
                val syncData = dataStore()?.also { it.refresh(); this.data = it }
                val s = SyncSession(laptop.id, channel, link, syncData, handler)
                // Closing the link while this was blocked must not leave an orphan session behind.
                if (superseded()) { link.close(); return false }
                // The session is installed before the store is told, so the recomposition that follows sees it.
                session = s
                store.connected(laptop.id, name, host, port)
                main.post {
                    if (session !== s) return@post
                    remoteQueue.reset(); phoneQueueServer.reset()
                    connected = laptop.copy(name = name, host = host, port = port)
                    lastSent = null
                    lastPlaying = playback.state.playing
                    onPlayback(playback.state, force = true)
                }
                Thread({
                    s.run()
                    main.post { if (session === s) { session = null; incomingHandoff?.cancel(); connected = null; watchingQueue = false; controlLaptop(false); clearProjectedLyrics(); remoteQueue.reset(); phoneQueueServer.reset() } }
                }, "riff-wifi-session").apply { isDaemon = true }.start()
                // Probe touch-remote support once on connect: if the laptop accepts, onQueueSnapshot marks acceptedOnce and
                // unsubscribes right away unless the remote screen is open; if off, queue_unavailable keeps the entry hidden.
                send { it.watchQueue(true) }
                true
            } catch (cancelled: CancellationException) {
                link.close()
                throw cancelled
            } catch (e: Exception) { store.recordError(laptop.id, wifiSyncProblem(e)); link.close(); false }
        } finally { connecting.set(false) }
    }

    fun close() {
        generation.incrementAndGet()
        val s = session; session = null; watchingQueue = false; phoneQueueServer.reset()
        onMain { incomingHandoff?.cancel(); connected = null; controlLaptop(false); clearProjectedLyrics(); remoteQueue.reset() }
        if (s != null) io.execute { s.close() }
    }

    private fun send(block: (SyncSession) -> Unit) { val s = session ?: return; io.execute { runCatching { block(s) } } }

    /** Item 15: what changed here goes across while linked; the stores are compared again first. */
    fun pushChanges() = send { s ->
        val id = connected?.id ?: return@send
        if (!store.canSync(id)) return@send
        data?.refresh(); s.push()
    }

    /** Item 20: sends a one-time settings copy over the open link. Returns false if no session is open. */
    fun copySettings(values: Map<String, String>): Boolean {
        if (session == null || values.isEmpty()) return false
        send { it.copySettings(values) }
        return true
    }

    /** Item 21: hands this phone's queue to the laptop; it pauses here once the laptop has taken it. False when it cannot travel. */
    fun handOff(): Boolean {
        if (session?.open != true) return false
        val owner = YouTubeMusicProvider.shared(context).storageScopeKey()
        val account = when (owner) { DEVICE_LOCAL_SCOPE_KEY -> SYNC_ACCOUNT_DEVICE; GUEST_SCOPE_KEY -> SYNC_ACCOUNT_GUEST; else -> exportScopeDigest(context, owner) }
        val state = handoffFrom(playback.state, account, playback.currentPositionMs()) ?: return false
        send { it.handoff(state) }
        return true
    }

    fun playSelectionOnLaptop(tracks: List<ProviderTrack>, index: Int): Boolean {
        if (!controllingLaptop || session?.open != true || tracks.getOrNull(index)?.let { it.isLive || !it.isMusic } != false)
            return false
        playOn(tracks.drop(index).filter { !it.isLive && it.isMusic }.take(2_000))
        return true
    }

    fun playOn(tracks: List<ProviderTrack>) = send { it.remote(RemoteCommand.PlayOn(tracks.map { t -> t.syncSong() })) }
    fun addToQueue(tracks: List<ProviderTrack>) = send { it.remote(RemoteCommand.AddToQueue(tracks.map { t -> t.syncSong() })) }
    fun remote(command: RemoteCommand) = send { it.remote(command) }
    /** App-level keepalive so idle links do not trip SyncSession's idle timeout on either device. */
    fun ping() = send { it.ping() }

    /** Touch remote (item 34): start or stop watching the laptop's queue while the remote screen is open. */
    fun watchQueue(on: Boolean) {
        watchingQueue = on
        send { it.watchQueue(on) }
    }

    /** Touch remote (item 34): moves [entryId] just after [afterEntryId], or to the top when null. */
    fun moveQueueEntry(entryId: String, afterEntryId: String?): Boolean =
        submitQueueEdit { id, base -> QueueEdit.Move(id, base, entryId, afterEntryId) }

    /** Touch remote (item 34): removes [entryId] from the laptop's queue. */
    fun removeQueueEntry(entryId: String): Boolean =
        submitQueueEdit { id, base -> QueueEdit.Remove(id, base, entryId) }

    /** Touch remote (item 34): plays [entryId] now on the laptop. */
    fun jumpToQueueEntry(entryId: String): Boolean =
        submitQueueEdit { id, base -> QueueEdit.Jump(id, base, entryId) }

    /** Touch remote (item 34): moves [entryId] to play right after the laptop's current song. */
    fun playNextQueueEntry(entryId: String): Boolean =
        submitQueueEdit { id, base -> QueueEdit.PlayNext(id, base, entryId) }

    private fun submitQueueEdit(build: (String, Long) -> QueueEdit): Boolean {
        if (session == null) return false
        val base = remoteQueue.snapshot?.revision ?: return false
        val edit = build("e${nextEditId.incrementAndGet()}", base)
        onMain { remoteQueue.addPending(edit) }
        send { it.editQueue(edit) }
        return true
    }

    /**
     * Fed the player's state on the main thread: tells the laptop when this phone starts playing, so it pauses (item 28),
     * and what it plays, on each change of song, play state, or seek and at most every 5 s otherwise (items 26 and 33).
     */
    fun onPlayback(state: PlaybackUiState, positionMs: Long = playback.currentPositionMs(),
        now: Long = System.currentTimeMillis(), force: Boolean = false) {
        if (session == null) return
        val livePos = positionMs.coerceAtLeast(0L)
        if (state.playing && !lastPlaying) {
            controlLaptop(false)
        }
        lastPlaying = state.playing
        // Item 31: a sleep timer set here is set on the laptop too. The deadline is on the phone's own clock.
        val ends = if (state.sleepDeadlineMs > 0) now + (state.sleepDeadlineMs - android.os.SystemClock.elapsedRealtime()) else 0L
        if ((ends == 0L) != (sleepEndsAt == 0L) || kotlin.math.abs(ends - sleepEndsAt) > 90_000) { sleepEndsAt = ends; send { it.remote(RemoteCommand.SleepTimer(ends)) } }
        val playing = nowPlayingFrom(state, now, livePos, localVolume())
        val previous = lastSent
        val changed = previous?.copy(positionMs = livePos, sentAt = now) != playing
        val jumped = previous != null && kotlin.math.abs(livePos - previous.positionAt(now)) > 750
        if (force || changed || jumped || (state.playing && previous != null && now - previous.sentAt >= 5_000)) {
            lastSent = playing
            send { it.nowPlaying(playing) }
        }
        phoneQueueServer.onStateChanged(state)
    }

    fun shutdown() { close(); mainScope.cancel(); io.shutdown() }
}

/** The shell's link, for the menus that send to the laptop; null when Wi-Fi sync is hidden or nothing is linked yet. */
internal var wifiSyncLink by mutableStateOf<WifiSyncLink?>(null)

/** True when Android currently has a validated Wi-Fi network. */
internal fun isOnWifi(context: Context): Boolean = runCatching {
    val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return false
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
}.getOrDefault(false)

/** True when the phone has a local Wi-Fi or mobile-hotspot interface (e.g. phone hosting a hotspot over cellular). */
internal fun hasLocalLanInterface(): Boolean = runCatching {
    val ifaces = java.net.NetworkInterface.getNetworkInterfaces() ?: return false
    while (ifaces.hasMoreElements()) {
        val iface = ifaces.nextElement()
        if (!iface.isUp || iface.isLoopback) continue
        val name = iface.name.lowercase()
        if (name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("pdp")) continue
        val addrs = iface.inetAddresses
        while (addrs.hasMoreElements()) {
            val addr = addrs.nextElement()
            if (addr is java.net.Inet4Address && com.musicglass.sync.isLocalAddress(addr)) return true
        }
    }
    false
}.getOrDefault(false)

/**
 * Connects to [laptop] at its saved address first; when that fails on Wi-Fi (e.g. the laptop's LAN or hotspot IP
 * changed), runs a short mDNS browse and retries at the freshly announced endpoint.
 */
internal suspend fun connectWithMdnsFallback(
    laptop: PairedLaptop,
    onWifi: Boolean,
    tryConnect: suspend (String?, Int?) -> Boolean,
    discover: suspend (PairedLaptop) -> FoundLaptop?,
): Boolean {
    if (tryConnect(null, null)) return true
    if (!onWifi) return false
    val found = discover(laptop) ?: return false
    if (found.host.isBlank() || found.port !in 1..65535) return false
    if (found.host == laptop.host && found.port == laptop.port) return false
    return tryConnect(found.host, found.port)
}

/** Bounded mDNS browse for one paired [laptop]; stops discovery immediately on match or timeout. */
internal suspend fun discoverLaptopViaMdns(
    context: Context,
    laptop: PairedLaptop,
    timeoutMs: Long = 3_500L,
): FoundLaptop? {
    val result = CompletableDeferred<FoundLaptop?>()
    val discovery = WifiSyncDiscovery(context) { found ->
        val match = found.firstOrNull {
            it.host.isNotBlank() && it.port in 1..65535 &&
                (it.id == laptop.id || (it.id == null && it.name.equals(laptop.name, ignoreCase = true)))
        }
        if (match != null) result.complete(match)
    }
    return try {
        val started = withContext(Dispatchers.Main.immediate) { discovery.start() }
        if (!started) null else withTimeoutOrNull(timeoutMs) { result.await() }
    } finally {
        withContext(Dispatchers.Main.immediate) { discovery.stop() }
    }
}

/**
 * Keeps the link while Riff is in front or playing (plan, "battery"): it connects to the most recently connected
 * paired laptop when Riff comes to the front or joins Wi-Fi, tries again every minute while it is not reached, sends
 * what changed each minute while linked, and closes when Riff goes to the back with nothing playing or sync is off.
 * Also handles plan item 24 ("Continue on laptop?" prompt when joining Wi-Fi while playing).
 */
@Composable internal fun WifiSyncLinkHost(playback: PlaybackGateway, onNotice: (String) -> Unit) {
    if (!wifiSyncShown) return
    val context = LocalContext.current
    val look = LocalAccessibilitySettings.current
    val store = remember(context) { WifiSyncStore.get(context) }
    val storeRev by store.changes.collectAsStateWithLifecycle()
    val syncEnabled = remember(storeRev) { store.isSyncEnabled() }
    val link = remember(playback) { WifiSyncLink(context, playback, onNotice, onBackground = { look.updateBackground(ShellBackground.of(it)) }) }
    val handoffPrompt = remember(context) { WifiHandoffPromptState(initialOnWifi = isOnWifi(context)) }
    var wifiJoinTick by remember { mutableIntStateOf(0) }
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
    // Plan item 24: watch Wi-Fi transitions so joining home Wi-Fi while playing links immediately and offers handoff.
    DisposableEffect(context, link, handoffPrompt) {
        val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java)
        val main = Handler(Looper.getMainLooper())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                main.post {
                    handoffPrompt.wifiChanged(true, playback.state.playing)
                    wifiJoinTick++
                }
            }
            override fun onLost(network: Network) {
                main.post { handoffPrompt.wifiChanged(isOnWifi(context), playback.state.playing) }
            }
        }
        val registered = cm != null && runCatching {
            cm.registerNetworkCallback(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), callback)
        }.isSuccess
        onDispose { if (registered) runCatching { cm?.unregisterNetworkCallback(callback) } }
    }
    val wanted = syncEnabled && (front || playback.state.playing)
    val linked = link.connected != null
    // A failed connect records an error, which changes the store's revision. Keying the retry loop on it restarted the
    // loop at once, before the backoff delay below (AND-WIFI-05). The revision now only reacts to on/off switches.
    LaunchedEffect(storeRev) {
        val active = link.connected
        if (!syncEnabled || (active != null && !store.canSync(active.id))) link.close()
    }
    LaunchedEffect(wanted, linked, link, wifiJoinTick) {
        if (!wanted) { link.close(); return@LaunchedEffect }
        val active = link.connected
        if (active != null && !store.canSync(active.id)) { link.close(); return@LaunchedEffect }
        if (active != null) {
            while (true) {
                val current = link.connected ?: break
                if (!store.canSync(current.id)) { link.close(); break }
                // App-level ping resets SyncSession's idle timeout on both sides while idle; changes sync each minute.
                link.ping()
                link.pushChanges()
                delay(60_000)
            }
        } else {
            var retryMs = 3_000L
            while (link.connected == null) {
                val onWifi = isOnWifi(context) || hasLocalLanInterface()
                if (onWifi) {
                    val candidates = withContext(Dispatchers.IO) {
                        store.laptops().filter { it.syncEnabled }.sortedByDescending { it.connectedAt }
                    }
                    var linkedNow = false
                    for (candidate in candidates) {
                        if (connectWithMdnsFallback(
                            laptop = candidate,
                            onWifi = true,
                            tryConnect = { host, port -> withContext(Dispatchers.IO) { link.connect(candidate, host, port) } },
                            discover = { discoverLaptopViaMdns(context, it) },
                        )) {
                            linkedNow = true
                            break
                        }
                    }
                    if (linkedNow) break
                }
                delay(retryMs)
                retryMs = (retryMs * 2).coerceAtMost(120_000L)
            }
        }
    }
    val state = playback.state
    DisposableEffect(link, link.connected) {
        val stop = if (link.connected != null) link.watchLocalVolume() else null
        onDispose { stop?.invoke() }
    }
    LaunchedEffect(link, link.connected) {
        if (link.connected == null) return@LaunchedEffect
        launch {
            while (true) {
                delay(5_000)
                if (playback.state.playing) link.onPlayback(playback.state)
            }
        }
        // Owner (#10): push Speed Dial pin changes to the connected PC right away instead of waiting for the 60 s tick.
        launch {
            val pins = SpeedDialPins.get(context)
            snapshotFlow { pins.cards }.drop(1).collectLatest {
                delay(150)
                link.pushChanges()
            }
        }
        snapshotFlow { playback.state }.collect { link.onPlayback(it) }
    }
    val transferable = remember(state.mediaId, state.live, state.queue, state.index) {
        !state.live && state.queue.getOrNull(state.index)?.syncSong() != null
    }
    LaunchedEffect(link.connected, state.playing, transferable, syncEnabled, wifiJoinTick) {
        handoffPrompt.update(link.connected, state.playing, transferable, syncEnabled)
    }
    handoffPrompt.offered?.let { laptop ->
        FrostedAlertDialog(onDismissRequest = handoffPrompt::dismiss,
            modifier = Modifier.testTag("wifi_sync_handoff_prompt"),
            title = { Text(string(R.string.wifi_sync_handoff_prompt_title, laptop.name)) },
            text = { Text(string(R.string.wifi_sync_handoff_prompt_body, state.title.ifBlank { string(R.string.app_name) }, laptop.name)) },
            confirmButton = {
                TextButton(modifier = Modifier.testTag("wifi_sync_handoff_confirm"), onClick = {
                    handoffPrompt.dismiss(); uiHaptic(HapticCue.Confirm)
                    if (!link.handOff()) onNotice(string(R.string.wifi_sync_cannot_hand_off))
                }) { Text(string(R.string.wifi_sync_handoff_prompt_confirm), color = Pink) }
            },
            dismissButton = {
                TextButton(modifier = Modifier.testTag("wifi_sync_handoff_dismiss"), onClick = {
                    handoffPrompt.dismiss(); uiHaptic()
                }) { Text(string(R.string.wifi_sync_handoff_prompt_dismiss)) }
            })
    }
    // Item 32: a call on the phone pauses the laptop, which plays on after it. Android's audio mode says so without a permission.
    DisposableEffect(link) {
        // Android 11 has no mode listener (API 31): there a call on the phone does not pause the laptop.
        if (android.os.Build.VERSION.SDK_INT < 31) return@DisposableEffect onDispose { }
        val audio = context.getSystemService(android.media.AudioManager::class.java)
        var inCall = false
        val listener = modeListener { mode ->
            val now = mode == android.media.AudioManager.MODE_RINGTONE || mode == android.media.AudioManager.MODE_IN_CALL || mode == android.media.AudioManager.MODE_IN_COMMUNICATION
            if (now != inCall) { inCall = now; link.remote(if (now) RemoteCommand.CallStarted(resumeAfter = true) else RemoteCommand.CallEnded) }
        }
        audio?.addOnModeChangedListener(context.mainExecutor, listener)
        onDispose { audio?.removeOnModeChangedListener(listener) }
    }
}

/** "Continue on laptop" in the player's options (item 21), while a laptop is linked and the song can travel. */
@Composable internal fun ContinueOnLaptopAction(onNotice: (String) -> Unit, onDismiss: () -> Unit) {
    if (!wifiSyncShown) return
    val link = wifiSyncLink ?: return
    val laptop = link.connected ?: return
    if (link.controllingLaptop) return
    SongActionItem(string(R.string.wifi_sync_continue_on, laptop.name)) {
        onDismiss(); uiHaptic()
        if (!link.handOff()) onNotice(string(R.string.wifi_sync_cannot_hand_off))
    }
}

/** "Play on laptop" and "Add to laptop's queue" (item 30) in a song's options, while a laptop is linked. */
@Composable internal fun SendToLaptopActions(track: ProviderTrack?, onDismiss: () -> Unit) {
    if (!wifiSyncShown) return
    val link = wifiSyncLink ?: return
    val laptop = link.connected ?: return
    if (track == null || track.isLive) return
    SongActionItem(string(R.string.wifi_sync_play_on, laptop.name)) { onDismiss(); uiHaptic(); link.playOn(listOf(track)) }
    SongActionItem(string(R.string.wifi_sync_queue_on, laptop.name)) { onDismiss(); uiHaptic(); link.addToQueue(listOf(track)) }
}

/** "Play on laptop" and "Add to laptop's queue" (item 30) for an album or playlist whose tracks are loaded. */
@Composable internal fun SendCollectionToLaptopActions(tracks: List<ProviderTrack>, onNotice: (String) -> Unit, onDismiss: () -> Unit) {
    if (!wifiSyncShown) return
    val link = wifiSyncLink ?: return
    val laptop = link.connected ?: return
    val playable = tracks.filter { !it.isLive }
    if (playable.isEmpty()) return
    SongActionItem(string(R.string.wifi_sync_play_on, laptop.name)) {
        onDismiss(); uiHaptic(); link.playOn(playable); onNotice(string(R.string.wifi_sync_sent_play_on, laptop.name))
    }
    SongActionItem(string(R.string.wifi_sync_queue_on, laptop.name)) {
        onDismiss(); uiHaptic(); link.addToQueue(playable); onNotice(string(R.string.wifi_sync_sent_queue_on, playable.size, laptop.name))
    }
}

/** "Play on laptop" and "Add to laptop's queue" (item 30) for an album or playlist card whose tracks are fetched on tap. */
@Composable internal fun SendBrowseCollectionToLaptopActions(browseId: String?, kind: CatalogKind, provider: YouTubeMusicProvider,
    scope: CoroutineScope, onNotice: (String) -> Unit, onDismiss: () -> Unit) {
    if (!wifiSyncShown) return
    val link = wifiSyncLink ?: return
    val laptop = link.connected ?: return
    val id = browseId?.takeIf { it.isNotBlank() && !it.startsWith("UC") } ?: return
    if (kind != CatalogKind.Album && kind != CatalogKind.Playlist) return
    fun send(replace: Boolean) {
        onDismiss(); uiHaptic()
        scope.launch {
            val tracks = provider.completeCollection(id).getOrNull()?.albumTracks?.mapNotNull { it.track() }?.filter { !it.isLive }.orEmpty()
            if (tracks.isEmpty()) {
                uiHaptic(HapticCue.Reject); onNotice(string(R.string.wifi_sync_collection_load_failed, laptop.name))
            } else if (replace) {
                link.playOn(tracks); onNotice(string(R.string.wifi_sync_sent_play_on, laptop.name))
            } else {
                link.addToQueue(tracks); onNotice(string(R.string.wifi_sync_sent_queue_on, tracks.size, laptop.name))
            }
        }
    }
    SongActionItem(string(R.string.wifi_sync_play_on, laptop.name)) { send(replace = true) }
    SongActionItem(string(R.string.wifi_sync_queue_on, laptop.name)) { send(replace = false) }
}
