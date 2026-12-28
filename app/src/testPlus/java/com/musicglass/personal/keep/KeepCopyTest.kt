package com.musicglass.personal.keep

import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import androidx.media3.common.Format
import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KeepCopyTest {
    @Test fun aNameIsOneEverySystemTakes() { assertEquals("AC DC What Live", copyName(" AC/DC: What?\n Live.")); assertEquals("Riff", copyName("???")); assertEquals(100, copyName("a".repeat(300)).length) }
    @Test fun aNameSaysWhoseItIsAndNeverRunsOver() {
        assertEquals("A walk - Some channel", copyName("A walk", "Some channel")); assertEquals("Some channel, live", copyName("Some channel, live", "some channel")); assertEquals("A walk", copyName("A walk", "??"))
        // Signs of three and four bytes: cut between two of them, and short enough for every file system with its number and kind.
        val wide = copyName("\u6b4c".repeat(200), "\ud83d\ude00".repeat(60)); assertTrue(wide.toByteArray().size <= 215); assertEquals(50, wide.substringBefore(" - ").length); assertFalse(wide.last().isHighSurrogate()); assertEquals("a", copyName("a. . "))
    }
    @Test fun aNameThatIsTakenGetsANumber() { assertEquals("A.mp4", freeName("A", "mp4", emptySet())); assertEquals("A.mp4", freeName("A", "mp4", setOf("a.m4a"))); assertEquals("A (3).mp4", freeName("A", "mp4", setOf("a.mp4", "a (2).mp4"))) }
    @Test fun aFileIsKnownByItsBeginning() { val file = File.createTempFile("shape", null); try {
        file.writeBytes(byteArrayOf(0, 0, 0, 24) + "ftypisom".toByteArray()); assertEquals("mp4", shape(file)); file.writeBytes(byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())); assertEquals("mkv", shape(file)); file.writeBytes(byteArrayOf(0x47, 0)); assertEquals("ts", shape(file)) } finally { file.delete() } }
    private fun size(width: Int, height: Int, rate: Float) = Format.Builder().setWidth(width).setHeight(height).setFrameRate(rate).build()
    @Test fun aVp9PictureSaysHowItWasMade() {
        val plain = byteArrayOf(0x82.toByte(), 0x49, 0x83.toByte(), 0x42, 0); assertArrayEquals(byteArrayOf(1, 1, 0, 2, 1, 40, 3, 1, 8, 4, 1, 1), vp9About(plain, size(1920, 1080, 30f)))
        // The brighter kind: profile 2, ten bits.
        assertArrayEquals(byteArrayOf(1, 1, 2, 2, 1, 51, 3, 1, 10, 4, 1, 1), vp9About(byteArrayOf(0x92.toByte(), 0x49, 0x83.toByte(), 0x42, 0), size(3840, 2160, 60f)))
        assertThrows(IOException::class.java) { vp9About(byteArrayOf(0), size(1, 1, 1f)) }
    }
}
