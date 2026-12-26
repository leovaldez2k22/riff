@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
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
import kotlinx.coroutines.yield
import org.junit.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 0.50.0 Wave E, T11.1 and T11.2: the Home update prompt's rules and actions (on since 26 December 2026), and the mini
 * player's/tray's two-tone output shape, Up Next preview and Speed Dial jump. Offscreen; no window, provider or audio.
 */
class WaveEUpdateAndTrayTest {
    private val song = FixtureTracks.all.first().copy(title = "Cinnamon Girl", artist = "Lana Del Rey")
    private val offer = DesktopUpdateNotice.Newer("0.51.0", "Wave E notes")

    private class Rig(val scene: ImageComposeScene, val calls: MutableList<String>) {
        private var frame = 0L

        suspend fun settle(frames: Int = 20) {
            repeat(frames) {
                Snapshot.sendApplyNotifications()
                yield()
                scene.render(++frame * 16_666_667L).close()
            }
        }

        /** Real time too, for what is read from disk on another thread. */
        suspend fun settleFor(ms: Long = 1_200) {
            val end = System.nanoTime() + ms * 1_000_000
            while (System.nanoTime() < end) { settle(2); kotlinx.coroutines.delay(16) }
        }

        fun nodes(): List<SemanticsNode> {
            fun walk(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.unmergedRootSemanticsNode) }
        }

        fun descriptions() = nodes().flatMap {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }.map { it.toString() }

        fun tags() = nodes().mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }.map { it.toString() }

        fun click(description: String) {
            val node = nodes().first { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.toString() == description }
            }
            scene.sendPointerEvent(PointerEventType.Press, node.boundsInRoot.center,
                buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, node.boundsInRoot.center, buttons = PointerButtons())
        }

        suspend fun clickAndSettle(description: String) {
            click(description)
            settle(6)
        }
    }

    /** The mini player's test bed: the real compact or expanded content with a fixed peek, offscreen. */
    @Composable
    private fun MiniPeekRig(calls: MutableList<String>, peek: MiniPlayerPeek, expanded: Boolean) {
        RiffTheme(true) {
            CompositionLocalProvider(LocalDesktopHost provides null,
                LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                Box(Modifier.fillMaxSize()) {
                    MiniPlayerContent(song, true, false, remember { mutableStateOf(0L) }, .5f, expanded,
                        onTogglePlay = {}, onNext = {}, onPrevious = {}, onToggleExpand = {},
                        onRestoreMain = {}, peek = peek,
                        onPlayPeekEntry = { calls += "entry:${it.queueId}" },
                        onPlaySpeedDial = { calls += "dial:${it.title}" })
                }
            }
        }
    }

    /** Owner, 26 December 2026: on unless switched off, as on the phone. */
    @Test fun aNewVersionIsOfferedUnlessTheCheckIsSwitchedOff() {
        assertTrue(UpdateNoticePolicy.ENABLED_BY_DEFAULT)
        assertTrue(shouldShowUpdatePrompt(offer), "on by default")
        assertFalse(shouldShowUpdatePrompt(offer, enabled = false), "an offer alone does not open the prompt")
        assertTrue(shouldShowUpdatePrompt(offer, preview = true), "a test or gallery preview may show it without a check")
        assertFalse(shouldShowUpdatePrompt(null, enabled = true), "nothing found, nothing shown")
    }

    /** T11.1: only Home itself, in front, with nothing over it. */
    @Test fun thePromptWaitsForAnUnobstructedHome() {
        assertTrue(shouldShowUpdatePrompt(offer, enabled = true))
        assertFalse(shouldShowUpdatePrompt(offer, enabled = true, homeInFront = false), "another page is in front")
        HomeObstruction.entries.filter { it != HomeObstruction.None }.forEach { obstruction ->
            assertFalse(shouldShowUpdatePrompt(offer, enabled = true, obstruction = obstruction),
                "$obstruction covers Home, so the prompt waits")
        }
        assertFalse(shouldShowUpdatePrompt(offer, enabled = true, releaseBuild = false),
            "a local build is never offered an update without an explicit preview")
        assertTrue(shouldShowUpdatePrompt(offer, preview = true, releaseBuild = false),
            "the preview renders on a local build")
    }

    /** As on the phone: Later waits for the next day, Skip this version for a newer one; both survive a restart. */
    @Test fun laterWaitsForTomorrowAndSkipForANewerVersion() {
        val directory = Files.createTempDirectory("riff-wave-e-update").toFile()
        try {
            var day = 100L
            fun shows(version: String) = UpdatePromptStore(directory, { day }).let {
                shouldShowUpdatePrompt(offer.copy(version = version), skippedVersion = it.skippedVersion(), deferredVersion = it.seenToday()) }
            assertTrue(shows("0.51.0"))
            UpdatePromptStore(directory, { day }).seen("0.51.0")
            assertFalse(shows("0.51.0"), "shown once a day, also after a restart")
            assertTrue(shows("0.52.0"), "a newer version does not wait")
            day = 101L
            assertTrue(shows("0.51.0"), "asked again the next day")
            day = 99L
            assertTrue(shows("0.51.0"), "a clock set back asks again")
            UpdatePromptStore(directory, { day }).skip("0.51.0")
            day = 200L
            assertFalse(shows("0.51.0"), "Skip this version stays")
            assertTrue(shows("0.52.0"), "a newer version asks again")
        } finally {
            directory.deleteRecursively()
        }
    }

    /** T11.1: the prompt shows all three actions once and dispatches each cleanly. */
    @Test fun theFrostedPromptShowsItsThreeActionsAndDispatchesThem() = withOffscreenUi { ui ->
        val calls = mutableListOf<String>()
        val scene = ImageComposeScene(900, 700, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                    UpdatePrompt(offer, onUpdate = { calls += "update" }, onLater = { calls += "later" },
                        onSkip = { calls += "skip" }, installed = "0.50.1")
                }
            }
        }
        try {
            val rig = Rig(scene, calls)
            rig.settle()
            val text = scene.renderedText()
            assertTrue("Riff 0.51.0 is available" in text, "the new version: $text")
            assertTrue(text.any { it.startsWith("You have 0.50.1.") }, "the installed version: $text")
            listOf("Download", "Later", "Skip this version").forEach {
                assertTrue(it in text, "missing $it: $text")
            }
            listOf("update_prompt", "update_prompt_update", "update_prompt_later", "update_prompt_skip").forEach {
                assertTrue(it in rig.tags(), "missing test tag $it: ${rig.tags()}")
            }
            listOf("Download", "Later", "Skip this version").forEach {
                assertTrue(it in rig.descriptions(), "missing action $it: ${rig.descriptions()}")
            }
            rig.clickAndSettle("Download")
            rig.clickAndSettle("Later")
            rig.clickAndSettle("Skip this version")
            assertEquals(listOf("update", "later", "skip"), calls, "each action dispatches once")
        } finally {
            scene.close()
        }
    }

    /** T11.1: the host composes nothing while Home is covered and lets Later remove the prompt. */
    @Test fun theHostWaitsForHomeAndLetsLaterDismissIt() = withOffscreenUi { ui ->
        val directory = Files.createTempDirectory("riff-wave-e-host").toFile()
        val store = UpdatePromptStore(directory)
        try {
            val home = mutableStateOf(false)
            val obstruction = mutableStateOf(HomeObstruction.Dialog)
            val scene = ImageComposeScene(900, 700, Density(1f), ui) {
                RiffTheme(true) {
                    CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Solid)) {
                        UpdatePromptHost(offer, homeInFront = home.value, obstruction = obstruction.value,
                            store = store, onUpdate = {}, settleMs = 0)
                    }
                }
            }
            try {
                val rig = Rig(scene, mutableListOf())
                rig.settle()
                assertFalse("Riff 0.51.0 is available" in scene.renderedText(), "Home is covered")
                home.value = true
                obstruction.value = HomeObstruction.None
                rig.settleFor()
                assertTrue("Riff 0.51.0 is available" in scene.renderedText(), "Home is now clear")
                rig.clickAndSettle("Later")
                rig.settleFor()
                assertFalse("Riff 0.51.0 is available" in scene.renderedText(), "Later dismisses the prompt")
                assertEquals(null, store.skippedVersion(), "Later is not Skip")
                assertEquals("0.51.0", store.seenToday(), "shown once today")
            } finally {
                scene.close()
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    /** T11.2: the compact player draws the T4.2 two-tone shape for the active output without moving its geometry. */
    @Test fun theMiniPlayerDrawsTheTwoToneOutputForEachKind() = withOffscreenUi { ui ->
        assertEquals(RiffIcons.TwoToneSpeaker, OutputDeviceKind.Speaker.outputIcon())
        assertEquals(RiffIcons.TwoToneHeadphones, OutputDeviceKind.Headphones.outputIcon())
        assertEquals(RiffIcons.TwoToneTv, OutputDeviceKind.Tv.outputIcon())
        for (kind in listOf(OutputDeviceKind.Headphones, OutputDeviceKind.Speaker, OutputDeviceKind.Tv)) {
            val scene = ImageComposeScene(360, 132, Density(1f), ui) {
                RiffTheme(true) {
                    CompositionLocalProvider(LocalDesktopHost provides null,
                        LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)) {
                        Box(Modifier.fillMaxSize()) {
                            MiniPlayerContent(song, true, false, remember { mutableStateOf(42_000L) }, .5f, false,
                                onTogglePlay = {}, onNext = {}, onPrevious = {}, onToggleExpand = {},
                                onRestoreMain = {}, peek = MiniPlayerPeek(outputKind = kind))
                        }
                    }
                }
            }
            try {
                val rig = Rig(scene, mutableListOf())
                rig.settle(8)
                assertTrue("Output device: ${kind.name}" in rig.descriptions(),
                    "${kind.name}: ${rig.descriptions()}")
                listOf("Previous", "Pause", "Next", "Like").forEach {
                    assertTrue(it in rig.descriptions(), "the compact controls stay: $it")
                }
            } finally {
                scene.close()
            }
        }
    }

    /** T11.2: one Up Next line in expanded, a toggle to the queue and Speed Dial jumps; compact stays untouched. */
    @Test fun theExpandedMiniPreviewOpensUpNextAndSpeedDialWithoutMovingCompact() = withOffscreenUi { ui ->
        val calls = mutableListOf<String>()
        val next = QueueEntry("wave-e-next", FixtureTracks.all[1].copy(title = "Wave E next", artist = "Fixture artist"))
        val later = QueueEntry("wave-e-later", FixtureTracks.all[2].copy(title = "Wave E later", artist = "Fixture artist"))
        val pin = ProviderHomeCard("Wave E mix", "Riff fixtures", null, browseId = "VLwavee",
            kind = CatalogKind.Playlist)
        val peek = MiniPlayerPeek(outputKind = OutputDeviceKind.Headphones, upNext = listOf(next, later),
            speedDial = listOf(pin))

        val compact = ImageComposeScene(360, 132, Density(1f), ui) { MiniPeekRig(calls, peek, expanded = false) }
        try {
            val rig = Rig(compact, calls)
            rig.settle(8)
            assertFalse("Up next" in rig.descriptions(), "compact keeps its footprint and controls")
        } finally {
            compact.close()
        }

        val expanded = ImageComposeScene(360, 460, Density(1f), ui) { MiniPeekRig(calls, peek, expanded = true) }
        try {
            val rig = Rig(expanded, calls)
            rig.settle(10)
            assertTrue("Up next" in rig.descriptions(), "the peek toggle: ${rig.descriptions()}")
            assertTrue("Wave E next" in expanded.renderedText(), "one line of Up Next: ${expanded.renderedText()}")
            assertFalse("Wave E later" in expanded.renderedText(), "collapsed shows only the next song")

            rig.clickAndSettle("Up next")
            assertTrue("Wave E later" in expanded.renderedText(), "the queue rows open")
            assertTrue("Wave E mix" in expanded.renderedText(), "the Speed Dial pills open")

            rig.clickAndSettle("Play Wave E next from Up next")
            rig.clickAndSettle("Play Wave E mix from Speed dial")
            assertEquals(listOf("entry:wave-e-next", "dial:Wave E mix"), calls)

            rig.clickAndSettle("Hide up next")
            assertFalse("Wave E later" in expanded.renderedText(), "the peek folds away")
            listOf("Previous", "Pause", "Next", "Like", "Compact").forEach {
                assertTrue(it in rig.descriptions(), "the expanded controls stay: $it")
            }
        } finally {
            expanded.close()
        }
    }

    /** T11.2: the output and queue helpers read the snapshot the tray already holds, and the tray shows them. */
    @Test fun theTrayShowsTheOutputGlyphUpNextAndSpeedDial() = withOffscreenUi { ui ->
        val headphones = AudioEndpoint("hp", "Headphones (WH-1000XM5)", isDefault = true, formFactor = 3)
        val tv = AudioEndpoint("tv", "Samsung TV", formFactor = 9)
        val next = QueueEntry("wave-e-tray-next",
            FixtureTracks.all[1].copy(title = "Wave E tray next", artist = "Fixture artist"))
        val pin = ProviderHomeCard("Wave E tray mix", "Riff fixtures", null, browseId = "VLwaveetray",
            kind = CatalogKind.Playlist)
        val state = HostSnapshot(currentTrack = song, playWhenReady = true,
            queueEntries = listOf(QueueEntry("wave-e-now", song), next), currentEntryId = "wave-e-now",
            queueRevision = 7, outputDeviceId = "hp",
            outputDevices = OutputDeviceState(listOf(headphones, tv)), speedDialPins = listOf(pin))

        assertEquals(OutputDeviceKind.Headphones, activeOutputKind(state))
        assertEquals(OutputDeviceKind.Headphones, activeOutputKind(state.copy(outputDeviceId = null)),
            "following the Windows default follows that endpoint's shape")
        assertEquals(OutputDeviceKind.Tv, activeOutputKind(state.copy(outputDeviceId = "tv")))
        assertEquals(OutputDeviceKind.Speaker, activeOutputKind(HostSnapshot()), "no enumerated output means the PC")
        assertEquals(listOf("wave-e-tray-next"), upNextEntries(state, 2).map { it.queueId })
        assertEquals(7L, miniPlayerPeek(state).revision)

        val calls = mutableListOf<String>()
        val scene = ImageComposeScene(360, 400, Density(1f), ui) {
            RiffTheme(true) {
                CompositionLocalProvider(LocalDesktopHost provides null,
                    LocalGlassStyle provides desktopGlassStyle(GlassQuality.Solid)) {
                    RiffTrayContent(state, { command -> calls += command::class.simpleName.orEmpty() }, {}, {})
                }
            }
        }
        try {
            val rig = Rig(scene, calls)
            rig.settle(12)
            assertTrue("Output device: Headphones" in rig.descriptions(), "${rig.descriptions()}")
            val text = scene.renderedText()
            assertTrue(text.any { it.startsWith("Up next") && "Wave E tray next" in it }, "the queue line: $text")
            assertTrue("Wave E tray mix" in text, "the Speed Dial jump: $text")
            rig.clickAndSettle("Play Wave E tray mix from Speed dial")
            assertEquals(listOf("BrowseProvider"), calls)
        } finally {
            scene.close()
        }
    }
}
