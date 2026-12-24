package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.musicglass.data.PageState
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.*

/** Problems 16 and 51: every card of a shelf can be reached, and Settings is found by other words too. */
class ShelfPagesTest {
    @Test fun aShelfTurnsByWholePagesAndItsLastPageIsFull() {
        val pages = ShelfPages(); pages.fits(4, 10)
        assertEquals(0, pages.first)
        pages.turn(true, 10); assertEquals(4, pages.first)
        pages.turn(true, 10); assertEquals(6, pages.first, "the last page is filled, not left with two cards")
        pages.turn(true, 10); assertEquals(6, pages.first)
        pages.turn(false, 10); pages.turn(false, 10); assertEquals(0, pages.first)
        pages.turn(true, 10); pages.fits(9, 10); assertEquals(1, pages.first, "a wider window leaves no gap")
        pages.fits(12, 10); assertEquals(0, pages.first)
    }

    @Test fun settingsAreFoundByOtherWordsAndTheRestSaysSo() {
        assertEquals("Equalizer", settingsMatches("bass")[SettingsTile.Sound])
        assertEquals("Background", settingsMatches("theme")[SettingsTile.Look])
        assertEquals("Start with Windows", settingsMatches("startup")[SettingsTile.About])
        assertEquals("Crossfade", settingsMatches("crossf")[SettingsTile.Playback])
        assertEquals("Listening history", settingsMatches("clear history")[SettingsTile.Library])
        assertTrue(settingsMatches("zebra").isEmpty())
        assertTrue(settingsMatches("").isEmpty())
    }

    /** On a 1366 pixel laptop: whole cards across, and the arrow brings the next ones. */
    @Test fun homesShelvesTurnWithTheirArrows(): Unit = withOffscreenUi { ui ->
        fun shelf(name: String, songs: Boolean) = ProviderHomeSection(name, (1..14).map { n ->
            if (songs) ProviderHomeCard("$name $n", "Artist", null, videoId = "v$name$n") else ProviderHomeCard("$name $n", "Album", null, browseId = "MPREb_$name$n", kind = CatalogKind.Album) })
        val feed = PageState.Ready(listOf(shelf("Listen again", true), shelf("Albums", false), shelf("Forgotten favorites", true)))
        val scene = ImageComposeScene(1366, 2600, Density(1f), ui) { RiffTheme(true) { Box(Modifier.fillMaxSize().background(Color.Black)) {
            HomeStage(HomeScreenState(feed, emptyList(), null, emptyList(), false, emptyList(), initialized = true), {}, null)
        } } }
        suspend fun frames(n: Int) {
            repeat(n) { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime()).close(); delay(16) }
        }
        fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
        fun nodes() = scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
        fun tag(name: String) = nodes().filter { it.config.getOrNull(SemanticsProperties.TestTag) == name }
        fun cards() = nodes().mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }.filter { it.startsWith("tile:Albums ") }.map { it.removePrefix("tile:Albums ").toInt() }.distinct().sorted()
        try {
            frames(30)
            System.getenv("RIFF_HOME_OUT")?.let { java.io.File(it).writeBytes(scene.render(System.nanoTime()).encodeToData()!!.bytes) }
            val first = cards(); assertTrue(first.size >= 4 && first == (1..first.size).toList(), "whole cards from the start: $first, ${scene.renderedText()}")
            val at = tag("shelf_next:Albums").single().boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true)); scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons())
            delay(350); frames(30)
            assertEquals((first.size + 1..first.size * 2).toList(), cards())
        } finally { scene.close() }
    }
}
