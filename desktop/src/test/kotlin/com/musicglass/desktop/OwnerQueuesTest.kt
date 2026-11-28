package com.musicglass.desktop

import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import org.junit.Test
import kotlin.test.*

/** Parity register, MusicPlaybackService (1): an account switch saves the outgoing account's queue and gives it back later. */
class OwnerQueuesTest {
    private val songA = FixtureTracks.all.first().copy(id = "youtube:abcdefghijk", sourcePath = "youtube:abcdefghijk", scope = "account_a")
    private val songB = songA.copy(id = "youtube:bcdefghijkl", sourcePath = "youtube:bcdefghijkl", title = "Second")
    private val local = FixtureTracks.all.first()

    @Test fun onlyAStreamedAccountQueueHasAnOwner() {
        assertEquals("account_a", queueOwner(listOf(QueueEntry("1", local), QueueEntry("2", songA))))
        assertNull(queueOwner(listOf(QueueEntry("1", local))))
        assertNull(queueOwner(listOf(QueueEntry("1", songA.copy(scope = "guest")))))
    }

    @Test fun theOutgoingQueueIsSavedPausedAndComesBackOnlyToItsOwnAccount() {
        val root = kotlin.io.path.createTempDirectory("owner-queues-").toFile()
        val bridge = DesktopAudioBridge(runtimeFactory = { sink -> DesktopAudioRuntime(sink, { TestPcmOutput() }, TestDecoderFactory) })
        val entries = listOf(QueueEntry("e1", songA), QueueEntry("e2", songB, automatic = true))
        val host = DesktopHost(audioBridge = bridge, directory = root, executor = Executor { it.run() }, audioExecutor = Executor { it.run() },
            initialState = HostSnapshot(currentTrack = songB, currentEntryId = "e2", queueEntries = entries, playbackPositionMs = 5_000),
            enableDataLayer = false, describeSource = { key, _ -> DurableAudioSource.Provider(key) }, searchProvider = { emptyList() },
            catalogGateway = { DesktopCatalogPage(emptyList(), null) })
        val context = DesktopHost::class.java.getDeclaredField("context").apply { isAccessible = true }.get(host) as HostContext
        fun onActor(block: () -> Unit) { context.enqueue(block); host.awaitIdle().get(20, TimeUnit.SECONDS) }
        try {
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            onActor { context.saveOwnerQueue("account_a") }
            assertTrue(host.snapshot.queueEntries.isEmpty(), "the outgoing account's songs leave the queue")
            assertFalse(host.snapshot.playWhenReady)
            assertTrue(context.ownerQueues.has("account_a"))
            assertTrue(root.resolve("owner-queues").listFiles().orEmpty().none { "account" in it.name }, "no account id in a file name")

            onActor { context.restoreOwnerQueue("account_b") }
            assertTrue(host.snapshot.queueEntries.isEmpty(), "another account never gets it")

            onActor { context.restoreOwnerQueue("account_a") }
            assertEquals(listOf("e1", "e2"), host.snapshot.queueEntries.map { it.queueId })
            assertEquals(listOf(false, true), host.snapshot.queueEntries.map { it.automatic })
            assertEquals("e2", host.snapshot.currentEntryId)
            assertEquals(5_000, host.snapshot.playbackPositionMs)
            assertFalse(host.snapshot.playWhenReady, "it comes back paused")
            assertFalse(context.ownerQueues.has("account_a"), "taken: it is the live queue again")
        } finally { host.close(); bridge.close(); root.deleteRecursively() }
    }

    @Test fun somethingAlreadyQueuedIsNotReplaced() {
        val root = kotlin.io.path.createTempDirectory("owner-queues-").toFile()
        OwnerQueues(root).save("account_a", ownerQueueJson(HostSnapshot(queueEntries = listOf(QueueEntry("e1", songA)), currentEntryId = "e1")))
        val bridge = DesktopAudioBridge(runtimeFactory = { sink -> DesktopAudioRuntime(sink, { TestPcmOutput() }, TestDecoderFactory) })
        val host = DesktopHost(audioBridge = bridge, directory = root, executor = Executor { it.run() }, audioExecutor = Executor { it.run() },
            initialState = HostSnapshot(currentTrack = local, currentEntryId = "l1", queueEntries = listOf(QueueEntry("l1", local))),
            enableDataLayer = false, describeSource = { key, _ -> DurableAudioSource.Provider(key) }, searchProvider = { emptyList() },
            catalogGateway = { DesktopCatalogPage(emptyList(), null) })
        val context = DesktopHost::class.java.getDeclaredField("context").apply { isAccessible = true }.get(host) as HostContext
        try {
            host.awaitIdle().get(20, TimeUnit.SECONDS)
            context.enqueue { context.restoreOwnerQueue("account_a") }; host.awaitIdle().get(20, TimeUnit.SECONDS)
            assertEquals(listOf("l1"), host.snapshot.queueEntries.map { it.queueId }, "on-device audio that kept playing stays")
            assertTrue(context.ownerQueues.has("account_a"), "the account's queue stays saved for later")
        } finally { host.close(); bridge.close(); root.deleteRecursively() }
    }
}
