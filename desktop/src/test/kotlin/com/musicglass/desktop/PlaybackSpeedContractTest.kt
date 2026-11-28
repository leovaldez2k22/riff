package com.musicglass.desktop
import kotlin.test.*
import java.io.*
class PlaybackSpeedContractTest {
    @Test fun sourceRateContractRoundTripsAndRejectsInvalidSteps(){
        val command=AudioCommand.PrepareSource(81,"occurrence","youtube:abcdefghijk",0,1.55f)
        val bytes=ByteArrayOutputStream();AudioIpcTransport.writeCommand(DataOutputStream(bytes),command)
        assertEquals(command,AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(bytes.toByteArray()))))
        for(rate in listOf(Float.NaN,Float.POSITIVE_INFINITY,.45f,2.05f,1.123f))assertFailsWith<IllegalArgumentException>{checkedPlaybackRate(rate)}
        for(step in 10..40)assertEquals(step/20f,checkedPlaybackRate(step/20f))
    }
    @Test fun authoritativeEpisodeKindTravelsWithTheSession(){
        val song=EmptyDesktopTrack.copy(id="youtube:abcdefghijk",scope="guest",isEpisode=true)
        assertEquals(song,songFromSession(song.toSessionJson()));assertFalse(EmptyDesktopTrack.isEpisode)
        val card=ProviderHomeCard("Episode","Show",null,"abcdefghijk",kind=CatalogKind.Episode)
        assertTrue(card.song().isEpisode);assertFalse(card.copy(kind=CatalogKind.Song).song().isEpisode)
    }
    @Test fun longRecordingsUseTheSafeActualRateWithoutChangingShortTrackPreferences(){
        val state=HostSnapshot(musicPlaybackRate=2f,episodePlaybackRate=1.5f)
        assertEquals(2f,effectivePlaybackSpeed(state,EmptyDesktopTrack.copy(durationMs=300000)))
        assertEquals(1.5f,effectivePlaybackSpeed(state,EmptyDesktopTrack.copy(durationMs=300000,isEpisode=true)))
        assertEquals(1f,effectivePlaybackSpeed(state,EmptyDesktopTrack.copy(durationMs=14400001)))
    }

    // --- PLAN.md Task 2.12: speed without a reload ---

    private class SpeedRig : AutoCloseable {
        val events = java.util.concurrent.CopyOnWriteArrayList<AudioEvent>()
        val output = TestPcmOutput()
        val opened = java.util.concurrent.CopyOnWriteArrayList<String>()
        val runtime = DesktopAudioRuntime({ events += it }, { output }, PcmDecoderFactory { opened += it; TestDecoderFactory.open(it) }, tempo = { decoder, rate -> SkippingTempo(decoder, rate) })
        private var ids = 0L
        fun run(command: AudioCommand) = runtime.execute(command).also { check(it.success) { "${command::class.simpleName}: ${it.error}" } }
        fun id() = ++ids
        inline fun <reified T : AudioEvent> all() = events.filterIsInstance<T>()
        fun anchor() = all<AudioEvent.ClockAnchor>().last()
        fun await(what: String, condition: () -> Boolean) {
            val deadline = System.nanoTime() + 20_000_000_000
            while (!condition()) { check(System.nanoTime() < deadline) { "timed out waiting for $what; last anchor ${all<AudioEvent.ClockAnchor>().lastOrNull()}" }; Thread.sleep(2) }
        }
        fun start(positionMs: Long) {
            run(AudioCommand.PrepareSources(id(), listOf(PreparedSource("e1", "track-1"), PreparedSource("e2", "track-2"))))
            run(AudioCommand.LoadQueue(id(), listOf("e1", "e2"), 0, positionMs))
            run(AudioCommand.SetPlaying(id(), true))
            await("e1 to play") { all<AudioEvent.ClockAnchor>().lastOrNull()?.let { it.currentEntryId == "e1" && it.contentPositionMs > positionMs + 1_000 } == true }
        }
        override fun close() = runtime.close()
    }

    /** Tolerance for the content position across a swap: the 20 ms crossfade. */
    private val toleranceMs = 20L

    @Test fun theCurrentEntryChangesSpeedWithoutAJumpOrAReload() = SpeedRig().use { rig ->
        rig.start(10_000)
        val epoch = rig.anchor().timelineEpoch; val resets = rig.output.resetCount.get(); val pauses = rig.output.setPlayingCalls.count { !it }
        val from = rig.all<AudioEvent.ClockAnchor>().size
        rig.run(AudioCommand.SetEntryRate(rig.id(), "e1", 1.5f))
        // Another entry's rate, sent straight after (the host sends one per entry), does not cancel e1's swap.
        rig.run(AudioCommand.SetEntryRate(rig.id(), "e2", 1.5f))
        rig.await("the new speed") { rig.anchor().playbackRate == 1.5f }
        val swapped = rig.anchor().contentPositionMs
        rig.await("3 s more at the new speed") { rig.anchor().contentPositionMs > swapped + 3_000 }
        val anchors = rig.all<AudioEvent.ClockAnchor>().drop(from - 1)
        // Every step of content position matches the audio presented over it, at 1x before the swap, 1.5x after
        // and anything between across it, within the crossfade. No jump back, no jump ahead.
        for ((a, b) in anchors.zipWithNext()) {
            assertEquals("e1", b.currentEntryId)
            val heardMs = (b.samplesRendered - a.samplesRendered) / 48.0
            val moved = b.contentPositionMs - a.contentPositionMs
            val low = heardMs * minOf(a.playbackRate, b.playbackRate) - toleranceMs
            val high = heardMs * maxOf(a.playbackRate, b.playbackRate) + toleranceMs
            assertTrue(moved >= low && moved <= high, "content moved $moved ms over $heardMs ms heard (rates ${a.playbackRate} -> ${b.playbackRate})")
        }
        assertTrue(anchors.any { it.playbackRate == 1f } && anchors.any { it.playbackRate == 1.5f })
        assertEquals(epoch, rig.anchor().timelineEpoch, "the swap started a new timeline")
        assertEquals(resets, rig.output.resetCount.get(), "the swap reset the output")
        assertEquals(pauses, rig.output.setPlayingCalls.count { !it }, "the swap paused the output")
        assertEquals(emptyList(), rig.all<AudioEvent.TrackTransition>())
        assertEquals(emptyList(), rig.all<AudioEvent.Fault>())
        assertEquals(2, rig.opened.count { it == "track-1" }, "track-1 should open once more, at the new speed")
    }

    @Test fun theNextEntryReopensAtItsNewSpeedAndAPausedSwapKeepsItsPlace() = SpeedRig().use { rig ->
        rig.start(10_000)
        rig.await("e2 to open") { "track-2" in rig.opened }
        rig.run(AudioCommand.SetEntryRate(rig.id(), "e2", 2f))
        rig.await("e2 to reopen") { rig.opened.count { it == "track-2" } == 2 }
        // Paused: the swap takes the paused place exactly.
        rig.run(AudioCommand.SetPlaying(rig.id(), false))
        val paused = rig.anchor().contentPositionMs
        rig.run(AudioCommand.SetEntryRate(rig.id(), "e1", .5f))
        rig.await("e1 to reopen") { rig.opened.count { it == "track-1" } == 2 }
        Thread.sleep(100)
        rig.run(AudioCommand.SetPlaying(rig.id(), true))
        rig.await("e1 at half speed") { rig.anchor().playbackRate == .5f && rig.anchor().contentPositionMs > paused + 200 }
        val first = rig.all<AudioEvent.ClockAnchor>().first { it.playbackRate == .5f }
        assertTrue(first.contentPositionMs in paused - toleranceMs..paused + 1_000, "resumed at ${first.contentPositionMs}, paused at $paused")
        // Into e2 at 2x.
        val epoch = rig.anchor().timelineEpoch
        rig.run(AudioCommand.Seek(rig.id(), FixtureTracks.all[0].durationMs - 1_000, epoch + 1))
        rig.await("e2 at 2x") { rig.anchor().currentEntryId == "e2" && rig.anchor().playbackRate == 2f && rig.anchor().contentPositionMs > 1_000 }
        assertEquals(emptyList(), rig.all<AudioEvent.Fault>())
    }
}
