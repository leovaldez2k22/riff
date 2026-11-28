package com.musicglass.desktop

import java.util.ArrayDeque
import java.util.concurrent.Executor
import kotlin.test.*

/** Control races only: this test explicitly uses test audio and does not certify production playback. */
class AsyncControllerContractTest {
    private class HeldOperations:Executor{
        val pending=ArrayDeque<Runnable>()
        override fun execute(command:Runnable){pending.add(command)}
        fun drain(){while(pending.isNotEmpty())pending.removeFirst().run()}
        fun runOne(){pending.removeFirst().run()}
    }
    private fun withHost(test:(DesktopHost,HeldOperations)->Unit){
        val directory=kotlin.io.path.createTempDirectory("riff-actor-race-").toFile()
        val entries=FixtureTracks.all.map{QueueEntry(song=it)};val operations=HeldOperations()
        try{DesktopHost(audioBridge=testAudioBridge(),directory=directory,executor=Executor{it.run()},audioExecutor=operations,
            initialState=HostSnapshot(currentTrack=entries.first().song,currentEntryId=entries.first().queueId,queueEntries=entries),
            describeSource={key,_->DurableAudioSource.Provider(key)},enableDataLayer=false,searchProvider={emptyList()}).use{test(it,operations)}}
        finally{directory.deleteRecursively()}
    }
    @Test fun pauseWhileQueueIsLoadingCannotBeUndoneByItsLateCompletion()=withHost{host,operations->
        assertTrue(host.snapshot.busy)
        host.dispatch(DesktopCommand.SetPlaying(true));assertTrue(host.snapshot.playWhenReady)
        host.dispatch(DesktopCommand.SetPlaying(false));assertFalse(host.snapshot.playWhenReady)
        operations.drain();assertFalse(host.snapshot.isPlaying);assertFalse(host.snapshot.playWhenReady);assertFalse(host.snapshot.busy)
    }
    @Test fun supersededQueueLoadCannotReplaceTheNewSelectedTrack()=withHost{host,operations->
        val next=host.snapshot.queueEntries[1]
        host.dispatch(DesktopCommand.NextTrack)
        operations.drain()
        assertEquals(next.queueId,host.snapshot.currentEntryId);assertTrue(host.snapshot.isPlaying)
    }
    @Test fun lateQueueLoadCannotDiscardNewerArtworkMetadata()=withHost{host,operations->
        // A metadata-only update during held source resolution must survive its completion.
        val entries=host.snapshot.queueEntries
        val stateField=DesktopHost::class.java.getDeclaredField("mutableState").apply{isAccessible=true}
        @Suppress("UNCHECKED_CAST") val state=stateField.get(host) as kotlinx.coroutines.flow.MutableStateFlow<HostSnapshot>
        val enriched=entries.map{it.copy(song=it.song.copy(artworkKey="a".repeat(64)))}
        state.value=host.snapshot.copy(queueEntries=enriched,currentTrack=enriched.first().song)
        operations.drain()
        assertEquals("a".repeat(64),host.snapshot.currentTrack.artworkKey)
        assertTrue(host.snapshot.queueEntries.all{it.song.artworkKey=="a".repeat(64)})
    }
    @Test fun quittingBeforeSourceLoadCompletesPreservesTheDesiredCheckpoint(){
        val directory=kotlin.io.path.createTempDirectory("riff-quit-pending-").toFile()
        val operations=HeldOperations();val entry=QueueEntry(song=FixtureTracks.all.first())
        try{
            DesktopHost(audioBridge=testAudioBridge(),directory=directory,executor=Executor{it.run()},audioExecutor=operations,
                initialState=HostSnapshot(currentTrack=entry.song,currentEntryId=entry.queueId,queueEntries=listOf(entry),playbackPositionMs=65000),
                describeSource={key,_->DurableAudioSource.Provider(key)},enableDataLayer=false,searchProvider={emptyList()}).use{host->
                assertTrue(host.snapshot.busy)
                host.dispatch(DesktopCommand.Quit)
                assertEquals(65000L,host.snapshot.playbackPositionMs)
            }
            DesktopSessionRepository(directory).use{db->
                val saved=assertNotNull(db.load())
                assertEquals(65000L,saved.getValue("position").let{(it as kotlinx.serialization.json.JsonPrimitive).content.toLong()})
            }
        }finally{directory.deleteRecursively()}
    }
    @Test fun pauseDuringSeekRemainsAuthoritativeWhenTheSeekCompletes()=withHost{host,operations->
        // PLAN.md Task 3.7: Play's answer is a lane task too, so it is confirmed when the lane drains.
        operations.drain();host.dispatch(DesktopCommand.SetPlaying(true));operations.drain();assertTrue(host.snapshot.isPlaying)
        host.dispatch(DesktopCommand.SeekTo(2500));assertTrue(host.snapshot.busy)
        host.dispatch(DesktopCommand.SetPlaying(false));assertFalse(host.snapshot.playWhenReady)
        operations.drain();assertFalse(host.snapshot.isPlaying);assertFalse(host.snapshot.playWhenReady);assertEquals(2500L,host.snapshot.playbackPositionMs)
    }

    @Test fun aLatePlayAnswerCannotUndoANewerSeek()=withHost{host,operations->
        // PLAN.md Task 3.7: the first seek's completion sends Play on the lane; a second seek is asked before that Play
        // answers. The answer carries the engine's old position, which may not replace the newer target.
        operations.drain();host.dispatch(DesktopCommand.SetPlaying(true));operations.drain();assertTrue(host.snapshot.isPlaying)
        host.dispatch(DesktopCommand.SeekTo(2500));operations.runOne()
        host.dispatch(DesktopCommand.SeekTo(60000))
        operations.runOne()
        // A range, not 60000 exactly: the engine really plays, so clock anchors may move it on (one lane run saw 60106).
        // The stale answer would put it back near 2500.
        val afterSeek=60000L..62000L
        assertTrue(host.snapshot.playbackPositionMs in afterSeek,"the first seek's late Play answer moved the position to ${host.snapshot.playbackPositionMs}")
        operations.drain();assertTrue(host.snapshot.playbackPositionMs in afterSeek,"position ${host.snapshot.playbackPositionMs}");assertTrue(host.snapshot.isPlaying);assertFalse(host.snapshot.busy)
    }
    @Test fun crossfadeReloadDuringSeekPreservesTheDesiredPlayingState()=withHost{host,operations->
        operations.drain();host.dispatch(DesktopCommand.SetPlaying(true));assertTrue(host.snapshot.playWhenReady)
        host.dispatch(DesktopCommand.SeekTo(1000));assertTrue(host.snapshot.busy);assertFalse(host.snapshot.isPlaying)
        host.dispatch(DesktopCommand.SetCrossfadeEnabled(true))
        assertTrue(host.snapshot.playWhenReady,"A temporary stopped seek state cannot replace the user's Play intent")
        operations.drain();assertTrue(host.snapshot.isPlaying);assertTrue(host.snapshot.playWhenReady)
        // Playback has resumed: the memory output can already have presented another block (observed 1106 ms).
        // Reject the pre-seek position while allowing the same bounded forward motion as the adjacent race test.
        assertTrue(host.snapshot.playbackPositionMs in 1000L..3000L,"resumed position ${host.snapshot.playbackPositionMs}")
    }
    @Test fun repeatReloadDuringSeekPreservesTheDesiredPlayingState()=withHost{host,operations->
        operations.drain();host.dispatch(DesktopCommand.SetPlaying(true));host.dispatch(DesktopCommand.SeekTo(1000))
        host.dispatch(DesktopCommand.ToggleRepeat);operations.drain()
        assertTrue(host.snapshot.isPlaying);assertTrue(host.snapshot.playWhenReady)
    }
    @Test fun pauseStillWinsWhenCrossfadeSupersedesAnInFlightSeek()=withHost{host,operations->
        operations.drain();host.dispatch(DesktopCommand.SetPlaying(true));host.dispatch(DesktopCommand.SeekTo(1000))
        host.dispatch(DesktopCommand.SetPlaying(false));host.dispatch(DesktopCommand.SetCrossfadeEnabled(true));operations.drain()
        assertFalse(host.snapshot.isPlaying);assertFalse(host.snapshot.playWhenReady)
    }
}
