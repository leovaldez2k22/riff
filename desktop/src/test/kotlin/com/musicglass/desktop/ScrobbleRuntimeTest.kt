package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import kotlinx.coroutines.*
import org.junit.Test
import kotlin.test.*

internal class ScrobbleRuntimeRig(answer:suspend(String,String?)->ScrobbleReply={url,_->if(url.endsWith("validate-token"))ScrobbleReply(200,"{\"valid\":true,\"user_name\":\"Fixture\"}")else ScrobbleReply(200,"{\"status\":\"ok\"}")},val configured:Boolean=false):AutoCloseable {
    val root=kotlin.io.path.createTempDirectory("riff-scrobble-runtime-").toFile()
    val db=SqliteLibraryRepository(File(root,"db"));var now=1800000000000L
    val secrets=FakeScrobbleSecrets();val http=FakeScrobbleHttp(answer)
    val runtime=DesktopScrobbling(root,db,http,secrets,if(configured)LastFmConfiguration("fixture-key","fixture-secret")else LastFmConfiguration(),{now},{true})
    val settings get()=runtime.settings
    val outbox get()=runtime.outbox
    suspend fun await(test:()->Boolean){withTimeout(15000){while(!test())delay(5)}}
    fun play(id:String="p",device:Boolean=false,scope:String="guest")=scrobbleFixture(id,40000,scope,now,device)
    override fun close(){runtime.close();db.close();root.deleteRecursively()}
}
class ScrobbleRuntimeTest {
    @Test fun offServicesAndHistoryOffSendNothingAndLocalRowsWaitForTheirOptIn()=runBlocking {
        ScrobbleRuntimeRig().use{r->
            val p=r.play();r.outbox.add(ScrobbleService.ListenBrainz,p);r.runtime.engine.sendDue();assertTrue(r.http.sent.isEmpty())
            r.settings.connect(ScrobbleService.ListenBrainz,"Fixture","fake-token-123");r.runtime.historyChanged(false);r.runtime.engine.sendDue();assertTrue(r.http.sent.isEmpty())
            r.runtime.historyChanged(true);r.settings.setEnabled(ScrobbleService.ListenBrainz,false);r.runtime.engine.sendDue();assertTrue(r.http.sent.isEmpty())
            r.settings.setEnabled(ScrobbleService.ListenBrainz,true);r.outbox.clear(ScrobbleService.ListenBrainz)
            repeat(50){r.outbox.add(ScrobbleService.ListenBrainz,r.play("local$it",true))};r.outbox.add(ScrobbleService.ListenBrainz,r.play("online"))
            r.runtime.engine.sendDue();assertEquals(1,r.http.sent.size);assertEquals(50,r.outbox.rows(ScrobbleService.ListenBrainz).size)
            r.settings.phoneFiles=true;r.runtime.engine.sendDue();assertEquals(2,r.http.sent.size);assertTrue(r.outbox.rows(ScrobbleService.ListenBrainz).isEmpty())
        }
    }
    @Test fun disconnectRequiresConfirmationAndRemovesOnlyThatServicesSecretAndRows():Unit=runBlocking {
        ScrobbleRuntimeRig(configured=true).use{r->
            for(s in ScrobbleService.entries){r.settings.connect(s,"Fixture","fake-${s.key}-token");r.outbox.add(s,r.play())}
            r.runtime.act(ScrobbleAction.Disconnect(ScrobbleService.ListenBrainz,false));assertNotNull(r.settings.account(ScrobbleService.ListenBrainz));assertEquals(1,r.outbox.rows(ScrobbleService.ListenBrainz).size)
            r.runtime.act(ScrobbleAction.Disconnect(ScrobbleService.ListenBrainz,true));assertNull(r.settings.account(ScrobbleService.ListenBrainz));assertFalse(r.secrets.sealed.containsKey(ScrobbleService.ListenBrainz));assertTrue(r.outbox.rows(ScrobbleService.ListenBrainz).isEmpty());assertNotNull(r.settings.account(ScrobbleService.LastFm));assertEquals(1,r.outbox.rows(ScrobbleService.LastFm).size)
            r.outbox.add(ScrobbleService.LastFm,r.play("other",scope="account_b"));r.runtime.clearOwner("guest");assertEquals(listOf("other"),r.outbox.rows(ScrobbleService.LastFm).map{it.play.id});assertNotNull(r.settings.account(ScrobbleService.LastFm))
        }
    }
    @Test fun rateLimitsPauseTheWholeServiceAndLostAcknowledgementsKeepTheirRows()=runBlocking {
        var mode=0
        ScrobbleRuntimeRig(answer={_,_->when(mode){0->ScrobbleReply(429,"",12);1->throw java.io.IOException("lost reply");else->ScrobbleReply(200,"{\"status\":\"ok\"}")}}).use{r->
            r.settings.connect(ScrobbleService.ListenBrainz,"Fixture","fake-token-123");r.outbox.add(ScrobbleService.ListenBrainz,r.play("a"));r.runtime.engine.sendDue();assertEquals(r.now+12000,r.settings.pausedUntil(ScrobbleService.ListenBrainz))
            r.outbox.add(ScrobbleService.ListenBrainz,r.play("b"));r.runtime.engine.sendDue();assertEquals(1,r.http.sent.size)
            mode=1;r.now+=12000;r.runtime.engine.sendDue();assertEquals(2,r.outbox.rows(ScrobbleService.ListenBrainz).size);assertTrue(r.outbox.rows(ScrobbleService.ListenBrainz).all{it.notBefore>r.now})
            mode=2;r.now+=60000;r.runtime.engine.sendDue();assertTrue(r.outbox.rows(ScrobbleService.ListenBrainz).isEmpty());assertEquals(3,r.http.sent.size)
        }
    }
    @Test fun refusedCredentialsStopTheServiceWithoutDeletingThePendingRows()=runBlocking {
        ScrobbleRuntimeRig(answer={_,_->ScrobbleReply(401,"private response must not be displayed")}).use{r->
            r.settings.connect(ScrobbleService.ListenBrainz,"Fixture","fake-token-123");r.outbox.add(ScrobbleService.ListenBrainz,r.play());r.runtime.engine.sendDue()
            assertNull(r.settings.active(ScrobbleService.ListenBrainz));assertTrue(r.settings.account(ScrobbleService.ListenBrainz)!!.broken);assertEquals(1,r.outbox.rows(ScrobbleService.ListenBrainz).size)
            r.now+=600000;r.runtime.engine.sendDue();assertEquals(1,r.http.sent.size)
        }
    }
    @Test fun disablingHistoryCancelsAnInFlightSendAndDisconnectCannotRepopulateItsRows()=runBlocking {
        val entered=CompletableDeferred<Unit>();val cancelled=CompletableDeferred<Unit>()
        ScrobbleRuntimeRig(answer={_,_->entered.complete(Unit);try{awaitCancellation()}finally{cancelled.complete(Unit)}}).use{r->
            r.settings.connect(ScrobbleService.ListenBrainz,"Fixture","fake-token-123");r.outbox.add(ScrobbleService.ListenBrainz,r.play());r.runtime.engine.flush(true)
            withTimeout(15000){entered.await()};r.runtime.historyChanged(false);withTimeout(15000){cancelled.await()};assertEquals(1,r.outbox.rows(ScrobbleService.ListenBrainz).size)
            r.runtime.act(ScrobbleAction.Disconnect(ScrobbleService.ListenBrainz,true));r.runtime.engine.flush(true);assertTrue(r.outbox.rows(ScrobbleService.ListenBrainz).isEmpty());assertEquals(1,r.http.sent.size)
        }
    }
    @Test fun tokensAndBuildSecretsNeverReachPublicStateDiagnosticsOrPortableExport()=runBlocking {
        ScrobbleRuntimeRig(answer={_,_->ScrobbleReply(500,"fake-secret-token-xyz")}).use{r->
            val token="fake-secret-token-xyz";r.runtime.act(ScrobbleAction.ConnectListenBrainz(token));assertFalse(r.runtime.state.value.toString().contains(token))
            r.settings.connect(ScrobbleService.ListenBrainz,token,token);r.outbox.add(ScrobbleService.ListenBrainz,r.play());assertTrue(ScrobbleRepository(r.db).preferences().values.none{it.contains(token)})
            val diagnostic=redactDiagnostics(kotlinx.serialization.json.buildJsonObject{put("token",kotlinx.serialization.json.JsonPrimitive(token));put("api_key",kotlinx.serialization.json.JsonPrimitive("fake-key"));put("secret",kotlinx.serialization.json.JsonPrimitive("fake-secret"));put("sk",kotlinx.serialization.json.JsonPrimitive("fake-session"))}).toString()
            for(s in listOf(token,"fake-key","fake-secret","fake-session"))assertFalse(diagnostic.contains(s))
            assertFalse(DesktopCommand.Scrobble(ScrobbleAction.ConnectListenBrainz(token)).toString().contains(token));assertFalse(LastFmConfiguration("fake-key","fake-secret").toString().contains("fake-secret"))
            val file=File(r.root,"export.jsonl");DesktopBackupExporter(r.db).export(file);val exported=file.readText();assertFalse(exported.contains(token));assertFalse(exported.contains("First Light"));assertFalse(exported.contains("scrobble"))
        }
    }
    @Test fun dpapiStoresOnlyCiphertextAndReopensForTheSameWindowsUser() {
        org.junit.Assume.assumeTrue(System.getProperty("os.name").startsWith("Windows"))
        val dir=kotlin.io.path.createTempDirectory("riff-scrobble-dpapi-").toFile()
        try{val fake="fake-scrobble-"+java.util.UUID.randomUUID();val vault=DpapiScrobbleSecrets(dir);vault.store(ScrobbleService.ListenBrainz,fake)
            assertTrue(dir.listFiles().orEmpty().isNotEmpty());assertTrue(dir.listFiles().orEmpty().none{it.readBytes().toString(Charsets.UTF_8).contains(fake)})
            assertEquals(fake,DpapiScrobbleSecrets(dir).load(ScrobbleService.ListenBrainz));assertNull(vault.load(ScrobbleService.LastFm));vault.delete(ScrobbleService.ListenBrainz);assertNull(vault.load(ScrobbleService.ListenBrainz))
        }finally{dir.deleteRecursively()}
    }
}
