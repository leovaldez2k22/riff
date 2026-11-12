package com.musicglass.data

import kotlinx.serialization.json.*

/** Stable provider identities only. Names never participate in matching. */
data class NeverPlayEntry(val key:String,val artist:Boolean,val name:String="",val at:Long=0)
const val NEVER_PLAY_LIMIT=1000
const val NEVER_PLAY_SKIP_LIMIT=50
fun neverPlayValid(entry:NeverPlayEntry)=(if(entry.artist)Regex("UC[A-Za-z0-9_-]{10,40}")else Regex("[A-Za-z0-9_-]{11}")).matches(entry.key)
fun encodeNeverPlay(entries:List<NeverPlayEntry>)=buildJsonArray{entries.forEach{e->add(buildJsonObject{put("key",e.key);put("artist",e.artist);put("name",e.name.take(180));put("at",e.at)})}}.toString()
fun decodeNeverPlay(raw:String?):List<NeverPlayEntry> = runCatching{
    Json.parseToJsonElement(raw?:"[]").jsonArray.mapNotNull{node->(node as? JsonObject)?.let{o->
        NeverPlayEntry((o["key"] as? JsonPrimitive)?.contentOrNull?:return@let null,(o["artist"] as? JsonPrimitive)?.booleanOrNull?:false,(o["name"] as? JsonPrimitive)?.contentOrNull.orEmpty().take(180),(o["at"] as? JsonPrimitive)?.longOrNull?:0)
    }}.filter(::neverPlayValid).distinctBy{it.artist to it.key}.takeLast(NEVER_PLAY_LIMIT)
}.getOrDefault(emptyList())
class NeverPlaySet(entries:List<NeverPlayEntry>){
    private val songs=entries.filter{!it.artist}.mapTo(hashSetOf()){it.key}
    private val artists=entries.filter{it.artist}.mapTo(hashSetOf()){it.key}
    val isEmpty get()=songs.isEmpty()&&artists.isEmpty()
    fun blocks(videoId:String?,artistId:String?)=(videoId!=null&&videoId in songs)||(artistId!=null&&artistId in artists)
}
fun neverPlayNext(from:Int,count:Int,blocked:(Int)->Boolean):Int{
    var index=from+1;var skipped=0
    while(index<count&&skipped<NEVER_PLAY_SKIP_LIMIT){if(!blocked(index))return index;index++;skipped++}
    return -1
}
class NeverPlayRepository(private val store:SqliteLibraryRepository){
    fun entries(scope:String):List<NeverPlayEntry> = store.query("SELECT * FROM never_play WHERE scope=? ORDER BY rowid",Scopes.validate(scope)){NeverPlayEntry(it.getString("id"),it.getString("kind")=="artist",it.getString("name"),it.getLong("added_at"))}
    fun contains(scope:String,key:String,artist:Boolean)=entries(scope).any{it.key==key&&it.artist==artist}
    fun add(scope:String,entry:NeverPlayEntry){if(!neverPlayValid(entry))return;store.transaction(durable=true){
        execute("DELETE FROM never_play WHERE scope=? AND kind=? AND id=?",Scopes.validate(scope),if(entry.artist)"artist"else"song",entry.key)
        execute("INSERT INTO never_play VALUES(?,?,?,?,?)",scope,if(entry.artist)"artist"else"song",entry.key,entry.name.take(180),entry.at.coerceAtLeast(0))
        execute("DELETE FROM never_play WHERE scope=? AND rowid NOT IN(SELECT rowid FROM never_play WHERE scope=? ORDER BY rowid DESC LIMIT ?)",scope,scope,NEVER_PLAY_LIMIT)
    }}
    /** Import preserves existing entries, admitting only the remaining per-owner capacity. */
    fun addAll(scope:String,entries:List<NeverPlayEntry>):Int=store.transaction(durable=true){
        val kept=this@NeverPlayRepository.entries(scope);val seen=kept.mapTo(hashSetOf()){it.artist to it.key}
        val fresh=entries.filter{neverPlayValid(it)&&seen.add(it.artist to it.key)}.take((NEVER_PLAY_LIMIT-kept.size).coerceAtLeast(0))
        fresh.forEach{add(scope,it)};fresh.size
    }
    fun remove(scope:String,key:String,artist:Boolean)=store.transaction(durable=true){execute("DELETE FROM never_play WHERE scope=? AND kind=? AND id=?",Scopes.validate(scope),if(artist)"artist"else"song",key)}
    fun clear(scope:String)=store.transaction(durable=true){execute("DELETE FROM never_play WHERE scope=?",Scopes.validate(scope))}
}
