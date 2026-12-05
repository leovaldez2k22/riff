package com.musicglass.personal

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The story's real covers (ToyboxCovers.kt): only names it handed out are served, and a slow picture never holds the story up. */
class ToyboxCoversTest {
    @Test fun onlyThePlacesItHandedOutAreServed() {
        assertEquals("song", toyCoverSlot(toyCoverFile(ToyCover.SONG)))
        assertEquals("top4", toyCoverSlot(toyCoverFile(ToyCover.top(4))))
        listOf("cov/../facts.js", "cov/.jpg", "cov/Song.jpg", "cov/song.png", "song.jpg", "cov/a/b.jpg", "cov/song.jpg?x").forEach { assertNull(it, toyCoverSlot(it)) }
    }

    @Test fun aPictureThatFailsOrIsLateIsLeftOutAndTheRestArrive() = runTest {
        val never = CompletableDeferred<ByteArray?>()
        val got = loadToyCovers(mapOf("song" to "a", "top0" to "a", "artist" to "slow", "album" to "bad"), waitMs = 1_000) { url ->
            when (url) { "a" -> byteArrayOf(7); "slow" -> never.await(); else -> error("no such picture") }
        }
        assertEquals(setOf("song", "top0"), got.keys)
    }

    @Test fun nothingToFetchIsNoWait() = runTest { assertEquals(emptyMap<String, ByteArray>(), loadToyCovers(emptyMap()) { error("not asked") }) }
}
