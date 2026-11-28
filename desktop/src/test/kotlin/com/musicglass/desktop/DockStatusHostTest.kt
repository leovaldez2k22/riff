package com.musicglass.desktop

import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import org.junit.Test
import kotlin.test.*

/** R3.19: the host keeps a lasting playback failure for the dock until playback starts again. */
class DockStatusHostTest {
    private fun await(what:String,condition:()->Boolean) {
        val end=System.nanoTime()+20_000_000_000
        while(!condition()){check(System.nanoTime()<end){"Timed out: $what"};Thread.sleep(10)}
    }

    @Test fun aFaultThatStopsPlaybackShowsInTheDockAndPlayClearsIt() {
        val root=kotlin.io.path.createTempDirectory("dock-status-").toFile()
        var emit:(AudioEvent)->Unit={}
        val bridge=DesktopAudioBridge(runtimeFactory={sink->emit=sink;DesktopAudioRuntime(sink,{TestPcmOutput()},TestDecoderFactory)})
        val track=FixtureTracks.all.first().copy(id="youtube:abcdefghijk",sourcePath=null)
        val entries=listOf(QueueEntry("e",track))
        val host=DesktopHost(audioBridge=bridge,directory=root,executor=Executor{it.run()},audioExecutor=Executor{it.run()},
            initialState=HostSnapshot(currentTrack=track,currentEntryId="e",queueEntries=entries),enableDataLayer=false,
            describeSource={key,_->DurableAudioSource.Provider(key)},searchProvider={emptyList()},catalogGateway={DesktopCatalogPage(emptyList(),null)})
        try {
            host.awaitIdle().get(20,TimeUnit.SECONDS)
            emit(AudioEvent.Fault(1,0,"DECODE_FAILED","Audio could not be decoded",true))
            await("the failure"){host.snapshot.playbackFailure!=null}
            assertEquals("Audio could not be decoded",host.snapshot.playbackFailure)
            assertFalse(host.snapshot.playWhenReady)
            host.dispatch(DesktopCommand.SetPlaying(true))
            await("Play to clear it"){host.snapshot.playbackFailure==null}
        } finally {host.close();bridge.close();root.deleteRecursively()}
    }
}
