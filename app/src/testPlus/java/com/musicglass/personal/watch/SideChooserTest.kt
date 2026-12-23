package com.musicglass.personal.watch

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the chooser's halves are, and which one a finger is on. */
class SideChooserTest {
    @Test fun aFingerOnAnIconChoosesThatSide() = listOf(1080f to 2400f, 1080f to 1920f, 1600f to 2560f, 2400f to 1080f).forEach { (w, h) ->
        val places = chooserPlaces(h / w, 1f, 0f, null, 0f, 0f)
        AppSide.entries.forEach { side -> val at = places.of(side); val x = (at[0] + 1) / 2 * w; val y = h / 2 - at[1] * w / 2
            assertTrue("$side $x $y on $w x $h", x in 0f..w && y in 0f..h); assertEquals(side, chooserHalf(Offset(x, y), w, h)) }
    }
    @Test fun theDivideIsSlantedUprightAndStraightOnAWideScreen() {
        assertEquals(AppSide.Listen, chooserHalf(Offset(1070f, 1300f), 1080f, 2400f)); assertEquals(AppSide.Watch, chooserHalf(Offset(10f, 1300f), 1080f, 2400f))
        assertEquals(AppSide.Listen, chooserHalf(Offset(1000f, 1000f), 2400f, 1080f)); assertEquals(AppSide.Watch, chooserHalf(Offset(1400f, 10f), 2400f, 1080f))
    }
    @Test fun theChosenHalfTakesTheScreen() = AppSide.entries.forEach { side ->
        val places = chooserPlaces(2.2f, 1f, 1f, side, 0f, 0f); val won = places.of(side)
        assertEquals(0f, won[0], .001f); assertEquals(.1f, won[1], .001f); assertTrue(won[2] > 1f); assertTrue(places.shift * (if (side == AppSide.Listen) -1 else 1) > 3f)
    }
    @Test fun closedBothHalvesAreOffTheScreen() { val places = chooserPlaces(2.2f, 0f, 0f, null, 0f, 0f); assertTrue(places.listen[1] - places.listen[2] > 2.2f); assertTrue(places.watch[1] + places.watch[2] < -2.2f) }
}
