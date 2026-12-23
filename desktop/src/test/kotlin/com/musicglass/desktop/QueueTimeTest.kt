package com.musicglass.desktop

import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Rule
import org.junit.Test
import kotlin.test.*

/** Owner, 13 Nov: the queue header's time left. */
class QueueTimeTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()

    @Test fun theSavedQueueKeepsLengthsAndAutoplaySongs() {
        val root=kotlin.io.path.createTempDirectory("queue-time-").toFile()
        // The song playing keeps its own engine length; the one after it must keep the length only the session saved.
        val a=FixtureTracks.cinnamonGirl.copy(id="youtube:aaaaaaaaaaa",durationMs=201_000)
        val b=FixtureTracks.cinnamonGirl.copy(id="youtube:bbbbbbbbbbb",durationMs=218_000)
        val entries=listOf(QueueEntry("eb",b),QueueEntry("ea",a,automatic=true))
        val (first,bridge)=open(root,entries)
        try { first.awaitIdle().get(20,TimeUnit.SECONDS) } finally { first.close();bridge.close() }
        try {
            hosts.create(directory=root).use{reopened->
                reopened.awaitIdle().get(20,TimeUnit.SECONDS)
                val queue=reopened.snapshot.queueEntries
                assertEquals(201_000L,queue[1].song.durationMs,"restored queue: ${queue.map{it.queueId+":"+it.song.id+":"+it.song.durationMs}}")
                assertFalse(queue[0].automatic);assertTrue(queue[1].automatic)
                assertEquals(218_000L,reopened.snapshot.currentTrack.durationMs)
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
