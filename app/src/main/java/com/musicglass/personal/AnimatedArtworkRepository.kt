package com.musicglass.personal

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal const val ANIMATED_ARTWORK_SETTLE_MS = 350L
private const val MAX_MEMORY_ENTRIES = 128

/**
 * Process-wide coordinator for animated cover art lookups.
 *
 * - 0 ms fast path for cached hits (including offline/metered playback when disk bytes exist).
 * - 350 ms skip-settle debounce before touching the network.
 * - Serialized provider fallback (Apple Music -> TIDAL) with a 128-entry positive/negative LRU
 *   and provisional upgrade when an album-less miss later receives album metadata.
 */
internal class AnimatedArtworkRepository(
    private val app: Context,
    private val runtime: RuntimeDependencies,
    private val providers: List<AnimatedArtworkProvider> = listOf(
        AppleMusicArtworkProvider(
            wallClock = runtime.clocks::wallTimeMillis,
            monotonicClock = runtime.clocks::monotonicMillis,
        ),
        TidalArtworkProvider(
            monotonicClock = runtime.clocks::monotonicMillis,
        ),
    ),
    private val urlIndex: () -> AnimatedArtworkUrlIndex = { AnimatedArtworkCache.index(app) },
    private val hasCachedMedia: (String) -> Boolean = { url -> AnimatedArtworkCache.hasCachedBytes(app, url) },
    private val isDataSaverOn: () -> Boolean = { dataSaverOn(app) },
) {
    private data class MemoryEntry(val cover: AnimatedCover?, val withAlbum: Boolean)

    private val memoryLock = Any()
    private val memory = object : LinkedHashMap<String, MemoryEntry>(MAX_MEMORY_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MemoryEntry>?): Boolean =
            size > MAX_MEMORY_ENTRIES
    }
    private val lookupMutex = Mutex()

    fun clearMemory() = synchronized(memoryLock) { memory.clear() }

    fun observe(
        videoId: String,
        title: String,
        artist: String,
        album: String?,
        enabled: Boolean,
        wifiOnly: Boolean,
    ): Flow<AnimatedCover?> = flow {
        val cleanId = videoId.removePrefix("yt:").trim()
        if (!enabled || cleanId.isEmpty() || videoId.startsWith("local:") || title.isBlank() || artist.isBlank()) {
            emit(null)
            return@flow
        }
        val hasAlbum = !album.isNullOrBlank()

        // 0 ms fast path: memory cache or disk URL index.
        val cached = checkExisting(cleanId, hasAlbum)
        if (cached != null) {
            emit(cached.cover?.takeIf { canPlayCover(it, wifiOnly) })
            return@flow
        }

        // Wait before hitting the network so rapid track skipping does zero lookups.
        runtime.wait(ANIMATED_ARTWORK_SETTLE_MS)

        val resolved = lookupMutex.withLock {
            val rechecked = checkExisting(cleanId, hasAlbum)
            if (rechecked != null) {
                return@withLock rechecked.cover?.takeIf { canPlayCover(it, wifiOnly) }
            }
            if (!canLookupOnline(wifiOnly)) return@withLock null

            var found: AnimatedCover? = null
            for (provider in providers) {
                found = provider.lookup(cleanId, title, artist, album)
                if (found != null) break
            }
            if (found != null) {
                withContext(runtime.dispatchers.io) { urlIndex().put(found) }
                writeMemory(cleanId, MemoryEntry(found, withAlbum = true))
            } else {
                writeMemory(cleanId, MemoryEntry(null, withAlbum = hasAlbum))
            }
            found
        }
        emit(resolved)
    }

    private suspend fun checkExisting(videoId: String, hasAlbum: Boolean): MemoryEntry? {
        readMemory(videoId, hasAlbum)?.let { return it }
        val fromDisk = withContext(runtime.dispatchers.io) { urlIndex().get(videoId) } ?: return null
        val entry = MemoryEntry(fromDisk, withAlbum = true)
        writeMemory(videoId, entry)
        return entry
    }

    private fun readMemory(videoId: String, hasAlbum: Boolean): MemoryEntry? = synchronized(memoryLock) {
        val entry = memory[videoId] ?: return null
        // Upgrade a provisional album-less miss once album metadata is available.
        if (entry.cover == null && !entry.withAlbum && hasAlbum) return null
        entry
    }

    private fun writeMemory(videoId: String, entry: MemoryEntry) = synchronized(memoryLock) {
        memory[videoId] = entry
    }

    private suspend fun canPlayCover(cover: AnimatedCover, wifiOnly: Boolean): Boolean {
        val cachedOnDisk = withContext(runtime.dispatchers.io) { hasCachedMedia(cover.primaryUrl) }
        if (cachedOnDisk) return true
        return canLookupOnline(wifiOnly)
    }

    private fun canLookupOnline(wifiOnly: Boolean): Boolean {
        if (isDataSaverOn()) return false
        val net = runtime.networkConditions()
        if (!net.validated) return false
        if (wifiOnly && !net.unmetered) return false
        return true
    }
}
