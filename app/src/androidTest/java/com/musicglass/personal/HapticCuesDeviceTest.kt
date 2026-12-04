package com.musicglass.personal

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Android 11 says it supports every primitive, then throws at the low tick, which came with Android 12. */
@RunWith(AndroidJUnit4::class)
class HapticCuesDeviceTest {
    @Test fun noCueCanStopTheApp() {
        val player = SystemHapticPlayer(InstrumentationRegistry.getInstrumentation().targetContext)
        val failed = HapticCue.entries.mapNotNull { cue -> runCatching { player.play(cue, HapticStrength.Light) }.exceptionOrNull()?.let { "$cue: ${it.message}" } }
        assertTrue(failed.joinToString("\n"), failed.isEmpty())
    }
}
