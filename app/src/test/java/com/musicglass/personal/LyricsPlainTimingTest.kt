package com.musicglass.personal

import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phone plan Phase 4: plain lyrics are handed to the edition's timer once loading ends, and what it times is shown. */
class LyricsPlainTimingTest {
    private val track = LyricsTrack("yt:abcdefghijk", "Morning Path", "Paper Birds", "", 200_000)
    private val plain = LyricsDocument("YouTube Music", "", listOf("When the night is cold", "You know that I will wait").map { LyricLine(-1, -1, it) })

    @Test fun plainLyricsAreTimedAfterLoadingAndTheTimedOnesShown() = runBlocking {
        val directory = Files.createTempDirectory("lyrics-plain-timing").toFile()
        val repo = LyricsRepository(directory) { _, _ -> null }
        val asked = AtomicInteger()
        repo.plainTimer = { _, doc ->
            asked.incrementAndGet()
            doc.copy(source = "Timed on this phone", lines = doc.lines.mapIndexed { i, l -> l.copy(startMs = 1_000L * (i + 1), endMs = 1_000L * (i + 2)) })
        }
        try {
            val state = repo.observe(track) { plain }
            val timed = withTimeout(5_000) { state.first { it.document?.timed == true } }
            assertEquals("Timed on this phone", timed.document!!.source)
            assertEquals(listOf(1_000L, 2_000L), timed.document!!.lines.map { it.startMs })
            assertFalse(timed.loading)
            assertEquals(1, asked.get())
        } finally { repo.close(); directory.deleteRecursively() }
    }

    @Test fun aTimerThatCannotTimeLeavesThePlainLyrics() = runBlocking {
        val directory = Files.createTempDirectory("lyrics-plain-untimed").toFile()
        val repo = LyricsRepository(directory) { _, _ -> null }
        repo.plainTimer = { _, _ -> null }
        try {
            val state = repo.observe(track) { plain }
            val done = withTimeout(5_000) { state.first { !it.loading && it.document != null } }
            assertFalse(done.document!!.timed)
            assertTrue(done.document!!.lines.size == 2)
        } finally { repo.close(); directory.deleteRecursively() }
    }
}
