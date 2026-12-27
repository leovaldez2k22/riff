package com.musicglass.desktop
import java.io.*
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import kotlin.test.*

internal fun emptyAccountBytes()=object:CachedByteSource(0){override fun readAt(position:Long,target:ByteArray,offset:Int,count:Int)=-1;override fun length()=0L;override fun close(){}}
/** Explicit child fixture: no native runtime, window or device. Exercises the real binary private pipe and store. */
internal object AccountAudioPipeFixture {
 @JvmStatic fun main(args:Array<String>){
    val input=DataInputStream(BufferedInputStream(System.`in`));val output=DataOutputStream(BufferedOutputStream(System.out))
    WorkerMusicSessions({secret, rotate ->
        val marker=secret.cookie.substringAfter('=').substringBefore(';')
        check(!ProcessHandle.current().info().commandLine().orElse("").contains(marker))
        check(System.getenv().values.none{it.contains(marker)})
        object : WorkerMusicSessions.AccountAudioClient {
            override fun open(id: String): CachedByteSource {
                rotate(MusicCookieRotation(mapOf("SIDCC" to "pipe-test-value")))
                return emptyAccountBytes()
            }
            override fun close() = Unit
        }
    }, rotated = { AudioIpcTransport.writeEvent(output, it) }).use{sessions->while(true){val cmd=try{AudioIpcTransport.readCommand(input)}catch(_:EOFException){break}
        val okay=runCatching{when(cmd){is AudioCommand.MusicSessionUpdate->sessions.update(cmd);is AudioCommand.ProbeMedia->{val (owner,id)=checkNotNull(accountAudioTicket(cmd.source));sessions.open(owner,id).close()};else->Unit}}.isSuccess
        AudioIpcTransport.writeResult(output,AudioResult(cmd.requestId,okay,0));if(cmd is AudioCommand.Shutdown)break
    }}
 }
}
class AccountAudioTest {
 @Test fun changingPreparedTicketCannotKeepAnOldPrivateDecoderAfterWipe(){
    val sessions=WorkerMusicSessions({ _, _ -> object:WorkerMusicSessions.AccountAudioClient{override fun open(id:String)=emptyAccountBytes();override fun close(){}}})
    DesktopAudioRuntime({},{TestPcmOutput()},PcmDecoderFactory{TestDecoderFactory.open(FixtureTracks.all.first().id)},musicSessions=sessions).use{runtime->
        assertTrue(runtime.execute(AudioCommand.MusicSessionUpdate(1,1,fakeMusicSession("A"))).success)
        assertTrue(runtime.execute(AudioCommand.PrepareSource(2,"entry","riff-music:${musicScopeFor("A")}:fx000000001",0)).success)
        assertTrue(runtime.execute(AudioCommand.LoadQueue(3,listOf("entry"))).success)
        // Replacing its prepared ticket does not replace an already-open primary decoder.
        assertTrue(runtime.execute(AudioCommand.PrepareSource(4,"entry","public-ticket",0)).success)
        assertTrue(runtime.execute(AudioCommand.MusicSessionUpdate(5,2,null)).success)
        val info=kotlinx.serialization.json.Json.parseToJsonElement(runtime.execute(AudioCommand.QueryDiagnostics(6)).details!!).jsonObject
        assertEquals("none",info.getValue("primarySourceKind").jsonPrimitive.content)
    }
 }
 @Test fun aFollowingFaultCannotConflateAwayTheExpiryReport():Unit=runBlocking {
    lateinit var report:(AudioEvent)->Unit
    DesktopAudioBridge(runtimeFactory={emit->report=emit;DesktopAudioRuntime(emit,{TestPcmOutput()},TestDecoderFactory)}).use{bridge->
        bridge.sendCommand(AudioCommand.Handshake(1,AudioProtocol.BUILD_ID,0))
        val received=async(start=CoroutineStart.UNDISPATCHED){withTimeout(5000){bridge.faultEvents.filterNotNull().take(2).toList()}}
        val expired=AudioEvent.Fault(1,0,"ACCOUNT_SESSION_EXPIRED","Reconnect",true,musicScopeFor("A"),2)
        val later=AudioEvent.Fault(2,0,"ACCOUNT_SESSION_EXPIRED","Reconnect",true)
        report(expired);report(later);assertEquals(listOf(expired,later),received.await())
    }
 }
 @Test fun durableAccountSourcesValidateAndContainOnlyOpaqueIdentity(){
    val owner=musicScopeFor("fixture-A");val original=DurableAudioSource.Provider("youtube:fx000000001",owner)
    assertEquals(original,sourceFromJson(original.toJson()));assertEquals("$owner|youtube:fx000000001",original.storageKey())
    for(scope in listOf("../private","local","guest","https://invalid"))assertFailsWith<IllegalArgumentException>{sourceFromJson(buildJsonObject{put("version",1);put("kind","provider");put("key","youtube:fx000000001");put("scope",scope)})}
 }
 @Test fun realPrivatePipeTransfersRotationWithoutCredentialsInArgsOrEnvironment(): Unit = runBlocking {
    val marker="pipe-only-fake-"+java.util.UUID.randomUUID();val secret=fakeMusicSession("pipe-A",marker);val owner=musicScopeFor(secret.syncId)
    var launches=0
    DesktopAudioBridge(workerClassPath=File(checkNotNull(System.getProperty("riff.test.runtime.classpath.file"))).readText(),workerMainClass=AccountAudioPipeFixture::class.java.name,workerNativeDirectory={null},inspectLaunch={builder->
        launches++;assertTrue(builder.command().none{it.contains(marker)});assertTrue(builder.environment().values.none{it.contains(marker)})
    }).use{bridge->
        fun probe()=bridge.sendCommand(AudioCommand.ProbeMedia(bridge.nextId(),"riff-music:$owner:fx000000001"),15).success
        assertTrue(bridge.sendCommand(AudioCommand.MusicSessionUpdate(bridge.nextId(),1,secret),15).success)
        val received = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(5000) { bridge.cookieRotations.first() }
        }
        assertTrue(probe())
        val envelope = received.await()
        assertEquals(bridge.connectionGeneration, envelope.connection)
        assertEquals(owner, envelope.event.accountScope)
        assertEquals(1L, envelope.event.sessionSequence)
        assertEquals(mapOf("SIDCC" to "pipe-test-value"), envelope.event.rotation.values)
        assertTrue(bridge.sendCommand(AudioCommand.MusicSessionUpdate(bridge.nextId(),2,null),15).success);assertFalse(probe())
        // A late install cannot undo sign-out.
        bridge.sendCommand(AudioCommand.MusicSessionUpdate(bridge.nextId(),1,secret),15);assertFalse(probe())
        bridge.restartWorker();assertFalse(probe());assertTrue(bridge.sendCommand(AudioCommand.MusicSessionUpdate(bridge.nextId(),3,secret),15).success);assertTrue(probe())
        assertEquals(2,launches)
    }
 }
 @Test fun workerScopeFenceAndExpiryAreExplicitAndWipeClosesTheClient(){
    val closed=AtomicInteger();val reported=mutableListOf<Pair<String,Long>>();val secret=fakeMusicSession("A");val owner=musicScopeFor("A")
    WorkerMusicSessions({ _, _ -> object:WorkerMusicSessions.AccountAudioClient{override fun open(id:String):CachedByteSource=throw MusicSessionRefused();override fun close(){closed.incrementAndGet()}}},{s,q->reported+=s to q}).use{worker->
        worker.update(AudioCommand.MusicSessionUpdate(1,7,secret));assertFailsWith<AccountAudioUnavailable>{worker.open(musicScopeFor("B"),"fx000000001")}
        assertFailsWith<AccountAudioExpired>{worker.open(owner,"fx000000001",report=false)};assertEquals(emptyList(),reported)
        assertFailsWith<AccountAudioExpired>{worker.open(owner,"fx000000001")};assertEquals(listOf(owner to 7L),reported);assertTrue(worker.lookAhead(owner,"fx000000001"))
        worker.update(AudioCommand.MusicSessionUpdate(2,8,null));assertEquals(1,closed.get());assertFailsWith<AccountAudioUnavailable>{worker.open(owner,"fx000000001")};assertFalse(worker.lookAhead(owner,"fx000000001"))
    }
 }
 @Test fun cancellingDuringWorkerQuiescenceCannotCommitTheCandidate():Unit=runBlocking {
    val accounts=AccountSessionCoordinator();val sessions=DesktopMusicSessions(File("unused"),accounts,FakeMusicVault(),acceptingMusicProbe)
    assertTrue(sessions.accept(fakeMusicSession("original")))
    val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>()
    sessions.quiesce={entered.complete(Unit);release.await()}
    val candidate=async{sessions.accept(fakeMusicSession("candidate"))};entered.await();sessions.cancelAttempt();release.complete(Unit)
    assertFalse(candidate.await());assertEquals(musicScopeFor("original"),sessions.lease()!!.token.scope)
 }
 @Test fun signOutQuiescesBeforePublishingAndRefusesOldLeaseDuringWipe():Unit=runBlocking {
    val accounts=AccountSessionCoordinator();val sessions=DesktopMusicSessions(File("unused"),accounts,FakeMusicVault(),acceptingMusicProbe)
    sessions.accept(fakeMusicSession());val lease=sessions.lease()!!;var called=false
    sessions.quiesce={called=true;assertNull(sessions.lease());assertFalse(sessions.accepts(lease));assertIs<AccountState.SignedIn>(accounts.state.value)}
    sessions.signOut();assertTrue(called);assertIs<AccountState.SignedOut>(accounts.state.value)
 }
 @Test fun protocolFrameAndExpiryFaultAreBoundedAndRedacted(){
    val secret=fakeMusicSession();val command=AudioCommand.MusicSessionUpdate(8,9,secret)
    assertFalse(command.toString().contains(secret.cookie))
    val bytes=ByteArrayOutputStream().also{AudioIpcTransport.writeCommand(DataOutputStream(it),command)}.toByteArray()
    val decoded=assertIs<AudioCommand.MusicSessionUpdate>(AudioIpcTransport.readCommand(DataInputStream(ByteArrayInputStream(bytes))))
    assertEquals(secret.cookie,decoded.session!!.cookie);assertEquals(9,decoded.sequence)
    val fault=AudioEvent.Fault(1,0,"ACCOUNT_SESSION_EXPIRED","Reconnect",true,musicScopeFor("A"),9)
    val event=ByteArrayOutputStream().also{AudioIpcTransport.writeEvent(DataOutputStream(it),fault)}.toByteArray()
    assertEquals(fault,AudioIpcTransport.readEvent(DataInputStream(ByteArrayInputStream(event))))
 }
}
