@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Redesign v2 Album & Playlist split-cover page (`06-album.html`, `07-playlist.html`, `LOCKED.md` "Album" & "Playlist"):
 * 900 dp sticky left cover split at 1920 (proportional at 1440, stacked below 1100), over-cover title/artist/details/
 * Shuffle-Play-Save actions, Download all songs & always-visible search/sort on the right, Rename/Delete only on own
 * playlists, album track numbers, playlist columns, and only the list scrolling.
 */
class CollectionPageTest {
    private val tracks = FixtureTracks.all.take(5)
    private val album = CollectionPageModel(
        "album", "Norman Fucking Rockwell!", "Lana Del Rey", tracks,
        "Album notes.", tracks[0].dominantColor, tracks.size.toLong(), ownPlaylist = false,
    )
    private val playlist = CollectionPageModel(
        "playlist", "Evening rotation", "", tracks,
        "A local playlist for the evening.", tracks[0].dominantColor, tracks.size.toLong(),
        ownPlaylist = true, playlistId = "pl-test",
    )

    private class Rig(val scene: ImageComposeScene) {
        private var frame = 0L
        suspend fun settle(frames: Int = 30) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun tagged(tag: String) = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
        fun text(label: String) = nodes().filter {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
        }
        fun described(label: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.toString() == label }
        }
        fun click(node: SemanticsNode) {
            val action = node.config.getOrNull(SemanticsActions.OnClick)?.action
            if (action != null) {
                action.invoke()
            } else {
                scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center, buttons = PointerButtons(isPrimaryPressed = true))
                scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
            }
        }
    }

    private fun withPage(
        model: CollectionPageModel,
        width: Int = 1440,
        height: Int = 900,
        search: String = "",
        block: suspend (Rig) -> Unit,
    ) = withScene(width, height, { CollectionPage(model, {}, {}, { _, _ -> }, modifier = Modifier.fillMaxSize(), initialSearch = search) }, block)

    private fun withScene(width: Int, height: Int, page: @androidx.compose.runtime.Composable () -> Unit, block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val scene = ImageComposeScene(width, height, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(
                    LocalDesktopHost provides null,
                    LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                ) {
                    page()
                }
            }
        }
        try { block(Rig(scene)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun theWidePageIsSplitWith900CoverAt1920() = withPage(playlist, width = 1920, height = 1080) { r ->
        r.settle()
        val cover = r.tagged("collection_cover") ?: error("the cover")
        val list = r.tagged("collection_list") ?: error("the list")
        assertTrue(abs(cover.boundsInRoot.width - 900f) <= 2f, "the cover is 900 dp at 1920: ${cover.boundsInRoot}")
        assertTrue(list.boundsInRoot.left >= cover.boundsInRoot.right, "the list sits beside the cover: ${list.boundsInRoot}")
    }

    @Test fun theNarrowPageStacks() = withPage(playlist, width = 960, height = 900) { r ->
        r.settle()
        val cover = r.tagged("collection_cover") ?: error("the cover")
        val header = r.tagged("collection_tools") ?: error("the tools")
        assertTrue(
            cover.boundsInRoot.bottom <= header.boundsInRoot.top + 1f,
            "the list tools sit under the stacked cover: ${cover.boundsInRoot} / ${header.boundsInRoot}",
        )
        assertTrue(cover.boundsInRoot.width >= 959f, "the cover spans the page")
    }

    @Test fun theCoverRunsTitleDetailsAndButtonsWhileDescriptionSitsOnTheRight() = withPage(playlist) { r ->
        r.settle()
        val title = r.text("Evening rotation").firstOrNull() ?: error("the title")
        val play = r.tagged("collection_play") ?: error("the Play pill")
        val description = r.text("A local playlist for the evening.").firstOrNull() ?: error("the description")
        assertTrue(title.boundsInRoot.top < play.boundsInRoot.top, "title sits above Play")
        assertTrue(description.boundsInRoot.left > title.boundsInRoot.right * 0.5f, "description sits in the right pane")
    }

    @Test fun bothAlbumsAndPlaylistsOfferDownloadAllSongs() {
        withPage(playlist) { r ->
            r.settle()
            assertTrue(r.described("Download all songs") != null, "a playlist offers Download all songs")
        }
        withPage(album) { r ->
            r.settle()
            assertTrue(r.described("Download all songs") != null, "an album downloads too")
            assertTrue(r.text("Lana Del Rey").isNotEmpty(), "the album shows its artist line")
        }
    }

    @Test fun renameAndDeleteOnlyOnOwnPlaylists() = withPage(playlist) { r ->
        r.settle()
        r.click(r.tagged("collection_cover_more") ?: error("the More button"))
        r.settle()
        assertTrue(r.text("Rename playlist").isNotEmpty(), "own playlist offers Rename playlist")
        assertTrue(r.text("Delete playlist").isNotEmpty(), "own playlist offers Delete playlist")
    }

    @Test fun aPlaylistKeptForTheSignedInAccountIsAlsoOnesOwn() {
        val kept = PlaylistItem(playlistPresentationId("account_1", "pl"), "Night drive", "", tracks[0].dominantColor, tracks, tracks.indices.map { "e$it" }, scope = "account_1", storageId = "pl")
        withScene(1440, 900, { PlaylistDetailStage(kept, {}, Modifier.fillMaxSize()) }) { r ->
            r.settle()
            r.click(r.tagged("collection_cover_more") ?: error("the More button"))
            r.settle()
            assertTrue(r.text("Rename playlist").isNotEmpty() && r.text("Delete playlist").isNotEmpty(), "songs saved while signed in make such a playlist")
        }
    }

    @Test fun anAccountPlaylistHasNoRenameOrDelete() = withPage(playlist.copy(ownPlaylist = false)) { r ->
        r.settle()
        r.click(r.tagged("collection_cover_more") ?: error("the More button"))
        r.settle()
        assertTrue(r.text("Rename playlist").isEmpty(), "no Rename for a non-own playlist")
        assertTrue(r.text("Delete playlist").isEmpty(), "no Delete for a non-own playlist")
    }

    @Test fun searchFiltersTheRows() = withPage(playlist, search = "girl") { r ->
        r.settle()
        assertTrue(r.text("Cinnamon Girl").isNotEmpty(), "the matching row stays: ${r.scene.renderedText()}")
        assertTrue(r.text(tracks[1].title).isEmpty(), "a non-matching row is filtered: ${tracks[1].title}")
    }

    @Test fun albumsShowTrackNumbersInsteadOfArtwork() = withPage(album) { r ->
        r.settle()
        assertTrue(r.text("1").isNotEmpty(), "the first track number: ${r.scene.renderedText()}")
        assertTrue(r.text("2").isNotEmpty(), "the second track number")
    }

    @Test fun onlyTheListScrolls() = withPage(playlist, height = 600) { r ->
        r.settle()
        val cover = r.tagged("collection_cover") ?: error("the cover")
        val before = cover.boundsInRoot
        val list = r.tagged("collection_list") ?: error("the list")
        r.scene.sendPointerEvent(PointerEventType.Move, list.boundsInRoot.center)
        r.scene.sendPointerEvent(PointerEventType.Scroll, list.boundsInRoot.center, scrollDelta = Offset(0f, 300f))
        r.settle(20)
        val after = r.tagged("collection_cover")?.boundsInRoot ?: before
        assertTrue(
            before.top == after.top && before.left == after.left && before.width == after.width,
            "the cover stays put: $before -> $after",
        )
    }

    @Test fun theButtonsSitAboveThePlayerBarWithPlayTheBiggest() = withPage(playlist, width = 1920, height = 1080) { r ->
        r.settle()
        val play = r.tagged("collection_play") ?: error("the Play pill")
        val shuffle = r.tagged("collection_shuffle") ?: error("Shuffle")
        val barTop = 1080f - RiffPlayerBar.height.value
        assertTrue(play.boundsInRoot.bottom <= barTop, "Play clears the player bar: ${play.boundsInRoot} / $barTop")
        assertTrue(
            play.boundsInRoot.width > shuffle.boundsInRoot.width * 3 && play.boundsInRoot.height >= shuffle.boundsInRoot.height,
            "Play is the biggest button, as on the phone: ${play.boundsInRoot} / ${shuffle.boundsInRoot}",
        )
    }

    @Test fun playlistShowsColumnsSearchFieldAndSortChip() = withPage(playlist) { r ->
        r.settle()
        assertTrue(r.tagged("collection_header") != null, "the column header")
        assertTrue(r.text("ALBUM").isNotEmpty() && r.text("TIME").isNotEmpty(), "a playlist's columns: ${r.scene.renderedText()}")
        assertTrue(r.described("Search field") != null, "the search field is visible")
        assertTrue(r.tagged("collection_sort") != null, "the sort chip is visible")
    }

    @Test fun moreByArtistListsTheArtistsOtherAlbums() {
        val songs = FixtureTracks.all.take(3).mapIndexed { i, t -> t.copy(id = "m$i", artist = "Same", album = "Album $i") }
        val catalog = DesktopCatalog(songs, songs, emptyList())
        val first = catalog.albums.first()
        val more = moreByArtist(catalog, "Same", first.id, first.title)
        assertEquals(catalog.albums.size - 1, more.size, "every other album by the artist: $more")
        assertTrue(moreByArtist(catalog, "", first.id, first.title).isEmpty())
    }
}
