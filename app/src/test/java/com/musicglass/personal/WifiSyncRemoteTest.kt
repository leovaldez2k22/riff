package com.musicglass.personal

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.musicglass.sync.FrameLink
import com.musicglass.sync.LaptopSync
import com.musicglass.sync.NowPlaying
import com.musicglass.sync.PairedPeer
import com.musicglass.sync.PairedPhones
import com.musicglass.sync.PairingWindow
import com.musicglass.sync.QueueEdit
import com.musicglass.sync.QueueEditResult
import com.musicglass.sync.QueueEntry as SyncQueueEntry
import com.musicglass.sync.QueueSnapshot
import com.musicglass.sync.SecureChannel
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncIdentity
import com.musicglass.sync.SyncPeerHandler
import com.musicglass.sync.SyncSession
import com.musicglass.sync.SyncSong
import java.io.DataInputStream
import java.io.OutputStream
import java.lang.reflect.Proxy
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * JVM tests for the phone side of the touch remote (plan item 34, `docs/touch-remote-plan-2026-11-23.md`):
 * pure optimistic edit state, off-state probe gating, and end-to-end loopback WebSocket checks against
 * [LaptopSync] covering watch on/off, a 2,100-entry multi-part queue, every edit, and `gone`/`refused` rollback.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WifiSyncRemoteTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val prefs get() = context.getSharedPreferences("wifi-sync-remote-test", Context.MODE_PRIVATE)
    private val seal = object : TokenSeal {
        override fun seal(plain: String) = "sealed:" + plain.reversed()
        override fun open(sealed: String) = sealed.removePrefix("sealed:").reversed()
    }
    private fun store() = WifiSyncStore(prefs, seal, { "Test phone" })
    private var server: StandInLaptop? = null
    private var activeLink: WifiSyncLink? = null

    @After fun tearDown() {
        activeLink?.shutdown(); activeLink = null
        server?.stop(); server = null
        prefs.edit().clear().commit()
    }

    private fun stubGateway(): PlaybackGateway = Proxy.newProxyInstance(
        PlaybackGateway::class.java.classLoader, arrayOf(PlaybackGateway::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "getState" -> PlaybackUiState()
            "getPositionMs", "currentPositionMs" -> 0L
            "hashCode" -> 0; "equals" -> false; "toString" -> "stub-gateway"
            else -> null
        }
    } as PlaybackGateway

    private fun awaitMain(timeoutMs: Long = 5_000, predicate: () -> Boolean) {
        val until = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("timed out waiting for touch-remote condition", predicate())
    }

    private fun entry(id: String, title: String = "Song $id") =
        SyncQueueEntry(id, SyncSong("fx${id.padStart(9, '0').takeLast(9)}", title, "Artist", "", 180_000))

    @Test fun `optimistic edits hold across ok until matching snapshot and undo on gone or refused`() {
        val state = RemoteQueueState()
        val base = QueueSnapshot(1, listOf(entry("e1"), entry("e2"), entry("e3"), entry("e4")), "e1")
        state.onSnapshot(base)
        assertTrue(state.acceptedOnce)
        assertFalse(state.unavailable)

        // PlayNext e4 -> displayed moves e4 right after e1 immediately.
        val playNext = QueueEdit.PlayNext("r1", 1, "e4")
        state.addPending(playNext)
        assertEquals(listOf("e1", "e4", "e2", "e3"), state.displayed!!.entries.map { it.entryId })

        // OK at revision 2 arrives before snapshot rev 2 -> optimistic order holds without flicker.
        assertEquals(QueueEditResult.Status.OK, state.onEditResult(QueueEditResult("r1", QueueEditResult.Status.OK, 2)))
        assertEquals(listOf("e1", "e4", "e2", "e3"), state.displayed!!.entries.map { it.entryId })
        assertEquals(1, state.pendingEdits.size)

        // Snapshot rev 2 arrives -> confirmed pending edit clears cleanly.
        state.onSnapshot(QueueSnapshot(2, listOf(entry("e1"), entry("e4"), entry("e2"), entry("e3")), "e1"))
        assertTrue(state.pendingEdits.isEmpty())

        // Remove e2 optimistically, then laptop replies GONE -> immediately undone.
        state.addPending(QueueEdit.Remove("r2", 2, "e2"))
        assertEquals(listOf("e1", "e4", "e3"), state.displayed!!.entries.map { it.entryId })
        assertEquals(QueueEditResult.Status.GONE, state.onEditResult(QueueEditResult("r2", QueueEditResult.Status.GONE, 2)))
        assertEquals(listOf("e1", "e4", "e2", "e3"), state.displayed!!.entries.map { it.entryId })

        // Move e3 to top optimistically, then laptop replies REFUSED -> immediately undone.
        state.addPending(QueueEdit.Move("r3", 2, "e3", null))
        assertEquals(listOf("e3", "e1", "e4", "e2"), state.displayed!!.entries.map { it.entryId })
        assertEquals(QueueEditResult.Status.REFUSED, state.onEditResult(QueueEditResult("r3", QueueEditResult.Status.REFUSED, 2)))
        assertEquals(listOf("e1", "e4", "e2", "e3"), state.displayed!!.entries.map { it.entryId })
    }

    @Test fun `off state on laptop answers queue unavailable and keeps entry point hidden`() {
        val connected = CountDownLatch(1)
        val fake = StandInLaptop { peer, channel, link ->
            val session = SyncSession(peer.id, channel, link, store = null, handler = object : SyncPeerHandler {})
            connected.countDown()
            session.run()
        }.also { server = it }

        val store = store()
        WifiSyncPhone.pair(store, "127.0.0.1", fake.port, fake.window.open())
        val link = WifiSyncLink(context, stubGateway(), onNotice = {}, store = store, dataStore = { null })
            .also { activeLink = it }

        assertTrue(link.connect(store.laptops().single()))
        assertTrue(connected.await(5, TimeUnit.SECONDS))
        awaitMain { link.connected != null && link.remoteQueue.unavailable }
        assertFalse(link.remoteQueue.acceptedOnce)
        assertEquals(null, link.remoteQueue.displayed)
    }

    @Test fun `watch long queue each edit and gone rollback over real WebSocket`() {
        val watchLog = CopyOnWriteArrayList<Boolean>()
        val refuseNext = AtomicBoolean(false)
        val queueLock = Any()
        var laptopRevision = 1L
        val laptopEntries = (0 until 2_100).map { entry("e$it", "Track $it") }.toMutableList()
        var laptopCurrent: String? = "e0"
        val laptopSessionRef = AtomicReference<SyncSession?>()
        val connected = CountDownLatch(1)

        fun snapshotLocked() = QueueSnapshot(laptopRevision, laptopEntries.toList(), laptopCurrent)

        val fake = StandInLaptop { peer, channel, link ->
            lateinit var session: SyncSession
            session = SyncSession(peer.id, channel, link, store = null, handler = object : SyncPeerHandler {
                override fun onQueueWatch(on: Boolean): Boolean {
                    watchLog.add(on)
                    if (on) {
                        val snap = synchronized(queueLock) { snapshotLocked() }
                        session.sendQueue(snap)
                    }
                    return true
                }

                override fun onQueueEdit(edit: QueueEdit): QueueEditResult {
                    if (refuseNext.compareAndSet(true, false)) {
                        return QueueEditResult(edit.requestId, QueueEditResult.Status.REFUSED, synchronized(queueLock) { laptopRevision })
                    }
                    val (result, snap) = synchronized(queueLock) {
                        val at = laptopEntries.indexOfFirst { it.entryId == edit.entryId }
                        if (at < 0) return@synchronized QueueEditResult(edit.requestId, QueueEditResult.Status.GONE, laptopRevision) to null
                        when (edit) {
                            is QueueEdit.Remove -> {
                                laptopEntries.removeAt(at)
                                if (laptopCurrent == edit.entryId) laptopCurrent = laptopEntries.firstOrNull()?.entryId
                            }
                            is QueueEdit.Move -> {
                                val moved = laptopEntries.removeAt(at)
                                val target = if (edit.afterEntryId == null) 0 else {
                                    val after = laptopEntries.indexOfFirst { it.entryId == edit.afterEntryId }
                                    if (after < 0) {
                                        laptopEntries.add(at, moved)
                                        return@synchronized QueueEditResult(edit.requestId, QueueEditResult.Status.GONE, laptopRevision) to null
                                    }
                                    after + 1
                                }
                                laptopEntries.add(target, moved)
                            }
                            is QueueEdit.Jump -> laptopCurrent = edit.entryId
                            is QueueEdit.PlayNext -> {
                                if (edit.entryId != laptopCurrent) {
                                    val moved = laptopEntries.removeAt(at)
                                    val cur = laptopCurrent?.let { c -> laptopEntries.indexOfFirst { it.entryId == c } } ?: -1
                                    laptopEntries.add(if (cur >= 0) cur + 1 else 0, moved)
                                }
                            }
                        }
                        laptopRevision++
                        QueueEditResult(edit.requestId, QueueEditResult.Status.OK, laptopRevision) to snapshotLocked()
                    }
                    if (snap != null) thread(isDaemon = true) { Thread.sleep(25); runCatching { session.sendQueue(snap) } }
                    return result
                }
            })
            laptopSessionRef.set(session)
            connected.countDown()
            session.run()
        }.also { server = it }

        val store = store()
        WifiSyncPhone.pair(store, "127.0.0.1", fake.port, fake.window.open())
        val notices = CopyOnWriteArrayList<String>()
        val link = WifiSyncLink(context, stubGateway(), notices::add, store = store, dataStore = { null })
            .also { activeLink = it }

        assertTrue(link.connect(store.laptops().single()))
        assertTrue(connected.await(5, TimeUnit.SECONDS))

        // Connect probe discovers support, sets acceptedOnce, and unsubscribes while screen is closed.
        awaitMain { link.remoteQueue.acceptedOnce && watchLog.size >= 2 }
        assertEquals(listOf(true, false), watchLog.take(2))
        assertEquals(2_100, link.remoteQueue.displayed?.entries?.size)

        // Open remote screen watch -> receives the full 2,100-entry multi-part queue.
        link.watchQueue(true)
        awaitMain { watchLog.size >= 3 && watchLog.last() }
        laptopSessionRef.get()!!.nowPlaying(NowPlaying("fxsong00001", "Track 0", "Artist", "", 10_000, 180_000, true, 1_000))
        awaitMain { link.handler.laptopPlaying?.title == "Track 0" }

        // 1) PlayNext: move e5 right after current e0.
        assertTrue(link.playNextQueueEntry("e5"))
        awaitMain { link.remoteQueue.snapshot?.revision == 2L }
        assertEquals(listOf("e0", "e5", "e1", "e2"), link.remoteQueue.displayed!!.entries.take(4).map { it.entryId })

        // 2) Move: move e2 to the top (afterEntryId = null).
        assertTrue(link.moveQueueEntry("e2", null))
        awaitMain { link.remoteQueue.snapshot?.revision == 3L }
        assertEquals(listOf("e2", "e0", "e5", "e1"), link.remoteQueue.displayed!!.entries.take(4).map { it.entryId })

        // 3) Jump: jump to e5.
        assertTrue(link.jumpToQueueEntry("e5"))
        awaitMain { link.remoteQueue.snapshot?.revision == 4L && link.remoteQueue.displayed?.currentEntryId == "e5" }

        // 4) Remove: remove e1.
        assertTrue(link.removeQueueEntry("e1"))
        awaitMain { link.remoteQueue.snapshot?.revision == 5L }
        assertEquals(2_099, link.remoteQueue.displayed!!.entries.size)
        assertFalse(link.remoteQueue.displayed!!.entries.any { it.entryId == "e1" })

        // 5) GONE: laptop deletes e3 without notifying yet; phone tries to remove e3 -> GONE, undone + notice.
        synchronized(queueLock) { laptopEntries.removeAll { it.entryId == "e3" } }
        assertTrue(link.removeQueueEntry("e3"))
        awaitMain { notices.any { it == context.getString(R.string.wifi_sync_remote_edit_gone) } }
        assertTrue(link.remoteQueue.pendingEdits.isEmpty())

        // 6) REFUSED: laptop refuses move on e4 -> undone + notice.
        refuseNext.set(true)
        assertTrue(link.moveQueueEntry("e4", null))
        awaitMain { notices.any { it == context.getString(R.string.wifi_sync_remote_edit_refused) } }
        assertNotNull(link.remoteQueue.displayed)
        assertEquals("e2", link.remoteQueue.displayed!!.entries.first().entryId)

        // 7) Close remote screen watch -> laptop receives watch=false.
        link.watchQueue(false)
        awaitMain { !watchLog.last() }
    }

    /** Minimal RFC 6455 loopback server wrapping [LaptopSync], matching [WifiSyncEndToEndTest]. */
    private class StandInLaptop(sessionFactory: (PairedPeer, SecureChannel, FrameLink) -> Unit) {
        val window = PairingWindow()
        private val phones = object : PairedPhones {
            val map = ConcurrentHashMap<String, PairedPeer>()
            override fun find(id: String) = map[id]
            override fun add(peer: PairedPeer) { map[peer.id] = peer }
        }
        private val socket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val port get() = socket.localPort
        private val sync = LaptopSync(SyncIdentity("laptop-remote-test", "Desk"), window, phones, sessionFactory)
        init {
            thread(isDaemon = true) {
                while (!socket.isClosed) runCatching { socket.accept() }.getOrNull()?.let { s -> thread(isDaemon = true) { serve(s) } }
            }
        }
        fun stop() = socket.close()

        private fun serve(s: Socket) = s.use {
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
            sync.serve(object : FrameLink {
                override fun send(frame: ByteArray) = synchronized(output) { frame(output, 2, frame) }
                override fun receive(timeoutMs: Long): ByteArray = when (val next = inbox.poll(timeoutMs, TimeUnit.MILLISECONDS)) {
                    null -> throw SyncFailure.Timeout(); end -> { inbox.put(end); throw SyncFailure.Closed() }; else -> next as ByteArray }
                override fun close() { runCatching { synchronized(output) { frame(output, 8, ByteArray(0)) } } }
            }, 5_000)
            reader.join(2_000)
        }

        private fun frame(out: OutputStream, opcode: Int, data: ByteArray) {
            out.write(0x80 or opcode)
            when {
                data.size < 126 -> out.write(data.size)
                data.size < 65_536 -> { out.write(126); out.write(data.size shr 8); out.write(data.size and 0xff) }
                else -> { out.write(127); for (i in 7 downTo 0) out.write(((data.size.toLong() shr (8 * i)) and 0xff).toInt()) }
            }
            out.write(data); out.flush()
        }
        private fun DataInputStream.readLineCrlf(): String {
            val line = StringBuilder()
            while (true) { val c = read(); if (c < 0 || c == '\n'.code) break; if (c != '\r'.code) line.append(c.toChar()) }
            return line.toString()
        }
    }
}
