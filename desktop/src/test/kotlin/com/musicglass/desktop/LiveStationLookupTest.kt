package com.musicglass.desktop

import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Owner, 27 December 2026 ("radio isn't working"): signed out, Riff asks YouTube for a live station's playlist itself. */
class LiveStationLookupTest {
    private val onAir = """{"playabilityStatus":{"status":"OK"},"streamingData":{"hlsManifestUrl":"https://example.org/not-youtube.m3u8"}}"""
    private val refused = """{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"Sign in"}}"""
    private val ended = """{"playabilityStatus":{"status":"UNPLAYABLE","reason":"This live stream recording is not available."}}"""

    private fun <T : Throwable> open(answers: List<String>, asked: MutableList<Boolean>, kind: Class<T>): String {
        val root = Files.createTempDirectory("riff-live-lookup").toFile()
        try {
            val left = ArrayDeque(answers)
            return DesktopProvider(File(root, "provider"), livePlayer = { _, newVisitor -> asked += newVisitor; left.removeFirst() }).use { provider ->
                val error = runCatching { runBlocking { provider.openLive("abcdefghijk") } }.exceptionOrNull()
                assertEquals(kind, error?.javaClass as Class<*>?)
                error?.message.orEmpty()
            }
        } finally { root.deleteRecursively() }
    }

    @Test fun anAnswerIsReadForItsPlaylistOrItsReason() {
        assertEquals("https://example.org/not-youtube.m3u8", liveAnswer(onAir).manifest)
        val over = liveAnswer(ended)
        assertNull(over.manifest); assertEquals("UNPLAYABLE", over.status)
        assertNull(liveAnswer("{}").manifest)
    }

    /** The playlist's address then goes through the same check as before: only YouTube's own hosts are read. */
    @Test fun aStationOnAirIsAskedForOnceAndItsAddressChecked() {
        val asked = mutableListOf<Boolean>()
        assertEquals("Unexpected live manifest host", open(listOf(onAir), asked, IllegalArgumentException::class.java))
        assertEquals(listOf(false), asked)
    }

    @Test fun aRefusedVisitorIsReplacedOnce() {
        val asked = mutableListOf<Boolean>()
        assertEquals("YouTube refused this station for now", open(listOf(refused, refused), asked, IOException::class.java))
        assertEquals(listOf(false, true), asked)
    }

    @Test fun aStationThatEndedSaysSoAndIsNotAskedAgain() {
        val asked = mutableListOf<Boolean>()
        assertEquals("This station is not live right now", open(listOf(ended), asked, IOException::class.java))
        assertEquals(listOf(false), asked)
    }
}
