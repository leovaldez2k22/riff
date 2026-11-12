package com.musicglass.desktop

import com.musicglass.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.*

class SelectionHostTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()
    private fun song(id:String)=FixtureTracks.all.first().copy(id="youtube:$id",title=id,sourcePath=null,scope="guest")
    @Test fun batchPlayNextKeepsManualRunCurrentAndRestWithOneRevision(){
        val host=hosts.create();host.awaitIdle().get(20,TimeUnit.SECONDS)
        val manual=song("manual00001");host.dispatch(DesktopCommand.AddTrackToQueue(manual));host.awaitIdle().get(20,TimeUnit.SECONDS)
        val before=host.snapshot;val token=host.accounts.token.value
        val picks=listOf(song("songBBBBBBB"),song("songDDDDDDD"),song("songCCCCCCC"),song("songBBBBBBB"),before.queueEntries.first().song)
        host.dispatch(DesktopCommand.QueueSelection(picks,true,token));host.awaitIdle().get(20,TimeUnit.SECONDS)
        val after=host.snapshot
        assertEquals(before.queueRevision+1,after.queueRevision);assertEquals(before.currentEntryId,after.currentEntryId);assertEquals(before.playbackPositionMs,after.playbackPositionMs);assertEquals(before.playWhenReady,after.playWhenReady)
        val manualIndex=after.queueEntries.indexOfFirst{it.song.id==manual.id}
        assertEquals(listOf("youtube:songBBBBBBB","youtube:songDDDDDDD","youtube:songCCCCCCC"),after.queueEntries.drop(manualIndex+1).take(3).map{it.song.id})
        assertEquals(before.queueEntries.map{it.queueId},after.queueEntries.filter{it.queueId in before.queueEntries.map{e->e.queueId}}.map{it.queueId})
        assertTrue(after.notificationMessage!!.contains("2 skipped"))
        val revision=after.queueRevision;host.dispatch(DesktopCommand.QueueSelection(picks,true,token));host.awaitIdle().get(20,TimeUnit.SECONDS);assertEquals(revision,host.snapshot.queueRevision)
    }
    @Test fun addToQueueAppendsOccurrencesAndStaleAccountsCannotAct(){
        val host=hosts.create();host.awaitIdle().get(20,TimeUnit.SECONDS);val before=host.snapshot;val token=host.accounts.token.value
        val b=song("songBBBBBBB");host.dispatch(DesktopCommand.QueueSelection(listOf(b,b),false,token));host.awaitIdle().get(20,TimeUnit.SECONDS)
        assertEquals(listOf(b.id,b.id),host.snapshot.queueEntries.takeLast(2).map{it.song.id});assertEquals(before.queueEntries,host.snapshot.queueEntries.take(before.queueEntries.size))
        val revision=host.snapshot.queueRevision
        runBlocking{host.accounts.signOut()}
        host.dispatch(DesktopCommand.QueueSelection(listOf(b),true,token));host.dispatch(DesktopCommand.DownloadSelection(listOf(b),token));host.dispatch(DesktopCommand.AddSelectionToPlaylist("absent",listOf(b),token));host.awaitIdle().get(20,TimeUnit.SECONDS)
        assertEquals(revision,host.snapshot.queueRevision);assertTrue(host.snapshot.notificationMessage!!.contains("account changed"))
    }
    @Test fun localPlaylistBatchUsesAllDestinationRowsAndReportsDuplicates(){
        val host=hosts.create(enableDataLayer=true);host.awaitIdle().get(20,TimeUnit.SECONDS)
        val context=DesktopHost::class.java.getDeclaredField("context").apply{isAccessible=true}.get(host) as HostContext
        val lists=context.library!!.playlists;val id=lists.create("local","Selection destination")
        lists.add("local",id,song("songAAAAAAA").record())
        host.dispatch(DesktopCommand.AddSelectionToPlaylist(id,listOf(song("songBBBBBBB"),song("songAAAAAAA"),song("songBBBBBBB"),song("songCCCCCCC")),host.accounts.token.value));host.awaitIdle().get(20,TimeUnit.SECONDS)
        assertEquals(listOf("youtube:songAAAAAAA","youtube:songBBBBBBB","youtube:songCCCCCCC"),lists.entries("local",id).map{it.track.id})
        assertTrue(host.snapshot.notificationMessage!!.contains("2 already there or repeated"))
    }
    @Test fun batchDownloadsUseFakesAndReportExistingUnsupportedAndRepeatedRows(){
        val host=hosts.create(enableDataLayer=true);host.awaitIdle().get(20,TimeUnit.SECONDS)
        val context=DesktopHost::class.java.getDeclaredField("context").apply{isAccessible=true}.get(host) as HostContext
        context.downloads!!.close()
        val manager=DesktopDownloads(context.library!!.store,File(context.directory,"selection-test-downloads"),{throw java.io.IOException("fixture offline")},verify={})
        context.downloads=manager
        val b=song("songBBBBBBB")
        host.dispatch(DesktopCommand.DownloadSelection(listOf(b,b,b.copy(isLive=true),b.copy(id="local-file",sourcePath="C:/not-a-source")),host.accounts.token.value));host.awaitIdle().get(20,TimeUnit.SECONDS)
        assertEquals(1,manager.repository.list().size);assertTrue(host.snapshot.notificationMessage!!.contains("1 download requests added"));assertTrue(host.snapshot.notificationMessage!!.contains("3 already present"))
    }
}
