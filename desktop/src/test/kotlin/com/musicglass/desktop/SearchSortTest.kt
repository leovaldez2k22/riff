package com.musicglass.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Task 13.14 (D36b): Search results sort chip — Relevance vs Title (sorted by title, top result dropped). */
class SearchSortTest {
    private val topCard = ProviderHomeCard("Top Match", "Artist", null, videoId = "topvideo001")
    private val cards = listOf(
        ProviderHomeCard("Zebra Album", "Artist Z", null, browseId = "MPREz", kind = CatalogKind.Album),
        ProviderHomeCard("Alpha Album", "Artist A", null, browseId = "MPREa", kind = CatalogKind.Album),
        ProviderHomeCard("Mid Song", "Artist M", null, videoId = "midvideo001", kind = CatalogKind.Song),
    )
    private val songs = listOf(
        FixtureTracks.all.first().copy(id = "youtube:songz000001", title = "Zulu"),
        FixtureTracks.all.first().copy(id = "youtube:songa000001", title = "Aurora"),
        FixtureTracks.all.first().copy(id = "youtube:songm000001", title = "Meadow"),
    )

    @Test
    fun relevanceKeepsProviderOrderAndTopResultWhileTitleDropsTopAndSortsAlphabetically() {
        val relevance = sortSearchResults(SearchResultSort.Relevance, topCard, cards, songs)
        assertEquals(topCard, relevance.top)
        assertEquals(listOf("Zebra Album", "Alpha Album", "Mid Song"), relevance.cards.map { it.title })
        assertEquals(listOf("Zulu", "Aurora", "Meadow"), relevance.songs.map { it.title })

        val byTitle = sortSearchResults(SearchResultSort.Title, topCard, cards, songs)
        assertNull(byTitle.top, "Title sort must drop the top result card as Android does")
        assertEquals(listOf("Alpha Album", "Mid Song", "Zebra Album"), byTitle.cards.map { it.title })
        assertEquals(listOf("Aurora", "Meadow", "Zulu"), byTitle.songs.map { it.title })
    }

    @Test
    fun searchStageOffscreenSortChipTogglesBetweenRelevanceAndTitle(): Unit = withOffscreenUi { ui ->
        val state = SearchScreenState(
            query = "test",
            catalog = DesktopCatalog(),
            suggestions = SearchSuggestions(emptyList(), emptyList()),
            recent = emptyList(),
            status = null,
            top = topCard,
            cards = cards,
            matches = songs,
        )
        val scene = ImageComposeScene(1280, 800, Density(1f), ui) {
            RiffTheme(reducedMotion = true) { SearchStage(state, dispatch = {}, initialFilter = "Songs") }
        }
        try {
            suspend fun settle() { repeat(6) { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime()).close(); delay(10) } }
            fun allNodes(): List<SemanticsNode> {
                fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
                return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
            }
            settle()
            val before = scene.renderedText()
            assertTrue(before.contains("Sort: Relevance"), "Default sort chip must show Relevance; got $before")
            assertTrue(before.indexOf("Zulu") < before.indexOf("Aurora"), "Relevance order keeps provider order; got $before")

            val chip = assertNotNull(
                allNodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == "search_sort" },
                "search_sort chip must exist",
            )
            chip.config[SemanticsActions.OnClick].action?.invoke()
            settle()

            val after = scene.renderedText()
            assertTrue(after.contains("Sort: Title"), "Clicking sort chip must toggle to Title; got $after")
            assertTrue(after.indexOf("Aurora") < after.indexOf("Zulu"), "Title sort orders alphabetically; got $after")
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
