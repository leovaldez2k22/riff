package com.musicglass.personal

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricTimingTest {
    @Test fun timeableLinesKeepOnlyLinesTheModelCanSpell() {
        val doc = LyricsDocument("plain", "", listOf("Hello there", "", "   ", "♪", "1, 2, 3", "Señor").map { LyricLine(-1, -1, it) })
        // Digits alone have no letter the model spells; the aligner would drop them, so they are not timeable.
        assertEquals(listOf("Hello there", "Señor"), timeableLyricLines(doc))
    }

    @Test fun logSoftmaxSumsToOneAndKeepsOrder() {
        val out = logSoftmax(floatArrayOf(1f, 3f, -2f, 0f))
        assertEquals(1.0, out.sumOf { exp(it.toDouble()) }, 1e-5)
        assertTrue(out[1] > out[0] && out[0] > out[3] && out[3] > out[2])
    }

    @Test fun normalisedWindowHasZeroMeanAndUnitVariance() {
        val w = FloatArray(16_000) { (0.3 + 0.1 * sin(2 * PI * 440 * it / 16_000)).toFloat() }
        val n = normalisedForCtc(w)
        assertEquals(0.0, n.average(), 1e-4)
        assertEquals(1.0, n.sumOf { it.toDouble() * it } / n.size, 1e-3)
    }

    /** Each frame comes from the one window whose own 20 s hold it, read with up to 1 s of context either side. */
    @Test fun framesOverSongComeFromTheWindowThatOwnsThem() {
        val seconds = 47
        val audio = FloatArray(seconds * LYRIC_MODEL_RATE)
        val windows = ArrayList<Pair<Int, Int>>()
        var offset = 0
        val frames = ctcFramesOverSong(audio, vocabSize = 4) { window ->
            // Tag each frame with the window it came from: the window's index in column 1.
            val tag = windows.size.toFloat()
            windows += offset to window.size
            offset += 20 * LYRIC_MODEL_RATE
            Array(window.size / LYRIC_MODEL_HOP) { floatArrayOf(0f, tag, 0f, 0f) }
        }
        assertEquals(audio.size / LYRIC_MODEL_HOP, frames.size)
        assertEquals(3, windows.size)
        assertEquals(21 * LYRIC_MODEL_RATE, windows[0].second) // no context before the song's start
        assertEquals(22 * LYRIC_MODEL_RATE, windows[1].second)
        val perWindow = 20_000 / LYRIC_FRAME_MS.toInt()
        assertEquals(0f, frames[0][1]); assertEquals(0f, frames[perWindow - 1][1])
        assertEquals(1f, frames[perWindow][1]); assertEquals(1f, frames[2 * perWindow - 1][1])
        assertEquals(2f, frames[2 * perWindow][1]); assertEquals(2f, frames.last()[1])
    }

    /** The song less its instrumental leaves the voice, at 16 kHz and in time. */
    @Test fun vocalsAreTheSongLessItsInstrumental() {
        val rate = 48_000; val seconds = 2
        val band = FloatArray(rate * seconds) { (0.4 * sin(2 * PI * 110 * it / rate)).toFloat() }
        val voice = FloatArray(rate * seconds) { if (it in rate / 2 until rate) (0.3 * sin(2 * PI * 500 * it / rate)).toFloat() else 0f }
        val song = ShortArray(2 * rate * seconds) { i -> ((band[i / 2] + voice[i / 2]) * 32767).toInt().toShort() }
        val reader = VocalsAt16k(rate, 2) { f, _ -> if (f < band.size) band[f.toInt()] else 0f }
        var at = 0
        while (at < song.size) { val c = minOf(9_600, song.size - at); reader.add(song.copyOfRange(at, at + c), c); at += c }
        val out = reader.finish()
        assertEquals(LYRIC_MODEL_RATE * seconds.toDouble(), out.size.toDouble(), 64.0)
        fun rms(from: Double, to: Double) = out.slice((from * LYRIC_MODEL_RATE).toInt() until (to * LYRIC_MODEL_RATE).toInt())
            .let { s -> kotlin.math.sqrt(s.sumOf { it.toDouble() * it } / s.size) }
        assertTrue("silent before the voice", rms(0.05, 0.45) < 0.005)
        assertTrue("the voice is there", abs(rms(0.55, 0.95) - 0.3 / kotlin.math.sqrt(2.0)) < 0.02)
        assertTrue("silent after it", rms(1.05, 1.9) < 0.005)
    }
}
