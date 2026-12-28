package com.musicglass.personal

import io.ktor.client.*
import io.ktor.client.engine.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

@OptIn(io.ktor.utils.io.InternalAPI::class)
class OriginalAudioEngineTest {
    private val body="""{"streamingData":{"adaptiveFormats":[{"itag":251,"mimeType":"audio/webm","audioTrack":{"id":"en.0","displayName":"English (original)"}},{"itag":251,"mimeType":"audio/webm","audioTrack":{"id":"hi.1","displayName":"Hindi","audioIsDefault":true}}]}}"""
    private class FixtureEngine(val fixture:String):HttpClientEngineBase("fixture") {
        override val config=HttpClientEngineConfig()
        override suspend fun execute(data:HttpRequestData)=HttpResponseData(HttpStatusCode.OK,io.ktor.util.date.GMTDate(),headersOf(HttpHeaders.ContentType,"application/json"),HttpProtocolVersion.HTTP_1_1,ByteReadChannel(fixture),coroutineContext)
    }
    @Test fun normalClientPipelineActuallyReceivesFilteredOriginalFormats()= runBlocking {
        val engine=OriginalAudioTransport(FixtureEngine(body));val client=HttpClient(engine)
        try {
            val response=client.get("https://www.youtube.com/youtubei/v1/player").bodyAsText()
            assertTrue(response.contains("English (original)"));assertFalse(response.contains("Hindi"))
        } finally {client.close();engine.close()}
    }
    @Test fun browseResponsesAndOtherHostsArePassedThrough()=runBlocking {
        val engine=OriginalAudioTransport(FixtureEngine(body));val client=HttpClient(engine)
        try {for(url in listOf("https://www.youtube.com/youtubei/v1/browse","https://example.test/player")) assertEquals(body,client.get(url).bodyAsText())}
        finally {client.close();engine.close()}
    }
    /** Answers as a server does: packed for whoever asks for that. */
    private inner class PackingEngine:HttpClientEngineBase("packing") {
        override val config=HttpClientEngineConfig()
        override suspend fun execute(data:HttpRequestData):HttpResponseData {
            val packed=data.headers[HttpHeaders.AcceptEncoding]?.contains("gzip")==true
            val bytes=if(packed) java.io.ByteArrayOutputStream().also {out->java.util.zip.GZIPOutputStream(out).use {it.write(body.toByteArray())}}.toByteArray() else body.toByteArray()
            val headers=if(packed) headersOf(HttpHeaders.ContentEncoding,"gzip") else Headers.Empty
            return HttpResponseData(HttpStatusCode.OK,io.ktor.util.date.GMTDate(),headers,HttpProtocolVersion.HTTP_1_1,ByteReadChannel(bytes),coroutineContext)
        }
    }
    /** InnerTube 0.14.0 asks for gzip for whoever is not signed in; filtering its packed answer as text broke every video and song. */
    @Test fun aClientThatAsksForPackedAnswersCanStillReadThePlayers()=runBlocking {
        val engine=OriginalAudioTransport(PackingEngine());val client=HttpClient(engine)
        try {
            val player=client.get("https://www.youtube.com/youtubei/v1/player") {header(HttpHeaders.AcceptEncoding,"gzip")}.bodyAsText()
            assertTrue(player.contains("English (original)"));assertFalse(player.contains("Hindi"))
            val other=client.get("https://www.youtube.com/youtubei/v1/browse") {header(HttpHeaders.AcceptEncoding,"gzip")}
            assertEquals("gzip",other.headers[HttpHeaders.ContentEncoding]);assertEquals(body,java.util.zip.GZIPInputStream(other.readRawBytes().inputStream()).reader().readText())
        } finally {client.close();engine.close()}
    }
    @Test fun whyYouTubeRefusesIsNotedInItsOwnWord() {
        assertNull(refusedStatus("""{"playabilityStatus":{"status":"OK"},"videoDetails":{}}"""));assertNull(refusedStatus("{}"))
        assertEquals("LOGIN_REQUIRED",refusedStatus("""{"responseContext":{},"playabilityStatus": {"status": "LOGIN_REQUIRED","reason":"words"}}"""))
        assertEquals("UNREADABLE",refusedStatus("\u001f\u008b packed"))
    }
}
