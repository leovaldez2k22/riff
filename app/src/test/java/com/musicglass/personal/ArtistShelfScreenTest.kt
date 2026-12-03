package com.musicglass.personal

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 0.46.0 item 1: "See all" closed the app when its first page arrived, because the grid's keys came from a second, older list. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp")
class ArtistShelfScreenTest {
    @get:Rule val compose = createComposeRule()
    private val route = Route.ArtistShelf("UCartist", "abc", "Albums · ABBA")
    private val asked = mutableListOf<String?>()

    private fun cards(range: IntRange) = range.map { ProviderHomeCard("Record $it", "Album", null, browseId = "MPREb_$it", kind = CatalogKind.Album) }

    private fun show(page: suspend (String?) -> Result<CatalogPage>) = compose.setContent {
        ArtistShelfGrid(route, 0.dp, 0, loadPage = { asked += it; page(it) }, onBack = {}, onOpen = {})
    }

    @Test fun aFirstAndASecondPageArriveWithoutClosingTheApp() {
        val first = CompletableDeferred<Result<CatalogPage>>(); val second = CompletableDeferred<Result<CatalogPage>>()
        show { if (it == null) first.await() else second.await() }
        compose.waitForIdle()
        first.complete(Result.success(CatalogPage(cards(1..40), next = "two")))
        compose.onNodeWithText("Record 1").assertIsDisplayed()
        compose.onNodeWithTag("artist_shelf_grid").performScrollToNode(hasText("Record 40"))
        compose.waitForIdle()
        // A record repeated on the next page is shown once.
        second.complete(Result.success(CatalogPage(cards(38..60))))
        compose.onNodeWithTag("artist_shelf_grid").performScrollToNode(hasText("Record 60"))
        compose.onNodeWithText("Record 60").assertIsDisplayed()
        assertEquals(listOf(null, "two"), asked)
    }

    @Test fun aPageTooShortToFillTheScreenLoadsTheNextByItself() {
        show { when (it) {
            null -> Result.success(CatalogPage(cards(1..2), next = "two"))
            "two" -> Result.success(CatalogPage(cards(3..4), next = "three"))
            else -> Result.success(CatalogPage(cards(5..6)))
        } }
        compose.waitForIdle()
        compose.onNodeWithText("Record 6").assertIsDisplayed()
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
        compose.onNodeWithText("offline").assertIsDisplayed()
        assertEquals("no retries by itself", listOf(null, "two"), asked)
        fail = false
        compose.onNodeWithTag("artist_shelf_retry").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Record 3").assertIsDisplayed()
        compose.onAllNodesWithText("Record 1").assertCountEquals(1)
    }
}
