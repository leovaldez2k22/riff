package com.musicglass.desktop

import io.ktor.client.*
import io.ktor.client.engine.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import kotlin.test.*

@OptIn(io.ktor.utils.io.InternalAPI::class)
class OriginalAudioEngineTest {
    private val body="""{"streamingData":{"adaptiveFormats":[{"itag":251,"mimeType":"audio/webm","audioTrack":{"id":"en.0","displayName":"English (original)"}},{"itag":251,"mimeType":"audio/webm","audioTrack":{"id":"hi.1","displayName":"Hindi","audioIsDefault":true}}]}}"""
    private class FixtureEngine(val bytes:ByteArray,val headers:Headers=headersOf(HttpHeaders.ContentType,"application/json")):HttpClientEngineBase("fixture"){
        override val config=HttpClientEngineConfig()
        override suspend fun execute(data:HttpRequestData)=HttpResponseData(HttpStatusCode.OK,io.ktor.util.date.GMTDate(),headers,HttpProtocolVersion.HTTP_1_1,ByteReadChannel(bytes),coroutineContext)
    }
    private suspend fun request(bytes:ByteArray,url:String,headers:Headers=headersOf(HttpHeaders.ContentType,"application/json")):Pair<String,Headers>{
        val engine=DesktopOriginalAudioTransport(FixtureEngine(bytes,headers));val client=HttpClient(engine)
        try{val response=client.get(url);return response.bodyAsText() to response.headers}finally{client.close();engine.close()}
    }
    @Test fun normalClientPipelineActuallyReceivesTheOriginalBeforeTheExtractorCanRankIt()=runBlocking{
        val (response,headers)=request(body.toByteArray(),"https://www.youtube.com/youtubei/v1/player")
        assertTrue(response.contains("English (original)"));assertFalse(response.contains("Hindi"))
        assertEquals(response.toByteArray().size.toString(),headers[HttpHeaders.ContentLength])
    }
    @Test fun browseMediaAndOtherHostsArePassedThrough()=runBlocking{
        for(url in listOf("https://www.youtube.com/youtubei/v1/browse","https://example.test/player","https://notyoutube.com/player","https://www.youtube.com/player.webm"))
            assertEquals(body,request(body.toByteArray(),url).first)
    }
    @Test fun compressedPlayerBodiesAreBoundedDecodedFilteredAndHaveCorrectHeaders():Unit=runBlocking{
        val compressed=ByteArrayOutputStream().also{output->GZIPOutputStream(output).use{it.write(body.toByteArray())}}.toByteArray()
        val (response,headers)=request(compressed,"https://youtubei.googleapis.com/youtubei/v1/player",Headers.build{
            append(HttpHeaders.ContentType,"application/json");append(HttpHeaders.ContentEncoding,"gzip");append(HttpHeaders.ContentLength,compressed.size.toString());append("ETag","old-body")
        })
        assertFalse(response.contains("Hindi"));assertNull(headers[HttpHeaders.ContentEncoding]);assertNull(headers["ETag"])
        assertEquals(response.toByteArray().size.toString(),headers[HttpHeaders.ContentLength])
        assertFails{request(ByteArray(8*1024*1024+1),"https://www.youtube.com/youtubei/v1/player")}
    }
}
