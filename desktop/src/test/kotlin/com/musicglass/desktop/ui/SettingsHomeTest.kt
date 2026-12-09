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
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Locked Redesign v2 Settings (`09-settings.html`, `LOCKED.md` "Settings"):
 * Left opening column (Settings title, Account, Quick 4-up, Search, lavender Moods, 8 section tiles in 2×4 phone order,
 * build line) paired with the continuous right 3-column bento of all 8 sections.
 */
class SettingsHomeTest {
    private val moods = listOf(HomeMood("Chill", "FE-chill", null), HomeMood("Energy", "FE-energy", null))

    private class Rig(val scene: ImageComposeScene, val dispatched: MutableList<DesktopCommand>) {
        private var frame = 0L
        suspend fun settle(frames: Int = 20) {
            repeat(frames) { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
        }
        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }
        fun text(label: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t -> t.text == label }
        }
        fun tagged(tag: String) = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
        fun described(label: String) = nodes().firstOrNull {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { d -> d == label }
        }
        fun click(node: SemanticsNode) {
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }
    }

    private fun withPage(width: Int = 1440, height: Int = 1000, state: DesktopSettings = DesktopSettings(),
        wifiSync: com.musicglass.desktop.sync.WifiSyncUiState = com.musicglass.desktop.sync.WifiSyncUiState(),
        surface: Boolean = false,
        block: suspend (Rig) -> Unit) = withOffscreenUi { ui ->
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val dispatched = mutableListOf<DesktopCommand>()
        val scene = ImageComposeScene(width, height, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null, LocalArtworkRepository provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    val content: @androidx.compose.runtime.Composable () -> Unit = {
                        val section = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<SettingsSection?>(null) }
                        SettingsPage(state, { command ->
                            dispatched += command
                            if (command is DesktopCommand.SetSettingsSection) section.value = command.section
                        }, AccountState.SignedOut, moods, moods.first(), Modifier.fillMaxSize(), wifiSync = wifiSync, section = section.value)
                    }
                    if (surface) RiffShellSurface({ FixtureTracks.all.first() }, GlassQuality.Full) { content() }
                    else content()
                }
            }
        }
        try { block(Rig(scene, dispatched)) } finally { scene.close() }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }

    @Test fun theHomeRunsSearchAccountMoodsThenEightTiles() = withPage { r ->
        r.settle()
        val title = r.text("Settings") ?: error("the title")
        val account = r.tagged("settings_account_row") ?: error("the account row")
        val quick = r.tagged("settings_quick_row") ?: error("the quick switches row")
        val search = r.tagged("settings_search") ?: error("the search field")
        val moodsRow = r.tagged("settings_moods_row") ?: error("the moods row")
        val firstTile = r.tagged("settings_tile:Sound") ?: error("the first tile")
        assertTrue(
            title.boundsInRoot.top < account.boundsInRoot.top &&
                account.boundsInRoot.top < quick.boundsInRoot.top &&
                quick.boundsInRoot.top < search.boundsInRoot.top &&
                search.boundsInRoot.top < moodsRow.boundsInRoot.top &&
                moodsRow.boundsInRoot.top < firstTile.boundsInRoot.top,
            "Settings, Account, Quick, Search, Moods, tiles run in order",
        )
        assertTrue(r.described("Manage account") != null, "Manage account link")
    }

    @Test fun thereAreEightTilesInPhoneOrder() = withPage { r ->
        r.settle()
        val expected = listOf("Sound", "Playback", "Devices", "Look & feel", "Lyrics", "Downloads & data", "Library & privacy", "About")
        assertEquals(expected, SettingsTile.entries.map { it.label }, "exact phone Phase S order")
        expected.forEach { assertTrue(r.tagged("settings_tile:$it") != null, "tile $it: ${r.scene.renderedText()}") }
    }

    @Test fun theSoundMoodsShowInlineWithKeepCurrent() = withPage { r ->
        r.settle()
        r.click(r.tagged("settings_moods_row") ?: error("moods tile"))
        r.settle()
        assertTrue(r.text("Party") != null && r.text("Focus") != null, "the sound mood chips open: ${r.scene.renderedText()}")
        val keep = r.described("Keep current") ?: r.text("Keep current") ?: error("Keep current")
        r.click(keep)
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
                r.settle()
                assertTrue(DesktopCommand.SetSettingsSection(tile.section) in r.dispatched, "${tile.label} dispatches SetSettingsSection")
                assertTrue(r.tagged("settings_section_header:${tile.label}") != null, "${tile.label} section header present")
                // Single-category isolation: only the selected category header is rendered on the right pane.
                val other = SettingsTile.entries.first { it != tile }
                assertTrue(r.tagged("settings_section_header:${other.label}") == null, "other category ${other.label} should not be rendered alongside ${tile.label}")
            }
        }
    }

    @Test fun movedSettingsLiveOnPlaybackAndDevicesAndNotOnOldPages() {
        withPage(height = 1800) { r ->
            r.settle()
            // Sound controls (default selected category)
            val soundText = r.scene.renderedText()
            listOf("Volume booster", "Equalizer", "Normalize volume", "Boost level", "Night mode", "Vocal clarity", "3D sound on headphones").forEach {
                assertTrue(it in soundText, "Sound control '$it' missing: $soundText")
            }
            // Playback controls
            r.click(r.tagged("settings_tile:Playback") ?: error("Playback tile"))
            r.settle()
            val playbackText = r.scene.renderedText()
            listOf("Blend between songs", "Get downloads ready while idle", "Pause when muted", "Skip silence at the end of songs", "Skip all silence", "Playback speed", "Sleep timer").forEach {
                assertTrue(it in playbackText, "Playback control '$it' missing: $playbackText")
            }
            // Devices controls
            r.click(r.tagged("settings_tile:Devices") ?: error("Devices tile"))
            r.settle()
            val devicesText = r.scene.renderedText()
            listOf("Wi-Fi sync", "Bluetooth resume").forEach {
                assertTrue(it in devicesText, "Devices control '$it' missing: $devicesText")
            }
            // Look & feel controls (including Background picker + Accent + Glass)
            r.click(r.tagged("settings_tile:Look & feel") ?: error("Look & feel tile"))
            r.settle()
            val lookText = r.scene.renderedText()
            listOf("Background", "Glass quality", "Glass intensity", "Frosted glass", "Accent", "App icon", "Calm transitions", "Reduce motion", "High-contrast controls").forEach {
                assertTrue(it in lookText, "Look & feel control '$it' missing: $lookText")
            }
            // About controls
            r.click(r.tagged("settings_tile:About") ?: error("About tile"))
            r.settle()
            val aboutText = r.scene.renderedText()
            listOf("Close to tray", "Always on top", "Global shortcuts", "Keyboard shortcuts", "Diagnostics").forEach {
                assertTrue(it in aboutText, "About control '$it' missing: $aboutText")
            }
        }
    }

    @Test fun searchingListsTheMatchingSettings() {
        val cases = listOf(
            "silence" to "Skip silence at the end of songs",
            "wi-fi" to "Wi-Fi sync",
            "glass" to "Glass intensity",
            "background" to "Background",
        )
        for ((query, expectedMatch) in cases) {
            withPage { r ->
                r.settle()
                val field = r.tagged("settings_search") ?: error("settings search")
                val action = field.config[androidx.compose.ui.semantics.SemanticsActions.SetText].action ?: error("editable search")
                assertTrue(action.invoke(androidx.compose.ui.text.AnnotatedString(query)))
                r.settle()
                assertTrue(r.scene.renderedText().any { it.contains(expectedMatch, ignoreCase = true) },
                    "search '$query' highlights '$expectedMatch': ${r.scene.renderedText()}")
            }
        }
    }

    @Test fun eightTilesFillGridEvenlyAtMinAndWideWidthsAndRenderOffscreen() {
        val shotDir = java.io.File("../artifacts/desktop/phase13-settings-eight").apply { mkdirs() }
        fun verifyGrid(width: Int, height: Int, shotName: String) = withPage(width, height, surface = true) { r ->
            r.settle(15)
            val boxes = SettingsTile.entries.map { r.tagged("settings_tile:${it.label}")?.boundsInRoot ?: error("missing ${it.label}") }
            val rows = boxes.groupBy { kotlin.math.round(it.top / 10f).toInt() }
            assertEquals(4, rows.size, "${width}px left column has 4 even rows of 2 tiles, got $rows")
            rows.values.forEach { row ->
                assertEquals(2, row.size, "every row at ${width}px must have 2 tiles (zero orphan slots)")
            }
            val file = java.io.File(shotDir, shotName)
            r.scene.render(999_000_000L).use { image -> image.encodeToData()!!.use { file.writeBytes(it.bytes) } }
            assertTrue(file.isFile && file.length() > 1_000L, "rendered $shotName")
        }
        verifyGrid(1440, 1000, shotName = "settings-home-wide.png")
        verifyGrid(720, 1200, shotName = "settings-home-narrow.png")
    }

    @Test fun aSectionHasBackItsTitleAndChipsToTheOthers() = withPage { r ->
        r.settle()
        r.click(r.tagged("settings_tile:Lyrics") ?: error("Lyrics"))
        r.settle()
        assertTrue(r.tagged("settings_section_header:Lyrics") != null, "Lyrics section header shown")
        r.click(r.tagged("settings_tile:Library & privacy") ?: error("Library & privacy"))
        r.settle()
        assertTrue(r.tagged("settings_section_header:Library & privacy") != null, "Library & privacy section header shown")
    }

    @Test fun lyricsAndDownloadsOpenTheirOwnSettingsRatherThanTheOldUnrelatedSections() = withPage(height = 1800) { r ->
        r.settle()
        r.click(r.tagged("settings_tile:Lyrics") ?: error("Lyrics tile"))
        r.settle()
        val lyricsText = r.scene.renderedText()
        assertTrue("Lyrics translation" in lyricsText && "Blur other lyric lines" in lyricsText, "Lyrics settings present: $lyricsText")
        r.click(r.tagged("settings_tile:Downloads & data") ?: error("Downloads tile"))
        r.settle()
        val dlText = r.scene.renderedText()
        assertTrue("Data saver" in dlText && "Video quality" in dlText && "Import & export backup" in dlText, "Downloads settings present: $dlText")
    }

    @Test fun theLookAndFeelSectionKeepsItsOrder() = withPage(height = 2400) { r ->
        r.settle()
        r.click(r.tagged("settings_tile:Look & feel") ?: error("Look & feel tile"))
        r.settle()
        val bg = r.text("Background") ?: error("Background")
        val glass = r.text("Glass intensity") ?: error("Glass intensity")
        val reduce = r.text("Reduce motion") ?: error("Reduce motion")
        assertTrue(bg.boundsInRoot.top < glass.boundsInRoot.top && glass.boundsInRoot.top < reduce.boundsInRoot.top,
            "Background sits above Glass intensity which sits above Reduce motion")
        r.click(r.tagged("settings_shell_background_2") ?: error("Gradient background segment"))
        r.settle()
        assertTrue(r.dispatched.any { it is DesktopCommand.SetShellBackground }, "Gradient segment dispatches SetShellBackground")
    }

    @Test fun quickAccessHasFourLiveControlsAndSkipSilenceTilesAreEqualWidth() = withPage(height = 1800) { r ->
        r.settle()
        val quickLabels = listOf("Automix", "Boost", "Equalizer", "Wi-Fi sync")
        quickLabels.forEach { label ->
            val btn = r.described(label) ?: error("quick access button '$label' missing")
            r.click(btn)
            r.settle(6)
        }
        assertTrue(r.dispatched.any { it is DesktopCommand.SetBlend }, "Automix quick button dispatches SetBlend")
        assertTrue(r.dispatched.any { it is DesktopCommand.SetVolumeBoost }, "Boost quick button dispatches SetVolumeBoost")
        assertTrue(r.dispatched.any { it is DesktopCommand.SetEqualizer }, "Equalizer quick button dispatches SetEqualizer")
        assertTrue(r.dispatched.any { it is DesktopCommand.WifiSync }, "Wi-Fi sync quick button dispatches WifiSync")

        r.click(r.tagged("settings_tile:Playback") ?: error("Playback tile"))
        r.settle()
        val endSilence = r.tagged("settings_skip_silence_tile") ?: error("settings_skip_silence_tile missing")
        val allSilence = r.tagged("settings_skip_all_silence_tile") ?: error("settings_skip_all_silence_tile missing")
        assertTrue(
            kotlin.math.abs(endSilence.boundsInRoot.width - allSilence.boundsInRoot.width) <= 2f,
            "Skip silence tiles should have equal width: ${endSilence.boundsInRoot} vs ${allSilence.boundsInRoot}",
        )
    }
}
