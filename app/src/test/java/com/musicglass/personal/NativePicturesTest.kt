package com.musicglass.personal

import android.graphics.Bitmap
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Several threads hand their first picture to Robolectric's native part at the same moment. Without
 * [PicturesReadyRuntimeLoader] that can abort the whole test process (exit 134, "JniConstants: Class not found"), and
 * only while nothing in the process has done so before: this says most when it is run on its own.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NativePicturesTest {
    @Test fun manyThreadsHandOverTheirFirstPictureTogether() {
        val pictures = List(THREADS) { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) }
        val waiting = AtomicInteger(THREADS); val done = AtomicInteger()
        pictures.map { picture -> thread {
            val room = ByteBuffer.allocateDirect(picture.byteCount)
            waiting.decrementAndGet(); while (waiting.get() > 0) Thread.onSpinWait()
            picture.copyPixelsToBuffer(room); done.incrementAndGet()
        } }.forEach { it.join() }
        assertEquals(THREADS, done.get())
    }
    private companion object { const val THREADS = 8 }
}
