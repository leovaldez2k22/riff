package com.musicglass.desktop

import org.junit.Test
import kotlin.test.*

class MixerSpanRingTest {
    @Test fun wraparoundReusesTheSameSlotsAndPreservesEveryTimelineField() {
        val ring=MixerSpanRing(8)
        val identities=java.util.Collections.newSetFromMap(java.util.IdentityHashMap<MixerSpan,Boolean>())
        repeat(10000){index->
            val at=index.toLong()*1024
            ring.addLast(at,at+1024,"outgoing",at*2,"incoming",at*3,index.toLong(),7,3,150,75)
            val span=ring.first;identities+=span
            assertEquals(at,span.start);assertEquals(at+1024,span.end);assertEquals("outgoing",span.id)
            assertEquals(at*2,span.sourceFrame);assertEquals("incoming",span.secondaryId);assertEquals(at*3,span.secondaryStart)
            assertEquals(index.toLong(),span.cycle);assertEquals(7,span.sleepGeneration);assertEquals(3,span.sleepRemaining)
            assertEquals(150,span.rateUnits);assertEquals(75,span.secondaryRateUnits)
            ring.removeFirst();assertEquals("",span.id);assertNull(span.secondaryId)
        }
        assertEquals(8,identities.size);assertEquals(0,ring.size);assertNull(ring.firstOrNull())
    }
    @Test fun hardwarePresentationPrunesOnlyCompletedSpansAndRetainsTheLastCheckpoint() {
        val ring=MixerSpanRing(4)
        for(index in 0..2)ring.addLast(index*1024L,(index+1)*1024L,"entry-$index",index*512L,rateUnits=50)
        ring.discardBefore(1024);assertEquals(2,ring.size);assertEquals("entry-1",ring.first.id)
        ring.discardBefore(1536);assertEquals(2,ring.size)
        ring.discardBefore(3072);assertEquals(1,ring.size);assertEquals("entry-2",ring.first.id)
        ring.clear();assertNull(ring.firstOrNull())
        ring.addLast(0,1,"new",0);assertEquals("new",ring.first.id)
    }
    @Test fun worstCaseOneFrameReadsFitTheRealHeadroomWithoutOverwritingUnplayedAudio() {
        val ring=MixerSpanRing()
        repeat(17825){index->ring.addLast(index.toLong(),index+1L,"entry",index.toLong())}
        assertEquals(17825,ring.size);assertEquals(0,ring.first.start)
        ring.discardBefore(16800);assertEquals(1025,ring.size);assertEquals(16800,ring.first.start)
        ring.addLast(17825,17826,"next",0);assertEquals(1026,ring.size)
    }
    @Test fun aFullRingFailsExplicitlyInsteadOfLosingUnpresentedFrames() {
        val ring=MixerSpanRing(2);ring.addLast(0,1,"first",0);ring.addLast(1,2,"second",0)
        assertFailsWith<IllegalStateException>{ring.addLast(2,3,"third",0)}
        assertEquals("first",ring.first.id);assertEquals(2,ring.size)
        assertFailsWith<IllegalArgumentException>{MixerSpanRing(1)}
    }
}
