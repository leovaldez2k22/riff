package com.musicglass.personal

import io.ktor.client.engine.*
import io.ktor.client.engine.okhttp.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.utils.io.*
import kotlinx.io.readByteArray

/** Only YouTube player JSON is filtered. Search, accounts, media bytes and live endpoints pass through. */
internal object OriginalAudioEngine:HttpClientEngineFactory<OkHttpConfig> {
    override fun create(block:OkHttpConfig.()->Unit):HttpClientEngine = OriginalAudioTransport(OkHttp.create {
        sharePlaybackConnections()
        config { eventListenerFactory(StartupDiagnostics.httpEvents(StartupDiagnostics.Kind.Provider)) }
        block()
    })
}
/** Why YouTube gives no stream, in its own word ("LOGIN_REQUIRED" is its check for robots), or null when it gives one. */
internal fun refusedStatus(raw:String):String? {
    val at=raw.indexOf("\"playabilityStatus\"");if(at<0) return if(raw.trimStart().startsWith("{")) null else "UNREADABLE"
    return STATUS.find(raw,at)?.groupValues?.get(1)?.takeIf {it!="OK"}
}
private val STATUS=Regex("\"status\"\\s*:\\s*\"([A-Z_]{1,40})\"")

@OptIn(io.ktor.utils.io.InternalAPI::class)
internal class OriginalAudioTransport(private val delegate:HttpClientEngine):HttpClientEngineBase("riff-original-audio") {
    /** Q18-091: where the counts of compressed copies go; the playback log once the session wires it. */
    @Volatile var onEvent:((String)->Unit)?=null
    /** What Watch changes in a question about a video before it is sent. */
    @Volatile var onNext:(()->NextRequestEdit?)?=null
    override val config get()=delegate.config
    override val dispatcher get()=delegate.dispatcher
    override val supportedCapabilities get()=delegate.supportedCapabilities
    override fun close() {super.close();delegate.close()}
    override suspend fun execute(data:HttpRequestData):HttpResponseData {
        val host=data.url.host
        val player=(host=="youtube.com" || host.endsWith(".youtube.com") || host=="youtubei.googleapis.com") && data.url.encodedPath.endsWith("/player")
        val response=delegate.execute(if(player) data.unpacked() else data.editedNext(onNext?.invoke()))
        if(!player || response.statusCode.value !in 200..299) return response
        val channel=response.body as? ByteReadChannel ?: return response
        val bytes=channel.readRemaining().readByteArray()
        val raw=bytes.toString(Charsets.UTF_8)
        refusedStatus(raw)?.let {onEvent?.invoke("player_refused client=${data.headers["X-YouTube-Client-Name"] ?: "none"} status=$it")}
        val filtered=originalAudioPlayerResponse(raw,PlaybackModes.wishes,{PictureSizes.learn(it);SoundTracks.learn(it);Edition.playerAnswered(it)}) {present,removed->onEvent?.invoke(compressedAudioEvent(present,removed))}.toByteArray(Charsets.UTF_8)
        val headers=Headers.build {
            response.headers.forEach {name,values->if(!name.equals(HttpHeaders.ContentLength,true)) appendAll(name,values)}
            append(HttpHeaders.ContentLength,filtered.size.toString())
        }
        return HttpResponseData(response.statusCode,response.requestTime,headers,response.version,ByteReadChannel(filtered),response.callContext)
    }
    /**
     * Asks for no packing of its own: OkHttp then packs and unpacks the answer unseen, and it can be read here. InnerTube's client
     * for whoever is not signed in asks for gzip itself (since 0.14.0), and would hand its answer over still packed.
     */
    private fun HttpRequestData.unpacked():HttpRequestData = if(headers[HttpHeaders.AcceptEncoding]==null) this else
        HttpRequestData(url,method,Headers.build {appendAll(this@unpacked.headers);remove(HttpHeaders.AcceptEncoding)},body,executionContext,attributes)
}
