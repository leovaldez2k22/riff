package com.musicglass.desktop

import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import org.junit.Rule
import org.junit.Test
import kotlin.test.*

/** Features 9, 28 and 29 (25 December 2026): the spelling line, the kinds that ask YouTube Music, and the command box. */
class SearchKindsTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    private fun card(name: String, video: Boolean = false) = ProviderHomeCard(name, "Band", null, videoId = name.padEnd(11, 'x').take(11), musicVideo = video)
    private fun context(host: DesktopHost) = DesktopHost::class.java.getDeclaredField("context").apply { isAccessible = true }.get(host) as HostContext
    private fun await(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000
        while (!condition()) { check(System.nanoTime() < end) { "Timed out: $what" }; Thread.sleep(10) }
    }
    private fun host(): DesktopHost {
        val directory = kotlin.io.path.createTempDirectory("riff-kinds-").toFile()
        return DesktopHost(directory = directory, audioBridge = testAudioBridge(directory), executor = Executor { it.run() }, audioExecutor = Executor { it.run() },
            initialState = HostSnapshot(searchSuggestionsEnabled = false), enableDataLayer = false, describeSource = { key, _ -> DurableAudioSource.Provider(key) },
            searchProvider = { emptyList() })
    }

    @Test fun whatYouTubeSaysAboutTheSpelling() {
        fun words(vararg text: String) = text.joinToString(",", """{"runs":[""", "]}") { """{"text":"$it"}""" }
        val corrected = Json.parseToJsonElement("""{"contents":[{"showingResultsForRenderer":{"correctedQuery":${words("radiohead", " ", "creep")},"originalQuery":${words("radiohaed kreep")}}}]}""")
        assertEquals(SearchCorrection("radiohead creep", "radiohaed kreep", suggested = false), searchCorrection(corrected))
        val asked = Json.parseToJsonElement("""{"contents":[{"didYouMeanRenderer":{"correctedQuery":${words("radiohead", " ", "creep")}}}]}""")
        assertEquals(SearchCorrection("radiohead creep", null, suggested = true), searchCorrection(asked))
        assertNull(searchCorrection(Json.parseToJsonElement("""{"contents":[]}""")))
    }

    @Test fun musicVideosStandUnderVideosUnlessOneLeads() {
        val cards = listOf(card("lead", video = true), card("song"), card("clip", video = true))
        assertEquals(listOf("lead", "song"), searchSongCards(cards).map { it.title })
        assertEquals(listOf("clip"), searchShelfBlocks(cards, null).single { it.label == "Videos" }.cards.map { it.title })
        assertEquals(listOf("clip"), searchSongCards(listOf(card("clip", video = true))).map { it.title }, "no other songs: the video stays a song")
    }

    @Test fun aKindGoesOnAndAnotherKindStartsAgain() = host().use { host ->
        host.awaitIdle().get(20, TimeUnit.SECONDS)
        val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
        providerCommands(host).kindLoader = { query, kind, cursor ->
            asked += "$query/$kind/$cursor"
            if (kind == "Songs") throw java.io.IOException("offline")
            if (cursor == null) listOf(card("one"), card("two")) to "more" else listOf(card("two"), card("three")) to null
        }
        host.dispatch(DesktopCommand.SetSearchQuery("dua"))
        host.dispatch(DesktopCommand.SearchForKind("Videos"))
        await("the first rows") { host.snapshot.searchKind.cards.size == 2 && !host.snapshot.searchKind.loading }
        host.dispatch(DesktopCommand.SearchForKind("Videos", more = true)); host.dispatch(DesktopCommand.SearchForKind("Videos", more = true))
        await("the next rows") { host.snapshot.searchKind.cards.map { it.title } == listOf("one", "two", "three") }
        host.dispatch(DesktopCommand.SearchForKind("Videos", more = true))
        assertEquals(listOf("dua/Videos/null", "dua/Videos/more"), asked.toList(), "each part once, and none after the last")
        host.dispatch(DesktopCommand.SearchForKind("Songs"))
        await("the failure") { host.snapshot.searchKind.failed }
        host.dispatch(DesktopCommand.SearchForKind("Videos"))
        await("Videos again") { host.snapshot.searchKind.kind == "Videos" && host.snapshot.searchKind.cards.size == 2 }
        host.dispatch(DesktopCommand.SetSearchQuery("dua lipa"))
        await("the kind follows the words") { host.snapshot.searchKind.answers("Videos", "dua lipa") && !host.snapshot.searchKind.loading }
        host.dispatch(DesktopCommand.SearchForKind("All"))
        assertEquals(SearchKindPage(), host.snapshot.searchKind)
    }
    private fun providerCommands(host: DesktopHost): ProviderCommands {
        val c = context(host)
        return HostContext::class.java.declaredFields.first { it.type == ProviderCommands::class.java }.apply { isAccessible = true }.get(c) as ProviderCommands
    }

    @Test fun ordersAreUnderstood() {
        val playing = HostSnapshot(currentTrack = FixtureTracks.cinnamonGirl, playWhenReady = true)
        fun first(text: String) = commandOrders(text, playing, nowMs = 1_000).firstOrNull()
        assertEquals(DesktopCommand.SetSleepTimer(SleepPlan(SleepMode.Deadline, 1_000 + 30 * 60_000L)), first("sleep 30")?.commands?.single())
        assertEquals("Sleep in 2 h", first("sleep 2h")?.label)
        assertEquals(DesktopCommand.SetVolume(.4f), first("volume 40")?.commands?.single())
        assertEquals("Pause", first("pau")?.label)
        assertEquals(DesktopCommand.SetRoute(WorkspaceRoute.Library), first("library")?.commands?.single())
        assertEquals("Next song", first("next")?.label)
        assertTrue(commandOrders("radiohead", playing, 0).isEmpty(), "a band is not an order")
        assertTrue(commandOrders("volume 400", playing, 0).isEmpty())
        assertTrue(commandOrders("", playing, 0).isNotEmpty(), "an empty box shows what it can do")
    }

    @Test fun lateAnswersNeverMoveTheLinesAbove() {
        val song = FixtureTracks.cinnamonGirl
        val early = commandRows("cinn", emptyList(), listOf(song), SearchSuggestions())
        val late = commandRows("cinn", emptyList(), listOf(song), SearchSuggestions(listOf("cinnamon girl", "cinn"), listOf(card("other"))))
        assertEquals(early, late.take(early.size)); assertEquals(listOf("other", "cinnamon girl"), late.drop(early.size).map { it.label })
        val sent = mutableListOf<DesktopCommand>()
        runCommandRow(CommandRow.Find("https://youtu.be/dQw4w9WgXcQ")) { sent += it }
        assertTrue(sent.single() is DesktopCommand.OpenYouTubeLink, "$sent")
    }
}
