package com.musicglass.data

/** Tokens and API secrets never enter these tables. Payload contains only the bounded play metadata. */
data class ScrobblePendingRecord(val id:String,val scope:String,val startedMs:Long,val payload:String,val attempts:Int=0,val notBefore:Long=0)
class ScrobbleRepository(private val store:SqliteLibraryRepository,private val now:()->Long=System::currentTimeMillis) {
    companion object {const val KEEP_MS=7L*24*60*60*1000;const val LIMIT=500}
    private fun validateService(s:String)=s.also{require(it in setOf("listenbrainz","lastfm"))}
    fun rows(service:String):List<ScrobblePendingRecord> = store.query("SELECT * FROM scrobble_pending WHERE service=? AND started_ms BETWEEN ? AND ? ORDER BY rowid",validateService(service),now()-KEEP_MS,now()+KEEP_MS){ScrobblePendingRecord(it.getString("id"),it.getString("scope"),it.getLong("started_ms"),it.getString("payload"),it.getInt("attempts"),it.getLong("not_before"))}
    fun add(service:String,row:ScrobblePendingRecord):Boolean=store.transaction(durable=true){
        validateService(service);Scopes.validate(row.scope);require(row.id.length in 1..128&&row.payload.toByteArray().size<=16000)
        execute("DELETE FROM scrobble_pending WHERE service=? AND (started_ms<? OR started_ms>?)",service,now()-KEEP_MS,now()+KEEP_MS)
        if(query("SELECT 1 FROM scrobble_pending WHERE service=? AND id=?",service,row.id){true}.isNotEmpty())return@transaction false
        execute("INSERT INTO scrobble_pending VALUES(?,?,?,?,?,?,?)",service,row.id,row.scope,row.startedMs,row.payload,row.attempts,row.notBefore)
        execute("DELETE FROM scrobble_pending WHERE service=? AND rowid NOT IN(SELECT rowid FROM scrobble_pending WHERE service=? ORDER BY rowid DESC LIMIT 500)",service,service);true
    }
    fun due(service:String,limit:Int=50):List<ScrobblePendingRecord> {require(limit in 1..500);store.transaction(durable=true){execute("DELETE FROM scrobble_pending WHERE service=? AND (started_ms<? OR started_ms>?)",validateService(service),now()-KEEP_MS,now()+KEEP_MS)};return rows(service).filter{it.notBefore<=now()}.take(limit)}
    fun remove(service:String,ids:Collection<String>)=store.transaction(durable=true){ids.forEach{execute("DELETE FROM scrobble_pending WHERE service=? AND id=?",validateService(service),it)}}
    fun later(service:String,ids:Collection<String>,waitMs:Long)=store.transaction(durable=true){ids.forEach{execute("UPDATE scrobble_pending SET attempts=attempts+1,not_before=? WHERE service=? AND id=?",now()+waitMs.coerceIn(0,KEEP_MS),validateService(service),it)}}
    fun clear(service:String)=store.transaction(durable=true){execute("DELETE FROM scrobble_pending WHERE service=?",validateService(service))}
    /** Used by account-local-data deletion; connection remains the device's. No other owner is touched. */
    fun clearScope(scope:String):Int=store.transaction(durable=true){execute("DELETE FROM scrobble_pending WHERE scope=?",Scopes.validate(scope))}
    fun preferences():Map<String,String> = store.query("SELECT key,value FROM scrobble_preference"){it.getString(1) to it.getString(2)}.toMap()
    fun preference(key:String):String?=store.query("SELECT value FROM scrobble_preference WHERE key=?",key){it.getString(1)}.singleOrNull()
    fun set(key:String,value:String?)=store.transaction(durable=true){require(key.matches(Regex("[a-z_]{1,64}")));require(value==null||value.length<=200);if(value==null)execute("DELETE FROM scrobble_preference WHERE key=?",key)else execute("INSERT INTO scrobble_preference VALUES(?,?) ON CONFLICT(key) DO UPDATE SET value=excluded.value",key,value)}
    fun disconnect(service:String)=store.transaction(durable=true){validateService(service);execute("DELETE FROM scrobble_pending WHERE service=?",service);execute("DELETE FROM scrobble_preference WHERE key IN(?,?,?,?,?)",service+"_user",service+"_on",service+"_broken",service+"_configured",service+"_pause")}
}
