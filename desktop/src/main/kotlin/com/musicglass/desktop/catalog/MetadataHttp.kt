package com.musicglass.desktop

import java.net.URI
import java.net.http.*
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*

internal data class MetadataReply(val status:Int, val body:ByteArray, val retryAfter:String?=null)
internal fun metadataDestination(uri:URI):Boolean = uri.scheme=="https" && uri.userInfo==null && uri.fragment==null && uri.port==-1 && uri.toString().length<=8192 && when(uri.host) {
    "musicbrainz.org" -> Regex("/ws/2/(artist|recording|work|release)(/[A-Za-z0-9-]{1,64})?/?").matches(uri.rawPath)
    "www.wikidata.org" -> uri.rawPath=="/w/api.php"
    else -> uri.host?.matches(Regex("[a-z]{2,3}\\.wikipedia\\.org"))==true && uri.rawPath.startsWith("/api/rest_v1/page/summary/") && uri.rawPath.removePrefix("/api/rest_v1/page/summary/").let { it.isNotBlank() && '/' !in it && it !in listOf(".","..") }
}
/** A much covered song lists hundreds of recordings under its work. */
private fun metadataLimit(uri:URI)=if(uri.host=="musicbrainz.org"&&uri.rawPath.startsWith("/ws/2/work/"))4*1024*1024 else 512*1024
/** Isolated public-metadata client. Injectable exchange is the fake HTTP engine used by tests. */
internal class MetadataHttp(private val exchange:(suspend(URI)->MetadataReply)?=null, private val gate:MusicBrainzGate=MusicBrainzGate.shared):AutoCloseable {
    private val client=lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build() }
    val requests=java.util.concurrent.atomic.AtomicLong()
    suspend fun read(uri:URI):String {
        require(metadataDestination(uri)) { "Unapproved background destination" }
        requests.incrementAndGet()
        var reply=ask(uri)
        // MusicBrainz turns some requests away when it is busy (503) and says to come back in a second; Riff does, up to eight times.
        var again=0
        while(reply.status==503&&uri.host=="musicbrainz.org"&&again++<8){
            delay(((reply.retryAfter?.toLongOrNull()?:1L).coerceIn(1L,5L))*1000L);gate.awaitTurn();reply=ask(uri)
        }
        if(reply.status==429 && uri.host=="musicbrainz.org")gate.coolDown(lyricsRetryAfterMs(reply.retryAfter))
        check(reply.status==200) { "Public metadata HTTP ${reply.status}" }
        check(reply.body.size<=metadataLimit(uri)) { "Public metadata body too large" }
        return reply.body.toString(Charsets.UTF_8)
    }
    private suspend fun ask(uri:URI):MetadataReply = exchange?.invoke(uri) ?: runInterruptible(Dispatchers.IO) {
            val request=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15)).header("Accept","application/json")
                .header("User-Agent","RiffDesktop/${checkNotNull(DesktopBuildIdentity.version())} (https://github.com/leovaldez2k22/riff)").GET().build()
            val future=client.value.sendAsync(request,HttpResponse.BodyHandler<ByteArray> { BoundedMediaBody(metadataLimit(uri).toLong()) })
            try { val r=future.get(20,TimeUnit.SECONDS); MetadataReply(r.statusCode(),r.body(),r.headers().firstValue("Retry-After").orElse(null)) }
            finally { if(!future.isDone)future.cancel(true) }
        }
    override fun close() { if(client.isInitialized())client.value.shutdownNow() }
}
