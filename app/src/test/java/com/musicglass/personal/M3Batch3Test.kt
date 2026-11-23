package com.musicglass.personal

import android.content.Context
import android.media.audiofx.AudioEffect
import android.media.audiofx.LoudnessEnhancer
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** M3 batch 3 regressions: M1–M6 (playback, queue, crossfade, DeckMix, AudioTransitionCoordinator, AudioSessionEffects). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M3Batch3Test {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun m1_and_m4_crossfaderAbandonsOnNextTrackSwapAndGuardsFinallyCleanup() {
        val src = File("src/main/java/com/musicglass/personal/Crossfade.kt").readText()
        assertTrue("M1: abandoned() must check whether nextMediaItem changed mid-blend",
            src.contains("nextId") && src.contains("main.nextMediaItemIndex"))
        assertTrue("M4: blend() finally must guard shared deck/lanes/echo cleanup by blend sequence",
            src.contains("blendSeq") && src.contains("if (blendSeq == myBlend)"))
    }

    @Test fun m2_autoEntriesUsesConcurrentSet() {
        val field = QueueCoordinator::class.java.getDeclaredField("autoEntries").apply { isAccessible = true }
        val src = File("src/main/java/com/musicglass/personal/QueueCoordinator.kt").readText()
        assertTrue("M2: autoEntries should be a concurrent set, not unsynchronized hashSetOf",
            src.contains("ConcurrentHashMap.newKeySet<String>()"))
        assertEquals(ConcurrentHashMap.KeySetView::class.java, field.type)
    }

    @Test fun m3_deckFeederStopsWhenPlanClearedByAbandon() {
        val src = File("src/main/java/com/musicglass/personal/DeckMix.kt").readText()
        assertTrue("M3: startFeeder must stop when output.plan == null",
            src.contains("output.plan != null && (mode == Mode.HELD"))
        assertTrue("M3: abandon() must also cancel feeding on an active reissued track",
            src.contains("track?.cancelFeed()"))
    }

    @Test fun m5_audioTransitionCoordinatorGatesInFlightAnalysisByEpoch() {
        val src = File("src/main/java/com/musicglass/personal/AudioTransitionCoordinator.kt").readText()
        assertTrue("M5: mode switch must bump analysisEpoch and discard stale Smart analyses",
            src.contains("analysisEpoch") && src.contains("if (epoch != analysisEpoch)"))
    }

    @Test fun m6_audioSessionEffectsDisablesLoudnessEnhancerWhenHasControlIsFalse() {
        val fallback = PcmVolumeBoost()
        val effects = AudioSessionEffects(context, fallback)
        var enabledState = false
        val fakeEnhancer = object : LoudnessEnhancer(0) {
            override fun setTargetGain(gainmB: Int) {}
            override fun setEnabled(enabled: Boolean): Int {
                enabledState = enabled
                return AudioEffect.SUCCESS
            }
            override fun hasControl(): Boolean = false
        }
        val field = AudioSessionEffects::class.java.getDeclaredField("enhancer").apply { isAccessible = true }
        field.set(effects, fakeEnhancer)

        effects.setGain(2f)
        assertEquals("PCM fallback should take over when hasControl() is false", 2f, fallback.targetGain, 1e-4f)
        assertFalse("LoudnessEnhancer must be disabled when falling back to PCM boost", enabledState)
    }
}
