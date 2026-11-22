package com.musicglass.desktop

import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.*

class RadioContinuationTest {
    /** Android RADIO_QUEUE_AUTO_LIMIT and its six-per-round batch (audited 23 November 2026). */
    @Test fun automaticRecommendationsAddSixAtATimeAndStopAtEightyEntries() {
        assertEquals(6, radioAutoAdditions(1)); assertEquals(6, radioAutoAdditions(74))
        assertEquals(3, radioAutoAdditions(77)); assertEquals(0, radioAutoAdditions(80)); assertEquals(0, radioAutoAdditions(5000))
    }
    @Test fun providerTailAppendsWithoutReloadOrChangingTheCurrentOccurrence()=runBlocking {
        val root=kotlin.io.path.createTempDirectory("radio-patch").toFile()
        val sent=CopyOnWriteArrayList<AudioCommand>()
        val bridge=DesktopAudioBridge(runtimeFactory={emit->DesktopAudioRuntime(emit,{TestPcmOutput()},PcmDecoderFactory{TestDecoderFactory.open(FixtureTracks.all.first().id)})},onCommand={sent+=it})
        val track=FixtureTracks.all.first().copy(id="youtube:abcdefghijk",sourcePath=null,title="Original",artist="Artist")
        val entry=QueueEntry("initial",track)
        try{DesktopHost(audioBridge=bridge,directory=root,initialState=HostSnapshot(currentTrack=track,currentEntryId=entry.queueId,queueEntries=listOf(entry)),enableDataLayer=false,describeSource={key,_->DurableAudioSource.Provider(key)},searchProvider={emptyList()},catalogGateway={DesktopCatalogPage(listOf(ProviderHomeCard("Another","Other",null,videoId="newvideo001"),ProviderHomeCard("Original (Official Audio)","Artist",null,videoId="newvideo002")),null)}).use{host->
            fun waitFor(condition:()->Boolean){val end=System.nanoTime()+20_000_000_000;while(!condition()){check(System.nanoTime()<end){"Timed out: ${host.snapshot.notificationMessage}"};Thread.sleep(10)}}
            host.dispatch(DesktopCommand.SetPlaying(true));waitFor{host.snapshot.queueEntries.size==2&&!host.snapshot.busy}
            assertEquals(entry.queueId,host.snapshot.currentEntryId)
            assertTrue(host.snapshot.playWhenReady)
            assertEquals(listOf("youtube:abcdefghijk","youtube:newvideo001"),host.snapshot.queueEntries.map{it.song.id})
            waitFor{sent.any{it is AudioCommand.PatchQueue}}
            assertEquals(1,sent.count{it is AudioCommand.LoadQueue})
        }}finally{bridge.close();root.deleteRecursively()}
    }
}
