package com.musicglass.desktop.sync

import com.musicglass.sync.FrameLink
import com.musicglass.sync.LaptopSync
import com.musicglass.sync.PairedPeer
import com.musicglass.sync.PairedPhones
import com.musicglass.sync.PairingWindow
import com.musicglass.sync.PhoneSync
import com.musicglass.sync.QueuedFrameLink
import com.musicglass.sync.SYNC_MAX_FRAME
import com.musicglass.sync.SYNC_PATH
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncIdentity
import com.musicglass.sync.isLocalAddress
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.DefaultWebSocketSession
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient as JdkHttpClient
import java.net.http.WebSocket as JdkWebSocket
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** PLAN.md Task 14.1: local-only Ktor WebSocket listener over the shared :riff-sync protocol. */
class SyncListenerTest {
    private val listeners = mutableListOf<SyncListener>()
    private val loopback = listOf(InetAddress.getLoopbackAddress())

    @After fun tearDown() {
        listeners.forEach { runCatching { it.stop() } }
        listeners.clear()
    }

    private class MemoryPhones : PairedPhones {
        val map = ConcurrentHashMap<String, PairedPeer>()
        override fun find(id: String): PairedPeer? = map[id]
        override fun add(peer: PairedPeer) { map[peer.id] = peer }
    }

    private fun startListener(
        window: PairingWindow = PairingWindow(),
        phones: PairedPhones = MemoryPhones(),
        port: Int = 0,
        isRemoteAllowed: (InetAddress) -> Boolean = ::isLocalAddress,
        onEvent: (SyncConnectionEvent) -> Unit = {},
    ): SyncListener {
        val sync = LaptopSync(SyncIdentity("laptop-1", "Desk"), window, phones)
        return SyncListener(
            sync = sync,
            port = port,
            addressProvider = { loopback },
            isRemoteAllowed = isRemoteAllowed,
            stepTimeoutMs = 5_000L,
            onConnectionResult = onEvent,
        ).also {
            listeners += it
            it.start()
        }
    }

    /** Independent RFC 6455 client via JDK 21's WebSocket API (not Ktor). */
    private fun openJdkWebSocket(port: Int): Pair<FrameLink, JdkWebSocket> {
        val partial = ByteArrayOutputStream()
        lateinit var link: QueuedFrameLink
        val ws = JdkHttpClient.newHttpClient().newWebSocketBuilder()
            .buildAsync(URI("ws://127.0.0.1:$port$SYNC_PATH"), object : JdkWebSocket.Listener {
                override fun onOpen(webSocket: JdkWebSocket) {
                    webSocket.request(1)
                }

                override fun onBinary(webSocket: JdkWebSocket, data: ByteBuffer, last: Boolean): CompletionStage<*>? {
                    val chunk = ByteArray(data.remaining())
                    data.get(chunk)
                    partial.write(chunk)
                    if (last) {
                        val full = partial.toByteArray()
                        partial.reset()
                        link.deliver(full)
                    }
                    webSocket.request(1)
                    return null
                }

                override fun onText(webSocket: JdkWebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
                    webSocket.abort()
                    link.closed()
                    return null
                }

                override fun onClose(webSocket: JdkWebSocket, statusCode: Int, reason: String): CompletionStage<*>? {
                    link.closed()
                    return CompletableFuture.completedFuture(null)
                }

                override fun onError(webSocket: JdkWebSocket, error: Throwable) {
                    link.closed()
                }
            }).get(5, TimeUnit.SECONDS)
        link = QueuedFrameLink(
            sender = { frame ->
                try {
                    ws.sendBinary(ByteBuffer.wrap(frame), true).get(5, TimeUnit.SECONDS)
                } catch (_: Throwable) {
                    throw SyncFailure.Closed()
                }
            },
            closer = { runCatching { ws.sendClose(JdkWebSocket.NORMAL_CLOSURE, "").get(2, TimeUnit.SECONDS) }; runCatching { ws.abort() } },
        )
        return link to ws
    }

    @Test fun pairsConnectsAndPingsOverRealLoopbackWithJdkAndKtorClients() {
        val window = PairingWindow()
        val phones = MemoryPhones()
        val listener = startListener(window = window, phones = phones)
        val code = window.open()
        val phone = SyncIdentity("phone-1", "Pixel")

        // Pair using JDK 21's independent WebSocket client.
        val (pairLink, _) = openJdkWebSocket(listener.boundPort)
        val pairedLaptop = try {
            PhoneSync.pair(pairLink, phone, code, timeoutMs = 5_000L)
        } finally {
            pairLink.close()
        }
        assertEquals("laptop-1", pairedLaptop.id)
        assertEquals("Desk", pairedLaptop.name)
        assertNotNull(phones.find("phone-1"))

        // Connect and ping using JDK WebSocket client.
        val (connLink, _) = openJdkWebSocket(listener.boundPort)
        try {
            val (channel, name) = PhoneSync.connect(connLink, phone, pairedLaptop, timeoutMs = 5_000L)
            assertEquals("Desk", name)
            repeat(3) {
                val rtt = PhoneSync.ping(connLink, channel, timeoutMs = 5_000L)
                assertTrue(rtt >= 0L)
            }
        } finally {
            connLink.close()
        }

        // Also connect and ping using Ktor CIO's WebSocket client.
        val ktorClient = HttpClient(CIO) { install(WebSockets) }
        try {
            val session = runBlocking { ktorClient.webSocketSession("ws://127.0.0.1:${listener.boundPort}$SYNC_PATH") }
            val ktorLink = WebSocketFrameLink(session as DefaultWebSocketSession)
            try {
                val (channel, name) = PhoneSync.connect(ktorLink, phone, pairedLaptop, timeoutMs = 5_000L)
                assertEquals("Desk", name)
                val rtt = PhoneSync.ping(ktorLink, channel, timeoutMs = 5_000L)
                assertTrue(rtt >= 0L)
            } finally {
                ktorLink.close()
            }
        } finally {
            ktorClient.close()
        }
    }

    @Test fun wrongCodeIsRefusedAndNonLocalRemoteIsClosedBeforeUpgrade() {
        val window = PairingWindow()
        val phones = MemoryPhones()
        val listener = startListener(window = window, phones = phones)
        val code = window.open()
        val wrong = if (code == "00000000") "11111111" else "00000000"
        val (pairLink, _) = openJdkWebSocket(listener.boundPort)
        try {
            assertFailsWith<SyncFailure.WrongCode> {
                PhoneSync.pair(pairLink, SyncIdentity("phone-1", "Pixel"), wrong, timeoutMs = 5_000L)
            }
        } finally {
            pairLink.close()
        }
        assertTrue(phones.map.isEmpty())

        // Verify isLocalAddress rejects internet addresses and SyncListener closes non-local remotes before upgrade.
        assertFalse(isLocalAddress(InetAddress.getByName("8.8.8.8")))
        assertFalse(isLocalAddress(InetAddress.getByName("203.0.113.10")))
        assertFalse(isLocalAddress(InetAddress.getByName("2001:4860:4860::8888")))

        val refused = CountDownLatch(1)
        val events = CopyOnWriteArrayList<SyncConnectionEvent>()
        val strict = startListener(
            isRemoteAllowed = { false },
            onEvent = { e -> events += e; if (e is SyncConnectionEvent.RefusedRemote) refused.countDown() },
        )
        Socket("127.0.0.1", strict.boundPort).use { raw ->
            raw.soTimeout = 3_000
            raw.getOutputStream().write(
                ("GET $SYNC_PATH HTTP/1.1\r\nHost: 127.0.0.1\r\nUpgrade: websocket\r\n" +
                    "Connection: Upgrade\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n" +
                    "Sec-WebSocket-Version: 13\r\n\r\n").toByteArray(Charsets.US_ASCII)
            )
            raw.getOutputStream().flush()
            val firstByte = runCatching { raw.getInputStream().read() }.getOrDefault(-1)
            assertEquals(-1, firstByte, "non-local remote must receive no HTTP/WebSocket upgrade bytes")
        }
        assertTrue(refused.await(3, TimeUnit.SECONDS))
        assertTrue(events.any { it is SyncConnectionEvent.RefusedRemote })
    }

    @Test fun virtualAdaptersAreRecognisedSoTheQrCodeNamesTheWiFiAddress() {
        // Owner, 1 December 2026: VirtualBox's host-only adapter was listed before Wi-Fi, and the QR code named it.
        listOf(
            "ethernet_32775" to "VirtualBox Host-Only Ethernet Adapter",
            "vboxnet0" to "vboxnet0",
            "eth5" to "VMware Virtual Ethernet Adapter for VMnet8",
            "eth9" to "Hyper-V Virtual Ethernet Adapter",
            "eth10" to "vEthernet (WSL)",
            "docker0" to "docker0",
            "virbr0" to "virbr0",
            "net7" to "TAP-Windows Adapter V9",
            "net8" to "OpenVPN Data Channel Offload for NordVPN",
            "tailscale0" to "Tailscale Tunnel",
            "net9" to "WireGuard Tunnel",
            "eth11" to "Bluetooth Device (Personal Area Network)",
            "CloudflareWARP" to "Cloudflare WARP Interface Tunnel",
            "eth9" to "ProtonVPN TUN",
        ).forEach { (name, display) -> assertTrue(isVirtualSyncAdapter(name, display), display) }
        listOf(
            "wireless_32768" to "Intel(R) Wi-Fi 6E AX211 160MHz",
            "ethernet_32769" to "Realtek PCIe GbE Family Controller",
            "wlan0" to "wlan0",
            "enp3s0" to "enp3s0",
            "eth0" to "Killer E2600 Gigabit Ethernet Controller",
        ).forEach { (name, display) -> assertFalse(isVirtualSyncAdapter(name, display), display) }
    }

    @Test fun filtersBindAddressesNeverWildcardAndStepsToNextFreePortWhenTaken() {
        val filtered = filterSyncBindAddresses(
            listOf(
                InetAddress.getByName("0.0.0.0"),
                InetAddress.getByName("::"),
                InetAddress.getByName("8.8.8.8"),
                InetAddress.getByName("224.0.0.1"),
                InetAddress.getByName("127.0.0.1"),
                InetAddress.getByName("192.168.1.20"),
                InetAddress.getByName("100.64.0.42"),
                InetAddress.getByName("169.254.12.3"),
                InetAddress.getByName("fd12:3456::1"),
                InetAddress.getByName("192.168.1.20"),
            )
        ).map(InetAddress::getHostAddress)
        assertEquals(listOf("192.168.1.20", "100.64.0.42", "169.254.12.3", "fd12:3456:0:0:0:0:0:1"), filtered)

        val badListener = SyncListener(
            sync = LaptopSync(SyncIdentity("laptop-1", "Desk"), PairingWindow(), MemoryPhones()),
            port = 0,
            addressProvider = { listOf(InetAddress.getByName("0.0.0.0")) },
        )
        assertFailsWith<IllegalArgumentException> { badListener.start() }

        ServerSocket(0, 4, InetAddress.getLoopbackAddress()).use { blocker ->
            val occupied = blocker.localPort
            val listener = startListener(port = occupied)
            assertNotEquals(occupied, listener.boundPort)
            assertTrue(listener.boundPort > occupied || listener.boundPort in 1..65535)
            assertEquals(listOf("127.0.0.1"), listener.boundAddresses())
        }
    }

    @Test fun rejectsWrongPathTextFramesAndOversizedFrames() {
        val listener = startListener()

        // Wrong path gets 404.
        Socket("127.0.0.1", listener.boundPort).use { raw ->
            raw.soTimeout = 3_000
            raw.getOutputStream().write("GET /wrong HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n".toByteArray(Charsets.US_ASCII))
            raw.getOutputStream().flush()
            val status = raw.getInputStream().bufferedReader().readLine()
            assertTrue(status.startsWith("HTTP/1.1 404"), "expected 404, got $status")
        }

        // Text frame closes the link.
        val (textLink, textWs) = openJdkWebSocket(listener.boundPort)
        try {
            textWs.sendText("hello", true).get(5, TimeUnit.SECONDS)
            assertFailsWith<SyncFailure.Closed> { textLink.receive(3_000L) }
        } finally {
            textLink.close()
        }

        // Oversized binary frame (> SYNC_MAX_FRAME) is refused and closes the link.
        val (bigLink, bigWs) = openJdkWebSocket(listener.boundPort)
        try {
            val tooBig = ByteArray(SYNC_MAX_FRAME + 1)
            runCatching { bigWs.sendBinary(ByteBuffer.wrap(tooBig), true).get(5, TimeUnit.SECONDS) }
            assertFailsWith<SyncFailure.Closed> { bigLink.receive(3_000L) }
        } finally {
            bigLink.close()
        }
    }

    @Test fun servesOneAuthenticatedConnectionPerPhoneIdAtATime() {
        val window = PairingWindow()
        val phones = MemoryPhones()
        val listener = startListener(window = window, phones = phones)

        val phoneA = SyncIdentity("phone-a", "Phone A")
        val phoneB = SyncIdentity("phone-b", "Phone B")
        val laptopForA = openJdkWebSocket(listener.boundPort).first.let { link ->
            try { PhoneSync.pair(link, phoneA, window.open(), 5_000L) } finally { link.close() }
        }
        val laptopForB = openJdkWebSocket(listener.boundPort).first.let { link ->
            try { PhoneSync.pair(link, phoneB, window.open(), 5_000L) } finally { link.close() }
        }

        // Open authenticated connections for both Phone A and Phone B.
        val (connA1, _) = openJdkWebSocket(listener.boundPort)
        val (connB, _) = openJdkWebSocket(listener.boundPort)
        try {
            val (chA1, _) = PhoneSync.connect(connA1, phoneA, laptopForA, 5_000L)
            val (chB, _) = PhoneSync.connect(connB, phoneB, laptopForB, 5_000L)
            assertTrue(PhoneSync.ping(connA1, chA1, 5_000L) >= 0L)
            assertTrue(PhoneSync.ping(connB, chB, 5_000L) >= 0L)

            // An unauthenticated peer claiming phone-a with a wrong key must NOT evict connA1.
            val fakeLaptopKey = PairedPeer(laptopForA.id, laptopForA.name, ByteArray(32) { 0x55 })
            val (spoof, _) = openJdkWebSocket(listener.boundPort)
            try {
                assertFailsWith<SyncFailure.NotAuthentic> { PhoneSync.connect(spoof, phoneA, fakeLaptopKey, 5_000L) }
            } finally {
                spoof.close()
            }
            assertTrue(PhoneSync.ping(connA1, chA1, 5_000L) >= 0L, "unauthenticated attempt must not drop live session")

            // A second authenticated connection for phone-a replaces connA1 while leaving phone-b alive.
            val (connA2, _) = openJdkWebSocket(listener.boundPort)
            try {
                val (chA2, _) = PhoneSync.connect(connA2, phoneA, laptopForA, 5_000L)
                assertTrue(PhoneSync.ping(connA2, chA2, 5_000L) >= 0L)
                assertFailsWith<SyncFailure.Closed> { PhoneSync.ping(connA1, chA1, 3_000L) }
                assertTrue(PhoneSync.ping(connB, chB, 5_000L) >= 0L, "other phone id stays connected")
            } finally {
                connA2.close()
            }
        } finally {
            connA1.close()
            connB.close()
        }

        // Stop closes the listener and releases its state.
        listener.stop()
        assertFalse(listener.isRunning)
        assertEquals(0, listener.boundPort)
        assertTrue(SYNC_FIREWALL_NOTICE.contains("Tailscale", ignoreCase = true))
        assertTrue(SYNC_FIREWALL_NOTICE.contains("refuse", ignoreCase = true))
    }
}
