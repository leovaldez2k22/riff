package com.musicglass.personal

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EnglishLyricAlignerTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun detectsPlainEnglishLyricsAndSkipsSyncedInstrumentalAndNonEnglish() {
        val plainEnglish = LyricsDocument(
            source = "plain", sourceUrl = "",
            lines = listOf(
                LyricLine(-1, -1, "When the night is cold and the stars are out"),
                LyricLine(-1, -1, "You know that I will wait for you in the dark"),
                LyricLine(-1, -1, "All the time we spent under the bright moon"),
                LyricLine(-1, -1, "With my heart still beating for your love"),
            ),
        )
        assertTrue(isEnglishPlainLyrics(plainEnglish))

        val synced = plainEnglish.copy(lines = plainEnglish.lines.mapIndexed { i, l -> l.copy(startMs = i * 4_000L, endMs = (i + 1) * 4_000L) })
        assertFalse(isEnglishPlainLyrics(synced))
        assertFalse(isEnglishPlainLyrics(plainEnglish.copy(instrumental = true)))

        val nonEnglish = LyricsDocument(
            source = "plain", sourceUrl = "",
            lines = listOf(
                LyricLine(-1, -1, "夜空の星が静かに光っている"),
                LyricLine(-1, -1, "君の名前をそっと呼んでみる"),
                LyricLine(-1, -1, "遠い記憶の中で微笑む姿"),
                LyricLine(-1, -1, "いつまでも忘れないこの気持ち"),
            ),
        )
        assertFalse(isEnglishPlainLyrics(nonEnglish))
    }

    @Test fun viterbiCtcAlignerRecoversSyntheticLineAndWordTimestampsAndRoundTripsLrc() {
        val lines = listOf("HELLO WORLD", "GOOD NIGHT")
        val vocabSize = 35
        val numFrames = 100 // 20 ms per frame -> 2.0 s total
        val frameStepMs = 20.0
        val logProbs = Array(numFrames) { FloatArray(vocabSize) { -8.0f } }
        // Default high probability for blank (0)
        for (t in 0 until numFrames) logProbs[t][0] = -0.05f

        fun placeWord(word: String, startFrame: Int) {
            word.forEachIndexed { i, ch ->
                val tok = WAV2VEC_CTC_VOCAB[ch] ?: return@forEachIndexed
                val f = startFrame + i * 2
                logProbs[f][0] = -8.0f
                logProbs[f][tok] = -0.02f
            }
        }
        fun placeDelim(frame: Int) {
            val d = WAV2VEC_CTC_VOCAB['|']!!
            logProbs[frame][0] = -8.0f; logProbs[frame][d] = -0.02f
        }

        // Line 1: HELLO at frame 10 (200 ms), WORLD at frame 24 (480 ms)
        placeWord("HELLO", 10); placeDelim(21); placeWord("WORLD", 24)
        // Line 2: GOOD at frame 55 (1100 ms), NIGHT at frame 68 (1360 ms)
        placeDelim(45); placeWord("GOOD", 55); placeDelim(65); placeWord("NIGHT", 68)

        val aligned = viterbiAlignCtc(logProbs, frameStepMs, lines)
        assertNotNull(aligned)
        assertEquals(LYRIC_TIMED_ON_PHONE, aligned!!.source)
        assertEquals(2, aligned.lines.size)
        assertEquals(200L, aligned.lines[0].startMs)
        assertEquals(2, aligned.lines[0].parts.size)
        assertEquals(200L, aligned.lines[0].parts[0].startMs)
        assertEquals(480L, aligned.lines[0].parts[1].startMs)
        assertEquals(1100L, aligned.lines[1].startMs)
        assertEquals(1360L, aligned.lines[1].parts[1].startMs)

        // LRC cache round-trip preserves source and timings.
        val cache = TimedLyricsCache(temp.newFolder("timed"))
        cache.write("yt:abc", aligned)
        val reloaded = cache.read("yt:abc")
        assertNotNull(reloaded)
        assertEquals(LYRIC_TIMED_ON_PHONE, reloaded!!.source)
        assertEquals(2, reloaded.lines.size)
        assertEquals(200L, reloaded.lines[0].startMs)
        assertEquals(1100L, reloaded.lines[1].startMs)
        assertEquals(480L, reloaded.lines[0].parts[1].startMs)
    }

    /** The table must match facebook/wav2vec2-base-960h's vocab.json, or every letter is scored as another. */
    @Test fun vocabularyMatchesTheModelsVocabJson() {
        val model = mapOf('|' to 4, 'E' to 5, 'T' to 6, 'A' to 7, 'O' to 8, 'N' to 9, 'I' to 10, 'H' to 11, 'S' to 12, 'R' to 13,
            'D' to 14, 'L' to 15, 'U' to 16, 'M' to 17, 'W' to 18, 'C' to 19, 'F' to 20, 'G' to 21, 'Y' to 22, 'P' to 23, 'B' to 24,
            'V' to 25, 'K' to 26, '\'' to 27, 'X' to 28, 'J' to 29, 'Q' to 30, 'Z' to 31)
        assertEquals(model, WAV2VEC_CTC_VOCAB)
    }
}
