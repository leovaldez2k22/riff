package com.musicglass.desktop

import io.ktor.client.engine.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.utils.io.*
import kotlinx.io.readByteArray
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream

/** Android's original/non-DRC response policy, applied before the actual extractor ranks formats. */
@OptIn(io.ktor.utils.io.InternalAPI::class)
internal class DesktopOriginalAudioTransport(private val delegate:HttpClientEngine):HttpClientEngineBase("riff-original-audio") {
    override val config get()=delegate.config
    override val dispatcher get()=delegate.dispatcher
    override val supportedCapabilities get()=delegate.supportedCapabilities
    val compressedPresent=AtomicLong()
    val compressedRemoved=AtomicLong()
    override fun close(){super.close();delegate.close()}
    override suspend fun execute(data:HttpRequestData):HttpResponseData {
        val response=delegate.execute(data)
        val host=data.url.host
        if(!(host=="youtube.com"||host.endsWith(".youtube.com")||host=="youtubei.googleapis.com")||
            !data.url.encodedPath.endsWith("/player")||response.statusCode.value !in 200..299)return response
        val channel=response.body as? ByteReadChannel?:return response
        val limit=8*1024*1024
        val bytes=channel.readRemaining(limit.toLong()+1).readByteArray()
        if(bytes.size>limit){channel.cancel(IOException("Provider player response exceeds limit"));throw IOException("Provider player response exceeds limit")}
        val encoding=response.headers[HttpHeaders.ContentEncoding]?.trim()?.lowercase().orEmpty()
        val decoded=when(encoding){
            "","identity"->bytes
            "gzip"->GZIPInputStream(ByteArrayInputStream(bytes)).use{it.readNBytes(limit+1)}
            "deflate"->InflaterInputStream(ByteArrayInputStream(bytes)).use{it.readNBytes(limit+1)}
            else->throw IOException("Unsupported player response encoding")
        }
        if(decoded.size>limit)throw IOException("Decoded player response exceeds limit")
        val filtered=originalAudioPlayerResponse(decoded.toString(Charsets.UTF_8)){present,removed->
            compressedPresent.addAndGet(present.toLong());compressedRemoved.addAndGet(removed.toLong())
        }.toByteArray(Charsets.UTF_8)
        if(filtered.size>limit)throw IOException("Filtered player response exceeds limit")
        val headers=Headers.build{
            response.headers.forEach{name,values->if(name.lowercase() !in setOf("content-length","content-encoding","transfer-encoding","etag","content-md5","digest"))appendAll(name,values)}
            append(HttpHeaders.ContentLength,filtered.size.toString())
        }
        return HttpResponseData(response.statusCode,response.requestTime,headers,response.version,ByteReadChannel(filtered),response.callContext)
    }
}
