package com.musicglass.desktop

import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Rule
import org.junit.Test
import kotlin.test.*

/** Owner, 13 Nov: the queue header's time left. */
class QueueTimeTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()

    private fun entry(id:String,ms:Long,automatic:Boolean=false,isLive:Boolean=false)=
        QueueEntry(id,FixtureTracks.cinnamonGirl.copy(id=id,durationMs=ms,isLive=isLive),automatic)

    @Test fun timeLeftIsTheRestOfThisSongPlusEverySongAfterIt() {
        val queue=listOf(entry("p",100_000),entry("c",200_000),entry("n1",180_000),entry("n2",240_000))
        val left=queueTimeLeft(queue,index=1,currentDurationMs=200_000,positionMs=50_000)!!
        assertEquals(150_000L+180_000+240_000,left.ms)
        assertFalse(left.approximate);assertFalse(left.autoplay)
        assertEquals("10 min left",queueTimeLeftLabel(left))
    }

    @Test fun aSongWithoutALengthMakesTheTimeApproximateAndAutoplayIsSaid() {
        val queue=listOf(entry("c",200_000),entry("n1",0),entry("auto",3_600_000,automatic=true))
        val left=queueTimeLeft(queue,0,currentDurationMs=0,positionMs=0)!!
        assertTrue(left.approximate);assertTrue(left.autoplay)
        // The unlisted song counts as the average of the two known (1.9 M ms): 3.8 M + 1.9 M = 95 min.
        assertEquals("About 1 h 35 min left · autoplay on",queueTimeLeftLabel(left))
    }

    @Test fun aQueueRestoredWithoutLengthsIsEstimatedNotCutShort() {
        val queue=listOf(entry("c",0))+(1..15).map{entry("n$it",0)}
        val left=queueTimeLeft(queue,0,currentDurationMs=240_000,positionMs=0)!!
        assertEquals(16*240_000L,left.ms)
        assertTrue(left.approximate)
    }

    @Test fun nothingIsShownForAnEmptyOrFinishedQueue() {
        assertNull(queueTimeLeft(emptyList(),0,0,0))
        assertNull(queueTimeLeft(listOf(entry("c",1_000)),0,1_000,1_000))
    }

    @Test fun aLiveCurrentSongGivesNothing() {
        assertNull(queueTimeLeft(listOf(entry("live",4_000_000,isLive=true),entry("n",100_000)),0,4_000_000,0))
    }

    @Test fun theLabelRoundsToTheNearestMinuteAndStartsAtOne() {
        assertEquals("59 min left",queueTimeLeftLabel(QueueTimeLeft(3_569_000,false,false)))
        assertEquals("1 h 0 min left",queueTimeLeftLabel(QueueTimeLeft(3_571_000,false,false)))
        assertEquals("1 min left",queueTimeLeftLabel(QueueTimeLeft(10_000,false,false)))
    }

    @Test fun theSavedQueueKeepsLengthsAndAutoplaySongs() {
        val root=kotlin.io.path.createTempDirectory("queue-time-").toFile()
        // The song playing keeps its own engine length; the one after it must keep the length only the session saved.
        val a=FixtureTracks.cinnamonGirl.copy(id="youtube:aaaaaaaaaaa",durationMs=201_000)
        val b=FixtureTracks.cinnamonGirl.copy(id="youtube:bbbbbbbbbbb",durationMs=218_000)
        val entries=listOf(QueueEntry("eb",b),QueueEntry("ea",a,automatic=true))
        val before=queueTimeLeftLabel(queueTimeLeft(entries,0,b.durationMs,0)!!)
        val (first,bridge)=open(root,entries)
        try { first.awaitIdle().get(20,TimeUnit.SECONDS) } finally { first.close();bridge.close() }
        try {
            hosts.create(directory=root).use{reopened->
                reopened.awaitIdle().get(20,TimeUnit.SECONDS)
                val queue=reopened.snapshot.queueEntries
                assertEquals(201_000L,queue[1].song.durationMs,"restored queue: ${queue.map{it.queueId+":"+it.song.id+":"+it.song.durationMs}}")
                assertFalse(queue[0].automatic);assertTrue(queue[1].automatic)
                assertEquals(before,queueTimeLeftLabel(queueTimeLeft(queue,0,reopened.snapshot.currentTrack.durationMs,0)!!))
            }
        } finally { root.deleteRecursively() }
    }

    private fun open(directory:File,entries:List<QueueEntry>):Pair<DesktopHost,DesktopAudioBridge> {
        val bridge=DesktopAudioBridge(runtimeFactory={emit->DesktopAudioRuntime(emit,{TestPcmOutput()},PcmDecoderFactory{TestDecoderFactory.open(FixtureTracks.all.first().id)})})
        val host=DesktopHost(audioBridge=bridge,directory=directory,
            initialState=HostSnapshot(currentTrack=entries.first().song,currentEntryId=entries.first().queueId,queueEntries=entries),
            enableDataLayer=false,describeSource={key,_->DurableAudioSource.Provider(key)},searchProvider={emptyList()},catalogGateway={DesktopCatalogPage(emptyList(),null)})
        return host to bridge
    }
}
