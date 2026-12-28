package com.musicglass.personal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.musicglass.sync.FrameLink
import com.musicglass.sync.LaptopSync
import com.musicglass.sync.PairedPeer
import com.musicglass.sync.PairedPhones
import com.musicglass.sync.PairingWindow
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncIdentity
import java.io.DataInputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Wi-Fi sync Phase 1 on the phone: the store, and pairing and connecting over a real WebSocket to a fake laptop. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [36])
class WifiSyncTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val prefs get() = context.getSharedPreferences("wifi-sync-test", Context.MODE_PRIVATE)
    /** A reversible stand-in for the Keystore seal, so the test can see that nothing is kept in the clear. */
    private val seal = object : TokenSeal {
        override fun seal(plain: String) = "sealed:" + plain.reversed()
        override fun open(sealed: String) = sealed.removePrefix("sealed:").reversed()
    }
    private fun store() = WifiSyncStore(prefs, seal, { "Test phone" })
    private var laptop: FakeLaptop? = null
    @After fun tearDown() { laptop?.stop(); prefs.edit().clear().commit() }

    /**
     * The laptop's side, as the desktop app will run it: [LaptopSync] behind a WebSocket listener. A minimal RFC 6455
     * server (binary frames, the client's masks, close), enough for OkHttp's client.
     */
    private class FakeLaptop(val window: PairingWindow = PairingWindow(),
        session: (PairedPeer, com.musicglass.sync.SecureChannel, FrameLink) -> Unit = LaptopSync.Companion::answerPings) {
        class Phones : PairedPhones {
            val map = ConcurrentHashMap<String, PairedPeer>()
            override fun find(id: String) = map[id]
            override fun add(peer: PairedPeer) { map[peer.id] = peer }
        }
        val phones = Phones()
        private val server = ServerSocket(0, 4, java.net.InetAddress.getLoopbackAddress())
        val port get() = server.localPort
        private val sync = LaptopSync(SyncIdentity("laptop-1", "Desk"), window, phones, session)
        private val acceptor = thread(isDaemon = true) { while (!server.isClosed) runCatching { server.accept() }.getOrNull()?.let { s -> thread(isDaemon = true) { serve(s) } } }
        fun stop() { server.close() }

        private fun serve(socket: Socket) = socket.use { s ->
            val input = DataInputStream(s.getInputStream()); val output = s.getOutputStream()
            val headers = generateSequence { input.readLineCrlf() }.takeWhile { it.isNotEmpty() }.toList()
            if (headers.firstOrNull()?.startsWith("GET /riff-sync ") != true) { output.write("HTTP/1.1 404 Not Found\r\n\r\n".toByteArray()); return }
            val key = headers.first { it.startsWith("Sec-WebSocket-Key:", ignoreCase = true) }.substringAfter(':').trim()
            val accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()))
            output.write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n".toByteArray()); output.flush()
            val inbox = LinkedBlockingQueue<Any>(); val end = Any()
            val reader = thread(isDaemon = true) {
                try {
                    while (true) {
                        val b0 = input.readUnsignedByte(); val b1 = input.readUnsignedByte()
                        var length = (b1 and 0x7f).toLong()
                        if (length == 126L) length = input.readUnsignedShort().toLong() else if (length == 127L) length = input.readLong()
                        val mask = ByteArray(4).also(input::readFully)
                        val data = ByteArray(length.toInt()).also(input::readFully).also { d -> for (i in d.indices) d[i] = (d[i].toInt() xor mask[i % 4].toInt()).toByte() }
                        when (b0 and 0x0f) { 2 -> inbox.put(data); 8 -> { inbox.put(end); return@thread }; 9 -> synchronized(output) { frame(output, 10, data) } }
                    }
                } catch (_: Exception) { inbox.put(end) }
            }
            val link = object : FrameLink {
                override fun send(frame: ByteArray) = synchronized(output) { frame(output, 2, frame) }
                override fun receive(timeoutMs: Long): ByteArray = when (val next = inbox.poll(timeoutMs, TimeUnit.MILLISECONDS)) {
                    null -> throw SyncFailure.Timeout(); end -> { inbox.put(end); throw SyncFailure.Closed() }; else -> next as ByteArray }
                override fun close() { runCatching { synchronized(output) { frame(output, 8, ByteArray(0)) } } }
            }
            sync.serve(link, 5_000)
            reader.join(2_000)
        }

        private fun frame(out: OutputStream, opcode: Int, data: ByteArray) {
            out.write(0x80 or opcode)
            when { data.size < 126 -> out.write(data.size); data.size < 65_536 -> { out.write(126); out.write(data.size shr 8); out.write(data.size and 0xff) }
                else -> { out.write(127); for (i in 7 downTo 0) out.write(((data.size.toLong() shr (8 * i)) and 0xff).toInt()) } }
            out.write(data); out.flush()
        }
        private fun DataInputStream.readLineCrlf(): String {
            val line = StringBuilder()
            while (true) { val c = read(); if (c < 0 || c == '\n'.code) break; if (c != '\r'.code) line.append(c.toChar()) }
            return line.toString()
        }
    }

    @Test fun `the phone keeps one id, its pairing keys only sealed, and forgets a laptop`() {
        val store = store()
        val id = store.identity().id
        assertEquals(id, store().identity().id); assertEquals("Test phone", store.identity().name)
        val key = ByteArray(32) { it.toByte() }
        assertTrue(store.add(PairedPeer("laptop-1", "Desk", key), "192.168.1.20", 47120))
        val raw = prefs.getString("laptops", "")!!
        assertFalse("no key in the clear", raw.contains(android.util.Base64.encodeToString(key, android.util.Base64.NO_WRAP)))
        assertEquals(key.toList(), store.peer("laptop-1")!!.key.toList())
        assertEquals(listOf("Desk"), store.laptops().map { it.name })
        store.forget("laptop-1")
        assertTrue(store.laptops().isEmpty()); assertNull(store.peer("laptop-1"))
    }

    @Test fun `Sync now sends the phone's changes, takes the laptop's, and notes when it synced`() = kotlinx.coroutines.runBlocking {
        val owner = "s2_" + "c".repeat(64)
        val laptopData = com.musicglass.sync.MemorySyncStore()
        laptopData.change(com.musicglass.sync.SyncRecord("search", owner, "from the laptop", 1_700_000_000_000L, "laptop-1",
            body = encodeRecord(DataRecord.Search("From the laptop")).toByteArray()))
        val fake = FakeLaptop { peer, channel, link ->
            com.musicglass.sync.SyncSession(peer.id, channel, link, laptopData, object : com.musicglass.sync.SyncPeerHandler {}).run()
        }.also { laptop = it }
        val store = store()
        WifiSyncPhone.pair(store, "127.0.0.1", fake.port, fake.window.open())
        NotInterestedStore.get(context).add(NotInterestedEntry("fxsync00001", "Hidden on the phone"))
        val db = LibraryStateDb(context, null); val log = WifiSyncLog(context, null)
        try {
            val stores = WifiSyncStores(context, db, HistoryRepository(db, ScopeEpochs(db).also { it.warm() }, System::currentTimeMillis), { listOf(owner) })
            val taken = syncWithLaptop(store, store.laptops().single(), null, PhoneSyncStore(log, stores, store.identity().id), quietMs = 500)
            assertEquals(1, taken)
            assertTrue(SearchHistory.get(context).stored(owner).contains("From the laptop"))
            assertTrue(laptopData.all().any { it.kind == "hidden" && it.id == "fxsync00001" && it.device == store.identity().id })
            assertTrue(store.laptops().single().syncedAt > 0)
        } finally { log.close(); db.close(); NotInterestedStore.get(context).remove("fxsync00001") }
    }

    @Test fun `pairing over Wi-Fi with the laptop's code, then connecting and testing the link`() {
        val fake = FakeLaptop().also { laptop = it }
        val code = fake.window.open()
        val store = store()
        val paired = WifiSyncPhone.pair(store, "127.0.0.1", fake.port, code)
        assertEquals("Desk", paired.name)
        assertNotNull(fake.phones.find(store.identity().id))
        assertEquals(listOf("laptop-1"), store.laptops().map { it.id })
        val result = WifiSyncPhone.test(store, store.laptops().single(), FoundLaptop("Desk", "laptop-1", "Desk", "127.0.0.1", fake.port))
        assertTrue(result.found); assertTrue(result.reached); assertTrue(result.authentic); assertNotNull(result.roundTripMs)
        assertTrue(store.stepAt("authentic") > 0)
    }

    @Test fun `a wrong code is said plainly and keeps nothing, and an unanswered address says the Wi-Fi may keep devices apart`() {
        val fake = FakeLaptop().also { laptop = it }
        val code = fake.window.open()
        val store = store()
        try { WifiSyncPhone.pair(store, "127.0.0.1", fake.port, if (code == "00000000") "11111111" else "00000000"); fail() }
        catch (e: SyncFailure.WrongCode) { assertEquals(string(R.string.wifi_sync_wrong_code), wifiSyncProblem(e)) }
        assertTrue(store.laptops().isEmpty())
        val closed = ServerSocket(0).let { val p = it.localPort; it.close(); p }
        try { WifiSyncPhone.pair(store, "127.0.0.1", closed, code); fail() }
        catch (e: SyncUnreachable) { assertTrue(wifiSyncProblem(e).contains("hotspot")) }
    }

    @Test fun `a laptop that forgot the phone refuses it, and the test says so`() {
        val fake = FakeLaptop().also { laptop = it }
        val store = store()
        WifiSyncPhone.pair(store, "127.0.0.1", fake.port, fake.window.open())
        fake.phones.map.clear()
        val result = WifiSyncPhone.test(store, store.laptops().single(), null)
        assertTrue(result.reached); assertFalse(result.authentic); assertTrue(result.failure is SyncFailure.UnknownDevice)
    }

    @Test fun `Sync now throws Timeout and records error when peer never acknowledges before deadline`() {
        val owner = "s2_" + "d".repeat(64)
        // Silent laptop accepts auth and reads frames without ever acknowledging.
        val fake = FakeLaptop { _, _, link ->
            // Longer than a busy computer needs to read every store: a laptop that hangs up in time is no time-out.
            runCatching { Thread.sleep(15_000) }
            link.close()
        }.also { laptop = it }
        val store = store()
        WifiSyncPhone.pair(store, "127.0.0.1", fake.port, fake.window.open())
        NotInterestedStore.get(context).add(NotInterestedEntry("fxsync00002", "Unacked item"))
        val db = LibraryStateDb(context, null); val log = WifiSyncLog(context, null)
        try {
            val stores = WifiSyncStores(context, db, HistoryRepository(db, ScopeEpochs(db).also { it.warm() }, System::currentTimeMillis), { listOf(owner) })
            try {
                syncWithLaptop(store, store.laptops().single(), null, PhoneSyncStore(log, stores, store.identity().id), quietMs = 300, limitMs = 400)
                fail("expected SyncFailure.Timeout when peer never settles")
            } catch (_: SyncFailure.Timeout) {
                // Expected.
            }
            val saved = store.laptops().single()
            assertEquals(0L, saved.syncedAt)
            assertTrue("expected timeout error recorded on laptop", saved.lastError.isNotBlank())
        } finally { log.close(); db.close(); NotInterestedStore.get(context).remove("fxsync00002") }
    }
}
