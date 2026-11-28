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
class ProviderLibraryHttpTest {
 private class Engine:HttpClientEngineBase("library-http-fixture"){
    override val config=HttpClientEngineConfig();override val supportedCapabilities=setOf(HttpTimeoutCapability)
    val calls=mutableListOf<HttpRequestData>()
    override suspend fun execute(data:HttpRequestData):HttpResponseData{
        val body=if(calls.isEmpty())libraryFixtureCollectionPage(1..100,"p2")else libraryFixtureCollectionPage(101..120);calls+=data
        return HttpResponseData(HttpStatusCode.OK,io.ktor.util.date.GMTDate(),headersOf(HttpHeaders.ContentType,"application/json"),HttpProtocolVersion.HTTP_1_1,ByteReadChannel(body.toByteArray()),callContext())
    }
 }
 @Test fun actualAuthenticatedAdapterKeepsVllmOnContinuationLikeAndroid():Unit=runBlocking{
    val directory=kotlin.io.path.createTempDirectory("riff-library-http-").toFile();val engine=Engine()
    try{DesktopProvider(directory,musicSession=fakeMusicSession(),engine=engine).use{provider->
        val library=ProviderLibrary(AccountToken(musicScopeFor("fixture"),1,"fixture"),1,{provider.readLibrary(it)},{true})
        assertEquals(100,library.likedSongs().cards.size);assertEquals(20,library.likedSongs("p2").cards.size)
        engine.calls.forEach{request->
            assertEquals("music.youtube.com",request.url.host);assertTrue(request.headers[HttpHeaders.Cookie].orEmpty().contains("SAPISID=invented-token-123"))
            val json=Json.parseToJsonElement((request.body as OutgoingContent.ByteArrayContent).bytes().toString(Charsets.UTF_8)).jsonObject
            assertEquals("VLLM",json["browseId"]!!.jsonPrimitive.content)
        }
        assertEquals(2,engine.calls.size)
    }}finally{directory.deleteRecursively()}
 }
}
