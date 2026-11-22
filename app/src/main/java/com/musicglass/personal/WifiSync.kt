package com.musicglass.personal

import android.content.Context
import android.content.SharedPreferences
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Base64
import com.musicglass.sync.FrameLink
import com.musicglass.sync.PairedPeer
import com.musicglass.sync.PhoneSync
import com.musicglass.sync.QueuedFrameLink
import com.musicglass.sync.SYNC_PATH
import com.musicglass.sync.SYNC_SERVICE_TYPE
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncIdentity
import com.musicglass.sync.isLocalAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONArray
import org.json.JSONObject

// Wi-Fi sync, Phase 1 (docs/wifi-sync-and-remote-plan-2026-11-14.md): finding the laptop, pairing once with the code
// it shows, and connecting again later. The protocol is the shared :riff-sync module; this file is the phone's side.

/** Phase 1 stays hidden until the desktop app can pair (plan, rule 2): debug builds only, from Diagnostics. */
internal val wifiSyncShown get() = BuildConfig.DEBUG

internal const val WIFI_SYNC_PREFS = "wifi_sync"

/** A laptop this phone paired with, as the list shows it. The key stays sealed until a connection needs it. */
internal data class PairedLaptop(val id: String, val name: String, val host: String?, val port: Int?, val pairedAt: Long,
    val connectedAt: Long, val syncedAt: Long, val syncEnabled: Boolean = true,
    val lastSent: Int = 0, val lastTaken: Int = 0, val lastSummary: String = "", val lastError: String = "")

/**
 * The phone's identity and its paired laptops. Pairing keys are sealed with their own Android Keystore key and never
 * written in the clear; any number of laptops (plan 1.9).
 */
internal class WifiSyncStore internal constructor(private val prefs: SharedPreferences, private val seal: TokenSeal,
    private val deviceName: () -> String, private val clock: () -> Long = System::currentTimeMillis) {
    /** Bumped on every change to paired laptops, sync status, errors or off switches so screens and the link host react. */
    val changes = MutableStateFlow(0)

    @Synchronized fun identity(): SyncIdentity {
        val id = prefs.getString("id", null) ?: SyncIdentity.newId().also { prefs.edit().putString("id", it).apply() }
        return SyncIdentity(id, deviceName().take(80).ifBlank { "Android phone" })
    }

    /** Plan item 18: master off switch for Wi-Fi sync and automatic linking. */
    @Synchronized fun isSyncEnabled(): Boolean = prefs.getBoolean("sync_enabled", true)
    @Synchronized fun setSyncEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("sync_enabled", enabled).apply()
        changes.update { it + 1 }
    }

    @Synchronized fun laptops(): List<PairedLaptop> = rows().map { o ->
        PairedLaptop(o.getString("id"), o.getString("name"), o.optString("host").ifEmpty { null }, o.optInt("port").takeIf { it > 0 },
            o.optLong("paired"), o.optLong("connected"), o.optLong("synced"), o.optBoolean("sync_on", true),
            o.optInt("last_sent", 0), o.optInt("last_taken", 0), o.optString("last_summary", ""), o.optString("last_error", ""))
    }

    /** Plan item 18: whether syncing with [id] is currently allowed (both master and per-laptop switches on). */
    @Synchronized fun canSync(id: String): Boolean =
        isSyncEnabled() && rows().firstOrNull { it.getString("id") == id }?.optBoolean("sync_on", true) == true

    @Synchronized fun setLaptopSyncEnabled(id: String, enabled: Boolean) =
        write(rows().map { if (it.getString("id") == id) it.put("sync_on", enabled) else it })

    /** The pairing key of [id], opened from its seal, or null when it cannot be (Keystore lost it: pair again). */
    @Synchronized fun peer(id: String): PairedPeer? {
        val row = rows().firstOrNull { it.getString("id") == id } ?: return null
        val key = seal.open(row.getString("key"))?.let { Base64.decode(it, Base64.NO_WRAP) }?.takeIf { it.size == 32 } ?: return null
        return PairedPeer(id, row.getString("name"), key)
    }

    /** Keeps a new pairing (a laptop paired again replaces its old one). False when the key could not be sealed. */
    @Synchronized fun add(peer: PairedPeer, host: String?, port: Int?): Boolean {
        val sealed = seal.seal(Base64.encodeToString(peer.key, Base64.NO_WRAP)) ?: return false
        val now = clock()
        write(rows().filter { it.getString("id") != peer.id } + JSONObject().put("id", peer.id).put("name", peer.name).put("key", sealed)
            .put("host", host ?: "").put("port", port ?: 0).put("paired", now).put("connected", now).put("sync_on", true))
        return true
    }

    @Synchronized fun forget(id: String) = write(rows().filter { it.getString("id") != id })

    /** A connection to [id] worked, at [host]:[port], under the name it gave now. */
    @Synchronized fun connected(id: String, name: String, host: String, port: Int) =
        write(rows().map { if (it.getString("id") == id) it.put("name", name).put("host", host).put("port", port).put("connected", clock()).put("last_error", "") else it })

    /** Data with [id] was last synced now (plan 2.10's Synced time). */
    @Synchronized fun synced(id: String) = write(rows().map { if (it.getString("id") == id) it.put("synced", clock()).put("last_error", "") else it })

    /** Plan item 17: records what changed in the last sync with [id] and clears any prior error. */
    @Synchronized fun recordSync(id: String, sent: Int, taken: Int, summary: String) =
        write(rows().map {
            if (it.getString("id") == id) it.put("synced", clock()).put("last_sent", sent).put("last_taken", taken)
                .put("last_summary", summary.take(200)).put("last_error", "")
            else it
        })

    /** Plan item 17: records the last sync or connection error for [id]. */
    @Synchronized fun recordError(id: String, error: String) =
        write(rows().map { if (it.getString("id") == id) it.put("last_error", error.take(240)) else it })

    /** When each step of a connection last worked, for the connection test (plan 1.10). */
    fun stepWorked(step: String) = prefs.edit().putLong("step_$step", clock()).apply()
    fun stepAt(step: String): Long = prefs.getLong("step_$step", 0)

    private fun rows(): List<JSONObject> = runCatching {
        val array = JSONArray(prefs.getString("laptops", "[]")); (0 until array.length()).map(array::getJSONObject)
    }.getOrDefault(emptyList())
    private fun write(rows: List<JSONObject>) {
        prefs.edit().putString("laptops", JSONArray(rows).toString()).apply()
        changes.update { it + 1 }
    }

    companion object {
        @Volatile private var shared: WifiSyncStore? = null
        fun get(context: Context): WifiSyncStore = shared ?: synchronized(this) {
            shared ?: context.applicationContext.let { app ->
                WifiSyncStore(app.getSharedPreferences(WIFI_SYNC_PREFS, Context.MODE_PRIVATE), KeystoreTokenSeal("riff_sync_keys"), { phoneName(app) })
            }.also { shared = it }
        }
        private fun phoneName(context: Context): String =
            android.provider.Settings.Global.getString(context.contentResolver, android.provider.Settings.Global.DEVICE_NAME) ?: Build.MODEL
    }
}

/** A laptop announcing itself on this network: its id and name from the announcement, and where it listens. */
internal data class FoundLaptop(val service: String, val id: String?, val name: String, val host: String, val port: Int)

/**
 * Looks for laptops announcing [SYNC_SERVICE_TYPE] (plan 1.1), with Android's own NsdManager. Each found service is
 * resolved in turn (older Android resolves one at a time). Only local addresses are kept. Runs while the screen shows.
 */
internal class WifiSyncDiscovery(context: Context, private val onChange: (List<FoundLaptop>) -> Unit) {
    private val nsd = context.applicationContext.getSystemService(NsdManager::class.java)
    private val found = LinkedHashMap<String, FoundLaptop>()
    private val pending = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var listener: NsdManager.DiscoveryListener? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    fun start(): Boolean {
        if (listener != null || nsd == null) return nsd != null
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { main.post { listener = null } }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) { main.post { pending.addLast(info); next() } }
            override fun onServiceLost(info: NsdServiceInfo) { main.post { if (found.remove(info.serviceName) != null) publish() } }
        }
        listener = l
        return runCatching { nsd.discoverServices(SYNC_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l) }.isSuccess
    }

    fun stop() {
        listener?.let { runCatching { nsd?.stopServiceDiscovery(it) } }
        listener = null; pending.clear()
    }

    @Suppress("DEPRECATION") // resolveService is the only resolve before API 34, and still works after.
    private fun next() {
        if (resolving || listener == null) return
        val info = pending.removeFirstOrNull() ?: return
        resolving = true
        val done = { main.post { resolving = false; next() } }
        runCatching {
            nsd?.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) { done() }
                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    val address = resolved.host
                    if (address != null && isLocalAddress(address) && resolved.port in 1..65535) {
                        val text = { key: String -> resolved.attributes[key]?.toString(Charsets.UTF_8)?.takeIf(String::isNotBlank) }
                        val laptop = FoundLaptop(resolved.serviceName, text("id"), text("name") ?: resolved.serviceName, address.hostAddress.orEmpty(), resolved.port)
                        main.post { found[laptop.service] = laptop; publish() }
                    }
                    done()
                }
            })
        }.onFailure { done() }
    }

    private fun publish() = onChange(found.values.toList())
}

/** The laptop could not be reached at all: the plain message about Wi-Fi that keeps devices apart (plan 1.8). */
internal class SyncUnreachable(cause: Throwable?) : Exception(cause)

/** The phone's WebSocket to a laptop (OkHttp, already in the APK). Binary frames only; text frames end the link. */
internal object WifiSyncSocket {
    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS).pingInterval(20, TimeUnit.SECONDS).build()
    }

    /** Opens a link to [host]:[port]; blocks until it is open. Throws [SyncUnreachable] when nothing answers there. */
    fun open(host: String, port: Int, timeoutMs: Long = 8_000): FrameLink {
        val url = HttpUrl.Builder().scheme("http").host(host).port(port).encodedPath(SYNC_PATH).build()
        val opened = CountDownLatch(1)
        var failure: Throwable? = null
        lateinit var socket: WebSocket
        val link = QueuedFrameLink({ frame -> if (!socket.send(frame.toByteString())) throw SyncFailure.Closed() }, { socket.close(1000, null) })
        socket = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { opened.countDown() }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) { link.deliver(bytes.toByteArray()) }
            override fun onMessage(webSocket: WebSocket, text: String) { webSocket.close(1003, null); link.closed() }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); link.closed() }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { link.closed() }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { failure = t; opened.countDown(); link.closed() }
        })
        if (!opened.await(timeoutMs, TimeUnit.MILLISECONDS)) { socket.cancel(); throw SyncUnreachable(null) }
        failure?.let { throw SyncUnreachable(it) }
        return link
    }
}

/** What the connection test found (plan 1.10): each step, and the link's round trip. */
internal data class SyncTestResult(val found: Boolean, val reached: Boolean, val authentic: Boolean, val roundTripMs: Long?, val failure: Throwable?)

/** The phone's Wi-Fi sync operations, blocking: call on I/O. */
internal object WifiSyncPhone {
    /** Pairs with the laptop at [host]:[port] showing [code], and keeps it. */
    fun pair(store: WifiSyncStore, host: String, port: Int, code: String, open: (String, Int) -> FrameLink = WifiSyncSocket::open): PairedPeer {
        val link = open(host, port)
        store.stepWorked("reached")
        val laptop = try { PhoneSync.pair(link, store.identity(), code) } finally { link.close() }
        if (!store.add(laptop, host, port)) throw IllegalStateException("pairing key not kept")
        store.stepWorked("paired")
        return laptop
    }

    /** Connects to a paired laptop, and measures three round trips. [found] says whether it is announcing now. */
    fun test(store: WifiSyncStore, laptop: PairedLaptop, found: FoundLaptop?, open: (String, Int) -> FrameLink = WifiSyncSocket::open): SyncTestResult {
        if (found != null) store.stepWorked("found")
        val host = found?.host ?: laptop.host ?: return SyncTestResult(false, false, false, null, SyncUnreachable(null))
        val port = found?.port ?: laptop.port ?: return SyncTestResult(false, false, false, null, SyncUnreachable(null))
        val peer = store.peer(laptop.id) ?: return SyncTestResult(found != null, false, false, null, SyncFailure.UnknownDevice())
        val link = try { open(host, port) } catch (e: SyncUnreachable) { return SyncTestResult(found != null, false, false, null, e) }
        store.stepWorked("reached")
        return try {
            val (channel, name) = PhoneSync.connect(link, store.identity(), peer)
            store.stepWorked("authentic"); store.connected(laptop.id, name, host, port)
            val trips = (1..3).map { PhoneSync.ping(link, channel) }
            SyncTestResult(found != null, true, true, trips.sorted()[1], null)
        } catch (e: SyncFailure) { SyncTestResult(found != null, true, false, null, e) }
        finally { link.close() }
    }
}
