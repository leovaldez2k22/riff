package com.musicglass.desktop

import java.net.URI
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.Test
import kotlin.test.*

class BackgroundHttpTest {
    @Test fun exactHostsPathsSchemesAndNoCredentialsBeforeExchange()=runBlocking {
        var calls=0
        val http=MetadataHttp(exchange={calls++;MetadataReply(200,"{}".toByteArray())})
        for(url in listOf("https://evil.example/", "http://musicbrainz.org/ws/2/artist/", "https://musicbrainz.org.evil.example/ws/2/artist/", "https://musicbrainz.org:444/ws/2/artist/", "https://user@musicbrainz.org/ws/2/artist/", "https://musicbrainz.org/ws/2/label/", "https://en.wikipedia.org/api/rest_v1/page/summary/../evil", "https://www.wikidata.org/other")) {
            assertFailsWith<IllegalArgumentException>{http.read(URI(url))}
        }
        assertEquals(0,calls)
        for(url in listOf("https://musicbrainz.org/ws/2/recording?fmt=json", "https://musicbrainz.org/ws/2/work/w-1", "https://www.wikidata.org/w/api.php?ids=Q1", "https://fr.wikipedia.org/api/rest_v1/page/summary/A%2FB"))http.read(URI(url))
        assertEquals(4,calls);http.close()
    }
    @Test fun redirects429AndOversizedBodiesNeverBecomeFacts()=runBlocking {
        for(status in listOf(301,302,307,429,500)) {
            var calls=0
            val http=MetadataHttp(exchange={calls++;MetadataReply(status,"{}".toByteArray(),"60")},gate=MusicBrainzGate())
            assertFailsWith<IllegalStateException>{http.read(URI("https://musicbrainz.org/ws/2/recording"))}
            assertEquals(1,calls);http.close()
        }
        val http=MetadataHttp(exchange={MetadataReply(200,ByteArray(512*1024+1))})
        assertFailsWith<IllegalStateException>{http.read(URI("https://www.wikidata.org/w/api.php"))};http.close()
    }
    @Test fun genreAndBackgroundRequestsSpendTheSameGateAnd429DefersBoth()=runBlocking {
        var now=0L;val waits=mutableListOf<Long>()
        val gate=MusicBrainzGate({now},{waits+=it;now+=it})
        val starts=mutableListOf<Long>()
        val http=object:GenreHttp {override suspend fun read(uri:URI):JsonObject {starts+=now;return buildJsonObject{put("artists",JsonArray(emptyList()))}};override fun close(){}}
        val genre=MusicBrainzGenreClient(http,gate)
        genre.lookup("Nobody")
        val background=BackgroundLookup({starts+=now;"{\"recordings\":[]}"},{gate.awaitTurn()},"en")
        background.find("Nothing","Nobody")
        assertEquals(listOf(0L,1100L,2200L),starts)
        val throttled=MetadataHttp(exchange={MetadataReply(429,byteArrayOf(),"60")},gate=gate)
        runCatching {throttled.read(URI("https://musicbrainz.org/ws/2/artist/"))}
        assertFailsWith<IllegalStateException>{genre.lookup("Nobody")}
        assertEquals(3,starts.size)
        now+=60000;genre.lookup("Nobody");assertEquals(62200L,starts.last())
        assertEquals(listOf(1100L,1100L),waits)
        throttled.close()
    }
    @Test fun cancelledWaitDoesNotSpendTurn()=runBlocking {
        var now=0L;var cancel=true
        val gate=MusicBrainzGate({now},{if(cancel)throw CancellationException("closed") else now+=it})
        gate.awaitTurn()
        assertFailsWith<CancellationException>{gate.awaitTurn()}
        cancel=false;gate.awaitTurn();assertEquals(1100L,now)
    }
    @Test fun cacheHitDoesNotConstructNetworkClientAndHostileCachedLinksAreDropped()=runBlocking {
        val directory=kotlin.io.path.createTempDirectory("riff-background").toFile()
        try {
            val value=SongBackground(BackgroundStatus.NotFound)
            BackgroundCache(directory).put("en\u0000nothing\u0000nobody",value)
            val service=DesktopSongBackground(directory){error("cache hit must not construct HTTP")}
            assertEquals(value,service.find("Nothing","Nobody","en"));service.close()
            val bad=SongBackground(BackgroundStatus.Found,SongFacts("T","A",null,null,emptyList(),"https://evil.example",null))
            BackgroundCache(directory).put("bad",bad);assertNull(BackgroundCache(directory).get("bad"))
        } finally {directory.deleteRecursively()}
    }
}
