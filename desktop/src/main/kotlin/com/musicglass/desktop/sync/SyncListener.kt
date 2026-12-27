package com.musicglass.desktop.sync

import com.musicglass.sync.FrameLink
import com.musicglass.sync.LaptopSync
import com.musicglass.sync.PairedPeer
import com.musicglass.sync.SYNC_DEFAULT_PORT
import com.musicglass.sync.SYNC_MAX_FRAME
import com.musicglass.sync.SYNC_MAX_QUEUED_BYTES
import com.musicglass.sync.SYNC_PATH
import com.musicglass.sync.SYNC_STEP_TIMEOUT_MS
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncIdentity
import com.musicglass.sync.SyncMessage
import com.musicglass.sync.isLocalAddress
import io.ktor.http.HttpMethod
import io.ktor.http.cio.parseRequest
import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.InetSocketAddress
import io.ktor.network.sockets.ServerSocket
import io.ktor.network.sockets.Socket
import io.ktor.network.sockets.aSocket
import io.ktor.network.sockets.isClosed
import io.ktor.network.sockets.openReadChannel
import io.ktor.network.sockets.openWriteChannel
import io.ktor.network.sockets.toJavaAddress
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.InternalAPI
import io.ktor.utils.io.writeFully
import io.ktor.websocket.CloseReason
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.RawWebSocket
import io.ktor.websocket.close
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.security.MessageDigest
import java.util.Base64
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

internal const val SYNC_FIREWALL_NOTICE =
    "Windows will ask whether Riff can accept connections on your local network so your phone can sync with this PC. " +
        "You can refuse it — your phone can still connect by address over Tailscale, or you can leave Wi-Fi sync off."

private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
private const val PORT_SEARCH_LIMIT = 64
/** NET-06: a paired device is one person's phone or tablet; 16 covers a household with every device reconnecting. */
private const val SYNC_MAX_CONNECTIONS = 16
/** NET-07: WebSocket keep-alive, so a half-open link is detected instead of holding a socket and thread forever. */
private const val SYNC_HEARTBEAT_MS = 30_000L
/** NET-07: after a transient accept() failure, wait and retry rather than ending the address's accept loop. */
private const val ACCEPT_RETRY_MIN_MS = 50L
private const val ACCEPT_RETRY_MAX_MS = 1_000L

/** Outcome reported by [SyncListener] for Diagnostics and tests. */
internal sealed interface SyncConnectionEvent {
    data class RefusedRemote(val address: String?) : SyncConnectionEvent
    data class Served(
        val peer: PairedPeer?,
        val remoteAddress: String,
        val kind: String? = null,
        val failure: SyncFailure? = null,
    ) : SyncConnectionEvent
}

/**
 * Keeps only concrete non-wildcard, non-multicast, non-loopback local addresses (private, link-local, Tailscale
 * 100.64.0.0/10, IPv6 ULA), deduplicated with IPv4 addresses first. Never returns 0.0.0.0 or ::.
 */
internal fun filterSyncBindAddresses(candidates: Iterable<InetAddress>): List<InetAddress> {
    val seen = LinkedHashSet<String>()
    val ipv4 = mutableListOf<InetAddress>()
    val other = mutableListOf<InetAddress>()
    for (address in candidates) {
        if (address.isAnyLocalAddress || address.isMulticastAddress || address.isLoopbackAddress) continue
        if (!isLocalAddress(address)) continue
        val key = address.hostAddress ?: continue
        if (!seen.add(key)) continue
        if (address is Inet4Address) ipv4 += address else other += address
    }
    return ipv4 + other
}

/**
 * Adapters that link this PC only to itself, a virtual machine, a container or a VPN. A phone on the Wi-Fi can't reach
 * them. Owner, 1 December 2026: VirtualBox's host-only adapter (192.168.56.1) came before Wi-Fi in Windows' list, so the
 * pairing QR code named an address the phone could not reach.
 */
private val VIRTUAL_ADAPTER = Regex(
    """virtualbox|vboxnet|vmware|vmnet|hyper-v|vethernet|\bwsl\b|docker|virbr|\bveth|\btap\b|tap-windows|\btun\b|wintun|""" +
        "wireguard|openvpn|nordvpn|tailscale|zerotier|cloudflare|\\bwarp\\b|vpn|tunnel|npcap|loopback|bluetooth",
    RegexOption.IGNORE_CASE,
)

internal fun isVirtualSyncAdapter(name: String?, displayName: String?): Boolean =
    VIRTUAL_ADAPTER.containsMatchIn("${name.orEmpty()} ${displayName.orEmpty()}")

/**
 * Every up non-loopback local interface address on this PC, or loopback alone when offline; never 0.0.0.0. Real
 * Wi-Fi and Ethernet adapters come first, because the pairing QR code and "Connect by address" show the first address;
 * virtual adapters are still bound, last.
 */
internal fun localSyncBindAddresses(): List<InetAddress> {
    val real = mutableListOf<InetAddress>()
    val virtual = mutableListOf<InetAddress>()
    val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull()
    if (interfaces != null) {
        for (iface in Collections.list(interfaces)) {
            val up = runCatching { iface.isUp && !iface.isLoopback }.getOrDefault(false)
            if (!up) continue
            // 28 December 2026: a VPN with a name of its own (Cloudflare WARP, 172.16.0.2) came before Wi-Fi too. A VPN is
            // a line to one other end, or a network of one address; Wi-Fi and Ethernet are neither.
            val alone = runCatching {
                iface.isPointToPoint || iface.interfaceAddresses.filter { it.address is Inet4Address }
                    .let { four -> four.isNotEmpty() && four.all { it.networkPrefixLength >= 31 } }
            }.getOrDefault(false)
            val into = if (alone || isVirtualSyncAdapter(iface.name, iface.displayName)) virtual else real
            into += Collections.list(iface.inetAddresses)
        }
    }
    return filterSyncBindAddresses(real + virtual).ifEmpty { listOf(InetAddress.getLoopbackAddress()) }
}

/**
 * [FrameLink] backed by a Ktor [DefaultWebSocketSession]. Accepts binary frames only (up to [SYNC_MAX_FRAME] bytes);
 * any text frame or oversized frame closes the session.
 */
internal class WebSocketFrameLink(
    private val session: DefaultWebSocketSession,
    private val onClose: () -> Unit = {},
) : FrameLink {
    private val inbox = LinkedBlockingQueue<Any>()
    private val queuedBytes = java.util.concurrent.atomic.AtomicInteger(0)
    private val sendLock = Any()
    private val closed = AtomicBoolean(false)
    private object End

    private val reader: Job = session.launch {
        try {
            for (frame in session.incoming) {
                when (frame) {
                    is Frame.Binary -> {
                        val bytes = frame.data
                        if (bytes.size > SYNC_MAX_FRAME || queuedBytes.addAndGet(bytes.size) > SYNC_MAX_QUEUED_BYTES) {
                            runCatching { session.close(CloseReason(CloseReason.Codes.TOO_BIG, "frame too large")) }
                            break
                        }
                        inbox.put(bytes)
                    }
                    is Frame.Text -> {
                        runCatching { session.close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "binary only")) }
                        break
                    }
                    else -> Unit
                }
            }
        } catch (_: Throwable) {
            // FrameTooBigException, IOException, or cancellation closes the link cleanly.
        } finally {
            signalClosed()
        }
    }

    override fun send(frame: ByteArray) {
        if (frame.size > SYNC_MAX_FRAME) throw SyncFailure.BadMessage("frame too large")
        if (closed.get()) throw SyncFailure.Closed()
        synchronized(sendLock) {
            if (closed.get()) throw SyncFailure.Closed()
            try {
                // DESK-SYNC-04: bounded write timeout so a stalled peer can never block a sender indefinitely.
                val sent = runBlocking {
                    withTimeoutOrNull(SYNC_STEP_TIMEOUT_MS) {
                        session.send(Frame.Binary(fin = true, data = frame))
                        session.flush()
                        true
                    }
                }
                if (sent != true) {
                    signalClosed()
                    throw SyncFailure.Timeout()
                }
            } catch (timeout: SyncFailure.Timeout) {
                throw timeout
            } catch (_: Throwable) {
                signalClosed()
                throw SyncFailure.Closed()
            }
        }
    }

    override fun receive(timeoutMs: Long): ByteArray =
        when (val next = inbox.poll(timeoutMs.coerceAtLeast(1L), TimeUnit.MILLISECONDS)) {
            null -> throw SyncFailure.Timeout()
            End -> {
                inbox.put(End)
                throw SyncFailure.Closed()
            }
            else -> {
                val bytes = next as ByteArray
                queuedBytes.addAndGet(-bytes.size)
                bytes
            }
        }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        inbox.offer(End)
        reader.cancel()
        runCatching { runBlocking { session.close(CloseReason(CloseReason.Codes.NORMAL, "")) } }
        runCatching { session.cancel() }
        runCatching(onClose)
    }

    private fun signalClosed() {
        closed.set(true)
        inbox.offer(End)
    }
}

/**
 * Enforces one active authenticated connection at a time per phone id without modifying [LaptopSync].
 * An unauthenticated connection that fails its HMAC proof never evicts a live session for that id; once a new
 * connection's proof succeeds (marked by [LaptopSync] sending the sealed `ready` frame), any older session for that
 * same phone id is closed before the new session begins.
 */
private class PeerGateFrameLink(
    private val delegate: FrameLink,
    private val activePeers: ConcurrentHashMap<String, PeerGateFrameLink>,
) : FrameLink {
    private var receiveCount = 0
    private var sendCount = 0
    private var helloPeerId: String? = null
    @Volatile private var claimedPeerId: String? = null
    @Volatile var firstMessageType: String? = null
        private set
    @Volatile var handshakeFailure: SyncFailure? = null
        private set

    override fun receive(timeoutMs: Long): ByteArray {
        val frame = delegate.receive(timeoutMs)
        val count = ++receiveCount
        if (count == 1) {
            val first = runCatching { SyncMessage.decode(frame) }.getOrNull()
            firstMessageType = first?.type
            if (first?.type == "hello") helloPeerId = first.textOrNull("id")
        } else if (count == 2 && claimedPeerId == null) {
            val msg = runCatching { SyncMessage.decode(frame) }.getOrNull()
            if (msg?.type == "error") handshakeFailure = SyncFailure.from(msg)
        }
        return frame
    }

    override fun send(frame: ByteArray) {
        val count = ++sendCount
        val peerId = helloPeerId
        val clearError = if (claimedPeerId == null) decodeClearError(frame) else null
        if (clearError != null && handshakeFailure == null) handshakeFailure = clearError
        if (count == 2 && peerId != null && clearError == null) {
            val previous = activePeers.put(peerId, this)
            claimedPeerId = peerId
            if (previous != null && previous !== this) runCatching { previous.close() }
        }
        delegate.send(frame)
    }

    override fun close() {
        release()
        delegate.close()
    }

    fun release() {
        val peerId = claimedPeerId ?: return
        activePeers.remove(peerId, this)
    }

    private fun decodeClearError(frame: ByteArray): SyncFailure? =
        runCatching {
            val message = SyncMessage.decode(frame)
            if (message.type == "error") SyncFailure.from(message) else null
        }.getOrNull()
}

/**
 * PLAN.md Task 14.1: local-only WebSocket listener on [SYNC_PATH], handing each connection to [LaptopSync.serve].
 * Binds each concrete private/link-local/Tailscale interface address (never 0.0.0.0), steps to the next free port
 * when [port] is taken, closes non-local remotes before the WebSocket upgrade, and serves one connection at a time
 * per phone id. Runs only while Wi-Fi sync is on and closes cleanly on [stop].
 */
internal class SyncListener(
    private val sync: LaptopSync,
    private val port: Int = SYNC_DEFAULT_PORT,
    private val addressProvider: () -> List<InetAddress> = ::localSyncBindAddresses,
    private val isRemoteAllowed: (InetAddress) -> Boolean = ::isLocalAddress,
    private val stepTimeoutMs: Long = SYNC_STEP_TIMEOUT_MS,
    private val onConnectionResult: (SyncConnectionEvent) -> Unit = {},
    private val announcer: SyncAnnouncer? = null,
    private val announceIdentity: SyncIdentity? = null,
) : AutoCloseable {
    private val lock = Any()
    private var selector: SelectorManager? = null
    private var scope: CoroutineScope? = null
    private var workers: ExecutorService? = null
    private val servers = mutableListOf<ServerSocket>()
    private val bound = mutableListOf<InetAddress>()
    private val activeLinks = Collections.newSetFromMap(ConcurrentHashMap<FrameLink, Boolean>())
    private val activePeers = ConcurrentHashMap<String, PeerGateFrameLink>()
    /** NET-06: the accepted sockets that have not finished, across every bound address. */
    private val connections = java.util.concurrent.Semaphore(SYNC_MAX_CONNECTIONS)

    @Volatile var boundPort: Int = 0
        private set

    @Volatile var announceState: AnnounceState = AnnounceState.Stopped
        private set

    val isRunning: Boolean
        get() = synchronized(lock) { servers.isNotEmpty() }

    /** Bound IP addresses (formatted strings), empty when stopped. */
    fun boundAddresses(): List<String> = synchronized(lock) { bound.map { formatHost(it) } }

    /** Non-loopback bound addresses suitable for the phone's "Connect by address". */
    fun connectAddresses(): List<String> = synchronized(lock) {
        bound.filterNot(InetAddress::isLoopbackAddress).map { formatHost(it) }
    }

    /** Starts listening and returns the bound port. Idempotent when already running. */
    fun start(): Int = synchronized(lock) {
        if (servers.isNotEmpty()) return boundPort
        val addresses = sanitizeAddresses(addressProvider())
        require(addresses.isNotEmpty()) { "SyncListener has no local address to bind" }
        val newSelector = SelectorManager(Dispatchers.IO)
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        // NET-06: bounded, matching the connection cap. An unbounded cached pool let a port scan or a storm of
        // half-open links create a thread per socket.
        val newWorkers = Executors.newFixedThreadPool(SYNC_MAX_CONNECTIONS) { task ->
            Thread(task, "RiffSyncConnection").apply { isDaemon = true }
        }
        try {
            val (chosenPort, opened) = bindAll(newSelector, addresses, port)
            selector = newSelector
            scope = newScope
            workers = newWorkers
            servers += opened
            bound += addresses
            boundPort = chosenPort
            for (server in opened) {
                newScope.launch { acceptLoop(server, newScope, newWorkers) }
            }
            startAnnouncementLocked(chosenPort)
            chosenPort
        } catch (t: Throwable) {
            runCatching { announcer?.stop() }
            announceState = AnnounceState.Stopped
            runCatching { newScope.cancel() }
            runCatching { newWorkers.shutdownNow() }
            runCatching { newSelector.close() }
            throw t
        }
    }

    fun stop() {
        val toCloseServers: List<ServerSocket>
        val toCancelScope: CoroutineScope?
        val toShutdownWorkers: ExecutorService?
        val toCloseSelector: SelectorManager?
        synchronized(lock) {
            toCloseServers = servers.toList()
            servers.clear()
            bound.clear()
            boundPort = 0
            announceState = AnnounceState.Stopped
            toCancelScope = scope
            scope = null
            toShutdownWorkers = workers
            workers = null
            toCloseSelector = selector
            selector = null
        }
        runCatching { announcer?.stop() }
        toCloseServers.forEach { runCatching { it.close() } }
        activeLinks.toList().forEach { runCatching { it.close() } }
        activeLinks.clear()
        activePeers.clear()
        runCatching { toCancelScope?.cancel() }
        runCatching { toShutdownWorkers?.shutdownNow() }
        runCatching { toCloseSelector?.close() }
    }

    private fun startAnnouncementLocked(chosenPort: Int) {
        val activeAnnouncer = announcer
        val identity = announceIdentity
        if (activeAnnouncer == null || identity == null) {
            announceState = AnnounceState.Stopped
            return
        }
        val result = runCatching { activeAnnouncer.start(identity.name, identity.id, chosenPort) }.getOrElse { Result.failure(it) }
        announceState = result.fold(
            onSuccess = { instance -> AnnounceState.Active(instance, chosenPort) },
            onFailure = { error ->
                val connect = bound.filterNot(InetAddress::isLoopbackAddress).map(::formatHost)
                AnnounceState.Failed(
                    reason = error.message?.takeIf(String::isNotBlank) ?: "Windows mDNS announcement failed",
                    connectAddresses = connect,
                    port = chosenPort,
                )
            },
        )
    }

    /** Closes any active authenticated connection for [peerId], e.g. when the user forgets a phone. */
    fun disconnectPeer(peerId: String) {
        activePeers.remove(peerId)?.let { runCatching { it.close() } }
    }

    override fun close() = stop()

    private fun sanitizeAddresses(raw: List<InetAddress>): List<InetAddress> {
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<InetAddress>()
        for (addr in raw) {
            require(!addr.isAnyLocalAddress) { "SyncListener must never bind wildcard ${addr.hostAddress}" }
            require(!addr.isMulticastAddress && isLocalAddress(addr)) { "SyncListener refuses non-local bind ${addr.hostAddress}" }
            if (seen.add(addr.hostAddress)) result += addr
        }
        return result
    }

    private fun bindAll(selector: SelectorManager, addresses: List<InetAddress>, preferredPort: Int): Pair<Int, List<ServerSocket>> {
        val candidates: List<Int> = when {
            preferredPort == 0 -> listOf(0)
            else -> (0 until PORT_SEARCH_LIMIT).mapNotNull { delta -> (preferredPort + delta).takeIf { it in 1..65535 } } + 0
        }
        var lastError: Throwable? = null
        for (candidate in candidates) {
            val opened = mutableListOf<ServerSocket>()
            try {
                var targetPort = candidate
                for (address in addresses) {
                    val server = runBlocking { aSocket(selector).tcp().bind(address.hostAddress, targetPort) }
                    opened += server
                    if (targetPort == 0) targetPort = (server.localAddress as InetSocketAddress).port
                }
                return targetPort to opened
            } catch (e: Throwable) {
                lastError = e
                opened.forEach { runCatching { it.close() } }
            }
        }
        throw IOException("Could not bind Wi-Fi sync listener from port $preferredPort", lastError)
    }

    /**
     * NET-07: a closed server is the normal stop. Any other `accept()` failure (a selector or OS hiccup) is logged by
     * its type only (a message can name a peer) and retried after a bounded backoff, instead of ending this address's
     * accept loop for the life of the process.
     */
    private suspend fun acceptLoop(server: ServerSocket, parentScope: CoroutineScope, pool: ExecutorService) {
        var backoffMs = 0L
        while (!server.isClosed) {
            val socket = try {
                server.accept()
            } catch (t: Throwable) {
                if (server.isClosed) break
                backoffMs = if (backoffMs == 0L) ACCEPT_RETRY_MIN_MS else (backoffMs * 2).coerceAtMost(ACCEPT_RETRY_MAX_MS)
                System.err.println("RIFF_SYNC_ACCEPT_FAILED class=${t.javaClass.simpleName} retryMs=$backoffMs")
                kotlinx.coroutines.delay(backoffMs)
                continue
            }
            backoffMs = 0L
            parentScope.launch {
                // NET-06: a connection takes one of the bounded slots for its whole life (including the run on the
                // worker pool). Over the cap, the socket is closed at once rather than queued indefinitely.
                if (!connections.tryAcquire()) {
                    runCatching { socket.close() }
                    return@launch
                }
                val released = java.util.concurrent.atomic.AtomicBoolean(false)
                fun release() {
                    if (released.compareAndSet(false, true)) connections.release()
                }
                var handedOff = false
                try {
                    handedOff = handleSocket(socket, pool, ::release)
                } catch (_: Throwable) {
                    runCatching { socket.close() }
                } finally {
                    // Once the worker task owns the socket, it releases the slot when `serve` returns.
                    if (!handedOff) release()
                }
            }
        }
    }

    /**
     * NET-07: [release] frees the connection slot. It is called by the worker once `serve` returns; returning false
     * tells the accept loop to release it itself because no worker took the socket.
     */
    @OptIn(InternalAPI::class)
    private suspend fun handleSocket(socket: Socket, pool: ExecutorService, release: () -> Unit): Boolean {
        val remote = (socket.remoteAddress.toJavaAddress() as? java.net.InetSocketAddress)?.address
        if (remote == null || !isRemoteAllowed(remote)) {
            runCatching { socket.close() }
            onConnectionResult(SyncConnectionEvent.RefusedRemote(remote?.hostAddress))
            return false
        }
        val read = socket.openReadChannel()
        val write = socket.openWriteChannel(autoFlush = false)
        val acceptKey = upgradeWebSocket(read, write)
        if (acceptKey == null) {
            runCatching { socket.close() }
            return false
        }
        val connContext = SupervisorJob() + Dispatchers.IO
        val raw = RawWebSocket(
            input = read,
            output = write,
            maxFrameSize = SYNC_MAX_FRAME.toLong(),
            masking = false,
            coroutineContext = connContext,
        )
        val wsSession = DefaultWebSocketSession(
            session = raw,
            // NET-07: a heartbeat lets the stack detect a peer that vanished without closing (the previous pinger was
            // disabled, so a dead half-open link held its socket and worker until the 5-minute session idle timeout).
            pingIntervalMillis = SYNC_HEARTBEAT_MS,
            timeoutMillis = stepTimeoutMs,
        ).apply { start() }
        val wsLink = WebSocketFrameLink(wsSession) { runCatching { socket.close() } }
        val gated = PeerGateFrameLink(wsLink, activePeers)
        activeLinks += gated
        return try {
            pool.execute {
                var peer: PairedPeer? = null
                try {
                    peer = sync.serve(gated, stepTimeoutMs)
                } catch (_: Throwable) {
                    // Handled by closing the link below.
                } finally {
                    try {
                        activeLinks.remove(gated)
                        gated.close()
                        onConnectionResult(
                            SyncConnectionEvent.Served(
                                peer = peer,
                                remoteAddress = formatHost(remote),
                                kind = gated.firstMessageType,
                                failure = if (peer == null) gated.handshakeFailure else null,
                            ),
                        )
                    } finally {
                        release()
                    }
                }
            }
            true
        } catch (_: Throwable) {
            activeLinks.remove(gated)
            gated.close()
            false
        }
    }

    private suspend fun upgradeWebSocket(read: ByteReadChannel, write: ByteWriteChannel): String? {
        val request = try {
            withTimeoutOrNull(stepTimeoutMs) { parseRequest(read) }
        } catch (_: Throwable) {
            null
        } ?: return null
        val method: HttpMethod
        val path: String
        val upgrade: String?
        val connection: String?
        val version: String?
        val key: String?
        try {
            method = request.method
            path = request.uri.toString().substringBefore('?')
            upgrade = request.headers["Upgrade"]?.toString()?.trim()
            connection = request.headers["Connection"]?.toString()
            version = request.headers["Sec-WebSocket-Version"]?.toString()?.trim()
            key = request.headers["Sec-WebSocket-Key"]?.toString()?.trim()
        } finally {
            request.release()
        }
        if (method != HttpMethod.Get || path != SYNC_PATH) {
            writeHttpStatus(write, "404 Not Found")
            return null
        }
        val hasUpgradeToken = connection?.split(',')?.any { it.trim().equals("upgrade", ignoreCase = true) } == true
        if (!upgrade.equals("websocket", ignoreCase = true) || !hasUpgradeToken || version != "13" || key.isNullOrEmpty()) {
            writeHttpStatus(write, "400 Bad Request")
            return null
        }
        val accept = computeWebSocketAccept(key)
        val response = "HTTP/1.1 101 Switching Protocols\r\n" +
            "Upgrade: websocket\r\n" +
            "Connection: Upgrade\r\n" +
            "Sec-WebSocket-Accept: $accept\r\n\r\n"
        return try {
            write.writeFully(response.toByteArray(Charsets.US_ASCII))
            write.flush()
            accept
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun writeHttpStatus(write: ByteWriteChannel, status: String) {
        runCatching {
            val response = "HTTP/1.1 $status\r\nConnection: close\r\nContent-Length: 0\r\n\r\n"
            write.writeFully(response.toByteArray(Charsets.US_ASCII))
            write.flush()
        }
    }

    private fun computeWebSocketAccept(key: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest((key + WS_GUID).toByteArray(Charsets.US_ASCII))
        return Base64.getEncoder().encodeToString(digest)
    }

    private fun formatHost(address: InetAddress): String = address.hostAddress.substringBefore('%')
}
