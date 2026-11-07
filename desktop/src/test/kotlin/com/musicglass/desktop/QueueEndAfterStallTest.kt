package com.musicglass.desktop

import java.util.concurrent.CountDownLatch
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Found by PLAN.md Task 3.9's native run: when the last track's decoder stalled shortly before its end and less than
 * the 4,800-frame restart margin followed, the output was never restarted, so the queue never ended and stayed
 * "buffering". Now the end of the queue plays out what was rendered and ends.
 */
class QueueEndAfterStallTest {
    @Test
    fun aStallJustBeforeTheLastTracksEndStillEndsTheQueue() {
        val total = 48_000L
        val stallAt = total - 1_000
        val release = CountDownLatch(1)
        val stalled = CountDownLatch(1)
        val ended = CountDownLatch(1)
        val buffering = CopyOnWriteArrayList<Boolean>()
        val output = object : PcmOutput {
            override val sampleRate = 48000
            override val channels = 2
            @Volatile private var presented = 0L
            @Volatile private var submitted = 0L
            @Volatile private var playing = false
            override fun write(samples: FloatArray, offsetFrames: Int, frames: Int): Int {
                if (playing) Thread.sleep(1)
                submitted += frames; if (playing) presented = submitted
                return frames
            }
            override fun setPlaying(playing: Boolean) { this.playing = playing; if (playing) presented = submitted }
            override fun reset() { presented = 0; submitted = 0 }
            override fun presentedFrames() = presented
            override fun close() {}
        }
        val decoders = PcmDecoderFactory {
            object : PcmDecoder {
                override val durationMs = 1_000L
                private var frame = 0L
                override fun read(target: FloatArray, frames: Int): Int {
                    if (frame >= stallAt && release.count > 0) { stalled.countDown(); check(release.await(10, TimeUnit.SECONDS)) }
                    val count = minOf(frames.toLong(), (if (release.count > 0) stallAt else total) - frame).coerceAtLeast(0).toInt()
                    for (i in 0 until count * 2) target[i] = .1f
                    frame += count; return count
                }
                override fun seek(frame: Long): Long { this.frame = frame; return frame }
                override fun close() {}
            }
        }
        DesktopDualDeckMixer(outputFactory = { output }, decoderFactory = decoders,
            onBufferingState = { buffering += it.isBuffering },
            onPlaybackState = { if (!it.isPlaying && it.currentTrackId == "only" && buffering.lastOrNull() != true) ended.countDown() }).use { mixer ->
            mixer.prepareSource("only", "dc")
            mixer.loadQueue(listOf("only"))
            mixer.setPlaying(true)
            assertTrue(stalled.await(10, TimeUnit.SECONDS), "the decoder reached the stall")
            val deadline = System.nanoTime() + 10_000_000_000
            while (buffering.lastOrNull() != true) { check(System.nanoTime() < deadline) { "the stall never buffered" }; Thread.sleep(2) }
            release.countDown()
            assertTrue(ended.await(5, TimeUnit.SECONDS), "the queue never ended after the stall (buffering: $buffering)")
            assertEquals(false, buffering.last(), "buffering stayed on at the end of the queue")
            assertFalse(mixer.isPlaying())
        }
    }
}
