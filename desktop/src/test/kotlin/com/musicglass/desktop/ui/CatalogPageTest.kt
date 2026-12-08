@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Recovery R4.13 (vision 2.3, 2.4): Podcasts and Radio share CatalogPage - title, subtitle, chips, shelves, end link.
 * Radio's live tiles carry the LIVE badge; Podcasts' chip wording and end link are the phone's.
 */
class CatalogPageTest {
    private val podcast = ProviderHomeCard("The Daily", "Show", null, browseId = "UC-pod", kind = CatalogKind.Podcast)
    private val episode = ProviderHomeCard("An episode", "The Daily", null, videoId = "pod-ep", kind = CatalogKind.Episode)
    private val live = ProviderHomeCard("Lofi Girl", "Live", null, videoId = "live-1", kind = CatalogKind.Live)
    private val video = ProviderHomeCard("A video", "Artist", null, videoId = "vid-1", kind = CatalogKind.Song)

    private class Rig(val scene: ImageComposeScene, val calls: MutableList<DesktopCommand>) {
        private var frame = 0L
        suspend fun settle(frames: Int = 24) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun text(label: String) = nodes().filter {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == label }
        }
        fun tagged(tag: String) = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
        fun click(node: SemanticsNode) {
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }
    }

    private fun compose(title: String, subtitle: String, chips: List<String>, selected: Int,
        feed: PageState<ProviderHomeSection>, endLink: String = "End link",
        onChip: (Int) -> Unit = {}, onEnd: () -> Unit = {}, block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val calls = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(1200, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                    LocalArtworkRepository provides null) {
                    CatalogPage(title, subtitle, chips, selected, onChip, feed,
                        { command -> calls += command }, DesktopCommand.LoadPublicFeed(true, chips.firstOrNull() ?: "Featured"),
                        endLink, onEnd)
                }
            }
        }
        try { block(Rig(scene, calls)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun podcastsShowThePhonesChipsSubtitleAndEndLink() = compose("Podcasts", "Shows and episodes for you",
        podcastChips, 0, PageState.Ready(listOf(ProviderHomeSection("Shows for you", listOf(podcast)))),
        endLink = "Find a podcast") { r ->
        r.settle()
        assertTrue(r.text("Shows and episodes for you").isEmpty(), "the subtitle repeated the title (markup, change 1)")
        val positions = podcastChips.map { label ->
            label to (r.text(label).firstOrNull() ?: error("missing chip $label: ${r.scene.renderedText()}"))
        }
        positions.zipWithNext().forEach { (a, b) ->
            assertTrue(a.second.boundsInRoot.left < b.second.boundsInRoot.left, "${a.first} before ${b.first}")
        }
        assertTrue(r.text("The Daily").isNotEmpty(), "the shelf's tile")
        assertTrue(r.text("Find a podcast").isNotEmpty(), "the end link")
    }

    @Test fun radioChipsAreFeaturedAllThenTheCatalogsOrder() = compose("Radio", "Live now on YouTube",
        radioCategories, 0, PageState.Empty) { r ->
        r.settle()
        assertTrue(r.text("Live now on YouTube").isEmpty(), "no subtitle")
        assertTrue(r.text("No items yet").isNotEmpty(), "the empty card: ${r.scene.renderedText()}")
        assertEquals(listOf("Featured", "All"), radioCategories.take(2))
        val positions = radioCategories.map { label ->
            label to (r.text(label).firstOrNull() ?: error("missing chip $label"))
        }
        // Chips past the viewport are clipped to zero bounds; the visible ones still run in order.
        val visible = positions.filter { it.second.boundsInRoot.width > 0f }
        visible.zipWithNext().forEach { (a, b) ->
            assertTrue(a.second.boundsInRoot.left < b.second.boundsInRoot.left,
                "${a.first} runs before ${b.first}: ${a.second.boundsInRoot} / ${b.second.boundsInRoot}")
        }
    }

    @Test fun liveTilesCarryTheBadgeAndOthersDoNot() = compose("Radio", "Live now on YouTube", radioCategories, 0,
        PageState.Ready(listOf(ProviderHomeSection("Live now", listOf(live, video))))) { r ->
        r.settle()
        assertTrue(r.tagged("live_badge:Lofi Girl") != null, "the live station has its badge: ${r.scene.renderedText()}")
        assertTrue(r.tagged("live_badge:A video") == null, "a normal video has none")
        assertTrue(r.text("LIVE").isNotEmpty(), "the badge reads LIVE")
    }

    @Test fun thePodcastEndLinkOpensSearchForPodcasts() = withOffscreenUi { ui ->
        val calls = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(1200, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                    LocalArtworkRepository provides null) {
                    PodcastsStage(PageState.Ready(listOf(ProviderHomeSection("Shows", listOf(podcast)))),
                        { command -> calls += command })
                }
            }
        }
        try {
            val rig = Rig(scene, calls)
            rig.settle()
            val link = rig.text("Find a podcast").firstOrNull() ?: error("the end link: ${scene.renderedText()}")
            rig.click(link)
            rig.settle()
            assertTrue(calls.any { it is DesktopCommand.SetRoute && it.route == WorkspaceRoute.Search },
                "the link opens Search: $calls")
            assertTrue(calls.any { it is DesktopCommand.SubmitSearch && it.query == "podcasts" },
                "and searches for podcasts: $calls")
        } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    /** Owner, 21 November 2026 (Podcasts and Radio markup): episodes as rows, Radio's On air card, and the empty wording. */
    @Test fun episodeShelvesShowAsRowsInTwoColumns() = compose("Podcasts", "", podcastChips, 0,
        PageState.Ready(listOf(ProviderHomeSection("Latest episodes", (1..6).map { episode.copy(title = "Ep $it", videoId = "ep-$it") })))) { r ->
        r.settle()
        assertEquals(2, r.nodes().count { it.config.getOrNull(SemanticsProperties.TestTag) == "episode_column" })
        assertTrue(r.tagged("pick:Ep 1") != null, "an episode row")
        assertTrue(r.tagged("tile:Ep 1") == null, "not a square tile")
        assertTrue(isEpisodeShelf(listOf(episode, episode, podcast)))
        assertTrue(!isEpisodeShelf(listOf(podcast, episode)))
    }

    @Test fun theEmptyCardNamesTheCategory() {
        val empty = CatalogEmpty("shows", "Search podcasts")
        assertEquals("No shows yet", empty.heading(null))
        assertEquals("No shows in Tech yet", empty.heading("Tech"))
    }

    @Test fun radioOpensOnTheFirstLiveStation() = withOffscreenUi { ui ->
        val scene = ImageComposeScene(1400, 1400, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full),
                    LocalArtworkRepository provides null) {
                    RadioStage(PageState.Ready(listOf(ProviderHomeSection("Live now", listOf(video, live, live.copy(title = "Jazz", videoId = "live-2"))))),
                        "Featured", {})
                }
            }
        }
        try {
            val rig = Rig(scene, mutableListOf())
            rig.settle()
            assertTrue(rig.tagged("radio_building") != null, "the Radio building: ${scene.renderedText()}")
            assertTrue(rig.tagged("radio_window_hero") != null, "the featured 2x2 live window: ${scene.renderedText()}")
            assertEquals(
                1,
                rig.nodes().count {
                    it.config.getOrNull(SemanticsProperties.TestTag) == "radio_window_hero" &&
                        it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("Lofi Girl")
                },
                "the first station appears once in its hero window",
            )
            assertEquals(
                0,
                rig.nodes().count {
                    it.config.getOrNull(SemanticsProperties.TestTag) == "radio_window" &&
                        it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("Lofi Girl")
                },
                "the first station is not repeated as a smaller window",
            )
            assertTrue(rig.text("Jazz").isNotEmpty(), "the other live station stays on air")
            assertTrue(rig.text("A video").isEmpty(), "non-live videos stay off the Radio building")
        } finally { scene.close() }
    }
}
