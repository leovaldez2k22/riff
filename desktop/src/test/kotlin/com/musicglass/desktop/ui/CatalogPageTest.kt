@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.PageState
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Recovery R4.13 (vision 2.3, 2.4): Podcasts and Radio share CatalogPage - title, subtitle, chips, shelves, end link.
 * Radio's live tiles carry the LIVE badge; Podcasts' chip wording and end link are the phone's.
 */
class CatalogPageTest {
    private val podcast = ProviderHomeCard("The Daily", "Show", null, browseId = "UC-pod", kind = CatalogKind.Podcast)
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
