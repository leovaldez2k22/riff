package com.musicglass.desktop

import com.musicglass.data.*
import org.junit.Test
import org.junit.Rule
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/** Remaining Android NeverPlayTest UI/gateway cases, plus desktop engine projection invariants. */
class NeverPlayTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()
    private val song=NeverPlayEntry("Ab-_12345cd",false,"A song")
    private val artist=NeverPlayEntry("UCabcdefghijklmnopqrstuv",true,"An artist")
    private fun track(id:String=song.key,artistId:String?=null)=FixtureTracks.all.first().copy(id="youtube:$id",title=id,sourcePath=null,scope="guest",artistId=artistId)
    private fun DesktopHost.idle(){awaitIdle().get(30,TimeUnit.SECONDS)}
    private fun context(host:DesktopHost)=DesktopHost::class.java.getDeclaredField("context").apply{isAccessible=true}.get(host) as HostContext
    @Test fun blockingTheSongPlayingSkipsItAndTheLastOnePauses(){
        val host=hosts.create(enableDataLayer=true,decoder=PcmDecoderFactory{TestDecoderFactory.open(FixtureTracks.all.first().id)});host.idle()
        val a=track();val b=track("zzzzzzzzzzz",artist.key)
        host.dispatch(DesktopCommand.PlayCollection(listOf(a,b)));host.idle()
        val token=host.accounts.token.value
        host.dispatch(DesktopCommand.SetNeverPlay(song,true,token));host.idle()
        assertEquals(b.id,host.snapshot.currentTrack.id)
        assertFalse(context(host).engineView.entryIds.contains(host.snapshot.queueEntries.first().queueId),"blocked current and prepared-next occurrence must leave the worker queue")
        val bId=host.snapshot.currentEntryId
        host.dispatch(DesktopCommand.SetNeverPlay(song,false,token));host.idle();assertEquals(bId,host.snapshot.currentEntryId)
        host.dispatch(DesktopCommand.SetNeverPlay(artist,true,token));host.idle()
        assertFalse(host.snapshot.playWhenReady);assertTrue(host.snapshot.notificationMessage!!.contains("blocked"));assertEquals(2,host.snapshot.queueEntries.size)
    }
    @Test fun thePlayerMenuOffersTheSongAndAKnownArtistOnly(){
        val token=AccountToken("guest",0,"fake");val commands=mutableListOf<DesktopCommand>()
        assertEquals(listOf(song.key,artist.key),neverPlayEntries(track(artistId=artist.key)).map{it.key})
        assertEquals(listOf(song.key),neverPlayEntries(track()).map{it.key})
        assertTrue(neverPlayEntries(track().copy(id="local:42")).isEmpty());assertTrue(neverPlayEntries(track().copy(isLive=true)).isEmpty())
        val actions=neverPlayActions(track(),emptyList(),token,commands::add)
        assertEquals("Never play this song",actions.single().label);actions.single().run()
        assertTrue(assertIs<DesktopCommand.SetNeverPlay>(commands.single()).blocked)
        assertEquals("Play this song again",neverPlayActions(track(),listOf(song),token,{}).single().label)
        assertTrue(neverPlayActions(track(),emptyList(),null,{}).isEmpty())
    }
    @Test fun plannerSkipsNextAndStopsAtFiftyWithoutRemovingVisibleOccurrences(){
        val entries=(listOf(track("aaaaaaaaaaa"))+List(50){track()}+track("zzzzzzzzzzz")).mapIndexed{i,t->QueueEntry("e$i",t)}
        val plan=neverPlayQueue(entries,"e0",listOf(song),null)
        assertEquals(listOf("e0"),plan.entries.map{it.queueId});assertTrue(plan.stopReason!!.contains("50"));assertEquals(52,entries.size)
        val short=neverPlayQueue(entries.take(3)+entries.last(),"e0",listOf(song),null)
        assertEquals(listOf("e0","e51"),short.entries.map{it.queueId})
        val all=neverPlayQueue(entries.subList(1,4),"e1",listOf(song),null)
        assertTrue(all.entries.isEmpty());assertNull(all.current);assertTrue(all.stopReason!!.contains("blocked"))
        val once=neverPlayQueue(entries.subList(1,4),"e1",listOf(song),"e1");assertEquals(listOf("e1"),once.entries.map{it.queueId})
    }
    @Test fun manualNextHasTheSameFiftyLimitAndDirectPlayOverridesOnlyOneOccurrence(){
        val host=hosts.create(enableDataLayer=true,decoder=PcmDecoderFactory{TestDecoderFactory.open(FixtureTracks.all.first().id)});host.idle();val token=host.accounts.token.value
        host.dispatch(DesktopCommand.SetNeverPlay(song,true,token));host.idle()
        host.dispatch(DesktopCommand.PlayCollection(listOf(track("aaaaaaaaaaa"))+List(50){track()}+track("zzzzzzzzzzz")));host.idle()
        val start=host.snapshot.currentEntryId
        host.dispatch(DesktopCommand.NextTrack);host.idle();assertEquals(start,host.snapshot.currentEntryId);assertFalse(host.snapshot.playWhenReady);assertTrue(host.snapshot.notificationMessage!!.contains("50"))
        val occurrence=host.snapshot.queueEntries[1]
        host.dispatch(DesktopCommand.PlayQueueEntry(occurrence.queueId,host.snapshot.queueRevision));host.idle()
        host.snapshot.let{s->val state="current=${s.currentEntryId==occurrence.queueId} playing=${s.isPlaying} playWhenReady=${s.playWhenReady} message=${s.notificationMessage}"
            assertEquals(occurrence.queueId,s.currentEntryId,state);assertEquals(occurrence.queueId,s.neverPlayOverride,state)}
        assertTrue(occurrence.queueId in context(host).engineView.entryIds)
        host.dispatch(DesktopCommand.NextTrack);host.idle()
        assertEquals("youtube:zzzzzzzzzzz",host.snapshot.currentTrack.id);assertNull(host.snapshot.neverPlayOverride)
        assertTrue(context(host).engineView.entryIds.none{it==occurrence.queueId})
    }
    @Test fun artistRadioFilteringRequiresStableIdAndAccountSwitchLoadsOnlyThatOwner()=runBlocking{
        val host=hosts.create(enableDataLayer=true,decoder=PcmDecoderFactory{TestDecoderFactory.open(FixtureTracks.all.first().id)});host.idle();val old=host.accounts.token.value
        host.dispatch(DesktopCommand.SetNeverPlay(song,true,old));host.idle()
        val cards=listOf(ProviderHomeCard("A","Same name",null,videoId=song.key),ProviderHomeCard("B","Same name",null,videoId="zzzzzzzzzzz",artistId=artist.key),ProviderHomeCard("C","Same name",null,videoId="ccccccccccc"))
        assertEquals(listOf("youtube:ccccccccccc"),radioCandidates(cards,emptyList(),listOf(song,artist)).map{it.id})
        host.accounts.transitionVerified(artist.key);host.dispatch(DesktopCommand.RefreshDiagnostics);host.idle()
        assertEquals(host.accounts.token.value.scope,host.snapshot.neverPlayScope);assertTrue(host.snapshot.neverPlayEntries.isEmpty())
        host.dispatch(DesktopCommand.SetNeverPlay(artist,true,host.accounts.token.value));host.idle();assertEquals(listOf(artist.key),host.snapshot.neverPlayEntries.map{it.key})
        host.dispatch(DesktopCommand.SetNeverPlay(song,false,old));host.idle();assertTrue(host.snapshot.notificationMessage!!.contains("account changed"))
        host.accounts.signOut();host.dispatch(DesktopCommand.RefreshDiagnostics);host.idle();assertEquals(listOf(song.key),host.snapshot.neverPlayEntries.map{it.key})
    }
    @Test fun selectionBlocksUniqueSupportedSongsInOneDatabaseRevision(){
        val host=hosts.create(enableDataLayer=true,decoder=PcmDecoderFactory{TestDecoderFactory.open(FixtureTracks.all.first().id)});host.idle();val ctx=context(host);val before=ctx.library!!.store.revisions.value
        val song=track();host.dispatch(DesktopCommand.NeverPlaySelection(listOf(song,song,song.copy(isLive=true),song.copy(id="local:42"),song.copy(id="youtube:short",artistId=artist.key)),host.accounts.token.value));host.idle()
        assertEquals(1,host.snapshot.neverPlayEntries.size);assertEquals(before+1,ctx.library!!.store.revisions.value)
        assertTrue(host.snapshot.notificationMessage!!.contains("3 unsupported"));assertTrue(host.snapshot.notificationMessage!!.contains("1 repeated"))
    }
    @Test fun cachedMetadataCannotEraseKnownChannelOrLiveMenuExclusion(){
        val host=hosts.create(enableDataLayer=true,decoder=PcmDecoderFactory{TestDecoderFactory.open(FixtureTracks.all.first().id)});host.idle();val ctx=context(host)
        val live=track(artistId=artist.key).copy(isLive=true)
        ctx.library!!.store.upsert(live.record().copy(artistId=null))
        assertTrue(ctx.library!!.store.get("guest",live.id)!!.artistId!!.startsWith("local-artist:"))
        host.dispatch(DesktopCommand.PlayTrack(live));host.idle()
        val actual=host.snapshot.currentTrack;assertEquals(artist.key,actual.artistId);assertTrue(actual.isLive);assertTrue(neverPlayEntries(actual).isEmpty())
        assertEquals(0L,ctx.library!!.artwork.networkFetches.get())
    }
    private fun shortDecoder()=PcmDecoderFactory{object:PcmDecoder{
        override val durationMs=300L;private var at=0L
        override fun read(target:FloatArray,frames:Int):Int{val n=minOf(frames.toLong(),durationMs*48-at).coerceAtLeast(0).toInt();target.fill(0f,0,n*2);at+=n;return n}
        override fun seek(frame:Long):Long{at=frame;return frame};override fun close(){}
    }}
    private fun await(host:DesktopHost,condition:()->Boolean){val until=System.nanoTime()+15_000_000_000;while(!condition()){check(System.nanoTime()<until){"Never play boundary did not settle: ${host.snapshot.currentTrack.id}, ${host.snapshot.notificationMessage}"};Thread.sleep(5)};host.idle()}
    @Test fun automaticBoundarySkipsBlockedDeckAndFiftyBlockedTailPausesWithReason(){
        val host=hosts.create(enableDataLayer=true,decoder=shortDecoder());host.idle();val token=host.accounts.token.value
        host.dispatch(DesktopCommand.SetNeverPlay(song,true,token));host.idle()
        host.dispatch(DesktopCommand.PlayCollection(listOf(track("aaaaaaaaaaa"),track(),track("zzzzzzzzzzz"))))
        await(host){host.snapshot.currentTrack.id=="youtube:zzzzzzzzzzz"&&!host.snapshot.playWhenReady&&!host.snapshot.busy}
        val blockedId=host.snapshot.queueEntries[1].queueId
        assertFalse(blockedId in context(host).engineView.entryIds);assertEquals(3,host.snapshot.queueEntries.size)
        host.dispatch(DesktopCommand.PlayCollection(listOf(track("aaaaaaaaaaa"))+List(50){track()}+track("zzzzzzzzzzz")))
        await(host){!host.snapshot.playWhenReady&&!host.snapshot.busy&&host.snapshot.notificationMessage?.contains("50")==true}
        assertEquals("youtube:aaaaaaaaaaa",host.snapshot.currentTrack.id);assertEquals(52,host.snapshot.queueEntries.size)
    }
    @Test fun directBlockedSongDoesNotLoopUnderRepeatOneOrRepeatAll(){
        for(mode in listOf(RepeatMode.One,RepeatMode.All)){
            val host=hosts.create(enableDataLayer=true,decoder=shortDecoder());host.idle();val token=host.accounts.token.value
            host.dispatch(DesktopCommand.SetNeverPlay(song,true,token));host.idle()
            repeat(3){if(host.snapshot.repeatMode!=mode){host.dispatch(DesktopCommand.ToggleRepeat);host.idle()}}
            host.dispatch(DesktopCommand.PlayCollection(listOf(track())))
            await(host){!host.snapshot.playWhenReady&&!host.snapshot.busy&&host.snapshot.notificationMessage?.let{it.contains("finished")||it.contains("blocked")}==true}
            assertNull(host.snapshot.neverPlayOverride);assertFalse(host.snapshot.isPlaying);assertEquals(mode,host.snapshot.repeatMode)
        }
    }

}
