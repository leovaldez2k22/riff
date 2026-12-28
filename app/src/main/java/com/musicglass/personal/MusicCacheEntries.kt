package com.musicglass.personal

import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations

// Cache reduction, stage 0 (docs/cache-reduction-plan-2026-11-13.md): which song, account and quality each playback
// cache entry is, one listing of them, one removal that never touches a song in use, and a census line.

/** Tags kept on a cache entry through Media3's content metadata, which its index database stores with the entry. */
internal const val CACHE_TAG_TRACK = "riff-track"
internal const val CACHE_TAG_SCOPE = "riff-scope"
internal const val CACHE_TAG_QUALITY = "riff-quality"
/** "1" once a play of the entry's song counted as listened ([listenedThresholdMs]); "0" until then. */
internal const val CACHE_TAG_HEARD = "riff-heard"

/** A play counts as listened from here: Smart downloads' rule, shared with the cache's skip rule (stage 1). */
internal fun listenedThresholdMs(durationMs: Long) = minOf(30_000L, durationMs / 2)

/** One playback cache entry, whatever wrote it. [scope] and [trackId] are null for a key that is not a song's audio. */
internal data class CacheEntryInfo(val key: String, val scope: String?, val trackId: String?, val quality: String?,
    val bytes: Long, val lastPlayedMs: Long, val heard: Boolean)

/** The scope and video id in a song's audio key (`audioStreamCacheKey`), or null for any other key. */
internal fun parseAudioCacheKey(key: String): Pair<String, String>? {
    if (!key.startsWith("audio:v2:")) return null
    val rest = key.removePrefix("audio:v2:")
    val kind = Regex(":(sabr|direct):").find(rest) ?: return null
    val scope = rest.substring(0, kind.range.first).ifEmpty { return null }
    val videoId = rest.substring(kind.range.last + 1).substringBefore(':').ifEmpty { return null }
    return scope to videoId
}

/** What the index knows of one cache key: its scope, track id and quality. */
internal data class IndexedSong(val scope: String, val trackId: String, val quality: String)

/**
 * Every entry of [cache]. Tags first; an entry from before the tags (22 Nov 2026) is named by [indexed] (the stream
 * index, by cache key) or else by its key, and counts as heard, so no rule removes it early. Its last-played time is
 * its newest span touch: Automix analysis and Sing read through the cache too, so they count as use.
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun listCacheEntries(cache: Cache, indexed: Map<String, IndexedSong>): List<CacheEntryInfo> = cache.keys.toList().map { key ->
    val meta = cache.getContentMetadata(key)
    val spans = cache.getCachedSpans(key)
    val tagged = meta.get(CACHE_TAG_TRACK, null as String?)
    val fromIndex = indexed[key]
    val fromKey = parseAudioCacheKey(key)
    CacheEntryInfo(key,
        scope = meta.get(CACHE_TAG_SCOPE, null as String?) ?: fromIndex?.scope ?: fromKey?.first,
        trackId = tagged ?: fromIndex?.trackId ?: fromKey?.second,
        quality = meta.get(CACHE_TAG_QUALITY, null as String?) ?: fromIndex?.quality,
        bytes = spans.sumOf { it.length },
        lastPlayedMs = spans.maxOfOrNull { it.lastTouchTimestamp } ?: 0L,
        heard = tagged == null || meta.get(CACHE_TAG_HEARD, null as String?) == "1")
}

/** Names a song's cache entry when its stream is looked up. Not heard yet; [markCacheHeard] says when it is. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun tagCacheEntry(cache: Cache, key: String, scope: String, trackId: String, quality: String) {
    val meta = cache.getContentMetadata(key)
    if (meta.get(CACHE_TAG_TRACK, null as String?) == trackId && meta.get(CACHE_TAG_SCOPE, null as String?) == scope &&
        meta.get(CACHE_TAG_QUALITY, null as String?) == quality) return
    val mutations = ContentMetadataMutations().set(CACHE_TAG_TRACK, trackId).set(CACHE_TAG_SCOPE, scope).set(CACHE_TAG_QUALITY, quality)
    // A song tagged again keeps what it already heard.
    if (meta.get(CACHE_TAG_HEARD, null as String?) == null) mutations.set(CACHE_TAG_HEARD, "0")
    cache.applyContentMetadataMutations(key, mutations)
}

/** Every entry of [trackId] in [scope] is heard from now on. Returns how many were newly marked. */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun markCacheHeard(cache: Cache, scope: String, trackId: String): Int = cache.keys.toList().count { key ->
    val meta = cache.getContentMetadata(key)
    val mine = meta.get(CACHE_TAG_TRACK, null as String?) == trackId && meta.get(CACHE_TAG_SCOPE, null as String?) == scope
    if (mine && meta.get(CACHE_TAG_HEARD, null as String?) == "0") {
        cache.applyContentMetadataMutations(key, ContentMetadataMutations().set(CACHE_TAG_HEARD, "1")); true
    } else false
}

/**
 * The songs no rule may remove now, by track id: what the player is playing, the next few of the queue (the first of them it
 * preloads or blends into), and one Sing is copying. Each holder publishes its own set; with no service running, nothing is protected.
 */
internal object CacheProtection {
    private val held = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()
    fun hold(holder: String, trackIds: Set<String>) { if (trackIds.isEmpty()) held.remove(holder) else held[holder] = trackIds }
    fun release(holder: String) { held.remove(holder) }
    fun now(): Set<String> = held.values.flatten().toSet()
    fun protects(entry: CacheEntryInfo): Boolean {
        val all = now()
        return entry.trackId in all || parseAudioCacheKey(entry.key)?.second in all
    }
    internal fun clearForTest() = held.clear()
}

/**
 * Removes [entries] whole, each with its stream index entry, except a protected one. Returns what was removed. A read
 * of a removed entry already falls back to the network (`FLAG_IGNORE_CACHE_ON_ERROR`).
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal fun removeCacheEntries(cache: Cache, index: CachedStreamIndex, entries: List<CacheEntryInfo>): List<CacheEntryInfo> =
    entries.filter { entry ->
        if (CacheProtection.protects(entry)) return@filter false
        runCatching { cache.removeResource(entry.key) }.isSuccess.also { if (it) index.removeKey(entry.key) }
    }

/**
 * Stage 0's census, one event line: entries, bytes, bytes last played more than 7, 30 and 90 days ago, never heard, and bytes a complete
 * download duplicates. [downloaded] says whether a complete download of a track exists in a scope.
 */
internal fun cacheCensus(entries: List<CacheEntryInfo>, nowMs: Long, downloaded: (scope: String, trackId: String) -> Boolean): String {
    val day = 86_400_000L
    fun older(days: Int) = entries.filter { nowMs - it.lastPlayedMs >= days * day }.sumOf { it.bytes }
    val songs = entries.filter { it.trackId != null }
    val unheard = songs.filter { !it.heard }
    val duplicated = songs.filter { downloaded(it.scope!!, it.trackId!!) }
    val mb = { bytes: Long -> "%.1f".format(java.util.Locale.ROOT, bytes / 1_048_576.0) }
    return "cache_census entries=${entries.size} songs=${songs.size} mb=${mb(entries.sumOf { it.bytes })}" +
        " over_7d_mb=${mb(older(7))} over_30d_mb=${mb(older(30))} over_90d_mb=${mb(older(90))}" +
        " unheard=${unheard.size} unheard_mb=${mb(unheard.sumOf { it.bytes })}" +
        " downloaded=${duplicated.size} downloaded_mb=${mb(duplicated.sumOf { it.bytes })}" +
        " untagged=${songs.count { it.quality == null }}"
}

/** Marks a song's cache entries heard once a play of it reaches [listenedThresholdMs]: once per play, fed the service's ticks. */
internal class CacheHeard(private val mark: (scope: String, trackId: String) -> Unit) {
    private var play: String? = null
    private var ms = 0L
    private var done = false
    fun tick(scope: String, trackId: String, durationMs: Long, deltaMs: Long, newPlay: Boolean) {
        if (newPlay || play != trackId) { play = trackId; ms = 0; done = false }
        ms += deltaMs.coerceAtLeast(0)
        if (!done && durationMs > 0 && ms >= listenedThresholdMs(durationMs)) { done = true; mark(scope, trackId) }
    }
}

/** How many songs after the playing one are kept safe with it. */
internal const val CACHE_NEXT_SONGS = 5

/** The track ids of the player's song and the next ones, in the order they will play, for [CacheProtection]. */
internal fun playerSongs(player: androidx.media3.common.Player, trackId: (androidx.media3.common.MediaItem) -> String?): Set<String> {
    val line = player.currentTimeline
    val next = generateSequence(player.nextMediaItemIndex) { at -> if (at in 0 until line.windowCount) line.getNextWindowIndex(at, androidx.media3.common.Player.REPEAT_MODE_OFF, player.shuffleModeEnabled) else null }
        .takeWhile { it != androidx.media3.common.C.INDEX_UNSET && it < player.mediaItemCount }.take(CACHE_NEXT_SONGS).map(player::getMediaItemAt).toList()
    return (listOfNotNull(player.currentMediaItem) + next).filter { it.mediaId.startsWith("yt:") }.mapNotNull(trackId).toSet()
}
