package com.musicglass.desktop
import io.ktor.client.engine.*
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Test
import kotlin.test.*
@OptIn(io.ktor.utils.io.InternalAPI::class)
class AccountMutationHttpTest {
 private class Engine(val refused:Boolean=false):HttpClientEngineBase("account-write-fixture"){
    override val config=HttpClientEngineConfig();override val supportedCapabilities=setOf(HttpTimeoutCapability)
    val calls=mutableListOf<HttpRequestData>()
    override suspend fun execute(data:HttpRequestData):HttpResponseData{calls+=data
        val body=when{data.url.encodedPath.endsWith("/next")->"""{"likeStatus":"LIKE"}""";data.url.encodedPath.endsWith("/playlist/create")->"""{"playlistId":"PLfixture"}""";data.url.encodedPath.contains("edit_playlist")->"""{"status":"STATUS_SUCCEEDED"}""";else->"""{"responseContext":{}}"""}
        return HttpResponseData(if(refused)HttpStatusCode.Unauthorized else HttpStatusCode.OK,io.ktor.util.date.GMTDate(),headersOf(HttpHeaders.ContentType,"application/json"),HttpProtocolVersion.HTTP_1_1,ByteReadChannel(body.toByteArray()),callContext())
    }
 }
 @Test fun concreteRequestsUseTheMusicSessionAndAndroidMutationFields():Unit=runBlocking{
    val dir=kotlin.io.path.createTempDirectory("riff-account-http-").toFile();val engine=Engine()
    try{DesktopProvider(dir,musicSession=fakeMusicSession(),engine=engine).use{provider->
        assertTrue(provider.rating("fx000000001")==true);assertEquals(MutationOutcome.Acknowledged,likeOutcome(provider.rate("fx000000001",true)));provider.rate("fx000000001",false)
        assertEquals(MutationOutcome.Acknowledged,playlistEditOutcome(provider.append("VLfixture","fx000000001")));assertEquals(MutationOutcome.Acknowledged,createPlaylistOutcome(provider.create("Fixture mix")))
        val bodies=engine.calls.map{request->assertEquals("music.youtube.com",request.url.host);assertTrue(request.headers[HttpHeaders.Cookie].orEmpty().contains("SAPISID=invented-token-123"));Json.parseToJsonElement((request.body as OutgoingContent.ByteArrayContent).bytes().toString(Charsets.UTF_8)).jsonObject}
        assertEquals("fx000000001",catalogValue(bodies[1],"videoId"));assertEquals("fx000000001",catalogValue(bodies[2],"videoId"))
        assertEquals("fixture",bodies[3]["playlistId"]?.jsonPrimitive?.content);assertEquals("ACTION_ADD_VIDEO",catalogValue(bodies[3],"action"));assertEquals("fx000000001",catalogValue(bodies[3],"addedVideoId"))
        assertEquals("Fixture mix",bodies[4]["title"]?.jsonPrimitive?.content);assertEquals("PRIVATE",bodies[4]["privacyStatus"]?.jsonPrimitive?.content)
        assertTrue(bodies.all{it["context"] is JsonObject})
    }}finally{dir.deleteRecursively()}
 }
 @Test fun refusalIsTypedAndAnonymousProvidersCannotWrite():Unit=runBlocking{
    val dir=kotlin.io.path.createTempDirectory("riff-account-refused-").toFile()
    try{DesktopProvider(dir,musicSession=fakeMusicSession(),engine=Engine(true)).use{assertFailsWith<MusicSessionRefused>{it.rate("fx000000001",true)}}
        val anonymous=Engine();DesktopProvider(dir,engine=anonymous).use{assertFailsWith<IllegalStateException>{it.rate("fx000000001",true)}};assertTrue(anonymous.calls.isEmpty())
    }finally{dir.deleteRecursively()}
 }
}
