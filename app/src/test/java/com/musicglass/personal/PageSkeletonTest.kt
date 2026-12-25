package com.musicglass.personal

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What stands in for a page while it loads is as high as what comes, at every size of text, and says once that it loads. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h873dp", application = Application::class)
class PageSkeletonTest {
    @get:Rule val compose = createComposeRule()
    private val song = ProviderHomeCard("One name", "Song • Somebody • 3:10", null, videoId = "fixture0001")
    private val record = ProviderHomeCard("A record", "Album • Somebody", null, browseId = "MPREb_fixture01")

    /** [bones] beside [real], each with the text [scale] times as large. */
    private fun same(scale: Float, bones: @Composable () -> Unit, real: @Composable () -> Unit) {
        compose.setContent { CompositionLocalProvider(LocalMotionPolicy provides MotionPolicy(reduced = true, scale = 0f), LocalDensity provides Density(LocalDensity.current.density, scale)) {
            Column { Box(Modifier.width(393.dp).testTag("bones")) { bones() }; Box(Modifier.width(393.dp).testTag("real")) { real() } } } }
        val high = { tag: String -> compose.onNodeWithTag(tag).fetchSemanticsNode().size.height.toFloat() }
        assertEquals("$scale", high("real"), high("bones"), 3f)
    }
    private fun songs(scale: Float) = same(scale, { PageBones("") { Songs(3) } }) { Column { repeat(3) { SearchSongRow(song, song.title, "Somebody", false, false, false, onArtist = { _, _ -> }) {} } } }
    @Test fun songsAreAsHighAsTheirPlaces() = songs(1f)
    @Test fun andWithLargeText() = songs(1.6f)
    @Test fun soAreHomesSongs() = same(1.3f, { PageBones("") { Songs(4, artists = false) } }) { Column { repeat(4) { SearchSongRow(song, song.title, "Somebody", false, false, false) {} } } }
    @Test fun soAreTiles() = same(1.3f, { PageBones("") { Tile(Modifier.width(RiffSearch.tile)) } }) { SearchTile(record, false, Modifier.width(RiffSearch.tile)) {} }
    @Test fun soIsAShelfsHeading() = same(1.3f, { PageBones("") { Heading() } }) { PageHeading("Songs") }
    @Test fun soAreARecordsSongs() = same(1f, { RecordSongsSkeleton(2) }) { Column { repeat(2) { RecordSong(it + 1, song.copy(durationMs = 190_000), null, false) {} } } }
    @Test fun soAreThePlainRows() = same(1f, { ListSkeleton("", rows = 1) }) { CatalogCardRow(song) {} }

    private fun page(content: @Composable () -> Unit) = compose.setContent { CompositionLocalProvider(LocalMotionPolicy provides MotionPolicy(reduced = true, scale = 0f)) { Box(Modifier.fillMaxSize()) { content() } } }
    private fun saidOnce(label: String) = compose.onAllNodesWithContentDescription(label).assertCountEquals(1)

    @Test fun anAlbumsNameAndTheWayBackStandThereAlready() {
        var back = 0; page { CatalogSkeleton("MPREb_fixture01", "A record", 80.dp) { back++ } }
        compose.onNodeWithText("A record").assertIsDisplayed(); compose.onNodeWithTag("back").performClick(); assertEquals(1, back); saidOnce("Loading")
    }
    @Test fun aPlaylistToo() { page { CatalogSkeleton("VLfixture", "A list", 80.dp) {} }; compose.onNodeWithText("A list").assertIsDisplayed(); saidOnce("Loading") }
    @Test fun anArtistToo() { page { CatalogSkeleton("UCfixture", "Somebody", 80.dp) {} }; compose.onNodeWithText("Somebody").assertIsDisplayed(); saidOnce("Loading") }
    @Test fun searchHasTheBestMatchOverTheRest() {
        page { Column { SearchSkeleton("", large = true, beside = false, 24.dp, 353.dp) } }
        assertTrue(compose.onNodeWithTag("list_skeleton").fetchSemanticsNode().size.height > 393); saidOnce("Searching")
    }
    @Test fun floatingCoversAWallAndAShowDrawToo() {
        page { Box(Modifier.fillMaxSize()) { FieldSkeleton("Coming", 180.dp, 80.dp, round = true); WallSkeleton(120.dp, false, 393.dp); StageSkeleton(); ShowSkeleton() } }
        compose.onAllNodesWithTag("podcast_loading").assertCountEquals(1); saidOnce("Coming")
    }
    @Test fun theRestSayOnceWhatLoads() {
        page { Column { LyricsHitsSkeleton(); HistorySkeleton(); OwnFilesSkeleton(); DownloadsSkeleton(); LibrarySkeleton(false); VideoRowsSkeleton(); EncoreDetailSkeleton() } }
        compose.onAllNodesWithTag("list_skeleton").assertCountEquals(7)
    }
}
