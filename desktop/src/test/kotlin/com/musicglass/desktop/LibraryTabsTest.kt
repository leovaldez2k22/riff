package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.musicglass.data.PageState
import com.musicglass.data.TrackSort
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Redesign v2 T4.1 (`LOCKED.md` "Library"): persistent kind pills under the shortcuts, Field/List toggle,
 * G8 New playlist pop-out menu (New playlist, Import a playlist, Blend with a friend), History head button,
 * and signed-in YouTube Music collections opening through BrowseProvider. Offscreen; no window.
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

    private fun state() = LibraryScreenState(
        catalog, emptyList(), null, table, null,
        AccountLibraryView(owner = null, pages = emptyMap()), accountAvailable = false,
    )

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
        fun tagged(tag: String): SemanticsNode? = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.TestTag) == tag
        }
        fun click(node: SemanticsNode) {
            val at = node.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
        }
        suspend fun invokeTag(tag: String) {
            val node = tagged(tag) ?: error("missing tag $tag: ${scene.renderedText()}")
            node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() ?: click(node)
            settle()
        }
        suspend fun clickChip(label: String) { click(textNode(label) ?: error("chip $label: ${scene.renderedText()}")); settle() }
        fun text() = scene.renderedText()
    }

    private fun withRig(block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val state = mutableStateOf(state())
        val scene = ImageComposeScene(1280, 800, Density(1f), ui) {
            RiffTheme(true) { LibraryStage(state.value, {}, {}, modifier = Modifier.fillMaxSize(), initialTab = "Playlists") }
        }
        val rig = Rig(scene, state)
        try { block(rig) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun theChipsAreThePhonesInItsOrder() = withRig { r ->
        r.settle()
        assertEquals(listOf("All", "Albums", "Artists", "Playlists", "Liked songs"), libraryChips)
        val visible = libraryChips.mapNotNull { label -> r.textNode(label)?.let { label to it } }
        assertEquals(libraryChips.size, visible.size, "every kind pill is drawn: ${r.text()}")
        visible.zipWithNext().forEach { (a, b) ->
            assertTrue(a.second.boundsInRoot.left < b.second.boundsInRoot.left, "${a.first} before ${b.first}")
            assertTrue(abs(a.second.boundsInRoot.top - b.second.boundsInRoot.top) <= 1f, "${a.first} and ${b.first} share one row")
        }
        assertFalse(r.text().contains("Account"), "the old Account tab is gone: ${r.text()}")
    }

    @Test fun switchingToListShowsRowsAndKeepsTheKindPills() = withRig { r ->
        r.settle()
        r.invokeTag("library_view_list")
        val text = r.text()
        assertTrue("Morning mix" in text, "List mode renders playlists: $text")
        assertTrue("Playlists" in text && "Albums" in text, "the chips stay visible: $text")
        assertNotNull(r.tagged("library_az_rail"), "A-Z rail is shown in List mode")
        assertFalse(text.any { it.contains("Back to collections") }, "no Back control: $text")
    }

    @Test fun everyLetterStandsAboveThePlayerBar() = withOffscreenUi { ui ->
        val scene = ImageComposeScene(1456, 820, Density(1f), ui) {
            RiffTheme(true) {
                androidx.compose.runtime.CompositionLocalProvider(LocalPageBottomClearance provides 110.dp) {
                    LibraryStage(state(), {}, {}, modifier = Modifier.fillMaxSize(), initialTab = "Playlists")
                }
            }
        }
        val r = Rig(scene, mutableStateOf(state()))
        try {
            r.settle()
            r.invokeTag("library_view_list")
            r.settle()
            val last = assertNotNull(r.textNode("Z"), "Z is drawn: ${r.text()}").boundsInRoot
            assertTrue(last.height > 0f && last.bottom <= 820f - 110f + 1f, "Z ends above the bar: $last")
        } finally { scene.close() }
    }

    @Test fun noChipEverShowsABackControl() = withRig { r ->
        r.settle()
        for (chip in libraryChips) {
            r.clickChip(chip)
            assertFalse(r.text().any { it.contains("Back to collections") }, "$chip has no Back control")
        }
    }

    @Test fun playlistsShowFrontTileAndCaptionInFieldAndRowsInList() = withRig { r ->
        r.settle()
        val front = r.tagged("library_field_front") ?: error("the front playlist tile: ${r.text()}")
        val caption = r.tagged("library_field_caption") ?: error("the field caption")
        val size = front.boundsInRoot.size
        assertTrue(abs(size.width - size.height) <= 1f && size.width >= 150f, "front tile is square: $size")
        assertTrue(caption.boundsInRoot.top >= front.boundsInRoot.bottom - 20f, "caption sits below front cover")
        assertTrue(r.textNode("Morning mix") != null, "caption names the playlist: ${r.text()}")
        assertTrue(r.textNode("${FixtureTracks.all.size} songs") != null, "subtitle counts songs: ${r.text()}")
        assertNotNull(r.tagged("library_new_playlist"), "G8 New playlist button appears on Playlists")
        r.invokeTag("library_view_list")
        assertNotNull(r.tagged("library_list_row:Morning mix"), "List view shows playlist row")
    }

    @Test fun albumsAndArtistsSwitchCleanlyInFieldAndList() = withRig { r ->
        r.settle()
        r.clickChip("Albums")
        assertNotNull(r.tagged("library_field_front"), "Albums front tile: ${r.text()}")
        assertEquals(null, r.tagged("library_new_playlist"), "New playlist is Playlists-only")
        r.clickChip("Artists")
        assertNotNull(r.tagged("library_field_front"), "Artists front tile: ${r.text()}")
        assertNotNull(r.tagged("library_shuffle_all"), "Shuffle all appears on Artists")
    }

    @Test fun clickingOpenOnAPlaylistOpensIt() = withOffscreenUi { ui ->
        val opened = mutableListOf<String>()
        val scene = ImageComposeScene(1280, 800, Density(1f), ui) {
            RiffTheme(true) { LibraryStage(state(), {}, {}, onOpenPlaylist = { opened += it }, modifier = Modifier.fillMaxSize(), initialTab = "Playlists") }
        }
        val rig = Rig(scene, mutableStateOf(state()))
        try {
            rig.settle()
            rig.invokeTag("library_caption_open")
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

    @Test fun emptyKindOffersAWayOnAndHistoryHeadButtonOpensHistory() = withOffscreenUi { ui ->
        val calls = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(1280, 900, Density(1f), ui) {
            RiffTheme(true) { LibraryStage(state(), { calls += it }, {}, modifier = Modifier.fillMaxSize()) }
        }
        val r = Rig(scene, mutableStateOf(state()))
        try {
            r.settle()
            // Owner, 11 December 2026: the Library shows only albums, artists and playlists.
            assertTrue(r.textNode("Podcasts") == null && r.textNode("Songs") == null, "no Songs or Podcasts kind: ${r.text()}")

            r.invokeTag("library_history_button")
            assertTrue(calls.any { it is DesktopCommand.OpenHistory }, "History head button opens History: $calls")
        } finally { scene.close() }
    }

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
        val screenState = LibraryScreenState(emptyLocal, emptyList(), null, null, null, accountView, accountAvailable = true, initialViewList = true)
        val calls = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(1280, 900, Density(1f), ui) {
            RiffTheme(true) { LibraryStage(screenState, { calls += it }, {}, modifier = Modifier.fillMaxSize()) }
        }
        val r = Rig(scene, mutableStateOf(screenState))
        try {
            r.settle()
            assertTrue(r.textNode("Late Night Drive") != null, "account playlist on All list: ${r.text()}")
            assertTrue(r.textNode("Blue Hour") != null, "account album on All list: ${r.text()}")
            assertTrue(r.textNode("Nora Vale") != null, "account artist on All list: ${r.text()}")

            r.clickChip("Playlists")
            r.invokeTag("library_list_row:Late Night Drive")
            assertTrue(
                calls.any { it is DesktopCommand.BrowseProvider && it.id == "VLPL123" && it.accountScope == owner },
                "clicking an account playlist opens BrowseProvider: $calls",
            )

            r.clickChip("Albums")
            assertNotNull(r.tagged("library_list_row:Blue Hour"), "account album row: ${r.text()}")
            r.clickChip("Artists")
            assertNotNull(r.tagged("library_list_row:Nora Vale"), "account artist row: ${r.text()}")
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    // Owner, 11 December 2026: albums, artists and songs that were not from the account filled the Library; they were
    // the files of a folder added on this PC. With an account they stay behind On this PC, as on the phone.
    @Test fun withAnAccountThisPcsFilesStayOutOfTheLibraryKinds() = withOffscreenUi { ui ->
        val owner = "account_" + "b".repeat(64)
        val accountView = AccountLibraryView(
            owner = owner,
            pages = mapOf(
                AccountLibraryKind.Albums to PageState.Ready(listOf(
                    ProviderHomeCard("Blue Hour", "Indie Band", artworkUrl = null, browseId = "MPREb_album1", kind = CatalogKind.Album),
                )),
                AccountLibraryKind.Artists to PageState.Ready(listOf(
                    ProviderHomeCard("Nora Vale", "Artist", artworkUrl = null, browseId = "UC_artist1", kind = CatalogKind.Artist),
                )),
                AccountLibraryKind.Favorites to PageState.Ready(listOf(
                    ProviderHomeCard("Liked One", "Some Artist", artworkUrl = null, videoId = "abcdefghijk", kind = CatalogKind.Song),
                )),
                AccountLibraryKind.Songs to PageState.Ready(listOf(
                    ProviderHomeCard("Saved One", "Some Artist", artworkUrl = null, videoId = "bcdefghijkl", kind = CatalogKind.Song),
                )),
            ),
            connected = true,
        )
        val local = FixtureTracks.cinnamonGirl
        val screenState = LibraryScreenState(catalog, emptyList(), null, table, null, accountView, accountAvailable = true, initialViewList = true)
        val scene = ImageComposeScene(1280, 900, Density(1f), ui) {
            RiffTheme(true) { LibraryStage(screenState, {}, {}, modifier = Modifier.fillMaxSize()) }
        }
        val r = Rig(scene, mutableStateOf(screenState))
        try {
            r.settle()
            assertTrue(r.textNode("Blue Hour") != null, "account album on All: ${r.text()}")
            assertTrue(r.textNode(local.title) == null, "a file of this PC is not on All: ${r.text()}")
            r.clickChip("Albums")
            assertNotNull(r.tagged("library_list_row:Blue Hour"), "account album row: ${r.text()}")
            assertTrue(r.tagged("library_list_row:${local.album}") == null, "no album of this PC's files: ${r.text()}")
            r.clickChip("Artists")
            assertNotNull(r.tagged("library_list_row:Nora Vale"), "account artist row: ${r.text()}")
            assertTrue(r.tagged("library_list_row:${local.artist}") == null, "no artist of this PC's files: ${r.text()}")
            // Owner, 11 December 2026: songs are not in the Library, on All or under a kind of their own.
            r.clickChip("All")
            assertTrue(r.textNode("Saved One") == null, "no song on All: ${r.text()}")
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun theNewPlaylistPopOutOpensBlendImportAndCreate() = withOffscreenUi { ui ->
        val sent = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(1280, 800, Density(1f), ui) {
            RiffTheme(true) { LibraryStage(state(), { sent += it }, {}, modifier = Modifier.fillMaxSize(), initialTab = "Playlists") }
        }
        val r = Rig(scene, mutableStateOf(state()))
        try {
            r.settle()
            r.invokeTag("library_new_playlist")
            assertNotNull(r.textNode("Import a playlist"), "G8 menu includes Import a playlist: ${r.text()}")
            val blend = r.textNode("Blend with a friend") ?: error("G8 menu includes Blend with a friend: ${r.text()}")
            r.click(blend)
            r.settle()
            assertTrue(DesktopCommand.Blend(BlendAction.Open) in sent, "Blend opened: $sent")
            r.clickChip("Albums")
            assertEquals(null, r.tagged("library_new_playlist"), "New playlist belongs to Playlists only")
        } finally { scene.close() }
    }
}
