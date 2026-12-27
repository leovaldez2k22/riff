package com.musicglass.desktop

import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Owner, 27 December 2026 ("one stream was playing a rap instead of a lofi"): a station that does not open leaves silence. */
class FailedStationTest {
    @Test fun theOldSongStopsWhenTheStationPickedInItsPlaceDoesNotOpen() {
        val sent = CopyOnWriteArrayList<AudioCommand>()
        val bridge = DesktopAudioBridge(runtimeFactory = { emit ->
            DesktopAudioRuntime(emit, { TestPcmOutput() }, { source ->
                check(!source.startsWith("riff-live:")) { "no playable stream" }
                TestDecoderFactory.open(source)
            }, routeMonitorFactory = IdleTestOutputMonitor)
        }, onCommand = { sent += it })
        val song = FixtureTracks.all.first()
        val station = song.copy(id = "youtube:abcdefghijk", title = "lofi", isLive = true, sourcePath = null)
        val directory = kotlin.io.path.createTempDirectory("riff-failed-station-").toFile()
        try {
            DesktopHost(audioBridge = bridge, directory = directory,
                initialState = HostSnapshot(currentTrack = song, currentEntryId = "q0", queueEntries = listOf(QueueEntry("q0", song))),
                describeSource = { key, _ -> DurableAudioSource.Provider(key) }, enableDataLayer = false, searchProvider = { emptyList() }).use { host ->
                fun await(what: String, condition: () -> Boolean) {
                    val deadline = System.nanoTime() + 30_000_000_000
                    while (!condition()) { assertTrue(System.nanoTime() < deadline, "waited for $what: ${host.snapshot.notificationMessage}"); Thread.sleep(10) }
                }
                await("the song to load") { sent.any { it is AudioCommand.LoadQueue } && !host.snapshot.busy }
                host.dispatch(DesktopCommand.SetPlaying(true))
                await("the song to play") { host.snapshot.isPlaying && (bridge.clockAnchor.value?.contentPositionMs ?: 0) > 100 }
                host.dispatch(DesktopCommand.PlayTrack(station))
                await("the station to fail") { host.snapshot.currentTrack.title == "lofi" && !host.snapshot.busy && host.snapshot.notificationMessage != null }
                assertFalse(host.snapshot.isPlaying)
                assertEquals(false, sent.filterIsInstance<AudioCommand.SetPlaying>().last().isPlaying)
                Thread.sleep(300)
                val before = bridge.clockAnchor.value?.contentPositionMs
                Thread.sleep(700)
                assertEquals(before, bridge.clockAnchor.value?.contentPositionMs)
            }
        } finally { directory.deleteRecursively() }
    }
}
