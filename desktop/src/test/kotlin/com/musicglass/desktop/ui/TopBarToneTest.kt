package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Owner, 20 November (bug 6): the top bar's band follows the album or playlist page under it. */
class TopBarToneTest {
    @Test fun aPageLendsItsToneWhileShownAndTakesItBackWhenLeft() {
        val bar = TopBarTone()
        var page by mutableStateOf<Color?>(Color.Red)
        val scene = ImageComposeScene(50, 50, Density(1f)) {
            CompositionLocalProvider(LocalTopBarTone provides bar) { page?.let { ShareToneWithTopBar(it) } }
        }
        fun frame() { Snapshot.sendApplyNotifications(); scene.render().close() }
        try {
            frame(); assertEquals(Color.Red, bar.color)
            page = Color.Blue; frame(); assertEquals(Color.Blue, bar.color, "a new album's tone follows")
            page = null; frame(); assertNull(bar.color, "leaving the page gives the band back its black")
        } finally { scene.close() }
    }

    @Test fun theBandFadesInTheGivenColour() {
        val stops = edgeFadeStops(.8f, Color.Red)
        assertEquals(Color.Red.copy(alpha = .8f), stops.first().second)
        assertEquals(0f, stops.last().second.alpha)
    }
}
