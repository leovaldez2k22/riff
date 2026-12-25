package com.musicglass.personal.watch

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchFoundTest {
    private fun asked(vararg answers: String?): Pair<Int, Boolean> = runBlocking { var asked = 0; val got = found(listOf(1L, 1L)) { answers[asked++].let { if (it == null) Result.success(Unit) else Result.failure(IllegalStateException(it)) } }; asked to got.isSuccess }

    @Test fun aStreamThatWasNotReadyYetIsAskedForAgain() { assertEquals(3 to true, asked("Track unavailable: UNAVAILABLE", "Could not prepare this track", null)) }
    @Test fun itStopsAfterThree() { val (many, good) = asked("a", "b", "c"); assertEquals(3, many); assertTrue(!good) }
    @Test fun aRefusalIsTheLastWord() { assertEquals(1 to false, asked("Track unavailable: AGE_RESTRICTED", null)) }
}
