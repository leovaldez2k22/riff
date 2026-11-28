package com.musicglass.desktop

import kotlinx.coroutines.*
import org.junit.Test
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

internal class ReplayRig(val live:Boolean=false,val local:Boolean=false,val connected:()->Boolean={true},val fetch:suspend(String)->ReplayReply={id->ReplayReply(200,replayAnswer(replayScores(30 to .8),video=id).toString().toByteArray())}):AutoCloseable {
    val root=kotlin.io.path.createTempDirectory("riff-replay-host-").toFile()
    val asked=AtomicInteger();val cancelled=AtomicInteger()
    val source=ReplayPeaks(ReplayNextHttp{request->asked.incrementAndGet();val id=kotlinx.serialization.json.Json.parseToJsonElement(replayRequestText(request)).let{(it as kotlinx.serialization.json.JsonObject).getValue("videoId").toString().trim('"')}
        try{fetch(id)}catch(c:kotlinx.coroutines.CancellationException){cancelled.incrementAndGet();throw c} },connected)
    val song=EmptyDesktopTrack.copy(id=if(local)"local:42"else"youtube:Ab-_12345cd",title="Song",artist="Artist",scope="guest",durationMs=200000,isLive=live)
    val sent=CopyOnWriteArrayList<AudioCommand>()
    val bridge=DesktopAudioBridge(runtimeFactory={emit->DesktopAudioRuntime(emit,{TestPcmOutput()},TestDecoderFactory,analysisDirectory=java.io.File(root,"automix"))},onCommand={sent+=it})
    val host=DesktopHost(bridge,root,enableDataLayer=false,initialState=HostSnapshot(currentTrack=song,currentEntryId="one",queueEntries=listOf(QueueEntry("one",song))),
        describeSource={key,_->DurableAudioSource.Provider(key)},searchProvider={emptyList()},lyricsLookup=LocalOnlyTestLyricsLookup,replayPeaks=source)
    val context=DesktopHost::class.java.getDeclaredField("context").apply{isAccessible=true}.get(host) as HostContext
    init{idle()}
    fun idle(){host.awaitIdle().get(20,TimeUnit.SECONDS)}
    fun feed(position:Long,playing:Boolean=true,entry:String="one",track:SongItem=song){context.enqueue {
        context.mutableState.value=context.snapshot.copy(currentTrack=track,currentEntryId=entry,queueEntries=listOf(QueueEntry(entry,track)),isPlaying=playing,playWhenReady=playing,isBuffering=false,playbackPositionMs=position)
        context.moveClockToSnapshot()
    };idle()}
    fun await(predicate:()->Boolean){val end=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);while(!predicate()){check(System.nanoTime()<end){"Replay timeout: ${host.snapshot.replayPeak}"};Thread.sleep(5)};idle()}
    override fun close(){host.close();root.deleteRecursively()}
}
class ReplayPeakHostTest {
    @Test fun theLookupWaitsUntilTheSongHasPlayedFiveSecondsAndTicksDoNotRestartIt(){
        ReplayRig().use{r->
            r.feed(4000);Thread.sleep(120);assertEquals(0,r.asked.get());assertNull(r.host.snapshot.replayTarget())
            r.feed(6000,false);Thread.sleep(120);assertEquals(0,r.asked.get())
            r.feed(5000);r.await{r.host.snapshot.replayTarget()!=null};assertEquals(1,r.asked.get());assertEquals(60000L,r.host.snapshot.replayTarget()?.positionMs)
            for(i in 6..12)r.feed(i*1000L);assertEquals(1,r.asked.get())
            val stale=r.host.snapshot.replayTarget()!!
            r.feed(0,entry="two",track=r.song.copy(id="local:next"));r.await{r.host.snapshot.replayTarget()==null}
            val before=r.host.snapshot.playbackPositionMs;r.host.dispatch(DesktopCommand.JumpToReplayPeak(stale));r.idle();assertEquals(before,r.host.snapshot.playbackPositionMs)
        }
    }
    @Test fun localLiveAndOfflineNeverRequest(){for((live,local,online) in listOf(Triple(true,false,true),Triple(false,true,true),Triple(false,false,false)))ReplayRig(live,local,{online}).use {r->r.feed(8000);Thread.sleep(180);assertEquals(0,r.asked.get());assertNull(r.host.snapshot.replayTarget())}}
    @Test fun changingSongCancelsTheLookupWithoutCachingItsMissOrLeakingResults(){
        val entered=CountDownLatch(1)
        ReplayRig(fetch={entered.countDown();awaitCancellation()}).use {r->
            r.feed(5000);assertTrue(entered.await(10,TimeUnit.SECONDS))
            r.feed(0,entry="two",track=r.song.copy(id="local:next"));r.await{r.cancelled.get()==1}
            assertFalse(r.source.cached("Ab-_12345cd").second);assertNull(r.host.snapshot.replayTarget())
        }
    }
    @Test fun aCurrentJumpUsesTheExistingSeekCommandAndStaleOrUnknownJumpsDoNothing(){
        ReplayRig().use {r->r.feed(5000);r.await{r.host.snapshot.replayTarget()!=null};val target=r.host.snapshot.replayTarget()!!
            r.host.dispatch(DesktopCommand.JumpToReplayPeak(target.copy(entryId="old")));r.idle();assertTrue(r.sent.none{it is AudioCommand.Seek})
            r.host.dispatch(DesktopCommand.JumpToReplayPeak(target));r.idle();assertEquals(60000L,r.sent.filterIsInstance<AudioCommand.Seek>().single().positionMs)
        }
    }
    @Test fun knownPeakCanReturnWithoutARequestButIsNeverShownForLiveOrAnotherOccurrence(){
        ReplayRig().use {r->r.feed(5000);r.await{r.host.snapshot.replayTarget()!=null};r.feed(0,entry="two",track=r.song.copy(id="local:next"));r.await{r.host.snapshot.replayTarget()==null}
            r.feed(0,entry="three");r.await{r.host.snapshot.replayTarget()!=null};assertEquals(1,r.asked.get());assertEquals("three",r.host.snapshot.replayTarget()?.entryId)
            val target=r.host.snapshot.replayTarget()!!
            assertNull(r.host.snapshot.copy(currentTrack=r.song.copy(isLive=true)).replayTarget())
            assertNull(r.host.snapshot.copy(currentEntryId="stale").replayTarget())
            assertEquals(target,r.host.snapshot.replayTarget())
        }
    }
}
