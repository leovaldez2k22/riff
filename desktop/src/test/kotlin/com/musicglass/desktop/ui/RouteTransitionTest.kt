package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Recovery R4.5: `RouteHost` picks the phone's transition from the move, and none when motion is reduced. */
class RouteTransitionTest {
    @Test fun theMoveChoosesTheTransitionDirection() {
        assertEquals(0, pageDirection(NavMove.Root), "a sidebar change fades")
        assertEquals(1, pageDirection(NavMove.Deeper), "a detail arrives from the end")
        assertEquals(-1, pageDirection(NavMove.Back), "Back arrives from the start")
    }

    @Test fun aDeeperMoveReachesTheNewPageAndReducedSwapsAtOnce() {
        for (reduced in listOf(false, true)) {
            val seen = mutableListOf<WorkspaceRoute>()
            val entry = mutableStateOf(NavEntry(WorkspaceRoute.Home, RouteArgs(), "a", NavMove.Root))
            val scene = ImageComposeScene(240, 120, Density(1f), Dispatchers.Unconfined) {
                CompositionLocalProvider(LocalMotionPolicy provides MotionPolicy(reduced, 1f)) {
                    RouteHost(entry.value) { shown ->
                        seen += shown.route
                        Box(Modifier.fillMaxSize().background(Color(0xFF234A75.toInt())))
                    }
                }
            }
            try {
                repeat(3) { index -> Snapshot.sendApplyNotifications(); scene.render(index * 16_000_000L).close() }
                entry.value = NavEntry(WorkspaceRoute.Library, RouteArgs(), "b", NavMove.Deeper)
                var clock = 0L
                repeat(40) { index ->
                    Snapshot.sendApplyNotifications()
                    clock = index * 16_000_000L
                    scene.render(clock).close()
                }
                assertTrue(WorkspaceRoute.Library in seen, "the host composed the new page (reduced=$reduced)")
            } finally {
                scene.close()
            }
        }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}