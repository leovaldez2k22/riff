package com.musicglass.personal

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Automix plan 4.2's prototype (shape C): the arithmetic of one output for two songs. */
class DeckMixTest {
    @Test fun theIncomingSongMeetsTheOutgoingOneByCountOfFrames() {
        // Held at output frame 10 000 on the outgoing song's frame 50 000; the blend starts at its frame 60 000, where
        // the incoming song's frame 240 000 goes. The incoming song's first frame written is 239 000.
        val place = incomingPlace(holdAt = 10_000, outAtHold = 50_000, startOut = 60_000, entry = 240_000, firstIn = 239_000)
        assertEquals(19_000L, place)
        // There the outgoing song is at its frame 59 000, 1 000 frames before the start, as the incoming one is before its entry.
        assertEquals(50_000L + (place - 10_000), 59_000L)
    }

    @Test fun microsecondsRoundToTheNearestFrame() {
        assertEquals(48_000L, usToFrames(1_000_000, 48_000))
        assertEquals(1L, usToFrames(11, 48_000)) // 0.528 of a frame
        assertEquals(0L, usToFrames(10, 48_000))
    }

    @Test fun theRingGivesFramesByTheirPlaceAndSilenceForWhatItDoesNotHold() {
        val ring = DeckRing(capacity = 4, channels = 2)
        ring.restart(100)
        ring.put(shortArrayOf(1, -1, 2, -2, 3, -3), 3) // frames 100..102
        val out = ShortArray(8)
        assertEquals(1, ring.read(99, 4, out))
        assertArrayEquals(shortArrayOf(0, 0, 1, -1, 2, -2, 3, -3), out)
        ring.put(shortArrayOf(4, -4, 5, -5, 6, -6), 3) // frames 103..105; 100 and 101 fall out
        assertEquals(102L until 106L, ring.held())
        assertEquals(1, ring.read(101, 2, out))
        assertArrayEquals(shortArrayOf(0, 0, 3, -3), out.copyOf(4))
        assertEquals(0L, ring.missing) // a read counts nothing; the output counts what it wrote
        ring.countMissing(1)
        assertEquals(1L, ring.missing)
    }

    @Test fun aSeekStartsTheRingAgainAtItsPlace() {
        val ring = DeckRing(capacity = 8, channels = 1)
        ring.restart(0); ring.put(shortArrayOf(1, 2, 3), 3)
        ring.restart(1_000); ring.put(shortArrayOf(7), 1)
        val out = ShortArray(2)
        ring.read(1, 1, out)
        assertEquals(0, out[0].toInt())
        ring.read(1_000, 1, out)
        assertEquals(7, out[0].toInt())
    }

    @Test fun theSumIsHeldAtFullScale() {
        val main = shortArrayOf(30_000, -30_000, 100)
        mixInto(main, shortArrayOf(10_000, -10_000, -50), 3)
        assertArrayEquals(shortArrayOf(Short.MAX_VALUE, Short.MIN_VALUE, 50), main)
    }

    @Test fun monoBecomesStereoAndStereoIsLeftAlone() {
        val stage = DeckStereo()
        stage.configure(androidx.media3.common.audio.AudioProcessor.AudioFormat(48_000, 1, androidx.media3.common.C.ENCODING_PCM_16BIT))
        stage.flush(androidx.media3.common.audio.AudioProcessor.StreamMetadata.DEFAULT)
        val input = java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putShort(7).putShort(-9).also { it.flip() }
        stage.queueInput(input)
        val out = stage.output.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        assertArrayEquals(shortArrayOf(7, 7, -9, -9), ShortArray(out.remaining()).also { out.get(it) })
        assertEquals(false, DeckStereo().apply {
            configure(androidx.media3.common.audio.AudioProcessor.AudioFormat(48_000, 2, androidx.media3.common.C.ENCODING_PCM_16BIT)) }.isActive)
    }

    @Test fun theResamplerKeepsItsRateThroughAReset() {
        val format = androidx.media3.common.audio.AudioProcessor.AudioFormat(16_000, 2, androidx.media3.common.C.ENCODING_PCM_16BIT)
        val stage = DeckResampler()
        assertEquals(DECK_RATE, stage.configure(format).sampleRate)
        stage.reset() // as Media3 does at a player's stop
        assertEquals(DECK_RATE, stage.configure(format).sampleRate)
    }

    @Test fun theTapFollowsTheSongIntoTheNextOneOnTheSameTrack() {
        val tap = DeckTap(null)
        tap.configure(androidx.media3.common.audio.AudioProcessor.AudioFormat(48_000, 2, androidx.media3.common.C.ENCODING_PCM_16BIT))
        tap.flush(androidx.media3.common.audio.AudioProcessor.StreamMetadata(10_000_000)) // a seek to 10 s
        tap.queueInput(java.nio.ByteBuffer.allocate(100 * 4)); tap.output
        // Media3 drains and flushes the stages where the next song follows on the same track.
        tap.flush(androidx.media3.common.audio.AudioProcessor.StreamMetadata(0))
        tap.queueInput(java.nio.ByteBuffer.allocate(40 * 4)); tap.output
        assertEquals(100L, tap.lastFlushOut())
        assertEquals(480_050L, tap.songAt(50))
        assertEquals(30L, tap.songAt(130))
        assertEquals(140L, tap.outFrames)
    }

    @Test fun theLevelIsInDecibelsBelowFullScaleAndSilenceHasNone() {
        val half = ShortArray(400) { if (it % 2 == 0) 16384 else -16384 }
        assertEquals(-6.02, levelDb(half, 0, half.size)!!, 0.01)
        val quarter = ShortArray(400) { if (it % 2 == 0) 8192 else -8192 }
        assertEquals(-6.02, levelDb(quarter, 0, 400)!! - levelDb(half, 0, 400)!!, 0.01)
        assertNull(levelDb(ShortArray(400), 0, 400))
    }
}
