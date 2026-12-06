package com.musicglass.desktop

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import io.ktor.client.*
import io.ktor.client.engine.*
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.*
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.*
import kotlinx.io.readByteArray
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import java.io.*
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream

/** Android accepts either seconds or an RFC 1123 date, retaining a server's full one-day cooldown. */
internal fun lyricsRetryAfterMs(value:String?,nowMs:Long=System.currentTimeMillis()):Long {
    val seconds=value?.trim()?.toLongOrNull()
    val millis=if(seconds!=null)seconds.coerceIn(0,86400)*1000 else runCatching{
        java.time.ZonedDateTime.parse(value,java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()-nowMs
    }.getOrDefault(60_000)
    return millis.coerceIn(1000,86_400_000)
}

internal class LyricsRequestGates(private val spacingMs:Long=400,private val clock:()->Long={System.nanoTime()/1_000_000}) {
    private val queues=ConcurrentHashMap<String,Mutex>();private val together=ConcurrentHashMap<String,Mutex>()
    private val nextAt=mutableMapOf<String,Long>();private val pausedUntil=mutableMapOf<String,Long>();private val low=ConcurrentHashMap.newKeySet<String>()
    fun waitMs(host:String,queue:String):Long=synchronized(this){maxOf(nextAt[queue]?:0,pausedUntil[host]?:0)-clock()}
    suspend fun <T> run(host:String,queue:String,block:suspend()->T):T {
        suspend fun queued()=queues.getOrPut(queue){Mutex()}.withLock{val wait=waitMs(host,queue);if(wait>30_000)throw IOException("Lyrics source is cooling down");if(wait>0)delay(wait);block()}
        return if(host in low)together.getOrPut(host){Mutex()}.withLock{queued()}else queued()
    }
    fun answered(host:String,queue:String,code:Int,retryAfterMs:Long,remaining:Int?){
        synchronized(this){nextAt[queue]=clock()+spacingMs;if(code==429)pausedUntil[host]=clock()+retryAfterMs.coerceIn(1000,86_400_000)}
        if(remaining!=null){if(remaining<=5)low+=host else low-=host}
    }
}

/** Enforced beneath all clients, including InnerTube: approved metadata paths, no account headers, bounded bodies. */
@OptIn(io.ktor.utils.io.InternalAPI::class)
internal class LyricsHttpEngine(private val delegate:HttpClientEngine,private val gates:LyricsRequestGates=LyricsRequestGates()):HttpClientEngineBase("riff-lyrics") {
    override val config get()=delegate.config
    override val dispatcher get()=delegate.dispatcher
    override val supportedCapabilities get()=delegate.supportedCapabilities
    override fun close(){super.close();delegate.close()}
    override suspend fun execute(data:HttpRequestData):HttpResponseData {
        val url=data.url;val path=url.encodedPath;val host=url.host
        require(url.protocol==URLProtocol.HTTPS&&url.port==443&&url.user==null&&url.password==null){"Unapproved lyrics destination"}
        val allowed=when(host){
            "lrclib.net"->path in setOf("/api/get","/api/search")
            "lrc.red"->path=="/search.json"||Regex("/s/[A-Z]{2}[A-Z0-9]{3}[0-9]{7}[.]ttml").matches(path)
            "api.betterlyrics.org"->path in setOf("/getLyrics","/qq/getLyrics","/kugou/getLyrics")
            "music.163.com"->path in setOf("/api/search/get","/api/song/lyric")
            "api.lyrics.ovh"->path.startsWith("/v1/")&&path.split('/').size==4
            "music.youtube.com"->path in setOf("/youtubei/v1/next","/youtubei/v1/browse")
            else->false
        }
        require(allowed&&url.toString().length<=8192){"Unapproved lyrics destination"}
        require(data.method==if(host=="music.youtube.com")HttpMethod.Post else HttpMethod.Get){"Unapproved lyrics operation"}
        require(data.headers[HttpHeaders.Cookie]==null&&data.headers[HttpHeaders.Authorization]==null){"Account headers are forbidden for lyrics"}
        val queue=if(host=="api.betterlyrics.org")host+path else host
        return gates.run(host,queue){
            val response=delegate.execute(data)
            val retry=lyricsRetryAfterMs(response.headers[HttpHeaders.RetryAfter])
            val remaining=(response.headers["X-RateLimit-Remaining"]?:response.headers["RateLimit-Remaining"])?.trim()?.toIntOrNull()
            gates.answered(host,queue,response.statusCode.value,retry,remaining)
            val channel=response.body as? ByteReadChannel?:throw IOException("Invalid lyrics body")
            val limit=1_000_000
            val wire=channel.readRemaining(limit.toLong()+1).readByteArray()
            if(wire.size>limit){channel.cancel(IOException("Lyrics body exceeds limit"));throw IOException("Lyrics body exceeds limit")}
            val decoded=when(response.headers[HttpHeaders.ContentEncoding]?.trim()?.lowercase().orEmpty()){
                "","identity"->wire
                "gzip"->GZIPInputStream(ByteArrayInputStream(wire)).use{it.readNBytes(limit+1)}
                "deflate"->InflaterInputStream(ByteArrayInputStream(wire)).use{it.readNBytes(limit+1)}
                else->throw IOException("Unsupported lyrics encoding")
            }
            if(decoded.size>limit)throw IOException("Decoded lyrics body exceeds limit")
            val headers=Headers.build{response.headers.forEach{name,values->if(name.lowercase() !in setOf("content-encoding","content-length","transfer-encoding","set-cookie","content-md5","etag"))appendAll(name,values)};append(HttpHeaders.ContentLength,decoded.size.toString())}
            HttpResponseData(response.statusCode,response.requestTime,headers,response.version,ByteReadChannel(decoded),response.callContext)
        }
    }
}

internal class LyricsHttpTransport(engine:HttpClientEngine=CIO.create{},gates:LyricsRequestGates=LyricsRequestGates()):AutoCloseable {
    private val engine=LyricsHttpEngine(engine,gates)
    private val json=Json{ignoreUnknownKeys=true;explicitNulls=false;encodeDefaults=true}
    private val client=HttpClient(this.engine){
        followRedirects=false;expectSuccess=false
        install(HttpTimeout){requestTimeoutMillis=15_000;connectTimeoutMillis=8_000;socketTimeoutMillis=15_000}
        install(ContentNegotiation){json(json)}
    }
    private val tube=InnerTube(client)
    suspend fun request(url:String,parameters:Map<String,String> = emptyMap(),raw:Boolean=false):JsonElement? {
        val response=client.get(url){parameters.forEach{(key,value)->this.url.parameters.append(key,value)};header(HttpHeaders.Accept,if(raw)"application/ttml+xml, application/xml, text/xml"else "application/json");header(HttpHeaders.UserAgent,"RiffDesktop/0.1.0 (+https://github.com/leovaldez2k22/riff)");if(this.url.host=="music.163.com")header(HttpHeaders.Referrer,"https://music.163.com/")}
        return body(response,raw)
    }
    private suspend fun body(response:HttpResponse,raw:Boolean=false):JsonElement? {
        // NET-05: an answered miss still owns a body channel; release it rather than leaving the response half-read.
        // Android treats Better Lyrics' keyless 401 as an answered cache miss, not an outage.
        if(response.status.value in setOf(204,404)||(response.status.value==401&&response.request.url.host=="api.betterlyrics.org")){
            response.bodyAsChannel().cancel();return null
        }
        if(response.status.value !in 200..299){response.bodyAsChannel().cancel();throw IOException("Lyrics HTTP ${response.status.value}")}
        val channel=response.bodyAsChannel()
        val bytes=channel.readRemaining(1_000_001).readByteArray()
        if(bytes.size>1_000_000){channel.cancel(IOException("Lyrics body exceeds limit"));throw IOException("Lyrics body exceeds limit")}
        val text=bytes.toString(Charsets.UTF_8)
        if(text.isBlank())return null
        return if(raw)JsonPrimitive(text)else json.parseToJsonElement(text)
    }
    suspend fun youtube(query:LyricsQuery):LyricsSourceAnswer {
        val id=query.videoId?.takeIf{it.matches(Regex("[A-Za-z0-9_-]{11}"))}?:return LyricsSourceAnswer()
        val next=body(tube.next(YouTubeClient.WEB_REMIX,videoId=id))?:return LyricsSourceAnswer()
        fun lyricsId(value:JsonElement,depth:Int=0):String? {
            if(depth>64)return null
            return when(value){
                is JsonObject->(value["browseId"] as? JsonPrimitive)?.contentOrNull?.takeIf{it.startsWith("MPLY")&&it.length<=300}?:value.values.firstNotNullOfOrNull{lyricsId(it,depth+1)}
                is JsonArray->value.firstNotNullOfOrNull{lyricsId(it,depth+1)}
                else->null
            }
        }
        val browse=lyricsId(next)?:return LyricsSourceAnswer()
        val request=buildJsonObject{put("browseId",browse);putJsonObject("context"){putJsonObject("client"){put("clientName","ANDROID_MUSIC");put("clientVersion","7.21.50");put("hl",tube.locale.hl);put("gl",tube.locale.gl)}}}
        val timed=try{body(client.post("https://music.youtube.com/youtubei/v1/browse"){contentType(ContentType.Application.Json);setBody(request)})}catch(cancel:kotlinx.coroutines.CancellationException){throw cancel}catch(_:Exception){null}
        val parsed=timed?.let{parseYoutubeLyrics(it,query.track.durationMs)}
        val selected=if(parsed?.timed==true)timed else {
            val web=body(tube.browse(YouTubeClient.WEB_REMIX,browseId=browse,setLogin=false))
            if(web?.let{parseYoutubeLyrics(it,query.track.durationMs)}!=null)web else timed
        }?:return LyricsSourceAnswer()
        return LyricsSourceAnswer(LyricsCandidate(id,query.track.title,query.track.artist,query.track.durationMs,selected.toString(),"youtube","YouTube Music","https://music.youtube.com/watch?v=$id"))
    }
    override fun close(){client.close();engine.close()}
}
