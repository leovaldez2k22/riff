package com.musicglass.desktop

import com.musicglass.desktop.automix.*
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.*

/** Features 6, 7, 11, 13, 20, 43 and 47 (25 December 2026). */
class QueueAndNewMusicTest {
    @get:Rule val folder = TemporaryFolder()
    @get:Rule internal val hosts = DesktopHostTestFixture()
    private fun song(n: Int, title: String = "Song $n") = FixtureTracks.cinnamonGirl.copy(id = "youtube:" + "$n".padStart(11, 'x'), title = title, scope = "guest", sourcePath = null)

    @Test fun aFairShuffleKeepsEverySongAndPutsUnheardOnesEarlier() {
        val songs = List(40) { song(it) }; val today = 20_000L
        val heard = songs.take(20).associate { it.id to today }
        var early = 0
        repeat(50) { round ->
            val order = songs.fairlyShuffled(Random(round), heard, today)
            assertEquals(songs.toSet(), order.toSet()); assertEquals(40, order.size)
            early += order.take(20).count { it.id !in heard }
        }
        assertTrue(early / 50.0 > 16, "of the first 20, ${early / 50.0} were not heard lately")
        assertEquals(songs.shuffled(Random(3)), songs.fairlyShuffled(Random(3), emptyMap(), today), "with no history it is a plain shuffle")
        assertEquals(1.0, freshness(null, today)); assertEquals(1.0, freshness(today - 90, today)); assertTrue(freshness(today, today) < .1)
    }
    @Test fun aStreamedSongsTempoIsKeptUnderADigest() {
        val s = song(1); val key = streamedTempoKey(s); assertEquals(32, key.length); assertFalse("x1" in key)
        assertEquals("", streamedTempoKey(s.copy(isLive = true))); assertEquals("", streamedTempoKey(s.copy(id = "local:1")))
        fun envelope(bpm: Double, sure: Float = .95f) = TrackEnvelope(0, FloatArray(4), FloatArray(4), 200_000, BeatGrid(bpm, longArrayOf(0, 500), longArrayOf(0), sure, sure), key = KeyGuess(9, true, .9f))
        StreamedTempos(folder.root).apply { note(key, envelope(120.0), tail = false); note(key, envelope(122.0), tail = true); note(key, envelope(90.0), tail = false); note("", envelope(100.0), true); note("other", envelope(100.0, .2f), true) }
        val read = streamedTempos(folder.root)
        assertEquals(122.0, read.read(key)?.bpm); assertEquals(MusicalKey(9, true), read.read(key)?.key); assertNull(read.read("other"), "an unsure tempo is none")
    }
    @Test fun djOrderBringsTheTemposTogether() {
        fun slot(name: String, bpm: Double?) = DjSlot(name, bpm?.let { DjFacts(it, null) })
        val queue = listOf(slot("a", 160.0), slot("b", 90.0), slot("unknown", null), slot("c", 155.0), slot("d", 95.0), slot("e", 125.0))
        assertEquals(listOf("b", "d", "unknown", "e", "c", "a"), djOrder(queue, null, DjMode.BuildUp)); assertEquals(listOf("a", "c", "unknown", "e", "d", "b"), djOrder(queue, null, DjMode.WindDown))
        val steady = djOrder(queue, DjFacts(92.0, null), DjMode.Steady); assertEquals("unknown", steady[2]); assertTrue(steady.first() in setOf("b", "d"))
        // The jumps between neighbours get smaller; that is all the order is for.
        fun jumps(ids: List<String>) = ids.mapNotNull { id -> queue.first { it.entry == id }.facts?.bpm }.zipWithNext { x, y -> tempoSteps(x, y) }.sum()
        assertTrue(jumps(steady) < jumps(queue.map { it.entry }) / 2, "${jumps(steady)} against ${jumps(queue.map { it.entry })}")
    }
    @Test fun newToYouLeavesOutWhatWasHeardUnderAnotherId() {
        val songs = listOf(song(1, "Creep"), song(2, "Karma Police"), song(3, "Creep (Remastered)"), song(4, "Karma Police"))
        assertEquals(listOf("Karma Police"), newSongs(songs, setOf(titleKey("Creep"))).map { it.title })
    }
    @Test fun newMusicIsToldApartByTheLineUnderTheCover() {
        assertTrue(NewMusicKind.Albums.takes("Album \u2022 Somebody")); assertFalse(NewMusicKind.Eps.takes("Album \u2022 Somebody")); assertTrue(NewMusicKind.Eps.takes("EP \u2022 Somebody"))
        assertTrue(NewMusicKind.Singles.takes("Single \u00b7 A")); assertFalse(NewMusicKind.Singles.takes("")); assertTrue(NewMusicKind.All.takes(""))
    }
    @Test fun surpriseMePlaysAPlaylistOfOneMoodAndPassesOverEmptyOnes() {
        val directory = folder.newFolder()
        DesktopHost(directory = directory, audioBridge = testAudioBridge(directory), executor = Executor { it.run() }, audioExecutor = Executor { it.run() },
            enableDataLayer = false, describeSource = { key, _ -> DurableAudioSource.Provider(key) }, searchProvider = { emptyList() }).use { host ->
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            val context = DesktopHost::class.java.getDeclaredField("context").apply { isAccessible = true }.get(host) as HostContext
            context.mutableState.value = context.snapshot.copy(exploreMoods = listOf(ExploreMoodTile("Empty", "FEempty"), ExploreMoodTile("Chill", "FEchill")))
            context.onlineCollections.pages = { request, _ -> when (request.id) {
                "FEempty" -> DesktopCatalogPage(emptyList(), null)
                "FEchill" -> DesktopCatalogPage(listOf(ProviderHomeCard("Soft", "", null, browseId = "VLsoft", kind = CatalogKind.Playlist)), null)
                else -> DesktopCatalogPage(listOf(ProviderHomeCard("One", "Band", null, videoId = "aaaaaaaaaaa")), null)
            } }
            host.dispatch(DesktopCommand.SurpriseMe)
            val end = System.nanoTime() + 20_000_000_000
            while (host.snapshot.currentTrack.title != "One") { check(System.nanoTime() < end) { "nothing played: ${host.snapshot.notificationMessage}" }; Thread.sleep(10) }
        }
    }
}
