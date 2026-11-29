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
import com.musicglass.sync.SYNC_MAX_FRAME
import com.musicglass.sync.SYNC_PATH
import com.musicglass.sync.SYNC_SERVICE_TYPE
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncIdentity
import com.musicglass.sync.isLocalAddress
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

// Wi-Fi sync, Phase 1 (docs/wifi-sync-and-remote-plan-2026-11-14.md): finding the laptop, pairing once with the code
// it shows, and connecting again later. The protocol is the shared :riff-sync module; this file is the phone's side.

/** Shown in every build (owner, 26 November 2026): Wi-Fi sync and the remote, in Settings → Devices. Was debug-only. */
internal val wifiSyncShown get() = true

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
    private val lostServices = HashSet<String>()
    private var resolving = false
    private var generation = 0L
    private var listener: NsdManager.DiscoveryListener? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    fun start(): Boolean {
        if (listener != null || nsd == null) return nsd != null
        val gen = ++generation
        lostServices.clear()
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                main.post { if (generation == gen) listener = null }
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) {
                main.post {
                    if (generation != gen) return@post
                    lostServices.remove(info.serviceName)
                    pending.addLast(info)
                    next(gen)
                }
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                main.post {
                    if (generation != gen) return@post
                    lostServices.add(info.serviceName)
                    if (found.remove(info.serviceName) != null) publish()
                }
            }
        }
        listener = l
        return runCatching { nsd.discoverServices(SYNC_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l) }
            .onFailure { listener = null }
            .isSuccess
    }

    fun stop() {
        generation++
        listener?.let { runCatching { nsd?.stopServiceDiscovery(it) } }
        listener = null; pending.clear(); lostServices.clear(); resolving = false
    }

    @Suppress("DEPRECATION") // resolveService is the only resolve before API 34, and still works after.
    private fun next(gen: Long) {
        if (resolving || listener == null || generation != gen) return
        val info = pending.removeFirstOrNull() ?: return
        resolving = true
        val done = { main.post { if (generation == gen) { resolving = false; next(gen) } } }
        runCatching {
            nsd?.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) { done() }
                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    val address = resolved.host
                    if (address != null && isLocalAddress(address) && resolved.port in 1..65535) {
                        val text = { key: String -> resolved.attributes[key]?.toString(Charsets.UTF_8)?.takeIf(String::isNotBlank) }
                        val laptop = FoundLaptop(resolved.serviceName, text("id"), text("name") ?: resolved.serviceName, address.hostAddress.orEmpty(), resolved.port)
                        main.post {
                            if (generation == gen && laptop.service !in lostServices) {
                                found[laptop.service] = laptop
                                publish()
                            }
                        }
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

/**
 * The phone's WebSocket to a laptop over a raw TCP socket (RFC 6455, binary frames only; text frames end the link).
 * Uses `java.net.Socket` directly so `android:usesCleartextTraffic="false"` stays enforced for all web/OkHttp traffic
 * while LAN, hotspot, and Tailscale sync peers remain reachable (every sync frame is SPAKE2 + AES-256-GCM sealed).
 */
internal object WifiSyncSocket {
    private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    private const val PING_INTERVAL_MS = 20_000
    private const val MAX_HEADER_BYTES = 16 * 1024
    private val rng = SecureRandom()

    /** Opens a link to [host]:[port]; blocks until it is open. Throws [SyncUnreachable] when nothing answers there. */
    fun open(host: String, port: Int, timeoutMs: Long = 8_000): FrameLink {
        val connectMs = timeoutMs.coerceIn(1_000L, 5_000L).toInt()
        val handshakeMs = timeoutMs.coerceAtLeast(1_000L).toInt()
        val socket = Socket()
        try {
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(host, port), connectMs)
            socket.soTimeout = handshakeMs
            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val output = BufferedOutputStream(socket.getOutputStream())
            val keyBytes = ByteArray(16).also { rng.nextBytes(it) }
            val key = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
            val hostHeader = if (host.contains(':') && !host.startsWith('[')) "[$host]:$port" else "$host:$port"
            val request = "GET $SYNC_PATH HTTP/1.1\r\n" +
                "Host: $hostHeader\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                "Sec-WebSocket-Key: $key\r\n" +
                "Sec-WebSocket-Version: 13\r\n\r\n"
            output.write(request.toByteArray(Charsets.US_ASCII))
            output.flush()
            verifyUpgradeResponse(input, key)
            socket.soTimeout = PING_INTERVAL_MS
            return startLink(socket, input, output)
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw SyncUnreachable(e)
        }
    }

    private fun verifyUpgradeResponse(input: DataInputStream, key: String) {
        val buf = ByteArrayOutputStream()
        var matched = 0
        while (buf.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b < 0) throw IOException("closed during WebSocket handshake")
            buf.write(b)
            matched = when {
                (matched == 0 || matched == 2) && b == '\r'.code -> matched + 1
                (matched == 1 || matched == 3) && b == '\n'.code -> matched + 1
                b == '\r'.code -> 1
                else -> 0
            }
            if (matched == 4) break
        }
        if (matched != 4) throw IOException("WebSocket handshake headers too large")
        val lines = buf.toString(Charsets.US_ASCII.name()).split("\r\n")
        val status = lines.firstOrNull().orEmpty()
        if (!status.startsWith("HTTP/1.1 101") && !status.startsWith("HTTP/1.0 101")) {
            throw IOException("WebSocket upgrade refused: $status")
        }
        val expectedAccept = Base64.encodeToString(
            MessageDigest.getInstance("SHA-1").digest((key + WS_GUID).toByteArray(Charsets.US_ASCII)),
            Base64.NO_WRAP,
        )
        val accept = lines.drop(1).firstNotNullOfOrNull { line ->
            val colon = line.indexOf(':')
            if (colon > 0 && line.substring(0, colon).trim().equals("Sec-WebSocket-Accept", ignoreCase = true)) {
                line.substring(colon + 1).trim()
            } else null
        }
        if (accept != expectedAccept) throw IOException("invalid Sec-WebSocket-Accept")
    }

    private fun startLink(socket: Socket, input: DataInputStream, output: BufferedOutputStream): FrameLink {
        val writeLock = Any()
        val closed = AtomicBoolean(false)

        fun writeFrame(opcode: Int, payload: ByteArray) {
            synchronized(writeLock) {
                if (closed.get()) throw SyncFailure.Closed()
                try {
                    output.write(0x80 or (opcode and 0x0F))
                    val len = payload.size
                    when {
                        len < 126 -> output.write(0x80 or len)
                        len <= 0xFFFF -> {
                            output.write(0x80 or 126)
                            output.write((len ushr 8) and 0xFF)
                            output.write(len and 0xFF)
                        }
                        else -> {
                            output.write(0x80 or 127)
                            val longLen = len.toLong()
                            for (shift in 56 downTo 0 step 8) output.write(((longLen ushr shift) and 0xFF).toInt())
                        }
                    }
                    val mask = ByteArray(4).also { rng.nextBytes(it) }
                    output.write(mask)
                    val masked = ByteArray(len)
                    for (i in 0 until len) masked[i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()
                    output.write(masked)
                    output.flush()
                } catch (_: IOException) {
                    closed.set(true)
                    runCatching { socket.close() }
                    throw SyncFailure.Closed()
                }
            }
        }

        fun closeSocket(code: Int = 1000) {
            if (!closed.compareAndSet(false, true)) return
            runCatching {
                synchronized(writeLock) {
                    val payload = byteArrayOf(((code ushr 8) and 0xFF).toByte(), (code and 0xFF).toByte())
                    val mask = ByteArray(4).also { rng.nextBytes(it) }
                    output.write(0x88)
                    output.write(0x80 or 2)
                    output.write(mask)
                    output.write(payload[0].toInt() xor mask[0].toInt())
                    output.write(payload[1].toInt() xor mask[1].toInt())
                    output.flush()
                }
            }
            runCatching { socket.close() }
        }

        val link = QueuedFrameLink(
            sender = { frame ->
                if (frame.size > SYNC_MAX_FRAME) throw SyncFailure.BadMessage("frame too large")
                writeFrame(0x2, frame)
            },
            closer = { closeSocket(1000) },
        )

        Thread({
            var fragment: ByteArrayOutputStream? = null
            try {
                while (!closed.get()) {
                    val b0 = try {
                        input.read()
                    } catch (_: SocketTimeoutException) {
                        writeFrame(0x9, ByteArray(0))
                        continue
                    }
                    if (b0 < 0) break
                    val b1 = input.read()
                    if (b1 < 0) break
                    val fin = (b0 and 0x80) != 0
                    val rsv = b0 and 0x70
                    val opcode = b0 and 0x0F
                    val masked = (b1 and 0x80) != 0
                    if (rsv != 0 || masked) break
                    val len7 = b1 and 0x7F
                    val payloadLen: Long = when (len7) {
                        126 -> input.readUnsignedShort().toLong()
                        127 -> input.readLong()
                        else -> len7.toLong()
                    }
                    if (payloadLen < 0 || payloadLen > SYNC_MAX_FRAME) { closeSocket(1009); break }
                    val payload = ByteArray(payloadLen.toInt())
                    input.readFully(payload)
                    when (opcode) {
                        0x8 -> { closeSocket(1000); break }
                        0x9 -> if (fin && payload.size <= 125) writeFrame(0xA, payload) else break
                        0xA -> if (!fin || payload.size > 125) break
                        0x1 -> { closeSocket(1003); break }
                        0x2 -> {
                            if (fragment != null) break
                            if (fin) link.deliver(payload)
                            else fragment = ByteArrayOutputStream(payload.size).apply { write(payload) }
                        }
                        0x0 -> {
                            val acc = fragment ?: break
                            if (acc.size() + payload.size > SYNC_MAX_FRAME) { closeSocket(1009); break }
                            acc.write(payload)
                            if (fin) { link.deliver(acc.toByteArray()); fragment = null }
                        }
                        else -> break
                    }
                }
            } catch (_: Throwable) {
                // Socket closed or peer failed; fall through to close link cleanly.
            } finally {
                closeSocket(1000)
                link.closed()
            }
        }, "RiffSyncSocket").apply { isDaemon = true }.start()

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

    /** One-Tap Pairing: sends a pairing request, shows the 4-digit SAS code via [onCode], and waits for Allow on PC. */
    fun pairOneTap(
        store: WifiSyncStore,
        host: String,
        port: Int,
        onCode: (String) -> Unit = {},
        open: (String, Int) -> FrameLink = WifiSyncSocket::open,
    ): PairedPeer {
        val link = open(host, port)
        store.stepWorked("reached")
        val laptop = try { PhoneSync.pairOneTap(link, store.identity(), onCode = onCode) } finally { link.close() }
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
