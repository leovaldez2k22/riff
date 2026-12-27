package com.musicglass.desktop

import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.*

internal sealed interface DurableAudioSource {
    val key:String
    data class Local(override val key:String,val bytes:Long,val modified:Long,val sha256:String):DurableAudioSource
    data class Provider(override val key:String,val scope:String="anonymous"):DurableAudioSource { init { checkedAudioScope(scope) } }
}
/**
 * Describes a playable source. A local file is hashed, unless [prior] is a [DurableAudioSource.Local] for the same
 * canonical path with the same size and modified time: then its `sha256` is reused and the file is not read
 * (PLAN.md Task 2.2). Pass a prior only when this process has hashed that file itself; see [syncedAudioSource].
 * [openStream] exists for tests.
 */
internal fun describeAudioSource(key:String,prior:DurableAudioSource?=null,openStream:(File)->java.io.InputStream={it.inputStream()}):DurableAudioSource {
    if(key.startsWith("youtube:")) {require(key.removePrefix("youtube:").matches(Regex("[A-Za-z0-9_-]{11}")));return DurableAudioSource.Provider(key)}
    if(stationKeyId(key)!=null||JellyfinId.of(key)!=null)return DurableAudioSource.Provider(key)
    val file=if(key.startsWith("file:"))File(java.net.URI(key)) else File(key)
    require(file.isFile){"Saved audio file is unavailable"}
    // Read size and time before hashing: a write during the hash then leaves a stale time, so the next sync re-hashes.
    val canonical=file.canonicalPath;val bytes=file.length();val modified=file.lastModified()
    if(prior is DurableAudioSource.Local&&prior.key==canonical&&prior.bytes==bytes&&prior.modified==modified)return prior
    val digest=MessageDigest.getInstance("SHA-256")
    openStream(file).use { input->val buffer=ByteArray(65536);while(true){val n=input.read(buffer);if(n<0)break;digest.update(buffer,0,n)} }
    return DurableAudioSource.Local(canonical,bytes,modified,digest.digest().joinToString(""){"%02x".format(it)})
}

/** Same audio: for a local file, the same path, size and hash; a new modified time alone is not a change. */
internal fun DurableAudioSource.sameContent(other:DurableAudioSource):Boolean=
    if(this is DurableAudioSource.Local&&other is DurableAudioSource.Local)key==other.key&&bytes==other.bytes&&sha256==other.sha256 else this==other

/**
 * The descriptor for a queued source during a queue sync. [trusted] means this process already hashed the file
 * (at import or an earlier sync), so an unchanged size and time skip the read. Untrusted priors, such as those
 * restored from the saved session, are verified in full. Throws the existing error if the audio really changed.
 */
internal fun syncedAudioSource(key:String,prior:DurableAudioSource?,trusted:Boolean,describe:(String,DurableAudioSource?)->DurableAudioSource):DurableAudioSource{
    val actual=describe(key,prior?.takeIf{trusted})
    check(prior==null||prior.sameContent(actual)){"Audio file changed since import; remove and import it again"}
    return actual
}
internal fun DurableAudioSource.toJson():JsonObject=buildJsonObject {
    put("version",1);put("key",key)
    when(val source=this@toJson){
        is DurableAudioSource.Local->{put("kind","local");put("bytes",source.bytes);put("modified",source.modified);put("sha256",source.sha256)}
        is DurableAudioSource.Provider->{put("kind","provider");put("scope",source.scope)}
    }
}
internal fun sourceFromJson(json:JsonObject):DurableAudioSource {
    require(json.getValue("version").jsonPrimitive.int==1)
    val key=json.getValue("key").jsonPrimitive.content
    return when(json.getValue("kind").jsonPrimitive.content){
        "local"->DurableAudioSource.Local(key,json.getValue("bytes").jsonPrimitive.long,json.getValue("modified").jsonPrimitive.long,json.getValue("sha256").jsonPrimitive.content.also{require(it.matches(Regex("[0-9a-f]{64}")))})
        "provider"->DurableAudioSource.Provider(key,json.getValue("scope").jsonPrimitive.content.also{checkedAudioScope(it)})
        else->error("Unknown durable audio source")
    }
}

internal fun checkedAudioScope(scope:String):String=com.musicglass.data.Scopes.validate(scope).also { require(it=="anonymous"||it.startsWith("account_")) { "Invalid audio owner" } }
internal fun audioSourceKey(song:SongItem):String=if(song.playbackSource.startsWith("youtube:")&&song.scope.startsWith("account_")) "${checkedAudioScope(song.scope)}|${song.playbackSource}" else song.playbackSource
internal fun DurableAudioSource.storageKey():String=if(this is DurableAudioSource.Provider&&scope!="anonymous") "$scope|$key" else key
// Desktop live streams (owner, 27 November 2026): a live station gets its own ticket and route; songs are unchanged.
internal fun audioTicket(song:SongItem):String=stationKeyId(song.playbackSource)?.let(::stationTicket)?:JellyfinId.of(song.playbackSource)?.ticket?:if(song.isLive&&song.playbackSource.startsWith("youtube:")) liveTicket(song.playbackSource.removePrefix("youtube:")) else if(song.playbackSource.startsWith("youtube:")&&song.scope.startsWith("account_")) "riff-music:${checkedAudioScope(song.scope)}:${song.playbackSource.removePrefix("youtube:")}" else song.playbackSource
internal fun accountAudioTicket(value:String):Pair<String,String>? {
    if(!value.startsWith("riff-music:"))return null
    val parts=value.split(':');require(parts.size==3);checkedAudioScope(parts[1]);require(parts[1].startsWith("account_")&&parts[2].matches(Regex("[A-Za-z0-9_-]{11}")))
    return parts[1] to parts[2]
}
