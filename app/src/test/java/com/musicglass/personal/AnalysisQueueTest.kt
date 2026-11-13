package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Automix plan 2.7: which downloads the idle job reads, and when it is scheduled at all. */
class AnalysisQueueTest {
    @Test fun theNewestDownloadsLackingAPartGoFirstTwentyARun() {
        val songs = (1..30).map { AnalysisCandidate("yt:$it", downloadedAt = it * 1_000L, hasTail = it % 3 == 0, hasHead = it % 3 == 0) } +
            AnalysisCandidate("yt:tailOnly", 99_000, hasTail = true, hasHead = false)
        val queue = analysisQueue(songs)
        assertEquals(ANALYSIS_AHEAD_SONGS, queue.size)
        assertEquals("newest first, a missing start counts", listOf("yt:tailOnly", "yt:29", "yt:28", "yt:26"), queue.take(4))
        assertTrue("a song read whole is left", queue.none { it == "yt:27" })
        assertEquals(emptyList<String>(), analysisQueue(listOf(AnalysisCandidate("yt:done", 1, hasTail = true, hasHead = true))))
    }

    @Test fun itRunsOnlyWhereSomethingReadsWhatItFinds() {
        assertTrue(analysisAheadWanted(switchOn = true, crossfadeOn = true, mode = BlendMode.Smart, skipEndSilence = false))
        assertTrue(analysisAheadWanted(true, crossfadeOn = true, mode = BlendMode.Automix, skipEndSilence = false))
        assertTrue("the silence skip reads ends", analysisAheadWanted(true, crossfadeOn = false, mode = BlendMode.Crossfade, skipEndSilence = true))
        assertFalse("plain crossfade", analysisAheadWanted(true, crossfadeOn = true, mode = BlendMode.Crossfade, skipEndSilence = false))
        assertFalse("crossfade off", analysisAheadWanted(true, crossfadeOn = false, mode = BlendMode.Smart, skipEndSilence = false))
        assertFalse("switched off", analysisAheadWanted(false, crossfadeOn = true, mode = BlendMode.Automix, skipEndSilence = true))
    }
}
