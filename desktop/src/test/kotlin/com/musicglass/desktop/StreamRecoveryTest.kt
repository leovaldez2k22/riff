package com.musicglass.desktop



import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import kotlin.test.*

/** Parity register, MusicPlaybackService (3): Android's PlaybackRecovery waits for the network instead of skipping. */
class StreamRecoveryTest {
    private class Rig(var online: Boolean = true) {
        val waits = mutableListOf<Long>()
        val events = Channel<String>(Channel.UNLIMITED)
        var now = 0L
        var selected = "e1"
        /** Each wait returns at once, after [onWait] (which may bring the network back). */
        var onWait: (Long) -> Unit = {}
        val recovery = StreamRecovery(CoroutineScope(SupervisorJob() + Dispatchers.Default), { online },
            { ms -> synchronized(waits) { waits += ms }; onWait(ms); kotlinx.coroutines.delay(1) }, { now }, { block -> synchronized(this) { block() } },
            object : StreamRecovery.Host {
                override fun selected(entry: String) = entry == selected
                override fun waiting(entry: String) { events.trySend("waiting $entry") }
                override fun retry(entry: String) { events.trySend("retry $entry") }
            })
        fun next() = runBlocking { withTimeout(5_000) { events.receive() } }
        fun failed(entry: String = "e1", remote: Boolean = true, wanted: Boolean = true) = synchronized(this) { recovery.failed(entry, remote, wanted) }
    }

    @Test fun offlineWaitsForAStableConnectionThenRetriesTheSameSong() {
        val rig = Rig(online = false)
        var polls = 0
        rig.onWait = { ms -> if (ms == StreamRecoveryPolicy.OFFLINE_POLL_MS && ++polls == 3) rig.online = true }
        assertTrue(rig.failed())
        assertEquals("waiting e1", rig.next())
        assertEquals("retry e1", rig.next())
        assertEquals(listOf(2_000L, 2_000L, 2_000L, StreamRecoveryPolicy.STABLE_ONLINE_MS), synchronized(rig.waits) { rig.waits.toList() })
    }

    @Test fun waitingNeverSpendsTheAttemptsSoARadioQueueIsNotSkippedThrough() {
        val rig = Rig(online = false)
        rig.onWait = { ms -> if (ms == StreamRecoveryPolicy.OFFLINE_POLL_MS) rig.online = true }
        repeat(6) {
            rig.online = false
            assertTrue(rig.failed(), "offline failure $it is held, never handed to the skip")
            assertEquals("waiting e1", rig.next()); assertEquals("retry e1", rig.next())
        }
    }

    @Test fun onlineRetriesThreeTimesWithAndroidsDelaysThenLetsTheOldPathDecide() {
        val rig = Rig()
        repeat(3) { assertTrue(rig.failed()); assertEquals("retry e1", rig.next()) }
        assertFalse(rig.failed(), "attempts spent: skip or pause as before")
        assertEquals(listOf(1_000L, 3_000L), synchronized(rig.waits) { rig.waits.toList() })
    }

    @Test fun aSongThatPlayedForAWhileStartsAFreshEpisode() {
        val rig = Rig()
        repeat(3) { rig.failed(); rig.next() }
        synchronized(rig) { rig.recovery.played("e1") }
        rig.now += StreamRecoveryPolicy.SETTLED_MS
        assertTrue(rig.failed()); assertEquals("retry e1", rig.next())
    }

    @Test fun nothingIsDoneForADownloadAPausedPlayerOrAnotherSelectedSong() {
        val rig = Rig(online = false)
        assertFalse(rig.failed(remote = false))
        assertFalse(rig.failed(wanted = false))
        rig.selected = "e2"
        rig.onWait = { rig.online = true }
        assertTrue(rig.failed("e1"))
        assertEquals("waiting e1", rig.next())
        Thread.sleep(200)
        assertNull(rig.events.tryReceive().getOrNull(), "the song is no longer selected: no retry")
        assertFalse(rig.recovery.active)
    }

    @Test fun pausingDropsThePendingWait() {
        val rig = Rig(online = false)
        assertTrue(rig.failed())
        assertEquals("waiting e1", rig.next())
        synchronized(rig) { rig.recovery.clear() }
        rig.online = true
        Thread.sleep(2_600)
        assertNull(rig.events.tryReceive().getOrNull())
    }
}
