package com.musicglass.personal

import android.content.Context
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import com.musicglass.sync.CopiedSettings
import com.musicglass.sync.FrameLink
import com.musicglass.sync.HandoffState
import com.musicglass.sync.LaptopSync
import com.musicglass.sync.MemorySyncStore
import com.musicglass.sync.NowPlaying
import com.musicglass.sync.PairedPeer
import com.musicglass.sync.PairedPhones
import com.musicglass.sync.PairingWindow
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
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * End-to-end JVM tests for Wi-Fi sync Phases 2–4 on the phone over a real OkHttp WebSocket against [LaptopSync]:
 * handoff both ways, remote control both ways, album/playlist send (item 30), status/errors (item 17),
 * Sync off globally and per laptop (item 18), one-time settings copy (item 20), and Wi-Fi arrival prompt (item 24).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WifiSyncEndToEndTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val prefs get() = context.getSharedPreferences("wifi-sync-e2e-test", Context.MODE_PRIVATE)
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

    /** Stand-in laptop running real [LaptopSync] over a real RFC 6455 loopback WebSocket. */
    private class StandInLaptop(sessionFactory: (PairedPeer, SecureChannel, FrameLink) -> Unit) {
        val window = PairingWindow()
        private val phones = object : PairedPhones {
            val map = ConcurrentHashMap<String, PairedPeer>()
            override fun find(id: String) = map[id]
            override fun add(peer: PairedPeer) { map[peer.id] = peer }
        }
        private val socket = ServerSocket(0, 4, InetAddress.getLoopbackAddress())
        val port get() = socket.localPort
        private val sync = LaptopSync(SyncIdentity("laptop-e2e", "Desk"), window, phones, sessionFactory)
        @Volatile private var stopped = false
        private val acceptor = thread(isDaemon = true) {
            while (!socket.isClosed) runCatching { socket.accept() }.getOrNull()?.let { s ->
                // On Linux a close() does not cancel an accept() already waiting, which can still take the next
                // connection; a laptop that has stopped refuses it, as a real one that is gone would.
                if (stopped) s.close() else thread(isDaemon = true) { serve(s) }
            }
        }
        fun stop() { stopped = true; socket.close(); acceptor.join(2_000) }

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

    private fun awaitMain(timeoutMs: Long = 5_000, predicate: () -> Boolean) {
        val until = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < until) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(20)
        }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue("timed out waiting for condition", predicate())
    }

    @Test fun `handoff and remote control both ways over a real WebSocket`() {
        val laptopHandoff = AtomicReference<HandoffState?>()
        val laptopRemotes = CopyOnWriteArrayList<RemoteCommand>()
        val laptopCopiedSettings = AtomicReference<Map<String, String>?>()
        val laptopHandedOff = CountDownLatch(1)
        val laptopSessionRef = AtomicReference<SyncSession?>()
        val laptopConnected = CountDownLatch(1)
        val laptopOtherPlaying = CountDownLatch(1)

        val fake = StandInLaptop { peer, channel, link ->
            val session = SyncSession(peer.id, channel, link, store = null, handler = object : SyncPeerHandler {
                override fun onHandoff(state: HandoffState): Boolean { laptopHandoff.set(state); return true }
                override fun onHandedOff() { laptopHandedOff.countDown() }
                override fun onRemote(command: RemoteCommand) { laptopRemotes.add(command) }
                override fun onSettingsCopied(values: Map<String, String>) { laptopCopiedSettings.set(values) }
                override fun onOtherPlaying() { laptopOtherPlaying.countDown() }
            })
            laptopSessionRef.set(session)
            laptopConnected.countDown()
            session.run()
        }.also { server = it }

        val store = store()
        WifiSyncPhone.pair(store, "127.0.0.1", fake.port, fake.window.open())

        var phoneState = PlaybackUiState(
            mediaId = "yt:fxsong00001", title = "Phone Track", artist = "Phone Artist",
            playing = true, positionMs = 45_000, durationMs = 210_000, shuffle = true, repeat = Player.REPEAT_MODE_ALL,
            index = 0, queue = listOf(
                QueueEntry("yt:fxsong00001", "Phone Track", "Phone Artist", null, durationMs = 210_000),
                QueueEntry("yt:fxsong00002", "Next Track", "Phone Artist", null, durationMs = 190_000),
            ))
        val livePositionMs = 60_000L
        val phoneCalls = CopyOnWriteArrayList<String>()
        val gateway = Proxy.newProxyInstance(PlaybackGateway::class.java.classLoader, arrayOf(PlaybackGateway::class.java)) { _, method, args ->
            when (method.name) {
                "getState" -> phoneState
                "getPositionMs", "currentPositionMs" -> livePositionMs
                "playHandoff" -> {
                    @Suppress("UNCHECKED_CAST") val tracks = args[0] as List<ProviderTrack>
                    phoneCalls += "handoff:${tracks.joinToString(",") { it.videoId }}@${args[1]}:${args[3]}:${args[4]}:${args[5]}"; null
                }
                "playCollection" -> {
                    @Suppress("UNCHECKED_CAST") val tracks = args[0] as List<ProviderTrack>
                    phoneCalls += "play:${tracks.joinToString(",") { it.videoId }}"; null
                }
                "seekTo" -> { phoneCalls += "seek:${args[0]}"; null }
                "setSleepTimer" -> { phoneCalls += "sleep:${args[0]}"; null }
                "pause" -> { phoneState = phoneState.copy(playing = false); phoneCalls += "pause"; null }
                "resume" -> { phoneState = phoneState.copy(playing = true); phoneCalls += "resume"; null }
                "next", "previous" -> { phoneCalls += method.name; null }
                "hashCode" -> 0; "equals" -> false; "toString" -> "gateway"
                else -> null
            }
        } as PlaybackGateway

        val notices = CopyOnWriteArrayList<String>()
        val backgrounds = CopyOnWriteArrayList<String>()
        val link = WifiSyncLink(context, gateway, notices::add, onBackground = backgrounds::add, store = store, dataStore = { null })
            .also { activeLink = it }

        assertTrue(link.connect(store.laptops().single()))
        assertTrue(laptopConnected.await(5, TimeUnit.SECONDS))
        awaitMain { link.connected != null }

        // 1) Handoff phone -> laptop: laptop receives queue/position/shuffle/repeat, replies handoff_taken -> phone pauses!
        assertTrue(link.handOff())
        awaitMain { laptopHandoff.get() != null && "pause" in phoneCalls }
        val sent = laptopHandoff.get()!!
        assertEquals(listOf("fxsong00001", "fxsong00002"), sent.queue.map { it.id })
        assertEquals(60_000L, sent.positionMs)
        assertTrue(sent.shuffle)
        assertEquals(HandoffState.REPEAT_ALL, sent.repeat)
        link.onPlayback(phoneState)

        // 2) Phone -> laptop remote commands, album/playlist PlayOn + AddToQueue (item 30), and one-time settings copy (item 20)
        val albumTracks = listOf(
            ProviderTrack("fxsong00011", "Album 1", "Band", null),
            ProviderTrack("fxsong00012", "Album 2", "Band", null),
        )
        link.remote(RemoteCommand.Play)
        link.remote(RemoteCommand.Next)
        link.remote(RemoteCommand.Seek(12_345))
        link.playOn(albumTracks)
        link.addToQueue(albumTracks)
        assertTrue(link.copySettings(phoneCopyableSettings(context)))
        link.onPlayback(phoneState.copy(playing = true))

        awaitMain { laptopRemotes.size >= 5 && laptopCopiedSettings.get() != null }
        assertFalse(laptopOtherPlaying.await(250, TimeUnit.MILLISECONDS))
        assertTrue(laptopRemotes.any { it is RemoteCommand.PlayOn && it.songs.map(SyncSong::id) == listOf("fxsong00011", "fxsong00012") })
        assertTrue(laptopRemotes.any { it is RemoteCommand.AddToQueue && it.songs.map(SyncSong::id) == listOf("fxsong00011", "fxsong00012") })
        assertTrue(laptopRemotes.any { it is RemoteCommand.Seek && it.positionMs == 12_345L })
        assertTrue(CopiedSettings.BACKGROUND in laptopCopiedSettings.get()!!)
        assertTrue(CopiedSettings.EQUALIZER in laptopCopiedSettings.get()!!)

        // 3) Handoff laptop -> phone over real WebSocket: phone runs playHandoff and acknowledges -> laptop gets onHandedOff!
        val laptopSession = laptopSessionRef.get()!!
        laptopHandoff.set(null)
        laptopSession.remote(RemoteCommand.RequestHandoff)
        awaitMain { laptopHandoff.get()?.positionMs == livePositionMs }

        val incomingQueue = listOf(
            SyncSong("fxsong00021", "Lap 1", "Artist L", "https://img/1", 180_000),
            SyncSong("fxsong00022", "Lap 2", "Artist L", "https://img/2", 200_000),
        )
        laptopSession.handoff(HandoffState(incomingQueue, 1, 77_000, shuffle = false, repeat = HandoffState.REPEAT_ONE))
        assertTrue(laptopHandedOff.await(5, TimeUnit.SECONDS))
        awaitMain { phoneCalls.any { it.startsWith("handoff:fxsong00021,fxsong00022@1:77000:false:${Player.REPEAT_MODE_ONE}") } }

        // 4) Remote commands laptop -> phone over real WebSocket (play, pause, next, prev, seek, PlayOn, CallStarted/Ended, NowPlaying, settings copy, other playing)
        phoneCalls.clear()
        phoneState = phoneState.copy(playing = true)
        laptopSession.remote(RemoteCommand.Pause)
        laptopSession.remote(RemoteCommand.Play)
        laptopSession.remote(RemoteCommand.Next)
        laptopSession.remote(RemoteCommand.Previous)
        laptopSession.remote(RemoteCommand.Seek(33_000))
        laptopSession.remote(RemoteCommand.PlayOn(listOf(SyncSong("fxsong00031", "From Lap", "Art", "", 100_000))))
        laptopSession.nowPlaying(NowPlaying("fxsong00031", "From Lap", "Art", "", 10_000, 100_000, true, 1_000))
        laptopSession.copySettings(mapOf(CopiedSettings.BACKGROUND to "ocean"))
        awaitMain { "play:fxsong00031" in phoneCalls && "ocean" in backgrounds && link.handler.laptopPlaying?.title == "From Lap" }
        assertTrue("seek:33000" in phoneCalls)
        assertTrue("next" in phoneCalls && "previous" in phoneCalls)

        // Owner, 24 November 2026: independent simultaneous playback — laptop starting does NOT pause the phone.
        phoneState = phoneState.copy(playing = true); phoneCalls.clear()
        laptopSession.playing()
        Thread.sleep(200)
        assertFalse("pause" in phoneCalls)
    }

    @Test fun `items 17, 18 and 20 status and errors recorded, Sync off respected, one-time copy works`() = kotlinx.coroutines.runBlocking {
        val copied = AtomicReference<Map<String, String>?>()
        val laptopData = MemorySyncStore()
        val owner = "s2_" + "e".repeat(64)
        laptopData.change(SyncRecord("search", owner, "laptop query", 1_700_000_000_000L, "laptop-e2e",
            body = encodeRecord(DataRecord.Search("Laptop query")).toByteArray()))
        val fake = StandInLaptop { peer, channel, link ->
            SyncSession(peer.id, channel, link, laptopData, object : SyncPeerHandler {
                override fun onSettingsCopied(values: Map<String, String>) { copied.set(values) }
            }).run()
        }.also { server = it }

        val store = store()
        WifiSyncPhone.pair(store, "127.0.0.1", fake.port, fake.window.open())
        val laptop = store.laptops().single()

        // Item 18: turning Sync off globally or per-laptop blocks syncWithLaptop and connect()
        store.setSyncEnabled(false)
        assertFalse(store.canSync(laptop.id))
        val db = LibraryStateDb(context, null); val log = WifiSyncLog(context, null)
        try {
            val stores = WifiSyncStores(context, db, HistoryRepository(db, ScopeEpochs(db).also { it.warm() }, System::currentTimeMillis), { listOf(owner) })
            assertEquals(0, syncWithLaptop(store, laptop, null, PhoneSyncStore(log, stores, store.identity().id), quietMs = 300))
            store.setSyncEnabled(true)
            store.setLaptopSyncEnabled(laptop.id, false)
            assertFalse(store.canSync(laptop.id))
            assertEquals(0, syncWithLaptop(store, store.laptops().single(), null, PhoneSyncStore(log, stores, store.identity().id), quietMs = 300))

            // Re-enable and sync: item 17 records lastTaken and summary
            store.setLaptopSyncEnabled(laptop.id, true)
            assertTrue(store.canSync(laptop.id))
            val taken = syncWithLaptop(store, store.laptops().single(), null, PhoneSyncStore(log, stores, store.identity().id), quietMs = 300)
            assertEquals(1, taken)
            val after = store.laptops().single()
            assertEquals(1, after.lastTaken)
            assertTrue("summary should describe received searches: ${after.lastSummary}",
                after.lastSummary.contains("1") && after.lastSummary.contains("searches"))
            assertEquals("", after.lastError)

            // Item 20: one-time copySettingsOnce over real WebSocket
            copySettingsOnce(store, after, null, phoneCopyableSettings(context, setOf(CopiedSettings.BACKGROUND, CopiedSettings.CROSSFADE)))
            val until = System.currentTimeMillis() + 3_000
            while (copied.get() == null && System.currentTimeMillis() < until) Thread.sleep(20)
            assertNotNull(copied.get())
            assertEquals(setOf(CopiedSettings.BACKGROUND, CopiedSettings.CROSSFADE), copied.get()!!.keys)

            // Item 17: failed sync records error on the paired laptop, and clears on next success
            fake.stop()
            val failed = runCatching {
                syncWithLaptop(store, store.laptops().single(), null, PhoneSyncStore(log, stores, store.identity().id), quietMs = 300)
            }.isFailure
            assertTrue(failed)
            assertTrue("lastError should be persisted after failed sync", store.laptops().single().lastError.isNotBlank())
        } finally {
            log.close(); db.close()
            SearchHistory.get(context).removeStored(owner, "Laptop query")
        }
        Unit
    }

    @Test fun `item 24 Continue on laptop prompt triggers on Wi-Fi join while playing and dedupes per arrival`() {
        val laptop = PairedLaptop("lap-1", "Desk", "192.168.1.5", 47120, 1L, 2L, 0L)
        val prompt = WifiHandoffPromptState(initialOnWifi = false)

        // Already paused when joining Wi-Fi -> no prompt
        prompt.wifiChanged(nowOnWifi = true, playing = false, now = 1_000)
        prompt.update(laptop, playing = true, transferable = true, syncEnabled = true, now = 2_000)
        assertNull("must not prompt if not playing when joining Wi-Fi", prompt.offered)

        // Leave Wi-Fi, then rejoin while playing a transferable track -> prompt offered once linked
        prompt.wifiChanged(nowOnWifi = false, playing = true, now = 3_000)
        prompt.wifiChanged(nowOnWifi = true, playing = true, now = 4_000)
        prompt.update(laptop = null, playing = true, transferable = true, syncEnabled = true, now = 5_000)
        assertNull(prompt.offered)
        prompt.update(laptop = laptop, playing = true, transferable = true, syncEnabled = true, now = 6_000)
        assertEquals(laptop, prompt.offered)

        // Dismissing keeps it gone for the rest of this Wi-Fi stay
        prompt.dismiss()
        assertNull(prompt.offered)
        prompt.update(laptop = laptop, playing = true, transferable = true, syncEnabled = true, now = 7_000)
        assertNull(prompt.offered)

        // Non-transferable track (local/live) or Sync off clears/suppresses prompt
        prompt.wifiChanged(nowOnWifi = false, playing = true, now = 8_000)
        prompt.wifiChanged(nowOnWifi = true, playing = true, now = 9_000)
        prompt.update(laptop = laptop, playing = true, transferable = false, syncEnabled = true, now = 10_000)
        assertNull(prompt.offered)
        prompt.update(laptop = laptop, playing = true, transferable = true, syncEnabled = false, now = 10_500)
        assertNull(prompt.offered)
        prompt.update(laptop = laptop, playing = true, transferable = true, syncEnabled = true, now = 11_000)
        assertEquals(laptop, prompt.offered)
    }

    @Test fun `item 30 and gating album and playlist menus wired and gated behind wifiSyncShown`() {
        val linkSrc = File("src/main/java/com/musicglass/personal/WifiSyncLink.kt").readText()
        assertTrue(linkSrc.contains("fun SendCollectionToLaptopActions("))
        assertTrue(linkSrc.contains("fun SendBrowseCollectionToLaptopActions("))
        val peek = File("src/main/java/com/musicglass/personal/CardPeek.kt").readText()
        assertTrue(peek.contains("SendBrowseCollectionToLaptopActions("))
        val collection = File("src/main/java/com/musicglass/personal/ImmersiveCollection.kt").readText()
        assertTrue(collection.contains("SendCollectionToLaptopActions(") && collection.contains("wifiSyncShown"))
        val playlists = File("src/main/java/com/musicglass/personal/PhonePlaylistsScreen.kt").readText()
        assertTrue(playlists.contains("SendCollectionToLaptopActions("))
    }
}
