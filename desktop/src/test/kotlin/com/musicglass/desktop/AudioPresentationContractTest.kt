package com.musicglass.desktop

import org.junit.Test
import java.io.*
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.*

class AudioPresentationContractTest {
    @Test fun presentationAndBothAudibleEntriesRoundTripWithoutChangingPrimaryOwnership() {
        val anchor=AudioEvent.ClockAnchor(1,2,9000,4,48000,50000,350f,1f,"out","in",1000,queueRevision=7,
            presentation=AudioPresentation("in",1000,1f,4,2000,true),audibleEntries=listOf(AudibleEntry("out",9000,1f,3),AudibleEntry("in",1000,1f,4)))
        val bytes=ByteArrayOutputStream();AudioIpcTransport.writeEvent(DataOutputStream(bytes),anchor)
        assertEquals(anchor,AudioIpcTransport.readEvent(DataInputStream(ByteArrayInputStream(bytes.toByteArray()))))
    }
    @Test fun invalidPresentationFactsNeverLeaveTheEncoder() {
        for(value in listOf(AudioPresentation("",0,1f,0,0),AudioPresentation("id",-1,1f,0,0),AudioPresentation("id",0,Float.NaN,0,0),AudioPresentation("id",0,1f,-1,0),AudioPresentation("id",0,1f,0,-1))) {
            val bytes=ByteArrayOutputStream()
            assertFailsWith<IllegalArgumentException>{AudioIpcTransport.writeEvent(DataOutputStream(bytes),AudioEvent.ClockAnchor(1,1,0,0,48000,0,0f,presentation=value))}
            assertEquals(0,bytes.size())
        }
        assertFailsWith<IllegalArgumentException>{checkedAudibleEntries(List(3){AudibleEntry("id-$it",0,1f,0)})}
        assertFailsWith<IllegalArgumentException>{checkedAudibleEntries(List(2){AudibleEntry("same",0,1f,0)})}
    }
    @Test fun presentationUsesTheIncomingStartAndSurvivesPrimaryHandoff() {
        val ring=MixerSpanRing(4)
        ring.addLast(1000,2024,"out",480000,"in",0,cycle=3,primaryStartedFrame=0,secondaryStartedFrame=1000)
        assertEquals("out",ring.first.presentationAt(999).entryId)
        val first=ring.first.presentationAt(1000)
        assertEquals(AudioPresentation("in",0,1f,4,1000,true),first)
        assertEquals(listOf("out","in"),ring.first.audibleAt(1000).map{it.entryId})
        ring.clear();ring.addLast(2024,3048,"in",1024,cycle=4,primaryStartedFrame=1000)
        assertEquals(4,ring.first.presentationAt(2024).cycle);assertEquals(1000,ring.first.presentationAt(2024).startedAtFrame)
    }
    @Test fun anAbortTailCanBeAudibleWithoutTakingBackPresentation() {
        val ring=MixerSpanRing(2)
        ring.addLast(1000,2024,"out",480000,"in",0,cycle=3,primaryStartedFrame=1000,secondaryStartedFrame=500,secondaryPresented=false,secondaryUntilFrame=1240)
        assertEquals("out",ring.first.presentationAt(1100).entryId)
        assertEquals(2,ring.first.audibleAt(1100).size)
        assertEquals(listOf("out"),ring.first.audibleAt(1240).map{it.entryId})
    }
    private class HeldOutput:PcmOutput {
        override val sampleRate=48000
        override val channels=2
        val submitted=AtomicLong();val presented=AtomicLong()
        override fun write(samples:FloatArray,offsetFrames:Int,frames:Int):Int {submitted.addAndGet(frames.toLong());return frames}
        override fun setPlaying(playing:Boolean){}
        override fun reset(){submitted.set(0);presented.set(0)}
        override fun presentedFrames()=presented.get()
        override fun close(){}
    }
    @Test fun actualMixerWaitsForHardwarePresentationAndKeepsTheSameIncomingOccurrenceAtHandoff() {
        val output=HeldOutput();val anchors=java.util.concurrent.CopyOnWriteArrayList<AudioEvent.ClockAnchor>()
        val track=FixtureTracks.all.first()
        DesktopDualDeckMixer({output},PcmDecoderFactory{TestDecoderFactory.open(track.id)},onClockAnchor={anchors+=it}).use { mixer->
            mixer.loadQueue(listOf("out","in"),startPositionMs=track.durationMs-2300,crossfade=true)
            mixer.setPlaying(true)
            fun await(condition:()->Boolean){val end=System.nanoTime()+20_000_000_000;while(!condition()){check(System.nanoTime()<end){"Presentation did not reach the requested hardware frame"};Thread.sleep(5)}}
            await{output.submitted.get()>=15424}
            await{anchors.lastOrNull()?.presentation?.entryId=="out"}
            output.presented.set(14399);await{anchors.lastOrNull()?.samplesRendered==14399L}
            assertEquals("out",anchors.last().presentation?.entryId)
            output.presented.set(14400);await{anchors.lastOrNull()?.presentation?.entryId=="in"}
            val first=anchors.last();assertEquals("out",first.currentEntryId);assertEquals(14400,first.presentation?.startedAtFrame)
            assertEquals(listOf("out","in"),first.audibleEntries.map{it.entryId})
            var at=14400L
            while(at<111000) {
                val target=minOf(at+12000,111000)
                await{output.submitted.get()>=target};output.presented.set(target);at=target
            }
            await{anchors.lastOrNull()?.currentEntryId=="in"}
            assertEquals(first.presentation?.cycle,anchors.last().presentation?.cycle)
            assertEquals(first.presentation?.startedAtFrame,anchors.last().presentation?.startedAtFrame)
            assertFalse(NativeAudioState.loaded)
        }
    }
}
