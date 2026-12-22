@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.yield
import org.junit.Rule
import kotlin.test.*

/** Desktop list J1 (22 December 2026): the bars on the current song asked for every frame while it was paused. */
class PlayingBarsTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()

    private fun frames(change: (HostSnapshot) -> HostSnapshot): Int {
        val host = hosts.create()
        val context = DesktopHost::class.java.getDeclaredField("context").apply { isAccessible = true }.get(host) as HostContext
        context.mutableState.value = change(context.mutableState.value)
        var asked = 0
        withOffscreenUi { ui ->
            val scene = ImageComposeScene(80, 80, Density(1f), ui) {
                RiffTheme(false) { CompositionLocalProvider(LocalDesktopHost provides host) { Box(Modifier.size(48.dp)) { PlayingBars() } } }
            }
            try {
                var frame = 0L
                suspend fun draw() { Snapshot.sendApplyNotifications(); yield(); scene.render(++frame * 16_666_667).close() }
                repeat(40) { draw() } // past the settling
                repeat(30) { draw(); if (scene.hasInvalidations()) asked++ }
            } finally { scene.close() }
        }
        return asked
    }

    @Test fun theBarsMoveOnlyWhileTheSongIsHeardAndSeen() {
        assertTrue(frames { it.copy(playWhenReady = true) } >= 28, "they move while it plays")
        assertEquals(0, frames { it.copy(playWhenReady = false) }, "and rest while it is paused")
        assertEquals(0, frames { it.copy(playWhenReady = true, playerOpen = true) }, "and under the full player")
    }
}
