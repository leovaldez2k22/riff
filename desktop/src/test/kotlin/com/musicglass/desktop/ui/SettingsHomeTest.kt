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
import kotlin.test.assertEquals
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
        fun described(label: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == label }
        }
        fun click(node: SemanticsNode) {
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }
    }

    private fun withPage(width: Int = 1200, height: Int = 900, state: DesktopSettings = DesktopSettings(),
        wifiSync: com.musicglass.desktop.sync.WifiSyncUiState = com.musicglass.desktop.sync.WifiSyncUiState(),
        surface: Boolean = false,
        block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val scene = ImageComposeScene(width, height, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    val content: @androidx.compose.runtime.Composable () -> Unit = {
                        val section = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<SettingsSection?>(null) }
                        SettingsPage(state, { command ->
                            if (command is DesktopCommand.SetSettingsSection) section.value = command.section
                        }, AccountState.SignedOut, moods, moods.first(), Modifier.fillMaxSize(), wifiSync = wifiSync, section = section.value)
                    }
                    if (surface) RiffShellSurface({ FixtureTracks.all.first() }, GlassQuality.Full) { content() }
                    else content()
                }
            }
        }
        try { block(Rig(scene)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun theHomeRunsSearchAccountMoodsThenEightTiles() = withPage { r ->
        r.settle()
        val title = r.text("Settings") ?: error("the title")
        val account = r.tagged("settings_account_row") ?: error("the account row")
        val moodsRow = r.tagged("settings_moods_row") ?: error("the moods row")
        val firstTile = r.tagged("settings_tile:Sound") ?: error("the first tile")
        assertTrue(title.boundsInRoot.top < account.boundsInRoot.top && account.boundsInRoot.top < moodsRow.boundsInRoot.top &&
            moodsRow.boundsInRoot.top < firstTile.boundsInRoot.top, "search, account, moods, tiles")
        assertTrue(abs(account.boundsInRoot.height - 72f) <= 1f, "the account row is 72 dp: ${account.boundsInRoot}")
        val search = r.tagged("settings_search") ?: error("the search field")
        assertTrue(abs(search.boundsInRoot.center.y - title.boundsInRoot.center.y) <= 12f, "search sits beside the title")
        assertTrue(r.described("Account") != null || r.described("Manage account") != null, "the account pill")
        assertTrue(abs(moodsRow.boundsInRoot.height - 52f) <= 1f, "the moods row is 52 dp: ${moodsRow.boundsInRoot}")
    }

    @Test fun thereAreEightTilesInPhoneOrder() = withPage { r ->
        r.settle()
        val expected = listOf("Sound", "Playback", "Devices", "Look & feel", "Lyrics", "Downloads & data", "Library & privacy", "About")
        assertEquals(expected, SettingsTile.entries.map { it.label }, "exact phone Phase S order")
        expected.forEach { assertTrue(r.tagged("settings_tile:$it") != null, "tile $it: ${r.scene.renderedText()}") }
    }

    @Test fun theSoundMoodsShowInlineWithKeepCurrent() = withPage { r ->
        r.settle()
        assertTrue(r.text("Party") != null && r.text("Focus") != null, "the sound mood chips show at once: ${r.scene.renderedText()}")
        assertTrue(r.described("Keep current") != null, "Keep current")
        r.click(r.described("Keep current")!!)
        r.settle()
        assertTrue(r.text("Keep this mood") != null, "Keep current asks for a name")
    }

    @Test fun eachTileHasItsOwnIcon() {
        assertEquals(8, SettingsTile.entries.size)
        assertEquals(SettingsTile.entries.size, SettingsTile.entries.map(::settingsTileIcon).toSet().size, "eight different icons")
    }

    @Test fun everyTileOpensItsOwnSectionPage() {
        for (tile in SettingsTile.entries) {
            withPage { r ->
                r.settle()
                val node = r.tagged("settings_tile:${tile.label}") ?: error("missing tile ${tile.label}")
                r.click(node)
                r.settle(60)
                assertTrue(r.described("Back to Settings") != null, "${tile.label} opened with Back button")
                assertTrue(r.text(tile.label) != null, "${tile.label} header shown: ${r.scene.renderedText()}")
            }
        }
    }

    @Test fun movedSettingsLiveOnPlaybackAndDevicesAndNotOnOldPages() {
        // Sound keeps output, equalizer and volume; transitions/silence/speed/sleep/output-resume are gone.
        withPage(height = 1800) { r ->
            r.settle(); r.click(r.tagged("settings_tile:Sound")!!); r.settle(60)
            val text = r.scene.renderedText()
            assertTrue("Audio output" in text && "Equalizer" in text && "Volume boost" in text, "Sound controls: $text")
            listOf("Between songs", "All silence", "End silence", "Playback speed", "Sleep timer", "Pause on mute", "Resume when the output comes back").forEach {
                assertTrue(it !in text, "$it should have moved out of Sound: $text")
            }
        }
        // Playback holds transitions, analyse ahead (when smart blend on), silence, speed, sleep timer and mute behaviour.
        withPage(height = 1800, state = DesktopSettings(crossfadeEnabled = true, blendMode = com.musicglass.desktop.automix.BlendMode.Smart)) { r ->
            r.settle(); r.click(r.tagged("settings_tile:Playback")!!); r.settle(60)
            val text = r.scene.renderedText()
            listOf("Transitions", "Between songs", "Analyse ahead", "All silence", "End silence", "Playback speed", "Sleep timer", "Pause on mute").forEach {
                assertTrue(it in text, "$it should live in Playback: $text")
            }
            assertTrue("Audio output" !in text && "Equalizer" !in text, "Sound controls not in Playback: $text")
        }
        // Devices holds Wi-Fi sync, Pair a phone (when running) and output reconnection.
        val runningSync = com.musicglass.desktop.sync.WifiSyncUiState(enabled = true, running = true, boundPort = 47120, boundAddresses = listOf("127.0.0.1"))
        withPage(height = 1800, wifiSync = runningSync) { r ->
            r.settle(); r.click(r.tagged("settings_tile:Devices")!!); r.settle(60)
            val text = r.scene.renderedText()
            listOf("Wi-Fi sync", "Sync over Wi-Fi", "Pair a phone", "Output reconnection", "Resume when the output comes back").forEach {
                assertTrue(it in text, "$it should live in Devices: $text")
            }
        }
        // Downloads & data no longer holds Wi-Fi sync.
        withPage(height = 1800) { r ->
            r.settle(); r.click(r.tagged("settings_tile:Downloads & data")!!); r.settle(60)
            val text = r.scene.renderedText()
            assertTrue("Data saver" in text && "Import & export backup" in text, "Downloads controls kept: $text")
            assertTrue("Wi-Fi sync" !in text && "Pair a phone" !in text, "Wi-Fi sync moved to Devices: $text")
        }
    }

    @Test fun searchingListsTheMatchingSettings() {
        val cases = listOf(
            Triple("cross", "Crossfade", "Playback"),
            Triple("sleep timer", "Sleep timer", "Playback"),
            Triple("pair", "Pair a phone", "Devices"),
            Triple("wi-fi", "Wi-Fi sync", "Devices"),
        )
        for ((query, resultName, expectedSection) in cases) {
            withPage { r ->
                r.settle()
                val field = r.tagged("settings_search") ?: error("settings search")
                val action = field.config[androidx.compose.ui.semantics.SemanticsActions.SetText].action ?: error("editable search")
                assertTrue(action.invoke(androidx.compose.ui.text.AnnotatedString(query)))
                r.settle()
                val result = r.tagged("settings_result:$resultName") ?: error("$resultName in results for '$query': ${r.scene.renderedText()}")
                assertTrue(r.tagged("settings_tile:About") == null, "the tiles give way to the results")
                r.click(result)
                r.settle(60)
                assertTrue(r.described("Back to Settings") != null, "$resultName opens its section")
                assertTrue(r.text(expectedSection) != null, "$resultName should open $expectedSection: ${r.scene.renderedText()}")
            }
        }
    }

    @Test fun eightTilesFillGridEvenlyAtMinAndWideWidthsAndRenderOffscreen() {
        val shotDir = java.io.File("../artifacts/desktop/phase13-settings-eight").apply { mkdirs() }
        fun verifyGrid(width: Int, height: Int, expectedRows: Int, expectedCols: Int, shotName: String) = withPage(width, height, surface = true) { r ->
            r.settle(15)
            val boxes = SettingsTile.entries.map { r.tagged("settings_tile:${it.label}")?.boundsInRoot ?: error("missing ${it.label}") }
            val rows = boxes.groupBy { kotlin.math.round(it.top / 10f).toInt() }
            assertEquals(expectedRows, rows.size, "${width}px should have $expectedRows even rows, got $rows")
            rows.values.forEach { row ->
                assertEquals(expectedCols, row.size, "every row at ${width}px must have $expectedCols tiles (zero orphan slots)")
            }
            val file = java.io.File(shotDir, shotName)
            r.scene.render(999_000_000L).use { image -> image.encodeToData()!!.use { file.writeBytes(it.bytes) } }
            assertTrue(file.isFile && file.length() > 1_000L, "rendered $shotName")
        }
        verifyGrid(1280, 900, expectedRows = 2, expectedCols = 4, shotName = "settings-home-wide.png")
        verifyGrid(720, 1200, expectedRows = 4, expectedCols = 2, shotName = "settings-home-narrow.png")
    }

    @Test fun aSectionHasBackItsTitleAndChipsToTheOthers() = withPage { r ->
        r.settle(); r.click(r.tagged("settings_tile:Lyrics") ?: error("Lyrics")); r.settle(100)
        val back = r.described("Back to Settings") ?: error("the back button")
        val title = r.tagged("settings_section_title") ?: r.text("Lyrics") ?: error("the section title")
        assertTrue(abs(back.boundsInRoot.center.y - title.boundsInRoot.center.y) <= 12f, "back and title share a row")
        r.click(r.text("Privacy") ?: error("the Privacy rail/chip: ${r.scene.renderedText()}")); r.settle(100)
        assertTrue(r.text("Library & privacy") != null, "the rail/chip jumps to that section")
        r.click(r.described("Back to Settings") ?: error("the back button again")); r.settle(100)
        assertTrue(r.tagged("settings_tile:Sound") != null, "back returns to the tiles")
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
        // Owner, 22 November 2026: the settings cards sit side by side, so "before" is reading order: above, or to the left.
        assertTrue(glass.boundsInRoot.top < accent.boundsInRoot.top || glass.boundsInRoot.left < accent.boundsInRoot.left, "glass before accent")
        r.scene.sendPointerEvent(PointerEventType.Move, androidx.compose.ui.geometry.Offset(600f, 500f))
        r.scene.sendPointerEvent(PointerEventType.Scroll, androidx.compose.ui.geometry.Offset(600f, 500f),
            scrollDelta = androidx.compose.ui.geometry.Offset(0f, 500f))
        r.settle()
        assertTrue(r.text("Motion") != null, "the Motion tile is further down: ${r.scene.renderedText()}")
    }
}
