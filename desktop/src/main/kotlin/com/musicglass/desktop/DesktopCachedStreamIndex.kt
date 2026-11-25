package com.musicglass.desktop

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** What a song's cached stream needs to open from disk: no address, header or cookie. */
internal data class DesktopCachedStreamEntry(val representationKey: String, val contentLength: Long, val durationMs: Long, val loudnessDb: Double?) {
    init {
        require(representationKey.matches(KEY) && contentLength in 1..134_217_728L && durationMs >= 0)
        require(loudnessDb == null || loudnessDb.isFinite())
    }
    companion object { val KEY = Regex("[0-9a-f]{64}") }
}

/**
 * Startup speed plan Phase 3 (25 November 2026), the phone's CachedStreamIndex: which verified representation a song
 * last opened with, per account scope and quality, so a song already on disk opens before any network lookup.
 *
 * - One small TSV file, bounded at [LIMIT] entries, least recently used first out; written atomically.
 * - It holds only the scope digest, track ID, quality, representation key, length, duration and loudness.
 * - No hooks into the cache's removals: an entry whose first block is gone is dropped when it is next opened.
 */
internal class DesktopCachedStreamIndex private constructor(private val file: File) {
    private val entries = object : LinkedHashMap<String, DesktopCachedStreamEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DesktopCachedStreamEntry>) = size > LIMIT
    }
    private var loaded = false

    @Synchronized fun get(scope: String, videoId: String, quality: String): DesktopCachedStreamEntry? { load(); return entries[key(scope, videoId, quality)] }

    @Synchronized fun put(scope: String, videoId: String, quality: String, entry: DesktopCachedStreamEntry) {
        load()
        val key = key(scope, videoId, quality)
        if (entries[key] == entry) return
        entries[key] = entry; save()
    }

    @Synchronized fun remove(scope: String, videoId: String, quality: String) { load(); if (entries.remove(key(scope, videoId, quality)) != null) save() }

    @Synchronized internal fun size(): Int { load(); return entries.size }

    private fun key(scope: String, videoId: String, quality: String): String {
        require(scope.matches(SCOPE) && videoId.matches(VIDEO) && quality.matches(QUALITY))
        return "$scope\t$videoId\t$quality"
    }

    private fun load() {
        if (loaded) return
        loaded = true
        // A damaged line is skipped; an unreadable file starts the index empty.
        runCatching {
            if (file.isFile && file.length() <= MAX_FILE_BYTES) file.readLines().forEach { line ->
                runCatching {
                    val parts = line.split('\t')
                    require(parts.size == 7)
                    entries[key(parts[0], parts[1], parts[2])] = DesktopCachedStreamEntry(parts[3], parts[4].toLong(), parts[5].toLong(), parts[6].takeIf { it.isNotEmpty() }?.toDouble())
                }
            }
        }
    }

    private fun save() {
        // Best-effort: a folder it cannot write only means the next open looks the song up again.
        val temp = File(file.parentFile, "${file.name}.${ProcessHandle.current().pid()}.tmp")
        runCatching {
            file.parentFile.mkdirs()
            temp.writeText(entries.entries.joinToString("") { (key, e) -> "$key\t${e.representationKey}\t${e.contentLength}\t${e.durationMs}\t${e.loudnessDb ?: ""}\n" })
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }.onFailure { temp.delete() }
    }

    companion object {
        const val LIMIT = 512
        private const val MAX_FILE_BYTES = 1L * 1024 * 1024
        private val SCOPE = Regex("[A-Za-z0-9_-]{1,80}")
        private val VIDEO = Regex("[A-Za-z0-9_-]{11}")
        private val QUALITY = Regex("[A-Z_]{1,16}")
        private val open = HashMap<String, DesktopCachedStreamIndex>()
        /** One index per file in this process, shared by the public provider and each account's provider. */
        fun at(file: File): DesktopCachedStreamIndex = synchronized(open) { open.getOrPut(file.absoluteFile.path) { DesktopCachedStreamIndex(file.absoluteFile) } }
        @Synchronized internal fun forgetForTest(file: File) = synchronized(open) { open.remove(file.absoluteFile.path); Unit }
    }
}
