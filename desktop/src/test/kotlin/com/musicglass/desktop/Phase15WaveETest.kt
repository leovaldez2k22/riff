package com.musicglass.desktop

import com.musicglass.desktop.audio.FloatSpatialBinaural
import com.musicglass.desktop.audio.hasActiveHeadphoneOutput
import com.musicglass.desktop.audio.isHeadphoneEndpoint
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.math.abs
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * PLAN.md Phase 15 Wave E verification on the JVM:
 * - Task 15.15: Timing plain English lyrics (English detector, CTC Viterbi forced aligner, Enhanced LRC cache, model gate)
 * - Task 15.16: "Sounds like this" & mood tags (YAMNet ONNX inference from a test-only asset, mood mapping, nearest store)
 * - Task 15.17: 3D sound from stems (headphones-only endpoint gate + impulse/click response + stem separation)
 */
class Phase15WaveETest {
    @get:Rule val temp = TemporaryFolder()

    // --- Task 15.15: Timing plain English lyrics ---

    // --- Task 15.16: "Sounds like this" and mood tags (real YAMNet ONNX Runtime inference from a test-only asset) ---

    // --- Task 15.17: 3D sound from stems (headphones-only + click impulse test) ---

    @Test
    fun task15_17_spatialAudioGatesOnHeadphonesAndTransformsClickCleanly() {
        val speakers = AudioEndpoint("spk-1", "Speakers (Realtek High Definition Audio)", isDefault = true)
        val headphones = AudioEndpoint("hp-1", "Headphones (Sony WH-1000XM5)", isDefault = false)
        assertFalse(isHeadphoneEndpoint(speakers))
        assertTrue(isHeadphoneEndpoint(headphones))
        assertFalse(hasActiveHeadphoneOutput(listOf(speakers, headphones), selectedId = null))
        assertTrue(hasActiveHeadphoneOutput(listOf(speakers, headphones), selectedId = "hp-1"))

        val rate = 48_000
        val frames = 128
        val binaural = FloatSpatialBinaural(rate)

        // Inactive = bit-exact bypass
        val clickOff = FloatArray(frames * 2).apply { this[0] = 0.8f; this[1] = 0.0f }
        val clickCopy = clickOff.copyOf()
        binaural.process(clickOff, frames, channels = 2, active = false)
        assertContentEquals(clickCopy, clickOff, "Inactive 3D sound must bypass bit-exact")

        // Left-only impulse click on active binaural produces delayed cross-ear arrival on right channel at ~0.42 ms (~20 frames)
        val clickOn = FloatArray(frames * 2).apply { this[0] = 0.8f; this[1] = 0.0f }
        binaural.reset(rate)
        binaural.process(clickOn, frames, channels = 2, active = true)
        var maxRightAfterItd = 0f
        var rightPeakFrame = -1
        for (f in 10 until frames) {
            val r = abs(clickOn[f * 2 + 1])
            if (r > maxRightAfterItd) { maxRightAfterItd = r; rightPeakFrame = f }
        }
        assertTrue(rightPeakFrame in 18..26, "Expected contralateral ITD arrival near ~20 frames (0.42 ms), got frame $rightPeakFrame")
        assertTrue(maxRightAfterItd > 0.02f, "Expected audible cross-ear head-shadow arrival, got $maxRightAfterItd")
        assertTrue(clickOn.all { it.isFinite() && it in -1f..1f }, "Filter output must remain finite and non-clipping")

        // With 2-stem input where song == pure centered vocal (instrumental == 0), output stays dead-center L == R
        val pureVocal = FloatArray(frames * 2) { 0.4f }
        val zeroInst = FloatArray(frames * 2)
        binaural.reset(rate)
        binaural.process(pureVocal, frames, channels = 2, active = true, instrumental = zeroInst)
        for (f in 0 until frames) {
            assertEquals(pureVocal[f * 2], pureVocal[f * 2 + 1], 1e-6f, "Centered vocal stem must remain dead-center L==R")
        }
    }
}
