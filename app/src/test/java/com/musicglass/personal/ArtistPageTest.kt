package com.musicglass.personal

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.lang.reflect.Proxy
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The artist page of 0.46.0, on the pages YouTube really sent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp-xxhdpi")
class ArtistPageTest {
    @get:Rule val compose = createComposeRule()

    private val asked = mutableListOf<String>()
    private var state by mutableStateOf(PlaybackUiState())
    private val playback = Proxy.newProxyInstance(PlaybackGateway::class.java.classLoader, arrayOf(PlaybackGateway::class.java)) { proxy, method, args ->
        when (method.name) {
            "equals" -> proxy === args?.firstOrNull(); "hashCode" -> System.identityHashCode(proxy); "toString" -> "artist fixture"
            "getState" -> state; "getPositionMs" -> 0L; "getBufferedMs" -> 0L
            else -> {
                asked += method.name + args.orEmpty().filter { it is Int || it is String || it is Boolean }.joinToString(",", "(", ")")
                if (method.name == "playGrowingCollection") "request" else null
            }
        }
    } as PlaybackGateway
    private fun page(name: String) = catalogPage(Json.parseToJsonElement(requireNotNull(javaClass.getResourceAsStream("/quality/artists/$name.json")).reader().readText()))
    private val model = ShellModel()
    private val provider by lazy { YouTubeMusicProvider(ApplicationProvider.getApplicationContext()).also { it.close() } }
    private fun show(data: CatalogPage) {
        compose.setContent { MaterialTheme { ArtistPage(model, 120.dp, "UCfixture", data, provider, playback, {}) } }
        compose.waitForIdle()
    }
    private fun scrollTo(what: SemanticsMatcher) = compose.onNodeWithTag("artist_list").performScrollToNode(what)

    @Test fun aBigArtistHasEveryPart() {
        show(page("abba"))
        compose.onNodeWithTag("artist_audience").assertTextEquals("283M monthly audience")
        for (tag in listOf("artist_play", "artist_shuffle", "artist_radio")) compose.onNodeWithTag(tag).assertIsDisplayed()
        scrollTo(hasText("Top songs")); compose.onNodeWithTag("artist_song_1").assertTextContains("most played")
        scrollTo(hasTestTag("record_stage")); compose.onNodeWithTag("records_albums").assertIsSelected()
        scrollTo(hasTestTag("artist_video")); compose.onNodeWithTag("screen_videos").assertIsSelected()
        scrollTo(hasText("Fans might also like")); scrollTo(hasTestTag("artist_about"))
        compose.onNodeWithTag("artist_bar_play").assertIsDisplayed()
    }

    @Test fun aSmallArtistHasNoEmptyParts() {
        show(page("rock"))
        compose.onNodeWithTag("artist_audience").assertDoesNotExist()
        scrollTo(hasTestTag("record_stage"))
        compose.onNodeWithText("Singles & EPs").assertExists(); compose.onNodeWithTag("records_albums").assertDoesNotExist()
        for (tag in listOf("artist_video", "artist_about", "screen_videos", "see_all")) compose.onNodeWithTag(tag).assertDoesNotExist()
    }

    @Test fun anArtistWithoutAnythingStillOpens() { show(CatalogPage(emptyList(), title = "Nobody")); compose.onNodeWithTag("artist_name").assertTextEquals("Nobody"); compose.onNodeWithTag("artist_play").assertDoesNotExist() }

    @Test fun playStartsTheSongsShownAndThenPauses() {
        val abba = page("abba"); show(abba)
        compose.onNodeWithTag("artist_play").performClick(); compose.waitForIdle()
        assertEquals("playGrowingCollection(0,ABBA)", asked.first())
        compose.mainClock.autoAdvance = false
        state = state.copy(playing = true, queueTitle = "ABBA", mediaId = "yt:" + artistSections(abba.shelves).songs!!.cards[0].videoId)
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); repeat(5) { compose.mainClock.advanceTimeByFrame() }
        compose.onNodeWithTag("artist_play").assertTextEquals("Pause").performClick()
        assertEquals("toggle()", asked.last())
    }

    @Test fun theShelfKeepsItsPlace() {
        val back = StateRestorationTester(compose)
        back.setContent { MaterialTheme { ArtistPage(model, 120.dp, "UCfixture", page("abba"), provider, playback, {}) } }
        scrollTo(hasTestTag("record_stage")); compose.onNodeWithTag("records_singles").performClick()
        compose.onNodeWithTag("record_stage").performTouchInput { swipeLeft(startX = centerX + 60.dp.toPx(), endX = centerX - 60.dp.toPx(), durationMillis = 900) }
        compose.waitForIdle()
        val second = artistSections(page("abba").shelves).singles!!.cards[1].title
        compose.onNodeWithTag("record_title", useUnmergedTree = true).assertTextEquals(second)
        back.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("records_singles").assertIsSelected()
        compose.onNodeWithTag("record_title", useUnmergedTree = true).assertTextEquals(second)
    }

    private fun record(i: Int) = ProviderHomeCard("Record $i", "Artist", null, kind = CatalogKind.Album, browseId = "MPRE$i", facts = CardFacts(year = 1990 + i))
    private val album = CatalogPage(emptyList(), albumTracks = (1..10).map { ProviderHomeCard("Song $it", "Artist", null, videoId = "v$it", kind = CatalogKind.Song, durationMs = 200_000, facts = CardFacts("$it plays", it.toLong())) })
    private fun shelf(n: Int, loaded: MutableList<String>, answer: Result<CatalogPage> = Result.success(album)) {
        compose.setContent { MaterialTheme {
            val tone = remember { mutableStateOf(Color.DarkGray) }
            val details = remember { RecordDetails { loaded += it; answer } }
            RecordShelf((1..n).map(::record), false, details, tone, 0, {}, null, false, { card, at -> asked += "play ${card.title} $at" }, { asked += "open ${it.title}" })
        } }
        compose.waitForIdle()
    }

    @Test fun aFlickThroughThirtyRecordsAsksForAFew() {
        val loaded = mutableListOf<String>(); shelf(30, loaded)
        repeat(8) { compose.onNodeWithTag("record_stage").performTouchInput { swipeLeft(durationMillis = 120) } }
        compose.waitForIdle()
        assertTrue("asked for $loaded", loaded.size in 2..10 && loaded.distinct() == loaded)
        assertNotEquals("Record 1", compose.onNodeWithTag("record_title", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].first().text)
    }

    @Test fun aRecordTurnsOverToItsSongs() {
        shelf(3, mutableListOf())
        compose.onNodeWithTag("record_front").performClick(); compose.waitForIdle()
        compose.onNodeWithText("Most played: Song 10").assertExists()
        compose.onNodeWithText("Song 3").performClick(); assertEquals("play Record 1 2", asked.last())
        compose.onNodeWithTag("record_all", useUnmergedTree = true).assertTextEquals("All 10 songs").performClick(); assertEquals("open Record 1", asked.last())
        compose.onNodeWithTag("record_turn_back").performClick(); compose.waitForIdle()
        compose.onNodeWithTag("record_back").assertDoesNotExist()
    }

    @Test fun songsThatDoNotComeCanBeAskedForAgain() {
        val loaded = mutableListOf<String>(); shelf(2, loaded, Result.failure(Exception("No connection")))
        compose.onNodeWithTag("record_songs").performClick(); compose.waitForIdle()
        compose.onNodeWithText("No connection").assertExists(); val before = loaded.size
        compose.onNodeWithText("Try again").performClick(); compose.waitForIdle(); assertEquals(before + 1, loaded.size)
    }

    @Test fun theShelfKnowsItsEnds() {
        assertEquals(1f, shelfOff(0, 29f, 30), .001f); assertEquals("a short shelf has ends", -2f, shelfOff(0, 2f, 3), .001f)
        assertEquals(2f, shelfRest(7.4f, 3), .001f); assertEquals(7f, shelfRest(7.4f, 5), .001f)
        assertEquals(0, shelfFront(30f, 30)); assertEquals(29, shelfFront(-1f, 30))
        assertEquals(-.3f, shelfPull(-1f, 3), .001f); assertEquals(6f, shelfFlick(500f), .001f)
        assertEquals("3:05", trackLength(185_000)); assertEquals("1:02:03", trackLength(3_723_000))
    }
}
