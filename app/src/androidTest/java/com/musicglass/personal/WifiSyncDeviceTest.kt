package com.musicglass.personal

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.musicglass.sync.FrameLink
import com.musicglass.sync.LaptopSync
import com.musicglass.sync.MemorySyncStore
import com.musicglass.sync.PairedPeer
import com.musicglass.sync.PairedPhones
import com.musicglass.sync.PairingWindow
import com.musicglass.sync.SecureChannel
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncIdentity
import com.musicglass.sync.SyncPeerHandler
import com.musicglass.sync.SyncRecord
import com.musicglass.sync.SyncSession
import java.io.DataInputStream
import java.io.File
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Wi-Fi sync Phases 1 and 2 on the phone itself: the real Keystore seal, OkHttp's WebSocket, the SQLite change log and
 * the app's own stores, against a stand-in laptop ([LaptopSync] behind a minimal WebSocket server) on the phone's own
 * loopback, so no Wi-Fi, firewall or desktop app is involved. It pairs with the code, tests the link, syncs both ways,
 * then forgets the laptop and puts every store back as it was. It plays nothing and touches no account. Results also go
 * to `files/wifi-sync.txt`. Run on the side-by-side debug build with media at 0:
 *   adb shell am instrument -w -e class com.musicglass.personal.WifiSyncDeviceTest com.musicglass.personal.debug.test/androidx.test.runner.AndroidJUnitRunner
 */
@RunWith(AndroidJUnit4::class)
class WifiSyncDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val report = File(context.filesDir, "wifi-sync.txt").apply { writeText("") }
    private fun note(line: String) { android.util.Log.i("WifiSyncDevice", line); report.appendText(line + "\n") }

    @Test fun pairTestSyncAndForget() = runBlocking {
        val laptopData = MemorySyncStore()
        val account = SYNC_ACCOUNT_GUEST
        laptopData.change(SyncRecord("search", account, "riff device test", System.currentTimeMillis(), "laptop-standin",
            body = encodeRecord(DataRecord.Search("Riff device test")).toByteArray()))
        val laptop = StandInLaptop { peer, channel, link -> SyncSession(peer.id, channel, link, laptopData, object : SyncPeerHandler {}).run() }
        val store = WifiSyncStore.get(context)
        val hidden = NotInterestedEntry("riffsync001", "Wi-Fi sync device test")
        val searchesBefore = SearchHistory.get(context).stored(GUEST_SCOPE_KEY)
        var laptopId: String? = null
        try {
            val started = System.nanoTime()
            val paired = WifiSyncPhone.pair(store, "127.0.0.1", laptop.port, laptop.window.open())
            laptopId = paired.id
            note("paired ms=${(System.nanoTime() - started) / 1_000_000} name=${paired.name}")
            val sealed = context.getSharedPreferences(WIFI_SYNC_PREFS, android.content.Context.MODE_PRIVATE).all.values.joinToString(" ")
            assertTrue("the key is kept only sealed", !sealed.contains(Base64.getEncoder().encodeToString(paired.key)))
            note("key sealed by Keystore: yes")

            val row = store.laptops().single { it.id == paired.id }
            val test = WifiSyncPhone.test(store, row, null)
            note("test reached=${test.reached} authentic=${test.authentic} roundTripMs=${test.roundTripMs}")
            assertTrue(test.reached && test.authentic)

            NotInterestedStore.get(context).add(hidden)
            val synced = System.nanoTime()
            val taken = syncWithLaptop(store, store.laptops().single { it.id == paired.id }, null, phoneSyncStore(context))
            note("sync taken=$taken ms=${(System.nanoTime() - synced) / 1_000_000} laptop_records=${laptopData.all().size}")
            assertEquals(1, taken)
            assertTrue(SearchHistory.get(context).stored(GUEST_SCOPE_KEY).contains("Riff device test"))
            assertTrue(laptopData.all().any { it.kind == "hidden" && it.id == hidden.key })
            note("both ways: yes")
        } finally {
            laptopId?.let { store.forget(it); phoneSyncLog(context).forgetPeer(it) }
            NotInterestedStore.get(context).remove(hidden.key)
            SearchHistory.get(context).removeStored(GUEST_SCOPE_KEY, "Riff device test")
            laptop.stop()
            context.deleteDatabase("wifi_sync.db")
            note("cleaned: laptop forgotten, test entries removed, change log deleted; searches as before: " +
                "${SearchHistory.get(context).stored(GUEST_SCOPE_KEY) == searchesBefore}")
        }
    }

    /** The laptop's side as the desktop app will run it: [LaptopSync] behind a minimal RFC 6455 server on loopback. */
    private class StandInLaptop(session: (PairedPeer, SecureChannel, FrameLink) -> Unit) {
        val window = PairingWindow()
        private val phones = object : PairedPhones {
            val map = ConcurrentHashMap<String, PairedPeer>()
            override fun find(id: String) = map[id]
            override fun add(peer: PairedPeer) { map[peer.id] = peer }
        }
        private val server = ServerSocket(0, 4, java.net.InetAddress.getLoopbackAddress())
        val port get() = server.localPort
        private val sync = LaptopSync(SyncIdentity("laptop-standin", "Stand-in laptop"), window, phones, session)
        init { thread(isDaemon = true) { while (!server.isClosed) runCatching { server.accept() }.getOrNull()?.let { s -> thread(isDaemon = true) { serve(s) } } } }
        fun stop() { server.close() }

        private fun serve(socket: Socket): Unit = socket.use { s ->
            val input = DataInputStream(s.getInputStream()); val output = s.getOutputStream()
            val headers = generateSequence { input.line() }.takeWhile { it.isNotEmpty() }.toList()
            if (headers.firstOrNull()?.startsWith("GET /riff-sync ") != true) { output.write("HTTP/1.1 404 Not Found\r\n\r\n".toByteArray()); return }
            val key = headers.first { it.startsWith("Sec-WebSocket-Key:", ignoreCase = true) }.substringAfter(':').trim()
            val accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()))
            output.write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n".toByteArray()); output.flush()
            val inbox = LinkedBlockingQueue<Any>(); val end = Any()
            thread(isDaemon = true) {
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
            sync.serve(object : FrameLink {
                override fun send(frame: ByteArray) = synchronized(output) { frame(output, 2, frame) }
                override fun receive(timeoutMs: Long): ByteArray = when (val next = inbox.poll(timeoutMs, TimeUnit.MILLISECONDS)) {
                    null -> throw SyncFailure.Timeout(); end -> { inbox.put(end); throw SyncFailure.Closed() }; else -> next as ByteArray }
                override fun close() { runCatching { synchronized(output) { frame(output, 8, ByteArray(0)) } } }
            }, 5_000)
            Unit
        }

        private fun frame(out: OutputStream, opcode: Int, data: ByteArray) {
            out.write(0x80 or opcode)
            when { data.size < 126 -> out.write(data.size); data.size < 65_536 -> { out.write(126); out.write(data.size shr 8); out.write(data.size and 0xff) }
                else -> { out.write(127); for (i in 7 downTo 0) out.write(((data.size.toLong() shr (8 * i)) and 0xff).toInt()) } }
            out.write(data); out.flush()
        }
        private fun DataInputStream.line(): String {
            val line = StringBuilder()
            while (true) { val c = read(); if (c < 0 || c == '\n'.code) break; if (c != '\r'.code) line.append(c.toChar()) }
            return line.toString()
        }
    }
}
