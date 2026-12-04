package com.musicglass.personal

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 0.46.0 item 1: "See all" closed the app when its first page arrived, because the grid's keys came from a second, older list. Now in both views. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class ArtistShelfScreenTest {
    @get:Rule val compose = createComposeRule()
    private val asked = mutableListOf<String?>()
    private val did = mutableListOf<String>()
    private val album = CatalogPage(emptyList(), albumTracks = (1..10).map { ProviderHomeCard("Song $it", "Artist", null, videoId = "v$it", durationMs = 200_000, facts = CardFacts("$it plays", it.toLong())) })

    private fun cards(range: IntRange) = range.map { ProviderHomeCard("Record $it", "Album", null, browseId = "MPREb_$it", kind = CatalogKind.Album) }

    private fun show(posters: Boolean = true, page: suspend (String?) -> Result<CatalogPage>) {
        // An artist of its own each time, as what was last chosen is kept for the same one.
        val route = Route.ArtistShelf("MPADartist" + System.nanoTime(), "abc", "Albums · ABBA")
        compose.setContent { RecordWallPage(route, 0.dp, 0, RecordDetails { Result.success(album) }, null, false, loadPage = { asked += it; page(it) }, onBack = { did += "back" },
            onOpen = { did += "open ${it.title}" }, onPlay = { card, at -> did += "play ${card.title} $at" }) }
        if (posters) compose.onNodeWithTag("artist_shelf_view").performClick()
    }
    private fun title() = compose.onNodeWithTag("drift_title", useUnmergedTree = true)

    @Test fun aFirstAndASecondPageArriveWithoutClosingTheApp() {
        val first = CompletableDeferred<Result<CatalogPage>>(); val second = CompletableDeferred<Result<CatalogPage>>()
        show { if (it == null) first.await() else second.await() }
        compose.waitForIdle()
        first.complete(Result.success(CatalogPage(cards(1..40), next = "two")))
        compose.onNodeWithText("Record 1").assertIsDisplayed()
        compose.onNodeWithTag("artist_shelf_count").assertTextEquals("ABBA · 40+")
        compose.onNodeWithTag("artist_shelf_grid").performScrollToNode(hasAnyDescendant(hasText("Record 40")) or hasText("Record 40"))
        compose.waitForIdle()
        // A record repeated on the next page is shown once.
        second.complete(Result.success(CatalogPage(cards(38..60))))
        compose.onNodeWithTag("artist_shelf_grid").performScrollToNode(hasAnyDescendant(hasText("Record 60")) or hasText("Record 60"))
        compose.onNodeWithText("Record 60").assertIsDisplayed()
        assertEquals(listOf(null, "two"), asked)
    }

    @Test fun theSameInTheField() {
        val first = CompletableDeferred<Result<CatalogPage>>(); val second = CompletableDeferred<Result<CatalogPage>>()
        show(posters = false) { if (it == null) first.await() else second.await() }
        compose.waitForIdle()
        first.complete(Result.success(CatalogPage(cards(1..40), next = "two")))
        compose.waitForIdle(); title().assertTextEquals("Record 1")
        assertEquals("the edge of forty can be seen from the middle", listOf(null, "two"), asked)
        second.complete(Result.success(CatalogPage(cards(38..90))))
        compose.waitForIdle(); title().assertTextEquals("Record 1")
        compose.onNodeWithTag("artist_shelf_count").assertTextEquals("ABBA · 90")
    }

    @Test fun theFieldIsDraggedAndSnapsAndATapLifts() {
        show(posters = false) { Result.success(CatalogPage(cards(1..60))) }
        compose.waitForIdle()
        compose.onNodeWithTag("drift_field").performTouchInput { down(center); repeat(12) { moveBy(Offset(-15.dp.toPx(), 0f), 16) }; advanceEventTime(200); up() }
        compose.waitForIdle()
        val moved = title().fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].first().text
        assertNotEquals("Record 1", moved)
        compose.onNodeWithTag("drift_field").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); compose.waitForIdle()
        compose.onNodeWithTag("record_card_title").assertTextEquals(moved)
        compose.onNodeWithText("Song 10").performClick(); assertEquals("play $moved 9", did.last())
        compose.onNodeWithTag("record_card_all").performScrollTo().performClick(); compose.waitForIdle()
        assertEquals("open $moved", did.last()); compose.onNodeWithTag("record_card").assertDoesNotExist()
    }

    @Test fun oneAndTwoRecords() {
        show(posters = false) { Result.success(CatalogPage(cards(1..1))) }
        compose.waitForIdle(); title().assertTextEquals("Record 1")
        compose.onNodeWithTag("artist_shelf_sort").assertDoesNotExist()
        compose.onNodeWithTag("drift_field").performTouchInput { swipeLeft() }; compose.waitForIdle(); title().assertTextEquals("Record 1")
        compose.onNodeWithTag("artist_shelf_view").performClick(); compose.onNodeWithText("Record 1").assertIsDisplayed()
    }

    @Test fun titlesAreOnlyOnTheWall() {
        val orders = mapOf(RecordOrder.Popular to "pop", RecordOrder.Title to "az")
        show(posters = false) { Result.success(CatalogPage(if (it == "az") cards(1..6).reversed() else cards(1..6), records = RecordChoices(emptyList(), orders))) }
        compose.waitForIdle(); compose.onNodeWithTag("drift_line", useUnmergedTree = true).assertTextContains("Most popular", substring = true)
        compose.onNodeWithTag("artist_shelf_sort").performClick(); compose.onNodeWithTag("order_Title").assertDoesNotExist(); compose.onNodeWithTag("order_Popular").performClick()
        compose.onNodeWithTag("artist_shelf_view").performClick()
        compose.onNodeWithTag("artist_shelf_sort").performClick(); compose.onNodeWithTag("order_Title").performClick(); compose.waitForIdle()
        assertEquals("az", asked.last())
        compose.onNodeWithTag("artist_shelf_view").performClick(); compose.waitForIdle()
        title().assertTextEquals("Record 1")
    }

    @Test fun aPageTooShortToFillTheScreenLoadsTheNextByItself() {
        show { when (it) {
            null -> Result.success(CatalogPage(cards(1..2), next = "two"))
            "two" -> Result.success(CatalogPage(cards(3..4), next = "three"))
            else -> Result.success(CatalogPage(cards(5..6)))
        } }
        compose.waitForIdle()
        compose.onNodeWithTag("artist_shelf_count").assertTextEquals("ABBA · 6")
        assertEquals(listOf(null, "two", "three"), asked)
    }

    @Test fun aFailedSecondPageKeepsTheFirstAndTriesAgainInPlace() {
        var fail = true
        show { when {
            it == null -> Result.success(CatalogPage(cards(1..2), next = "two"))
            fail -> Result.failure(IllegalStateException("offline"))
            else -> Result.success(CatalogPage(cards(3..3)))
        } }
        compose.waitForIdle()
        compose.onNodeWithText("Record 1").assertIsDisplayed()
        assertEquals("no retries by itself", listOf(null, "two"), asked)
        compose.onNodeWithTag("artist_shelf_view").performClick()
        compose.onNodeWithText("offline").assertIsDisplayed()
        fail = false
        compose.onNodeWithTag("artist_shelf_retry").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("artist_shelf_count").assertTextEquals("ABBA · 3")
    }

    @Test fun aFailedFirstPageTriesAgain() {
        var fail = true
        show(posters = false) { if (fail) Result.failure(IllegalStateException("offline")) else Result.success(CatalogPage(cards(1..3))) }
        compose.waitForIdle(); fail = false
        compose.onNodeWithText("Retry").performClick(); compose.waitForIdle()
        title().assertTextEquals("Record 1")
    }

    /** A phone on its side: no room for the field, so the wall, and no button for the other view. */
    @Test @org.robolectric.annotation.Config(qualifiers = "w800dp-h360dp-land") fun onItsSideOnlyTheWall() {
        show(posters = false) { Result.success(CatalogPage(cards(1..9), null)) }
        compose.waitForIdle()
        compose.onNodeWithTag("artist_shelf_grid").assertExists()
        compose.onNodeWithTag("artist_shelf_view").assertDoesNotExist()
    }
}
