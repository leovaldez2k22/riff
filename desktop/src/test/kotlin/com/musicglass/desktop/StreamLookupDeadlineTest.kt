package com.musicglass.desktop

import kotlinx.coroutines.*
import org.junit.Test
import kotlin.test.*

/** Parity audit of Android's ProviderStreamResolver.kt, Q18-103 (22 November 2026). */
class StreamLookupDeadlineTest {
    @Test fun aLookupPastItsDeadlineIsANetworkFailureNotACancellation()=runBlocking {
        val dir=kotlin.io.path.createTempDirectory("riff-lookup-deadline-").toFile()
        try {
            DesktopProvider(dir,extractOverride={_,_->awaitCancellation()},lookupDeadlineMs=50).use{provider->
                val failure=runCatching{provider.resolve("abcdefghijk")}.exceptionOrNull()
                assertIs<StreamLookupTimeoutException>(failure)
                assertIs<java.io.IOException>(failure)
                assertFalse(failure is CancellationException)
            }
        } finally { dir.deleteRecursively() }
    }

    @Test fun theCallersOwnCancellationStillPassesThrough()=runBlocking {
        val dir=kotlin.io.path.createTempDirectory("riff-lookup-deadline-").toFile()
        try {
            DesktopProvider(dir,extractOverride={_,_->awaitCancellation()},lookupDeadlineMs=60_000).use{provider->
                val job=async{runCatching{provider.resolve("abcdefghijk")}.exceptionOrNull()}
                delay(50);job.cancel()
                assertTrue(runCatching{job.await()}.exceptionOrNull() is CancellationException)
            }
        } finally { dir.deleteRecursively() }
    }
}
