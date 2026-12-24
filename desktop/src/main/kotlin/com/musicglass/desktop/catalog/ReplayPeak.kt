package com.musicglass.desktop

import java.net.URI
import java.net.http.*
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*

internal const val REPLAY_LOOKUP_AFTER_MS=5000L
internal const val REPLAY_SKIP_OPENING_MS=10000L
internal const val REPLAY_RESPONSE_LIMIT=4000000L
internal const val REPLAY_MISS_RETRY_MS=600000L
private val REPLAY_VIDEO_ID=Regex("[A-Za-z0-9_-]{11}")
/** One heatmap bucket: from [startMs] for [durationMs], with YouTube's 0–1 score. */
internal data class ReplayBucket(val startMs: Long, val durationMs: Long, val intensity: Double)

/**
 * The heatmap for [videoId] in a web `next` response: `frameworkUpdates.entityBatchUpdate.mutations[].payload.
 * macroMarkersListEntity` of type MARKER_TYPE_HEATMAP for that same video. Null when absent or malformed: buckets
 * must be finite, in order, not overlapping, scored 0–1, and inside the song ([durationMs], with 3 s to spare).
 */
internal fun parseReplayHeatmap(root: JsonElement, videoId: String, durationMs: Long): List<ReplayBucket>? {
    val mutations = (((root as? JsonObject)?.get("frameworkUpdates") as? JsonObject)?.get("entityBatchUpdate") as? JsonObject)
        ?.get("mutations") as? JsonArray ?: return null
    for (mutation in mutations.take(200)) {
        val entity = ((mutation as? JsonObject)?.get("payload") as? JsonObject)?.get("macroMarkersListEntity") as? JsonObject ?: continue
        if ((entity["externalVideoId"] as? JsonPrimitive)?.contentOrNull != videoId) continue
        val list = entity["markersList"] as? JsonObject ?: continue
        if ((list["markerType"] as? JsonPrimitive)?.contentOrNull != "MARKER_TYPE_HEATMAP") continue
        val markers = (list["markers"] as? JsonArray)?.takeIf { it.size in 2..1000 } ?: return null
        val buckets = markers.map { node ->
            val m = node as? JsonObject ?: return null
            val start = (m["startMillis"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: return null
            val length = (m["durationMillis"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: return null
            val score = (m["intensityScoreNormalized"] as? JsonPrimitive)?.doubleOrNull ?: return null
            if (start < 0 || length <= 0 || start > Long.MAX_VALUE-length || !score.isFinite() || score < 0 || score > 1) return null
            ReplayBucket(start, length, score)
        }
        if (buckets.zipWithNext().any { (a, b) -> b.startMs < a.startMs + a.durationMs }) return null
        if (durationMs > 0 && buckets.last().let { it.startMs + it.durationMs } > durationMs.coerceAtMost(Long.MAX_VALUE-3_000) + 3_000) return null
        return buckets
    }
    return null
}

/** The most replayed moment: the highest bucket after the opening, the earliest when tied; null when all are flat. */
internal fun replayPeakMs(buckets: List<ReplayBucket>): Long? {
    val candidates = buckets.filter { it.startMs >= REPLAY_SKIP_OPENING_MS }
    val top = candidates.maxOfOrNull { it.intensity } ?: return null
    if (top <= 0 || candidates.all { it.intensity == top }) return null
    return candidates.first { it.intensity == top }.startMs
}



/** Desktop's canonical youtube: ID and older yt: spelling; a downloaded path does not replace its ID. */
internal fun replayVideoId(mediaId:String):String?=mediaId.takeIf{it.startsWith("youtube:")||it.startsWith("yt:")}
    ?.substringAfter(':')?.takeIf(REPLAY_VIDEO_ID::matches)

internal val REPLAY_ENDPOINT=URI("https://www.youtube.com/youtubei/v1/next?prettyPrint=false")
internal fun replayDestination(uri:URI)=uri==REPLAY_ENDPOINT && uri.host=="www.youtube.com" && uri.userInfo==null && uri.port==-1
internal fun replayRequest(videoId:String):HttpRequest {
    require(REPLAY_VIDEO_ID.matches(videoId));check(replayDestination(REPLAY_ENDPOINT))
    val payload=buildJsonObject {
        put("context",buildJsonObject{put("client",buildJsonObject{
            put("clientName","WEB");put("clientVersion","2.20251015.01.00");put("hl","en");put("gl","US")
        })});put("videoId",videoId)
    }
    return HttpRequest.newBuilder(REPLAY_ENDPOINT).timeout(Duration.ofSeconds(20))
        .header("Origin","https://www.youtube.com").header("User-Agent","Mozilla/5.0 (Android) Riff")
        .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(payload.toString())).build()
}
internal fun replayHttpClient():HttpClient=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NEVER).build()
internal data class ReplayReply(val status:Int,val body:ByteArray)
/** This client is never the provider client; no CookieHandler or Authenticator, no redirect and a streamed byte bound. */
internal class ReplayNextHttp(private val exchange:(suspend(HttpRequest)->ReplayReply)?=null):AutoCloseable {
    private val client=lazy(::replayHttpClient)
    suspend fun read(videoId:String):String? {
        val request=replayRequest(videoId)
        val reply=exchange?.invoke(request)?:runInterruptible(Dispatchers.IO){
            val future=client.value.sendAsync(request,HttpResponse.BodyHandler<ByteArray>{BoundedMediaBody(REPLAY_RESPONSE_LIMIT)})
            try{val response=future.get(20,TimeUnit.SECONDS);ReplayReply(response.statusCode(),response.body())}
            finally{if(!future.isDone)future.cancel(true)}
        }
        return reply.body.takeIf{reply.status==200 && it.size<=REPLAY_RESPONSE_LIMIT}?.toString(Charsets.UTF_8)
    }
    override fun close(){if(client.isInitialized())client.value.shutdownNow()}
}
/** Android asks only with an active network. Check configured OS links locally; no connectivity probe or extra host. */
internal fun replayNetworkAvailable():Boolean=runCatching {
    java.net.NetworkInterface.networkInterfaces().use {links->links.anyMatch{link->
        link.isUp && !link.isLoopback && link.inetAddresses.asSequence().any{!it.isLoopbackAddress && !it.isLinkLocalAddress}
    }}
}.getOrDefault(false)

internal class ReplayPeaks(private val http:ReplayNextHttp=ReplayNextHttp(),private val online:()->Boolean=::replayNetworkAvailable,
    private val nowMs:()->Long={System.nanoTime()/1000000}):AutoCloseable {
    private data class Answer(val peak:Long?,val at:Long,val extras:SongExtras=SongExtras())
    private val answers=object:LinkedHashMap<String,Answer>(16,.75f,true){override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,Answer>?)=size>64}
    private val guard=Mutex()
    @Volatile private var closed=false
    fun cached(id:String):Pair<Long?,Boolean> = synchronized(answers){answers[id]?.let{it.peak to (it.peak!=null || !it.extras.empty || nowMs()-it.at<REPLAY_MISS_RETRY_MS)}?: (null to false)}
    /** What the same answer said besides; null until it was asked for. */
    fun extras(id:String):SongExtras? = synchronized(answers){answers[id]?.extras}
    suspend fun lookup(id:String,durationMs:Long):Long?=guard.withLock {
        if(closed || !REPLAY_VIDEO_ID.matches(id) || durationMs<=0)return@withLock null
        cached(id).let{(peak,known)->if(known)return@withLock peak}
        if(!online())return@withLock null
        val body=try{http.read(id)}catch(cancel:CancellationException){throw cancel}catch(_:Exception){null}
        currentCoroutineContext().ensureActive()
        val (peak,extras)=withContext(Dispatchers.Default){
            val root=body?.let{runCatching{Json.parseToJsonElement(it)}.getOrNull()}
            val heat=root?.let{runCatching{parseReplayHeatmap(it,id,durationMs)}.getOrNull()}
            val text=root?.let{runCatching{uploadText(it)}.getOrNull()}.orEmpty()
            heat?.let(::replayPeakMs) to SongExtras(heat?.let(::replayCurve).orEmpty(),mixParts(text,durationMs),uploadRights(text))
        }
        currentCoroutineContext().ensureActive()
        if(!closed)synchronized(answers){answers[id]=Answer(peak,nowMs(),extras)}
        peak
    }
    override fun close(){closed=true;http.close();synchronized(answers){answers.clear()}}
}
