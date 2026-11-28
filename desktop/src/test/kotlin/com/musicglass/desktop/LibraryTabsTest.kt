package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.PageState
import com.musicglass.data.TrackSort
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Recovery R4.14: Library's persistent chip row under the page title. The chips are the phone's, not the old tabs, and
 * switching one never drills down or shows Back. Offscreen; no window, provider or account.
 */
class LibraryTabsTest {
    private val playlists = listOf(PlaylistItem("pl-one", "Morning mix", "A local playlist", RiffColors.pink, FixtureTracks.all))
    private val catalog = DesktopCatalog(FixtureTracks.all, emptyList(), playlists)

    private val table = object : LibraryPageSource {
        override val revisions = MutableStateFlow(0L)
        override fun identities(sort: TrackSort, descending: Boolean) = FixtureTracks.all.map { it.id }
        override fun page(sort: TrackSort, descending: Boolean, offset: Int, limit: Int) =
            FixtureTracks.all.drop(offset).take(limit).map { LibraryTableRecord(it, 0L) }
        override fun tracks(ids: List<String>) = FixtureTracks.all.filter { it.id in ids }
    }

    private fun state() = LibraryScreenState(catalog, emptyList(), null, table, null,
        AccountLibraryView(owner = null, pages = emptyMap()), accountAvailable = false)

    private class Rig(val scene: ImageComposeScene, val state: MutableState<LibraryScreenState>) {
        private var frame = 0L
        suspend fun settle() { repeat(14) { Snapshot.sendApplyNotifications(); scene.render(++frame * 16_666_667).close(); delay(5) } }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun textNode(value: String): SemanticsNode? = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == value }
        }
        fun click(node: SemanticsNode) {
            val at = node.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
        }
        suspend fun clickChip(label: String) { click(textNode(label) ?: error("chip $label: ${scene.renderedText()}")); settle() }
        fun text() = scene.renderedText()
    }

    private fun withRig(block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val state = mutableStateOf(state())
        val scene = ImageComposeScene(1200, 800, Density(1f), ui) {
            // Owner, 21 November 2026: Library opens on All; these tile checks open the Playlists tab themselves.
            RiffTheme(true) { LibraryStage(state.value, {}, {}, modifier = Modifier.fillMaxSize(), initialTab = "Playlists") }
        }
        val rig = Rig(scene, state)
        try { block(rig) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun theChipsAreThePhonesInItsOrder() = withRig { r ->
        r.settle()
        assertEquals(libraryChips, listOf("All", "Songs", "Liked songs", "Playlists", "Albums", "Artists", "Podcasts", "History"))
        val visible = libraryChips.mapNotNull { label -> r.textNode(label)?.let { label to it } }
        assertTrue(visible.size >= 6, "the chips are drawn: ${r.text()}")
        visible.zipWithNext().forEach { (a, b) ->
            assertTrue(a.second.boundsInRoot.left < b.second.boundsInRoot.left, "${a.first} before ${b.first}")
            assertTrue(abs(a.second.boundsInRoot.top - b.second.boundsInRoot.top) <= 1f, "${a.first} and ${b.first} share one row")
        }
        assertFalse(r.text().contains("Account"), "the old Account tab is gone: ${r.text()}")
    }

    @Test fun choosingSongsShowsTheTableAndTheChipsStay() = withRig { r ->
        r.settle()
        r.clickChip("Songs")
        val text = r.text()
        assertTrue(text.any { "songs" in it }, "the Songs table is shown: $text")
        assertTrue("Playlists" in text && "Liked songs" in text, "the chips stay visible: $text")
        assertFalse(text.any { it.contains("Back to collections") }, "no Back control: $text")
    }

    @Test fun noChipEverShowsABackControl() = withRig { r ->
        r.settle()
        for (chip in listOf("Songs", "Liked songs", "Playlists", "Albums", "Artists", "Podcasts", "History", "All")) {
            r.clickChip(chip)
            assertFalse(r.text().any { it.contains("Back to collections") }, "$chip has no Back control")
        }
    }

    private fun Rig.tagged(tag: String) = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }

    // Owner review, 19 November: the collection tabs are Home-style tiles, artists round, and New playlist is gone.
    @Test fun playlistsAreSquareTilesWithTheNameBelow() = withRig { r ->
        r.settle()
        val art = r.tagged("library_tile_square:Morning mix") ?: error("the playlist tile: ${r.text()}")
        val name = r.textNode("Morning mix") ?: error("the playlist name")
        val size = art.boundsInRoot.size
        assertTrue(abs(size.width - size.height) <= 1f && size.width >= 159f, "a square of at least 160 dp (owner, 22 November 2026): $size")
        assertTrue(name.boundsInRoot.top >= art.boundsInRoot.bottom, "the name sits under the cover")
        assertTrue(r.textNode("${FixtureTracks.all.size} songs") != null, "the grey line counts the songs: ${r.text()}")
        assertFalse(r.text().any { it == "Total length" }, "no table header: ${r.text()}")
        assertTrue(r.textNode("New playlist") == null, "New playlist lives only in the sidebar: ${r.text()}")
    }

    @Test fun albumsAreSquareAndArtistsRound() = withRig { r ->
        r.settle()
        r.clickChip("Albums")
        assertTrue(r.nodes().any { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("library_tile_square:") == true },
            "album tiles: ${r.text()}")
        r.clickChip("Artists")
        val round = r.nodes().filter { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("library_tile_round:") == true }
        assertTrue(round.isNotEmpty(), "round artist tiles: ${r.text()}")
        assertFalse(r.nodes().any { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("library_tile_square:") == true },
            "no square tiles on Artists")
    }

    @Test fun clickingATileOpensIt() = withOffscreenUi { ui ->
        val opened = mutableListOf<String>()
        val scene = ImageComposeScene(1200, 800, Density(1f), ui) {
            RiffTheme(true) { LibraryStage(state(), {}, {}, onOpenPlaylist = { opened += it }, modifier = Modifier.fillMaxSize(), initialTab = "Playlists") }
        }
        val rig = Rig(scene, mutableStateOf(state()))
        try {
            rig.settle()
            rig.click(rig.tagged("library_tile_square:Morning mix") ?: error("the tile"))
            rig.settle()
            assertEquals(listOf("pl-one"), opened)
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun theChipRowScrollsRatherThanWrappingAtNineHundredPixels() = withOffscreenUi { ui ->
        val screen = mutableStateOf(state())
        val scene = ImageComposeScene(900, 700, Density(1f), ui) {
            RiffTheme(true) { LibraryStage(screen.value, {}, {}, modifier = Modifier.fillMaxSize()) }
        }
        val rig = Rig(scene, screen)
        try {
            rig.settle()
            val tops = libraryChips.mapNotNull { rig.textNode(it)?.boundsInRoot?.top }.distinct()
            assertTrue(tops.size <= 1, "the chips stay on one row: $tops")
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    /** Owner, 21 November 2026 (Library markup): All is shelves plus the first songs; empty tabs lead somewhere. */
    @Test fun allShowsShelvesAndTheFirstSongsAndEmptyTabsOfferAWayOn() = withOffscreenUi { ui ->
        val calls = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(1200, 1600, Density(1f), ui) {
            RiffTheme(true) { LibraryStage(state(), { calls += it }, {}, modifier = Modifier.fillMaxSize()) }
        }
        val r = Rig(scene, mutableStateOf(state()))
        try {
            r.settle()
            assertTrue(r.textNode("Playlists") != null && r.textNode("Morning mix") != null, "the Playlists shelf: ${r.text()}")
            assertTrue(r.textNode("Your YouTube Music collection") == null, "no subtitle")
            assertTrue(r.textNode("Song") == null, "no Type pill on every row: ${r.text()}")
            val more = FixtureTracks.all.size > LIBRARY_ALL_SONGS
            if (more) assertTrue(r.textNode("See all ${FixtureTracks.all.size} songs") != null, "the way on to Songs: ${r.text()}")
            r.clickChip("History")
            val button = r.textNode("Open Encore") ?: error("the History card's button: ${r.text()}")
            assertTrue(r.textNode("No history here yet") != null)
            r.click(button); r.settle()
            assertTrue(calls.any { it is DesktopCommand.SetRoute && it.route == WorkspaceRoute.Encore }, "$calls")
        } finally { scene.close() }
    }

    /** Owner, 23 November 2026: signed-in account playlists, albums and artists show in Library (All and tabs), not just the sidebar. */
    @Test fun accountPlaylistsAlbumsAndArtistsShowInLibraryAndOpenThroughProvider() = withOffscreenUi { ui ->
        val owner = "account_" + "a".repeat(64)
        val accountView = AccountLibraryView(
            owner = owner,
            pages = mapOf(
                AccountLibraryKind.Playlists to PageState.Ready(listOf(
                    ProviderHomeCard("Late Night Drive", "YouTube Music", artworkUrl = null, browseId = "VLPL123", kind = CatalogKind.Playlist),
                )),
                AccountLibraryKind.Albums to PageState.Ready(listOf(
                    ProviderHomeCard("Blue Hour", "Indie Band", artworkUrl = null, browseId = "MPREb_album1", kind = CatalogKind.Album),
                )),
                AccountLibraryKind.Artists to PageState.Ready(listOf(
                    ProviderHomeCard("Nora Vale", "Artist", artworkUrl = null, browseId = "UC_artist1", kind = CatalogKind.Artist),
                )),
            ),
            connected = true,
        )
        val emptyLocal = DesktopCatalog(emptyList(), emptyList(), emptyList())
        val screenState = LibraryScreenState(emptyLocal, emptyList(), null, null, null, accountView, accountAvailable = true)
        val calls = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(1200, 900, Density(1f), ui) {
            RiffTheme(true) { LibraryStage(screenState, { calls += it }, {}, modifier = Modifier.fillMaxSize()) }
        }
        val r = Rig(scene, mutableStateOf(screenState))
        try {
            r.settle()
            assertTrue(r.textNode("Late Night Drive") != null, "account playlist on All: ${r.text()}")
            assertTrue(r.textNode("Blue Hour") != null, "account album on All: ${r.text()}")
            assertTrue(r.textNode("Nora Vale") != null, "account artist on All: ${r.text()}")

            r.clickChip("Playlists")
            val plTile = r.tagged("library_tile_square:Late Night Drive") ?: error("account playlist tile: ${r.text()}")
            r.click(plTile); r.settle()
            assertTrue(
                calls.any { it is DesktopCommand.BrowseProvider && it.id == "VLPL123" && it.accountScope == owner },
                "clicking an account playlist opens BrowseProvider: $calls",
            )

            r.clickChip("Albums")
            assertTrue(r.tagged("library_tile_square:Blue Hour") != null, "account album tile: ${r.text()}")
            r.clickChip("Artists")
            assertTrue(r.tagged("library_tile_round:Nora Vale") != null, "account artist round tile: ${r.text()}")
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    /** Owner, 27 November 2026: Blend with a friend is on the Playlists tab again, as on the phone. */
    @Test fun thePlaylistsTabOpensBlendWithAFriend() = withOffscreenUi { ui ->
        val sent = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(1200, 800, Density(1f), ui) {
            RiffTheme(true) { LibraryStage(state(), { sent += it }, {}, modifier = Modifier.fillMaxSize(), initialTab = "Playlists") }
        }
        val r = Rig(scene, mutableStateOf(state()))
        try {
            r.settle()
            r.click(r.textNode("Blend with a friend") ?: error("no Blend button: ${r.text()}"))
            r.settle()
            assertTrue(DesktopCommand.Blend(BlendAction.Open) in sent, "Blend opened: $sent")
            r.clickChip("Albums")
            assertEquals(null, r.textNode("Blend with a friend"), "the button belongs to Playlists only")
        } finally { scene.close() }
    }
}
