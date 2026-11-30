package com.musicglass.desktop.sync

import com.musicglass.sync.FrameLink
import com.musicglass.sync.PhoneSync
import com.musicglass.sync.QueuedFrameLink
import com.musicglass.sync.SYNC_PATH
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncIdentity
import java.io.File
import java.net.InetAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PLAN.md Tasks 14.3 & 14.4: DPAPI-sealed pairing, wrong-code refusal, forget, firewall gate and diagnostics. */
class DesktopPairedPhonesTest {
    @get:Rule val folder = TemporaryFolder()

    private fun openLoopbackLink(port: Int): FrameLink {
        val client = HttpClient.newHttpClient()
        lateinit var link: QueuedFrameLink
        val wsRef = arrayOfNulls<WebSocket>(1)
        link = QueuedFrameLink(
            sender = { frame ->
                val ws = wsRef[0] ?: throw SyncFailure.Closed()
                try {
                    ws.sendBinary(ByteBuffer.wrap(frame), true).get(10, TimeUnit.SECONDS)
                } catch (_: Throwable) {
                    throw SyncFailure.Closed()
                }
            },
            closer = {
                wsRef[0]?.let { runCatching { it.sendClose(WebSocket.NORMAL_CLOSURE, "").get(2, TimeUnit.SECONDS) } }
                wsRef[0]?.abort()
            },
        )
        val buffer = java.io.ByteArrayOutputStream()
        val ws = client.newWebSocketBuilder()
            .buildAsync(
                URI("ws://127.0.0.1:$port$SYNC_PATH"),
                object : WebSocket.Listener {
                    override fun onBinary(webSocket: WebSocket, data: ByteBuffer, last: Boolean): CompletionStage<*> {
                        val chunk = ByteArray(data.remaining())
                        data.get(chunk)
                        buffer.write(chunk)
                        if (last) {
                            link.deliver(buffer.toByteArray())
                            buffer.reset()
                        }
                        webSocket.request(1)
                        return CompletableFuture.completedFuture(null)
                    }

                    override fun onClose(webSocket: WebSocket, statusCode: Int, reason: String?): CompletionStage<*> {
                        link.closed()
                        return CompletableFuture.completedFuture(null)
                    }

                    override fun onError(webSocket: WebSocket, error: Throwable?) {
                        link.closed()
                    }
                },
            )
            .get(10, TimeUnit.SECONDS)
        wsRef[0] = ws
        return link
    }

    private fun noopAnnouncer(): SyncAnnouncer = object : SyncAnnouncer {
        override fun start(name: String, id: String, port: Int): Result<String> =
            Result.success(sanitizeMdnsInstanceName(name))
        override fun stop() {}
    }

    private fun containsBytes(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty() || haystack.size < needle.size) return false
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return true
        }
        return false
    }

    private fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(20L)
        }
        assertTrue(predicate(), "Condition did not become true within $timeoutMs ms")
    }

    @Test fun syncDefaultsToOnAndAnExplicitOffSurvivesRestart() {
        val dir = folder.newFolder("sync-defaults")
        val phones = DesktopPairedPhones(dir)
        assertTrue(phones.isEnabled())
        phones.setEnabled(false)
        assertFalse(DesktopPairedPhones(dir).isEnabled())
    }

    @Test fun pairsThroughListenerSealsKeyWithDpapiOnlyAndForgetRefusesReconnect() {
        val dir = folder.newFolder("sync-dpapi")
        val now = AtomicLong(1_700_000_000_000L)
        val controller = DesktopWifiSyncController(
            directory = dir,
            port = 0,
            addressProvider = { listOf(InetAddress.getLoopbackAddress()) },
            announcerFactory = ::noopAnnouncer,
            clock = now::get,
        )
        try {
            // The switch turns on at once; the firewall notice, shown under it while off, is marked seen.
            assertFalse(controller.state.value.firewallNoticeSeen)
            controller.requestEnable()
            assertFalse(controller.state.value.firewallPromptOpen)
            assertTrue(controller.state.value.enabled)
            assertTrue(controller.state.value.firewallNoticeSeen)
            assertTrue(controller.state.value.running)
            val port = assertNotNull(controller.state.value.boundPort)

            val code = assertNotNull(controller.openPairing())
            assertEquals(8, code.length)
            assertFalse(controller.state.value.toString().contains(code), "Pairing code must never appear in state toString()")

            val phoneId = SyncIdentity("phone-pixel-9", "Pixel 9")
            val pairedLaptop = PhoneSync.pair(openLoopbackLink(port), phoneId, code)
            assertEquals(controller.phones.identity().id, pairedLaptop.id)
            assertEquals(32, pairedLaptop.key.size)

            awaitCondition { controller.state.value.pairedPhones.any { it.id == phoneId.id } }
            assertNull(controller.state.value.pairingCode, "Successful pairing must close the pairing window")
            assertEquals("Paired with Pixel 9", controller.state.value.lastConnectionResult)

            // Verify key is present via DPAPI unseal, and NEVER appears in clear (raw, hex or Base64) on disk.
            val storedPeer = assertNotNull(controller.phones.find(phoneId.id))
            assertTrue(storedPeer.key.contentEquals(pairedLaptop.key))
            val hexKey = pairedLaptop.key.joinToString("") { "%02x".format(it) }.toByteArray(Charsets.UTF_8)
            val b64Key = Base64.getEncoder().encode(pairedLaptop.key)
            val files = dir.walkTopDown().filter(File::isFile).toList()
            assertTrue(files.any { it.extension == "dpapi" }, "Expected a DPAPI-sealed key file")
            for (file in files) {
                val bytes = file.readBytes()
                assertFalse(containsBytes(bytes, pairedLaptop.key), "Raw key bytes leaked in ${file.name}")
                assertFalse(containsBytes(bytes, hexKey), "Hex key leaked in ${file.name}")
                assertFalse(containsBytes(bytes, b64Key), "Base64 key leaked in ${file.name}")
            }

            // Reconnect and ping over the encrypted channel.
            now.addAndGet(5_000L)
            val link = openLoopbackLink(port)
            try {
                val (channel, _) = PhoneSync.connect(link, phoneId, pairedLaptop)
                assertTrue(PhoneSync.ping(link, channel) >= 0L)
            } finally {
                link.close()
            }
            awaitCondition { controller.state.value.lastConnectionResult == "Connected (Pixel 9)" }

            val facts = controller.diagnosticsFacts().toMap()
            assertTrue(facts.getValue("Listener").contains("port $port"))
            assertTrue(facts.getValue("Announcement").startsWith("Up ("))
            assertEquals("1", facts.getValue("Paired phones"))
            assertEquals("Connected (Pixel 9)", facts.getValue("Last connection"))

            // Forget removes key and makes the phone's next connection fail with UnknownDevice.
            controller.forgetPhone(phoneId.id)
            assertTrue(controller.state.value.pairedPhones.isEmpty())
            assertNull(controller.phones.find(phoneId.id))

            assertFailsWith<SyncFailure.UnknownDevice> {
                PhoneSync.connect(openLoopbackLink(port), phoneId, pairedLaptop)
            }
            awaitCondition { controller.state.value.lastConnectionResult == wifiSyncProblemText(SyncFailure.UnknownDevice()) }
        } finally {
            controller.close()
        }
        assertFalse(controller.state.value.running)
        assertEquals(AnnounceState.Stopped, controller.state.value.announceState)

        // Restart preserves stable identity and firewallNoticeSeen flag.
        val reopened = DesktopPairedPhones(File(dir, "wifi-sync"))
        assertEquals(controller.phones.identity().id, reopened.identity().id)
        assertTrue(reopened.firewallNoticeSeen())
    }

    @Test fun wrongPairingCodeIsRefusedOnBothSidesAndRotatesAfterThreeTries() {
        val dir = folder.newFolder("sync-wrong-code")
        val controller = DesktopWifiSyncController(
            directory = dir,
            port = 0,
            addressProvider = { listOf(InetAddress.getLoopbackAddress()) },
            announcerFactory = ::noopAnnouncer,
        )
        try {
            controller.confirmFirewallAndEnable()
            val port = assertNotNull(controller.state.value.boundPort)
            val firstCode = assertNotNull(controller.openPairing())
            val wrongCode = if (firstCode == "00000000") "99999999" else "00000000"
            val phoneId = SyncIdentity("phone-bad", "Bad Phone")

            repeat(3) {
                assertFailsWith<SyncFailure.WrongCode> {
                    PhoneSync.pair(openLoopbackLink(port), phoneId, wrongCode)
                }
            }
            awaitCondition { controller.state.value.lastConnectionResult == wifiSyncProblemText(SyncFailure.WrongCode()) }
            assertTrue(controller.state.value.pairedPhones.isEmpty())

            // Fourth try hits TooManyTries and generates a new code.
            assertFailsWith<SyncFailure.TooManyTries> {
                PhoneSync.pair(openLoopbackLink(port), phoneId, wrongCode)
            }
            awaitCondition { controller.state.value.lastConnectionResult == wifiSyncProblemText(SyncFailure.TooManyTries()) }
            val rotatedCode = assertNotNull(controller.state.value.pairingCode)
            assertEquals(8, rotatedCode.length)
            assertNotEquals(firstCode, rotatedCode)
        } finally {
            controller.close()
        }
    }
}
