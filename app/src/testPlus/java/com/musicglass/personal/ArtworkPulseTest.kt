package com.musicglass.personal

import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/** Stage 1 (Riff+): ref-counted VisualizerTap and post-EQ bass pulse reader (zero mic access). */
class ArtworkPulseTest {
    @After fun tearDown() {
        repeat(8) { VisualizerTap.release() }
    }

    @Test fun visualizerTapRefCountKeepsRingAliveUntilLastReaderReleases() {
        assertFalse(VisualizerTap.active)
        VisualizerTap.acquire()
        VisualizerTap.acquire()
        assertTrue(VisualizerTap.active)
        VisualizerTap.release()
        assertTrue("Still active while one reader holds the tap", VisualizerTap.active)
        VisualizerTap.release()
        assertFalse("Inactive after last reader releases", VisualizerTap.active)
        // Extra release is a safe no-op.
        VisualizerTap.release()
        assertFalse(VisualizerTap.active)
    }

    @Test fun bassPulseRespondsStronglyTo80HzBassAndRejectsHighFrequencies() {
        val sampleRate = 48_000
        val low = FloatArray(1024) { i -> (0.8 * sin(2.0 * PI * 80.0 * i / sampleRate)).toFloat() }
        val high = FloatArray(1024) { i -> (0.8 * sin(2.0 * PI * 6000.0 * i / sampleRate)).toFloat() }

        val bassReader = BassPulseReader()
        var bassPeak = 0f
        repeat(6) { bassPeak = maxOf(bassPeak, bassReader.process(low, sampleRate)) }

        val highReader = BassPulseReader()
        var highPeak = 0f
        repeat(6) { highPeak = maxOf(highPeak, highReader.process(high, sampleRate)) }

        assertTrue("80 Hz bass should produce strong pulse ($bassPeak)", bassPeak > 0.6f)
        assertTrue("6 kHz treble should be heavily attenuated by 140 Hz LPF ($highPeak vs $bassPeak)", highPeak < bassPeak * 0.4f)

        // Decay smoothly returns toward 0 on pause.
        var after = bassPeak
        repeat(40) { after = bassReader.decay() }
        assertEquals(0f, after, 0.01f)
    }

    @Test fun visualizerTapFeedsPostEqPcmWithoutMovingBufferPosition() {
        VisualizerTap.acquire()
        val buf = ByteBuffer.allocate(2048).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 512) {
            val s = (16000.0 * sin(2.0 * PI * 90.0 * i / 48000.0)).toInt().toShort()
            buf.putShort(s).putShort(s)
        }
        buf.flip()
        val posBefore = buf.position()
        VisualizerTap.feed(buf, channels = 2, rate = 48_000)
        assertEquals(posBefore, buf.position())
        assertTrue(VisualizerTap.written >= 512L)
        val out = FloatArray(512)
        assertTrue(VisualizerTap.latest(out))
        assertTrue(out.any { it != 0f })
    }
}
