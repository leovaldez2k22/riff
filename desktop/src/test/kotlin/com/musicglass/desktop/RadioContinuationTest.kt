package com.musicglass.desktop

import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.*

class RadioContinuationTest {
    /** Android RADIO_QUEUE_AUTO_LIMIT (80), on-demand RADIO_QUEUE_LIMIT (200), and a round of up to 25 (owner, 11 December 2026). */
    @Test fun automaticAndOnDemandLimitsMatchAndroid() {
        assertEquals(25, radioAutoAdditions(1)); assertEquals(6, radioAutoAdditions(74))
        assertEquals(3, radioAutoAdditions(77)); assertEquals(0, radioAutoAdditions(80)); assertEquals(0, radioAutoAdditions(5000))
        // Q18-096 on-demand extension goes past 80 up to 200.
        assertEquals(25, radioAdditions(80, onDemand = true))
        assertEquals(4, radioAdditions(196, onDemand = true))
        assertEquals(0, radioAdditions(200, onDemand = true))
        assertTrue(radioShouldExtend(onDemand = true, ready = false, playing = false, remaining = 50, size = 199, busy = false))
        assertFalse(radioShouldExtend(onDemand = true, ready = true, playing = true, remaining = 0, size = 200, busy = false))
        assertFalse(radioShouldExtend(onDemand = false, ready = true, playing = true, remaining = 0, size = 80, busy = false))
    }

    @Test fun providerTailAppendsWithoutReloadOrChangingTheCurrentOccurrence() = runBlocking {
        val root = kotlin.io.path.createTempDirectory("radio-patch").toFile()
        val sent = CopyOnWriteArrayList<AudioCommand>()
        val bridge = DesktopAudioBridge(runtimeFactory = { emit -> DesktopAudioRuntime(emit, { TestPcmOutput() }, PcmDecoderFactory { TestDecoderFactory.open(FixtureTracks.all.first().id) }) }, onCommand = { sent += it })
        val track = FixtureTracks.all.first().copy(id = "youtube:abcdefghijk", sourcePath = null, title = "Original", artist = "Artist")
        val entry = QueueEntry("initial", track)
        try {
            DesktopHost(
                audioBridge = bridge,
                directory = root,
                initialState = HostSnapshot(currentTrack = track, currentEntryId = entry.queueId, queueEntries = listOf(entry)),
                enableDataLayer = false,
                describeSource = { key, _ -> DurableAudioSource.Provider(key) },
                searchProvider = { emptyList() },
                catalogGateway = {
                    DesktopCatalogPage(
                        listOf(
                            ProviderHomeCard("Another", "Other", null, videoId = "newvideo001"),
                            ProviderHomeCard("Original (Official Audio)", "Artist", null, videoId = "newvideo002"),
                        ),
                        null,
                    )
                },
            ).use { host ->
                fun waitFor(condition: () -> Boolean) { val end = System.nanoTime() + 20_000_000_000; while (!condition()) { check(System.nanoTime() < end) { "Timed out: ${host.snapshot.notificationMessage}" }; Thread.sleep(10) } }
                host.dispatch(DesktopCommand.SetPlaying(true)); waitFor { host.snapshot.queueEntries.size == 2 && !host.snapshot.busy }
                assertEquals(entry.queueId, host.snapshot.currentEntryId)
                assertTrue(host.snapshot.playWhenReady)
                assertEquals(listOf("youtube:abcdefghijk", "youtube:newvideo001"), host.snapshot.queueEntries.map { it.song.id })
                waitFor { sent.any { it is AudioCommand.PatchQueue } }
                assertEquals(1, sent.count { it is AudioCommand.LoadQueue })
            }
        } finally { bridge.close(); root.deleteRecursively() }
    }

    /** Task 13.12 (D34): three rounds follow ONE seed's continuation tokens and never reseed from the tail. */
    @Test fun threeRoundsFollowOneSeedContinuationAndNeverReseedFromTail() = runBlocking {
        val root = kotlin.io.path.createTempDirectory("radio-3rounds").toFile()
        val requests = CopyOnWriteArrayList<Pair<String?, String?>>()
        val bridge = DesktopAudioBridge(runtimeFactory = { emit -> DesktopAudioRuntime(emit, { TestPcmOutput() }, PcmDecoderFactory { TestDecoderFactory.open(FixtureTracks.all.first().id) }) })
        val seedTrack = FixtureTracks.all.first().copy(id = "youtube:seed0000001", sourcePath = null, title = "Seed Song", artist = "Seed Artist")
        val seedEntry = QueueEntry("seed-entry", seedTrack)

        fun cards(prefix: String, count: Int) = (1..count).map { i ->
            ProviderHomeCard("Song $prefix-$i", "Artist $prefix-$i", null, videoId = "${prefix}${i.toString().padStart(11 - prefix.length, '0')}")
        }

        try {
            DesktopHost(
                audioBridge = bridge,
                directory = root,
                initialState = HostSnapshot(currentTrack = seedTrack, currentEntryId = seedEntry.queueId, queueEntries = listOf(seedEntry)),
                enableDataLayer = false,
                describeSource = { key, _ -> DurableAudioSource.Provider(key) },
                searchProvider = { emptyList() },
                catalogGateway = { cmd ->
                    requests += cmd.radioVideoId to cmd.cursor
                    when (cmd.cursor) {
                        null -> DesktopCatalogPage(cards("r1v", 6), next = "tok-page-2")
                        "tok-page-2" -> DesktopCatalogPage(cards("r2v", 6), next = "tok-page-3")
                        "tok-page-3" -> DesktopCatalogPage(cards("r3v", 6), next = null)
                        else -> DesktopCatalogPage(emptyList(), next = null)
                    }
                },
            ).use { host ->
                fun waitFor(condition: () -> Boolean) { val end = System.nanoTime() + 15_000_000_000; while (!condition()) { check(System.nanoTime() < end) { "Timed out: size=${host.snapshot.queueEntries.size} msg=${host.snapshot.notificationMessage}" }; Thread.sleep(10) } }

                // Round 1 (on-demand or auto) -> seed0000001, cursor = null -> adds 6 (total 7)
                host.dispatch(DesktopCommand.ExtendRadio)
                waitFor { host.snapshot.queueEntries.size == 7 }

                // Round 2 -> MUST still use seed0000001 with cursor = "tok-page-2", NOT the tail video id!
                host.dispatch(DesktopCommand.ExtendRadio)
                waitFor { host.snapshot.queueEntries.size == 13 }

                // Round 3 -> MUST still use seed0000001 with cursor = "tok-page-3", NOT the tail video id!
                host.dispatch(DesktopCommand.ExtendRadio)
                waitFor { host.snapshot.queueEntries.size == 19 }

                // Round 4 (past last page) -> announces NO_MORE_RECOMMENDATIONS without another network call.
                host.dispatch(DesktopCommand.ExtendRadio)
                waitFor { host.snapshot.notificationMessage == NO_MORE_RECOMMENDATIONS }

                assertEquals(
                    listOf("seed0000001" to null, "seed0000001" to "tok-page-2", "seed0000001" to "tok-page-3"),
                    requests.toList(),
                    "All three rounds must use the ONE seed and advance its continuation token",
                )
            }
        } finally { bridge.close(); root.deleteRecursively() }
    }

    /** Desktop list L3 and L4: a hidden song stays out of the radio, and "Queue end" keeps the end the listener set it on. */
    @Test fun hiddenSongsStayOutAndQueueEndStopsTheRadioGrowing() = runBlocking {
        val root = kotlin.io.path.createTempDirectory("radio-hidden").toFile()
        val requests = CopyOnWriteArrayList<String?>()
        val bridge = DesktopAudioBridge(runtimeFactory = { emit -> DesktopAudioRuntime(emit, { TestPcmOutput() }, PcmDecoderFactory { TestDecoderFactory.open(FixtureTracks.all.first().id) }) })
        val seed = FixtureTracks.all.first().copy(id = "youtube:seed0000001", sourcePath = null, title = "Seed", artist = "Band")
        val entry = QueueEntry("seed", seed)
        try {
            DesktopHost(audioBridge = bridge, directory = root, enableDataLayer = false,
                initialState = HostSnapshot(currentTrack = seed, currentEntryId = entry.queueId, queueEntries = listOf(entry)),
                describeSource = { key, _ -> DurableAudioSource.Provider(key) }, searchProvider = { emptyList() },
                catalogGateway = { cmd ->
                    requests += cmd.radioVideoId
                    DesktopCatalogPage(listOf(ProviderHomeCard("Hidden", "One", null, videoId = "hidden00001"), ProviderHomeCard("Shown", "Two", null, videoId = "shown000001")), "more")
                }).use { host ->
                fun waitFor(condition: () -> Boolean) { val end = System.nanoTime() + 20_000_000_000; while (!condition()) { check(System.nanoTime() < end) { "Timed out" }; Thread.sleep(10) } }
                host.dispatch(DesktopCommand.AccountWrite(AccountWriteAction.NotInterested(NotInterestedEntry("hidden00001", "Hidden", "One"))))
                host.dispatch(DesktopCommand.SetSleepTimer(SleepPlan(SleepMode.Queue)))
                // Chosen while the queue is still loading: the choice stays (it used to go back to Off).
                host.awaitIdle().get(); Thread.sleep(150)
                assertEquals(SleepMode.Queue, host.snapshot.sleep.mode)
                host.dispatch(DesktopCommand.ExtendRadio); host.awaitActor().get(); Thread.sleep(150)
                assertEquals(emptyList(), requests.toList(), "nothing is asked for while Queue end is set")
                assertEquals(1, host.snapshot.queueEntries.size)
                host.dispatch(DesktopCommand.SetSleepTimer(SleepPlan())); waitFor { host.snapshot.sleep.mode == SleepMode.Off }
                host.dispatch(DesktopCommand.ExtendRadio); waitFor { host.snapshot.queueEntries.size > 1 }
                assertEquals(listOf("youtube:seed0000001", "youtube:shown000001"), host.snapshot.queueEntries.map { it.song.id })
            }
        } finally { bridge.close(); root.deleteRecursively() }
    }

    /** Task 13.12 (D34): multi-song collections do not start automatic radio, and only automatic entries skip when unavailable. */
    @Test fun multiSongCollectionDoesNotExtendAndOnlyAutomaticEntriesSkipWhenUnavailable() = runBlocking {
        val root = kotlin.io.path.createTempDirectory("radio-collection").toFile()
        val requests = CopyOnWriteArrayList<String?>()
        val bridge = DesktopAudioBridge(runtimeFactory = { emit -> DesktopAudioRuntime(emit, { TestPcmOutput() }, PcmDecoderFactory { TestDecoderFactory.open(FixtureTracks.all.first().id) }) })
        val t1 = FixtureTracks.all.first().copy(id = "youtube:coll0000001", sourcePath = null, title = "Album Track 1", artist = "Band")
        val t2 = FixtureTracks.all.first().copy(id = "youtube:coll0000002", sourcePath = null, title = "Album Track 2", artist = "Band")
        try {
            DesktopHost(
                audioBridge = bridge,
                directory = root,
                initialState = HostSnapshot(
                    currentTrack = t1,
                    currentEntryId = "u1",
                    queueEntries = listOf(QueueEntry("u1", t1), QueueEntry("u2", t2)),
                ),
                enableDataLayer = false,
                describeSource = { key, _ -> DurableAudioSource.Provider(key) },
                searchProvider = { emptyList() },
                catalogGateway = { cmd ->
                    requests += cmd.radioVideoId
                    DesktopCatalogPage(listOf(ProviderHomeCard("Extra", "Other", null, videoId = "extra000001")), null)
                },
            ).use { host ->
                host.dispatch(DesktopCommand.PlayCollection(listOf(t1, t2)))
                host.awaitActor().get()
                host.dispatch(DesktopCommand.ExtendRadio)
                host.awaitActor().get()
                Thread.sleep(100)
                assertTrue(requests.isEmpty(), "Multi-song collection must not extend as radio")

                // Automatic-only skip of an unavailable entry:
                // 1) User-chosen entry (automatic = false) is NEVER skipped.
                val userEntryId = host.snapshot.queueEntries[0].queueId
                assertFalse(host.skipUnavailableEntry(userEntryId))
                assertEquals(userEntryId, host.snapshot.currentEntryId)
            }

            // 2) Automatic entry (automatic = true) IS skipped to the next entry.
            val root2 = kotlin.io.path.createTempDirectory("radio-auto-skip").toFile()
            val bridge2 = DesktopAudioBridge(runtimeFactory = { emit -> DesktopAudioRuntime(emit, { TestPcmOutput() }, PcmDecoderFactory { TestDecoderFactory.open(FixtureTracks.all.first().id) }) })
            val autoEntries = listOf(
                QueueEntry("auto-1", t1, automatic = true),
                QueueEntry("auto-2", t2, automatic = true),
            )
            try {
                DesktopHost(
                    audioBridge = bridge2,
                    directory = root2,
                    initialState = HostSnapshot(currentTrack = t1, currentEntryId = "auto-1", queueEntries = autoEntries),
                    enableDataLayer = false,
                    describeSource = { key, _ -> DurableAudioSource.Provider(key) },
                    searchProvider = { emptyList() },
                ).use { autoHost ->
                    autoHost.awaitActor().get()
                    assertTrue(autoHost.skipUnavailableEntry("auto-1"))
                    assertEquals("auto-2", autoHost.snapshot.currentEntryId)
                }
            } finally { bridge2.close(); root2.deleteRecursively() }
        } finally { bridge.close(); root.deleteRecursively() }
    }
}
