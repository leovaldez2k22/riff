package com.musicglass.desktop.automix

import com.musicglass.desktop.PcmDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

/**
 * The full player's song shapes (owner, 19 November, picks 6 and 8): where a song's energy clearly changes, a best-guess
 * name for each part, the tempo's spin, and the small file that carries them from the audio worker to the screen.
 */
class SongShapeTest {
    @get:Rule val folder = TemporaryFolder()

    /** A pop song's loudness, second by second: (seconds, dB) per part. */
    private val pop = listOf(15 to -30f, 30 to -20f, 25 to -13f, 30 to -20f, 25 to -13f, 20 to -25f, 25 to -13f, 15 to -30f)
    private fun loudness(parts: List<Pair<Int, Float>>) = parts.flatMap { (seconds, db) -> List(seconds) { db } }.toFloatArray()

    @Test fun aPopSongSplitsWhereItsEnergyChangesAndThePartsGetGuessedNames() {
        val db = loudness(pop)
        val sections = songSections(db, db.size * 1000L)
        assertEquals(listOf("Intro", "Verse", "Chorus", "Verse", "Chorus", "Bridge", "Chorus", "Outro"), sections.map { it.name })
        val expected = pop.runningFold(0) { at, part -> at + part.first }.dropLast(1).map { it * 1000L }
        sections.zip(expected).forEach { (section, at) ->
            assertTrue("${section.name} starts near ${at / 1000} s, not ${section.startMs / 1000} s", abs(section.startMs - at) <= 2_000)
        }
    }

    @Test fun aSongWithoutClearChangesIsOneUnnamedPartAndHasNoRings() {
        val db = FloatArray(200) { -15f + (it % 3) * .4f }
        assertEquals(listOf(SongSection(0, "Song")), songSections(db, 200_000))
    }

    @Test fun theRecordTurnsOnceEveryTwoBarsAndFallsBackTo15() {
        assertEquals(15f, turntableRpm(120.0), .01f)
        assertEquals(15f, turntableRpm(null), .01f)
        assertEquals(22f, turntableRpm(240.0), .01f)
        assertEquals(10f, turntableRpm(60.0), .01f)
    }

    @Test fun theEngineAndTheScreenNameAStreamedSongTheSameWay() {
        val key = songShapeKey("youtube:abcdefghijk")
        assertEquals("yt-abcdefghijk", key)
        assertEquals(key, songShapeKey("riff-music:account_1:abcdefghijk"))
        assertNull(songShapeKey("https://example.com/a.mp3"))
        val file = folder.newFile("song.flac")
        assertEquals(songShapeKey(file.path), songShapeKey(file.toURI().toString()))
    }

    @Test fun aShapeSurvivesTheTripThroughItsFile() {
        val store = SongShapeStore(folder.newFolder("song-shapes"))
        val shape = SongShape(185_000, 128.0, loudness(pop), listOf(SongSection(0, "Intro"), SongSection(15_000, "Verse")))
        store.write("yt-abcdefghijk", shape)
        assertEquals(shape, store.read("yt-abcdefghijk"))
        assertNull(store.read("yt-missingsong"))
    }

    @Test fun measuringADecodedSongFindsItsLoudnessAndParts() {
        // 20 s quiet, 30 s loud, 20 s quiet: a 440 Hz tone at -32, -12 and -32 dB.
        val parts = listOf(20 to -32f, 30 to -12f, 20 to -32f)
        val shape = measureSongShape(ToneDecoder(parts))
        assertEquals(70, shape.loudnessDb.size)
        assertEquals(-12f - 3f, shape.loudnessDb[30], 1f) // A sine's RMS sits 3 dB under its peak.
        assertEquals(3, shape.sections.size)
        shape.sections.zip(listOf(0L, 20_000L, 50_000L)).forEach { (section, at) ->
            assertTrue("a part starts near ${at / 1000} s, not ${section.startMs / 1000} s", abs(section.startMs - at) <= 2_000)
        }
        assertEquals(listOf("Intro", "Chorus", "Outro"), shape.sections.map { it.name })
        val loud = shape.loudnessShare()
        assertTrue("the loud part is the loudest share", loud[30] > .9f && loud[5] < .1f)
    }

    /** Stereo 48 kHz floats: a tone whose peak follows [parts] (seconds, dB). */
    private class ToneDecoder(private val parts: List<Pair<Int, Float>>) : PcmDecoder {
        override val durationMs = parts.sumOf { it.first } * 1000L
        private var frame = 0L
        override fun read(target: FloatArray, frames: Int): Int {
            val total = durationMs * 48
            val count = minOf(frames.toLong(), total - frame).toInt()
            for (i in 0 until count) {
                val second = ((frame + i) / 48_000).toInt()
                var at = 0; var db = parts.last().second
                for ((seconds, level) in parts) { if (second < at + seconds) { db = level; break }; at += seconds }
                val value = (10.0.pow(db / 20.0) * sin(2 * PI * 440 * (frame + i) / 48_000.0)).toFloat()
                target[i * 2] = value; target[i * 2 + 1] = value
            }
            frame += count
            return count
        }
        override fun seek(frame: Long): Long { this.frame = frame; return frame }
        override fun close() {}
    }
}
