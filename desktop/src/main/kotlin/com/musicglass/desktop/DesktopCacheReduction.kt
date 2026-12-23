package com.musicglass.desktop

import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/*
 * Task 13.6: Desktop port of Android 0.40.0 cache reduction (picks 1, 4, 5, 6, 7, 8, 9, 12, 14, 15).
 * Downloads are never removed by any cache rule or manual clear.
 */

internal const val CACHE_DAY_MS = 86_400_000L
internal const val CACHE_AGE_DEFAULT_DAYS = 30
internal val CACHE_AGE_CHOICES = listOf(14, 30, 60, 90, 0)
internal val MANUAL_CLEAR_DAYS = listOf(7, 14, 30)
internal const val SKIP_CLEAN_DELAY_MS = 2_000L

/** Stage 3 (pick 8): play-count-aware eviction rank bonus (3 days per play in last 90 days, capped at 20 plays). */
internal const val CACHE_PLAY_BONUS_MS = 3 * CACHE_DAY_MS
internal const val CACHE_PLAY_BONUS_MAX = 20
internal const val CACHE_PLAYS_DAYS = 90L

/** Stage 4b: long-song threshold (14 min) and 1 MB piece bound; desktop already loads without a 15-min cap. */
internal const val RIFF_AHEAD_MAX_MS = 15 * 60_000L
internal const val LONG_SONG_MS = RIFF_AHEAD_MAX_MS - 60_000L
internal const val LONG_SONG_PIECE_BYTES = 1L * 1024 * 1024

/** Stage 5 (pick 12): explicit 100 MB artwork disk cache limit. */
internal const val ARTWORK_DISK_LIMIT_BYTES = 100L * 1024 * 1024

/** Stage 0: a play counts as listened at min(30 s, half the song). */
internal fun listenedThresholdMs(durationMs: Long): Long = minOf(30_000L, durationMs / 2)

/** Stage 0: tag metadata stored with a cached representation so rules work even outside any index. */
internal data class CacheEntryTag(
    val scope: String,
    val trackId: String,
    val quality: String,
    val heard: Boolean = false,
)

/** Stage 0: one cached playback audio entry. */
internal data class CacheEntryInfo(
    val key: String,
    val scope: String?,
    val trackId: String?,
    val quality: String?,
    val bytes: Long,
    val lastPlayedMs: Long,
    val heard: Boolean,
)

/** Stage 0: songs currently playing, preloading, blending, or being copied for Sing — never removed by rules. */
internal object DesktopCacheProtection {
    private val held = ConcurrentHashMap<String, Set<String>>()
    fun hold(holder: String, trackIds: Set<String>) { if (trackIds.isEmpty()) held.remove(holder) else held[holder] = trackIds }
    fun release(holder: String) { held.remove(holder) }
    fun protects(entry: CacheEntryInfo): Boolean {
        val all = held.values.flatten().toSet()
        return entry.trackId != null && entry.trackId in all
    }
    internal fun clearForTest() = held.clear()
}

/** Stage 0: marks a song's cache entries heard once a play reaches [listenedThresholdMs]. */
internal class DesktopCacheHeard(private val mark: (scope: String, trackId: String) -> Unit) {
    private var play: String? = null
    private var ms = 0L
    private var done = false
    fun tick(scope: String, trackId: String, durationMs: Long, deltaMs: Long, newPlay: Boolean) {
        if (newPlay || play != trackId) { play = trackId; ms = 0L; done = false }
        ms += deltaMs.coerceAtLeast(0L)
        if (!done && durationMs > 0 && ms >= listenedThresholdMs(durationMs)) { done = true; mark(scope, trackId) }
    }
}

/** Stage 0: census line matching Android's `cache_census` format. */
internal fun cacheCensus(entries: List<CacheEntryInfo>, nowMs: Long, downloaded: (scope: String, trackId: String) -> Boolean): String {
    fun older(days: Int) = entries.filter { nowMs - it.lastPlayedMs >= days * CACHE_DAY_MS }.sumOf { it.bytes }
    val songs = entries.filter { it.trackId != null }
    val unheard = songs.filter { !it.heard }
    val duplicated = songs.filter { it.scope != null && downloaded(it.scope, it.trackId!!) }
    val mb = { bytes: Long -> "%.1f".format(Locale.ROOT, bytes / 1_048_576.0) }
    return "cache_census entries=${entries.size} songs=${songs.size} mb=${mb(entries.sumOf { it.bytes })}" +
        " over_7d_mb=${mb(older(7))} over_30d_mb=${mb(older(30))} over_90d_mb=${mb(older(90))}" +
        " unheard=${unheard.size} unheard_mb=${mb(unheard.sumOf { it.bytes })}" +
        " downloaded=${duplicated.size} downloaded_mb=${mb(duplicated.sumOf { it.bytes })}" +
        " untagged=${songs.count { it.quality == null }}"
}

/** Stages 1 & 2: pure cache removal rules (picks 1, 4, 5, 6, 7). */
internal object CacheRules {
    fun skipped(entries: List<CacheEntryInfo>, scope: String, trackId: String): List<CacheEntryInfo> =
        entries.filter { it.scope == scope && it.trackId == trackId && !it.heard }

    fun neverHeard(entries: List<CacheEntryInfo>, nowMs: Long, days: Int = 3): List<CacheEntryInfo> =
        entries.filter { it.trackId != null && !it.heard && nowMs - it.lastPlayedMs >= days * CACHE_DAY_MS }

    fun ofSongs(entries: List<CacheEntryInfo>, scope: String, trackIds: Set<String>): List<CacheEntryInfo> =
        entries.filter { it.scope == scope && it.trackId in trackIds }

    fun ofScope(entries: List<CacheEntryInfo>, scope: String): List<CacheEntryInfo> =
        entries.filter { it.scope == scope }

    fun staleQuality(entries: List<CacheEntryInfo>, inUse: Set<String>): List<CacheEntryInfo> =
        entries.filter { it.quality != null && it.quality !in inUse }

    fun aged(entries: List<CacheEntryInfo>, nowMs: Long, days: Int): List<CacheEntryInfo> =
        if (days <= 0) emptyList() else entries.filter { it.trackId != null && nowMs - it.lastPlayedMs >= days * CACHE_DAY_MS }
}

internal fun cacheQualitiesInUse(unmetered: StreamQuality, metered: StreamQuality): Set<String> = setOf(
    DesktopStreamingPolicy(unmeteredQuality = unmetered, meteredQuality = metered, dataSaver = false).quality(WindowsNetworkCost.Result(1), false).name,
    DesktopStreamingPolicy(unmeteredQuality = unmetered, meteredQuality = metered, dataSaver = false).quality(WindowsNetworkCost.Result(2), false).name,
    DesktopStreamingPolicy(unmeteredQuality = unmetered, meteredQuality = metered, dataSaver = true).quality(WindowsNetworkCost.Result(1), false).name,
)

internal fun skipNeedsRetry(rule: String, entries: List<CacheEntryInfo>): Boolean =
    rule == "skip" && entries.isNotEmpty() && entries.all { it.bytes == 0L }

/** Stage 1 (rule 4): tracks when a streamed song was skipped before counting as listened. */
internal class CacheSkips(private val onSkip: (scope: String, trackId: String) -> Unit) {
    private var playing: Pair<String, String>? = null
    fun playing(scope: String, trackId: String?) { playing = trackId?.let { scope to it } }
    fun moved(scope: String, now: String?, skipped: Boolean) {
        val left = playing
        playing(scope, now)
        if (skipped && left != null && left.second != now) onSkip(left.first, left.second)
    }
}

/** Stage 2: ordered sweep picks (`never_heard`, `downloaded`, `quality`, `aged`); each entry counted once. */
internal fun sweepPicks(
    entries: List<CacheEntryInfo>,
    nowMs: Long,
    maxAgeDays: Int,
    inUse: Set<String>,
    downloaded: (scope: String, trackId: String) -> Boolean,
): LinkedHashMap<String, List<CacheEntryInfo>> {
    val taken = HashSet<String>()
    val picks = linkedMapOf<String, List<CacheEntryInfo>>()
    fun rule(name: String, chosen: List<CacheEntryInfo>) { picks[name] = chosen.filter { taken.add(it.key) } }
    rule("never_heard", CacheRules.neverHeard(entries, nowMs))
    rule("downloaded", entries.filter { it.scope != null && it.trackId != null && downloaded(it.scope, it.trackId) })
    rule("quality", CacheRules.staleQuality(entries, inUse))
    rule("aged", CacheRules.aged(entries, nowMs, maxAgeDays))
    return picks
}

/** Stage 3 (pick 8): eviction rank (last touch + 3 days per play in last 90 days, max 20 plays). */
internal fun cacheRank(lastTouchMs: Long, plays: Int): Long =
    lastTouchMs + plays.coerceIn(0, CACHE_PLAY_BONUS_MAX) * CACHE_PLAY_BONUS_MS

/**
 * Stage 4 / Phase 15.18 (phone Phase 1b, owner 24 Nov 2026): whole-song loading runs on metered networks too;
 * only Data saver limits ahead-loading to one minute (`DATA_SAVER_AHEAD_MS`). Reverses Task 13.6 pick 9's metered gate.
 */
internal fun wholeSongAllowed(dataSaver: Boolean, metered: Boolean = false): Boolean = !dataSaver

/** Stage 4 / Phase 15.18: ahead-loading limit for `HttpRangeByteSource` (null = whole song; 60 s only on Data saver). */
internal fun desktopAheadLimitMs(dataSaver: Boolean, metered: Boolean = false): Long? =
    if (wholeSongAllowed(dataSaver, metered)) null else DATA_SAVER_AHEAD_MS

/** Stage 4b: long-song piece reading & background whole-song fetch eligibility (no 15-min limit). */
internal fun longSongPieces(cacheKey: String?, durationMs: Long?): Boolean = cacheKey != null && (durationMs ?: 0L) >= LONG_SONG_MS
internal fun longSongFetchWanted(offered: Boolean, playing: Boolean, dataSaver: Boolean, metered: Boolean): Boolean =
    offered && playing && wholeSongAllowed(dataSaver, metered)

/** Stage 6 (picks 14 & 15): storage sizes across desktop stores and manual clear preview. */
internal data class DesktopStorageSizes(
    val downloadsBytes: Long,
    val downloads: Int,
    val cacheBytes: Long,
    val cacheSongs: Int,
    val singBytes: Long,
    val lyricsBytes: Long,
    val artworkBytes: Long,
    val otherBytes: Long,
)

internal fun folderBytes(file: File): Long =
    if (!file.exists()) 0L else file.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

internal fun manualClearSizes(entries: List<CacheEntryInfo>, nowMs: Long): Map<Int, Long> =
    MANUAL_CLEAR_DAYS.associateWith { days -> CacheRules.aged(entries, nowMs, days).filterNot(DesktopCacheProtection::protects).sumOf { it.bytes } }

internal fun measureDesktopStorage(
    root: File,
    downloadCount: Int = 0,
    downloadBytes: Long = 0L,
): DesktopStorageSizes {
    val audioDir = File(root, "audio-cache")
    val verifiedBlocks = File(audioDir, "verified-blocks")
    val entries = DesktopCacheStore(verifiedBlocks).entries()
    val cacheBytes = entries.sumOf { it.bytes }
    val singBytes = folderBytes(File(root, "sing"))
    val lyricsBytes = folderBytes(File(root, "lyrics"))
    // Owner pass, 27 November 2026: covers live in "cover-art" (DesktopLibraryController); "artwork" never existed, so
    // Storage always read 0 B while about 100 MB of covers were kept.
    val artworkBytes = folderBytes(File(root, "cover-art")) + folderBytes(File(root, "artwork-incoming"))
    val automixBytes = folderBytes(File(root, "automix"))
    val otherBytes = (folderBytes(audioDir) - cacheBytes).coerceAtLeast(0L) + automixBytes
    return DesktopStorageSizes(
        downloadsBytes = downloadBytes,
        downloads = downloadCount,
        cacheBytes = cacheBytes,
        cacheSongs = entries.count { it.trackId != null },
        singBytes = singBytes,
        lyricsBytes = lyricsBytes,
        artworkBytes = artworkBytes,
        otherBytes = otherBytes,
    )
}

internal fun formatStorageSize(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> String.format(Locale.ROOT, "%.2f GB", bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> String.format(Locale.ROOT, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1_024L -> String.format(Locale.ROOT, "%.0f KB", bytes / 1_024.0)
    else -> "$bytes B"
}

/**
 * Manages desktop's persistent `verified-blocks` playback cache entries: tags, heard state, daily sweep (with 24 h
 * guard), event-driven removal, and manual clear. Never touches downloads.
 */
internal class DesktopCacheStore(private val verifiedBlocksRoot: File) {
    private val stateFile = File(verifiedBlocksRoot, "cache-reduction.properties")

    fun entries(): List<CacheEntryInfo> {
        val dirs = verifiedBlocksRoot.listFiles().orEmpty()
            .filter { it.name.matches(Regex("[0-9a-f]{64}")) && Files.isDirectory(it.toPath(), LinkOption.NOFOLLOW_LINKS) }
        return dirs.map { dir ->
            val meta = readTag(dir)
            val blocks = dir.listFiles { f -> f.name.endsWith(".block") }.orEmpty()
            val bytes = blocks.sumOf { it.length() }
            // 23 December 2026: opening a song leaves its mark on the folder, not on its blocks. Reading the blocks alone gave
            // the day the song was fetched, so one played every day was still removed as unused.
            val newest = maxOf(blocks.maxOfOrNull { it.lastModified() } ?: 0L, dir.lastModified())
            CacheEntryInfo(
                key = dir.name,
                scope = meta?.scope,
                trackId = meta?.trackId,
                quality = meta?.quality,
                bytes = bytes,
                lastPlayedMs = newest,
                heard = meta == null || meta.heard, // untagged legacy entries count as heard
            )
        }
    }

    /** Every kept copy of the song: a play may be counted under another scope than the one it was fetched for. */
    fun markHeardAnywhere(trackId: String): Int {
        var marked = 0
        for (dir in verifiedBlocksRoot.listFiles().orEmpty()) {
            if (!dir.name.matches(Regex("[0-9a-f]{64}"))) continue
            val tag = readTag(dir)?.takeIf { it.trackId == trackId && !it.heard } ?: continue
            writeTag(dir, tag.copy(heard = true)); marked++
        }
        return marked
    }

    fun markHeard(scope: String, trackId: String): Int {
        var marked = 0
        for (dir in verifiedBlocksRoot.listFiles().orEmpty()) {
            if (!dir.isDirectory || !dir.name.matches(Regex("[0-9a-f]{64}"))) continue
            val tag = readTag(dir) ?: continue
            if (tag.scope == scope && tag.trackId == trackId && !tag.heard) {
                writeTag(dir, tag.copy(heard = true))
                marked++
            }
        }
        return marked
    }

    /** Removes [chosen] entries whole unless protected or currently OS-leased. Never touches downloads. */
    fun remove(chosen: List<CacheEntryInfo>): List<CacheEntryInfo> = chosen.filter { entry ->
        if (DesktopCacheProtection.protects(entry)) return@filter false
        val dir = File(verifiedBlocksRoot, entry.key)
        if (!dir.isDirectory || dir.canonicalFile.parentFile != verifiedBlocksRoot.canonicalFile) return@filter false
        if (hasActiveLease(dir)) return@filter false
        runCatching {
            Files.walkFileTree(dir.toPath(), object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult { Files.delete(file); return FileVisitResult.CONTINUE }
                override fun postVisitDirectory(d: Path, error: IOException?): FileVisitResult { if (error != null) throw error; Files.delete(d); return FileVisitResult.CONTINUE }
            })
        }.isSuccess
    }

    fun maxAgeDays(): Int = readProps().getProperty("max_age_days")?.toIntOrNull()?.takeIf { it in CACHE_AGE_CHOICES } ?: CACHE_AGE_DEFAULT_DAYS

    fun setMaxAgeDays(days: Int) {
        require(days in CACHE_AGE_CHOICES)
        val p = readProps(); p.setProperty("max_age_days", days.toString()); writeProps(p)
    }

    /** Runs the ordered sweep at most once per 24 h unless [force]. Returns log line or null if skipped. */
    fun sweep(
        nowMs: Long = System.currentTimeMillis(),
        maxAgeDays: Int = maxAgeDays(),
        inUse: Set<String> = cacheQualitiesInUse(StreamQuality.Medium, StreamQuality.Medium),
        downloaded: (scope: String, trackId: String) -> Boolean = { _, _ -> false },
        force: Boolean = false,
    ): String? {
        val props = readProps()
        val last = props.getProperty("swept_at")?.toLongOrNull() ?: 0L
        if (!force && last in (nowMs - CACHE_DAY_MS + 1)..nowMs) return null
        val started = System.nanoTime()
        val picks = sweepPicks(entries(), nowMs, maxAgeDays, inUse, downloaded)
        val removed = picks.mapValues { (_, list) -> remove(list) }
        props.setProperty("swept_at", nowMs.toString()); writeProps(props)
        val mb = removed.values.flatten().sumOf { it.bytes } / 1_048_576.0
        val tookMs = (System.nanoTime() - started) / 1_000_000
        return "cache_sweep " + removed.entries.joinToString(" ") { (r, gone) -> "$r=${gone.size}" } +
            " mb=${"%.1f".format(Locale.ROOT, mb)} ms=$tookMs"
    }

    fun clearAll(): List<CacheEntryInfo> = remove(entries())

    private fun readProps(): java.util.Properties = java.util.Properties().apply {
        if (stateFile.isFile) runCatching { stateFile.inputStream().use(::load) }
    }

    private fun writeProps(props: java.util.Properties) {
        verifiedBlocksRoot.mkdirs()
        runCatching { stateFile.outputStream().use { props.store(it, "Desktop cache reduction state") } }
    }

    companion object {
        private const val META_NAME = "meta.tsv"

        fun readTag(dir: File): CacheEntryTag? {
            val file = File(dir, META_NAME)
            if (!file.isFile || file.length() > 4096) return null
            val parts = runCatching { file.readText(Charsets.UTF_8).trim().split('\t') }.getOrNull() ?: return null
            if (parts.size < 4 || parts[0].isEmpty() || parts[1].isEmpty() || parts[2].isEmpty()) return null
            return CacheEntryTag(parts[0], parts[1], parts[2], parts[3] == "1")
        }

        fun writeTag(dir: File, tag: CacheEntryTag) {
            val existing = readTag(dir)
            val heard = tag.heard || existing?.heard == true
            val line = "${tag.scope.replace('\t', ' ')}\t${tag.trackId.replace('\t', ' ')}\t${tag.quality.replace('\t', ' ')}\t${if (heard) "1" else "0"}\n"
            runCatching { File(dir, META_NAME).writeText(line, Charsets.UTF_8) }
        }

        internal fun hasActiveLease(dir: File): Boolean {
            val leases = dir.listFiles { f -> f.name.endsWith(".lease") }.orEmpty()
            for (file in leases) {
                try {
                    FileChannel.open(file.toPath(), StandardOpenOption.READ, StandardOpenOption.WRITE).use { ch ->
                        val lock = try { ch.tryLock() } catch (_: java.nio.channels.OverlappingFileLockException) { null }
                        if (lock == null) return true else { lock.release(); file.delete() }
                    }
                } catch (_: IOException) { return true }
            }
            return false
        }
    }
}
