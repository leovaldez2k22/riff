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

    private fun source(scope:String)=Scopes.validate(scope).also{require(it==Scopes.LOCAL||it==Scopes.GUEST||it.startsWith("account_"))}
    private fun copyOwner(scope:String,sourceScope:String){owner(scope);require(scope.startsWith("account_")&&source(sourceScope) in setOf(Scopes.LOCAL,Scopes.GUEST,scope)){"Copy source belongs to another account"}}
    fun copyState(scope:String,id:String,sourceScope:String=scope):PlaylistCopyState {
        if(sourceScope==scope)return PlaylistCopyState(store.query("SELECT remote_id FROM playlist_copy WHERE scope=? AND playlist_id=?",owner(scope),id){it.getString(1)}.singleOrNull(),store.query("SELECT entry_id FROM playlist_copied WHERE scope=? AND playlist_id=?",scope,id){it.getString(1)}.toSet())
        copyOwner(scope,sourceScope)
        return PlaylistCopyState(store.query("SELECT remote_id FROM playlist_copy_target WHERE owner_scope=? AND source_scope=? AND playlist_id=?",scope,sourceScope,id){it.getString(1)}.singleOrNull(),store.query("SELECT entry_id FROM playlist_copy_target_entry WHERE owner_scope=? AND source_scope=? AND playlist_id=?",scope,sourceScope,id){it.getString(1)}.toSet())
    }
    /** Durable reservation precedes a non-idempotent create, including a crash before its answer is saved. */
    fun reserveCopy(scope:String,id:String,sourceScope:String=scope):Boolean=store.transaction(durable=true){
        copyOwner(scope,sourceScope)
        if(sourceScope==scope)execute("INSERT INTO playlist_copy VALUES(?,?,?) ON CONFLICT DO NOTHING",scope,id,COPY_CREATE_PENDING)==1
        else execute("INSERT INTO playlist_copy_target VALUES(?,?,?,?) ON CONFLICT DO NOTHING",scope,sourceScope,id,COPY_CREATE_PENDING)==1
    }
    fun rejectReservedCopy(scope:String,id:String,sourceScope:String=scope)=store.transaction(durable=true){
        copyOwner(scope,sourceScope)
        if(sourceScope==scope)execute("DELETE FROM playlist_copy WHERE scope=? AND playlist_id=? AND remote_id=?",scope,id,COPY_CREATE_PENDING)
        else execute("DELETE FROM playlist_copy_target WHERE owner_scope=? AND source_scope=? AND playlist_id=? AND remote_id=?",scope,sourceScope,id,COPY_CREATE_PENDING)
    }
    fun bindCopy(scope:String,id:String,remote:String,sourceScope:String=scope)=store.transaction(durable=true){
        copyOwner(scope,sourceScope);require(remote.matches(Regex("[A-Za-z0-9_-]{2,200}")))
        val old=copyState(scope,id,sourceScope).remoteId;check(old==null||old==COPY_CREATE_PENDING||old==remote){"This copy is already linked to a different playlist"}
        if(sourceScope==scope)execute("INSERT INTO playlist_copy VALUES(?,?,?) ON CONFLICT(scope,playlist_id) DO UPDATE SET remote_id=excluded.remote_id",scope,id,remote)
        else execute("INSERT INTO playlist_copy_target VALUES(?,?,?,?) ON CONFLICT(owner_scope,source_scope,playlist_id) DO UPDATE SET remote_id=excluded.remote_id",scope,sourceScope,id,remote)
    }
    fun markCopied(scope:String,id:String,entry:String,sourceScope:String=scope)=store.transaction(durable=true){
        copyOwner(scope,sourceScope)
        if(sourceScope==scope)execute("INSERT INTO playlist_copied VALUES(?,?,?) ON CONFLICT DO NOTHING",scope,id,entry)
        else execute("INSERT INTO playlist_copy_target_entry VALUES(?,?,?,?) ON CONFLICT DO NOTHING",scope,sourceScope,id,entry)
    }
    fun playlist(scope:String,id:String)=PlaylistRepository(store).list(source(scope)).firstOrNull{it.id==id}
    fun entries(scope:String,id:String)=PlaylistRepository(store).entries(source(scope),id,5000)
    fun entryCount(scope:String,id:String)=PlaylistRepository(store).count(source(scope),id)

}
const val COPY_CREATE_PENDING="!unconfirmed-create"
class PlaylistCreateUnconfirmed:IllegalStateException("Playlist creation was not confirmed. Review your YouTube Music library and choose the existing playlist; another will not be created.")
class PlaylistCreateRejected:IllegalStateException("YouTube Music did not accept playlist creation. Use a name up to 150 characters and try again.")
/** Production adapter is session-bound; callers still confirm every copy. */
class PlaylistCopyTarget(val create:suspend(String)->Result<String>,val read:suspend(String)->Result<List<String>>,val add:suspend(String,String)->Result<Unit>)
data class PlaylistCopyResult(val added:Int,val alreadyThere:Int,val error:String?=null)
class PlaylistCopyService(private val store:PlaylistImportRepository) {
    private val mutex=Mutex()
    suspend fun copy(scope:String,id:String,confirmed:Boolean,target:PlaylistCopyTarget,still:()->Boolean,progress:(Int)->Unit={},sourceScope:String=scope,existingRemote:String?=null):PlaylistCopyResult=mutex.withLock {
        if(!scope.startsWith("account_"))return@withLock PlaylistCopyResult(0,0,"Signed-in account required")
        if(!confirmed)return@withLock PlaylistCopyResult(0,0,"Confirmation required")
        if(!still())return@withLock PlaylistCopyResult(0,0,"Account changed")
        if(sourceScope !in setOf(Scopes.LOCAL,Scopes.GUEST,scope))return@withLock PlaylistCopyResult(0,0,"Copy source belongs to another account")
        val list=store.playlist(sourceScope,id)?:return@withLock PlaylistCopyResult(0,0,"Playlist unavailable")
        if(store.entryCount(sourceScope,id)>5000)return@withLock PlaylistCopyResult(0,0,"Choose a playlist with at most 5,000 songs")
        val songs=store.entries(sourceScope,id)
        if(songs.any{!it.track.id.matches(Regex("youtube:[A-Za-z0-9_-]{11}"))})return@withLock PlaylistCopyResult(0,0,"Local files cannot be copied")
        var state=store.copyState(scope,id,sourceScope)
        if(existingRemote!=null){
            target.read(existingRemote).getOrElse{if(it is CancellationException)throw it;return@withLock PlaylistCopyResult(0,0,"The existing playlist could not be verified")}
            if(!still())return@withLock PlaylistCopyResult(0,0,"Account changed")
            store.bindCopy(scope,id,existingRemote,sourceScope);state=store.copyState(scope,id,sourceScope)
        }
        if(state.remoteId==COPY_CREATE_PENDING)return@withLock PlaylistCopyResult(0,0,PlaylistCreateUnconfirmed().message)
        val remote=state.remoteId?:run {
            if(list.title.isBlank()||list.title.length>150)return@withLock PlaylistCopyResult(0,0,"Rename the playlist to at most 150 characters before copying")
            if(!still())return@withLock PlaylistCopyResult(0,0,"Account changed")
            if(!store.reserveCopy(scope,id,sourceScope))return@withLock PlaylistCopyResult(0,0,PlaylistCreateUnconfirmed().message)
            target.create(list.title).getOrElse {if(it is CancellationException)throw it;if(it is PlaylistCreateRejected)store.rejectReservedCopy(scope,id,sourceScope);return@withLock PlaylistCopyResult(0,0,if(it is PlaylistCreateRejected)it.message else PlaylistCreateUnconfirmed().message)}.also{store.bindCopy(scope,id,it,sourceScope)}
        }
        var copied=state.copied
        if(state.remoteId!=null){
            if(!still())return@withLock PlaylistCopyResult(0,0,"Account changed")
            val there=target.read(remote).getOrElse { if(it is CancellationException)throw it;return@withLock PlaylistCopyResult(0,0,"The complete account playlist could not be read. Copy stopped.") }.groupingBy{it}.eachCount().toMutableMap()
            songs.filter{it.entryId in copied}.forEach { val v=it.track.id.removePrefix("youtube:");there[v]=(there[v]?:0)-1 }
            for(s in songs)if(s.entryId !in copied){val v=s.track.id.removePrefix("youtube:");if((there[v]?:0)>0){there[v]=there.getValue(v)-1;store.markCopied(scope,id,s.entryId,sourceScope);copied=copied+s.entryId}}
        }
        val before=copied.size;var added=0
        for(s in songs)if(s.entryId !in copied){
            currentCoroutineContext().ensureActive()
            if(!still())return@withLock PlaylistCopyResult(added,before,"Account changed")
            target.add(remote,s.track.id.removePrefix("youtube:")).getOrElse { if(it is CancellationException)throw it;return@withLock PlaylistCopyResult(added,before,"YouTube Music did not confirm this song. Check the account before resuming.") }
            store.markCopied(scope,id,s.entryId,sourceScope);added++;progress(before+added)
        }
        PlaylistCopyResult(added,before)
    }
}

internal fun phonePlaylistId(raw:String):String=runCatching{UUID.fromString(raw).toString()}.getOrElse{UUID.nameUUIDFromBytes(("android-phone:"+raw).toByteArray()).toString()}
