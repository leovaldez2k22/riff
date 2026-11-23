package com.musicglass.personal

import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.musicglass.sync.CopiedSettings
import com.musicglass.sync.FrameLink
import com.musicglass.sync.HandoffState
import com.musicglass.sync.LaptopSync
import com.musicglass.sync.MemorySyncStore
import com.musicglass.sync.NowPlaying
import com.musicglass.sync.PairedPeer
import com.musicglass.sync.PairedPhones
import com.musicglass.sync.PairingWindow
import com.musicglass.sync.QueueEdit
import com.musicglass.sync.QueueEditResult
import com.musicglass.sync.QueueEntry as SyncQueueEntry
import com.musicglass.sync.QueueSnapshot
import com.musicglass.sync.RemoteCommand
import com.musicglass.sync.SecureChannel
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncIdentity
import com.musicglass.sync.SyncPeerHandler
import com.musicglass.sync.SyncRecord
import com.musicglass.sync.SyncSession
import com.musicglass.sync.SyncSong
import java.io.DataInputStream
import java.io.File
import java.io.OutputStream
import java.lang.reflect.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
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

    /**
     * Wi-Fi sync Phases 3 and 4 on the phone itself over loopback WebSocket with real Keystore seal:
     * handoff both ways, remote control both ways, album/playlist PlayOn/AddToQueue, and one-time settings copy.
     * Uses a recording PlaybackGateway proxy so zero audio plays and no account is touched.
     */
    @Test fun handoffAndRemoteControlOverLoopback() {
        val laptopHandoff = AtomicReference<HandoffState?>()
        val laptopRemotes = CopyOnWriteArrayList<RemoteCommand>()
        val laptopCopied = AtomicReference<Map<String, String>?>()
        val laptopHandedOff = CountDownLatch(1)
        val laptopSessionRef = AtomicReference<SyncSession?>()
        val laptopConnected = CountDownLatch(1)
        val laptop = StandInLaptop { peer, channel, link ->
            val session = SyncSession(peer.id, channel, link, store = null, handler = object : SyncPeerHandler {
                override fun onHandoff(state: HandoffState): Boolean { laptopHandoff.set(state); return true }
                override fun onHandedOff() { laptopHandedOff.countDown() }
                override fun onRemote(command: RemoteCommand) { laptopRemotes.add(command) }
                override fun onSettingsCopied(values: Map<String, String>) { laptopCopied.set(values) }
            })
            laptopSessionRef.set(session)
            laptopConnected.countDown()
            session.run()
        }
        val store = WifiSyncStore.get(context)
        var laptopId: String? = null
        var syncLink: WifiSyncLink? = null
        var phoneState = PlaybackUiState(
            mediaId = "yt:fxsong00001", title = "Device Track", artist = "Device Artist",
            playing = true, positionMs = 31_000, durationMs = 190_000, shuffle = true, repeat = Player.REPEAT_MODE_ALL,
            index = 0, queue = listOf(
                QueueEntry("yt:fxsong00001", "Device Track", "Device Artist", null, durationMs = 190_000),
                QueueEntry("yt:fxsong00002", "Device Next", "Device Artist", null, durationMs = 200_000),
            ))
        val calls = CopyOnWriteArrayList<String>()
        val backgrounds = CopyOnWriteArrayList<String>()
        val gateway = Proxy.newProxyInstance(PlaybackGateway::class.java.classLoader, arrayOf(PlaybackGateway::class.java)) { _, method, args ->
            when (method.name) {
                "getState" -> phoneState
                "getPositionMs", "currentPositionMs" -> phoneState.positionMs
                "playHandoff" -> {
                    @Suppress("UNCHECKED_CAST") val tracks = args[0] as List<ProviderTrack>
                    calls += "handoff:${tracks.joinToString(",") { it.videoId }}@${args[1]}:${args[3]}"; null
                }
                "playCollection" -> {
                    @Suppress("UNCHECKED_CAST") val tracks = args[0] as List<ProviderTrack>
                    calls += "play:${tracks.joinToString(",") { it.videoId }}"; null
                }
                "seekTo" -> { calls += "seek:${args[0]}"; null }
                "pause" -> { phoneState = phoneState.copy(playing = false); calls += "pause"; null }
                "resume" -> { phoneState = phoneState.copy(playing = true); calls += "resume"; null }
                "next", "previous" -> { calls += method.name; null }
                "hashCode" -> 0; "equals" -> false; "toString" -> "device-gateway"
                else -> null
            }
        } as PlaybackGateway

        fun await(timeoutMs: Long = 5_000, check: () -> Boolean) {
            val until = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < until) { if (check()) return; Thread.sleep(25) }
            assertTrue("timed out waiting on loopback sync", check())
        }

        try {
            val paired = WifiSyncPhone.pair(store, "127.0.0.1", laptop.port, laptop.window.open())
            laptopId = paired.id
            val row = store.laptops().single { it.id == paired.id }
            val link = WifiSyncLink(context, gateway, onNotice = {}, onBackground = backgrounds::add, store = store, dataStore = { null })
                .also { syncLink = it }
            assertTrue(link.connect(row))
            assertTrue(laptopConnected.await(5, TimeUnit.SECONDS))
            await { link.connected != null }

            // Handoff phone -> laptop
            assertTrue(link.handOff())
            await { laptopHandoff.get() != null && "pause" in calls }
            assertEquals(listOf("fxsong00001", "fxsong00002"), laptopHandoff.get()!!.queue.map { it.id })
            assertEquals(31_000L, laptopHandoff.get()!!.positionMs)
            note("handoff phone->laptop: ok")

            // Remote control phone -> laptop + album/playlist PlayOn/AddToQueue + one-time settings copy
            val batch = listOf(ProviderTrack("fxsong00011", "A1", "Band", null), ProviderTrack("fxsong00012", "A2", "Band", null))
            link.remote(RemoteCommand.Play)
            link.remote(RemoteCommand.Seek(9_500))
            link.playOn(batch)
            link.addToQueue(batch)
            assertTrue(link.copySettings(phoneCopyableSettings(context, setOf(CopiedSettings.BACKGROUND, CopiedSettings.CROSSFADE))))
            await { laptopRemotes.size >= 4 && laptopCopied.get() != null }
            assertTrue(laptopRemotes.any { it is RemoteCommand.PlayOn && it.songs.size == 2 })
            assertTrue(laptopRemotes.any { it is RemoteCommand.AddToQueue && it.songs.size == 2 })
            note("remote phone->laptop + settings copy: ok")

            // Handoff laptop -> phone
            val laptopSession = laptopSessionRef.get()!!
            laptopSession.handoff(HandoffState(listOf(SyncSong("fxsong00021", "L1", "Art", "", 150_000)), 0, 44_000))
            assertTrue(laptopHandedOff.await(5, TimeUnit.SECONDS))
            await { calls.any { it.startsWith("handoff:fxsong00021@0:44000") } }
            note("handoff laptop->phone: ok")

            // Remote control laptop -> phone + NowPlaying + latest-to-play
            calls.clear(); phoneState = phoneState.copy(playing = true)
            laptopSession.remote(RemoteCommand.Next)
            laptopSession.remote(RemoteCommand.Seek(21_000))
            laptopSession.remote(RemoteCommand.PlayOn(listOf(SyncSong("fxsong00031", "From Lap", "Art", "", 100_000))))
            laptopSession.nowPlaying(NowPlaying("fxsong00031", "From Lap", "Art", "", 5_000, 100_000, true, 1_000))
            laptopSession.copySettings(mapOf(CopiedSettings.BACKGROUND to "ocean"))
            laptopSession.playing()
            await { "play:fxsong00031" in calls && "seek:21000" in calls && "pause" in calls && "ocean" in backgrounds && link.handler.laptopPlaying?.title == "From Lap" }
            note("remote laptop->phone + latest-to-play: ok")
        } finally {
            syncLink?.shutdown()
            laptopId?.let { store.forget(it); phoneSyncLog(context).forgetPeer(it) }
            laptop.stop()
            note("handoff/remote cleanup: ok")
        }
    }

    /**
     * Touch remote (plan item 34) over loopback WebSocket on the phone with real Keystore seal:
     * verifies the off state (`queue_unavailable` keeps entry hidden) and the on state (1,500-song multi-part queue,
     * PlayNext/Move/Jump/Remove edits, `gone` rollback + notice, and watch close).
     */
    @Test fun touchRemoteOverLoopback() {
        val watchLog = CopyOnWriteArrayList<Boolean>()
        val queueLock = Any()
        var laptopRev = 1L
        val laptopEntries = (0 until 1_500).map { i ->
            SyncQueueEntry("e$i", SyncSong("fx${i.toString().padStart(9, '0')}", "Track $i", "Artist", "", 180_000))
        }.toMutableList()
        var laptopCurrent: String? = "e0"
        val queueEnabled = java.util.concurrent.atomic.AtomicBoolean(false)
        val connected = CountDownLatch(1)

        fun snapshotLocked() = QueueSnapshot(laptopRev, laptopEntries.toList(), laptopCurrent)

        val laptop = StandInLaptop { peer, channel, link ->
            lateinit var session: SyncSession
            session = SyncSession(peer.id, channel, link, store = null, handler = object : SyncPeerHandler {
                override fun onQueueWatch(on: Boolean): Boolean {
                    watchLog.add(on)
                    if (!queueEnabled.get()) return false
                    if (on) session.sendQueue(synchronized(queueLock) { snapshotLocked() })
                    return true
                }
                override fun onQueueEdit(edit: QueueEdit): QueueEditResult {
                    if (!queueEnabled.get()) return QueueEditResult.off(edit)
                    val (res, snap) = synchronized(queueLock) {
                        val at = laptopEntries.indexOfFirst { it.entryId == edit.entryId }
                        if (at < 0) return@synchronized QueueEditResult(edit.requestId, QueueEditResult.Status.GONE, laptopRev) to null
                        when (edit) {
                            is QueueEdit.Remove -> {
                                laptopEntries.removeAt(at)
                                if (laptopCurrent == edit.entryId) laptopCurrent = laptopEntries.firstOrNull()?.entryId
                            }
                            is QueueEdit.Move -> {
                                val moved = laptopEntries.removeAt(at)
                                val to = if (edit.afterEntryId == null) 0 else {
                                    val after = laptopEntries.indexOfFirst { it.entryId == edit.afterEntryId }
                                    if (after < 0) {
                                        laptopEntries.add(at, moved)
                                        return@synchronized QueueEditResult(edit.requestId, QueueEditResult.Status.GONE, laptopRev) to null
                                    }
                                    after + 1
                                }
                                laptopEntries.add(to, moved)
                            }
                            is QueueEdit.Jump -> laptopCurrent = edit.entryId
                            is QueueEdit.PlayNext -> {
                                val moved = laptopEntries.removeAt(at)
                                val cur = laptopCurrent?.let { c -> laptopEntries.indexOfFirst { it.entryId == c } } ?: -1
                                laptopEntries.add(if (cur >= 0) cur + 1 else 0, moved)
                            }
                        }
                        laptopRev++
                        QueueEditResult(edit.requestId, QueueEditResult.Status.OK, laptopRev) to snapshotLocked()
                    }
                    if (snap != null) thread(isDaemon = true) { Thread.sleep(20); runCatching { session.sendQueue(snap) } }
                    return res
                }
            })
            connected.countDown()
            session.run()
        }

        val store = WifiSyncStore.get(context)
        var laptopId: String? = null
        var syncLink: WifiSyncLink? = null
        val notices = CopyOnWriteArrayList<String>()
        val gateway = Proxy.newProxyInstance(PlaybackGateway::class.java.classLoader, arrayOf(PlaybackGateway::class.java)) { _, method, _ ->
            when (method.name) {
                "getState" -> PlaybackUiState()
                "getPositionMs", "currentPositionMs" -> 0L
                "hashCode" -> 0; "equals" -> false; "toString" -> "touch-remote-gateway"
                else -> null
            }
        } as PlaybackGateway

        fun await(timeoutMs: Long = 5_000, check: () -> Boolean) {
            val until = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < until) { if (check()) return; Thread.sleep(25) }
            assertTrue("timed out waiting on touch remote loopback", check())
        }

        try {
            val paired = WifiSyncPhone.pair(store, "127.0.0.1", laptop.port, laptop.window.open())
            laptopId = paired.id
            val row = store.laptops().single { it.id == paired.id }
            val link = WifiSyncLink(context, gateway, notices::add, store = store, dataStore = { null }).also { syncLink = it }

            // 1) Off state: probe gets queue_unavailable; entry point stays hidden.
            assertTrue(link.connect(row))
            assertTrue(connected.await(5, TimeUnit.SECONDS))
            await { link.connected != null && link.remoteQueue.unavailable }
            assertTrue(!link.remoteQueue.acceptedOnce)
            note("touch_remote off state: ok")

            // 2) Turn feature on and watch: 1,500-entry queue arrives in 2 parts, edits apply, GONE rolls back.
            queueEnabled.set(true)
            link.watchQueue(true)
            await { link.remoteQueue.acceptedOnce && link.remoteQueue.displayed?.entries?.size == 1_500 }

            assertTrue(link.playNextQueueEntry("e4"))
            await { link.remoteQueue.snapshot?.revision == 2L }
            assertEquals("e4", link.remoteQueue.displayed!!.entries[1].entryId)

            assertTrue(link.moveQueueEntry("e2", null))
            await { link.remoteQueue.snapshot?.revision == 3L }
            assertEquals("e2", link.remoteQueue.displayed!!.entries[0].entryId)

            assertTrue(link.jumpToQueueEntry("e4"))
            await { link.remoteQueue.snapshot?.revision == 4L && link.remoteQueue.displayed?.currentEntryId == "e4" }

            assertTrue(link.removeQueueEntry("e1"))
            await { link.remoteQueue.snapshot?.revision == 5L && link.remoteQueue.displayed?.entries?.size == 1_499 }

            synchronized(queueLock) { laptopEntries.removeAll { it.entryId == "e3" } }
            assertTrue(link.removeQueueEntry("e3"))
            await { notices.isNotEmpty() && link.remoteQueue.pendingEdits.isEmpty() }

            link.watchQueue(false)
            await { watchLog.isNotEmpty() && !watchLog.last() }
            note("touch_remote on state + 1500 queue + edits + gone: ok")
        } finally {
            syncLink?.shutdown()
            laptopId?.let { store.forget(it); phoneSyncLog(context).forgetPeer(it) }
            laptop.stop()
            note("touch_remote cleanup: ok")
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
        private val server = ServerSocket(0, 4, java.net.InetAddress.getByName("127.0.0.1"))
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
