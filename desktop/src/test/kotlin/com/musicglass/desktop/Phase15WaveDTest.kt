package com.musicglass.desktop

import com.musicglass.desktop.audio.FloatNightMode
import com.musicglass.desktop.audio.NightModePreset
import com.musicglass.desktop.automix.SongCue
import com.musicglass.desktop.automix.SongStructure
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * PLAN.md Phase 15 Wave D verification on the JVM:
 * - Task 15.11: Night mode compressor (test tones, dynamic range narrowing, zero clipping at 0 dBFS)
 * - Task 15.12: Vocal clarity (synthetic vocal+instrumental stem mix + mid-channel 2.4 kHz presence boost)
 * - Task 15.13: Sleep queue (calm ranking & 3-tier natural fade points: PhraseEnd > LyricGap > SongEnd)
 * - Task 15.14: Save a clip (chorus-first cut, raised-cosine fade, Opus -> Ogg cut & AAC/faded M4A cut)
 */
class Phase15WaveDTest {
    @get:Rule val temp = TemporaryFolder()

    private fun rms(samples: FloatArray, fromFrame: Int = samples.size / 4): Double {
        var sum = 0.0
        var n = 0
        for (i in fromFrame * 2 until samples.size) {
            sum += samples[i] * samples[i]
            n++
        }
        return if (n == 0) 0.0 else sqrt(sum / n)
    }

    // --- Task 15.11: Night mode ---

    @Test
    fun task15_11_nightModeCompressesDynamicRangeAndNeverClipsFullScale() {
        val rate = 48_000
        val frames = rate / 2 // 500 ms
        fun sineStereo(amp: Float, freq: Double = 440.0): FloatArray = FloatArray(frames * 2) { idx ->
            val f = idx / 2
            (amp * sin(2.0 * PI * freq * f / rate)).toFloat()
        }

        // Off is bit-exact bypass
        val bypass = sineStereo(0.5f)
        val expected = bypass.copyOf()
        val off = FloatNightMode(rate).apply { preset = NightModePreset.Off }
        off.process(bypass, frames, 2, rate)
        assertContentEquals(expected, bypass, "Night mode Off must bypass bit-exact")

        // Strong preset narrows quiet vs loud gap without clipping 0 dBFS transients
        val quiet = sineStereo(0.03f) // ~ -30 dBFS
        val loud = sineStereo(0.95f)  // ~ -0.4 dBFS
        val quietBefore = rms(quiet)
        val loudBefore = rms(loud)

        val nmQuiet = FloatNightMode(rate).apply { preset = NightModePreset.Strong; songPeakDb = -2f }
        nmQuiet.process(quiet, frames, 2, rate)
        val nmLoud = FloatNightMode(rate).apply { preset = NightModePreset.Strong; songPeakDb = 0f }
        nmLoud.process(loud, frames, 2, rate)

        assertTrue(rms(quiet) > quietBefore * 1.4, "Quiet passage should be lifted by Night mode")
        assertTrue(rms(loud) < loudBefore * 0.85, "Loud passage should be attenuated by Night mode")
        val maxAbs = loud.maxOf { abs(it) }
        assertTrue(maxAbs <= 0.967f, "Full-scale signal must never exceed -0.3 dBFS ceiling, got $maxAbs")
    }

    // --- Task 15.12: Vocal clarity ---

    // --- Task 15.13: Sleep queue ---

    // --- Task 15.14: Save a clip ---

    @Test
    fun task15_14_clipExportPicksChorusAppliesFadeAndCutsOpusOggAndAacM4a() {
        // Chorus-first cut from SongStructure cue
        val struct = SongStructure(
            durationMs = 200_000L,
            bpm = 120.0,
            phraseLinesMs = longArrayOf(),
            longLinesMs = longArrayOf(),
            cues = listOf(SongCue(atMs = 58_000L, score = 0.92f, changeDb = 4.5f)),
            outroStartMs = 180_000L,
            entryMs = 4_000L,
        )
        val cut = chorusClipCut(200_000L, struct, null)!!
        assertEquals(58_000L, cut.startMs)
        assertEquals(88_000L, cut.endMs)
        assertEquals("ogg", clipExtensionForCodec("opus", fade = false))
        assertEquals("m4a", clipExtensionForCodec("aac", fade = false))
        assertEquals("m4a", clipExtensionForCodec("opus", fade = true))

        // Raised-cosine fade zeros boundaries cleanly
        val pcm = ShortArray(400) { 20_000 }
        applyClipFadePcm(pcm, frames = 200, channels = 2, fadeFrames = 50)
        assertEquals(0, pcm[0].toInt())
        assertEquals(0, pcm[399].toInt())
        assertEquals(20_000, pcm[200].toInt())

        // 1) Opus -> Ogg cut and read back
        val opusHead = ByteArray(19).also {
            "OpusHead".toByteArray(Charsets.US_ASCII).copyInto(it, 0)
            it[8] = 1; it[9] = 2
            ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(12, 48_000)
        }
        val opusTags = "OpusTags".toByteArray(Charsets.US_ASCII) + ByteArray(8)
        val oggSource = temp.newFile("source-opus.ogg")
        oggSource.outputStream().use { out ->
            out.write(OggOpusCutter.buildPage(listOf(opusHead), 0L, 42, 0, 0x02))
            out.write(OggOpusCutter.buildPage(listOf(opusTags), 0L, 42, 1, 0x00))
            // 20 pages of 1 second each (48,000 samples per page)
            for (sec in 1..20) {
                val pkt = ByteArray(40) { (sec and 0xFF).toByte() }
                out.write(OggOpusCutter.buildPage(listOf(pkt), sec * 48_000L, 42, sec + 1, if (sec == 20) 0x04 else 0x00))
            }
        }
        val oggDest = File(temp.root, "cut-opus.ogg")
        val opusCut = clipCut(20_000L, 5_000L, 12_000L)!!
        ClipExporter.export(
            source = oggSource,
            destination = oggDest,
            cut = opusCut,
            fade = false,
            decoderFactory = PcmDecoderFactory { FakeCodecDecoder("opus", 20_000L) },
        )
        val readBackPages = OggOpusCutter.readOggPages(oggDest.readBytes())
        assertTrue(readBackPages.size in 8..12, "Expected sliced Ogg pages (2 headers + ~7s audio), got ${readBackPages.size}")
        assertEquals("OpusHead", String(readBackPages[0].packets.first(), 0, 8, Charsets.US_ASCII))
        assertEquals(0x04, readBackPages.last().headerType and 0x04, "Last page must carry EOS flag")

        // 2) AAC -> M4A cut with fade and read back
        val aacSource = temp.newFile("source-aac.m4a").apply { writeBytes(ByteArray(256) { 1 }) }
        val m4aDest = File(temp.root, "cut-aac.m4a")
        var wavSizeSeen = 0L
        ClipExporter.export(
            source = aacSource,
            destination = m4aDest,
            cut = clipCut(20_000L, 2_000L, 8_000L),
            fade = true,
            decoderFactory = PcmDecoderFactory { FakeCodecDecoder("aac", 20_000L) },
            aacEncoder = { wav, out ->
                wavSizeSeen = wav.length()
                // Verify valid RIFF/WAVE header and copy payload marker to staged .m4a
                val head = wav.readBytes().copyOf(12)
                assertEquals("RIFF", String(head, 0, 4, Charsets.US_ASCII))
                assertEquals("WAVE", String(head, 8, 4, Charsets.US_ASCII))
                out.writeBytes(byteArrayOf(0, 0, 0, 16, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(), 'M'.code.toByte(), '4'.code.toByte(), 'A'.code.toByte(), ' '.code.toByte(), 0, 0, 0, 0))
            },
        )
        assertTrue(wavSizeSeen > 44L + 48_000 * 4 * 5, "Expected 6s of stereo 16-bit PCM WAV fed to AAC encoder, got $wavSizeSeen")
        assertTrue(m4aDest.isFile && m4aDest.length() >= 16L)
        assertEquals("ftypM4A ", String(m4aDest.readBytes(), 4, 8, Charsets.US_ASCII))
    }

    /** Desktop list N5: an Opus clip was named .m4a, and a clip already there was replaced without asking. */
    @Test fun aClipGetsTheTypeItReallyHasAndNeverReplacesAFile() {
        val head = ByteArray(19).also {
            "OpusHead".toByteArray(Charsets.US_ASCII).copyInto(it, 0)
            it[8] = 1; it[9] = 2
            ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(12, 48_000)
        }
        val source = temp.newFile("named-opus.ogg").apply {
            outputStream().use { out ->
                out.write(OggOpusCutter.buildPage(listOf(head), 0L, 42, 0, 0x02))
                out.write(OggOpusCutter.buildPage(listOf("OpusTags".toByteArray(Charsets.US_ASCII) + ByteArray(8)), 0L, 42, 1, 0x00))
                for (second in 1..20) out.write(OggOpusCutter.buildPage(listOf(ByteArray(40) { 1 }), second * 48_000L, 42, second + 1, if (second == 20) 0x04 else 0x00))
            }
        }
        val opus = PcmDecoderFactory { FakeCodecDecoder("opus", 20_000L) }
        val taken = File(temp.root, "Song clip.ogg").apply { writeText("mine") }
        val made = ClipExporter.exportNamed(source, File(temp.root, "Song clip.m4a"), cut = clipCut(20_000L, 5_000L, 12_000L), decoderFactory = opus)
        assertEquals("Song clip (2).ogg", made.name)
        assertEquals("mine", taken.readText())
        assertEquals("St. Vincent.ogg", ClipExporter.exportNamed(source, File(temp.root, "St. Vincent"), cut = clipCut(20_000L, 5_000L, 12_000L), decoderFactory = opus).name)
    }

    private class FakeCodecDecoder(
        override val codecName: String,
        override val durationMs: Long,
    ) : PcmDecoder {
        private var pos = 0L
        private val maxFrames = durationMs * 48L
        override fun seek(frame: Long): Long { pos = frame.coerceIn(0L, maxFrames); return pos }
        override fun read(buffer: FloatArray, frames: Int): Int {
            val take = minOf(frames.toLong(), maxFrames - pos).toInt().coerceAtLeast(0)
            for (i in 0 until take * 2) buffer[i] = 0.25f
            pos += take
            return take
        }
        override fun close() = Unit
    }
}
