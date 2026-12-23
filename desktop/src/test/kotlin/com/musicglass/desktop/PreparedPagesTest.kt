package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import kotlin.test.*

/** D5 (23 December 2026): pages made ready out of sight while Riff is idle. */
@OptIn(ExperimentalComposeUiApi::class)
class PreparedPagesTest {
    private fun home() = NavEntry(WorkspaceRoute.Home, RouteArgs(), "home")

    private suspend fun ImageComposeScene.run(ms: Long, until: () -> Boolean = { false }, each: () -> Unit = {}) {
        val end = System.nanoTime() + ms * 1_000_000
        while (System.nanoTime() < end && !until()) { each(); Snapshot.sendApplyNotifications(); render(System.nanoTime()).close(); yield(); Thread.sleep(8) }
    }

    @Test fun settingsIsReadyBeforeItsFirstVisit() = withOffscreenUi { ui ->
        PlayerGhostDraw.markFinished()
        val built = ArrayList<WorkspaceRoute>(); val shown = mutableStateOf(home())
        val scene = ImageComposeScene(300, 200, Density(1f), ui) {
            RouteHost(shown.value, remember { mutableStateOf(HostSnapshot()) }) { page, _ -> remember { built += page.route }; RiffText(page.route.name) }
        }
        try {
            scene.run(20_000, { WorkspaceRoute.Settings in built })
            assertEquals(PREPARED_ROUTES, built, "each page is built once, Settings last")
            scene.run(100)
            assertEquals(listOf(WorkspaceRoute.Home.name), scene.renderedText(), "a screen reader finds only the page on screen")
            shown.value = NavEntry(WorkspaceRoute.Settings, RouteArgs(), "settings"); scene.run(600)
            assertEquals(listOf(WorkspaceRoute.Settings.name), scene.renderedText())
            assertEquals(PREPARED_ROUTES, built, "the visit builds nothing")
        } finally { scene.close() }
    }

    @Test fun nothingIsPreparedWhileTheListenerScrolls() = withOffscreenUi { ui ->
        PlayerGhostDraw.markFinished()
        val built = ArrayList<WorkspaceRoute>()
        val scene = ImageComposeScene(300, 200, Density(1f), ui) {
            RouteHost(remember { home() }, remember { mutableStateOf(HostSnapshot()) }) { page, _ -> remember { built += page.route }; Box(Modifier.fillMaxSize()) }
        }
        try {
            scene.run(3_500) { scene.sendPointerEvent(PointerEventType.Scroll, Offset(150f, 100f), scrollDelta = Offset(0f, 1f)) }
            assertEquals(listOf(WorkspaceRoute.Home), built)
            scene.run(10_000, { built.size > 1 })
            assertTrue(built.size > 1, "the building starts once the scrolling stops")
        } finally { scene.close() }
    }
}
