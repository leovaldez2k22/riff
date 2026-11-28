package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import java.io.RandomAccessFile
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Night 27 November 2026: a song saved from a Home tile has no length, and the lyric lookup skips a song of length 0, so
 * its download never kept lyrics. A finished download now keeps the stream's length when the record has none.
 */
class DownloadLengthTest {
    private fun source(file: File, durationMs: Long) = object : CachedByteSource(durationMs) {
        private val input = RandomAccessFile(file, "r")
        override fun length() = input.length()
        @Synchronized override fun readAt(position: Long, target: ByteArray, offset: Int, count: Int): Int { input.seek(position); return input.read(target, offset, count) }
        override fun close() = input.close()
    }
    private fun await(condition: () -> Boolean) { val until = System.nanoTime() + 30_000_000_000L; while (!condition()) { check(System.nanoTime() < until) { "Condition not reached" }; Thread.sleep(10) } }

    @Test fun `a finished download keeps the stream's length when the record has none, and never overwrites one`() {
        val dir = kotlin.io.path.createTempDirectory("riff-length-").toFile()
        try {
            val bytes = File(dir, "song.media").apply { writeBytes(kotlin.random.Random(3).nextBytes(100_000)) }
            SqliteLibraryRepository(File(dir, "library")).use { store ->
                val missing = TrackRecord(Scopes.GUEST, "youtube:abcdefghijk", "Song", "Artist", sourceKind = "youtube")
                val known = TrackRecord(Scopes.GUEST, "youtube:bcdefghijkl", "Other", "Artist", durationMs = 200_000, sourceKind = "youtube")
                store.upsert(missing); store.upsert(known)
                DesktopDownloads(store, File(dir, "downloads"), { source(bytes, 215_000) }, verify = {}).use { manager ->
                    for (track in listOf(missing, known)) { manager.request(track); manager.resume(track.scope, track.id) }
                    await { listOf(missing, known).all { manager.repository.get(it.scope, it.id)?.state == DownloadState.Complete } }
                    await { store.get(missing.scope, missing.id)?.durationMs == 215_000L }
                }
                assertEquals(215_000L, store.get(missing.scope, missing.id)?.durationMs)
                assertEquals(200_000L, store.get(known.scope, known.id)?.durationMs)
            }
        } finally { dir.deleteRecursively() }
    }
}
