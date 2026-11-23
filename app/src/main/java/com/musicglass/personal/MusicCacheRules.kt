package com.musicglass.personal

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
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

/**
 * ExoPlayer closes the skipped song's CacheDataSink asynchronously on its loader thread (~0.2–1.2 s observed on device).
 * Waiting briefly before removing ensures we delete the committed span instead of racing while bytes == 0.
 */
internal const val SKIP_CLEAN_DELAY_MS = 2_000L

internal fun skipNeedsRetry(rule: String, entries: List<CacheEntryInfo>): Boolean =
    rule == "skip" && entries.isNotEmpty() && entries.all { it.bytes == 0L }

/** [cleanCache] off the caller's thread, for the screens and the service. A failure only leaves the entries in place. */
internal fun cleanCacheLater(context: Context, rule: String,
    delayMs: Long = if (rule == "skip") SKIP_CLEAN_DELAY_MS else 0L,
    pick: (List<CacheEntryInfo>) -> List<CacheEntryInfo>) {
    val app = context.applicationContext
    cacheCleanup.launch {
        try {
            if (delayMs > 0L) delay(delayMs)
            if (MusicDiskCache.isOpen && skipNeedsRetry(rule, pick(MusicDiskCache.entries(app)))) delay(SKIP_CLEAN_DELAY_MS)
            cleanCache(app, rule, pick)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Cleanup can be retried on the next cache event.
        }
    }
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

// Stage 2: age expiry and the daily sweep.

internal const val MUSIC_CACHE_PREFS = "music_cache"
internal const val CACHE_MAX_AGE_KEY = "max_age_days"
private const val CACHE_SWEPT_AT_KEY = "swept_at"
/** "Remove cached songs not played in": 14, 30, 60 or 90 days, or 0 for Never. Owner, 13 Nov: 30 days by default. */
internal val CACHE_AGE_CHOICES = listOf(14, 30, 60, 90, 0)
internal const val CACHE_AGE_DEFAULT_DAYS = 30

internal fun cacheMaxAgeDays(context: Context): Int =
    context.getSharedPreferences(MUSIC_CACHE_PREFS, Context.MODE_PRIVATE).getInt(CACHE_MAX_AGE_KEY, CACHE_AGE_DEFAULT_DAYS)
        .takeIf { it in CACHE_AGE_CHOICES } ?: CACHE_AGE_DEFAULT_DAYS

internal fun setCacheMaxAgeDays(context: Context, days: Int) {
    require(days in CACHE_AGE_CHOICES)
    context.getSharedPreferences(MUSIC_CACHE_PREFS, Context.MODE_PRIVATE).edit().putInt(CACHE_MAX_AGE_KEY, days).apply()
}

/** A song entry not played for [days] (0: never removed by age). Whole entries, by their newest span touch, no play bonus. */
internal fun CacheRules.aged(entries: List<CacheEntryInfo>, nowMs: Long, days: Int) =
    if (days <= 0) emptyList() else entries.filter { it.trackId != null && nowMs - it.lastPlayedMs >= days * 86_400_000L }

/**
 * The sweep's picks, rule by rule in the plan's order (never heard for three days, downloaded, stale quality, age); an
 * entry is counted under the first rule that picks it.
 */
internal fun sweepPicks(entries: List<CacheEntryInfo>, nowMs: Long, maxAgeDays: Int, inUse: Set<String>,
    downloaded: (scope: String, trackId: String) -> Boolean): LinkedHashMap<String, List<CacheEntryInfo>> {
    val taken = HashSet<String>()
    val picks = linkedMapOf<String, List<CacheEntryInfo>>()
    fun rule(name: String, chosen: List<CacheEntryInfo>) { picks[name] = chosen.filter { taken.add(it.key) } }
    rule("never_heard", CacheRules.neverHeard(entries, nowMs))
    rule("downloaded", entries.filter { it.scope != null && it.trackId != null && downloaded(it.scope, it.trackId) })
    rule("quality", CacheRules.staleQuality(entries, inUse))
    rule("aged", CacheRules.aged(entries, nowMs, maxAgeDays))
    return picks
}

/**
 * The daily sweep: run after the disk cache opens, on I/O, at most once in 24 hours unless [force]. Writes one
 * `cache_sweep` line with what each rule removed. Returns false when it did not run.
 */
internal fun sweepCache(context: Context, nowMs: Long = System.currentTimeMillis(), force: Boolean = false,
    log: (String) -> Unit = { PlaybackEventLog(context).append(it) }): Boolean {
    if (!MusicDiskCache.isOpen) return false
    val prefs = context.getSharedPreferences(MUSIC_CACHE_PREFS, Context.MODE_PRIVATE)
    val last = prefs.getLong(CACHE_SWEPT_AT_KEY, 0L)
    if (!force && last in (nowMs - 86_400_000L + 1)..nowMs) return false
    val started = android.os.SystemClock.elapsedRealtime()
    val saver = context.getSharedPreferences(DATA_SAVER_PREFS, Context.MODE_PRIVATE)
    val inUse = cacheQualitiesInUse(networkSongQuality(saver, metered = false), networkSongQuality(saver, metered = true))
    val offline = OfflineMusicStore.get(context)
    val picks = sweepPicks(MusicDiskCache.entries(context), nowMs, cacheMaxAgeDays(context), inUse) { scope, id -> offline.audio(scope, id) != null }
    val removed = picks.mapValues { (_, chosen) -> MusicDiskCache.remove(context, chosen) }
    prefs.edit().putLong(CACHE_SWEPT_AT_KEY, nowMs).apply()
    val mb = removed.values.flatten().sumOf { it.bytes } / 1_048_576.0
    log("cache_sweep " + removed.entries.joinToString(" ") { (rule, gone) -> "$rule=${gone.size}" } +
        " mb=${"%.1f".format(java.util.Locale.ROOT, mb)} ms=${android.os.SystemClock.elapsedRealtime() - started}")
    return true
}
