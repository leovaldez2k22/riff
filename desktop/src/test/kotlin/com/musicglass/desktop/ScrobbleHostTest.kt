package com.musicglass.desktop

import java.util.concurrent.TimeUnit
import org.junit.Test
import kotlin.test.*

class ScrobbleHostTest {
    @Test fun hostClockCountsOncePerCycleAndHistoryOffDoesNotAccumulate() {
        val root=kotlin.io.path.createTempDirectory("riff-scrobble-host-").toFile()
        val http=FakeScrobbleHttp{url,_->ScrobbleReply(200,if(url.endsWith("validate-token"))"{\"valid\":true,\"user_name\":\"Fixture\"}"else"{\"status\":\"ok\"}")}
        val bridge=DesktopAudioBridge(runtimeFactory={emit->DesktopAudioRuntime(emit,{TestPcmOutput()},TestDecoderFactory,analysisDirectory=java.io.File(root,"analysis"))})
        val song=EmptyDesktopTrack.copy(id="youtube:Ab-_12345cd",title="Fixture",artist="Fixture band",scope="guest",durationMs=40000)
        val host=DesktopHost(bridge,root,initialState=HostSnapshot(currentTrack=song,currentEntryId="one",queueEntries=listOf(QueueEntry("one",song))),describeSource={key,_->DurableAudioSource.Provider(key)},searchProvider={emptyList()},lyricsLookup=LocalOnlyTestLyricsLookup,scrobbleFactory={dir,db->DesktopScrobbling(dir,db,http,FakeScrobbleSecrets(),LastFmConfiguration(),{1800000000000L},{true})})
        val c=DesktopHost::class.java.getDeclaredField("context").apply{isAccessible=true}.get(host) as HostContext
        fun waitFor(test:()->Boolean){val end=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);while(!test()){check(System.nanoTime()<end){"Scrobble host timeout heard=${c.scrobbling?.engine?.meter?.heardMs} clock=${c.clock.value} play=${c.scrobbling?.engine?.meter?.play}"};Thread.sleep(5)}}
        var stamp=1000000000L
        fun feed(position:Long,cycle:Long=1,epoch:Long=1){stamp+=5000000000L;c.enqueue {
            val p=AudioPresentation("one",position,1f,cycle,cycle*1000)
            c.mutableState.value=c.snapshot.copy(isPlaying=true,playWhenReady=true,isBuffering=false,presentation=p)
            c.mutableClock.value=PlaybackClock(epoch,"one",position,stamp,playing=true,presentation=p)
        };host.awaitActor().get(15,TimeUnit.SECONDS);Thread.sleep(50)}
        try{host.awaitIdle().get(20,TimeUnit.SECONDS);waitFor{c.scrobbling!=null};val service=c.scrobbling!!
            // Stop the memory runtime: this test supplies deterministic clock anchors itself.
            bridge.close();host.awaitActor().get(15,TimeUnit.SECONDS)
            assertTrue(http.sent.isEmpty())
            host.dispatch(DesktopCommand.Scrobble(ScrobbleAction.ConnectListenBrainz("invented-fixture-token")))
            waitFor{host.snapshot.scrobbling.services.first().connected&&!host.snapshot.scrobbling.busy}
            assertEquals(1,http.sent.size);http.sent.clear()
            feed(0);waitFor{service.engine.meter.play!=null}
            for(i in 1..4){feed(i*5000L);waitFor{service.engine.meter.heardMs>=i*5000L}}
            waitFor{http.sent.size==1}
            feed(25000);Thread.sleep(60);assertEquals(1,http.sent.size)
            feed(0,2);waitFor{service.engine.meter.heardMs==0L}
            for(i in 1..4){feed(i*5000L,2);waitFor{service.engine.meter.heardMs>=i*5000L}}
            waitFor{http.sent.size==2}
            host.dispatch(DesktopCommand.SetHistoryPrivacy(c.snapshot.historyPrivacy.copy(saveHistory=false)));host.awaitIdle().get(15,TimeUnit.SECONDS);waitFor{!service.state.value.historyOn}
            feed(0,3);feed(20000,3,2);Thread.sleep(100);assertNull(service.engine.meter.play);assertEquals(2,http.sent.size)
        }finally{host.close();root.deleteRecursively()}
    }
}
