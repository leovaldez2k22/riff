@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.PageState
import com.musicglass.data.Scopes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SeeAllStageTest {
    private fun findByTag(node: SemanticsNode, tag: String): SemanticsNode? {
        if (node.config.getOrNull(SemanticsProperties.TestTag) == tag) return node
        node.children.forEach { child -> findByTag(child, tag)?.let { return it } }
        return null
    }

    private fun collectText(node: SemanticsNode, out: MutableList<String>) {
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
        node.children.forEach { collectText(it, out) }
    }

    @Test
    fun inferSeeAllKindRespectsExplicitKindAndCardFallback() {
        val video = ProviderHomeCard("Clip", "Artist", videoId = "v1", artworkUrl = null, musicVideo = true)
        val song = ProviderHomeCard("Track", "Artist", videoId = "s1", artworkUrl = null, musicVideo = false)
        val album = ProviderHomeCard("Record", "Album", browseId = "MPREb_1", artworkUrl = null, kind = CatalogKind.Album)
        assertEquals(SeeAllKind.Songs, inferSeeAllKind("songs", listOf(album)))
        assertEquals(SeeAllKind.Videos, inferSeeAllKind("videos", listOf(album)))
        assertEquals(SeeAllKind.ArtistRecords, inferSeeAllKind("artist", listOf(album)))
        assertEquals(SeeAllKind.Videos, inferSeeAllKind(null, listOf(video)))
        assertEquals(SeeAllKind.Songs, inferSeeAllKind(null, listOf(song)))
        assertEquals(SeeAllKind.Albums, inferSeeAllKind(null, listOf(album)))
    }

    @Test
    fun albumsSeeAllRendersGridSortAndLoadingMore() {
        val commands = mutableListOf<DesktopCommand>()
        val entries = listOf(
            SeeAllEntry("a1", "Zebra Skies", "Album \u00b7 A", card = ProviderHomeCard("Zebra Skies", "Album \u00b7 A", browseId = "MPREb_z", artworkUrl = null, kind = CatalogKind.Album)),
            SeeAllEntry("a2", "Amber Lights", "Album \u00b7 B", card = ProviderHomeCard("Amber Lights", "Album \u00b7 B", browseId = "MPREb_a", artworkUrl = null, kind = CatalogKind.Album)),
        )
        val state = SeeAllScreenState(
            title = "Albums for you",
            source = "Home",
            kind = SeeAllKind.Albums,
            items = entries,
            totalCount = 42,
            hasMore = true,
            loadingMore = true,
        )
        val scene = ImageComposeScene(width = 1920, height = 1080, density = Density(1f)) {
            RiffTheme(true) {
                SeeAllStage(state, dispatch = { commands += it })
            }
        }
        try {
            repeat(4) { scene.render(it * 16_000_000L) }
            val root = scene.semanticsOwners.single().unmergedRootSemanticsNode
            val texts = mutableListOf<String>()
            collectText(root, texts)
            assertTrue(texts.any { it.contains("Albums for you") })
            assertTrue(texts.any { it.contains("From Home") && it.contains("42 albums") })
            assertNotNull(findByTag(root, "see_all_cover_grid"))
            assertNotNull(findByTag(root, "see_all_loading_more"))
            findByTag(root, "see_all_card:Amber Lights")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            assertTrue(commands.any { it is DesktopCommand.OpenAlbumDetail && it.albumId == "MPREb_a" })
        } finally {
            scene.close()
        }
    }

    @Test
    fun songsSeeAllDispatchesPlayAllAndShuffle() {
        val commands = mutableListOf<DesktopCommand>()
        val s1 = EmptyDesktopTrack.copy(id = "youtube:s1", title = "First Song", artist = "Artist A", album = "Album A", durationMs = 200_000L)
        val s2 = EmptyDesktopTrack.copy(id = "youtube:s2", title = "Second Song", artist = "Artist B", album = "Album B", durationMs = 210_000L)
        val state = SeeAllScreenState(
            title = "Listen again",
            source = "Home",
            kind = SeeAllKind.Songs,
            items = listOf(
                SeeAllEntry("s1", s1.title, s1.artist, s1.album, "3:20", s1.durationMs, song = s1),
                SeeAllEntry("s2", s2.title, s2.artist, s2.album, "3:30", s2.durationMs, song = s2),
            ),
            totalCount = 2,
            totalDurationText = "6 min",
        )
        val scene = ImageComposeScene(width = 1920, height = 1080, density = Density(1f)) {
            RiffTheme(true) {
                SeeAllStage(state, dispatch = { commands += it })
            }
        }
        try {
            repeat(4) { scene.render(it * 16_000_000L) }
            val root = scene.semanticsOwners.single().unmergedRootSemanticsNode
            assertNotNull(findByTag(root, "see_all_songs_cols"))
            findByTag(root, "see_all_play_all")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            assertTrue(commands.any { it is DesktopCommand.PlayCollection && it.tracks.size == 2 && it.startIndex == 0 })
            commands.clear()
            findByTag(root, "see_all_shuffle")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            assertTrue(commands.any { it is DesktopCommand.PlayCollection && it.tracks.size == 2 })
        } finally {
            scene.close()
        }
    }

    @Test
    fun artistSeeAllFiltersByKindAndSwitchesGridPostersDrift() {
        val entries = listOf(
            SeeAllEntry("r1", "Night Record", "Album \u00b7 10 songs", year = 2026, isSingleOrEp = false),
            SeeAllEntry("r2", "Short Single", "Single", year = 2025, isSingleOrEp = true),
        )
        val state = SeeAllScreenState(
            title = "Test Artist",
            source = "Albums, singles and EPs",
            kind = SeeAllKind.ArtistRecords,
            items = entries,
            totalCount = 2,
        )
        val scene = ImageComposeScene(width = 1920, height = 1080, density = Density(1f)) {
            RiffTheme(true) {
                SeeAllStage(state, dispatch = {})
            }
        }
        try {
            repeat(4) { scene.render(it * 16_000_000L) }
            var root = scene.semanticsOwners.single().unmergedRootSemanticsNode
            assertNotNull(findByTag(root, "see_all_year:2026"))
            assertNotNull(findByTag(root, "see_all_year:2025"))

            // Filter to Albums only.
            findByTag(root, "see_all_pill:albums")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            repeat(4) { scene.render((4 + it) * 16_000_000L) }
            root = scene.semanticsOwners.single().unmergedRootSemanticsNode
            assertNotNull(findByTag(root, "see_all_card:Night Record"))
            assertNull(findByTag(root, "see_all_card:Short Single"))

            // Switch to Posters, then Drift.
            findByTag(root, "see_all_view:posters")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            repeat(4) { scene.render((8 + it) * 16_000_000L) }
            root = scene.semanticsOwners.single().unmergedRootSemanticsNode
            assertNotNull(findByTag(root, "see_all_artist_posters"))

            findByTag(root, "see_all_view:drift")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            repeat(4) { scene.render((12 + it) * 16_000_000L) }
            root = scene.semanticsOwners.single().unmergedRootSemanticsNode
            assertNotNull(findByTag(root, "see_all_artist_drift"))
        } finally {
            scene.close()
        }
    }

    @Test
    fun hostBuilderMapsCatalogReadyPageToSeeAllState() {
        val card = ProviderHomeCard("Video Clip", "Artist \u00b7 1M views", videoId = "abc", artworkUrl = null, durationMs = 210_000L, musicVideo = true)
        val catalog = CatalogScreenState(
            title = "Videos",
            subtitle = "",
            artwork = null,
            sections = emptyList(),
            page = PageState.Ready(listOf(card), cursor = "next-1"),
            request = DesktopCommand.BrowseProvider("FEmusic_videos", accountScope = Scopes.GUEST),
        )
        val built = seeAllScreenStateFromHost(
            args = RouteArgs(shelfTitle = "Music videos", shelfSource = "Home", shelfKind = "videos", origin = RailSection.Home),
            catalog = catalog,
            account = AccountState.SignedOut,
            accountName = null,
            avatarKey = null,
            dispatch = {},
        )
        assertEquals("Music videos", built.title)
        assertEquals("Home", built.source)
        assertEquals(SeeAllKind.Videos, built.kind)
        assertEquals(1, built.items.size)
        assertEquals("3:30", built.items.single().durationLabel)
        assertTrue(built.hasMore)
    }
}
