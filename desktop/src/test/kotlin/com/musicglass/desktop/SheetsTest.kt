package com.musicglass.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Rule
import org.junit.Test
import kotlin.test.*

/**
 * Night plan 5A (23 November 2026): the full player's Sleep timer and Playback speed sheets, offscreen. Each control is
 * pressed through its semantics action, as a screen reader or keyboard would, and the host's state is checked.
 */
class SheetsTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()

    private class Sheet(val scene: ImageComposeScene, val host: DesktopHost) {
        var frame = 0L
        suspend fun settle(frames: Int = 6) { repeat(frames) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L).close(); yield() } }
        fun nodes(): List<SemanticsNode> {
            fun walk(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap { walk(it.rootSemanticsNode) }
        }
        fun named(label: String): SemanticsNode? = nodes().firstOrNull { node ->
            node.config.contains(SemanticsActions.OnClick) && (
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == label })
        }
        suspend fun press(label: String) {
            val node = assertNotNull(named(label), "no pressable control named \"$label\"")
            node.config[SemanticsActions.OnClick].action?.invoke(); settle()
        }
        fun shows(text: String) = nodes().any { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text in it.text } }
        suspend fun until(what: String, test: () -> Boolean) {
            val deadline = System.currentTimeMillis() + 3_000
            while (!test()) { assertTrue(System.currentTimeMillis() < deadline, what); settle(1); Thread.sleep(10) }
        }
    }

    private fun sheet(ui: kotlin.coroutines.CoroutineContext, content: @androidx.compose.runtime.Composable () -> Unit): Sheet {
        val host = hosts.create()
        val scene = ImageComposeScene(1200, 900, Density(1f), ui) {
            CompositionLocalProvider(LocalDesktopHost provides host) { RiffTheme(false) { Column { content() } } }
        }
        return Sheet(scene, host)
    }

    @Test fun theSleepTimerSetsEveryModeKeepsTheChosenFadeAndTurnsOff() = withOffscreenUi { ui ->
        val s = sheet(ui) { SleepTimerTools() }
        try {
            s.settle(10)
            assertTrue(s.shows("Off"))
            assertNull(s.named("Turn off"), "no greyed Turn off while the timer is off (owner pass, 27 November 2026)")
            for (label in listOf("5m", "10m", "15m", "30m", "45m", "60m", "90m", "This song", "2 songs", "3 songs", "5 songs", "Queue end"))
                assertNotNull(s.named(label), "the sheet offers \"$label\"")

            val before = System.currentTimeMillis()
            s.press("30m")
            s.until("30 minutes is set") { s.host.state.value.sleep.mode == SleepMode.Deadline }
            val deadline = s.host.state.value.sleep.deadlineMs
            assertTrue(deadline in before + 30 * 60_000L..System.currentTimeMillis() + 30 * 60_000L, "deadline $deadline")
            assertEquals(15_000L, s.host.state.value.sleep.fadeMs, "the default fade is 15 seconds")
            s.until("the minutes left are shown") { s.shows("30 min left") }

            s.press("Fade 60s")
            s.until("the running timer takes the new fade") { s.host.state.value.sleep.fadeMs == 60_000L }
            assertEquals(deadline, s.host.state.value.sleep.deadlineMs, "changing the fade keeps the deadline")

            s.press("3 songs")
            s.until("three songs is set") { s.host.state.value.sleep.mode == SleepMode.Tracks }
            assertEquals(3, s.host.state.value.sleep.songsLeft); assertEquals(60_000L, s.host.state.value.sleep.fadeMs)
            s.until("the songs left are shown") { s.shows("3 songs left") }

            s.press("This song")
            s.until("one song is set") { s.host.state.value.sleep.songsLeft == 1 }

            s.press("Fade 0s"); s.press("Queue end")
            s.until("the end of the queue is set") { s.host.state.value.sleep.mode == SleepMode.Queue }
            assertEquals(0L, s.host.state.value.sleep.fadeMs, "no fade was chosen")
            s.until("the queue end is shown") { s.shows("Stops at the end of this queue") }

            s.press("Turn off")
            s.until("the timer is off") { s.host.state.value.sleep.mode == SleepMode.Off }
            s.until("Off is shown") { s.shows("Off") }
        } finally { s.scene.close() }
    }

    @Test fun choosingAFadeWhileOffSetsNoTimer() = withOffscreenUi { ui ->
        val s = sheet(ui) { SleepTimerTools() }
        try {
            s.settle(10)
            s.press("Fade 30s"); s.settle(10)
            assertEquals(SleepMode.Off, s.host.state.value.sleep.mode)
            s.press("5m")
            s.until("five minutes is set") { s.host.state.value.sleep.mode == SleepMode.Deadline }
            assertEquals(30_000L, s.host.state.value.sleep.fadeMs, "the fade chosen beforehand is used")
        } finally { s.scene.close() }
    }

    @Test fun customMinutesSetsDeadlineAndRejectsOutOfRangeValues() = withOffscreenUi { ui ->
        val s = sheet(ui) { SleepTimerTools() }
        try {
            s.settle(10)
            val field = assertNotNull(
                s.nodes().firstOrNull { node ->
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == "Custom minutes (1 to 1440)" }
                },
                "custom minutes input field should exist",
            )
            val setText = assertNotNull(field.config.getOrNull(SemanticsActions.SetText)?.action, "SetText action expected")
            setText.invoke(androidx.compose.ui.text.AnnotatedString("0"))
            s.settle(4)
            assertTrue(s.named("Set timer")?.config?.contains(SemanticsProperties.Disabled) == true, "0 minutes must be disabled")

            setText.invoke(androidx.compose.ui.text.AnnotatedString("1441"))
            s.settle(4)
            assertTrue(s.named("Set timer")?.config?.contains(SemanticsProperties.Disabled) == true, ">1440 minutes must be disabled")

            val before = System.currentTimeMillis()
            setText.invoke(androidx.compose.ui.text.AnnotatedString("25"))
            s.settle(4)
            assertFalse(s.named("Set timer")?.config?.contains(SemanticsProperties.Disabled) == true, "25 minutes must be enabled")
            s.press("Set timer")
            s.until("25 minutes is set") { s.host.state.value.sleep.mode == SleepMode.Deadline }
            val deadline = s.host.state.value.sleep.deadlineMs
            assertTrue(deadline in before + 25 * 60_000L..System.currentTimeMillis() + 25 * 60_000L, "deadline $deadline")
        } finally { s.scene.close() }
    }

    @Test fun thePlaybackSpeedSheetOffersFivePresetsAndSafePitchSteps() = withOffscreenUi { ui ->
        val s = sheet(ui) { PlaybackSpeedControls() }
        try {
            s.settle(10)
            assertTrue(s.shows("Playback speed · 1×"))
            for (label in listOf("0.75×", "1×", "1.25×", "1.5×", "2×")) assertNotNull(s.named(label), "the sheet offers $label")
            assertFalse(s.shows("Speed changes preserve pitch"))
            assertTrue(s.shows("Pitch (Key) · "))
        } finally { s.scene.close() }
    }
}
