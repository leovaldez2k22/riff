package com.musicglass.desktop

import kotlinx.serialization.json.*
import org.junit.Test
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.*

class PresentedPlaybackHostTest {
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
    // Frame positions below deliberately exercise a two-second overlap, independent of the fresh-user default.
    private class Rig(val directory:File,enableDataLayer:Boolean=false,repeat:RepeatMode=RepeatMode.Off):AutoCloseable {
        private val outputs=CopyOnWriteArrayList<HeldOutput>()
        val output get()=outputs.last()
        val sent=CopyOnWriteArrayList<AudioCommand>()
        val queue=FixtureTracks.all.take(3).mapIndexed{i,song->QueueEntry("q$i",song.copy(sourcePath=File(directory,"fixture-$i.audio").absolutePath))}
        val bridge=DesktopAudioBridge(runtimeFactory={emit->val endpoint=HeldOutput().also{outputs+=it};DesktopAudioRuntime(emit,{endpoint},PcmDecoderFactory{path->TestDecoderFactory.open(queue.firstOrNull{it.song.playbackSource==path}?.song?.id?:path)},
            tempo={decoder,rate->SkippingTempo(decoder,rate)},analysisDirectory=File(directory,"analysis"),routeMonitorFactory=IdleTestOutputMonitor,
            endpointEnumerator={listOf(AudioEndpoint("stable-headset","Test headphones"))})},onCommand={sent+=it})
        val host=DesktopHost(bridge,directory=directory,lyricsLookup=LocalOnlyTestLyricsLookup,initialState=HostSnapshot(queueEntries=queue,currentEntryId="q0",currentTrack=queue[0].song,
            playbackPositionMs=queue[0].song.durationMs-2300,crossfadeEnabled=true,blendLengthMs=2000,repeatMode=repeat),describeSource={key,_->DurableAudioSource.Provider(key)},
            enableDataLayer=enableDataLayer,searchProvider={emptyList()})
        init{await("initial load"){host.snapshot.initialized&&!host.snapshot.busy};idle()}
        fun await(what:String,condition:()->Boolean){val deadline=System.nanoTime()+20_000_000_000;while(!condition()){
            check(System.nanoTime()<deadline){"Timed out: $what; snapshot=${host.snapshot.currentEntryId}, clock=${host.clock.value}, anchor=${bridge.clockAnchor.value}, commands=${sent.takeLast(8)}"};Thread.sleep(5)
        }}
        fun idle(){host.awaitIdle().get(20,TimeUnit.SECONDS)}
        fun incoming(entry:String="q1"){
            host.dispatch(DesktopCommand.SetPlaying(true));idle()
            await("queued incoming start"){output.submitted.get()>=15424}
            output.presented.set(14400)
            await("queued incoming PCM"){output.submitted.get()>=24000}
            output.presented.set(24000)
            await("incoming presentation"){host.clock.value.entryId==entry&&host.snapshot.currentEntryId==entry&&host.clock.value.positionMs==200L&&host.snapshot.presentation?.secondary==true};idle()
            assertEquals("q0",bridge.clockAnchor.value?.currentEntryId)
            assertEquals(200,host.clock.value.positionMs)
        }
        override fun close(){host.close()}
    }
    private fun withRig(test:(Rig)->Unit){val directory=kotlin.io.path.createTempDirectory("riff-presentation-host-").toFile()
        try{Rig(directory).use(test)}finally{directory.deleteRecursively()}}

    @Test fun displayAndClockSwitchTogetherAndPausedRestartKeepsBothDecks() {
        val directory=kotlin.io.path.createTempDirectory("riff-presentation-restore-").toFile()
        try {
            Rig(directory).use{rig->
                rig.incoming()
                assertEquals(rig.queue[1].song.id,rig.host.state.value.currentTrack.id)
                assertEquals("q1",rig.host.liveSnapshot.currentEntryId)
                assertEquals("q0",rig.host.snapshot.secondaryEntryId)
                rig.host.dispatch(DesktopCommand.SetPlaying(false));rig.idle()
                assertFalse(rig.host.clock.value.playing)
                assertEquals(200,rig.host.clock.value.positionMs)
                val saved=checkNotNull(rig.host.sessionRepository?.load())
                assertEquals("q0",saved.getValue("current").jsonPrimitive.content)
                assertEquals("q1",saved.getValue("secondary").jsonPrimitive.content)
                assertEquals("q1",saved.getValue("presented").jsonPrimitive.content)
                assertEquals(200,saved.getValue("secondaryPosition").jsonPrimitive.long)
            }
            Rig(directory).use{restored->
                assertFalse(restored.host.snapshot.isPlaying)
                assertEquals("q1",restored.host.snapshot.currentEntryId)
                assertEquals("q1",restored.host.clock.value.entryId)
                assertEquals(200,restored.host.clock.value.positionMs)
                val load=restored.sent.filterIsInstance<AudioCommand.LoadQueue>().single()
                assertTrue(load.incomingPresented)
                assertEquals(200,load.secondaryPositionMs)
                assertEquals("q0",restored.bridge.clockAnchor.value?.currentEntryId)
            }
        }finally{directory.deleteRecursively()}
    }
    @Test fun outputChangeKeepsThePresentedIncomingDeckAndBothHeardPositions(){withRig{rig->
        rig.incoming();val before=checkNotNull(rig.bridge.clockAnchor.value)
        rig.host.dispatch(DesktopCommand.SetOutputDevice("stable-headset"));rig.idle()
        val load=rig.sent.filterIsInstance<AudioCommand.LoadQueue>().last()
        assertTrue(load.incomingPresented);assertEquals(before.contentPositionMs,load.startPositionMs);assertEquals(200,load.secondaryPositionMs)
        assertEquals("q0",rig.bridge.clockAnchor.value?.currentEntryId);assertEquals("q1",rig.host.snapshot.currentEntryId)
        assertEquals(200,rig.host.clock.value.positionMs);assertTrue(rig.host.snapshot.isPlaying)
    }}
    @Test fun nextAndPreviousUseThePresentedQueueOccurrence() {
        withRig{rig->rig.incoming();rig.host.dispatch(DesktopCommand.NextTrack);rig.idle()
            rig.await("next after incoming"){rig.bridge.clockAnchor.value?.currentEntryId=="q2"}
            assertEquals("q2",rig.host.snapshot.currentEntryId)}
        withRig{rig->rig.incoming();rig.host.dispatch(DesktopCommand.PreviousTrack);rig.idle()
            rig.await("previous before incoming"){rig.bridge.clockAnchor.value?.currentEntryId=="q0"&&rig.host.clock.value.positionMs==0L}
            assertEquals("q0",rig.host.snapshot.currentEntryId)}
    }
    /** Owner, 10 December 2026: Previous goes back a song before 10 s in, and restarts the song from 10 s on. */
    @Test fun previousGoesBackBeforeTenSecondsAndRestartsTheSongFromTen() {
        withRig{rig->rig.incoming();rig.host.dispatch(DesktopCommand.SeekTo(9_000));rig.idle()
            rig.await("at 9 s"){rig.bridge.clockAnchor.value?.currentEntryId=="q1"&&rig.host.clock.value.positionMs>=9_000}
            rig.host.dispatch(DesktopCommand.PreviousTrack);rig.idle()
            rig.await("back a song"){rig.bridge.clockAnchor.value?.currentEntryId=="q0"}
            assertEquals("q0",rig.host.snapshot.currentEntryId)}
        withRig{rig->rig.incoming();rig.host.dispatch(DesktopCommand.SeekTo(PREVIOUS_RESTARTS_FROM_MS));rig.idle()
            rig.await("at 10 s"){rig.bridge.clockAnchor.value?.currentEntryId=="q1"&&rig.host.clock.value.positionMs>=PREVIOUS_RESTARTS_FROM_MS}
            rig.host.dispatch(DesktopCommand.PreviousTrack);rig.idle()
            rig.await("the same song from the start"){rig.bridge.clockAnchor.value?.currentEntryId=="q1"&&rig.host.clock.value.positionMs<PREVIOUS_RESTARTS_FROM_MS}
            assertEquals("q1",rig.host.snapshot.currentEntryId)}
    }
    @Test fun seekingAndChangingSpeedTargetIncomingWithoutReturningToTheOutgoingSong() {
        withRig{rig->rig.incoming();rig.host.dispatch(DesktopCommand.SeekTo(30000));rig.idle()
            rig.await("seek on incoming"){rig.bridge.clockAnchor.value?.currentEntryId=="q1"&&rig.host.clock.value.positionMs>=30000}
            assertEquals(30000,rig.sent.filterIsInstance<AudioCommand.SelectEntry>().last().positionMs)}
        withRig{rig->rig.incoming();rig.host.dispatch(DesktopCommand.SetPlaying(false));rig.idle()
            rig.host.dispatch(DesktopCommand.SetPlaybackSpeed(1.5f,expectedEntry="q1"));rig.idle()
            rig.await("incoming selected for speed"){rig.bridge.clockAnchor.value?.currentEntryId=="q1"}
            assertFalse(rig.host.snapshot.playWhenReady)
            assertTrue(rig.sent.filterIsInstance<AudioCommand.SetEntryRate>().any{it.entryId=="q1"&&it.rate==1.5f})
            assertEquals(200,rig.host.clock.value.positionMs)}
    }
    @Test fun removingEitherSideOfTheBlendKeepsThePresentedQueueMeaning() {
        withRig{rig->rig.incoming();rig.host.dispatch(DesktopCommand.RemoveQueueEntry("q0"));rig.idle()
            rig.await("outgoing removal"){rig.bridge.clockAnchor.value?.currentEntryId=="q1"}
            assertEquals("q1",rig.host.snapshot.currentEntryId)
            assertEquals(200,rig.host.clock.value.positionMs)}
        withRig{rig->rig.incoming();rig.host.dispatch(DesktopCommand.RemoveQueueEntry("q1"));rig.idle()
            rig.await("presented removal"){rig.bridge.clockAnchor.value?.currentEntryId=="q2"}
            assertEquals("q2",rig.host.snapshot.currentEntryId)}
    }
    @Test fun cachedLyricsAndSavedStateFollowIncomingOnceAcrossTheTailHandoff() {
        val directory=kotlin.io.path.createTempDirectory("riff-presented-lyrics-").toFile()
        try {
            com.musicglass.data.SqliteLibraryRepository(File(directory,"library")).use{store->
                val lyrics=SyncedLyricsRepository(store)
                FixtureTracks.all.take(3).forEachIndexed{index,song->
                    store.upsert(song.copy(sourcePath=File(directory,"fixture-$index.audio").absolutePath).record())
                    assertIs<LyricsLoadState.Loaded>(lyrics.accept(song,"[00:00.00]Words for song $index\n[00:05.00]Later words","lrc","Local test sidecar","sidecar-$index"))
                }
            }
            Rig(directory,true).use{rig->
                rig.incoming()
                rig.await("incoming cached lyrics"){rig.host.snapshot.lyricsTrackId==rig.queue[1].song.id&&rig.host.snapshot.lyricsState is LyricsLoadState.Loaded}
                assertEquals("Words for song 1",assertIs<LyricsLoadState.Loaded>(rig.host.snapshot.lyricsState).document.lines.first().text)
                val lookups=rig.host.savedLookups.get()
                var frame=24000L
                while(frame<111000){val target=minOf(frame+12000,111000);rig.await("queued handoff PCM"){rig.output.submitted.get()>=target};rig.output.presented.set(target);frame=target}
                rig.await("primary handoff"){rig.bridge.clockAnchor.value?.currentEntryId=="q1"};rig.idle()
                assertEquals("q1",rig.host.snapshot.currentEntryId)
                assertEquals(lookups,rig.host.savedLookups.get(),"The already-presented song was looked up again at primary handoff")
                assertEquals(rig.queue[1].song.id,rig.host.snapshot.lyricsTrackId)
                assertEquals(1,rig.sent.filterIsInstance<AudioCommand.LoadQueue>().size)
            }
        }finally{directory.deleteRecursively()}
    }

    @Test fun repeatOneRestoresItsCurrentOccurrenceWithoutBlendingASameIdSecondary() {
        val directory=kotlin.io.path.createTempDirectory("riff-presented-repeat-").toFile()
        try {
            Rig(directory,repeat=RepeatMode.One).use{rig->
                rig.host.dispatch(DesktopCommand.SetPlaying(true));rig.idle()
                rig.await("queued outgoing PCM"){rig.output.submitted.get()>=15424};rig.output.presented.set(14400);rig.await("further outgoing PCM"){rig.output.submitted.get()>=24000};rig.output.presented.set(24000)
                rig.await("outgoing presentation"){rig.host.clock.value.positionMs==rig.queue[0].song.durationMs-1800};rig.idle()
                assertFalse(rig.host.snapshot.presentation?.secondary==true)
                rig.host.dispatch(DesktopCommand.SetPlaying(false));rig.idle()
                val saved=checkNotNull(rig.host.sessionRepository?.load())
                assertEquals("q0",saved.getValue("current").jsonPrimitive.content)
                assertFalse(saved["presentedSecondary"]?.jsonPrimitive?.booleanOrNull==true)
            }
            Rig(directory).use{rig->
                assertEquals("q0",rig.host.snapshot.currentEntryId)
                assertFalse(rig.sent.filterIsInstance<AudioCommand.LoadQueue>().single().incomingPresented)
                rig.host.dispatch(DesktopCommand.SeekTo(30000));rig.idle()
                assertEquals(30000,rig.host.clock.value.positionMs);assertFalse(rig.host.snapshot.isPlaying)
            }
        }finally{directory.deleteRecursively()}
    }

}
