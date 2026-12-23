package com.musicglass.data

import kotlinx.serialization.json.*

/** Disposable network documents, durable complete-download copies, and independent user preferences. */
class LyricsCacheRepository(private val store:SqliteLibraryRepository,private val nowMs:()->Long={System.currentTimeMillis()}){
    data class Entry(val payload:String,val fetchedMs:Long)
    data class Preferences(val offsetMs:Long=200,val romanMode:String="Original")
    companion object {
        const val MAX_DOCUMENTS=80
        const val MAX_PAYLOAD_BYTES=2*1024*1024
        const val NETWORK_LIFETIME_MS=7*86400_000L
        fun recordingKey(scope:String,track:String,title:String,artist:String,album:String,durationMs:Long):String=
            SqliteLibraryRepository.digest(listOf("hierarchy-v4",Scopes.validate(scope),track,title,artist,album,durationMs.toString()).joinToString("\u0000"))
        fun documentId(scope:String,track:String,payload:String):String {
            val json=Json.parseToJsonElement(payload).jsonObject
            val fields=listOf(scope,track,json["recordingKey"]?.jsonPrimitive?.content.orEmpty())+
                listOf("format","source","url","raw").map{json.getValue(it).jsonPrimitive.content}
            return java.security.MessageDigest.getInstance("SHA-256").digest(fields.joinToString("\u0000").toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
        }
    }
    fun get(scope:String,track:String):Entry?=store.query("SELECT payload,fetched_ms FROM lyrics_cache WHERE scope=? AND track_id=?",Scopes.validate(scope),track){Entry(it.getString(1),it.getLong(2))}.singleOrNull()
    fun downloaded(scope:String,track:String):Entry?=store.query("""SELECT l.payload,l.fetched_ms FROM downloaded_lyrics l
        JOIN download_job d ON d.scope=l.scope AND d.track_id=l.track_id AND d.sha256=l.audio_sha256
        WHERE l.scope=? AND l.track_id=? AND d.state='Complete'""",Scopes.validate(scope),track){Entry(it.getString(1),it.getLong(2))}.singleOrNull()
    fun networkFetchedAt(scope:String,track:String):Long?=store.query("SELECT fetched_ms FROM lyrics_cache WHERE scope=? AND track_id=?",Scopes.validate(scope),track){it.getLong(1)}.singleOrNull()
    fun downloadFetchedAt(scope:String,track:String):Long?=store.query("""SELECT l.fetched_ms FROM downloaded_lyrics l
        JOIN download_job d ON d.scope=l.scope AND d.track_id=l.track_id AND d.sha256=l.audio_sha256
        WHERE l.scope=? AND l.track_id=? AND d.state='Complete'""",Scopes.validate(scope),track){it.getLong(1)}.singleOrNull()
    fun preferences(scope:String,track:String):Preferences?=store.query("SELECT offset_ms,roman_mode FROM lyrics_preferences WHERE scope=? AND track_id=?",Scopes.validate(scope),track){Preferences(it.getLong(1),it.getString(2))}.singleOrNull()
    fun checkedAt(scope:String,track:String,recordingKey:String):Long?=store.query("SELECT checked_ms FROM lyrics_retry WHERE scope=? AND track_id=? AND recording_key=?",Scopes.validate(scope),track,recordingKey){it.getLong(1)}.singleOrNull()
    fun markChecked(scope:String,track:String,recordingKey:String,nowMs:Long)=store.transaction {
        execute("INSERT INTO lyrics_retry VALUES(?,?,?,?) ON CONFLICT(scope,track_id) DO UPDATE SET recording_key=excluded.recording_key,checked_ms=excluded.checked_ms",Scopes.validate(scope),track,recordingKey,nowMs)
        execute("DELETE FROM lyrics_retry WHERE scope=? AND rowid NOT IN(SELECT rowid FROM lyrics_retry WHERE scope=? ORDER BY checked_ms DESC,track_id LIMIT ?)",scope,scope,MAX_DOCUMENTS)
    }
    fun removeNetwork(scope:String,track:String)=store.transaction {execute("DELETE FROM lyrics_cache WHERE scope=? AND track_id=?",Scopes.validate(scope),track)}
    fun clearNetwork(scope:String)=store.transaction {execute("DELETE FROM lyrics_cache WHERE scope=?",Scopes.validate(scope))}
    /** Settings > Storage: what the disposable copies take, and removing them for every owner. Downloads keep their own copies. */
    fun networkBytes():Long=store.query("SELECT COALESCE(SUM(LENGTH(CAST(payload AS BLOB))),0) FROM lyrics_cache"){it.getLong(1)}.single()
    fun clearAllNetwork()=store.transaction {execute("DELETE FROM lyrics_cache")}
    fun put(scope:String,track:String,payload:String,fetchedMs:Long=nowMs(),retainDownload:Boolean=true)=store.transaction{
        require(payload.toByteArray(Charsets.UTF_8).size<=MAX_PAYLOAD_BYTES)
        execute("INSERT INTO lyrics_cache VALUES(?,?,?,?,?) ON CONFLICT(scope,track_id) DO UPDATE SET format=excluded.format,payload=excluded.payload,fetched_ms=excluded.fetched_ms",Scopes.validate(scope),track,"document-v1",payload,fetchedMs)
        if(retainDownload)pin(scope,track)
        execute("DELETE FROM lyrics_cache WHERE scope=? AND rowid NOT IN(SELECT rowid FROM lyrics_cache WHERE scope=? ORDER BY fetched_ms DESC,track_id LIMIT ?)",scope,scope,MAX_DOCUMENTS)
    }
    /** Only a committed complete receipt can own a saved lyric. Called in the same transaction as completion. */
    internal fun downloadCompleted(scope:String,track:String,sha:String){
        val previous=store.query("SELECT audio_sha256 FROM downloaded_lyrics WHERE scope=? AND track_id=?",scope,track){it.getString(1)}.singleOrNull()
        if(previous!=null&&previous!=sha){
            store.execute("DELETE FROM downloaded_lyrics WHERE scope=? AND track_id=?",scope,track)
            store.execute("DELETE FROM lyrics_cache WHERE scope=? AND track_id=?",scope,track)
        }else if(previous==null)pin(scope,track)
    }
    fun retainForDownload(scope:String,track:String)=store.transaction{pin(scope,track)}
    private fun pin(scope:String,track:String){
        val cached=get(scope,track)?:return
        val envelope=runCatching{Json.parseToJsonElement(cached.payload).jsonObject}.getOrNull()
        val local=(envelope?.get("source") as? JsonPrimitive)?.contentOrNull?.startsWith("Local ")==true
        if(!local&&nowMs()-cached.fetchedMs>NETWORK_LIFETIME_MS)return
        val identity=(envelope?.get("recordingKey") as? JsonPrimitive)?.contentOrNull
        if(identity!=null){
            val recording=store.get(scope,track)?:return
            if(identity!=recordingKey(recording.scope,recording.id,recording.title,recording.artist,recording.album,recording.durationMs))return
        }
        if((envelope?.get("v") as? JsonPrimitive)?.intOrNull?.let{it !in 1..2}==true)return
        store.execute("""INSERT INTO downloaded_lyrics(scope,track_id,audio_sha256,payload,fetched_ms)
            SELECT l.scope,l.track_id,d.sha256,l.payload,l.fetched_ms FROM lyrics_cache l
            JOIN download_job d ON d.scope=l.scope AND d.track_id=l.track_id
            WHERE l.scope=? AND l.track_id=? AND d.state='Complete' AND length(d.sha256)=64
            ON CONFLICT(scope,track_id) DO UPDATE SET audio_sha256=excluded.audio_sha256,payload=excluded.payload,fetched_ms=excluded.fetched_ms""",scope,track)
    }
    /** Validate the selected automatic document and update both stores atomically, without renewing cache age. */
    fun setPreferences(scope:String,track:String,documentId:String,offsetMs:Long,romanMode:String):Entry=store.transaction {
        require(offsetMs in -5000..5000 && romanMode in setOf("Original","Romanized","Both"))
        val entries=listOfNotNull(this@LyricsCacheRepository.get(scope,track),downloaded(scope,track))
        check(entries.any{Companion.documentId(scope,track,it.payload)==documentId}){"Lyrics changed; reopen the timing tools"}
        execute("INSERT INTO lyrics_preferences VALUES(?,?,?,?) ON CONFLICT(scope,track_id) DO UPDATE SET offset_ms=excluded.offset_ms,roman_mode=excluded.roman_mode",Scopes.validate(scope),track,offsetMs,romanMode)
        fun update(entry:Entry):String=JsonObject(Json.parseToJsonElement(entry.payload).jsonObject.toMutableMap().apply{
            put("offset",JsonPrimitive(offsetMs));put("romanMode",JsonPrimitive(romanMode));put("romanized",JsonPrimitive(romanMode!="Original"))
        }).toString()
        this@LyricsCacheRepository.get(scope,track)?.let{execute("UPDATE lyrics_cache SET payload=? WHERE scope=? AND track_id=?",update(it),scope,track)}
        downloaded(scope,track)?.let{execute("UPDATE downloaded_lyrics SET payload=? WHERE scope=? AND track_id=?",update(it),scope,track)}
        entries.first{Companion.documentId(scope,track,it.payload)==documentId}.let{it.copy(payload=update(it))}
    }
    fun setOffset(scope:String,track:String,documentId:String,offsetMs:Long):Entry=store.transaction {
        val mode=preferences(scope,track)?.romanMode?:this@LyricsCacheRepository.get(scope,track)?.let{Json.parseToJsonElement(it.payload).jsonObject["romanMode"]?.jsonPrimitive?.content}?:"Original"
        setPreferences(scope,track,documentId,offsetMs,mode)
    }
}
