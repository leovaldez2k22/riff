@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.Color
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
import kotlin.test.assertTrue

class BrowseStageTest {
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
    fun moodBrowseRendersHeroFanPillsAndPlayMix() {
        val commands = mutableListOf<DesktopCommand>()
        val s1 = EmptyDesktopTrack.copy(id = "youtube:m1", title = "Quiet Track", artist = "Calm Artist", durationMs = 240_000L)
        val state = BrowseScreenState(
            title = "Chill",
            isGenre = false,
            tagline = "Playlists, songs and new music to slow down to",
            tone = Color(0xFF1F5A63),
            fanArtworkUrls = listOf("mem:1", "mem:2", "mem:3"),
            subKinds = listOf(BrowseSubKind("All"), BrowseSubKind("Lo-fi", browseId = "FEmusic_lofi")),
            shelves = listOf(
                BrowseShelf.Covers(
                    id = "s-feat",
                    title = "Featured playlists",
                    items = listOf(BrowseCardItem("c1", "Chill Hits", "Soft songs", card = ProviderHomeCard("Chill Hits", "Soft songs", browseId = "VL_chill", artworkUrl = null, kind = CatalogKind.Playlist))),
                    seeAllBrowseId = "FEmusic_chill_all",
                ),
                BrowseShelf.Songs(
                    id = "s-songs",
                    title = "Songs for the mood",
                    items = listOf(BrowseSongItem("b1", s1.title, s1.artist, "4:00", s1.durationMs, song = s1)),
                ),
            ),
        )
        val scene = ImageComposeScene(width = 1920, height = 1080, density = Density(1f)) {
            RiffTheme(true) {
                BrowseStage(state, dispatch = { commands += it })
            }
        }
        try {
            repeat(4) { scene.render(it * 16_000_000L) }
            val root = scene.semanticsOwners.single().unmergedRootSemanticsNode
            val texts = mutableListOf<String>()
            collectText(root, texts)
            assertTrue(texts.contains("MOOD"))
            assertTrue(texts.contains("Chill"))
            assertNotNull(findByTag(root, "browse_fan"))
            assertNotNull(findByTag(root, "browse_pills"))

            findByTag(root, "browse_play_mix")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            assertTrue(commands.any { it is DesktopCommand.PlayCollection && it.tracks.single().id == s1.id })

            commands.clear()
            findByTag(root, "browse_see_all:Featured playlists")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            assertTrue(commands.any { it is DesktopCommand.OpenSeeAll && it.browseId == "FEmusic_chill_all" })

            commands.clear()
            findByTag(root, "browse_pill:Lo-fi")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            assertTrue(commands.any { it is DesktopCommand.OpenBrowse && it.browseId == "FEmusic_lofi" })
        } finally {
            scene.close()
        }
    }

    @Test
    fun genreBrowseRendersDecadesAndArtists() {
        val commands = mutableListOf<DesktopCommand>()
        val state = BrowseScreenState(
            title = "Hip-hop",
            isGenre = true,
            tagline = "The essentials, the new ones and the voices to know",
            tone = Color(0xFF6B4F1C),
            shelves = listOf(
                BrowseShelf.Decades(
                    id = "decades",
                    title = "Through the decades",
                    items = listOf(BrowseDecadeItem("90s", "The golden years", browseId = "FEmusic_90s")),
                ),
            ),
        )
        val scene = ImageComposeScene(width = 1920, height = 1080, density = Density(1f)) {
            RiffTheme(true) {
                BrowseStage(state, dispatch = { commands += it })
            }
        }
        try {
            repeat(4) { scene.render(it * 16_000_000L) }
            val root = scene.semanticsOwners.single().unmergedRootSemanticsNode
            val texts = mutableListOf<String>()
            collectText(root, texts)
            assertTrue(texts.contains("GENRE"))
            assertTrue(texts.contains("90s"))
            findByTag(root, "browse_decade:90s")?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            assertTrue(commands.any { it is DesktopCommand.OpenSeeAll && it.browseId == "FEmusic_90s" })
        } finally {
            scene.close()
        }
    }

    @Test
    fun hostBuilderMapsCatalogSectionsAndTileTone() {
        val section = ProviderHomeSection(
            title = "Featured playlists",
            cards = listOf(ProviderHomeCard("Mix 1", "Line", browseId = "VL_1", artworkUrl = "https://img/1", kind = CatalogKind.Playlist)),
        )
        val catalog = CatalogScreenState(
            title = "Focus",
            subtitle = "Music to concentrate",
            artwork = null,
            sections = listOf(section),
            page = PageState.Ready(emptyList()),
            request = DesktopCommand.BrowseProvider("FEmusic_focus", accountScope = Scopes.GUEST),
        )
        val built = browseScreenStateFromHost(
            args = RouteArgs(browseId = "FEmusic_focus", browseTitle = "Focus", browseKind = "mood", toneArgb = 0xFF1F5A63L),
            catalog = catalog,
            dispatch = {},
        )
        assertEquals("Focus", built.title)
        assertEquals(Color(0xFF1F5A63), built.tone)
        assertEquals(listOf("https://img/1"), built.fanArtworkUrls)
        assertEquals(1, built.shelves.size)
    }
}
