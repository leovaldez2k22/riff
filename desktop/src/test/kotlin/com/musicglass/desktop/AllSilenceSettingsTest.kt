package com.musicglass.desktop

import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.*

class AllSilenceSettingsTest {
    @Test fun actualPlaybackControlStartsOffAndDispatchesItsDurablePreference() =
        checkPlaybackSilenceSetting(
            2,
            listOf(DesktopCommand.SetSkipEndSilence(true), DesktopCommand.SetSkipAllSilence(true)),
            File("../artifacts/desktop/r2-29-silence/settings-on.png"),
        ) { state, command ->
            if (command is DesktopCommand.SetSkipEndSilence) state.copy(skipEndSilence = command.enabled)
            else state.copy(skipAllSilence = assertIs<DesktopCommand.SetSkipAllSilence>(command).enabled)
        }

    @Test fun hostToggleIsOneCommandWithoutLoadingOrMovingTheQueue(){
        val root=kotlin.io.path.createTempDirectory("riff-silence-host-").toFile()
        val sent=java.util.concurrent.CopyOnWriteArrayList<AudioCommand>()
        val bridge=DesktopAudioBridge(runtimeFactory={emit->DesktopAudioRuntime(emit,{TestPcmOutput()},TestDecoderFactory,analysisDirectory=File(root,"analysis"),routeMonitorFactory=IdleTestOutputMonitor)},onCommand={sent+=it})
        val entries=FixtureTracks.all.take(2).mapIndexed{i,song->QueueEntry("entry-$i",song)}
        try{DesktopHost(bridge,root,initialState=HostSnapshot(queueEntries=entries,currentEntryId=entries[0].queueId,currentTrack=entries[0].song,playbackPositionMs=1234),
            describeSource={key,_->DurableAudioSource.Provider(key)},enableDataLayer=false,searchProvider={emptyList()}).use{host->
            host.awaitIdle().get(20,TimeUnit.SECONDS);val before=host.snapshot;sent.clear()
            host.dispatch(DesktopCommand.SetSkipAllSilence(true));host.awaitIdle().get(20,TimeUnit.SECONDS)
            assertEquals(1,sent.size);assertTrue(assertIs<AudioCommand.SetSkipAllSilence>(sent.single()).enabled)
            assertEquals(before.queueEntries,host.snapshot.queueEntries);assertEquals(before.queueRevision,host.snapshot.queueRevision)
            assertEquals(before.playbackPositionMs,host.snapshot.playbackPositionMs);assertEquals(before.playWhenReady,host.snapshot.playWhenReady)
            assertTrue(host.snapshot.skipAllSilence)
        }}finally{root.deleteRecursively()}
    }
}
