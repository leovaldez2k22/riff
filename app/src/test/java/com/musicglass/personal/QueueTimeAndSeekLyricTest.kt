package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner, 13 Nov: the queue header's time left, and the lyric line shown under the seek bar while it is dragged. */
class QueueTimeAndSeekLyricTest {
    private fun entry(id: String, ms: Long?, automatic: Boolean = false) = QueueEntry(id, id, "a", durationMs = ms, automatic = automatic)

    @Test fun timeLeftIsTheRestOfThisSongPlusEverySongAfterIt() {
        val queue = listOf(entry("p", 100_000), entry("c", 200_000), entry("n1", 180_000), entry("n2", 240_000))
        val left = queueTimeLeft(queue, index = 1, currentDurationMs = 200_000, positionMs = 50_000)!!
        assertEquals(150_000L + 180_000 + 240_000, left.ms)
        assertFalse(left.approximate); assertFalse(left.autoplay)
        assertEquals("10 min left", queueTimeLeftLabel(left))
    }

    @Test fun aSongWithoutALengthMakesTheTimeApproximateAndAutoplayIsSaid() {
        val queue = listOf(entry("c", 200_000), entry("n1", null), entry("auto", 3_600_000, automatic = true))
        val left = queueTimeLeft(queue, 0, currentDurationMs = 0, positionMs = 0)!!
        assertTrue(left.approximate); assertTrue(left.autoplay)
        // The unlisted song counts as the average of the two known (1.9 M ms): 3.8 M + 1.9 M = 95 min.
        assertEquals("About 1 h 35 min left · autoplay on", queueTimeLeftLabel(left))
    }

    @Test fun aQueueRestoredWithoutLengthsIsEstimatedNotCutShort() {
        // On the phone (13 Nov) a queue saved by the build before had no lengths and read "About 4 min left".
        val queue = listOf(entry("c", null)) + (1..15).map { entry("n$it", null) }
        val left = queueTimeLeft(queue, 0, currentDurationMs = 240_000, positionMs = 0)!!
        assertEquals(16 * 240_000L, left.ms)
        assertTrue(left.approximate)
    }

    @Test fun theSavedQueueKeepsLengthsAndAutoplaySongs() {
        val saved = PlaybackSnapshot(listOf(SavedQueueItem("yt:aaaaaaaaaaa", "a", "b", durationMs = 201_000),
            SavedQueueItem("yt:bbbbbbbbbbb", "c", "d", automatic = true)), 0, 0)
        val back = decodePlaybackSnapshot(encodePlaybackSnapshot(saved))!!.queue
        assertEquals(201_000L, back[0].durationMs); assertFalse(back[0].automatic)
        assertEquals(0L, back[1].durationMs); assertTrue(back[1].automatic)
    }

    @Test fun nothingIsShownForAnEmptyOrFinishedQueue() {
        assertNull(queueTimeLeft(emptyList(), 0, 0, 0))
        assertNull(queueTimeLeft(listOf(entry("c", 1_000)), 0, 1_000, 1_000))
    }

    @Test fun theSeekLyricIsTheLineSungAtTheThumbAndNothingBetweenLines() {
        val lyrics = PlayerLyrics.of(LyricsDocument("test", "", listOf(LyricLine(1_000, 4_000, "First line", knownEnd = true), LyricLine(20_000, 24_000, "Second line", knownEnd = true))))!!
        assertEquals("First line", seekLyricLine(lyrics, 2_000))
        assertEquals("Second line", seekLyricLine(lyrics, 21_000))
        assertNull(seekLyricLine(lyrics, 19_799))
        assertEquals("Second line", seekLyricLine(lyrics, 19_800))
        assertNull("an instrumental gap shows the quality label again", seekLyricLine(lyrics, 12_000))
    }

    @Test fun untimedLyricsHaveNoLineAtASeekPoint() {
        val plain = PlayerLyrics.of(LyricsDocument("test", "", listOf(LyricLine(-1, -1, "Words"), LyricLine(-1, -1, "More words"))))
        if (plain != null) assertNull(seekLyricLine(plain, 5_000))
    }

    @Test fun eachSongStartsWhenTheOneBeforeItEnds() {
        val after = listOf(entry("b", 60_000), entry("c", 120_000), entry("d", 1_000))
        assertEquals(listOf(1_000L, 61_000L, 181_000L), queueStartTimes(after, 1_000, 1f))
        assertEquals("twice as fast", listOf(1_000L, 31_000L, 91_000L), queueStartTimes(after, 1_000, 2f))
        assertEquals(listOf(1_000L, null), queueStartTimes(listOf(entry("b", null), entry("c", 1)), 1_000, 1f))
    }
    @Test fun anEndIsSaidOnlyWhenItIsKnown() {
        val after = listOf(entry("b", 60_000), entry("c", 120_000))
        assertEquals(181_000L, queueEndsAt(after, 1_000, 1f, false))
        assertNull(queueEndsAt(after, 1_000, 1f, true))
        assertNull(queueEndsAt(after, null, 1f, false))
        assertNull(queueEndsAt(after + entry("d", null), 1_000, 1f, false))
        assertNull("autoplay goes on", queueEndsAt(after + entry("d", 5, automatic = true), 1_000, 1f, false))
    }
    @Test fun theSoonerASongTheLargerItsCover() = assertEquals(listOf(156, 112, 88, 72, 60, 60), (0..5).map(::queueCoverDp))
    @Test fun autoplayIsHeadedWhereItsSongsBegin() {
        fun rows(vararg auto: Boolean) = auto.mapIndexed { i, a -> entry("$i", 1, a) }
        assertEquals(3, queueAutoplayAt(rows(false, false, false, true, true), 0, -1, false))
        assertNull(queueAutoplayAt(rows(false, false), 0, -1, false))
        assertEquals(1, queueAutoplayAt(rows(false, true, true), 0, -1, false))
    }
}
