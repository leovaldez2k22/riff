package com.musicglass.personal

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

// Cache reduction, stage 1 (docs/cache-reduction-plan-2026-11-13.md): removals tied to an event. Each rule picks entries
// from the stage 0 listing; [cleanCache] removes them (never a protected song) and logs what went.

internal object CacheRules {
    private const val DAY_MS = 86_400_000L

    /**
     * Rule 4: a song skipped before it counted as listened loses what it loaded, if it was never heard. **Changed from the
     * plan** ("not in the cache when the play started"): the next song is usually loaded ahead before it starts, so that
     * test cannot tell a new song from a favourite; a song ever heard, or cached before the tags, keeps its entry.
     */
    fun skipped(entries: List<CacheEntryInfo>, scope: String, trackId: String) =
        entries.filter { it.scope == scope && it.trackId == trackId && !it.heard }

    /** Rule 4, second half (run by the daily sweep, stage 2): loaded but never heard, and untouched for [days]. */
    fun neverHeard(entries: List<CacheEntryInfo>, nowMs: Long, days: Int = 3) =
        entries.filter { it.trackId != null && !it.heard && nowMs - it.lastPlayedMs >= days * DAY_MS }

    /** Rules 5 and 7: these songs of [scope], every quality. */
    fun ofSongs(entries: List<CacheEntryInfo>, scope: String, trackIds: Set<String>) =
        entries.filter { it.scope == scope && it.trackId in trackIds }

    /** Rule 6, account: everything of [scope]. */
    fun ofScope(entries: List<CacheEntryInfo>, scope: String) = entries.filter { it.scope == scope }

    /** Rule 6, quality: a tagged entry of a quality no network setting uses now. Untagged ones are left to age expiry. */
    fun staleQuality(entries: List<CacheEntryInfo>, inUse: Set<String>) =
        entries.filter { it.quality != null && it.quality !in inUse }
}

/** The qualities songs are kept in now: the Wi-Fi pick, the mobile-data pick, and Data saver's Low. */
internal fun cacheQualitiesInUse(unmetered: SongQuality, metered: SongQuality): Set<String> = setOf(
    streamingAudioQuality(dataSaver = false, download = false, song = unmetered).name,
    streamingAudioQuality(dataSaver = false, download = false, song = metered).name,
    streamingAudioQuality(dataSaver = true, download = false).name)

/**
 * Removes what [pick] chooses from the cache's entries; one `cache_removed` line when anything went. Call on I/O. Only
 * an open cache: the app opens it at start, and a rule missed before that is the daily sweep's (stage 2).
 */
internal fun cleanCache(context: Context, rule: String, pick: (List<CacheEntryInfo>) -> List<CacheEntryInfo>): Int {
    if (!MusicDiskCache.isOpen) return 0
    val removed = MusicDiskCache.remove(context, pick(MusicDiskCache.entries(context)))
    if (removed.isNotEmpty()) PlaybackEventLog(context).append("cache_removed rule=$rule count=${removed.size} " +
        "mb=${"%.1f".format(java.util.Locale.ROOT, removed.sumOf { it.bytes } / 1_048_576.0)}")
    return removed.size
}

private val cacheCleanup = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** [cleanCache] off the caller's thread, for the screens and the service. A failure only leaves the entries in place. */
internal fun cleanCacheLater(context: Context, rule: String, pick: (List<CacheEntryInfo>) -> List<CacheEntryInfo>) {
    val app = context.applicationContext
    cacheCleanup.launch { runCatching { cleanCache(app, rule, pick) } }
}

/** Rule 7: a blocked song, or an artist's songs as listening history knows them (none with history off). */
internal fun cleanNeverPlay(context: Context, scope: String, entries: List<NeverPlayEntry>) {
    if (entries.isEmpty()) return
    val app = context.applicationContext
    cacheCleanup.launch {
        runCatching {
            val songs = entries.filter { !it.artist }.map { it.key }.toSet()
            val artists = entries.filter { it.artist }.map { it.key }
            val ofArtists = if (artists.isEmpty()) emptySet() else AppContainer.get(app).history.artistSongs(scope, artists)
            cleanCache(app, "never_play") { CacheRules.ofSongs(it, scope, songs + ofArtists) }
        }
    }
}

/**
 * Rule 4's event: the player moved on from a song, and how that play ended. Fed the service's transitions; [onSkip] gets
 * the song left when it was skipped.
 */
internal class CacheSkips(private val onSkip: (scope: String, trackId: String) -> Unit) {
    private var playing: Pair<String, String>? = null
    /** The song now playing, when it is a streamed one; also set by the ticks, so a restored queue's first song counts. */
    fun playing(scope: String, trackId: String?) { playing = trackId?.let { scope to it } }
    fun moved(scope: String, now: String?, ended: Int) {
        val left = playing
        playing(scope, now)
        if (ended == EncoreEnded.SKIPPED && left != null && left.second != now) onSkip(left.first, left.second)
    }
}
