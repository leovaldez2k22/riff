package com.musicglass.personal.watch

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchFoundTest {
    private fun asked(vararg answers: String?): Pair<Int, Boolean> = runBlocking { var asked = 0; val got = found(listOf(1L, 1L)) { answers[asked++].let { if (it == null) Result.success(Unit) else Result.failure(IllegalStateException(it)) } }; asked to got.isSuccess }

    @Test fun aStreamThatWasNotReadyYetIsAskedForAgain() { assertEquals(3 to true, asked("Track unavailable: UNAVAILABLE", "Could not prepare this track", null)) }
    @Test fun itStopsAfterThree() { val (many, good) = asked("a", "b", "c"); assertEquals(3, many); assertTrue(!good) }
    @Test fun onlyWhatWasLostOnItsWayIsAskedForAgain() { assertTrue(brokeOff(java.io.IOException("reset"))); assertTrue(!brokeOff(IllegalStateException("Content-Length mismatch: expected 1103 bytes, but received 0 bytes")))
        assertTrue(!brokeOff(com.musicglass.personal.ProviderHttpException(403))); assertTrue(!brokeOff(kotlinx.coroutines.CancellationException("left"))); assertTrue(!brokeOff(IllegalStateException("no such video"))) }
    @Test fun aRefusalIsTheLastWord() { assertEquals(1 to false, asked("Track unavailable: AGE_RESTRICTED", null)) }
}
