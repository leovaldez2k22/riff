package com.musicglass.personal

import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** With the status bar away, pages still keep clear of a camera in the screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36])
class SparingTest {
    private fun top(bar: Int, camera: Int) = sparing(WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, bar, 0, 0)).setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(0, camera, 0, 0))
        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 40)).build(), 10)
    @Test fun theBarCountsWhileItShows() = assertEquals(80, top(80, 60).getInsets(WindowInsetsCompat.Type.statusBars()).top)
    @Test fun thenTheCameraAndNeverNothing() {
        assertEquals(60, top(0, 60).getInsets(WindowInsetsCompat.Type.statusBars()).top); assertEquals(10, top(0, 0).getInsets(WindowInsetsCompat.Type.statusBars()).top)
        assertEquals("The bottom is left as it is", 40, top(0, 60).getInsets(WindowInsetsCompat.Type.navigationBars()).bottom)
    }
}
