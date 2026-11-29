package com.musicglass.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import java.nio.file.Files

class SyncLogRepositoryTest {
    @Test
    fun `C5-01 pruning highest deleted row never reuses sequence numbers below a peer cursor`() {
        val dir = Files.createTempDirectory("riff-sync-log-c501").toFile()
        try {
            SqliteLibraryRepository(dir).use { db ->
                val log = SyncLogRepository(db)
                val body = """{"t":"saved","id":"abc12345678"}""".toByteArray()
                assertEquals(1, log.refresh(mapOf(Triple("saved", "guest", "favorites:abc12345678") to body), setOf("guest"), "desk-1", 1_000L))
                val firstSeq = log.current("saved", "guest", "favorites:abc12345678")!!.seq
                assertEquals(1L, firstSeq)

                // Remove item -> creates tombstone at seq 2.
                assertEquals(1, log.refresh(emptyMap(), setOf("guest"), "desk-1", 2_000L))
                val tombstoneSeq = log.current("saved", "guest", "favorites:abc12345678")!!.seq
                assertEquals(2L, tombstoneSeq)

                // Peer acknowledges up to seq 2, and desktop prunes deleted rows <= 2.
                log.setCursor("phone-1", tombstoneSeq)
                log.pruneDeleted(tombstoneSeq)
                assertTrue(log.all(includeDeleted = true).isEmpty())
            }

            // Reopen DB to verify sync_seq persists on disk and never regresses to MAX(seq)+1 = 1.
            SqliteLibraryRepository(dir).use { db ->
                val log = SyncLogRepository(db)
                val nextBody = """{"t":"saved","id":"xyz98765432"}""".toByteArray()
                assertEquals(1, log.refresh(mapOf(Triple("saved", "guest", "favorites:xyz98765432") to nextBody), setOf("guest"), "desk-1", 3_000L))
                val newSeq = log.current("saved", "guest", "favorites:xyz98765432")!!.seq
                assertTrue(newSeq > 2L, "expected strictly monotonic seq > 2 after prune+reopen, got $newSeq")

                val (delta, more) = log.changesSince(log.cursor("phone-1"), 100)
                assertEquals(1, delta.size)
                assertEquals("favorites:xyz98765432", delta.single().id)
                assertEquals(false, more)
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
