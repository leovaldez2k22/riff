package com.musicglass.data

import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class PlaylistDraft(val id:String,val payload:String)
data class PlaylistCopyState(val remoteId:String?,val copied:Set<String>)
/** Uses the existing playlist and occurrence tables. A draft's stable UUID is its idempotency key. */
class PlaylistImportRepository(private val store:SqliteLibraryRepository,private val checkpoint:(String)->Unit={}) {
    private fun owner(scope:String)=Scopes.validate(scope).also { require(it==Scopes.GUEST||it.startsWith("account_")){"A verified owner or guest is required"} }
    fun draft(scope:String):PlaylistDraft?=store.query("SELECT id,payload FROM playlist_import WHERE scope=?",owner(scope)){PlaylistDraft(it.getString(1),it.getString(2))}.singleOrNull()
    fun writeDraft(scope:String,id:String,payload:String)=store.transaction(durable=true){
        owner(scope);UUID.fromString(id);require(payload.toByteArray().size<=8_000_000)
        execute("INSERT INTO playlist_import VALUES(?,?,?) ON CONFLICT(scope) DO UPDATE SET id=excluded.id,payload=excluded.payload",scope,id,payload)
    }
    fun clearDraft(scope:String,id:String)=store.transaction(durable=true){execute("DELETE FROM playlist_import WHERE scope=? AND id=?",owner(scope),id)}
    fun save(scope:String,id:String,name:String,tracks:List<TrackRecord>,createdAt:Long=System.currentTimeMillis()):String=store.transaction(durable=true){
        owner(scope);UUID.fromString(id);require(name.isNotBlank()&&name.length<=300&&tracks.size<=5000)
        val repo=PlaylistRepository(store)
        if(repo.list(scope).any { it.id==id })return@transaction id
        require(repo.list(scope).size<200){"This owner already has 200 playlists"}
        execute("INSERT INTO playlist VALUES(?,?,?,?,?,NULL)",scope,id,name,"Imported playlist · kept on this device",createdAt.coerceAtLeast(0))
        tracks.forEachIndexed { i,t->
            require(t.sourceKind=="local"||t.id.matches(Regex("youtube:[A-Za-z0-9_-]{11}")))
            if(get(scope,t.id)==null)upsert(t.copy(scope=scope))
            execute("INSERT INTO playlist_entry VALUES(?,?,?,?,?)",scope,id,UUID.nameUUIDFromBytes("$id:$i".toByteArray()).toString(),i,t.id)
            checkpoint("entry:$i")
        }
        checkpoint("before_commit");id
    }
    fun copyState(scope:String,id:String)=PlaylistCopyState(store.query("SELECT remote_id FROM playlist_copy WHERE scope=? AND playlist_id=?",owner(scope),id){it.getString(1)}.singleOrNull(),store.query("SELECT entry_id FROM playlist_copied WHERE scope=? AND playlist_id=?",scope,id){it.getString(1)}.toSet())
    fun bindCopy(scope:String,id:String,remote:String)=store.transaction(durable=true){require(remote.matches(Regex("[A-Za-z0-9_-]{2,200}")));execute("INSERT INTO playlist_copy VALUES(?,?,?) ON CONFLICT(scope,playlist_id) DO NOTHING",owner(scope),id,remote)}
    fun markCopied(scope:String,id:String,entry:String)=store.transaction(durable=true){execute("INSERT INTO playlist_copied VALUES(?,?,?) ON CONFLICT DO NOTHING",owner(scope),id,entry)}
    fun playlist(scope:String,id:String)=PlaylistRepository(store).list(owner(scope)).firstOrNull{it.id==id}
    fun entries(scope:String,id:String)=PlaylistRepository(store).entries(owner(scope),id,5000)
}
/** No production adapter or command exists until session/account writes and D8 are implemented. */
class PlaylistCopyTarget(val create:suspend(String)->Result<String>,val read:suspend(String)->Result<List<String>>,val add:suspend(String,String)->Result<Unit>)
data class PlaylistCopyResult(val added:Int,val alreadyThere:Int,val error:String?=null)
class PlaylistCopyService(private val store:PlaylistImportRepository) {
    private val mutex=Mutex()
    suspend fun copy(scope:String,id:String,confirmed:Boolean,target:PlaylistCopyTarget,still:()->Boolean,progress:(Int)->Unit={}):PlaylistCopyResult=mutex.withLock {
        if(!scope.startsWith("account_"))return@withLock PlaylistCopyResult(0,0,"Signed-in account required")
        if(!confirmed)return@withLock PlaylistCopyResult(0,0,"Confirmation required")
        if(!still())return@withLock PlaylistCopyResult(0,0,"Account changed")
        val list=store.playlist(scope,id)?:return@withLock PlaylistCopyResult(0,0,"Playlist unavailable")
        val songs=store.entries(scope,id)
        if(songs.any{!it.track.id.matches(Regex("youtube:[A-Za-z0-9_-]{11}"))})return@withLock PlaylistCopyResult(0,0,"Local files cannot be copied")
        var state=store.copyState(scope,id)
        val remote=state.remoteId?:target.create(list.title).getOrElse { if(it is CancellationException)throw it;return@withLock PlaylistCopyResult(0,0,it.message?:"Create failed") }.also { store.bindCopy(scope,id,it) }
        var copied=state.copied
        if(state.remoteId!=null){
            val there=target.read(remote).getOrElse { if(it is CancellationException)throw it;return@withLock PlaylistCopyResult(0,0,it.message?:"Read failed") }.groupingBy{it}.eachCount().toMutableMap()
            songs.filter{it.entryId in copied}.forEach { val v=it.track.id.removePrefix("youtube:");there[v]=(there[v]?:0)-1 }
            for(s in songs)if(s.entryId !in copied){val v=s.track.id.removePrefix("youtube:");if((there[v]?:0)>0){there[v]=there.getValue(v)-1;store.markCopied(scope,id,s.entryId);copied=copied+s.entryId}}
        }
        val before=copied.size;var added=0
        for(s in songs)if(s.entryId !in copied){
            currentCoroutineContext().ensureActive()
            if(!still())return@withLock PlaylistCopyResult(added,before,"Account changed")
            target.add(remote,s.track.id.removePrefix("youtube:")).getOrElse { if(it is CancellationException)throw it;return@withLock PlaylistCopyResult(added,before,it.message?:"Add failed") }
            store.markCopied(scope,id,s.entryId);added++;progress(before+added)
        }
        PlaylistCopyResult(added,before)
    }
}

internal fun phonePlaylistId(raw:String):String=runCatching{UUID.fromString(raw).toString()}.getOrElse{UUID.nameUUIDFromBytes(("android-phone:"+raw).toByteArray()).toString()}
