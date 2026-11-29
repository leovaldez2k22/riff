package com.musicglass.sync

import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Wi-Fi sync Phases 2 to 4 over a paired link: data sync and merge, settings copied once, handoff and remote control. */
class SyncSessionTest {
    private class Pipe {
        private val a = LinkedBlockingQueue<ByteArray>(); private val b = LinkedBlockingQueue<ByteArray>()
        @Volatile var closed = false
        private fun end(out: LinkedBlockingQueue<ByteArray>, inbox: LinkedBlockingQueue<ByteArray>) = object : FrameLink {
            override fun send(frame: ByteArray) { if (closed) throw SyncFailure.Closed(); out.put(frame) }
            override fun receive(timeoutMs: Long): ByteArray {
                val deadline = System.currentTimeMillis() + timeoutMs
                while (true) {
                    inbox.poll(10, TimeUnit.MILLISECONDS)?.let { return it }
                    if (closed) throw SyncFailure.Closed()
                    if (System.currentTimeMillis() > deadline) throw SyncFailure.Timeout()
                }
            }
            override fun close() { closed = true }
        }
        val phone = end(a, b); val laptop = end(b, a)
    }

    private class Phones : PairedPhones {
        val map = ConcurrentHashMap<String, PairedPeer>()
        override fun find(id: String) = map[id]
        override fun add(peer: PairedPeer) { map[peer.id] = peer }
    }

    private open class Recorder : SyncPeerHandler {
        val events = LinkedBlockingQueue<Any>()
        override fun onSynced(applied: List<SyncRecord>) { events.put(applied) }
        override fun onSyncUnavailable() { events.put("sync_unavailable") }
        override fun onSettingsCopied(values: Map<String, String>) { events.put(values) }
        override fun onHandoff(state: HandoffState): Boolean { events.put(state); return true }
        override fun onHandedOff() { events.put("handed_off") }
        override fun onRemote(command: RemoteCommand) { events.put(command) }
        override fun onNowPlaying(now: NowPlaying?) { events.put(now ?: "stopped") }
        override fun onOtherPlaying() { events.put("other_playing") }
        /** A queue for the touch remote; null leaves the feature off, as every 0.40.0 device ships. */
        @Volatile var queue: MutableList<QueueEntry>? = null
        @Volatile var revision = 0L
        override fun onQueueWatch(on: Boolean): Boolean { events.put("watch $on"); return queue != null }
        override fun onQueue(snapshot: QueueSnapshot) { events.put(snapshot) }
        override fun onQueueUnavailable() { events.put("queue_unavailable") }
        override fun onQueueEditResult(result: QueueEditResult) { events.put(result) }
        override fun onQueueEdit(edit: QueueEdit): QueueEditResult {
            val q = queue ?: return QueueEditResult.off(edit)
            val at = q.indexOfFirst { it.entryId == edit.entryId }.takeIf { it >= 0 } ?: return QueueEditResult(edit.requestId, QueueEditResult.Status.GONE, revision)
            when (edit) {
                is QueueEdit.Remove -> q.removeAt(at)
                is QueueEdit.Move -> { val e = q.removeAt(at); q.add(edit.afterEntryId?.let { a -> q.indexOfFirst { it.entryId == a } + 1 } ?: 0, e) }
                is QueueEdit.PlayNext -> { val e = q.removeAt(at); q.add(1, e) }
                is QueueEdit.Jump -> Unit
            }
            return QueueEditResult(edit.requestId, QueueEditResult.Status.OK, ++revision)
        }
        fun next(): Any = events.poll(5, TimeUnit.SECONDS) ?: fail("nothing arrived") as Any
    }

    /** Pairs over one pipe, then opens a session on a second, both sides running [SyncSession]. */
    private class Linked(val phoneStore: SyncStore?, val laptopStore: SyncStore?, val laptopEvents: Recorder = Recorder()) {
        val phoneEvents = Recorder()
        lateinit var phone: SyncSession; lateinit var laptop: SyncSession
        private val laptopReady = CountDownLatch(1)
        init {
            val me = SyncIdentity("phone-1", "Pixel"); val desk = SyncIdentity("laptop-1", "Desk")
            val window = PairingWindow(); val code = window.open(); val phones = Phones()
            val pairing = Pipe()
            val pairServer = thread { LaptopSync(desk, window, phones).serve(pairing.laptop, 5_000) }
            val key = PhoneSync.pair(pairing.phone, me, code)
            pairServer.join(5_000)
            val pipe = Pipe()
            thread {
                LaptopSync(desk, window, phones) { peer, channel, link ->
                    laptop = SyncSession(peer.id, channel, link, laptopStore, laptopEvents); laptopReady.countDown(); laptop.run()
                }.serve(pipe.laptop, 5_000)
            }
            val (channel, _) = PhoneSync.connect(pipe.phone, me, key)
            phone = SyncSession("laptop-1", channel, pipe.phone, phoneStore, phoneEvents)
            thread { phone.run() }
            assertTrue(laptopReady.await(5, TimeUnit.SECONDS))
        }
        fun close() { phone.close() }
    }

    @Test fun handoffAcknowledgementWaitsForTheReceivingPlayer() {
        val callbacks = LinkedBlockingQueue<() -> Unit>()
        val device = object : Recorder() {
            override fun onHandoff(state: HandoffState, onTaken: () -> Unit) {
                events.put(state)
                callbacks.put(onTaken)
            }
        }
        val pair = Linked(null, null, device)
        try {
            val handoff = HandoffState(listOf(SyncSong("fxsong00001", "Track", "Artist")), 0, 14_200)
            pair.phone.handoff(handoff)
            assertEquals(handoff, pair.laptopEvents.next())
            val accepted = callbacks.poll(5, TimeUnit.SECONDS) ?: error("missing handoff callback")
            assertNull(pair.phoneEvents.events.poll(100, TimeUnit.MILLISECONDS))
            accepted()
            assertEquals("handed_off", pair.phoneEvents.next())
        } finally { pair.close() }
    }

    @Test fun appLevelPingKeepsIdleSessionAlivePastIdleTimeout() {
        val me = SyncIdentity("phone-ping", "Phone")
        val desk = SyncIdentity("laptop-ping", "Desk")
        val window = PairingWindow()
        val code = window.open()
        val phones = Phones()
        val pairing = Pipe()
        val pairServer = thread { LaptopSync(desk, window, phones).serve(pairing.laptop, 5_000) }
        val key = PhoneSync.pair(pairing.phone, me, code)
        pairServer.join(5_000)

        val pipe = Pipe()
        val laptopClosed = CountDownLatch(1)
        val laptopHandler = object : SyncPeerHandler {
            override fun onClosed(failure: SyncFailure?) { laptopClosed.countDown() }
        }
        val laptopReady = CountDownLatch(1)
        val server = thread {
            LaptopSync(desk, window, phones) { peer, ch, link ->
                val s = SyncSession(peer.id, ch, link, null, laptopHandler, idleTimeoutMs = 350L)
                laptopReady.countDown()
                s.run()
            }.serve(pipe.laptop, 5_000)
        }
        val (ch, _) = PhoneSync.connect(pipe.phone, me, key)
        val phoneSession = SyncSession(desk.id, ch, pipe.phone, null, object : SyncPeerHandler {}, idleTimeoutMs = 350L)
        val reader = thread { phoneSession.run() }
        assertTrue(laptopReady.await(5, TimeUnit.SECONDS))
        try {
            // Keep sending app-level pings past the 350 ms idle timeout: session must stay open on both sides.
            repeat(5) {
                Thread.sleep(150)
                phoneSession.ping()
            }
            assertTrue(phoneSession.open)
            assertEquals(1L, laptopClosed.count)
        } finally {
            phoneSession.close()
            reader.join(3_000)
            server.join(3_000)
        }
    }

    private fun record(kind: SyncKind, id: String, at: Long, device: String, body: String = "", deleted: Boolean = false, account: String = "acc-1") =
        SyncRecord(kind.key, account, id, at, device, deleted, body.toByteArray())

    private fun waitFor(what: String, check: () -> Boolean) {
        repeat(500) { if (check()) return; Thread.sleep(10) }
        fail("never: $what")
    }

    @Test fun `the newest change wins, the same on both sides, and a deletion beats an equal change`() {
        val old = record(SyncKind.Playlist, "p1", 100, "phone-1", "old")
        val new = record(SyncKind.Playlist, "p1", 200, "laptop-1", "new")
        assertEquals(new, mergeRecord(old, new)); assertNull(mergeRecord(new, old))
        val tieLow = record(SyncKind.Playlist, "p1", 300, "a", "x"); val tieHigh = record(SyncKind.Playlist, "p1", 300, "b", "y")
        assertEquals(tieHigh, mergeRecord(tieLow, tieHigh)); assertNull(mergeRecord(tieHigh, tieLow))
        val gone = record(SyncKind.Playlist, "p1", 300, "a", deleted = true)
        assertEquals(gone, mergeRecord(tieLow, gone))
        assertNull("the same record twice changes nothing", mergeRecord(new, record(SyncKind.Playlist, "p1", 200, "laptop-1", "new")))
    }

    @Test fun `a peer with no store acknowledges nothing, so the same batch is offered again`() {
        val phone = MemorySyncStore().apply { change(record(SyncKind.Playlist, "p1", 100, "phone-1", "phone's")) }
        val linked = Linked(phone, null)
        // The laptop has no store: it says so instead of acknowledging, and the phone keeps its cursor where it was.
        assertEquals("sync_unavailable", linked.phoneEvents.next())
        assertEquals(0L, phone.cursor("laptop-1"))
        linked.close()
    }

    @Test fun `a batch larger than a frame is split by bytes, so a big playlist does not wedge sync`() {
        val phone = MemorySyncStore().apply {
            change(record(SyncKind.Playlist, "p1", 100, "phone-1", "x".repeat(700_000)))
            change(record(SyncKind.Saved, "fav-1", 110, "phone-1", "fav"))
            change(record(SyncKind.Search, "q1", 120, "phone-1", "query"))
        }
        val laptop = MemorySyncStore()
        val linked = Linked(phone, laptop)
        waitFor("all three arrive") { laptop.all().size == 3 }
        waitFor("the laptop acknowledged everything") { phone.cursor("laptop-1") >= 3 }
        linked.close()
    }

    @Test fun `a batch is measured in bytes as well as records`() {
        val many = List(400) { record(SyncKind.History, "play-$it", it.toLong(), "phone-1", "x") }
        assertTrue("four hundred plays fit one frame", changesFit(many))
        val one = listOf(record(SyncKind.Playlist, "p1", 1, "phone-1", "x".repeat(SYNC_MAX_FRAME)))
        assertFalse("one record over a frame does not", changesFit(one))
        assertTrue(encodedRecordBytes(one.single()) > SYNC_MAX_FRAME)
    }

    @Test fun `two records stamped with the same time by the same device still converge on one`() {
        val a = record(SyncKind.Playlist, "p1", 300, "same-device", "a-body")
        val b = record(SyncKind.Playlist, "p1", 300, "same-device", "b-body")
        assertEquals("exactly one side wins, and it wins on both", b, mergeRecord(a, b))
        assertNull(mergeRecord(b, a))
        assertTrue(b.bodyComesLaterThan(a))
    }

    private fun SyncRecord.bodyComesLaterThan(other: SyncRecord) = bodyComesLater(body, other.body)

    @Test fun `merging is one store step, not a read here and a write there`() {
        val phone = MemorySyncStore()
        val laptop = MemorySyncStore()
        val counting = CountingStore(laptop)
        val linked = Linked(phone, counting)
        phone.change(record(SyncKind.Saved, "fav-1", 100, "phone-1", "fav"))
        linked.phone.push()
        waitFor("the laptop took it") { laptop.current(SyncKind.Saved.key, "acc-1", "fav-1") != null }
        assertTrue("the session merged through the store: ${counting.calls}", "merge" in counting.calls)
        assertFalse("no read-then-write: ${counting.calls}", "current" in counting.calls || "apply" in counting.calls)
        linked.close()
    }

    /** A store that records which of its methods the session called. */
    private class CountingStore(private val inner: MemorySyncStore = MemorySyncStore()) : SyncStore by inner {
        val calls = ConcurrentHashMap.newKeySet<String>()
        override fun current(kind: String, account: String, id: String) = inner.current(kind, account, id).also { calls += "current" }
        override fun apply(records: List<SyncRecord>) { calls += "apply"; inner.apply(records) }
        override fun merge(incoming: List<SyncRecord>) = inner.merge(incoming).also { calls += "merge" }
    }

    @Test fun `concurrent merges into one store keep the newest record`() {
        val store = MemorySyncStore()
        val older = record(SyncKind.Playlist, "p1", 500, "phone-1", "old")
        val newer = record(SyncKind.Playlist, "p1", 1_000, "laptop-1", "new")
        val start = CountDownLatch(1)
        val workers = listOf(older, newer).map { incoming ->
            thread { start.await(); repeat(300) { store.merge(listOf(incoming)) } }
        }
        start.countDown(); workers.forEach { it.join(10_000) }
        assertEquals("new", String(store.current(SyncKind.Playlist.key, "acc-1", "p1")!!.body))
    }

    /** A hand-built link and channel pair, for a peer that does not follow the protocol. */
    private fun rawLink() = object : FrameLink {
        val toSession = LinkedBlockingQueue<ByteArray>(); val fromSession = LinkedBlockingQueue<ByteArray>()
        override fun send(frame: ByteArray) { fromSession.put(frame) }
        override fun receive(timeoutMs: Long): ByteArray =
            toSession.poll(timeoutMs, TimeUnit.MILLISECONDS) ?: throw SyncFailure.Timeout()
        override fun close() {}
    }

    /**
     * SHARED-SYNC-02: the acknowledgement was written to the cursor unchecked. A stale or hostile peer could move it
     * past changes this device never delivered, and `changesSince` then never returned them again.
     */
    @Test fun `a peer cannot acknowledge more than this device sent`() {
        val store = MemorySyncStore().apply { change(record(SyncKind.Saved, "fav-1", 100, "phone-1", "fav")) }
        val link = rawLink()
        val mine = SecureChannel(ByteArray(32) { 1 }, ByteArray(32) { 2 }, "me".toByteArray(), "them".toByteArray())
        val theirs = SecureChannel(ByteArray(32) { 2 }, ByteArray(32) { 1 }, "them".toByteArray(), "me".toByteArray())
        val session = SyncSession("laptop-1", mine, link, store, Recorder())
        thread { session.run() }
        try {
            assertEquals("changes", theirs.open(link.fromSession.poll(5, TimeUnit.SECONDS)!!).type)
            link.toSession.put(theirs.seal(SyncMessage.of("ack", "upto" to 9_999L)))
            // The ack is handled (it releases the batch and pushes again), but the cursor stays where it was.
            assertEquals("changes", theirs.open(link.fromSession.poll(5, TimeUnit.SECONDS)!!).type)
            assertEquals(0L, store.cursor("laptop-1"))
        } finally { session.close() }
    }

    @Test fun `the first sync merges both devices' data, nothing replaced, accounts kept apart`() {
        val phone = MemorySyncStore().apply {
            change(record(SyncKind.History, "play-a", 10, "phone-1", "a"))
            change(record(SyncKind.NeverPlay, "song-x", 20, "phone-1"))
            change(record(SyncKind.Search, "q1", 30, "phone-1", "lofi", account = "acc-2"))
        }
        val laptop = MemorySyncStore().apply {
            change(record(SyncKind.History, "play-b", 15, "laptop-1", "b"))
            change(record(SyncKind.Pin, "pin-1", 25, "laptop-1", "pin"))
            change(record(SyncKind.Hidden, "song-y", 35, "laptop-1"))
        }
        val linked = Linked(phone, laptop)
        waitFor("both have six") { phone.all().size == 6 && laptop.all().size == 6 }
        assertEquals(phone.all().map { it.key }.toSet(), laptop.all().map { it.key }.toSet())
        assertEquals("acc-2", laptop.current(SyncKind.Search.key, "acc-2", "q1")!!.account)
        assertNull(laptop.current(SyncKind.Search.key, "acc-1", "q1"))
        linked.close()
    }

    @Test fun `changes made apart wait and cross on the next connection, newest wins, deletions travel and are pruned once seen`() {
        val phone = MemorySyncStore(); val laptop = MemorySyncStore()
        phone.change(record(SyncKind.Playlist, "p1", 100, "phone-1", "phone's"))
        Linked(phone, laptop).apply { waitFor("first sync") { laptop.all().size == 1 }; close() }
        // Apart: the laptop renames, later the phone deletes.
        laptop.change(record(SyncKind.Playlist, "p1", 200, "laptop-1", "laptop's"))
        phone.change(record(SyncKind.Playlist, "p1", 300, "phone-1", deleted = true))
        phone.change(record(SyncKind.Saved, "fav-1", 310, "phone-1", "fav"))
        val second = Linked(phone, laptop)
        waitFor("deletion reached the laptop") { laptop.current(SyncKind.Playlist.key, "acc-1", "p1")?.deleted == true }
        waitFor("phone kept its deletion") { phone.current(SyncKind.Playlist.key, "acc-1", "p1")?.deleted == true }
        assertEquals("fav", String(laptop.current(SyncKind.Saved.key, "acc-1", "fav-1")!!.body))
        waitFor("laptop acknowledged") { phone.cursor("laptop-1") >= 3 }
        phone.pruneDeleted(deletionsSeenBy(phone, listOf("laptop-1")))
        assertNull(phone.current(SyncKind.Playlist.key, "acc-1", "p1"))
        second.close()
    }

    @Test fun `a change while connected goes across at once, and many changes go in batches`() {
        val phone = MemorySyncStore(); val laptop = MemorySyncStore()
        repeat(1_000) { phone.change(record(SyncKind.History, "play-$it", it.toLong(), "phone-1", "x")) }
        val linked = Linked(phone, laptop)
        waitFor("a thousand plays") { laptop.all().size == 1_000 }
        laptop.change(record(SyncKind.NeverPlay, "artist-9", 5_000, "laptop-1"))
        linked.laptop.push()
        waitFor("never-play on the phone") { phone.current(SyncKind.NeverPlay.key, "acc-1", "artist-9") != null }
        val synced = linked.phoneEvents.events.filterIsInstance<List<*>>().flatten().map { (it as SyncRecord).id }
        assertTrue("artist-9" in synced)
        linked.close()
    }

    @Test fun `settings are copied once, only the named ones`() {
        val linked = Linked(null, null)
        linked.phone.copySettings(mapOf(CopiedSettings.EQUALIZER to "{bands}", CopiedSettings.BACKGROUND to "lagoon", "haptics" to "strong"))
        assertEquals(mapOf(CopiedSettings.EQUALIZER to "{bands}", CopiedSettings.BACKGROUND to "lagoon"), linked.laptopEvents.next())
        linked.close()
    }

    @Test fun `handoff carries the song, position and queue, and the first device is told to pause`() {
        val linked = Linked(null, null)
        val songs = listOf(SyncSong("s1", "One", "A"), SyncSong("s2", "Two", "B", "https://img/2", 200_000), SyncSong("s3", "Three", "C"))
        val state = HandoffState(songs, 1, 61_500, shuffle = true, repeat = HandoffState.REPEAT_ALL, account = "acc-1")
        linked.phone.handoff(state)
        assertEquals(state, linked.laptopEvents.next())
        assertEquals("handed_off", linked.phoneEvents.next())
        assertEquals("Two", state.song.title)
        try { HandoffState(songs, 3, 0); fail() } catch (_: IllegalArgumentException) {}
        linked.close()
    }

    @Test fun `remote control both ways, now playing, one device plays at a time`() {
        val linked = Linked(null, null)
        val commands = listOf(RemoteCommand.Play, RemoteCommand.Pause, RemoteCommand.Next, RemoteCommand.Previous, RemoteCommand.Seek(42_000),
            RemoteCommand.PlayOn(listOf(SyncSong("a", "Song A", "Artist"), SyncSong("b", "Song B", "Artist"))), RemoteCommand.AddToQueue(listOf(SyncSong("c", "Song C", "Artist"))), RemoteCommand.SleepTimer(1_800_000),
            RemoteCommand.SleepTimer(0), RemoteCommand.CallStarted(resumeAfter = true), RemoteCommand.CallEnded)
        commands.forEach(linked.phone::remote)
        commands.forEach { assertEquals(it, linked.laptopEvents.next()) }
        linked.laptop.remote(RemoteCommand.Pause)
        assertEquals(RemoteCommand.Pause, linked.phoneEvents.next())
        val now = NowPlaying("s1", "Song", "Artist", "https://img", 10_000, 200_000, true, 1_000)
        linked.laptop.nowPlaying(now)
        assertEquals(now, linked.phoneEvents.next())
        assertEquals(15_000, now.positionAt(6_000)); assertEquals(200_000, now.positionAt(10_000_000))
        linked.laptop.nowPlaying(null)
        assertEquals("stopped", linked.phoneEvents.next())
        linked.phone.playing()
        assertEquals("other_playing", linked.laptopEvents.next())
        linked.close()
    }

    @Test fun `malformed records and commands are refused`() {
        try { SyncCodec.records(byteArrayOf(0, 0, 0, 1, 0)); fail() } catch (_: SyncFailure.BadMessage) {}
        try { SyncCodec.strings(byteArrayOf(127, 0, 0, 0)); fail() } catch (_: SyncFailure.BadMessage) {}
        try { RemoteCommand.from(SyncMessage.of("remote", "do" to "format_disk")); fail() } catch (_: SyncFailure.BadMessage) {}
        try { RemoteCommand.from(SyncMessage("remote", mapOf("do" to "play_on".toByteArray(), "songs" to SyncCodec.strings(emptyList())))); fail() } catch (_: SyncFailure.BadMessage) {}
        val round = SyncCodec.records(SyncCodec.records(listOf(record(SyncKind.Setting, "history", 1, "d", "{\"on\":true}"))))
        assertTrue(round.single().same(record(SyncKind.Setting, "history", 1, "d", "{\"on\":true}")))
        assertFalse(round.single().deleted)
    }

    private fun entries(n: Int) = List(n) { QueueEntry("e$it", SyncSong("s${it % 7}", "Song $it", "Artist", "https://img/$it", 180_000)) }

    @Test fun `touch remote ships off, a watch is answered unavailable and every edit is refused`() {
        val linked = Linked(null, null)
        linked.phone.watchQueue(true)
        assertEquals("watch true", linked.laptopEvents.next())
        assertEquals("queue_unavailable", linked.phoneEvents.next())
        linked.phone.editQueue(QueueEdit.Remove("r1", 0, "e1"))
        assertEquals(QueueEditResult("r1", QueueEditResult.Status.OFF, -1), linked.phoneEvents.next())
        linked.phone.watchQueue(false)
        assertEquals("watch false", linked.laptopEvents.next())
        linked.phone.remote(RemoteCommand.Play)
        assertEquals(RemoteCommand.Play, linked.laptopEvents.next())
        assertNull(linked.phoneEvents.events.poll(200, TimeUnit.MILLISECONDS))
        linked.close()
    }

    @Test fun `touch remote turned on, a long queue arrives whole, edits name entries, and a gone entry changes nothing`() {
        val linked = Linked(null, null)
        val queue = entries(2_500).toMutableList()
        linked.laptopEvents.queue = queue
        linked.phone.watchQueue(true)
        assertEquals("watch true", linked.laptopEvents.next())
        linked.laptop.sendQueue(QueueSnapshot(0, queue.toList(), "e3"))
        val got = linked.phoneEvents.next() as QueueSnapshot
        assertEquals(2_500, got.entries.size); assertEquals("e3", got.currentEntryId); assertEquals(queue, got.entries)
        assertEquals(3, QueueSnapshot(0, queue, null).toMessages().size)
        linked.phone.editQueue(QueueEdit.PlayNext("a", 0, "e9"))
        assertEquals(QueueEditResult("a", QueueEditResult.Status.OK, 1), linked.phoneEvents.next())
        assertEquals("e9", queue[1].entryId)
        linked.phone.editQueue(QueueEdit.Move("b", 1, "e0", "e5"))
        assertEquals(QueueEditResult.Status.OK, (linked.phoneEvents.next() as QueueEditResult).status)
        assertEquals("e0", queue[queue.indexOfFirst { it.entryId == "e5" } + 1].entryId)
        linked.phone.editQueue(QueueEdit.Remove("c", 2, "e7"))
        linked.phoneEvents.next()
        linked.phone.editQueue(QueueEdit.Remove("d", 2, "e7"))
        assertEquals(QueueEditResult("d", QueueEditResult.Status.GONE, 3), linked.phoneEvents.next())
        assertEquals(2_499, queue.size)
        linked.close()
    }

    @Test fun `queue parts reassemble in any order, an older revision is dropped, and malformed edits are refused`() {
        val newer = QueueSnapshot(5, entries(1_500), "e0").toMessages()
        val older = QueueSnapshot(4, entries(10), null).toMessages()
        val a = QueueAssembler()
        assertNull(a.add(newer[1])); assertNull(a.add(older[0]))
        assertEquals(QueueSnapshot(5, entries(1_500), "e0"), a.add(newer[0]))
        assertEquals(QueueSnapshot(0, emptyList(), null), QueueAssembler().add(QueueSnapshot(0, emptyList(), null).toMessages().single()))
        try { QueueAssembler().add(SyncMessage.of("queue", "revision" to 1, "part" to 3, "parts" to 2, "current" to "", "entries" to SyncCodec.entries(emptyList()))); fail() } catch (_: SyncFailure.BadMessage) {}
        try { QueueAssembler().add(SyncMessage.of("queue", "revision" to 1, "part" to 0, "parts" to 1, "current" to "nope", "entries" to SyncCodec.entries(entries(2)))); fail() } catch (_: SyncFailure.BadMessage) {}
        try { QueueEdit.from(SyncMessage.of("queue_edit", "op" to "shuffle_all", "id" to "x", "base" to 0, "entry" to "e1")); fail() } catch (_: SyncFailure.BadMessage) {}
        try { QueueEdit.from(SyncMessage.of("queue_edit", "op" to "remove", "id" to "x", "base" to 0, "entry" to "")); fail() } catch (_: SyncFailure.BadMessage) {}
        val move = QueueEdit.Move("m", 3, "e1", null)
        assertEquals(move, QueueEdit.from(move.toMessage()))
        assertEquals(QueueEditResult.Status.REFUSED, QueueEditResult.from(SyncMessage.of("queue_edit_result", "id" to "z", "status" to "later", "revision" to 0)).status)
    }

    @Test fun `dated backups keep every day of a week, then one a week for a month`() {
        val today = LocalDate.of(2026, 11, 22)
        val days = (0L..40L).map { today.minusDays(it) }
        val kept = backupsToKeep(days, today)
        assertTrue((0L..6L).all { today.minusDays(it) in kept })
        val older = kept.filter { it.isBefore(today.minusDays(6)) }
        assertTrue(older.all { !it.isBefore(today.minusDays(30)) })
        assertEquals(older.size, older.map { it.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR) }.toSet().size)
        assertTrue(older.size in 3..5)
        assertFalse(today.minusDays(35) in kept)
    }

    @Test fun `SHARED-SYNC-10 oversized seal fails before advancing frame counter and push clears inFlight on send error`() {
        val mine = SecureChannel(ByteArray(32) { 3 }, ByteArray(32) { 4 }, "a".toByteArray(), "b".toByteArray())
        val theirs = SecureChannel(ByteArray(32) { 4 }, ByteArray(32) { 3 }, "b".toByteArray(), "a".toByteArray())
        // Encoded message fits SYNC_MAX_FRAME on its own, but exceeds SYNC_MAX_FRAME once 8-byte seq + 16-byte GCM tag are added.
        val nearLimit = SyncMessage("changes", mapOf("blob" to ByteArray(SYNC_MAX_FRAME - 40)))
        assertTrue(nearLimit.encode().size <= SYNC_MAX_FRAME)
        assertTrue(nearLimit.encode().size + 24 > SYNC_MAX_FRAME)
        try {
            mine.seal(nearLimit)
            fail("expected seal to reject message whose sealed frame exceeds SYNC_MAX_FRAME")
        } catch (_: SyncFailure.BadMessage) {
            // Expected.
        }
        // Frame counter must NOT have advanced: the next valid message still opens cleanly as frame #1.
        val valid = mine.seal(SyncMessage.of("ping", "ok" to "1"))
        assertEquals("ping", theirs.open(valid).type)

        // SyncSession.push() must clear inFlight if send throws (so it is not permanently wedged).
        val store = MemorySyncStore().apply {
            change(record(SyncKind.Saved, "s1", 100, "phone-1", "a"))
            change(record(SyncKind.Saved, "s2", 101, "phone-1", "b"))
        }
        var sendAttempts = 0
        val failingLink = object : FrameLink {
            override fun send(frame: ByteArray) {
                sendAttempts++
                throw SyncFailure.BadMessage("transient send error")
            }
            override fun receive(timeoutMs: Long): ByteArray = throw SyncFailure.Closed()
            override fun close() {}
        }
        val failingSession = SyncSession(
            "laptop-1",
            SecureChannel(ByteArray(32) { 5 }, ByteArray(32) { 6 }, "a".toByteArray(), "b".toByteArray()),
            failingLink,
            store,
            Recorder(),
        )
        try { failingSession.push(); fail("expected push to throw") } catch (_: SyncFailure.BadMessage) {}
        assertTrue("inFlight must be cleared after failed send", failingSession.settled(0L))
        try { failingSession.push(); fail("expected second push attempt") } catch (_: SyncFailure.BadMessage) {}
        assertEquals(2, sendAttempts)

        // Clean session reports exact acknowledged count and kinds via onSent.
        val link2 = rawLink()
        val mine2 = SecureChannel(ByteArray(32) { 7 }, ByteArray(32) { 8 }, "a".toByteArray(), "b".toByteArray())
        val theirs2 = SecureChannel(ByteArray(32) { 8 }, ByteArray(32) { 7 }, "b".toByteArray(), "a".toByteArray())
        val sentTotal = java.util.concurrent.atomic.AtomicInteger(0)
        val sentKinds = java.util.Collections.synchronizedList(mutableListOf<String>())
        val session = SyncSession("laptop-1", mine2, link2, store, object : SyncPeerHandler {
            override fun onSent(count: Int, kinds: List<String>) {
                sentTotal.addAndGet(count)
                sentKinds.addAll(kinds)
            }
        })
        val runner = thread { session.run() }
        val msg = theirs2.open(link2.fromSession.poll(5, TimeUnit.SECONDS)!!)
        assertEquals("changes", msg.type)
        link2.toSession.put(theirs2.seal(SyncMessage.of("ack", "upto" to msg.text("upto"))))
        waitFor("onSent fired") { sentTotal.get() == 2 }
        link2.toSession.put(theirs2.seal(SyncMessage.of("bye")))
        runner.join(5_000)
        assertEquals(2, sentTotal.get())
        assertEquals(listOf(SyncKind.Saved.key, SyncKind.Saved.key), sentKinds.toList())
    }
}
