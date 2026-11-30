package com.musicglass.personal

import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CastAvailabilityTest {
    @Test fun aBackgroundProbeDispatchesTheCastSdkCallToTheMainLooper() {
        val context = RuntimeEnvironment.getApplication()
        val main = Looper.getMainLooper()
        assertTrue(probeFromBackground {
            castAvailable(context, playServicesAvailable = {
                assertNotSame(main.thread, Thread.currentThread())
                true
            }, castReady = {
                assertSame(main.thread, Thread.currentThread())
                true
            })
        })
    }

    @Test fun missingPlayServicesKeepsCastUnavailableWithoutAccessingTheSdk() {
        val context = RuntimeEnvironment.getApplication()
        assertFalse(probeFromBackground {
            castAvailable(context, playServicesAvailable = { false }, castReady = {
                error("Cast SDK accessed without Google Play Services")
            })
        })
    }

    private fun probeFromBackground(probe: suspend () -> Boolean): Boolean {
        val scope = CoroutineScope(Dispatchers.IO)
        val result = scope.async { probe() }
        val main = shadowOf(Looper.getMainLooper())
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        try {
            while (!result.isCompleted) {
                check(System.nanoTime() < deadline) { "Cast availability probe did not complete" }
                main.idle()
                Thread.sleep(1)
            }
            return runBlocking { result.await() }
        } finally {
            scope.cancel()
        }
    }
}
