package com.musicglass.data

import kotlinx.serialization.json.*

class LyricsCacheRepository(private val store:SqliteLibraryRepository){
    data class Entry(val payload:String,val fetchedMs:Long)
    fun get(scope:String,track:String):Entry?=store.query("SELECT payload,fetched_ms FROM lyrics_cache WHERE scope=? AND track_id=?",Scopes.validate(scope),track){Entry(it.getString(1),it.getLong(2))}.singleOrNull()
    fun put(scope:String,track:String,payload:String,fetchedMs:Long=System.currentTimeMillis())=store.transaction{
        require(payload.length<=2*1024*1024)
        execute("INSERT INTO lyrics_cache VALUES(?,?,?,?,?) ON CONFLICT(scope,track_id) DO UPDATE SET format=excluded.format,payload=excluded.payload,fetched_ms=excluded.fetched_ms",Scopes.validate(scope),track,"document-v1",payload,fetchedMs)
        execute("DELETE FROM lyrics_cache WHERE scope=? AND rowid IN(SELECT rowid FROM lyrics_cache WHERE scope=? ORDER BY fetched_ms DESC LIMIT -1 OFFSET 5000)",scope,scope)
    }

    companion object {
        fun documentId(scope:String,track:String,payload:String):String {
            val json=Json.parseToJsonElement(payload).jsonObject
            val bytes=listOf(scope,track,"format","source","url","raw").mapIndexed{index,key->if(index<2)key else json.getValue(key).jsonPrimitive.content}.joinToString("\u0000").toByteArray(Charsets.UTF_8)
            return java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
        }
    }
    /** Validate and update in one transaction so a late dialog cannot edit a replacement document. */
    fun setPreferences(scope:String,track:String,documentId:String,offsetMs:Long,romanMode:String):Entry=store.transaction {
        require(offsetMs in -5000..5000 && romanMode in setOf("Original","Romanized","Both"))
        val entry=checkNotNull(this@LyricsCacheRepository.get(scope,track)){"No lyrics document selected"}
        check(documentId==Companion.documentId(scope,track,entry.payload)){"Lyrics changed; reopen the timing tools"}
        val payload=Json.parseToJsonElement(entry.payload).jsonObject.toMutableMap().apply{
            put("offset",JsonPrimitive(offsetMs));put("romanMode",JsonPrimitive(romanMode));put("romanized",JsonPrimitive(romanMode!="Original"))
        }
        this@LyricsCacheRepository.put(scope,track,JsonObject(payload).toString(),entry.fetchedMs)
        checkNotNull(this@LyricsCacheRepository.get(scope,track))
    }
    fun setOffset(scope:String,track:String,documentId:String,offsetMs:Long):Entry=store.transaction {
        val entry=checkNotNull(this@LyricsCacheRepository.get(scope,track));val json=Json.parseToJsonElement(entry.payload).jsonObject
        setPreferences(scope,track,documentId,offsetMs,json["romanMode"]?.jsonPrimitive?.content?:"Original")
    }
}
