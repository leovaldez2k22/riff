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
 * Recovery R4.15 (vision 2.6): the colour page. The 9:7 split and its stacking, the over-cover order, Download only for
 * playlists, Rename/Delete only for own playlists, the search filter, album track numbers, and only the list scrolling.
 */
class CollectionPageTest {
    private val tracks = FixtureTracks.all.take(5)
    private val album = CollectionPageModel("album", "Norman Fucking Rockwell!", "Lana Del Rey", tracks,
        "", tracks[0].dominantColor, tracks.size.toLong(), ownPlaylist = false)
    private val playlist = CollectionPageModel("playlist", "Evening rotation", "", tracks,
        "A local playlist for the evening.", tracks[0].dominantColor, tracks.size.toLong(),
        ownPlaylist = true, playlistId = "pl-test")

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
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }
    }

    private fun withPage(model: CollectionPageModel, width: Int = 1440, height: Int = 900,
        search: String = "", block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val scene = ImageComposeScene(width, height, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null,
                    LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    CollectionPage(model, {}, {}, { _, _ -> }, modifier = Modifier.fillMaxSize(), initialSearch = search)
                }
            }
        }
        try { block(Rig(scene)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun theWidePageIsNineSeven() = withPage(playlist) { r ->
        r.settle()
        val cover = r.tagged("collection_cover") ?: error("the cover")
        val list = r.tagged("collection_list") ?: error("the list")
        assertTrue(abs(cover.boundsInRoot.width - 1440f * 9f / 16f) <= 2f, "the cover is 9/16: ${cover.boundsInRoot}")
        assertTrue(abs(list.boundsInRoot.width - 1440f * 7f / 16f) <= 2f, "the list is 7/16: ${list.boundsInRoot}")
    }

    @Test fun theNarrowPageStacks() = withPage(playlist, width = 960, height = 900) { r ->
        r.settle()
        val cover = r.tagged("collection_cover") ?: error("the cover")
        val list = r.tagged("collection_list") ?: error("the list")
        assertTrue(cover.boundsInRoot.bottom <= list.boundsInRoot.top + 1f,
            "the list sits under the cover: ${cover.boundsInRoot} / ${list.boundsInRoot}")
        assertTrue(cover.boundsInRoot.width >= 959f, "the cover spans the page")
    }

    /** Owner, 21 November 2026 (collection markup, change 3): the description is one line between details and buttons. */
    @Test fun theHeaderRunsTitleDetailsDescriptionAndButtons() = withPage(playlist) { r ->
        r.settle()
        val title = r.text("Evening rotation").firstOrNull() ?: error("the title")
        val details = r.text("Playlist \u00b7 ${tracks.size} songs \u00b7 ${formatDuration(tracks.sumOf { it.durationMs })}")
            .firstOrNull() ?: error("the details: ${r.scene.renderedText()}")
        val play = r.text("Play").firstOrNull() ?: error("the Play pill")
        val description = r.text("A local playlist for the evening.").firstOrNull() ?: error("the description")
        assertTrue(title.boundsInRoot.top < details.boundsInRoot.top && details.boundsInRoot.top < description.boundsInRoot.top &&
            description.boundsInRoot.top < play.boundsInRoot.top,
            "title, details, description, buttons: ${title.boundsInRoot} ${details.boundsInRoot} ${play.boundsInRoot} ${description.boundsInRoot}")
    }

    @Test fun downloadIsOnPlaylistsOnly() = withPage(playlist) { r ->
        r.settle()
        assertTrue(r.described("Download all songs") != null, "a playlist offers Download all songs")
    }

    @Test fun albumsDownloadToo() = withPage(album) { r ->
        r.settle()
        // Owner, 21 November 2026 (collection markup, change 2): one action row on both pages.
        assertTrue(r.described("Download all songs") != null, "an album downloads too")
        assertTrue(r.text("Lana Del Rey").isNotEmpty(), "the album shows its artist line")
    }

    @Test fun renameAndDeleteOnlyOnOwnPlaylists() = withPage(playlist) { r ->
        r.settle()
        r.click(r.described("More") ?: error("the More pill"))
        r.settle()
        assertTrue(r.text("Rename").isNotEmpty(), "own playlist offers Rename")
        assertTrue(r.text("Delete playlist").isNotEmpty(), "own playlist offers Delete")
    }

    @Test fun anAccountPlaylistHasNoRenameOrDelete() = withPage(playlist.copy(ownPlaylist = false)) { r ->
        r.settle()
        r.click(r.described("More") ?: error("the More pill"))
        r.settle()
        assertTrue(r.text("Rename").isEmpty(), "no Rename for a non-own playlist")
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
        assertTrue(before.top == after.top && before.left == after.left && before.width == after.width,
            "the cover stays put: $before -> $after")
    }

    @Test fun theButtonsSitAboveThePlayerBarWithPlayTheBiggest() = withPage(playlist) { r ->
        r.settle()
        val play = r.described("Play") ?: error("the Play pill")
        val shuffle = r.described("Shuffle") ?: error("Shuffle")
        val download = r.described("Download all songs") ?: error("Download all songs")
        val barTop = 900f - RiffPlayerBar.height.value
        assertTrue(download.boundsInRoot.bottom <= barTop, "Download all songs clears the player bar: ${download.boundsInRoot} / $barTop")
        assertTrue(play.boundsInRoot.width > shuffle.boundsInRoot.width * 3 && play.boundsInRoot.height >= shuffle.boundsInRoot.height,
            "Play is the biggest button, as on the phone: ${play.boundsInRoot} / ${shuffle.boundsInRoot}")
    }

    @Test fun yourOwnPlaylistHasNoSaveButAnAccountOneDoes() {
        withPage(playlist) { r -> r.settle(); assertTrue(r.described("Save") == null, "already saved on this PC") }
        withPage(playlist.copy(ownPlaylist = false)) { r -> r.settle(); assertTrue(r.described("Save") != null, "an account playlist can be saved") }
    }

    @Test fun theListHasAColumnHeaderAndNoRepeatedCount() = withPage(playlist) { r ->
        r.settle()
        assertTrue(r.tagged("collection_header") != null, "the column header")
        assertTrue(r.text("Album").isNotEmpty() && r.text("Time").isNotEmpty(), "a playlist's columns: ${r.scene.renderedText()}")
        assertTrue(r.text("${tracks.size} songs").isEmpty(), "the count is in the details only: ${r.scene.renderedText()}")
        assertTrue(r.scene.renderedText().none { it.contains("selected") }, "no '0 selected'")
        assertTrue(r.described("Search field") == null, "the search field opens from its icon")
        r.click(r.described("Search this playlist") ?: error("the search icon"))
        r.settle()
        assertTrue(r.described("Search field") != null, "the icon opens the field")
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
