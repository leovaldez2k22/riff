package com.musicglass.desktop

import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * T5.2: the animated cover cache, sibling of `audio-cache`.
 *
 * `animated-artwork-v1/` holds at most [ANIMATED_ARTWORK_MAX_BYTES] (150 MiB) of looping cover media, in LRU order,
 * and never writes while the drive would fall under [ANIMATED_ARTWORK_KEEP_FREE_BYTES] (2 GiB). The URL index
 * `animated-artwork-urls-v1.tsv` is bounded to 512 songs and keeps each row 14 days, so reopening Now Playing skips the
 * provider search. A daily 04:00 local-time prune clears both, independent of every other cache.
 */
internal const val ANIMATED_ARTWORK_DIR = "animated-artwork-v1"
internal const val ANIMATED_ARTWORK_URLS_FILE = "animated-artwork-urls-v1.tsv"
internal const val ANIMATED_ARTWORK_MAX_BYTES = 150L * 1024 * 1024
internal const val ANIMATED_ARTWORK_KEEP_FREE_BYTES = 2L * 1024 * 1024 * 1024
internal const val ANIMATED_ARTWORK_URL_TTL_MS = 14L * 86_400_000L
internal const val ANIMATED_ARTWORK_MAX_URLS = 512
private const val ANIMATED_ARTWORK_MEDIA_DIR = "media"
private const val ANIMATED_ARTWORK_PRUNE_FILE = "last-prune.txt"

/** Next local 04:00 boundary strictly after [now]. */
internal fun nextDailyClearAt4Am(now: ZonedDateTime): ZonedDateTime {
    val today4Am = now.toLocalDate().atTime(LocalTime.of(4, 0)).atZone(now.zone)
    return if (now.isBefore(today4Am)) today4Am else today4Am.plusDays(1)
}

/** Most recent local 04:00 date boundary at or before [now] (used to catch missed clears after power-off). */
internal fun latestDailyClearBoundary(now: ZonedDateTime): LocalDate =
    if (now.toLocalTime().isBefore(LocalTime.of(4, 0))) now.toLocalDate().minusDays(1) else now.toLocalDate()

private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

private fun digest(value: String): String =
    hex(MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)))

private data class StoredRow(
    val cover: AnimatedCover,
    val updatedAtMs: Long,
    val lastUsedMs: Long,
    val fileName: String,
    val bytes: Long,
)

/**
 * Bounded TSV index mapping `videoId -> AnimatedCover + media file`; call on I/O only. Every stored URL and redirect
 * result must still pass the provider allowlist when the file is read back.
 */
internal class AnimatedArtworkUrlIndex(
    private val file: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val allowLoopbackForTests: Boolean = false,
) {
    private val lock = Any()
    private val rows = LinkedHashMap<String, StoredRow>()
    private var loaded = false

    fun get(videoId: String): AnimatedCover? = getRow(videoId)?.cover

    fun mediaName(videoId: String): String? = getRow(videoId)?.fileName?.takeIf { it.isNotBlank() }

    fun bytesFor(videoId: String): Long = getRow(videoId)?.bytes ?: 0L

    private fun getRow(videoId: String): StoredRow? = synchronized(lock) {
        ensureLoaded()
        val row = rows[videoId] ?: return null
        val now = clock()
        if (now - row.updatedAtMs > ANIMATED_ARTWORK_URL_TTL_MS || now < row.updatedAtMs - ANIMATED_ARTWORK_URL_TTL_MS) {
            rows.remove(videoId)
            persistLocked()
            return null
        }
        rows[videoId] = row.copy(lastUsedMs = now)
        row.copy(lastUsedMs = now)
    }

    fun put(cover: AnimatedCover, fileName: String = "", bytes: Long = 0L) = synchronized(lock) {
        if (!isAllowedAnimatedArtworkUrl(cover.primaryUrl, allowLoopbackForTests)) return@synchronized
        ensureLoaded()
        val now = clock()
        val previous = rows[cover.videoId]
        rows.remove(cover.videoId)
        rows[cover.videoId] = StoredRow(cover, now, now, fileName, bytes.coerceAtLeast(0L))
        if (previous != null && previous.fileName.isNotBlank() && previous.fileName != fileName) {
            runCatching { File(file.parentFile, "$ANIMATED_ARTWORK_MEDIA_DIR/${previous.fileName}").delete() }
        }
        pruneLocked()
        persistLocked()
    }

    fun remove(videoId: String) = synchronized(lock) {
        ensureLoaded()
        if (rows.remove(videoId) != null) persistLocked()
    }

    /** Rows oldest-used first, for LRU eviction. */
    fun oldest(): List<Pair<String, Long>> = synchronized(lock) {
        ensureLoaded()
        rows.entries.sortedBy { it.value.lastUsedMs }.map { it.key to it.value.bytes }
    }

    fun rowCount(): Int = synchronized(lock) { ensureLoaded(); rows.size }

    fun totalBytes(): Long = synchronized(lock) { ensureLoaded(); rows.values.sumOf { it.bytes } }

    fun forUrl(url: String): String? = synchronized(lock) {
        ensureLoaded()
        rows.entries.firstOrNull { it.value.cover.primaryUrl == url || it.value.cover.fallbackUrl == url }?.key
    }

    fun clear() = synchronized(lock) {
        loaded = true
        rows.clear()
        runCatching { if (file.exists()) file.delete() }
    }

    fun prune() = synchronized(lock) {
        ensureLoaded()
        pruneLocked()
        persistLocked()
    }

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        if (!file.exists()) return
        val now = clock()
        runCatching {
            file.readLines().forEach { line ->
                if (line.isBlank()) return@forEach
                val parts = line.split('\t')
                if (parts.size < 8) return@forEach
                val videoId = parts[0]
                val source = AnimatedCoverSource.fromKey(parts[1]) ?: return@forEach
                val mimeType = parts[2]
                val primaryUrl = parts[3]
                val fallbackUrl = parts[4].ifEmpty { null }
                val tallUrl = parts[5].ifEmpty { null }
                val updatedAt = parts[6].toLongOrNull() ?: return@forEach
                val lastUsed = parts.getOrNull(7)?.toLongOrNull() ?: updatedAt
                val fileName = parts.getOrNull(8).orEmpty()
                val bytes = parts.getOrNull(9)?.toLongOrNull() ?: 0L
                if (videoId.isBlank() || mimeType.isBlank()) return@forEach
                if (!isAllowedAnimatedArtworkUrl(primaryUrl, allowLoopbackForTests)) return@forEach
                if (fallbackUrl != null && !isAllowedAnimatedArtworkUrl(fallbackUrl, allowLoopbackForTests)) return@forEach
                if (now - updatedAt > ANIMATED_ARTWORK_URL_TTL_MS) return@forEach
                rows[videoId] = StoredRow(
                    AnimatedCover(videoId, source, primaryUrl, fallbackUrl, tallUrl, mimeType),
                    updatedAt, lastUsed, fileName, bytes.coerceAtLeast(0L),
                )
            }
        }
        pruneLocked()
    }

    private fun pruneLocked() {
        val now = clock()
        val iter = rows.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (now - entry.value.updatedAtMs > ANIMATED_ARTWORK_URL_TTL_MS) iter.remove()
        }
        while (rows.size > ANIMATED_ARTWORK_MAX_URLS) {
            rows.remove(rows.keys.first())
        }
    }

    private fun persistLocked() {
        runCatching {
            file.parentFile?.mkdirs()
            val text = buildString {
                rows.values.forEach { row ->
                    append(clean(row.cover.videoId)).append('\t')
                        .append(clean(row.cover.source.key)).append('\t')
                        .append(clean(row.cover.mimeType)).append('\t')
                        .append(clean(row.cover.primaryUrl)).append('\t')
                        .append(clean(row.cover.fallbackUrl.orEmpty())).append('\t')
                        .append(clean(row.cover.tallUrl.orEmpty())).append('\t')
                        .append(row.updatedAtMs).append('\t')
                        .append(row.lastUsedMs).append('\t')
                        .append(clean(row.fileName)).append('\t')
                        .append(row.bytes).append('\n')
                }
            }
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(file)) {
                file.writeText(text)
                tmp.delete()
            }
        }
    }

    private fun clean(value: String): String =
        value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ').trim()
}

/**
 * Bounded media + URL cache. Every write is checked against [ANIMATED_ARTWORK_MAX_BYTES] and the drive's free-space
 * floor; [trimToLimit] evicts least-recently-used covers first.
 */
internal class AnimatedArtworkCache(
    val root: File = File(DesktopPaths.root, ANIMATED_ARTWORK_DIR),
    private val maxBytes: Long = ANIMATED_ARTWORK_MAX_BYTES,
    private val keepFreeBytes: Long = ANIMATED_ARTWORK_KEEP_FREE_BYTES,
    private val freeBytes: (File) -> Long = { it.usableSpace },
    private val clock: () -> Long = System::currentTimeMillis,
    allowLoopbackForTests: Boolean = false,
) {
    val index = AnimatedArtworkUrlIndex(File(root, ANIMATED_ARTWORK_URLS_FILE), clock, allowLoopbackForTests)

    fun mediaDir(): File = File(root, ANIMATED_ARTWORK_MEDIA_DIR)

    fun mediaFile(cover: AnimatedCover): File {
        val name = index.mediaName(cover.videoId)
        return if (name.isNullOrBlank()) File(mediaDir(), "${digest(cover.primaryUrl)}.media")
        else File(mediaDir(), name)
    }

    /** True when the cached row's media exists; enables offline and metered replay with no network call. */
    fun hasCachedBytes(url: String): Boolean {
        val videoId = index.forUrl(url) ?: return false
        return mediaFor(videoId)?.isFile == true
    }

    fun mediaFor(videoId: String): File? {
        val name = index.mediaName(videoId) ?: return null
        return File(mediaDir(), name).takeIf { it.isFile && it.length() > 0L }
    }

    /** True while the drive has more than the 2 GiB floor; media is not written otherwise. */
    fun canStore(): Boolean = runCatching {
        root.mkdirs()
        freeBytes(root) > keepFreeBytes
    }.getOrDefault(false)

    /** Records the URL even when media cannot be stored, so a later play skips the provider search. */
    fun register(cover: AnimatedCover) = index.put(cover)

    fun registerMedia(cover: AnimatedCover, file: File) {
        if (!file.isFile || file.length() <= 0L) return
        index.put(cover, file.name, file.length())
        trimToLimit()
    }

    fun touch(videoId: String) {
        index.get(videoId)
    }

    /** Evicts oldest-used covers until the media budget is met; orphan files are removed after the indexed ones. */
    fun trimToLimit() {
        var total = index.totalBytes()
        for ((videoId, bytes) in index.oldest()) {
            if (total <= maxBytes) break
            mediaFor(videoId)?.let { runCatching { it.delete() } }
            index.remove(videoId)
            total = (total - bytes).coerceAtLeast(0L)
        }
        if (total > maxBytes) {
            mediaDir().listFiles()?.sortedBy { it.lastModified() }?.forEach { file ->
                if (total <= maxBytes) return
                total = (total - file.length()).coerceAtLeast(0L)
                runCatching { file.delete() }
            }
        }
    }

    fun usedBytes(): Long =
        (mediaDir().listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L) +
            File(root, ANIMATED_ARTWORK_URLS_FILE).length()

    /** Clears media and the URL index, keeping the prune marker. */
    fun clear() {
        index.clear()
        mediaDir().listFiles()?.forEach { runCatching { it.deleteRecursively() } }
    }

    /** Removes the whole directory (account deletion / storage clear). */
    fun wipe() {
        index.clear()
        runCatching { root.deleteRecursively() }
    }

    /**
     * Runs the daily 04:00 clear once per local day. The first ever call only records the boundary, as the phone does,
     * so installing Riff does not immediately clear a cache that does not exist yet.
     */
    fun pruneIfDue(now: ZonedDateTime = ZonedDateTime.now()): Boolean {
        val boundary = latestDailyClearBoundary(now).toString()
        val marker = File(root, ANIMATED_ARTWORK_PRUNE_FILE)
        val last = runCatching { marker.readText().trim() }.getOrNull()
        if (last == null) {
            runCatching { root.mkdirs(); marker.writeText(boundary) }
            return false
        }
        if (last == boundary) return false
        clear()
        runCatching { root.mkdirs(); marker.writeText(boundary) }
        return true
    }
}
