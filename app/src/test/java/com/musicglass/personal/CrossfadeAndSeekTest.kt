package com.musicglass.personal

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class CrossfadeAndSeekTest {
    @Test fun mutedAlignmentCorrectsClockDriftBeforeItCanCrossTheAudibleCutoff() {
        val sync=CrossfadeTailSynchronizer()
        assertEquals(.95f,sync.update(-110,2000,true,true),0f)
        assertFalse(sync.ready(2300))
        assertEquals(1f,sync.update(-20,2400,true,true),0f)
        assertFalse(sync.ready(2599))
        assertTrue(sync.ready(2600))
        // Jitter just outside the tighter preparation target must restart alignment.
        assertEquals(.95f,sync.update(-90,2610,true,true),0f)
        assertFalse(sync.ready(2900))
        sync.update(0,3000,true,true)
        sync.update(0,3100,true,false)
        assertFalse(sync.ready(3300))
    }
    @Test fun bufferedSpeedChangesSettleWithoutRepeatedlyOvershootingAlignment() {
        // The phone trace showed roughly 700 ms of already queued audio after each speed change.
        for(initial in listOf(-150.0,150.0)) {
            val sync=CrossfadeTailSynchronizer()
            val queued=java.util.ArrayDeque<Float>().apply {repeat(70) {addLast(1f)}}
            var difference=initial
            var corrections=0
            var previous=1f
            for(now in 0L..10_000L step 10) {
                difference+=(1f-queued.removeFirst())*10
                val speed=sync.update(difference.toLong(),now,true,true)
                if(speed!=1f && previous==1f) corrections++
                queued.addLast(speed);previous=speed
                if(now>=6000) {
                    assertTrue("Queued audio must settle safely: $difference",abs(difference)<=80)
                    assertTrue(sync.ready(now))
                    assertEquals(1f,speed,0f)
                }
            }
            assertEquals("One correction should settle either direction",1,corrections)
        }
    }

    @Test fun delayedOutgoingCopyCannotReplayAnEarlierPassage() {
        assertTrue(crossfadeTailAligned(194_000,193_920))
        assertFalse(crossfadeTailAligned(194_000,192_500))
        assertFalse(crossfadeTailAligned(194_000,194_500))
    }

    @Test fun bufferingOutgoingCopyNeverBecomesAudibleAgainDuringTheSameBlend() {
        val tail = CrossfadeTailContinuity()
        assertTrue(tail.audible(true))
        assertFalse(tail.audible(false))
        assertFalse(tail.audible(true))
        assertTrue(CrossfadeTailContinuity().audible(true)) // The next blend gets its own state.
    }
    @Test fun doubleTapMovesTenSecondsInsideTheSong() {
        assertEquals(40_000L, seekNudgeTarget(30_000, 200_000, forward = true))
        assertEquals(20_000L, seekNudgeTarget(30_000, 200_000, forward = false))
        assertEquals(0L, seekNudgeTarget(4_000, 200_000, forward = false))
        assertEquals(199_000L, seekNudgeTarget(195_000, 200_000, forward = true))
        assertEquals(199_500L, seekNudgeTarget(199_500, 200_000, forward = true)) // Never jumps back or skips the song.
        assertEquals(15_000L, seekNudgeTarget(5_000, 0, forward = true)) // Unknown length.
    }

    @Test fun repeatedDoubleTapsAddUpOnTheSameSide() {
        assertEquals(20, seekNudgeTotal(10, sameSide = true, sinceLastMs = 400))
        assertEquals(10, seekNudgeTotal(20, sameSide = false, sinceLastMs = 400))
        assertEquals(10, seekNudgeTotal(20, sameSide = true, sinceLastMs = 5_000))
    }

    @Test fun equalPowerCurvesStayLoudThroughTheBlend() {
        assertEquals(1f to 0f, crossfadeGains(0f))
        val (out, incoming) = crossfadeGains(.5f)
        assertEquals(1f, out * out + incoming * incoming, 1e-5f)
        assertTrue(abs(crossfadeGains(1f).first) < 1e-6f)
        assertEquals(1f, crossfadeGains(2f).second, 1e-6f)
    }

    @Test fun decoderStartupDoesNotCompressEitherVolumeRamp() {
        val envelope=CrossfadeEnvelope(6000,0)
        for(now in 16L..4000L step 16) assertEquals(0f,envelope.advance(now,false),0f)
        for(now in 4016L..7000L step 16) envelope.advance(now,true)
        assertEquals(.5f,envelope.progress,.003f)
        val (outgoing,incoming)=crossfadeGains(envelope.progress)
        assertEquals(.707f,outgoing,.005f)
        assertEquals(.707f,incoming,.005f)
        for(now in 7008L..10_032L step 16) envelope.advance(now,true)
        assertEquals(1f,envelope.progress,0f)
    }

    @Test fun bufferingHoldsBothVolumesAndResumesWithoutAJump() {
        val envelope=CrossfadeEnvelope(6000,0)
        for(now in 16L..3008L step 16) envelope.advance(now,true)
        val held=envelope.progress
        for(now in 3024L..7008L step 16) assertEquals(held,envelope.advance(now,false),0f)
        val resumed=envelope.advance(7024,true)
        assertEquals(16f/6000,resumed-held,1e-6f)
    }

    @Test fun lateCallbacksCannotAbruptlyDropOutgoingOrRaiseIncomingVolume() {
        for(duration in listOf(1000L,6000L,12_000L)) {
            val envelope=CrossfadeEnvelope(duration,0)
            var now=0L
            var previous=crossfadeGains(0f)
            while(envelope.progress<1f) {
                now+=if(now%3L==0L) 2000 else 16
                val gains=crossfadeGains(envelope.advance(now,true))
                assertTrue("Outgoing volume must decrease smoothly",previous.first-gains.first in -.000001f.. .079f)
                assertTrue("Incoming volume must increase smoothly",gains.second-previous.second in -.000001f.. .079f)
                assertEquals(1f,gains.first*gains.first+gains.second*gains.second,1e-5f)
                previous=gains
            }
            assertEquals(0f,previous.first,1e-6f)
            assertEquals(1f,previous.second,0f)
        }
    }

    @Test fun clockRegressionCannotReverseOrAccelerateTheFade() {
        val envelope=CrossfadeEnvelope(1000,100)
        assertEquals(.016f,envelope.advance(116,true),1e-6f)
        assertEquals(.016f,envelope.advance(50,true),1e-6f)
        assertEquals(.032f,envelope.advance(132,true),1e-6f)
    }

    @Test fun neitherGainFinishesBeforeTheFullConfiguredDuration() {
        val envelope=CrossfadeEnvelope(6000,0)
        for(now in 16L..5984L step 16) envelope.advance(now,true)
        assertTrue(envelope.progress<1f)
        val before=crossfadeGains(envelope.progress)
        assertTrue(before.first>0f)
        assertTrue(before.second<1f)
        assertEquals(1f,envelope.advance(6000,true),0f)
    }

    @Test fun crossfadeStartsOnlyNearTheEndOfAnEligibleSong() {
        fun start(position: Long, duration: Long = 200_000, hasNext: Boolean = true, repeatOne: Boolean = false,
            skip: Boolean = false, sleep: Boolean = false, playing: Boolean = true) =
            shouldStartCrossfade(6_000, position, duration, playing, hasNext, repeatOne, skip, sleep)
        assertTrue(start(195_000))
        assertFalse(start(190_000))
        assertFalse(start(199_000)) // Too late to blend smoothly.
        assertFalse(start(195_000, hasNext = false))
        assertFalse(start(195_000, repeatOne = true))
        assertFalse(start(195_000, skip = true))
        assertFalse(start(195_000, sleep = true))
        assertFalse(start(195_000, playing = false))
        assertFalse(start(15_000, duration = 20_000)) // Too short to fade.
        assertEquals(12, crossfadeSeconds(30)); assertEquals(1, crossfadeSeconds(0))
    }

    @Test fun shortDurationsRemainEligibleAfterSeekingSevenSecondsBeforeTheEnd() {
        for(seconds in 1..3) {
            val fade=seconds*1000L
            assertTrue(shouldPrepareCrossfade(fade,193_000,200_000,true,true,false,false,false))
            assertTrue(shouldStartCrossfade(fade,200_000-fade,200_000,true,true,false,false,false))
            assertFalse(shouldStartCrossfade(fade,200_000,200_000,true,true,false,false,false))
        }
    }

    @Test fun preparationHasTimeToResolveAndBufferBeforeTheAudibleFade() {
        assertTrue(shouldPrepareCrossfade(6000,164_000,200_000,true,true,false,false,false))
        assertFalse(shouldStartCrossfade(6000,164_000,200_000,true,true,false,false,false))
        assertFalse(shouldPrepareCrossfade(6000,150_000,200_000,true,true,false,false,false))
        assertFalse(shouldPrepareCrossfade(6000,199_000,200_000,true,true,false,false,false))
        assertFalse(shouldPrepareCrossfade(6000,164_000,200_000,true,true,false,true,false))
        assertFalse(shouldPrepareCrossfade(6000,164_000,200_000,true,true,false,false,true))
        assertFalse(shouldPrepareCrossfade(6000,164_000,200_000,false,true,false,false,false))
        assertFalse(shouldPrepareCrossfade(6000,164_000,200_000,true,false,false,false,false))
    }

    // Automix plan 0.1: a fake player that is heard 140 ms after its seek, polled every 16 ms as the blend loop does.
    @Test fun timingLineReportsTheSeekDelay() {
        val seekAt = 10_000L; val target = 2_000L; val heardAt = seekAt + 140
        val sound = SeekToSound(seekAt, target)
        var measured: Long? = null
        var now = seekAt
        while (now < seekAt + 400 && measured == null) {
            now += 16
            val playing = now >= heardAt
            // The player's position runs from its target once it is heard, as an AudioTrack-timed clock does.
            val position = if (playing) target + (now - heardAt) else target
            measured = sound.observe(now, playing, position)
        }
        assertEquals("the delay the fake imposes, not rounded to the poll", 140L, measured)
        assertNull("once per blend", sound.observe(now + 16, true, target + 500))
        assertEquals("crossfade_timing handover_delta_ms=-12 seek_to_sound_ms=140 source=cache", crossfadeTimingLine(-12, measured, "cache"))
        assertEquals("crossfade_timing handover_delta_ms=5 seek_to_sound_ms=none source=network", crossfadeTimingLine(5, null, "network"))
        // 3.4's acceptance: the lead the blend used, why it was planned, and where the songs met.
        val line = crossfadeTimingLine(3, 140, "cache", 200, PlanWhy.ALIGNED, -18)
        assertEquals("crossfade_timing handover_delta_ms=3 seek_to_sound_ms=140 source=cache lead_ms=200 why=aligned meet_ms=-18", line)
        assertEquals("every field is kept in the event log", line, DiagnosticEvent.parse(line).text)
    }

    @Test fun theMeetingErrorIsTheIncomingSongsPlaceAgainstThePlan() {
        // Planned: the incoming song's 1.2 s meets the outgoing song's 194 s. 600 ms later each should be 600 ms on.
        assertEquals(0L, meetErrorMs(1_800, 1_200, 194_600, 194_000))
        assertEquals("the incoming song 25 ms behind", -25L, meetErrorMs(1_775, 1_200, 194_600, 194_000))
        assertEquals("ahead", 40L, meetErrorMs(1_840, 1_200, 194_600, 194_000))
    }

    // Automix plan 3.4 (phone, 20 Nov): songs that still meet late move their source's lead by half the error each time.
    @Test fun theLeadLearnsFromWhereTheSongsMet() {
        val lead = SeekLead()
        repeat(5) { lead.note("cache", 200L) }
        lead.noteMeeting("cache", -80)
        assertEquals("80 ms late: 40 ms earlier next time", 240L, lead.leadMs("cache"))
        lead.noteMeeting("cache", -40); lead.noteMeeting("cache", -20)
        assertEquals("closing in", 270L, lead.leadMs("cache"))
        lead.noteMeeting("cache", 20)
        assertEquals("early: back a little", 260L, lead.leadMs("cache"))
        lead.noteMeeting("cache", -5_000)
        assertEquals("a stall counts as 150 ms at most", 335L, lead.leadMs("cache"))
        assertEquals("each source its own", SEEK_LEAD_SEED_MS, lead.leadMs("file"))
        repeat(20) { lead.noteMeeting("file", -150) }
        assertEquals("the trim is capped", SEEK_LEAD_SEED_MS + SEEK_TRIM_MAX_MS, lead.leadMs("file"))
        repeat(40) { lead.noteMeeting("network", 150) }
        assertEquals("and never below no lead", 0L, lead.leadMs("network"))
    }

    // Automix plan 3.4: the handover starts early by each source's usual seek delay and its own steps.
    @Test fun theHandoverLeadsByTheUsualSeekDelay() {
        val lead = SeekLead()
        assertEquals("seeded before any blend", SEEK_LEAD_SEED_MS, lead.leadMs("cache"))
        listOf(90L, 300L, 110L).forEach { lead.note("cache", it) }
        assertEquals("the median, so one slow seek does not move it", 110L, lead.leadMs("cache"))
        assertEquals("each source its own", SEEK_LEAD_SEED_MS, lead.leadMs("network"))
        repeat(12) { lead.note("network", 400L + it * 10) }
        assertEquals("the last ten only: 420 to 510", 465L, lead.leadMs("network"))
        lead.note("file", 60_000L)
        assertEquals("never past the cap", SEEK_LEAD_MAX_MS, lead.leadMs("file"))
        val total = lead.leadMs("cache") + HANDOFF_MS
        assertEquals("the handover's own steps count too", 190L, total)
        assertFalse("not yet, 200 ms early", handoverDue(6_000 + 200, 6_000, total, 1f))
        assertTrue("190 ms early: the incoming song is heard at the planned start", handoverDue(6_000 + 190, 6_000, total, 1f))
        assertTrue("at 1.5x the same clock time is more song", handoverDue(6_000 + 285, 6_000, total, 1.5f))
        assertFalse(handoverDue(6_000 + 286, 6_000, total, 1.5f))
    }

    @Test fun aPausedOrUnmovedPlayerIsNotYetHeard() {
        val sound = SeekToSound(0, 0)
        assertNull(sound.observe(50, false, 30))
        assertNull(sound.observe(60, true, 0))
        assertEquals(40L, sound.observe(80, true, 40))
    }

    @Test fun thePlanLineSaysWhereEachAnalysisCameFrom() {
        val grid = BeatGrid(120.0, longArrayOf(0, 500), longArrayOf(0), .9f, .8f)
        assertEquals("tail=store head=none beats=none", automixInputs("store", null, grid, null, true))
        assertEquals("tail=file head=cache beats=model", automixInputs("file", "cache", grid, grid, true))
        assertEquals("tail=cache head=store beats=light", automixInputs("cache", "store", grid, grid, false))
    }

    // Automix plan 1.5.
    @Test fun aPlanThatArrivesDuringTheWaitIsUsed() {
        val plan = SmartPlan(startMs = 190_000, endMs = 198_000, incomingStartMs = 0)
        assertTrue("13 s or more ahead", adoptLatePlan(plan, positionMs = 170_000, durationMs = 200_000))
        assertTrue(adoptLatePlan(plan, positionMs = 177_000, durationMs = 200_000))
    }

    @Test fun aPlanThatArrivesTooLateIsNot() {
        val plan = SmartPlan(startMs = 190_000, endMs = 198_000, incomingStartMs = 0)
        assertFalse("under 13 s ahead", adoptLatePlan(plan, positionMs = 177_001, durationMs = 200_000))
        assertFalse("already started", adoptLatePlan(plan, positionMs = 192_000, durationMs = 200_000))
        assertFalse("past the song's end", adoptLatePlan(plan, positionMs = 170_000, durationMs = 197_000))
        assertFalse("no duration yet", adoptLatePlan(plan, positionMs = 170_000, durationMs = 0))
    }

    @Test fun aFailedReadIsTriedAgainAMinuteLaterTwice() {
        assertFalse("never failed", analysisRetryDue(null, 1_000_000))
        assertFalse("too soon", analysisRetryDue(AnalysisFailure(1, 1_000_000), 1_059_999))
        assertTrue(analysisRetryDue(AnalysisFailure(1, 1_000_000), 1_060_000))
        assertTrue("the second retry", analysisRetryDue(AnalysisFailure(2, 1_000_000), 1_060_000))
        assertFalse("then no more", analysisRetryDue(AnalysisFailure(3, 1_000_000), 2_000_000))
        assertFalse("a retry in progress", analysisRetryDue(AnalysisFailure(1, Long.MAX_VALUE), 2_000_000))
    }
}
