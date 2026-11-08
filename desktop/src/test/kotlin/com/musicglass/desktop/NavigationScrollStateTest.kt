package com.musicglass.desktop

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.*

class NavigationScrollStateTest {
    @Test
    fun scrollReturnsOnBackAndFromMiniAndRetiredEntriesAreDiscardedOffscreen() {
        assertTrue(java.awt.Window.getWindows().isEmpty())
        val selected = mutableStateOf("album")
        val retained = mutableStateOf(setOf("album", "artist"))
        val main = mutableStateOf(true)
        var current: ScrollState? = null
        var frame = 0L
        val scene = ImageComposeScene(200, 200, Density(1f), Dispatchers.Unconfined) {
            val holder = rememberNavigationStateHolder(retained.value)
            if (main.value) holder.SaveableStateProvider(selected.value) {
                val scroll = rememberScrollState()
                SideEffect { current = scroll }
                Column(Modifier.height(100.dp).verticalScroll(scroll)) {
                    Spacer(Modifier.height(2000.dp))
                }
            }
        }
        try {
            fun render() { repeat(3) { Snapshot.sendApplyNotifications(); scene.render(frame++ * 16_000_000L) } }
            render()
            runBlocking { checkNotNull(current).scrollTo(120) }
            render()
            selected.value = "artist"
            render()
            assertEquals(0, current?.value)
            runBlocking { checkNotNull(current).scrollTo(60) }
            selected.value = "album"
            render()
            assertEquals(120, current?.value)
            main.value = false
            render()
            main.value = true
            render()
            assertEquals(120, current?.value)
            selected.value = "artist"
            retained.value = setOf("artist")
            render()
            assertEquals(60, current?.value)
            retained.value = setOf("album", "artist")
            selected.value = "album"
            render()
            assertEquals(0, current?.value)
        } finally {
            scene.close()
        }
        assertTrue(java.awt.Window.getWindows().isEmpty(), "offscreen navigation opened a window")
    }
}
