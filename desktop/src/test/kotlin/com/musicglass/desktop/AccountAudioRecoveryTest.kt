package com.musicglass.desktop
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.*

class AccountAudioRecoveryTest {
 @get:Rule val temporary=TemporaryFolder()
 private suspend fun waitFor(condition:()->Boolean){withTimeout(20000){while(!condition())delay(10)}}
 private inner class Fixture(val directory:File=temporary.newFolder(),val vault:FakeMusicVault=FakeMusicVault(),val failures:Int=0,val refreshGate:CompletableDeferred<Unit>?=null,val delayedFault:Boolean=false,val signedOut:Boolean=false,val checkGate:CompletableDeferred<Unit>?=null,val refuseFromProbe:Int=Int.MAX_VALUE):AutoCloseable {
    lateinit var account:DesktopAccountRuntime
    val restoredRead=CompletableDeferred<Unit>()
    private val observedVault=object:MusicSessionVault by vault {
        override fun load(scope:String,kind:String):ByteArray? {val bytes=vault.load(scope,kind);if(kind=="music_active")restoredRead.complete(Unit);return bytes}
    }
    private val faultExecutor=java.util.concurrent.Executors.newSingleThreadScheduledExecutor{r->Thread(r,"FakeMusicExpiry").apply{isDaemon=true}}
    private val shortcut=AccountAudioShortcut(behind={});val publicOpens=AtomicInteger()
    val probes=AtomicInteger();val opens=AtomicInteger();val installs=java.util.concurrent.CopyOnWriteArrayList<AudioCommand.MusicSessionUpdate>()
    val bridge=DesktopAudioBridge(runtimeFactory={emit->
        val sessions=WorkerMusicSessions({ _, _ -> object:WorkerMusicSessions.AccountAudioClient{
            override fun open(id:String):CachedByteSource {if(opens.incrementAndGet()<=failures)throw MusicSessionRefused();return emptyAccountBytes()}
            override fun close(){}
        }},{owner,seq->val fault=AudioEvent.Fault(seq,0,"ACCOUNT_SESSION_EXPIRED","Reconnect",true,owner,seq)
            if(delayedFault)faultExecutor.schedule({emit(fault)},100,java.util.concurrent.TimeUnit.MILLISECONDS)else emit(fault)})
        DesktopAudioRuntime(emit,{TestPcmOutput()},PcmDecoderFactory{ticket->accountAudioTicket(ticket)?.let{if(signedOut)shortcut.open({sessions.open(it.first,it.second)}){publicOpens.incrementAndGet();emptyAccountBytes()}.close() else sessions.open(it.first,it.second).close()};TestDecoderFactory.open(FixtureTracks.all.first().id)},analysisDirectory=File(directory,"automix"),musicSessions=sessions)
    },onCommand={if(it is AudioCommand.MusicSessionUpdate)installs+=it})
    val host=DesktopHost(directory=directory,audioBridge=bridge,executor=java.util.concurrent.Executor{it.run()},audioExecutor=java.util.concurrent.Executors.newSingleThreadExecutor(),enableDataLayer=false,lyricsLookup=LocalOnlyTestLyricsLookup,searchProvider={emptyList()},accountRuntimeFactory={d,a,s->account=DesktopAccountRuntime(d,a,s,FakeMusicBrowser(),observedVault,MusicSessionProbe{val check=probes.incrementAndGet();checkGate?.await();if(check>1)refreshGate?.await();if(check>=refuseFromProbe)MusicProbeResult.Refused else MusicProbeResult.Accepted(fakeMusicProfile)},healthWait={});account})
    suspend fun signIn(){restoredRead.await();assertTrue(account.sessions.accept(fakeMusicSession("recovery-A")));waitFor{host.snapshot.accountState is AccountState.SignedIn}}
    val track get()=FixtureTracks.all.first().copy(id="fx000000001",sourcePath="youtube:fx000000001",scope=musicScopeFor("recovery-A"))
    override fun close(){try{host.close()}finally{faultExecutor.shutdownNow()}}
 }
 @Test fun expiryForAClearedQueueDoesNotConsumeTheNextOccurrencesRetry():Unit=runBlocking {
    Fixture(failures=1,delayedFault=true).use{f->
        f.signIn();f.host.awaitIdle().get(20,java.util.concurrent.TimeUnit.SECONDS)
        val installed=f.installs.last{it.session!=null};assertTrue(f.host.snapshot.queueEntries.isEmpty())
        val context=DesktopHost::class.java.getDeclaredField("context").apply{isAccessible=true}.get(f.host)
        // Deterministically model an old cancelled source reporting after Clear, before the next Play.
        context.javaClass.getDeclaredMethod("accountStreamExpired",AudioEvent.Fault::class.java).apply{isAccessible=true}
            .invoke(context,AudioEvent.Fault(1,0,"ACCOUNT_SESSION_EXPIRED","Reconnect",true,musicScopeFor("recovery-A"),installed.sequence))
        f.host.dispatch(DesktopCommand.PlayTrack(f.track));waitFor{f.opens.get()>=2&&f.host.snapshot.isPlaying};assertEquals(2,f.probes.get())
    }
 }
 @Test fun pauseWhileRefreshingRemainsAuthoritative():Unit=runBlocking {
    val gate=CompletableDeferred<Unit>()
    Fixture(failures=1,refreshGate=gate).use{f->f.signIn();f.host.dispatch(DesktopCommand.PlayTrack(f.track));waitFor{f.probes.get()==2}
        f.host.dispatch(DesktopCommand.SetPlaying(false));gate.complete(Unit);waitFor{f.opens.get()>=2&&!f.host.snapshot.busy};assertFalse(f.host.snapshot.isPlaying);assertFalse(f.host.snapshot.playWhenReady)
    }
 }
 @Test fun oneRefusalRechecksAndResumesTheSameOccurrence():Unit=runBlocking {
    Fixture(failures=1,delayedFault=true).use{f->f.signIn();f.host.dispatch(DesktopCommand.PlayTrack(f.track));waitFor{f.opens.get()>=2&&f.host.snapshot.isPlaying}
        assertEquals(2,f.probes.get());assertIs<AccountState.SignedIn>(f.host.accounts.state.value)
    }
 }
 @Test fun secondWorkerRefusalExpiresOnlyWhenTheProbeConfirmsIt():Unit=runBlocking {
    Fixture(failures=99,refuseFromProbe=3).use{f->f.signIn();f.host.dispatch(DesktopCommand.PlayTrack(f.track));waitFor{f.host.accounts.state.value is AccountState.Expired}
        assertEquals(3,f.probes.get());assertEquals(2,f.opens.get());assertFalse(f.host.snapshot.isPlaying);assertNull(f.account.sessions.lease())
        assertTrue(f.installs.last().session==null)
    }
 }
 /** Owner, 27 December 2026: YouTube ends the sign-in while a song opens; the song plays on, and so does the next one. */
 @Test fun aSongPlaysOnSignedOutWhenTheSignInHasEnded():Unit=runBlocking {
    Fixture(failures=99,delayedFault=true,refuseFromProbe=2,signedOut=true).use{f->f.signIn();f.host.dispatch(DesktopCommand.PlayTrack(f.track))
        waitFor{f.host.accounts.state.value is AccountState.Expired&&f.publicOpens.get()>0&&f.host.snapshot.isPlaying};assertEquals(1,f.opens.get())
        val before=f.publicOpens.get();f.host.dispatch(DesktopCommand.PlayTrack(f.track.copy(id="fx000000002",sourcePath="youtube:fx000000002")))
        waitFor{f.publicOpens.get()>before&&f.host.snapshot.isPlaying&&f.host.snapshot.currentTrack.id=="fx000000002"}
    }
 }
 /** 28 December 2026: songs from an artist's page are nobody's ("guest"); signed in, they open as the account's, and stay nobody's. */
 @Test fun aSongThatIsNobodysOpensAsTheSignedInAccounts():Unit=runBlocking {
    Fixture().use{f->f.signIn();f.host.dispatch(DesktopCommand.PlayTrack(f.track.copy(scope=com.musicglass.data.Scopes.GUEST)))
        waitFor{f.opens.get()>0&&f.host.snapshot.isPlaying}
        assertEquals(com.musicglass.data.Scopes.GUEST,f.host.snapshot.currentTrack.scope)
    }
 }
 /** ... and it plays on when YouTube ends the sign-in, as the account's own songs do. */
 @Test fun aSongThatIsNobodysPlaysOnWhenTheSignInHasEnded():Unit=runBlocking {
    Fixture(failures=99,delayedFault=true,refuseFromProbe=2,signedOut=true).use{f->f.signIn();f.host.dispatch(DesktopCommand.PlayTrack(f.track.copy(scope=com.musicglass.data.Scopes.GUEST)))
        waitFor{f.host.accounts.state.value is AccountState.Expired&&f.host.snapshot.isPlaying&&!f.host.snapshot.busy}
    }
 }
 /** 28 December 2026: Reconnect stopped the song, and Play then answered that no song was loaded. */
 @Test fun aSongPlaysOnWhenTheSamePersonSignsInAgain():Unit=runBlocking {
    for(playing in listOf(true,false))Fixture().use{f->f.signIn();f.host.dispatch(DesktopCommand.PlayTrack(f.track));waitFor{f.host.snapshot.isPlaying}
        if(!playing){f.host.dispatch(DesktopCommand.SetPlaying(false));waitFor{!f.host.snapshot.isPlaying}}
        val token=f.host.snapshot.accountToken;val opened=f.opens.get()
        assertTrue(f.account.sessions.accept(fakeMusicSession("recovery-A")));waitFor{f.host.snapshot.accountToken!=token&&f.installs.last().session!=null}
        repeat(3){f.host.awaitIdle().get(20,java.util.concurrent.TimeUnit.SECONDS);delay(100)}
        if(!playing){assertFalse(f.host.snapshot.isPlaying);f.host.dispatch(DesktopCommand.SetPlaying(true))}
        waitFor{f.host.snapshot.isPlaying&&f.opens.get()>opened&&!f.host.snapshot.busy}
        delay(300);assertTrue(f.host.snapshot.isPlaying,"goes on: ${f.host.snapshot.notificationMessage}")
        assertEquals("fx000000001",f.host.snapshot.currentTrack.id)
    }
 }
 /** The check at the start finds the sign-in ended: a song started meanwhile plays on, a queue at rest stays at rest. */
 @Test fun theStartChecksASignInThatHasEnded():Unit=runBlocking {
    for(playing in listOf(true,false)){
        val directory=temporary.newFolder();val vault=FakeMusicVault()
        Fixture(directory,vault,signedOut=true).use{f->f.signIn();f.host.dispatch(DesktopCommand.PlayTrack(f.track));waitFor{f.host.snapshot.isPlaying}
            f.host.dispatch(DesktopCommand.SetPlaying(false));f.host.awaitIdle().get(20,java.util.concurrent.TimeUnit.SECONDS)}
        val gate=CompletableDeferred<Unit>()
        Fixture(directory,vault,refuseFromProbe=1,checkGate=gate,signedOut=true).use{f->waitFor{f.host.accounts.state.value is AccountState.SignedIn&&f.probes.get()==1&&f.host.snapshot.queueEntries.size==1}
            if(playing){f.host.dispatch(DesktopCommand.SetPlaying(true));waitFor{f.host.snapshot.isPlaying};f.host.dispatch(DesktopCommand.SeekTo(20_000));waitFor{f.host.snapshot.isPlaying&&f.host.clock.value.positionMs>=20_000}}
            val before=f.publicOpens.get();gate.complete(Unit);waitFor{f.host.snapshot.accountState is AccountState.Expired}
            if(playing)waitFor{f.publicOpens.get()>before&&f.host.snapshot.isPlaying}
            else{f.host.awaitIdle().get(20,java.util.concurrent.TimeUnit.SECONDS);assertFalse(f.host.snapshot.isPlaying);assertFalse(f.host.snapshot.playWhenReady)}
            if(playing)assertTrue(f.host.clock.value.positionMs>=20_000,"where it was: ${f.host.clock.value}")
            assertEquals(listOf("fx000000001"),f.host.snapshot.queueEntries.map{it.song.id})
        }
    }
 }
 @Test fun accountQueueRestoresItsOpaqueScopeAndReinstallsSessionInNewWorker():Unit=runBlocking {
    val directory=temporary.newFolder();val vault=FakeMusicVault();val owner=musicScopeFor("recovery-A")
    Fixture(directory,vault).use{f->f.signIn();f.host.dispatch(DesktopCommand.PlayTrack(f.track));waitFor{f.host.snapshot.sourceDescriptors.values.any{it is DurableAudioSource.Provider&&it.scope==owner}}
        f.host.dispatch(DesktopCommand.SetPlaying(false));f.host.awaitIdle().get(20,java.util.concurrent.TimeUnit.SECONDS);assertTrue(f.installs.any{it.session!=null})
    }
    Fixture(directory,vault).use{f->waitFor{f.host.accounts.state.value is AccountState.SignedIn};f.host.dispatch(DesktopCommand.SetPlaying(true));waitFor{f.opens.get()>0}
        assertEquals(owner,f.host.snapshot.queueEntries.first().song.scope)
        assertTrue(f.host.snapshot.sourceDescriptors.values.any{it is DurableAudioSource.Provider&&it.scope==owner})
        assertTrue(f.installs.any{it.session!=null});f.account.sessions.signOut();assertNull(f.installs.last().session)
    }
 }
}
