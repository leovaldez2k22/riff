package com.musicglass.personal

import android.database.sqlite.SQLiteFullException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** R-C3: a storage failure in the service's five-second tick is logged and contained, not a crash. */
class ListenedWriteFailuresTest {
    private val log = mutableListOf<String>()
    private val failures = ListenedWriteFailures { log += it }

    @Test fun `a failing write is contained and logged once per kind for one play`() = runBlocking {
        var writes = 0
        repeat(4) { failures.record(newPlay = it == 0) { writes++; throw SQLiteFullException("disk full") } }
        assertEquals(4, writes)
        assertEquals(listOf("listened_write_failed type=SQLiteFullException"), log)
    }

    @Test fun `a different failure in the same play is logged too`() = runBlocking {
        failures.record(newPlay = true) { throw SQLiteFullException("disk full") }
        failures.record(newPlay = false) { throw IllegalArgumentException("require failed") }
        failures.record(newPlay = false) { throw SQLiteFullException("disk full") }
        assertEquals(listOf("listened_write_failed type=SQLiteFullException", "listened_write_failed type=IllegalArgumentException"), log)
    }

    @Test fun `a new play logs the same failure again`() = runBlocking {
        failures.record(newPlay = true) { throw SQLiteFullException("disk full") }
        failures.record(newPlay = true) { throw SQLiteFullException("disk full") }
        assertEquals(2, log.size)
    }

    @Test fun `a successful write logs nothing`() = runBlocking {
        var ran = false
        failures.record(newPlay = true) { ran = true }
        assertEquals(true, ran); assertEquals(emptyList<String>(), log)
    }

    @Test fun `cancellation still cancels`() {
        assertThrows(CancellationException::class.java) {
            runBlocking { failures.record(newPlay = true) { throw CancellationException("stopped") } }
        }
        assertEquals(emptyList<String>(), log)
    }

    @Test fun `a log that itself fails does not escape`() = runBlocking {
        val broken = ListenedWriteFailures { error("log full") }
        broken.record(newPlay = true) { throw SQLiteFullException("disk full") }
    }
}
