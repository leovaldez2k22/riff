package com.musicglass.desktop

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.TimeUnit
import kotlin.test.*

/** Owner, 27 December 2026: Home's empty right side holds starter cards until there are mixes. */
class HomeStartersTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()
    private val songs = (1..6).map { FixtureTracks.all[it % FixtureTracks.all.size].copy(id = "youtube:song000000$it", title = "Song $it", sourcePath = null) }
    private val albums = (1..4).map { ProviderHomeCard("Album $it", "Band", null, browseId = "MPREb_$it", kind = CatalogKind.Album) }
    private val hits = (1..4).map { ProviderHomeCard("Hit $it", "Star", null, videoId = "hit0000000$it") }
    private val moods = listOf(HomeMood("Energise", "FEmusic_home", "e"), HomeMood("Chill", "FEmusic_home", "c"))
    private val full = HomeStarters(songs, albums, hits, moods = moods)

    @Test fun historyComesFirstAndANewListenerGetsChartsAndAMood() {
        val (a, b, c) = homeStarterSlots(full, false)
        assertEquals(songs, assertIs<HomeStarter.Recent>(a).songs)
        assertEquals(songStation("song0000001"), assertIs<HomeStarter.MoreLike>(b).station)
        assertEquals(albums, assertIs<HomeStarter.Releases>(c).cards)
        val new = homeStarterSlots(full.copy(recent = emptyList()), false)
        assertEquals(hits, assertIs<HomeStarter.TopSongs>(new[0]).cards)
        assertEquals("Chill", assertIs<HomeStarter.Mood>(new[1]).mood.title)
        assertIs<HomeStarter.Releases>(new[2])
        // One song is enough for its radio, not for a list.
        val one = homeStarterSlots(full.copy(recent = songs.take(1)), false)
        assertIs<HomeStarter.TopSongs>(one[0]); assertIs<HomeStarter.MoreLike>(one[1])
        // The charts stand in for missing releases, never twice.
        assertIs<HomeStarter.TopSongs>(homeStarterSlots(full.copy(releases = emptyList()), false)[2])
        assertNull(homeStarterSlots(full.copy(recent = emptyList(), releases = emptyList()), false)[2])
        // Nothing flashes in history's places while it is read.
        assertEquals(listOf(null, null), homeStarterSlots(full.copy(recent = null), false).take(2))
    }

    @Test fun offlineOnlyWhatIsOnThisPcIsOffered() {
        assertEquals(listOf(null, null, null), homeStarterSlots(full, true))
        val kept = songs.take(3)
        assertEquals(listOf(HomeStarter.Recent(kept), null, null), homeStarterSlots(full.copy(downloaded = kept.mapTo(HashSet()) { it.id }), true))
    }

    /** Owner, 27 December 2026: "why are speed dials songs opening as videos instead of audios and in the normal player". */
    @Test fun aChartSongListedByItsVideoPlaysAsASongAndStandsInSpeedDialOnce() = withOffscreenUi { ui ->
        val clip = ProviderHomeCard("Clip", "Star", null, videoId = "video000001", musicVideo = true, officialMusicVideo = true, songId = "audio000001")
        val only = ProviderHomeCard("Only a video", "Star", null, videoId = "video000002", musicVideo = true)
        assertEquals("youtube:audio000001", clip.heard().song().id); assertFalse(clip.heard().song().isVideo)
        assertEquals("youtube:video000002", only.heard().song().id); assertFalse(only.heard().song().isVideo)
        assertTrue(clip.song().isVideo, "lists of videos still open videos")
        val live = clip.copy(kind = CatalogKind.Live); assertSame(live, live.heard())
        assertEquals(listOf("Clip"), homeDial(emptyList(), listOf(clip.heard()), listOf(clip, only), 9).cards.map { it.title }, "a chart's video without its song is left out")
        assertEquals(listOf(clip.heard()), withSpeedDialPins(listOf(clip.heard()), listOf(clip)))
        assertFalse(radioCandidates(listOf(only), emptyList()).single().isVideo)

        // A full Speed dial, which would otherwise take the video for itself.
        val pins = listOf(clip) + (1 until SPEED_DIAL_SIZE).map { ProviderHomeCard("Pin $it", "Star", null, videoId = "pinned00%03d".format(it)) }
        val calls = mutableListOf<DesktopCommand>()
        val state = HomeScreenState(PageState.Ready(listOf(ProviderHomeSection("Music videos for you", listOf(only)))), emptyList(), null, pins, true, emptyList())
        val scene = ImageComposeScene(1500, 1400, Density(1f), ui) { RiffTheme(true) { HomeStage(state, { calls += it }, null) } }
        try {
            repeat(20) { scene.render(System.nanoTime()).close(); delay(16) }
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            fun press(tag: String) {
                val at = assertNotNull(scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }.firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }, tag).boundsInRoot.center
                scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true)); scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
            }
            press("tile:Clip"); press("tile:Only a video")
            val played = calls.filterIsInstance<DesktopCommand.PlayTrack>().map { it.track.id to it.track.isVideo }
            assertEquals(listOf("youtube:audio000001" to false, "youtube:video000002" to true), played, "Speed dial plays the song, the videos' shelf the video")
        } finally { scene.close() }
    }

    @Test fun speedDialFillsFromYouTubeThenPlaysThenCharts() {
        val feed = (1..12).map { ProviderHomeCard("Feed $it", "", null, videoId = "feed$it") }
        val mine = (1..3).map { ProviderHomeCard("Mine $it", "", null, videoId = "mine$it") }
        val chart = (1..20).map { ProviderHomeCard("Chart $it", "", null, videoId = "chart$it") }
        assertEquals(HomeDial(feed, false), homeDial(feed, mine, chart, 9), "a full one is YouTube's alone, as before")
        val part = homeDial(feed.take(2), mine, chart, 9)
        assertEquals(feed.take(2) + mine + chart.take(4), part.cards); assertTrue(part.charts)
        assertEquals(chart.take(9), homeDial(emptyList(), emptyList(), chart, 9).cards)
        assertEquals(HomeDial(mine, false), homeDial(emptyList(), mine, emptyList(), 9))
        // Three pages, not one (owner, 27 December 2026: "speed dial is supposed to have 3 pages, and it has none").
        val long = (1..40).map { ProviderHomeCard("Long $it", "", null, videoId = "long$it") }
        assertEquals(SPEED_DIAL_SIZE, homeDial(emptyList(), mine, long).cards.size)
        // A song played again does not jump to the front; one taken out of history goes.
        assertEquals(mine, heldRecent(mine, mine.reversed(), 9))
        assertEquals(mine.drop(1) + feed[0], heldRecent(mine, listOf(feed[0], mine[1], mine[2]), 9))
        // The card beside it does not repeat the charts.
        val new = full.copy(recent = emptyList())
        val shown = hits.mapTo(HashSet()) { it.key() }
        assertNull(homeStarterSlots(new, false, shown, waiting = true)[0])
        assertEquals(listOf("Energise", "Chill"), homeStarterSlots(new, false, shown).take(2).map { assertIs<HomeStarter.Mood>(it).mood.title })
        assertEquals(feed, assertIs<HomeStarter.MoreCharts>(homeStarterSlots(new.copy(trending = hits + feed), false, shown, waiting = true)[0]).cards)
    }

    /** The account of 27 December: YouTube's Home holds playlists only. */
    @Test fun anAccountWithoutSongsOnHomeKeepsSpeedDialOnTheLeft() = withOffscreenUi { ui ->
        val charts = (1..40).map { ProviderHomeCard("Chart $it", "Star", null, videoId = "chart0000%02d".format(it)) }
        fun page(starters: HomeStarters, vararg more: ProviderHomeSection) = HomeScreenState(PageState.Ready(listOf(ProviderHomeSection("Featured playlists for you", albums)) + more),
            moods, null, emptyList(), false, emptyList(), starters = starters)
        val shown = mutableStateOf(page(HomeStarters()))
        val scene = ImageComposeScene(1500, 900, Density(1f), ui) { RiffTheme(true) { HomeStage(shown.value, {}, null) } }
        var frame = 0L
        suspend fun settle() = repeat(12) { Snapshot.sendApplyNotifications(); scene.render(++frame * 16_000_000L).close(); delay(5) }
        fun at(prefix: String) = nodes(scene).filter { tag(it).startsWith(prefix) }.map { it.boundsInRoot }
        try {
            settle()
            val dial = at("speed_dial_waiting").single(); val places = at("home_mix_waiting")
            assertEquals(3, places.size); assertTrue(places.first().left > dial.right)
            shown.value = page(HomeStarters(emptyList(), albums, charts, moods = moods)); settle()
            val text = scene.renderedText()
            assertTrue("Speed dial" in text && "Chart 9" in text && "Chart 10" !in text && "More from the charts" in text && "Top songs" !in text, "$text")
            assertEquals(1, at("speed_dial_next").size, "it has more than one page")
            assertEquals(places, at("home_mix_card:"), "nothing moves when the songs come")
            assertEquals(dial.left, at("speed_dial_grid").single().left)
            // A later part of the page brings songs: they take over from the charts.
            shown.value = page(shown.value.starters!!, ProviderHomeSection("Listen again", songs.map { it.dialCard()!! })); settle()
            assertTrue("Song 6" in scene.renderedText() && "Chart 3" in scene.renderedText() && "Chart 4" !in scene.renderedText())
        } finally { scene.close() }
    }

    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> {
        fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
    }
    private fun tag(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.TestTag).orEmpty()
    private fun state(starters: HomeStarters?, mixes: List<EncoreMix> = emptyList()) = HomeScreenState(
        PageState.Ready(listOf(ProviderHomeSection("Listen again", hits))), moods, null, emptyList(), false, emptyList(), mixes = mixes, starters = starters)

    @Test fun theCardsWorkAndRealMixesTakeTheirPlacesOneByOne() = withOffscreenUi { ui ->
        val calls = mutableListOf<DesktopCommand>()
        val shown = mutableStateOf(state(HomeStarters()))
        val scene = ImageComposeScene(1500, 900, Density(1f), ui) { RiffTheme(true) { HomeStage(shown.value, { calls += it }, null) } }
        var frame = 0L
        suspend fun settle() = repeat(12) { Snapshot.sendApplyNotifications(); scene.render(++frame * 16_000_000L).close(); delay(5) }
        fun cards() = nodes(scene).filter { tag(it).startsWith("home_mix_card:") }
        suspend fun click(id: String): DesktopCommand {
            calls.clear(); val at = cards().first { tag(it) == "home_mix_card:$id" }.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons()); settle()
            return calls.single()
        }
        try {
            settle()
            val waiting = nodes(scene).filter { tag(it) == "home_mix_waiting" }.map { it.boundsInRoot }
            assertEquals(3, waiting.size, "the places are there before their cards")
            shown.value = state(full); settle()
            assertEquals(waiting, cards().map { it.boundsInRoot }, "nothing moves when the cards come")
            assertTrue("Start here" in scene.renderedText())
            assertEquals(songs, assertIs<DesktopCommand.PlayCollection>(click("starter:recent")).tracks)
            assertEquals(songStation("song0000001"), assertIs<DesktopCommand.PlayStation>(click("starter:radio")).station)
            assertEquals(NEW_MUSIC, click("starter:releases"))

            val mixes = encoreMixUiFixture()
            shown.value = state(full, mixes.take(1)); settle()
            assertEquals(listOf(mixes[0].id, "starter:radio", "starter:releases"), cards().map { tag(it).removePrefix("home_mix_card:") })
            assertEquals(waiting, cards().map { it.boundsInRoot })
            assertTrue("Mixed for you" in scene.renderedText() && "Start here" !in scene.renderedText())
            shown.value = state(full, mixes.take(3)); settle()
            assertEquals(mixes.take(3).map { it.id }, cards().map { tag(it).removePrefix("home_mix_card:") })

            shown.value = state(full.copy(recent = emptyList())); settle()
            assertEquals(hits.map { "youtube:${it.videoId}" }, assertIs<DesktopCommand.PlayCollection>(click("starter:top")).tracks.map { it.id })
            assertEquals("Chill", assertIs<DesktopCommand.SelectHomeMood>(click("starter:mood:Chill")).mood?.title)
        } finally { scene.close() }
    }

    @Test fun theSongsPlayedLastAreReadNewestFirstWithoutEpisodesOrBlockedOnes(): Unit = runBlocking {
        val dir = kotlin.io.path.createTempDirectory("riff-starters-").toFile()
        try {
            SqliteLibraryRepository(java.io.File(dir, "library")).use { store ->
                store.setPrivacy(Scopes.GUEST, PrivacyPreferences(retentionDays = 0))
                val history = HistoryRepository(store); val at = System.currentTimeMillis() - 3_600_000
                val ids = listOf("youtube:aaaaaaaaaa1", "youtube:aaaaaaaaaa2", "youtube:talk0000001", "youtube:aaaaaaaaaa3", "youtube:aaaaaaaaaa1")
                ids.distinct().forEach { store.upsert(TrackRecord(Scopes.GUEST, it, it, "Band", sourceKind = "youtube", isEpisode = "talk" in it)) }
                ids.forEachIndexed { i, id -> history.record(ListeningSpan(Scopes.GUEST, "s$i", "o$i", id, at + i * 60_000, 5000)) }
            }
            val host = hosts.create(directory = dir, enableDataLayer = true)
            suspend fun waitFor(condition: () -> Boolean) = withTimeout(20_000) { while (!condition()) delay(10) }
            host.awaitIdle().get(20, TimeUnit.SECONDS); host.dispatch(DesktopCommand.LoadEncoreMixes)
            waitFor { host.snapshot.homeRecent != null }
            assertEquals(listOf("youtube:aaaaaaaaaa1", "youtube:aaaaaaaaaa3", "youtube:aaaaaaaaaa2"), host.snapshot.homeRecent?.map { it.id })
            host.dispatch(DesktopCommand.SetNeverPlay(NeverPlayEntry("aaaaaaaaaa3", false, "x"), true, host.accounts.token.value))
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            assertEquals(listOf("youtube:aaaaaaaaaa1", "youtube:aaaaaaaaaa2"), host.snapshot.homeRecent?.map { it.id })
            host.dispatch(DesktopCommand.ClearHistory); host.awaitIdle().get(20, TimeUnit.SECONDS)
            host.dispatch(DesktopCommand.LoadEncoreMixes); waitFor { host.snapshot.homeRecent != null }
            assertEquals(emptyList(), host.snapshot.homeRecent)
            host.close()
        } finally { dir.deleteRecursively() }
    }
}
