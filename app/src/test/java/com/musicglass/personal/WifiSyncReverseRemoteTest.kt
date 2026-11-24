package com.musicglass.personal

import com.musicglass.sync.FrameLink
import com.musicglass.sync.LaptopSync
import com.musicglass.sync.PairedPeer
import com.musicglass.sync.PairedPhones
import com.musicglass.sync.PairingWindow
import com.musicglass.sync.PhoneSync
import com.musicglass.sync.QueueEdit
import com.musicglass.sync.QueueEditResult
import com.musicglass.sync.QueueSnapshot
import com.musicglass.sync.SyncFailure
import com.musicglass.sync.SyncIdentity
import com.musicglass.sync.SyncPeerHandler
import com.musicglass.sync.SyncSession
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Phase 7: reverse touch remote (the laptop watches and edits the phone's queue over `:riff-sync` protocol 1).
 * Tested against a stand-in desktop [LaptopSync] / [SyncSession] with the switch off, on, live/blend refusal,
 * 250 ms debounce, and simultaneous phone + laptop edits on occurrence ids.
 */
class WifiSyncReverseRemoteTest {
    private class FakePhonePlayback(initial: List<QueueEntry>, index: Int = 0, live: Boolean = false, durationMs: Long = 180_000L) : PlaybackGateway {
        private val items = initial.toMutableList()
        var currentIndex = index
        var posMs = 15_000L
        var liveStream = live
        var songDurationMs = durationMs
        override var state: PlaybackUiState = buildState()
        override val positionMs: Long get() = posMs
        override val bufferedMs: Long get() = songDurationMs
        override fun currentPositionMs(): Long = posMs

        private fun buildState(): PlaybackUiState {
            val cur = items.getOrNull(currentIndex)
            return PlaybackUiState(
                mediaId = cur?.mediaId.orEmpty(),
                title = cur?.title.orEmpty(),
                artist = cur?.artist.orEmpty(),
                durationMs = songDurationMs,
                queue = items.toList(),
                index = currentIndex,
                live = liveStream,
                playing = true,
            )
        }
        fun refresh() { state = buildState() }
        override fun moveQueueItem(from: Int, to: Int) {
            if (from !in items.indices || to !in items.indices) return
            val moved = items.removeAt(from)
            items.add(to, moved)
            currentIndex = when {
                currentIndex == from -> to
                from < currentIndex && to >= currentIndex -> currentIndex - 1
                from > currentIndex && to <= currentIndex -> currentIndex + 1
                else -> currentIndex
            }
            refresh()
        }
        override fun removeQueueItem(index: Int) {
            if (index !in items.indices) return
            items.removeAt(index)
            if (currentIndex >= items.size) currentIndex = (items.size - 1).coerceAtLeast(0)
            else if (index < currentIndex) currentIndex--
            refresh()
        }
        override fun seekQueueItem(index: Int) {
            if (index !in items.indices) return
            currentIndex = index
            refresh()
        }
        override fun toggle() = Unit
        override fun setSleepTimer(minutes: Int) = Unit
        override fun pause() = Unit
        override fun resume() = Unit
        override fun next() = Unit
        override fun previous() = Unit
        override fun previousSong() = Unit
        override fun seekTo(positionMs: Long) { posMs = positionMs }
        override fun toggleShuffle() = Unit
        override fun cycleRepeat() = Unit
        override fun enqueueProvider(track: ProviderTrack, stream: ProviderStream) = Unit
        override fun playSong(track: ProviderTrack) = Unit
        override fun restoreAudio(track: ProviderTrack, position: Long) = Unit
        override fun playAlbum(tracks: List<ProviderTrack>, index: Int) = Unit
        override fun playCollection(tracks: List<ProviderTrack>, index: Int, title: String, shuffle: Boolean) = Unit
        override fun stageLive(track: ProviderTrack) = Unit
        override fun replaceProvider(track: ProviderTrack, stream: ProviderStream, position: Long) = Unit
        override fun attachVideo(surface: android.view.SurfaceView?) = Unit
        override fun detachVideo(surface: android.view.SurfaceView) = Unit
        override fun dropTrack(videoId: String) = Unit
        override fun playProvider(track: ProviderTrack, stream: ProviderStream, startPositionMs: Long) = Unit
        override fun playLocal(track: LocalAudioTrack) = Unit
        override fun clearProviderPlayback() = Unit
        override fun close() = Unit
    }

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

    private fun entry(videoId: String, occurrenceId: String) = QueueEntry(
        mediaId = "yt:$videoId", title = "Song $occurrenceId", artist = "Artist", queueId = occurrenceId, durationMs = 180_000L,
    )

    private fun startPairedSessions(
        phoneServer: PhoneQueueServer,
        desktopEvents: LinkedBlockingQueue<Any>,
    ): Pair<SyncSession, SyncSession> {
        val me = SyncIdentity("phone-1", "Pixel")
        val desk = SyncIdentity("laptop-1", "Desk")
        val window = PairingWindow()
        val code = window.open()
        val phones = object : PairedPhones {
            val map = ConcurrentHashMap<String, PairedPeer>()
            override fun find(id: String) = map[id]
            override fun add(peer: PairedPeer) { map[peer.id] = peer }
        }
        val pairing = Pipe()
        val pairServer = thread(isDaemon = true) { LaptopSync(desk, window, phones).serve(pairing.laptop, 5_000) }
        val peer = PhoneSync.pair(pairing.phone, me, code)
        pairServer.join(5_000)

        val pipe = Pipe()
        lateinit var desktopSession: SyncSession
        val desktopReady = CountDownLatch(1)
        thread(isDaemon = true) {
            LaptopSync(desk, window, phones) { p, ch, link ->
                desktopSession = SyncSession(p.id, ch, link, null, object : SyncPeerHandler {
                    override fun onQueue(snapshot: QueueSnapshot) { desktopEvents.put(snapshot) }
                    override fun onQueueUnavailable() { desktopEvents.put("unavailable") }
                    override fun onQueueEditResult(result: QueueEditResult) { desktopEvents.put(result) }
                })
                desktopReady.countDown()
                desktopSession.run()
            }.serve(pipe.laptop, 5_000)
        }
        val (phoneCh, _) = PhoneSync.connect(pipe.phone, me, peer)
        val handler = PhoneSyncHandler(
            playback = { null },
            post = { it() },
            laptopName = { "Desk" },
            onQueueWatchCallback = { on -> phoneServer.onQueueWatch(on) },
            onQueueEditCallback = { edit -> phoneServer.onQueueEdit(edit) },
        )
        val phoneSession = SyncSession("laptop-1", phoneCh, pipe.phone, null, handler)
        thread(isDaemon = true) { phoneSession.run() }
        assertTrue("Desktop session failed to start", desktopReady.await(5, TimeUnit.SECONDS))
        return phoneSession to desktopSession
    }

    @Test fun switchOffRefusesWatchAndEditsWithOff() {
        val playback = FakePhonePlayback(listOf(entry("AAAAAAAAAAA", "occ-1"), entry("BBBBBBBBBBB", "occ-2")))
        val server = PhoneQueueServer(
            playback = { playback },
            sendSnapshot = {},
            enabled = { false },
        )
        val events = LinkedBlockingQueue<Any>()
        val (phoneSession, desktopSession) = startPairedSessions(server, events)
        try {
            desktopSession.watchQueue(true)
            assertEquals("unavailable", events.poll(3, TimeUnit.SECONDS))
            desktopSession.editQueue(QueueEdit.Remove("r1", 0, "occ-2"))
            val res = events.poll(3, TimeUnit.SECONDS) as QueueEditResult
            assertEquals(QueueEditResult.Status.OFF, res.status)
            assertEquals(-1L, res.revision)
            assertEquals(2, playback.state.queue.size)
        } finally {
            desktopSession.close(); phoneSession.close()
        }
    }

    @Test fun switchOnStreamsSnapshotsAndAppliesMoveRemoveJumpPlayNextAndErrors() {
        val playback = FakePhonePlayback(
            listOf(
                entry("AAAAAAAAAAA", "occ-1"),
                entry("BBBBBBBBBBB", "occ-2"),
                entry("AAAAAAAAAAA", "occ-3"), // duplicate song with distinct occurrence id
                entry("CCCCCCCCCCC", "occ-4"),
            ),
            index = 0,
        )
        var phoneSessionRef: SyncSession? = null
        var crossfadeOn = false
        val server = PhoneQueueServer(
            playback = { playback },
            sendSnapshot = { snap -> phoneSessionRef?.sendQueue(snap) },
            enabled = { true },
            blendLocked = { st, pos -> isBlendLockedForQueueEdit(st, pos, crossfadeOn) },
        )
        val events = LinkedBlockingQueue<Any>()
        val (phoneSession, desktopSession) = startPairedSessions(server, events)
        phoneSessionRef = phoneSession
        try {
            desktopSession.watchQueue(true)
            val snap1 = events.poll(3, TimeUnit.SECONDS) as QueueSnapshot
            assertEquals(listOf("occ-1", "occ-2", "occ-3", "occ-4"), snap1.entries.map { it.entryId })
            assertEquals("occ-1", snap1.currentEntryId)

            // PlayNext occ-4 -> moves right after current (index 1).
            desktopSession.editQueue(QueueEdit.PlayNext("e1", snap1.revision, "occ-4"))
            val res1 = waitFor<QueueEditResult>(events)
            assertEquals(QueueEditResult.Status.OK, res1.status)
            assertEquals(listOf("occ-1", "occ-4", "occ-2", "occ-3"), playback.state.queue.map { it.queueId })

            // Move occ-3 to top (afterEntryId = null).
            desktopSession.editQueue(QueueEdit.Move("e2", res1.revision, "occ-3", null))
            val res2 = waitFor<QueueEditResult>(events)
            assertEquals(QueueEditResult.Status.OK, res2.status)
            assertEquals(listOf("occ-3", "occ-1", "occ-4", "occ-2"), playback.state.queue.map { it.queueId })

            // Remove second occurrence only (occ-3), leaving occ-1 intact.
            desktopSession.editQueue(QueueEdit.Remove("e3", res2.revision, "occ-3"))
            val res3 = waitFor<QueueEditResult>(events)
            assertEquals(QueueEditResult.Status.OK, res3.status)
            assertEquals(listOf("occ-1", "occ-4", "occ-2"), playback.state.queue.map { it.queueId })

            // Jump to occ-2.
            desktopSession.editQueue(QueueEdit.Jump("e4", res3.revision, "occ-2"))
            val res4 = waitFor<QueueEditResult>(events)
            assertEquals(QueueEditResult.Status.OK, res4.status)
            assertEquals("occ-2", playback.state.queue[playback.state.index].queueId)

            // GONE for missing entry id.
            desktopSession.editQueue(QueueEdit.Remove("e5", res4.revision, "occ-missing"))
            val resGone = waitFor<QueueEditResult>(events)
            assertEquals(QueueEditResult.Status.GONE, resGone.status)

            // REFUSED during blend's last seconds.
            playback.seekQueueItem(0)
            crossfadeOn = true
            playback.posMs = 178_500L
            desktopSession.editQueue(QueueEdit.Remove("e6", res4.revision, "occ-4"))
            val resBlend = waitFor<QueueEditResult>(events)
            assertEquals(QueueEditResult.Status.REFUSED, resBlend.status)

            // REFUSED on live stream.
            crossfadeOn = false
            playback.posMs = 10_000L
            playback.liveStream = true; playback.refresh()
            desktopSession.editQueue(QueueEdit.Jump("e7", res4.revision, "occ-4"))
            val resLive = waitFor<QueueEditResult>(events)
            assertEquals(QueueEditResult.Status.REFUSED, resLive.status)
        } finally {
            desktopSession.close(); phoneSession.close()
        }
    }

    @Test fun debouncesSnapshotsAt250MsAndHandlesSimultaneousEditsByOccurrenceId() {
        val playback = FakePhonePlayback(
            listOf(entry("AAAAAAAAAAA", "occ-1"), entry("BBBBBBBBBBB", "occ-2"), entry("CCCCCCCCCCC", "occ-3")),
            index = 0,
        )
        var now = 1_000L
        val sent = mutableListOf<QueueSnapshot>()
        val scheduled = mutableListOf<Pair<Long, () -> Unit>>()
        val server = PhoneQueueServer(
            playback = { playback },
            sendSnapshot = { sent += it },
            enabled = { true },
            clockMs = { now },
            scheduleFlush = { delay, action -> scheduled += delay to action },
        )
        assertTrue(server.onQueueWatch(true))
        assertEquals(1, sent.size)

        // Rapid local edits within 250 ms coalesce into one scheduled flush.
        now = 1_050L
        playback.moveQueueItem(2, 1) // [occ-1, occ-3, occ-2]
        server.onStateChanged(playback.state)
        assertEquals(1, sent.size)
        assertEquals(1, scheduled.size)
        assertEquals(200L, scheduled[0].first)

        // Simultaneous edit: phone removes occ-2 while laptop tries to remove occ-2 AND jump to occ-3.
        playback.removeQueueItem(2) // phone removes occ-2 -> [occ-1, occ-3]
        server.onStateChanged(playback.state)
        assertEquals("Still coalesced into single pending flush", 1, scheduled.size)

        val staleRemove = server.onQueueEdit(QueueEdit.Remove("sim-1", sent.last().revision, "occ-2"))
        assertEquals(QueueEditResult.Status.GONE, staleRemove.status)
        val validJump = server.onQueueEdit(QueueEdit.Jump("sim-2", sent.last().revision, "occ-3"))
        assertEquals(QueueEditResult.Status.OK, validJump.status)
        assertEquals("occ-3", playback.state.queue[playback.state.index].queueId)

        now = 1_300L
        scheduled.first().second()
        assertTrue(sent.size >= 2)
    }

    private inline fun <reified T> waitFor(events: LinkedBlockingQueue<Any>): T {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            val item = events.poll(500, TimeUnit.MILLISECONDS) ?: continue
            if (item is T) return item
        }
        throw AssertionError("Timed out waiting for ${T::class.java.simpleName}")
    }
}
