package com.musicglass.desktop

import com.musicglass.desktop.audio.FloatSpatialBinaural
import com.musicglass.desktop.audio.hasActiveHeadphoneOutput
import com.musicglass.desktop.audio.isHeadphoneEndpoint
import com.musicglass.desktop.automix.AcousticFeatureEmbedding
import com.musicglass.desktop.automix.DesktopYamnetRunner
import com.musicglass.desktop.automix.SongEmbeddingStore
import com.musicglass.desktop.automix.YAMNET_SAMPLE_RATE
import com.musicglass.desktop.automix.buildSimilarSongQueue
import com.musicglass.desktop.automix.cosineSimilarity
import com.musicglass.desktop.automix.findSimilarSongs
import com.musicglass.desktop.automix.yamnetMoodTags
import com.musicglass.desktop.lyrics.LYRIC_TIMED_ON_DESKTOP
import com.musicglass.desktop.lyrics.LyricTimingModel
import com.musicglass.desktop.lyrics.TimedLyricsCache
import com.musicglass.desktop.lyrics.WAV2VEC_CTC_VOCAB
import com.musicglass.desktop.lyrics.formatEnhancedLrc
import com.musicglass.desktop.lyrics.isEnglishPlainLyrics
import com.musicglass.desktop.lyrics.parseEnhancedLrc
import com.musicglass.desktop.lyrics.viterbiAlignCtc
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * PLAN.md Phase 15 Wave E verification on the JVM:
 * - Task 15.15: Timing plain English lyrics (English detector, CTC Viterbi forced aligner, Enhanced LRC cache, model gate)
 * - Task 15.16: "Sounds like this" & mood tags (YAMNet ONNX inference from a test-only asset, mood mapping, nearest store)
 * - Task 15.17: 3D sound from stems (headphones-only endpoint gate + impulse/click response + stem separation)
 */
class Phase15WaveETest {
    @get:Rule val temp = TemporaryFolder()

    /**
     * G5a = (i) (owner, 7 December 2026): YAMNet left the production resources (NEW-01), so the real inference test
     * reads the owner-approved Android asset when this machine has an Android tree. Absent, it is simply skipped.
     */
    private fun androidYamnetFixture(): File? {
        val roots = buildList {
            System.getProperty("riff.repo.root")?.let { add(File(it)) }
            var directory: File? = File(System.getProperty("user.dir")).absoluteFile
            repeat(4) { directory?.let { add(it);directory = it.parentFile } }
        }
        return roots.map { File(it, "app/src/plus/assets/audio/yamnet-int8.onnx") }.firstOrNull { it.isFile }
    }

    // --- Task 15.15: Timing plain English lyrics ---

    @Test
    fun task15_15_englishDetectorViterbiAlignerAndEnhancedLrcRoundTrip() {
        val plainEnglish = LyricsDocument(
            source = "plain",
            sourceUrl = "",
            lines = listOf(
                LyricLine(-1L, -1L, "The night is quiet and the stars are out"),
                LyricLine(-1L, -1L, "You know I love the sound of your heart"),
                LyricLine(-1L, -1L, "We take our time and never look back"),
                LyricLine(-1L, -1L, "When all the lights are shining for you"),
            ),
        )
        assertTrue(isEnglishPlainLyrics(plainEnglish))
        assertFalse(isEnglishPlainLyrics(plainEnglish.copy(lines = listOf(LyricLine(1000L, 2000L, "Already timed")))))
        assertFalse(isEnglishPlainLyrics(LyricsDocument("plain", "", listOf(
            LyricLine(-1L, -1L, "これは日本語の歌詞です"),
            LyricLine(-1L, -1L, "夜の空を見上げて"),
            LyricLine(-1L, -1L, "静かな風が吹いている"),
            LyricLine(-1L, -1L, "君の声が聞こえるよ"),
        ))))

        // Synthetic CTC posteriors emitting "HELLO|WORLD" then "NIGHT|SKY" across 60 frames (20 ms/frame)
        val vocabSize = 32
        val targetSeq = listOf('H', 'E', 'L', 'L', 'O', '|', 'W', 'O', 'R', 'L', 'D', '|', 'N', 'I', 'G', 'H', 'T')
        val frames = Array(60) { t ->
            FloatArray(vocabSize) { -10f }.also { row ->
                val tokIdx = (t - 4) / 3
                val ch = targetSeq.getOrNull(tokIdx)
                val id = if (ch != null && (t - 4) % 3 == 0) WAV2VEC_CTC_VOCAB[ch] ?: 0 else 0
                row[id] = -0.05f
            }
        }
        val aligned = viterbiAlignCtc(frames, frameStepMs = 20.0, plainLines = listOf("Hello world", "Night"))
        assertNotNull(aligned)
        assertEquals(LYRIC_TIMED_ON_DESKTOP, aligned.source)
        assertEquals(2, aligned.lines.size)
        assertTrue(aligned.lines[0].parts.size == 2)
        assertTrue(aligned.lines[0].startMs < aligned.lines[1].startMs)

        // Enhanced LRC round-trip + cache
        val lrc = formatEnhancedLrc(aligned)
        val parsed = parseEnhancedLrc(lrc)
        assertNotNull(parsed)
        assertEquals(aligned.lines.map { it.text }, parsed.lines.map { it.text })
        assertEquals(2, parsed.lines[0].parts.size)

        val cache = TimedLyricsCache(temp.newFolder("timed-lyrics"))
        cache.write("youtube:AbCdEfGhIjK", aligned)
        assertEquals(2, cache.read("youtube:AbCdEfGhIjK")?.lines?.size)

        // Model asset remains gated until owner's 20-song PC trial
        assertFalse(LyricTimingModel.present())
    }

    // --- Task 15.16: "Sounds like this" and mood tags (real YAMNet ONNX Runtime inference from a test-only asset) ---

    @Test
    fun task15_16_yamnetOnnxInferenceAndNearestNeighbourSimilarSongs() {
        // 1) Real 4.75 MiB yamnet-int8.onnx runs in ONNX Runtime on the JVM. G5a = (i) (owner, 7 December 2026) took
        // YAMNet out of the production resources (NEW-01), so the model is a test-only fixture: the owner-approved
        // Android asset when this machine has an Android tree, or an already-processed bundle from an older build.
        val bundled = DesktopYamnetRunner.loadFromResources()
        val fixture = androidYamnetFixture()
        val runner = bundled ?: fixture?.let { bytes -> DesktopYamnetRunner(bytes.readBytes()) }
        if (runner != null) runner.use { yamnet ->
            val waveform = FloatArray(YAMNET_SAMPLE_RATE * 2) { i ->
                (0.35 * sin(2.0 * PI * 440.0 * i / YAMNET_SAMPLE_RATE)).toFloat()
            }
            val output = yamnet.run(waveform)
            assertNotNull(output)
            assertEquals(1024, output.embedding.size, "YAMNet embedding must be 1024-D")
            assertEquals(521, output.scores.size, "YAMNet AudioSet scores must have 521 classes")
            val norm = sqrt(output.embedding.sumOf { (it * it).toDouble() })
            assertEquals(1.0, norm, 1e-3, "YAMNet embedding must be unit-normalized")
        }

        // AudioSet mood tagging is pure Kotlin, so it is checked whether or not the model is on this machine.
        val calmScores = FloatArray(521).apply { this[241] = 0.45f; this[266] = 0.25f } // Ambient + Lullaby
        val (calmEnergy, calmTags) = yamnetMoodTags(calmScores)
        assertTrue("calm" in calmTags && "sleep" in calmTags && calmEnergy < 0.4f)

        val rockScores = FloatArray(521).apply { this[214] = 0.60f; this[269] = 0.40f } // Rock + Dance
        val (rockEnergy, rockTags) = yamnetMoodTags(rockScores)
        assertTrue("energetic" in rockTags && "rock" in rockTags && rockEnergy > 0.65f)

        // 2) Nearest-neighbour search + persistent SongEmbeddingStore + queue builder
        val store = SongEmbeddingStore(temp.newFolder("audio-tags"))
        val pCalmA = AcousticFeatureEmbedding.embed("song-calm-a", bpm = 76.0, keyNumber = 0, major = true, loudnessDb = -18.0, structure = null)
        val pCalmB = AcousticFeatureEmbedding.embed("song-calm-b", bpm = 80.0, keyNumber = 0, major = true, loudnessDb = -17.0, structure = null)
        val pHype = AcousticFeatureEmbedding.embed("song-hype", bpm = 138.0, keyNumber = 6, major = false, loudnessDb = -6.0, structure = null)
        store.write(pCalmA); store.write(pCalmB); store.write(pHype)

        assertEquals(pCalmA, store.read("song-calm-a"))
        val neighbours = findSimilarSongs("song-calm-a", store.all())
        assertEquals("song-calm-b", neighbours.first().first.mediaId)
        assertTrue(cosineSimilarity(pCalmA.vector, pCalmB.vector) > cosineSimilarity(pCalmA.vector, pHype.vector))

        val base = FixtureTracks.all.first()
        val songs = listOf(base.copy(id = "song-calm-a"), base.copy(id = "song-calm-b"), base.copy(id = "song-hype"))
        val queue = buildSimilarSongQueue(songs[0], songs, store)
        assertEquals(listOf("song-calm-a", "song-calm-b", "song-hype"), queue.map { it.id })
    }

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
