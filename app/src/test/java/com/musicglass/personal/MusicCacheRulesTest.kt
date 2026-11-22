package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Test

/** Cache reduction, stage 1: the removal rules tied to an event. */
class MusicCacheRulesTest {
    private val day = 86_400_000L
    private val now = 50 * day
    private fun entry(key: String, scope: String? = "me", track: String? = key, quality: String? = "HIGH", heard: Boolean = true,
        playedDaysAgo: Int = 0) = CacheEntryInfo(key, scope, track, quality, 1_000, now - playedDaysAgo * day, heard)

    @Test fun `a skip removes the song's unheard entries only, so a song heard before or cached before the tags stays`() {
        val entries = listOf(entry("new", heard = false), entry("favourite", heard = true), entry("new-elsewhere", scope = "you", track = "new", heard = false))
        assertEquals(listOf("new"), CacheRules.skipped(entries, "me", "new").map { it.key })
        assertEquals(emptyList<String>(), CacheRules.skipped(entries, "me", "favourite").map { it.key })
    }

    @Test fun `a song left by a skip is reported, one that finished or was replaced by itself is not`() {
        val skipped = mutableListOf<String>()
        val skips = CacheSkips { scope, id -> skipped += "$scope/$id" }
        skips.moved("me", "a", EncoreEnded.SKIPPED)
        skips.moved("me", "b", EncoreEnded.SKIPPED)
        skips.moved("me", "c", EncoreEnded.FINISHED)
        skips.moved("me", "c", EncoreEnded.SKIPPED)
        skips.moved("me", null, EncoreEnded.SKIPPED)
        skips.playing("me", "d")
        skips.moved("me", "e", EncoreEnded.SKIPPED)
        assertEquals(listOf("me/a", "me/c", "me/d"), skipped)
    }

    @Test fun `never heard entries go after three days, not at two`() {
        val entries = listOf(entry("two", heard = false, playedDaysAgo = 2), entry("four", heard = false, playedDaysAgo = 4),
            entry("heard", heard = true, playedDaysAgo = 9), entry("other", scope = null, track = null, heard = false, playedDaysAgo = 9))
        assertEquals(listOf("four"), CacheRules.neverHeard(entries, now).map { it.key })
    }

    @Test fun `a complete download removes every quality of that song in that scope`() {
        val entries = listOf(entry("hi", track = "s", quality = "HIGH"), entry("lo", track = "s", quality = "LOW"),
            entry("old", track = "s", quality = null), entry("theirs", scope = "you", track = "s"), entry("next", track = "t"))
        assertEquals(listOf("hi", "lo", "old"), CacheRules.ofSongs(entries, "me", setOf("s")).map { it.key })
    }

    @Test fun `sign-out removes one scope only`() {
        val entries = listOf(entry("a"), entry("b", scope = "you"), entry("c", scope = null, track = null))
        assertEquals(listOf("a"), CacheRules.ofScope(entries, "me").map { it.key })
    }

    @Test fun `a quality change keeps the two picks and Low, and leaves untagged entries to age`() {
        val inUse = cacheQualitiesInUse(unmetered = SongQuality.High, metered = SongQuality.High)
        val entries = listOf(entry("high", quality = "HIGH"), entry("auto", quality = "AUTO"), entry("low", quality = "LOW"), entry("untagged", quality = null))
        assertEquals(listOf("auto"), CacheRules.staleQuality(entries, inUse).map { it.key })
        assertEquals(emptyList<String>(), CacheRules.staleQuality(entries, cacheQualitiesInUse(SongQuality.High, SongQuality.Medium)).map { it.key })
    }

    @Test fun `a blocked song and a blocked artist's songs go`() {
        val entries = listOf(entry("blocked"), entry("by-artist"), entry("kept"))
        assertEquals(listOf("blocked", "by-artist"), CacheRules.ofSongs(entries, "me", setOf("blocked") + setOf("by-artist")).map { it.key })
    }
}
