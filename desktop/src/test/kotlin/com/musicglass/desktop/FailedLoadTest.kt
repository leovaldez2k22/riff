package com.musicglass.desktop

import com.metrolist.innertubex.extraction.StreamResolveException
import java.util.concurrent.TimeUnit
import org.junit.Test
import kotlin.test.*

/** 28 December 2026, found by playing Coldplay's page: "Yellow" would not open, and Play then woke the podcast before it. */
class FailedLoadTest {
    private fun await(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!condition()) { check(System.nanoTime() < end) { "Timed out: $what" }; Thread.sleep(10) }
    }

    @Test fun playAfterAFailedSongAsksForThatSongAgain() {
        val root = kotlin.io.path.createTempDirectory("failed-load-").toFile()
        val good = FixtureTracks.all.first().copy(id = "youtube:abcdefghijk", sourcePath = "youtube:abcdefghijk")
        val bad = FixtureTracks.all.first().copy(id = "youtube:bcdefghijkl", sourcePath = "youtube:bcdefghijkl")
        val refuse = java.util.concurrent.atomic.AtomicBoolean(true)
        val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
        val gate = java.util.concurrent.CountDownLatch(1)
        val bridge = DesktopAudioBridge(runtimeFactory = { sink -> DesktopAudioRuntime(sink, { TestPcmOutput() }, PcmDecoderFactory { source ->
            asked += source
            if (source.endsWith("bcdefghijkl") && refuse.get()) {
                gate.await(20, TimeUnit.SECONDS)
                throw StreamResolveException(StreamResolveException.Reason.UNAVAILABLE, "none")
            }
            TestDecoderFactory.open(FixtureTracks.all.first().id)
        }) })
        val host = DesktopHost(audioBridge = bridge, directory = root, enableDataLayer = false,
            describeSource = { key, _ -> DurableAudioSource.Provider(key) }, searchProvider = { emptyList() }, catalogGateway = { DesktopCatalogPage(emptyList(), null) })
        try {
            host.dispatch(DesktopCommand.PlayTrack(good))
            await("the first song") { host.snapshot.isPlaying && host.clock.value.positionMs > 0 }
            host.dispatch(DesktopCommand.PlayTrack(bad))
            await("the second song being opened") { asked.any { it.endsWith("bcdefghijkl") } }
            Thread.sleep(400)
            assertTrue(host.clock.value.positionAt(System.nanoTime()) < 100, "no time passes in a song that has not started")
            gate.countDown()
            await("the refusal") { !host.snapshot.playWhenReady && !host.snapshot.busy }
            assertEquals(YOUTUBE_REFUSED, host.snapshot.notificationMessage)
            assertEquals(1, asked.count { it.endsWith("bcdefghijkl") }, "YouTube is not asked again and again after it said no")
            val said = host.snapshot.noticeSerial
            host.dispatch(DesktopCommand.SetPlaying(true))
            await("the second refusal, said again") { host.snapshot.noticeSerial > said && !host.snapshot.busy }
            refuse.set(false)
            val before = asked.count { it.endsWith("bcdefghijkl") }
            host.dispatch(DesktopCommand.SetPlaying(true))
            await("the same song, asked for again") { asked.count { it.endsWith("bcdefghijkl") } > before && host.snapshot.isPlaying }
            assertEquals(bad.id, host.snapshot.currentTrack.id)
            await("its own sound") { bridge.clockAnchor.value?.currentEntryId == host.snapshot.currentEntryId }
        } finally { host.close(); bridge.close(); root.deleteRecursively() }
    }

    /** Two quick picks: the second one's cancel reaches the engine just before the first one's load does. */
    @Test fun aSecondPickDoesNotWaitForTheFirst() {
        val root = kotlin.io.path.createTempDirectory("two-picks-").toFile()
        fun song(letter: String) = FixtureTracks.all.first().copy(id = "youtube:" + letter.repeat(11), sourcePath = "youtube:" + letter.repeat(11), title = letter)
        lateinit var host: DesktopHost
        val armed = java.util.concurrent.atomic.AtomicBoolean(); val cancels = java.util.concurrent.atomic.AtomicInteger()
        val bridge = DesktopAudioBridge(runtimeFactory = { sink -> DesktopAudioRuntime(sink, { TestPcmOutput() }, PcmDecoderFactory { TestDecoderFactory.open(FixtureTracks.all.first().id) }) }, onCommand = { command ->
            if (command is AudioCommand.LoadQueue && armed.getAndSet(false)) {
                val before = cancels.get()
                host.dispatch(DesktopCommand.PlayTrack(song("c")))
                await("the second pick's cancel") { cancels.get() > before }; Thread.sleep(100)
            }
            if (command is AudioCommand.CancelPendingOperation) cancels.incrementAndGet()
        })
        host = DesktopHost(audioBridge = bridge, directory = root, enableDataLayer = false,
            describeSource = { key, _ -> DurableAudioSource.Provider(key) }, searchProvider = { emptyList() }, catalogGateway = { DesktopCatalogPage(emptyList(), null) })
        try {
            // Nothing is loaded yet (or the last load failed), so a pick is a load of the whole queue.
            armed.set(true)
            val from = System.nanoTime()
            host.dispatch(DesktopCommand.PlayTrack(song("b")))
            await("the second pick") { host.snapshot.currentTrack.title == "c" && host.snapshot.isPlaying && bridge.clockAnchor.value?.currentEntryId == host.snapshot.currentEntryId }
            assertFalse(armed.get()); assertTrue(System.nanoTime() - from < 5_000_000_000, "it waited for a song that is no longer queued")
        } finally { host.close(); bridge.close(); root.deleteRecursively() }
    }

    /** One song YouTube will not play does not end Autoplay; a refusing YouTube is asked for three at most; the user's own songs stay. */
    @Test fun aRefusedPickOfRiffsGivesItsPlaceToTheNext() {
        fun song(letter: Char) = FixtureTracks.all.first().copy(id = "youtube:" + letter.toString().repeat(11), sourcePath = "youtube:" + letter.toString().repeat(11), title = "Song $letter")
        for (refused in listOf("b", "bcdefg", "own")) {
            val root = kotlin.io.path.createTempDirectory("refused-pick-").toFile()
            val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
            val bridge = DesktopAudioBridge(runtimeFactory = { sink -> DesktopAudioRuntime(sink, { TestPcmOutput() }, PcmDecoderFactory { source ->
                asked += source
                if (source.last() in refused || refused == "own" && source.last() == 'b') throw StreamResolveException(StreamResolveException.Reason.UNAVAILABLE, "none")
                TestDecoderFactory.open(FixtureTracks.all.first().id)
            }) })
            val entries = ('a'..'g').map { QueueEntry("entry-$it", song(it), automatic = it != 'a' && refused != "own") }
            val host = DesktopHost(audioBridge = bridge, directory = root, enableDataLayer = false, describeSource = { key, _ -> DurableAudioSource.Provider(key) },
                initialState = HostSnapshot(currentTrack = entries[0].song, currentEntryId = "entry-a", queueEntries = entries), searchProvider = { emptyList() }, catalogGateway = { DesktopCatalogPage(emptyList(), null) })
            try {
                host.dispatch(DesktopCommand.SetPlaying(true))
                await("the first song ($refused)") { host.snapshot.isPlaying }
                when (refused) {
                    "b" -> { await("the refused pick to go") { host.snapshot.queueEntries.none { it.queueId == "entry-b" } }
                        assertEquals("entry-a", host.snapshot.currentEntryId); assertTrue(host.snapshot.isPlaying, "the song that plays is not touched") }
                    "bcdefg" -> { await("three picks to go") { host.snapshot.queueEntries.size == 4 }; Thread.sleep(500)
                        assertEquals(listOf("entry-a", "entry-e", "entry-f", "entry-g"), host.snapshot.queueEntries.map { it.queueId }); assertTrue(host.snapshot.isPlaying)
                        assertNotNull(host.snapshot.notificationMessage) }
                    else -> { await("being told") { host.snapshot.notificationMessage != null }; assertEquals(7, host.snapshot.queueEntries.size) }
                }
            } finally { host.close(); bridge.close(); root.deleteRecursively() }
        }
    }

    @Test fun aFailureIsSaidInPlainWords() {
        assertEquals(YOUTUBE_REFUSED,
            playbackFailureText(listOf(java.io.IOException("x"), StreamResolveException(StreamResolveException.Reason.UNAVAILABLE, "none"))))
        assertEquals("This could not be played. Press Play to try again.", playbackFailureText(listOf(IllegalStateException("Check failed."))))
        assertEquals("Queue is empty", playbackFailureText(listOf(IllegalStateException("Queue is empty"))))
        assertEquals("This took too long to start. Press Play to try again.", playbackFailureText(listOf(java.util.concurrent.TimeoutException())))
    }
}

class SmallWordsTest {
    @Test fun aLongNoticeStaysLongEnoughToRead() {
        assertEquals(4_000, noticeReadingMs("Queue replaced")); assertTrue(noticeReadingMs(YOUTUBE_REFUSED) >= 6_000); assertEquals(9_000, noticeReadingMs("x".repeat(400)))
    }
    @Test fun aMoodsColourCarriesWhiteWords() {
        val pale = androidx.compose.ui.graphics.Color(0xFFF5E27D)
        assertTrue(pageContrastRatio(androidx.compose.ui.graphics.Color.White, moodTone(pale)) >= RiffPageColour.CONTRAST)
        val dark = androidx.compose.ui.graphics.Color(0xFF1F5A63)
        assertEquals(dark, moodTone(dark), "a colour that was dark enough stays")
        assertEquals("an", article("Energize")); assertEquals("a", article("Chill"))
    }
    @Test fun youTubesPlaylistLineIsSaidOnce() {
        assertEquals("Playlist \u00b7 2026", providerPlaylistLine("Playlist \u2022 2026"))
        assertEquals("Chart \u00b7 2026", providerPlaylistLine("Chart \u2022 2026")); assertNull(providerPlaylistLine("Chart"))
        fun page(vararg kinds: CatalogKind) = kinds.mapIndexed { i, kind -> SeeAllEntry("$i", "T", "", card = ProviderHomeCard("T", "", null, kind = kind)) }
        assertEquals("albums", seeAllCoversWord(page(CatalogKind.Album, CatalogKind.Album), false, false)); assertEquals("releases", seeAllCoversWord(page(CatalogKind.Album), true, false))
        assertEquals("playlist", seeAllCoversWord(page(CatalogKind.Playlist), false, true)); assertEquals("items", seeAllCoversWord(page(CatalogKind.Playlist, CatalogKind.Album), false, false))
        assertNull(providerPlaylistLine("Mira Okafor")); assertNull(providerPlaylistLine(""))
    }
}

/** 28 December 2026: History said "9 h 19 m" for 25 minutes heard, and "never sent anywhere" while YouTube was told. */
class HistoryHonestyTest {
    @Test fun aDaysTimeIsTheTimeHeard() {
        val now = System.currentTimeMillis()
        val rows = listOf(HistorySelectionRow("a", FixtureTracks.all.first().copy(durationMs = 9_000_000), now))
        val day = java.time.LocalDate.now().toString()
        assertTrue(buildHistoryDayGroups(rows, false, mapOf(day to 25 * 60_000L)).single().metaLine.endsWith("1 play \u00b7 25 m"))
        assertTrue(buildHistoryDayGroups(rows, false).single().metaLine.endsWith("1 play"), "a search shows no time")
    }

    @Test fun historySaysWhoElseIsTold() {
        val out = HostSnapshot(accountState = AccountState.SignedOut)
        assertEquals(emptyList(), out.playsToldTo())
        val last = listOf(ScrobbleServiceView(ScrobbleService.LastFm, connected = true, enabled = true), ScrobbleServiceView(ScrobbleService.ListenBrainz, connected = true, enabled = false))
        assertEquals(listOf("Last.fm"), out.copy(scrobbling = ScrobblingState(last)).playsToldTo())
        assertEquals(emptyList(), out.copy(scrobbling = ScrobblingState(last), historyPrivacy = out.historyPrivacy.copy(saveHistory = false)).playsToldTo())
    }
}
