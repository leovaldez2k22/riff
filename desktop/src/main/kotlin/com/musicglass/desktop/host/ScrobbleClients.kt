package com.musicglass.desktop

import java.net.URI
import java.net.URLEncoder
import java.net.http.*
import java.time.Duration
import java.security.MessageDigest
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

internal data class ScrobbleReply(val code:Int,val body:String,val waitS:Long?=null)
internal fun interface ScrobbleHttp {suspend fun call(url:String,headers:Map<String,String>,body:String?,contentType:String?):ScrobbleReply}
internal fun scrobbleDestination(uri:URI)=uri.scheme=="https"&&uri.userInfo==null&&uri.port==-1&&uri.rawFragment==null&&uri.rawQuery==null&&
    ((uri.host=="api.listenbrainz.org"&&uri.path in setOf("/1/validate-token","/1/submit-listens"))||(uri.host=="ws.audioscrobbler.com"&&uri.path=="/2.0/"))
internal fun scrobbleHttpClient():HttpClient=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build()
/** Dedicated credential-bearing client; exact destinations, no redirects/cookies and a streamed 64k-byte reply. */
internal class DesktopScrobbleHttp:ScrobbleHttp,AutoCloseable {
    private val client=lazy(::scrobbleHttpClient)
    override suspend fun call(url:String,headers:Map<String,String>,body:String?,contentType:String?):ScrobbleReply=runInterruptible(Dispatchers.IO){
        val uri=URI(url);require(scrobbleDestination(uri))
        val builder=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(25)).header("User-Agent","Riff/"+(DesktopBuildIdentity.version()?.toString()?:"desktop"))
        require(headers.keys.all{it=="Authorization"});headers.forEach{(k,v)->builder.header(k,v)}
        val request=if(body==null)builder.GET().build()else builder.header("Content-Type",contentType?:"application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build()
        val future=client.value.sendAsync(request,HttpResponse.BodyHandler<ByteArray>{BoundedMediaBody(64000)})
        try {val response=future.get(25,TimeUnit.SECONDS);ScrobbleReply(response.statusCode(),response.body().toString(Charsets.UTF_8),
            (response.headers().firstValue("X-RateLimit-Reset-In").orElse(null)?:response.headers().firstValue("Retry-After").orElse(null))?.trim()?.toLongOrNull())}
        catch(c:InterruptedException){throw c}catch(_:Exception){throw IOException("Scrobbling service unavailable")}
        finally{if(!future.isDone)future.cancel(true)}
    }
    override fun close(){if(client.isInitialized())client.value.shutdownNow()}
}
private fun jsonReply(text:String)=runCatching{Json.parseToJsonElement(text) as? JsonObject}.getOrNull()
private fun JsonObject?.text(k:String)=(this?.get(k) as? JsonPrimitive)?.contentOrNull
private fun JsonObject?.obj(k:String)=this?.get(k) as? JsonObject
private fun originUrl(p:ScrobblePlay)=p.videoId?.let{"https://music.youtube.com/watch?v=$it"}
internal class ListenBrainzClient(private val http:ScrobbleHttp):ScrobbleClient {
    private val base="https://api.listenbrainz.org/1/"
    private fun auth(token:String)=mapOf("Authorization" to "Token $token")
    suspend fun validate(token:String):String? {
        val reply=http.call(base+"validate-token",auth(token),null,null)
        if(reply.code!=200){if(reply.code in setOf(400,401))return null;throw IOException("ListenBrainz unavailable")}
        val o=jsonReply(reply.body)?:throw IOException("Unreadable ListenBrainz response")
        return if(o.text("valid")=="true")o.text("user_name")?.ifBlank{"ListenBrainz"}?:"ListenBrainz"else null
    }
    internal fun listen(p:ScrobblePlay,at:Boolean)=buildJsonObject {
        if(at)put("listened_at",p.startedAtMs/1000)
        put("track_metadata",buildJsonObject{put("artist_name",p.artist);put("track_name",p.title);if(p.album.isNotBlank())put("release_name",p.album)
            put("additional_info",buildJsonObject{put("duration_ms",p.durationMs);put("media_player","Riff");put("submission_client","Riff");put("submission_client_version",DesktopBuildIdentity.version()?.toString()?:"desktop")
                originUrl(p)?.let{put("origin_url",it);put("music_service","music.youtube.com")}
            })
        })
    }
    private suspend fun send(token:String,type:String,listens:List<JsonObject>)=http.call(base+"submit-listens",auth(token),buildJsonObject{put("listen_type",type);put("payload",JsonArray(listens))}.toString(),"application/json")
    override suspend fun submit(token:String,rows:List<ScrobblePlay>):ScrobbleOutcome {
        require(rows.size<=SCROBBLE_BATCH);if(rows.isEmpty())return ScrobbleOutcome();val ids=rows.map{it.id}.toSet()
        val reply=try{send(token,if(rows.size==1)"single"else"import",rows.map{listen(it,true)})}catch(c:CancellationException){throw c}catch(_:IOException){return ScrobbleOutcome(retry=ids)}
        return when {
            reply.code==200->if(jsonReply(reply.body).text("status")=="ok")ScrobbleOutcome(sent=ids)else ScrobbleOutcome(retry=ids)
            reply.code==401->ScrobbleOutcome(retry=ids,unauthorized=true)
            reply.code==429->ScrobbleOutcome(retry=ids,waitMs=(reply.waitS?:60).coerceIn(1,3600)*1000)
            reply.code==400&&rows.size>1->rows.fold(ScrobbleOutcome()){sum,row->if(sum.unauthorized||sum.waitMs!=null)sum.copy(retry=sum.retry+row.id)else {
                val one=submit(token,listOf(row));ScrobbleOutcome(sum.sent+one.sent,sum.refused+one.refused,sum.retry+one.retry,one.unauthorized,one.waitMs)
            }}
            reply.code in 400..499->ScrobbleOutcome(refused=ids)
            else->ScrobbleOutcome(retry=ids)
        }
    }
    override suspend fun nowPlaying(token:String,play:ScrobblePlay){try{send(token,"playing_now",listOf(listen(play,false)))}catch(c:CancellationException){throw c}catch(_:Exception){}}
}
internal class LastFmConfiguration(val key:String="",val secret:String="") {
    val available get()=key.isNotBlank()&&secret.isNotBlank()
    override fun toString()="LastFmConfiguration(available=$available)"
}
internal fun lastFmSignature(params:Map<String,String>,secret:String):String {
    val text=params.filterKeys{it!="format"&&it!="callback"}.toSortedMap().entries.joinToString(""){it.key+it.value}+secret
    return MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
}
internal class LastFmClient(private val config:LastFmConfiguration,private val http:ScrobbleHttp):ScrobbleClient {
    val available get()=config.available
    private fun encode(s:String)=URLEncoder.encode(s,Charsets.UTF_8)
    private suspend fun call(params:Map<String,String>):Pair<ScrobbleReply,JsonObject?> {
        check(available){"Last.fm is not configured"}
        val all=params+("api_key" to config.key);val signed=all+("api_sig" to lastFmSignature(all,config.secret))+("format" to "json")
        val reply=http.call("https://ws.audioscrobbler.com/2.0/",emptyMap(),signed.entries.joinToString("&"){encode(it.key)+"="+encode(it.value)},"application/x-www-form-urlencoded")
        return reply to jsonReply(reply.body)
    }
    suspend fun requestToken():String?=call(mapOf("method" to "auth.getToken")).let{(r,o)->if(r.code==200)o.text("token")?.takeIf{it.isNotBlank()&&it.length<=200}else null}
    fun authorizeUrl(token:String)="https://www.last.fm/api/auth/?api_key=${encode(config.key)}&token=${encode(token)}"
    suspend fun session(token:String):Pair<String,String>? {
        val (r,o)=call(mapOf("method" to "auth.getSession","token" to token));if(r.code!=200)return null
        val session=o.obj("session");val sk=session.text("key")?.takeIf{it.isNotBlank()&&it.length<=4096}?:return null
        return (session.text("name")?.takeIf{it.isNotBlank()}?:"Last.fm") to sk
    }
    override suspend fun submit(token:String,rows:List<ScrobblePlay>):ScrobbleOutcome {
        require(rows.size<=SCROBBLE_BATCH);if(rows.isEmpty())return ScrobbleOutcome();val ids=rows.map{it.id}.toSet()
        val params=linkedMapOf("method" to "track.scrobble","sk" to token)
        rows.forEachIndexed{i,p->params["artist[$i]"]=p.artist;params["track[$i]"]=p.title;params["timestamp[$i]"]=(p.startedAtMs/1000).toString();params["duration[$i]"]=(p.durationMs/1000).toString();if(p.album.isNotBlank())params["album[$i]"]=p.album}
        val (reply,o)=try{call(params)}catch(c:CancellationException){throw c}catch(_:IOException){return ScrobbleOutcome(retry=ids)}
        val error=o.text("error")?.toIntOrNull()?:0
        return when {
            error==9||error==4->ScrobbleOutcome(retry=ids,unauthorized=true)
            error==29||reply.code==429->ScrobbleOutcome(retry=ids,waitMs=(reply.waitS?.coerceIn(1,3600)?.times(1000))?:5*60_000L)
            error!=0->ScrobbleOutcome(retry=ids,waitMs=if(error==11||error==16)null else 60*60_000L)
            reply.code!=200->ScrobbleOutcome(retry=ids)
            else->{
                val result=o.obj("scrobbles");val raw=result?.get("scrobble");val list=when(raw){is JsonArray->raw;is JsonObject->JsonArray(listOf(raw));else->null}
                if(list==null||list.size!=rows.size||list.any{((it as? JsonObject).obj("ignoredMessage").text("code")?.toIntOrNull()?:-1)<0})ScrobbleOutcome(retry=ids)
                else {val ignored=rows.indices.filter{(list[it] as? JsonObject).obj("ignoredMessage").text("code")!="0"}.map{rows[it].id}.toSet();ScrobbleOutcome(sent=ids-ignored,refused=ignored)}
            }
        }
    }
    override suspend fun nowPlaying(token:String,play:ScrobblePlay){try{call(mapOf("method" to "track.updateNowPlaying","sk" to token,"artist" to play.artist,"track" to play.title,"duration" to (play.durationMs/1000).toString())+(if(play.album.isNotBlank())mapOf("album" to play.album)else emptyMap()))}catch(c:CancellationException){throw c}catch(_:Exception){}}
}
