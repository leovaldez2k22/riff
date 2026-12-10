package com.musicglass.desktop

import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Owner's bug round, 10 December 2026: a live station restored with a saved position was sought there; its live reader
 * cannot seek, so the engine waited out its 30 s timeout and restarted. A live station now starts at its edge.
 */
class LiveRestoreSeekTest {
    private val output = object : PcmOutput {
        override val sampleRate = 48000
        override val channels = 2
        override fun write(samples: FloatArray, offsetFrames: Int, frames: Int) = frames
        override fun setPlaying(playing: Boolean) {}
        override fun reset() {}
        override fun presentedFrames() = 0L
        override fun close() {}
    }

    private fun decoders(seeks: AtomicInteger) = PcmDecoderFactory {
        object : PcmDecoder {
            override val durationMs = 600_000L
            override fun read(target: FloatArray, frames: Int): Int { target.fill(0f, 0, frames * 2); return frames }
            override fun seek(frame: Long): Long { seeks.incrementAndGet(); return frame }
            override fun close() {}
        }
    }

    @Test fun aRestoredLiveStationStartsAtItsEdgeWithoutSeeking() {
        val seeks = AtomicInteger()
        DesktopDualDeckMixer(outputFactory = { output }, decoderFactory = decoders(seeks)).use { mixer ->
            val entry = "youtube:jfKfPfyJRdk"
            mixer.prepareSource(entry, liveTicket("jfKfPfyJRdk"))
            mixer.loadQueue(listOf(entry), startPositionMs = 120_000)
            assertEquals(0, seeks.get(), "a live station is never sought")
            assertEquals(0L, mixer.getCurrentPositionMs())
        }
    }

    @Test fun aRestoredSongStillResumesWhereItWas() {
        val seeks = AtomicInteger()
        DesktopDualDeckMixer(outputFactory = { output }, decoderFactory = decoders(seeks)).use { mixer ->
            mixer.prepareSource("youtube:dQw4w9WgXcQ", "song.flac")
            mixer.loadQueue(listOf("youtube:dQw4w9WgXcQ"), startPositionMs = 120_000)
            assertEquals(1, seeks.get())
            assertEquals(120_000L, mixer.getCurrentPositionMs())
        }
    }
}
