package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import kotlin.test.*

/** What clicking through the installed app found on 28 December 2026, second round. */
class SecondClickThroughTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()

    /** The pointer leaves in one jump, as a quick hand does: the hint used to stay on screen, and the next stood beside it. */
    @Test fun aHintGoesWithThePointer() = runBlocking {
        val scene = ImageComposeScene(400, 300, Density(1f), coroutineContext) {
            RiffTheme(true) {
                Box(Modifier.fillMaxSize()) { Box(Modifier.offset(180.dp, 150.dp)) { RiffTooltip("Warm words") { Box(Modifier.size(40.dp)) } } }
            }
        }
        var tick = 0L
        suspend fun frames(ms: Long) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end) { Snapshot.sendApplyNotifications(); scene.render(tick++ * 16_000_000).close(); delay(10) } }
        fun shown() = scene.renderedText().any { "Warm words" in it }
        try {
            frames(50)
            val on = Offset(200f, 170f); val off = Offset(20f, 20f); val wait = RiffDesktop.tooltipDelayMs.toLong() + 400
            scene.sendPointerEvent(PointerEventType.Move, off); scene.sendPointerEvent(PointerEventType.Move, on); frames(wait)
            assertTrue(shown(), "a resting pointer brings the hint")
            scene.sendPointerEvent(PointerEventType.Move, off); frames(100)
            assertFalse(shown(), "it goes with the pointer")
            scene.sendPointerEvent(PointerEventType.Move, on); frames(wait); assertTrue(shown())
            scene.sendPointerEvent(PointerEventType.Press, on, buttons = PointerButtons(isPrimaryPressed = true))
            scene.sendPointerEvent(PointerEventType.Release, on, buttons = PointerButtons())
            scene.sendPointerEvent(PointerEventType.Move, on + Offset(2f, 0f)); frames(wait)
            assertFalse(shown(), "a click ends it until the pointer comes back")
        } finally { scene.close() }
    }

    @Test fun aPodcastOpensOnItsOwnPageFromAnywhere() {
        val directory = kotlin.io.path.createTempDirectory("riff-show-").toFile()
        DesktopHost(directory = directory, audioBridge = testAudioBridge(directory), executor = Executor { it.run() }, audioExecutor = Executor { it.run() },
            initialState = HostSnapshot(searchSuggestionsEnabled = false), enableDataLayer = false, describeSource = { key, _ -> DurableAudioSource.Provider(key) },
            searchProvider = { emptyList() }).use { host ->
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Search))
            host.dispatch(DesktopCommand.BrowseProvider("MPSPPLshow"))
            assertEquals(WorkspaceRoute.Podcasts, host.snapshot.currentRoute)
            assertEquals("MPSPPLshow", host.snapshot.podcastShow?.id); assertTrue(host.snapshot.podcastShow!!.away)
            host.dispatch(DesktopCommand.OpenPodcastShow(null)); host.dispatch(DesktopCommand.NavigateBack)
            assertEquals(WorkspaceRoute.Search, host.snapshot.currentRoute, "back is where it was opened")
            host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Podcasts)); host.dispatch(DesktopCommand.OpenPodcastShow("MPSPPLshow"))
            assertFalse(host.snapshot.podcastShow!!.away, "from Podcasts itself, back is Podcasts")
            host.dispatch(DesktopCommand.OpenPodcastShow(null)); host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Podcasts))
            assertEquals(WantedShow(""), host.snapshot.podcastShow, "a second click on the rail asks for Podcasts itself")
            host.dispatch(DesktopCommand.OpenPodcastShow(null)); host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Home)); host.dispatch(DesktopCommand.SetRoute(WorkspaceRoute.Podcasts))
            assertEquals(WantedShow("", away = true), host.snapshot.podcastShow)
        }
    }
}
