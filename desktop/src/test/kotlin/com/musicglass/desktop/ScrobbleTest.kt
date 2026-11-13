package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import java.io.IOException
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.Before
import org.junit.After
import org.junit.Test
import kotlin.test.*

internal class FakeScrobbleSecrets:ScrobbleSecretStore {
    val sealed=mutableMapOf<ScrobbleService,String>();var works=true
    override fun store(service:ScrobbleService,token:String){check(works){"fake seal failure"};sealed[service]="sealed:"+token.reversed()}
    override fun load(service:ScrobbleService)=sealed[service]?.removePrefix("sealed:")?.reversed()
    override fun delete(service:ScrobbleService){sealed.remove(service)}
}
internal class FakeScrobbleHttp(val answer:suspend(String,String?)->ScrobbleReply):ScrobbleHttp {
    val sent=java.util.concurrent.CopyOnWriteArrayList<Pair<String,String?>>()
    val headers=java.util.concurrent.CopyOnWriteArrayList<Map<String,String>>()
    override suspend fun call(url:String,headers:Map<String,String>,body:String?,contentType:String?):ScrobbleReply {sent+=url to body;this.headers+=headers;return answer(url,body)}
}
internal fun scrobbleFixture(id:String="p1",ms:Long=200000,scope:String="owner-a",at:Long=1800000000000,device:Boolean=false)=ScrobblePlay(id,scope,"Ab-_12345cd","First Light","Fixture Band","Album One",ms,at,device)
class ScrobbleTest {
    private lateinit var root:File
    private lateinit var db:SqliteLibraryRepository
    private lateinit var outbox:ScrobbleOutbox
    private lateinit var settings:ScrobbleSettings
    private lateinit var secrets:FakeScrobbleSecrets
    private var clock=1800000000000L
    @Before fun before(){root=kotlin.io.path.createTempDirectory("riff-scrobble-").toFile();db=SqliteLibraryRepository(root);val repo=ScrobbleRepository(db){clock};outbox=ScrobbleOutbox(repo);secrets=FakeScrobbleSecrets();settings=ScrobbleSettings(repo,secrets)}
    @After fun after(){db.close();root.deleteRecursively()}
    private fun play(id:String="p1",ms:Long=200000,scope:String="owner-a",at:Long=clock,device:Boolean=false)=scrobbleFixture(id,ms,scope,at,device)
    @Test fun theThresholdIsHalfTheTrackOrFourMinutesAndShortTracksNever(){
        assertNull(scrobbleThresholdMs(30000));assertEquals(15500L,scrobbleThresholdMs(31000));assertEquals(100000L,scrobbleThresholdMs(200000));assertEquals(240000L,scrobbleThresholdMs(600000))
    }
    @Test fun onlyHeardTimeCountsAndAPlayIsHandedBackOnce(){
        val meter=ScrobbleMeter();meter.start(play(ms=60000),0);var pos=0L
        repeat(3){pos+=5000;assertNull(meter.heard(5000,true,pos))}
        pos=39000;assertNull(meter.heard(5000,true,pos));assertEquals(20000L,meter.heardMs)
        assertNull(meter.heard(5000,false,pos));assertEquals(20000L,meter.heardMs)
        pos=0;meter.start(play("p2",40000),0);assertNull(meter.heard(60000,true,2000));assertEquals(3500L,meter.heardMs)
        repeat(4){pos=2000L+(it+1)*5000;meter.heard(5000,true,pos)};assertNull(meter.heard(5000,true,pos+5000))
        val again=ScrobbleMeter().apply{start(play("p3",40000),0)}
        assertEquals(listOf("p3"),(1..4).mapNotNull{again.heard(5000,true,it*5000L)}.map{it.id});assertNull(again.heard(5000,true,25000))
        val edge=ScrobbleMeter().apply{start(play("p4",31000),0)}
        assertNull(edge.heard(5000,true,5000));assertNull(edge.heard(5000,true,10000));assertNull(edge.heard(5000,true,15000));assertNotNull(edge.heard(500,true,15500))
    }
    @Test fun rowsAreKeptOnceBoundedAndForSevenDays(){
        assertTrue(outbox.add(ScrobbleService.ListenBrainz,play("a")));assertFalse(outbox.add(ScrobbleService.ListenBrainz,play("a")));assertTrue(outbox.rows(ScrobbleService.LastFm).isEmpty())
        repeat(SCROBBLE_PENDING_LIMIT){outbox.add(ScrobbleService.ListenBrainz,play("n$it"))}
        val rows=outbox.rows(ScrobbleService.ListenBrainz);assertEquals(SCROBBLE_PENDING_LIMIT,rows.size);assertEquals("n0",rows.first().play.id)
        outbox.clear(ScrobbleService.ListenBrainz);outbox.add(ScrobbleService.ListenBrainz,play("old",at=clock-SCROBBLE_KEEP_MS-1));outbox.add(ScrobbleService.ListenBrainz,play("new"))
        assertEquals(listOf("new"),outbox.due(ScrobbleService.ListenBrainz).map{it.play.id});outbox.later(ScrobbleService.ListenBrainz,listOf("new"),30000);assertTrue(outbox.due(ScrobbleService.ListenBrainz).isEmpty())
        clock+=30000;assertEquals(1,outbox.due(ScrobbleService.ListenBrainz).single().attempts)
        outbox.add(ScrobbleService.LastFm,play("b",scope="owner-b"));assertEquals(0,outbox.clearScope("owner-c"));assertEquals(1,outbox.clearScope("owner-b"))
        outbox.remove(ScrobbleService.ListenBrainz,listOf("new"));assertTrue(outbox.rows(ScrobbleService.ListenBrainz).isEmpty())
        assertEquals(60000L,scrobbleBackoffMs(1));assertEquals(6*60*60*1000L,scrobbleBackoffMs(30));assertTrue(decodePending("not json").isEmpty())
    }
    @Test fun aTokenIsKeptSealedAndOnlyWhenItCanBe(){
        assertFalse(settings.enabled(ScrobbleService.ListenBrainz));assertTrue(settings.connect(ScrobbleService.ListenBrainz,"fixture-user","token-123"))
        assertTrue(secrets.sealed.values.none{it.contains("token-123")});assertEquals(ScrobbleAccount("fixture-user","token-123"),settings.active(ScrobbleService.ListenBrainz))
        settings.markBroken(ScrobbleService.ListenBrainz);assertNull(settings.active(ScrobbleService.ListenBrainz));settings.disconnect(ScrobbleService.ListenBrainz);assertNull(settings.account(ScrobbleService.ListenBrainz))
        secrets.works=false;assertFalse(settings.connect(ScrobbleService.LastFm,"u","sk"));assertNull(settings.account(ScrobbleService.LastFm));assertFalse(settings.nowPlaying);assertFalse(settings.phoneFiles)
    }
    @Test fun listenBrainzSendsSinglesAndImportsAndFindsTheRowItRefused()=runBlocking {
        val http=FakeScrobbleHttp{_,body->if(body!!.contains("Refused"))ScrobbleReply(400,"{}")else ScrobbleReply(200,"{\"status\":\"ok\"}")}
        val client=ListenBrainzClient(http);assertEquals(setOf("p1"),client.submit("t",listOf(play())).sent)
        val o=Json.parseToJsonElement(http.sent.last().second!!).jsonObject;assertEquals("single",o["listen_type"]!!.jsonPrimitive.content)
        val listen=o["payload"]!!.jsonArray[0].jsonObject;assertEquals(clock/1000,listen["listened_at"]!!.jsonPrimitive.long)
        assertEquals("https://music.youtube.com/watch?v=Ab-_12345cd",listen["track_metadata"]!!.jsonObject["additional_info"]!!.jsonObject["origin_url"]!!.jsonPrimitive.content)
        val mixed=client.submit("t",listOf(play("a"),play("b").copy(title="Refused"),play("c")));assertEquals(setOf("a","c"),mixed.sent);assertEquals(setOf("b"),mixed.refused)
        assertEquals("import",Json.parseToJsonElement(http.sent[1].second!!).jsonObject["listen_type"]!!.jsonPrimitive.content)
        val busy=ListenBrainzClient(FakeScrobbleHttp{_,_->ScrobbleReply(429,"",12)}).submit("t",listOf(play()));assertEquals(setOf("p1"),busy.retry);assertEquals(12000L,busy.waitMs)
        assertTrue(ListenBrainzClient(FakeScrobbleHttp{_,_->ScrobbleReply(401,"")}).submit("t",listOf(play())).unauthorized)
        val lost=ListenBrainzClient(FakeScrobbleHttp{_,_->throw IOException("timeout")}).submit("t",listOf(play()));assertEquals(setOf("p1"),lost.retry);assertTrue(lost.sent.isEmpty())
        assertEquals("fixture",ListenBrainzClient(FakeScrobbleHttp{_,_->ScrobbleReply(200,"{\"valid\":true,\"user_name\":\"fixture\"}")}).validate("t"))
        assertNull(ListenBrainzClient(FakeScrobbleHttp{_,_->ScrobbleReply(401,"{\"valid\":false}")}).validate("t"))
    }
    @Test fun lastFmSignsItsCallsAndKeepsWhatItAccepted()=runBlocking {
        assertEquals("8eaaa07b55f7dd1dc3ca3578f8e3b031",lastFmSignature(mapOf("method" to "auth.getSession","token" to "tok456","api_key" to "key123","format" to "json"),"sec789"))
        val config=LastFmConfiguration("key123","sec789")
        val http=FakeScrobbleHttp{_,_->ScrobbleReply(200,"""{"scrobbles":{"@attr":{"accepted":1,"ignored":1},"scrobble":[{"ignoredMessage":{"code":"0","#text":""}},{"ignoredMessage":{"code":"1","#text":"Artist ignored"}}]}}""")}
        val client=LastFmClient(config,http);val result=client.submit("sk",listOf(play("a"),play("b")));assertEquals(setOf("a"),result.sent);assertEquals(setOf("b"),result.refused)
        val body=http.sent.single().second!!;assertTrue(body.contains("method=track.scrobble"));assertTrue(body.contains("artist%5B1%5D=Fixture+Band"));assertTrue(body.contains("api_sig="))
        assertTrue(LastFmClient(config,FakeScrobbleHttp{_,_->ScrobbleReply(403,"{\"error\":9,\"message\":\"Invalid session key\"}")}).submit("sk",listOf(play())).unauthorized)
        assertEquals(5*60000L,LastFmClient(config,FakeScrobbleHttp{_,_->ScrobbleReply(429,"{\"error\":29}")}).submit("sk",listOf(play())).waitMs)
        assertFalse(LastFmClient(LastFmConfiguration(),http).available)
        assertEquals("Fixture" to "sk-1",LastFmClient(config,FakeScrobbleHttp{_,_->ScrobbleReply(200,"{\"session\":{\"name\":\"Fixture\",\"key\":\"sk-1\"}}")}).session("t"))
        assertNull(LastFmClient(config,FakeScrobbleHttp{_,_->ScrobbleReply(403,"{\"error\":14}")}).session("t"))
    }
    private class FakeClient:ScrobbleClient {
        val submitted=mutableListOf<List<String>>();val playing=mutableListOf<String>()
        var answer:(List<ScrobblePlay>)->ScrobbleOutcome={ScrobbleOutcome(sent=it.map{p->p.id}.toSet())}
        override suspend fun submit(token:String,rows:List<ScrobblePlay>)=answer(rows).also{submitted+=rows.map{it.id}}
        override suspend fun nowPlaying(token:String,play:ScrobblePlay){playing+=play.id}
    }
    @Test fun thePlayIsQueuedOnceHeardAndOnlyWhileHistoryIsOn()=runBlocking {
        var history=true;val client=FakeClient();val events=mutableListOf<String>();val idle=CoroutineScope(Job().apply{cancel()})
        val scrobbler=Scrobbler(settings,outbox,idle,{history},{events+=it},{clock},mapOf(ScrobbleService.ListenBrainz to client))
        fun listen(p:ScrobblePlay?,ticks:Int){scrobbler.restart();var pos=0L;repeat(ticks){pos+=5000;clock+=5000;scrobbler.tick(5000,true,pos){p}}}
        listen(play("before",60000),7);assertTrue(outbox.rows(ScrobbleService.ListenBrainz).isEmpty())
        settings.connect(ScrobbleService.ListenBrainz,"u","t");listen(play("one",60000),7);assertEquals(listOf("one"),outbox.rows(ScrobbleService.ListenBrainz).map{it.play.id});assertTrue(client.playing.isEmpty())
        scrobbler.sendDue();assertEquals(listOf(listOf("one")),client.submitted);assertTrue(outbox.rows(ScrobbleService.ListenBrainz).isEmpty());assertTrue(events.single().startsWith("scrobble_send kind=listenbrainz count=1"));assertFalse(events.single().contains("token"))
        history=false;listen(play("off",60000),7);assertTrue(outbox.rows(ScrobbleService.ListenBrainz).isEmpty())
        history=true;listen(play("file",60000,device=true),7);assertTrue(outbox.rows(ScrobbleService.ListenBrainz).isEmpty())
        settings.phoneFiles=true;settings.nowPlaying=true;listen(play("file2",60000,device=true),7);assertEquals(listOf("file2"),outbox.rows(ScrobbleService.ListenBrainz).map{it.play.id});assertEquals(clock-35000,outbox.rows(ScrobbleService.ListenBrainz).single().play.startedAtMs)
        client.answer={ScrobbleOutcome(retry=it.map{p->p.id}.toSet(),unauthorized=true)};scrobbler.sendDue();assertNull(settings.active(ScrobbleService.ListenBrainz));assertEquals(1,outbox.rows(ScrobbleService.ListenBrainz).size)
        settings.disconnect(ScrobbleService.ListenBrainz);settings.connect(ScrobbleService.ListenBrainz,"u","t");settings.setEnabled(ScrobbleService.ListenBrainz,false);listen(play("paused",60000),7);assertFalse(outbox.rows(ScrobbleService.ListenBrainz).any{it.play.id=="paused"})
        settings.setEnabled(ScrobbleService.ListenBrainz,true);listen(play("short",30000),6);assertFalse(outbox.rows(ScrobbleService.ListenBrainz).any{it.play.id=="short"})
    }
}
