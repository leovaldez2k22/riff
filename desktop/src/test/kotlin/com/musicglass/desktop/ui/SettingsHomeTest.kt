@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertTrue

/** Recovery R4.19 (vision 4.3): Settings' home order, row heights, Moods expansion, tile set, search and About. */
class SettingsHomeTest {
    private val moods = listOf(HomeMood("Chill", "FE-chill", null), HomeMood("Energy", "FE-energy", null))

    private class Rig(val scene: ImageComposeScene) {
        private var frame = 0L
        suspend fun settle(frames: Int = 30) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun text(label: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
        }
        fun tagged(tag: String) = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
        fun click(node: SemanticsNode) {
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }
    }

    private fun withPage(block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val scene = ImageComposeScene(1200, 900, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    SettingsPage(DesktopSettings(), {}, AccountState.SignedOut, moods, moods.first(),
                        Modifier.fillMaxSize())
                }
            }
        }
        try { block(Rig(scene)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun theHomeRunsSearchAccountMoodsThenSixTiles() = withPage { r ->
        r.settle()
        val title = r.text("Settings") ?: error("the title")
        val account = r.tagged("settings_account_row") ?: error("the account row")
        val moodsRow = r.tagged("settings_moods_row") ?: error("the moods row")
        val firstTile = r.tagged("settings_tile:Sound") ?: error("the first tile")
        assertTrue(title.boundsInRoot.top < account.boundsInRoot.top && account.boundsInRoot.top < moodsRow.boundsInRoot.top &&
            moodsRow.boundsInRoot.top < firstTile.boundsInRoot.top, "search, account, moods, tiles")
        assertTrue(abs(account.boundsInRoot.height - 88f) <= 1f, "the account row is 88 dp: ${account.boundsInRoot}")
        assertTrue(abs(moodsRow.boundsInRoot.height - 52f) <= 1f, "the moods row is 52 dp: ${moodsRow.boundsInRoot}")
    }

    @Test fun thereAreSixTilesAndNoDevices() = withPage { r ->
        r.settle()
        val labels = listOf("Sound", "Look & feel", "Lyrics", "Downloads & data", "Library & privacy", "About")
        labels.forEach { assertTrue(r.tagged("settings_tile:$it") != null, "tile $it: ${r.scene.renderedText()}") }
        assertTrue(r.text("Devices") == null, "no Devices tile in this phase")
    }

    @Test fun moodsExpandsInPlaceAndPushesTheTilesDown() = withPage { r ->
        r.settle()
        val before = r.tagged("settings_tile:Sound")!!.boundsInRoot.top
        r.click(r.tagged("settings_moods_row")!!)
        r.settle(40)
        assertTrue(r.text("Keep what's set now as a mood") != null, "the expanded row offers Keep: ${r.scene.renderedText()}")
        assertTrue(r.text("Party") != null && r.text("Focus") != null, "the sound mood chips show")
        val after = r.tagged("settings_tile:Sound")!!.boundsInRoot.top
        assertTrue(after > before + 1f, "the tiles move down: $before -> $after")
    }

    @Test fun searchingGlassLeavesTheLookAndFeelTile() = withPage { r ->
        r.settle()
        val field=r.tagged("settings_search")?:error("settings search")
        val action=field.config[androidx.compose.ui.semantics.SemanticsActions.SetText].action?:error("editable search")
        assertTrue(action.invoke(androidx.compose.ui.text.AnnotatedString("Glass")))
        r.settle()
        assertTrue(r.tagged("settings_tile:Look & feel")!=null)
        assertTrue(r.tagged("settings_tile:About")==null)
    }

    @Test fun lyricsAndDownloadsOpenTheirOwnSettingsRatherThanTheOldUnrelatedSections() {
        withPage { r->
            r.settle();r.click(r.tagged("settings_tile:Lyrics")?:error("Lyrics"));r.settle(100)
            assertTrue(r.text("Lyrics translation")!=null)
            assertTrue(r.text("Glass intensity")==null)
        }
        withPage { r->
            r.settle();r.click(r.tagged("settings_tile:Downloads & data")?:error("Downloads"));r.settle(100)
            assertTrue(r.text("Data saver")!=null)
            assertTrue(r.text("Import & export backup")!=null)
        }
    }

    @Test fun theLookAndFeelSectionKeepsItsOrder() = withPage { r ->
        r.settle()
        r.click(r.tagged("settings_tile:Look & feel") ?: error("Look & feel"))
        r.settle(100)
        val glass = r.text("Glass intensity") ?: error("Glass intensity")
        val accent = r.text("Accent") ?: error("Accent")
        assertTrue(glass.boundsInRoot.top < accent.boundsInRoot.top, "glass before accent")
        r.scene.sendPointerEvent(PointerEventType.Move, androidx.compose.ui.geometry.Offset(600f, 500f))
        r.scene.sendPointerEvent(PointerEventType.Scroll, androidx.compose.ui.geometry.Offset(600f, 500f),
            scrollDelta = androidx.compose.ui.geometry.Offset(0f, 500f))
        r.settle()
        assertTrue(r.text("Motion") != null, "the Motion tile is further down: ${r.scene.renderedText()}")
    }
}
