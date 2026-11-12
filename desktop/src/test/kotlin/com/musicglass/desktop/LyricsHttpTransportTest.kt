package com.musicglass.desktop

import io.ktor.client.*
import io.ktor.client.engine.*
import io.ktor.client.request.*
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.http.*
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Test
import java.io.*
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.GZIPOutputStream
import kotlin.test.*

@OptIn(io.ktor.utils.io.InternalAPI::class)
class LyricsHttpTransportTest {
    private data class Reply(val bytes:ByteArray="{}".toByteArray(),val status:HttpStatusCode=HttpStatusCode.OK,val headers:Headers=headersOf(HttpHeaders.ContentType,"application/json"))
    private class FixtureEngine(val answer:(HttpRequestData)->Reply):HttpClientEngineBase("lyrics-fixture") {
        override val supportedCapabilities=setOf(HttpTimeoutCapability)
        override val config=HttpClientEngineConfig();val calls=CopyOnWriteArrayList<HttpRequestData>();var closed=false
        override suspend fun execute(data:HttpRequestData):HttpResponseData {calls+=data;val response=answer(data);return HttpResponseData(response.status,io.ktor.util.date.GMTDate(),response.headers,HttpProtocolVersion.HTTP_1_1,ByteReadChannel(response.bytes),coroutineContext)}
        override fun close(){closed=true;super.close()}
    }
    private val query=LyricsQuery(LyricsTrack("yt:dQw4w9WgXcQ","Song","Artist","Album",200000),"dQw4w9WgXcQ")
    @Test fun approvedPathsWorkAndRedirectsOtherHostsPortsAndCredentialsFailClosed()=runBlocking {
        val fixture=FixtureEngine{Reply()};LyricsHttpTransport(fixture,LyricsRequestGates(0)).use{http->
            for(url in listOf("https://lrclib.net/api/get","https://lrc.red/s/GBUM71029604.ttml","https://api.betterlyrics.org/qq/getLyrics","https://music.163.com/api/search/get","https://api.lyrics.ovh/v1/Artist/Song"))assertNotNull(http.request(url))
            val before=fixture.calls.size
            for(url in listOf("http://lrclib.net/api/get","https://evil.test/api/get","https://lrclib.net:444/api/get","https://user:password@lrclib.net/api/get","https://lrc.red/s/../../secret","https://music.163.com/login","https://music.youtube.com/player"))assertFails{http.request(url)}
            assertEquals(before,fixture.calls.size)
        };assertTrue(fixture.closed)
        val redirect=FixtureEngine{Reply(status=HttpStatusCode.Found,headers=headersOf(HttpHeaders.Location,"https://evil.test/lyrics"))}
        LyricsHttpTransport(redirect,LyricsRequestGates(0)).use{assertFails{it.request("https://lrclib.net/api/get")};assertEquals(1,redirect.calls.size)}
    }
    @Test fun successfulCacheWarmingAndEmptyResponsesAreMissesRatherThanTransportFailures()=runBlocking {
        for((status,body) in listOf(HttpStatusCode.Accepted to "{}",HttpStatusCode.NoContent to "",HttpStatusCode.OK to "")){
            val fixture=FixtureEngine{Reply(body.toByteArray(),status)}
            LyricsHttpTransport(fixture,LyricsRequestGates(0)).use{http->
                val response=http.request("https://api.betterlyrics.org/getLyrics")
                if(body.isEmpty())assertNull(response)else assertEquals(JsonObject(emptyMap()),response)
            }
        }
    }
    @Test fun accountHeadersAreRejectedBelowTheClient()=runBlocking {
        val fixture=FixtureEngine{Reply()};val engine=LyricsHttpEngine(fixture,LyricsRequestGates(0));val client=HttpClient(engine)
        try{for(header in listOf(HttpHeaders.Cookie,HttpHeaders.Authorization))assertFails{client.get("https://lrclib.net/api/get"){header(header,"test-credential")}};assertTrue(fixture.calls.isEmpty())}finally{client.close();engine.close()}
    }
    @Test fun compressedBodiesAreDecodedAndBothWireAndDecodedLimitsAreEnforced()=runBlocking {
        fun gzip(bytes:ByteArray)=ByteArrayOutputStream().also{output->GZIPOutputStream(output).use{it.write(bytes)}}.toByteArray()
        val text="[00:00.00]A line";val compressed=gzip(text.toByteArray())
        val fixture=FixtureEngine{Reply(compressed,headers=Headers.build{append(HttpHeaders.ContentType,"text/plain");append(HttpHeaders.ContentEncoding,"gzip");append(HttpHeaders.ContentLength,compressed.size.toString())})}
        LyricsHttpTransport(fixture,LyricsRequestGates(0)).use{assertEquals(text,it.request("https://lrc.red/s/GBUM71029604.ttml",raw=true)?.jsonPrimitive?.content)}
        for(compress in listOf(false,true)){
            val tooLarge=ByteArray(1_000_001){65};val bytes=if(compress)gzip(tooLarge)else tooLarge
            val engine=FixtureEngine{Reply(bytes,headers=if(compress)headersOf(HttpHeaders.ContentEncoding,"gzip")else Headers.Empty)}
            LyricsHttpTransport(engine,LyricsRequestGates(0)).use{assertFails{it.request("https://lrclib.net/api/get")}}
        }
    }
    @Test fun sourceQueuesShareHostCooldownAndHonorTheSpacingClock()=runBlocking {
        var now=1000L;val gates=LyricsRequestGates(400){now}
        gates.answered("api.betterlyrics.org","api.betterlyrics.org/getLyrics",200,0,4)
        assertEquals(400,gates.waitMs("api.betterlyrics.org","api.betterlyrics.org/getLyrics"));assertTrue(gates.waitMs("api.betterlyrics.org","api.betterlyrics.org/qq/getLyrics")<=0)
        gates.answered("api.betterlyrics.org","api.betterlyrics.org/getLyrics",429,120000,0)
        assertEquals(120000,gates.waitMs("api.betterlyrics.org","api.betterlyrics.org/qq/getLyrics"))
        assertFailsWith<IOException>{gates.run("api.betterlyrics.org","api.betterlyrics.org/qq/getLyrics"){error("cooldown must prevent execution")}}
        now+=120000;assertEquals(0,gates.waitMs("api.betterlyrics.org","api.betterlyrics.org/qq/getLyrics"))
    }
    @Test fun retryAfterUnderstandsDatesDefaultsAndTheFullAndroidBound(){
        val now=java.time.Instant.parse("2026-11-09T00:00:00Z").toEpochMilli()
        assertEquals(120000,lyricsRetryAfterMs("Mon, 9 Nov 2026 00:02:00 GMT",now))
        assertEquals(86400000,lyricsRetryAfterMs("999999999",now));assertEquals(1000,lyricsRetryAfterMs("-1",now));assertEquals(60000,lyricsRetryAfterMs("invalid",now))
    }
    @Test fun anonymousYoutubeUsesOnlyPublicNextAndNativeTimedBrowse()=runBlocking {
        val fixture=FixtureEngine{data->when(data.url.encodedPath){
            "/youtubei/v1/next"->Reply("""{"tabs":[{"browseId":"MPLYfixture"}]}""".toByteArray())
            "/youtubei/v1/browse"->Reply("""{"timedLyricsData":[{"cueRange":{"startTimeMilliseconds":"0","endTimeMilliseconds":"1000"},"lyricLine":{"runs":[{"text":"A line"}]}}]}""".toByteArray())
            else->error("Unexpected path")
        }}
        LyricsHttpTransport(fixture,LyricsRequestGates(0)).use{http->
            val candidate=checkNotNull(http.youtube(query).candidate);assertEquals("youtube",candidate.format);assertTrue(checkNotNull(parseYoutubeLyrics(Json.parseToJsonElement(candidate.raw),query.track.durationMs)).timed)
            assertEquals(2,fixture.calls.size);fixture.calls.forEach{assertEquals("music.youtube.com",it.url.host);assertNull(it.headers[HttpHeaders.Cookie]);assertNull(it.headers[HttpHeaders.Authorization])}
            val browse=fixture.calls.last();val body=(browse.body as OutgoingContent.ByteArrayContent).bytes().toString(Charsets.UTF_8)
            assertTrue(body.contains("ANDROID_MUSIC"));assertFalse(body.contains("\"user\""));assertFalse(body.contains("\"account\""))
        }
    }
    @Test fun lrclibKeepsTiedRecordingsAmbiguousAndDoesNotAcceptAnExactWrongVersion()=runBlocking {
        val matches="""[{"id":1,"trackName":"Song","artistName":"Artist","duration":200,"syncedLyrics":"[00:00.00]First"},{"id":2,"trackName":"Song","artistName":"Artist","duration":200,"syncedLyrics":"[00:00.00]Second"}]"""
        val fixture=FixtureEngine{data->if(data.url.encodedPath.endsWith("/get"))Reply("""{"id":9,"trackName":"Song (Live)","artistName":"Artist","duration":200,"syncedLyrics":"[00:00.00]Wrong"}""".toByteArray())else Reply(matches.toByteArray())}
        LyricsHttpTransport(fixture,LyricsRequestGates(0)).use{http->val result=desktopLyricsSources(http).single{it.id=="LRCLIB"}.find(query);assertNull(result.candidate);assertEquals(listOf("1","2"),result.ambiguous.map{it.id});assertEquals(2,fixture.calls.size)}
    }
    @Test fun neteaseVerificationIsNotBypassedAndLowBetterLyricsScoresAreRejected()=runBlocking {
        val fixture=FixtureEngine{data->if(data.url.host=="music.163.com")Reply("""{"code":460}""".toByteArray())else Reply("""{"score":0.7,"lyrics":"[00:00.00]Wrong"}""".toByteArray())}
        LyricsHttpTransport(fixture,LyricsRequestGates(0)).use{http->
            val sources=desktopLyricsSources(http);assertFailsWith<IOException>{sources.single{it.id=="NetEase Cloud Music"}.find(query)}
            assertEquals(1,fixture.calls.size);assertNull(sources.single{it.id=="Better Lyrics · Kugou"}.find(query).candidate)
        }
    }
    @Test fun betterLyrics401IsAMissAndRetriesTheExtensionsQuery()=runBlocking {
        val query=LyricsQuery(LyricsTrack("yt:abcdefghijk","Die With A Smile","Lady Gaga & Bruno Mars","Die With A Smile",252000),"abcdefghijk")
        val fixture=FixtureEngine{request->
            if(request.url.parameters["a"]=="Lady Gaga, Bruno Mars"&&request.url.parameters["al"]==null)
                Reply("""{"ttml":"<tt xmlns='http://www.w3.org/ns/ttml'><body><p begin='2s' end='5s'><span begin='2s' end='3s'>Ooh</span></p></body></tt>"}""".toByteArray())
            else Reply(status=HttpStatusCode.Unauthorized)
        }
        LyricsHttpTransport(fixture,LyricsRequestGates(0)).use{http->
            val result=desktopLyricsSources(http).single{it.id=="Better Lyrics"}.find(query)
            assertNotNull(result.candidate);assertEquals(2,fixture.calls.size)
            assertEquals("Lady Gaga & Bruno Mars",fixture.calls.first().url.parameters["a"])
        }
    }
    @Test fun betterLyricsCacheMissDoesNotHideOtherSitesAuthenticationFailures():Unit=runBlocking {
        LyricsHttpTransport(FixtureEngine{Reply(status=HttpStatusCode.Unauthorized)},LyricsRequestGates(0)).use{http->
            for(path in listOf("/getLyrics","/qq/getLyrics","/kugou/getLyrics"))assertNull(http.request("https://api.betterlyrics.org$path"))
            assertFailsWith<IOException>{http.request("https://lrclib.net/api/get")}
        }
    }

}
