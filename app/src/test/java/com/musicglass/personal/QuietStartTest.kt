package com.musicglass.personal

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Heavy work waits for the intro, but never for good. */
@OptIn(ExperimentalCoroutinesApi::class)
class QuietStartTest {
    @After fun nothingPlays() = QuietStart.hold(false)
    @Test fun workWaitsUntilTheIntroIsOver() = runTest { QuietStart.hold(true); val waits = async { QuietStart.over() }; advanceTimeBy(5_000); assertFalse(waits.isCompleted); QuietStart.hold(false); runCurrent(); assertTrue(waits.isCompleted) }
    @Test fun withoutAnIntroItGoesOnAtOnce() = runTest { val waits = async { QuietStart.over() }; runCurrent(); assertTrue(waits.isCompleted) }
    @Test fun itNeverWaitsForGood() = runTest { QuietStart.hold(true); val waits = async { QuietStart.over() }; advanceTimeBy(31_000); assertTrue(waits.isCompleted) }
}
