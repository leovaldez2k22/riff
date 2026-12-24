package com.musicglass.desktop

import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import kotlin.test.*

/** R3.15: Play next on a queued song moves it, and Refresh suggestions replaces the autoplay tail. */
class QueueActionsHostTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()

    private fun song(n:String,title:String,artist:String="Artist")=FixtureTracks.cinnamonGirl.copy(id="youtube:$n",sourcePath=null,title=title,artist=artist)
    private fun card(n:String,title:String,artist:String="Artist")=ProviderHomeCard(title,artist,null,videoId=n)

    private fun host(directory:File,entries:List<QueueEntry>,
                     gateway:suspend (DesktopCommand.BrowseProvider)->DesktopCatalogPage={DesktopCatalogPage(emptyList(),null)}):Pair<DesktopHost,DesktopAudioBridge> {
        val bridge=DesktopAudioBridge(runtimeFactory={emit->DesktopAudioRuntime(emit,{TestPcmOutput()},PcmDecoderFactory{TestDecoderFactory.open(FixtureTracks.all.first().id)})})
        val host=DesktopHost(audioBridge=bridge,directory=directory,
            initialState=HostSnapshot(currentTrack=entries.first().song,currentEntryId=entries.first().queueId,queueEntries=entries),
            enableDataLayer=false,describeSource={key,_->DurableAudioSource.Provider(key)},searchProvider={emptyList()},catalogGateway=gateway)
        return host to bridge
    }

    private fun await(what:String,condition:()->Boolean) {
        val end=System.nanoTime()+20_000_000_000
        while(!condition()){check(System.nanoTime()<end){"Timed out: $what"};Thread.sleep(10)}
    }

    @Test fun addingAQueuedLaterSongMovesItAfterTheCurrentOneAndItIsNoLongerAutomatic() {
        val root=kotlin.io.path.createTempDirectory("queue-move-").toFile()
        val a=song("aaaaaaaaaaa","Alpha");val c=song("ccccccccccc","Charlie");val b=song("bbbbbbbbbbb","Bravo")
        val entries=listOf(QueueEntry("ea",a),QueueEntry("ec",c),QueueEntry("eb",b,automatic=true))
        val (host,bridge)=host(root,entries)
        try {
            host.awaitIdle().get(20,TimeUnit.SECONDS)
            host.dispatch(DesktopCommand.AddTrackToQueue(b))
            host.awaitIdle().get(20,TimeUnit.SECONDS)
            assertEquals(listOf("ea","eb","ec"),host.snapshot.queueEntries.map{it.queueId},"the queued song moved to play next")
            assertFalse(host.snapshot.queueEntries.first{it.queueId=="eb"}.automatic,"the user chose it now")
            assertEquals("Moved to play next",host.snapshot.notificationMessage)
            assertEquals("ea",host.snapshot.currentEntryId)
            host.dispatch(DesktopCommand.AddTrackToQueue(a))
            host.awaitIdle().get(20,TimeUnit.SECONDS)
            assertEquals("Already playing",host.snapshot.notificationMessage)
            assertEquals(listOf("ea","eb","ec"),host.snapshot.queueEntries.map{it.queueId},"nothing moves for the song playing")
        } finally { host.close();bridge.close();root.deleteRecursively() }
    }

    @Test fun aReplacedQueueComesBackWhereItWas() {
        hosts.create().use{host->
            host.awaitIdle().get(20,TimeUnit.SECONDS)
            host.dispatch(DesktopCommand.PlayCollection(listOf(song("aaaaaaaaaaa","Alpha"),song("bbbbbbbbbbb","Bravo"),song("ccccccccccc","Charlie")),1))
            host.dispatch(DesktopCommand.SeekTo(42_000));host.awaitIdle().get(20,TimeUnit.SECONDS)
            val mine=host.snapshot;val left=host.snapshot.replacedQueues
            host.dispatch(DesktopCommand.PlayTrack(song("ddddddddddd","Delta")));host.awaitIdle().get(20,TimeUnit.SECONDS)
            assertEquals(QUEUE_REPLACED,host.snapshot.notificationMessage);assertEquals(left+1,host.snapshot.replacedQueues)
            assertNotNull(noticeUndo(host.snapshot){host.dispatch(it);Unit}).invoke();host.awaitIdle().get(20,TimeUnit.SECONDS)
            assertEquals(mine.queueEntries,host.snapshot.queueEntries);assertEquals(mine.currentEntryId,host.snapshot.currentEntryId)
            assertTrue(host.snapshot.playbackPositionMs in 42_000..43_000);assertNull(noticeUndo(host.snapshot){})
            assertEquals(left,host.snapshot.replacedQueues)
        }
    }

    @Test fun aSongAndItsRadioAreNotAQueueToKeep() {
        hosts.create().use{host->
            host.awaitIdle().get(20,TimeUnit.SECONDS)
            host.dispatch(DesktopCommand.PlayTrack(song("aaaaaaaaaaa","Alpha")));host.dispatch(DesktopCommand.DismissNotification())
            val kept=host.snapshot.replacedQueues
            host.dispatch(DesktopCommand.PlayTrack(song("bbbbbbbbbbb","Bravo")));host.awaitIdle().get(20,TimeUnit.SECONDS)
            assertEquals(kept,host.snapshot.replacedQueues);assertTrue(host.snapshot.notificationMessage.let{it==null||it==NO_MORE_RECOMMENDATIONS},"nothing about a queue to keep: ${host.snapshot.notificationMessage}")
        }
    }

    @Test fun refreshRemovesTheAutoplayTailAndFetchesAFreshBatchFromTheCurrentSong() {
        val root=kotlin.io.path.createTempDirectory("queue-refresh-").toFile()
        val a=song("aaaaaaaaaaa","Alpha");val b=song("bbbbbbbbbbb","Bravo");val c=song("ccccccccccc","Charlie");val d=song("ddddddddddd","Delta")
        val entries=listOf(QueueEntry("ea",a),QueueEntry("eb",b,automatic=true),QueueEntry("ec",c),QueueEntry("ed",d,automatic=true))
        val asked=java.util.concurrent.CopyOnWriteArrayList<DesktopCommand.BrowseProvider>()
        val (host,bridge)=host(root,entries){command->
            asked+=command
            DesktopCatalogPage(listOf(card("bbbbbbbbbbb","Bravo"),card("eeeeeeeeeee","Echo"),card("fffffffffff","Foxtrot")),null)
        }
        try {
            host.awaitIdle().get(20,TimeUnit.SECONDS)
            host.dispatch(DesktopCommand.RefreshSuggestions)
            await("the fresh batch"){host.snapshot.queueEntries.size==4&&host.snapshot.queueEntries.none{it.song.id=="youtube:bbbbbbbbbbb"}}
            val queue=host.snapshot.queueEntries
            assertEquals(listOf("youtube:aaaaaaaaaaa","youtube:ccccccccccc","youtube:eeeeeeeeeee","youtube:fffffffffff"),queue.map{it.song.id})
            assertTrue(queue[2].automatic&&queue[3].automatic,"the new batch is automatic")
            assertFalse(queue[1].automatic,"the user's own entry stays where it was")
            assertEquals("aaaaaaaaaaa",asked.first().radioVideoId,"seeded by the song playing now")
        } finally { host.close();bridge.close();root.deleteRecursively() }
    }

    @Test fun refreshOnALiveSongDoesNothing() {
        val root=kotlin.io.path.createTempDirectory("queue-live-").toFile()
        val a=song("aaaaaaaaaaa","Live Show").copy(isLive=true);val b=song("bbbbbbbbbbb","Bravo")
        val calls=AtomicInteger()
        val (host,bridge)=host(root,listOf(QueueEntry("ea",a),QueueEntry("eb",b,automatic=true))){calls.incrementAndGet();DesktopCatalogPage(emptyList(),null)}
        try {
            host.awaitIdle().get(20,TimeUnit.SECONDS)
            host.dispatch(DesktopCommand.RefreshSuggestions)
            host.awaitIdle().get(20,TimeUnit.SECONDS)
            assertEquals(0,calls.get(),"no provider request for a live song")
            assertEquals(listOf("ea","eb"),host.snapshot.queueEntries.map{it.queueId})
        } finally { host.close();bridge.close();root.deleteRecursively() }
    }

    @Test fun aRefreshAnsweredAfterTheQueueChangedAddsNothing()=runBlocking {
        val root=kotlin.io.path.createTempDirectory("queue-late-").toFile()
        val a=song("aaaaaaaaaaa","Alpha");val b=song("bbbbbbbbbbb","Bravo");val c=song("ccccccccccc","Charlie")
        val gate=CompletableDeferred<Unit>()
        val entered=CompletableDeferred<Unit>()
        val (host,bridge)=host(root,listOf(QueueEntry("ea",a),QueueEntry("eb",b,automatic=true),QueueEntry("ec",c))){command->
            entered.complete(Unit);gate.await();DesktopCatalogPage(listOf(card("eeeeeeeeeee","Echo")),null)
        }
        try {
            host.awaitIdle().get(20,TimeUnit.SECONDS)
            host.dispatch(DesktopCommand.RefreshSuggestions)
            entered.await()
            await("the removed tail"){host.snapshot.queueEntries.size==2}
            host.dispatch(DesktopCommand.AddTrackToQueue(song("nnnnnnnnnnn","Newcomer")))
            await("the newcomer"){host.snapshot.queueEntries.size==3}
            gate.complete(Unit)
            Thread.sleep(200)
            host.awaitIdle().get(20,TimeUnit.SECONDS)
            assertTrue(host.snapshot.queueEntries.none{it.song.id=="youtube:eeeeeeeeeee"},"a late answer was dropped")
        } finally { host.close();bridge.close();root.deleteRecursively() }
    }

    @Test fun theAutomaticFlagSurvivesARestart() {
        val root=kotlin.io.path.createTempDirectory("queue-flag-").toFile()
        val a=song("aaaaaaaaaaa","Alpha");val b=song("bbbbbbbbbbb","Bravo")
        val (first,bridge)=host(root,listOf(QueueEntry("ea",a),QueueEntry("eb",b,automatic=true)))
        try { first.awaitIdle().get(20,TimeUnit.SECONDS) } finally { first.close();bridge.close() }
        try {
            hosts.create(directory=root).use{reopened->
                reopened.awaitIdle().get(20,TimeUnit.SECONDS)
                assertEquals(listOf(false,true),reopened.snapshot.queueEntries.map{it.automatic})
            }
        } finally { root.deleteRecursively() }
    }
}
