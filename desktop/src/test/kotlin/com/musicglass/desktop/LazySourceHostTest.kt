package com.musicglass.desktop

import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.*

/**
 * PLAN.md Task 2.10, through the real host and an in-process engine on test audio: a load sends only the first
 * [AudioProtocol.PREPARE_WINDOW] sources, and the engine fetches the rest when it reaches them, in order.
 */
class LazySourceHostTest {
    @Test
    fun aFiveThousandEntryLoadSendsThreeSourcesAndFetchesTheRestOnDemand() {
        val sent = CopyOnWriteArrayList<AudioCommand>()
        val needs = CopyOnWriteArrayList<String>()
        val bridge = DesktopAudioBridge(runtimeFactory = { emit ->
            DesktopAudioRuntime({ event -> if (event is AudioEvent.NeedSource) needs += event.entryId; emit(event) }, { TestPcmOutput() }, TestDecoderFactory, routeMonitorFactory = IdleTestOutputMonitor)
        }, onCommand = { sent += it })
        val tracks = FixtureTracks.all
        val entries = List(5_000) { QueueEntry("q$it", tracks[it % tracks.size]) }
        fun sources() = sent.flatMap { command ->
            when (command) {
                is AudioCommand.PrepareSources -> command.sources.map { it.entryId }
                is AudioCommand.PrepareSource -> listOf(command.trackId)
                else -> emptyList()
            }
        }
        val directory = kotlin.io.path.createTempDirectory("riff-lazy-sources-").toFile()
        try {
            DesktopHost(audioBridge = bridge, directory = directory,
                initialState = HostSnapshot(currentTrack = entries[0].song, currentEntryId = "q0", queueEntries = entries, playbackPositionMs = tracks[0].durationMs - 2_000),
                describeSource = { key, _ -> DurableAudioSource.Provider(key) }, enableDataLayer = false, searchProvider = { emptyList() }).use { host ->
                fun await(what: String, condition: () -> Boolean) {
                    val deadline = System.nanoTime() + 30_000_000_000
                    while (!condition()) { if (System.nanoTime() >= deadline) Thread.getAllStackTraces().forEach { (t, st) -> if (t.name.contains("Riff") || t.name.contains("Desktop") || t.name.contains("pool") || t.name.contains("Mixer")) println("THREAD ${t.name} ${t.state} | " + st.take(14).joinToString(" | ")) }; check(System.nanoTime() < deadline) { "timed out waiting for $what; anchor ${bridge.clockAnchor.value}, sources ${sources()}, needs $needs; host ${host.snapshot.currentEntryId} busy ${host.snapshot.busy} buffering ${host.snapshot.isBuffering} playing ${host.snapshot.isPlaying}" }; Thread.sleep(10) }
                }
                await("the queue to load") { sent.any { it is AudioCommand.LoadQueue } && !host.snapshot.busy }
                // The load prepared the current entry and the next two: three sources for 5,000 entries.
                assertEquals(listOf("q0", "q1", "q2"), sources())
                host.dispatch(DesktopCommand.SetPlaying(true))
                // Seek only once the host itself has moved on: a seek it sends for the previous entry is not this test's subject.
                fun playThrough(from: Int) {
                    await("q$from to play") { bridge.clockAnchor.value?.currentEntryId == "q$from" && host.snapshot.currentEntryId == "q$from" && !host.snapshot.busy }
                    host.dispatch(DesktopCommand.SeekTo(tracks[from % tracks.size].durationMs - 2_000))
                    await("q$from to end") { bridge.trackTransition.value?.completedTrackId == "q$from" }
                }
                playThrough(0); playThrough(1); playThrough(2)
                await("q3 to play") { bridge.clockAnchor.value?.currentEntryId == "q3" && bridge.clockAnchor.value!!.contentPositionMs > 500 }
                // Reaching q2 asked for q3 (the first entry the load did not send), once; the host sent it with the two after it.
                assertEquals("q3", needs.first())
                assertEquals(1, needs.count { it == "q3" })
                assertEquals(listOf("q0", "q1", "q2", "q3", "q4", "q5"), sources().distinct().take(6))
                assertTrue(sources().size <= 6, "sources sent: ${sources()}")
                // No entry was skipped: q2 went to q3.
                assertEquals("q3", bridge.trackTransition.value?.nextTrackId)
                assertNull(host.snapshot.notificationMessage)
            }
        } finally { directory.deleteRecursively() }
    }
}
