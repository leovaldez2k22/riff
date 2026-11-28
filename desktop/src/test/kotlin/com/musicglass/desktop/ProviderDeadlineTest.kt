package com.musicglass.desktop

import kotlinx.coroutines.*
import org.junit.Test
import kotlin.test.*

/** Android Cancellation.kt and CancellationTest (audited 23 November 2026), as desktop's provider requests need it. */
class ProviderDeadlineTest {
    private fun await(what: String, condition: () -> Boolean) {
        val until = System.nanoTime() + 15_000_000_000L
        while (!condition()) { check(System.nanoTime() < until) { "Timed out waiting for $what" }; Thread.sleep(10) }
    }

    @Test fun aRequestPastItsDeadlineIsANetworkFailureNotACancellation(): Unit = runBlocking {
        val failure = assertFailsWith<ProviderTimeoutException> { withinProviderDeadline(50) { awaitCancellation() } }
        assertIs<java.io.IOException>(failure)
        assertEquals(7, withinProviderDeadline(5_000) { 7 })
        assertEquals("disk", assertFailsWith<IllegalStateException> { withinProviderDeadline(5_000) { error("disk") } }.message)
    }

    @Test fun aCallerCancelledFromOutsideStaysCancelled(): Unit = runBlocking {
        var reached = false
        val outer = withTimeoutOrNull(50) { withinProviderDeadline(5_000) { awaitCancellation() }; reached = true }
        assertNull(outer, "the outer deadline still ends as its own timeout");assertFalse(reached)
        val job = launch { withinProviderDeadline(5_000) { awaitCancellation() } }
        delay(20); job.cancel(); job.join(); assertTrue(job.isCancelled)
    }

    @Test fun aSearchThatHangsPastItsDeadlineEndsWithAMessageInsteadOfLoadingForGood() {
        val directory = kotlin.io.path.createTempDirectory("riff-search-deadline-").toFile()
        val bridge = DesktopAudioBridge(runtimeFactory = { emit -> DesktopAudioRuntime(emit, { TestPcmOutput() }, TestDecoderFactory) })
        val host = DesktopHost(audioBridge = bridge, directory = directory, enableDataLayer = false,
            searchProvider = { withinProviderDeadline(100) { awaitCancellation() } })
        try {
            await("the host to start") { host.snapshot.initialized && !host.snapshot.busy }
            host.dispatch(DesktopCommand.SetSearchQuery("hanging search"))
            await("the search to start") { host.snapshot.searchUpdating }
            await("the search to give up") { !host.snapshot.searchUpdating }
            assertNotNull(host.snapshot.searchStatus)
            assertTrue(host.snapshot.notificationMessage.orEmpty().contains("ProviderTimeoutException"))
        } finally { host.close(); directory.deleteRecursively() }
    }
}
