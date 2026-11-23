package com.musicglass.personal

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Roadmap 1.4 (Riff+): one preparation in the model at a time, and a stopped one never touches the next one's state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SingWorkTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val original = SingWork.prepare

    @After fun restore() { SingWork.cancel(); SingWork.prepare = original }

    private fun waitFor(what: String, check: () -> Boolean) {
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!check()) { assertTrue(what, System.nanoTime() < until); Thread.sleep(5) }
    }

    @Test fun stopThenPrepareAnotherWaitsForTheFirstToLeaveAndKeepsTheSecondsProgress() {
        val inside = Collections.synchronizedList(mutableListOf<String>())
        val entered = Collections.synchronizedList(mutableListOf<String>())
        val firstIn = CountDownLatch(1); val releaseFirst = CountDownLatch(1); val releaseSecond = CountDownLatch(1)
        SingWork.prepare = { _, id, _, progress ->
            synchronized(inside) { assertTrue("never two at once", inside.isEmpty()); inside += id }
            entered += id
            if (id == "first") {
                firstIn.countDown()
                // Synchronous inference: a cancelled coroutine does not get out of this wait.
                releaseFirst.await(5, TimeUnit.SECONDS)
                progress(.9f)
            } else {
                progress(.25f)
                releaseSecond.await(5, TimeUnit.SECONDS)
            }
            inside.remove(id)
            null
        }
        SingWork.start(context, "first", 1000)
        assertTrue(firstIn.await(5, TimeUnit.SECONDS))
        SingWork.cancel()
        assertNull(SingWork.state.value)
        SingWork.start(context, "second", 1000)
        assertEquals("second", SingWork.state.value?.mediaId)
        Thread.sleep(100)
        assertEquals("the second waits for the first to leave the model", listOf("first"), entered.toList())
        releaseFirst.countDown()
        waitFor("the second starts once the first has left") { entered.size == 2 }
        waitFor("the second's progress is shown") { SingWork.state.value?.progress == .25f }
        assertEquals("the first's late progress and end were dropped", "second", SingWork.state.value?.mediaId)
        assertTrue(SingWork.state.value!!.running)
        releaseSecond.countDown()
        waitFor("the second finishes") { SingWork.state.value?.running == false }
        assertEquals("second", SingWork.state.value?.mediaId); assertNull(SingWork.state.value?.failure)
    }

    @Test fun aSecondPrepareWhileOneIsRunningIsIgnored() {
        val release = CountDownLatch(1); var calls = 0
        SingWork.prepare = { _, _, _, _ -> calls++; release.await(5, TimeUnit.SECONDS); null }
        SingWork.start(context, "first", 1000)
        SingWork.start(context, "second", 1000)
        assertEquals("first", SingWork.state.value?.mediaId)
        release.countDown()
        waitFor("finished") { SingWork.state.value?.running == false }
        assertEquals(1, calls)
    }

    @Test fun aFailureIsShownAsFailed() {
        SingWork.prepare = { _, _, _, _ -> error("boom") }
        SingWork.start(context, "song", 1000)
        waitFor("ended") { SingWork.state.value?.running == false }
        assertEquals(SingFailure.Failed, SingWork.state.value?.failure)
        assertFalse(SingWork.state.value!!.running)
    }
}
