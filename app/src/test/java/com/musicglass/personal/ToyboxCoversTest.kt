package com.musicglass.personal

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The story's real covers (ToyboxCovers.kt): only names it handed out are served, and a slow picture never holds the story up. */
class ToyboxCoversTest {
    @Test fun onlyThePlacesItHandedOutAreServed() {
        assertEquals("song", toyCoverSlot(toyCoverFile(ToyCover.SONG)))
        assertEquals("top4", toyCoverSlot(toyCoverFile(ToyCover.top(4))))
        assertEquals("sfirst", toyCoverSlot(toyCoverFile(ToyCover.scene("first"))))
        listOf("cov/../facts.js", "cov/.jpg", "cov/Song.jpg", "cov/song.png", "song.jpg", "cov/a/b.jpg", "cov/song.jpg?x").forEach { assertNull(it, toyCoverSlot(it)) }
    }

    @Test fun aQuirkSceneGetsItsTrackPictureByTheScenesOwnName() {
        val facts = Json.parseToJsonElement("""{"tr":{"first":{"t":"Song 1","a":"Artist"}}}""").jsonObject
        val with = facts.withToyCovers(setOf("sfirst", "song"))
        val cov = with.getValue("cov").jsonObject
        assertEquals("cov/sfirst.jpg", (cov["first"] as kotlinx.serialization.json.JsonPrimitive).content)
        assertEquals("cov/song.jpg", (cov["song"] as kotlinx.serialization.json.JsonPrimitive).content)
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
