package com.musicglass.desktop

import java.io.IOException
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Owner, 20 November (bug 7): changing the output in Windows' sound menu stopped the song. No audio device is used. */
class DefaultOutputSwitchTest {
    private class FakeSink(val name: String) : PcmOutput {
        override val sampleRate = 48000; override val channels = 2
        var lost = false; var running = false; var presented = 0L; var closed = false; var written = 0L
        private fun check() { if (lost) throw AudioDeviceLostException(IOException("AUDCLNT_E_DEVICE_INVALIDATED")) }
        override fun write(samples: FloatArray, offsetFrames: Int, frames: Int): Int { check(); written += frames; return frames }
        override fun setPlaying(playing: Boolean) { check(); running = playing }
        override fun reset() { check(); presented = 0 }
        override fun presentedFrames(): Long { check(); return presented }
        override fun close() { closed = true }
    }

    private class Rig {
        var default = "speakers"
        val active = mutableSetOf("speakers", "headphones")
        val sinks = mutableListOf<FakeSink>()
        val output = DefaultFollowingOutput({ FakeSink(default).also { sinks += it } }, { default }, { it in active })
    }
    private val block = FloatArray(4096 * 2)

    @Test fun aDefaultChangedInWindowsMovesThePlayingSongToTheNewDevice() {
        val r = Rig()
        r.output.setPlaying(true)
        repeat(3) { r.output.write(block, 0, 1000) }
        r.sinks[0].presented = 2400 // 600 frames still queued on the speakers
        r.default = "headphones"; r.sinks[0].lost = true
        assertEquals(1000, r.output.write(block, 0, 1000), "the write lands on the new default")
        assertEquals(2, r.sinks.size); assertEquals("headphones", r.sinks[1].name)
        assertTrue(r.sinks[0].closed && r.sinks[1].running, "the old stream closes; the new one is playing")
        assertEquals(3000L, r.output.presentedFrames(), "frames the speakers never played count as heard, so the clock keeps its place")
        r.sinks[1].presented = 500
        assertEquals(3500L, r.output.presentedFrames())
        assertEquals(1, r.output.switches)
    }

    @Test fun unpluggingTheDefaultStillPauses() {
        val r = Rig()
        r.output.setPlaying(true)
        r.active -= "speakers"; r.default = "headphones"; r.sinks[0].lost = true
        assertFailsWith<AudioDeviceLostException> { r.output.write(block, 0, 1000) }
        assertEquals(1, r.sinks.size, "no reopen: a lost device pauses, as before")
    }

    @Test fun aLossWithTheSameDefaultIsStillALoss() {
        val r = Rig()
        r.sinks[0].lost = true
        assertFailsWith<AudioDeviceLostException> { r.output.presentedFrames() }
    }

    @Test fun theRouteWatcherNoLongerReportsTheSwitchedAwayDeviceAsGone() {
        fun row(id: String, available: Boolean) = AudioEvent.OutputRoute(1, 0, 1, id, available, false, .5f)
        val rows = listOf(row("speakers", false), row("headphones", true))
        val switched = listOf(AudioEndpoint("speakers", "Speakers"), AudioEndpoint("headphones", "Headphones", isDefault = true))
        assertEquals(listOf(row("headphones", true)), dropSwitchedAwayRows(rows, true) { switched })
        val unplugged = listOf(AudioEndpoint("headphones", "Headphones", isDefault = true))
        assertEquals(rows, dropSwitchedAwayRows(rows, true) { unplugged }, "a device that went away is still reported")
        assertEquals(rows, dropSwitchedAwayRows(rows, false) { switched }, "a chosen device is never second-guessed")
    }

    @Test fun aDevicePickedInRiffGivesWayToWindows() {
        fun list(default: String, vararg others: String) = (listOf(AudioEndpoint(default, default, true)) + others.map { AudioEndpoint(it, it) })
        // First check records Windows' default; the pick stands while nothing changes.
        assertEquals(PinnedOutputVerdict.Keep("speakers"), pinnedOutputVerdict("headphones", list("speakers", "headphones"), null))
        assertEquals(PinnedOutputVerdict.Keep("speakers"), pinnedOutputVerdict("headphones", list("speakers", "headphones"), "speakers"))
        // The owner changes the default in Windows' sound menu: Riff follows.
        assertEquals(PinnedOutputVerdict.Clear, pinnedOutputVerdict("headphones", list("monitor", "headphones", "speakers"), "speakers"))
        // The picked headphones are not connected: Riff follows Windows instead of failing.
        assertEquals(PinnedOutputVerdict.Clear, pinnedOutputVerdict("headphones", list("speakers"), "speakers"))
    }
}
