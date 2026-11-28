package com.musicglass.desktop

import com.musicglass.data.*
import io.ktor.client.engine.*
import io.ktor.client.request.*
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.http.*
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Test
import java.io.File
import kotlin.test.*

@OptIn(io.ktor.utils.io.InternalAPI::class)
class NetEaseTranslationsTransportTest {
    private class Engine(val word:Boolean):HttpClientEngineBase("netease-translation-fixture") {
        override val supportedCapabilities=setOf(HttpTimeoutCapability)
        override val config=HttpClientEngineConfig();val asked=mutableListOf<HttpRequestData>()
        override suspend fun execute(data:HttpRequestData):HttpResponseData {
            asked+=data
            val body=if(data.url.encodedPath.contains("search"))"""{"code":200,"result":{"songs":[{"id":7,"name":"Song","duration":10000,"artists":[{"name":"Artist"}]}]}}"""
            else buildJsonObject {
                put("code",200);put("message","not retained")
                put("lrc",buildJsonObject{put("lyric","[00:01.00]Original")})
                if(word)put("yrc",buildJsonObject{put("lyric","[1000,1000](1000,1000,0)Original")})
                put("tlyric",buildJsonObject{put("lyric","[00:01.20]Translation")})
            }.toString()
            return HttpResponseData(HttpStatusCode.OK,io.ktor.util.date.GMTDate(),headersOf(HttpHeaders.ContentType,"application/json"),HttpProtocolVersion.HTTP_1_1,ByteReadChannel(body.toByteArray()),coroutineContext)
        }
    }
    @Test fun theActualNetEaseAdapterKeepsTranslationFieldsThroughPreviewAndAutomaticCache()=runBlocking {
        val root=kotlin.io.path.createTempDirectory("riff-netease-transport").toFile()
        try {SqliteLibraryRepository(File(root,"data")).use {store->
            for(word in listOf(false,true)) {
                val engine=Engine(word)
                LyricsHttpTransport(engine,LyricsRequestGates(0)).use {http->
                    val song=FixtureTracks.all.first().copy(id="netease-$word",title="Song",artist="Artist",durationMs=10000,scope=Scopes.LOCAL)
                    val repository=SyncedLyricsRepository(store)
                    val source=desktopLyricsSources(http).single{it.id=="NetEase Cloud Music"}
                    val candidate=assertNotNull(source.find(lyricsQuery(song)).candidate)
                    assertEquals(2,engine.asked.size);assertTrue(engine.asked.all{it.url.host=="music.163.com"})
                    assertEquals("-1",engine.asked.last().url.parameters["tv"])
                    assertEquals("netease",candidate.format);assertFalse("message" in Json.parseToJsonElement(candidate.raw).jsonObject)
                    val preview=assertNotNull(repository.preview(song,candidate));assertTrue(preview.transient)
                    assertEquals(mapOf("zh-Hans" to "Translation"),preview.document.lines.single().translations)
                    assertEquals(word,preview.document.wordTimed);assertNull(LyricsCacheRepository(store).get(song.scope,song.id))
                    repository.accept(song,candidate.raw,candidate.format,candidate.source,candidate.url)
                    assertEquals(preview.document,repository.cached(song)!!.document)
                }
            }
        }}finally{root.deleteRecursively()}
    }
}
