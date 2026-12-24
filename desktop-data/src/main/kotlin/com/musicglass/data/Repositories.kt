package com.musicglass.data

import java.util.UUID
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PlaylistOccurrence(val entryId:String,val trackId:String,val ordinal:Long)
data class PlaylistTargetCopyUndo(val owner:String,val remote:String,val entries:Set<String>)
data class PlaylistUndo(val playlist:PlaylistRecord,val occurrences:List<PlaylistOccurrence>,val remoteCopyId:String?=null,val copiedEntries:Set<String> = emptySet(),val targetCopies:List<PlaylistTargetCopyUndo> = emptyList())

class PlaylistRepository(private val store:SqliteLibraryRepository) {
    companion object { const val SAVED_PLAYLIST="riff-local-saved" }
    fun isSaved(trackId:String):Boolean=store.query("SELECT 1 FROM playlist_entry WHERE scope='local' AND playlist_id=? AND entry_id=?",SAVED_PLAYLIST,SqliteLibraryRepository.digest(trackId)){true}.isNotEmpty()
    /** Explicit device-local membership; never a YouTube Music account write. */
    fun toggleSaved(track:TrackRecord):Boolean=store.transaction(durable=true){
        require(track.scope in setOf(Scopes.LOCAL,Scopes.GUEST)){"Saving this account scope is not supported"}
        execute("INSERT INTO playlist VALUES('local',?,'Saved locally','Saved on this device. No account synchronization.',?,NULL) ON CONFLICT(scope,id) DO NOTHING",SAVED_PLAYLIST,System.currentTimeMillis())
        check(query("SELECT remote_id FROM playlist WHERE scope='local' AND id=?",SAVED_PLAYLIST){it.getString(1)}.single()==null){"Local saved playlist cannot be bound to a remote account"}
        val entry=SqliteLibraryRepository.digest(track.id);val present=isSaved(track.id)
        if(present)execute("DELETE FROM playlist_entry WHERE scope='local' AND playlist_id=? AND entry_id=?",SAVED_PLAYLIST,entry)
        else{
            upsert(track.copy(scope=Scopes.LOCAL))
            val ordinal=query("SELECT COALESCE(max(ordinal),-1)+1 FROM playlist_entry WHERE scope='local' AND playlist_id=?",SAVED_PLAYLIST){it.getLong(1)}.single()
            execute("INSERT INTO playlist_entry VALUES('local',?,?,?,?)",SAVED_PLAYLIST,entry,ordinal,track.id)
        }
        execute("UPDATE playlist SET updated_ms=? WHERE scope='local' AND id=?",System.currentTimeMillis(),SAVED_PLAYLIST)
        !present
    }

    fun create(scope:String,title:String,description:String=""):String=store.transaction(durable=true){
        require(title.isNotBlank()&&title.length<=300);val id=UUID.randomUUID().toString()
        execute("INSERT INTO playlist VALUES(?,?,?,?,?,NULL)",Scopes.validate(scope),id,title,description,System.currentTimeMillis());id
    }
    /** Save a complete collection atomically; repeated recordings remain separate ordered occurrences. */
    fun createFromTracks(scope:String,title:String,tracks:List<TrackRecord>):String=store.transaction(durable=true){
        require(tracks.size in 1..5000)
        val id=create(scope,title)
        tracks.forEachIndexed { ordinal,track->
            if(get(scope,track.id)==null)upsert(track.copy(scope=scope))
            execute("INSERT INTO playlist_entry VALUES(?,?,?,?,?)",scope,id,UUID.randomUUID().toString(),ordinal,track.id)
        }
        id
    }
    fun list(scope:String):List<PlaylistRecord> = store.query("SELECT * FROM playlist WHERE scope=? ORDER BY updated_ms DESC,id",Scopes.validate(scope)){PlaylistRecord(it.getString("scope"),it.getString("id"),it.getString("title"),it.getString("description"),it.getLong("updated_ms"),it.getString("remote_id"))}
    fun entries(scope:String,playlist:String,limit:Int=500,offset:Long=0):List<PlaylistEntry> {require(limit in 1..5000&&offset>=0);return store.query("SELECT e.entry_id,e.ordinal,t.* FROM playlist_entry e JOIN track t ON t.scope=e.scope AND t.id=e.track_id WHERE e.scope=? AND e.playlist_id=? ORDER BY e.ordinal LIMIT ? OFFSET ?",Scopes.validate(scope),playlist,limit,offset){PlaylistEntry(it.getString("entry_id"),it.getLong("ordinal"),SqliteLibraryRepository.track(it))}}
    fun add(scope:String,playlist:String,track:TrackRecord):String=store.transaction(durable=true){
        check(list(scope).any{it.id==playlist&&it.remoteId==null}){"A local playlist is required"}
        if(get(scope,track.id)==null)upsert(track.copy(scope=scope));val entry=UUID.randomUUID().toString()
        val ordinal=query("SELECT COALESCE(max(ordinal),-1)+1 FROM playlist_entry WHERE scope=? AND playlist_id=?",scope,playlist){it.getLong(1)}.single()
        execute("INSERT INTO playlist_entry VALUES(?,?,?,?,?)",scope,playlist,entry,ordinal,track.id)
        execute("UPDATE playlist SET updated_ms=? WHERE scope=? AND id=?",System.currentTimeMillis(),scope,playlist);entry
    }
    /** Read the destination once; add unique recordings atomically without changing existing occurrences. */
    fun addBatchLocal(playlist:String,tracks:List<TrackRecord>,scope:String=Scopes.LOCAL):Pair<Int,Int> = store.transaction(durable=true){
        Scopes.validate(scope);require(tracks.size<=5000)
        val target=query("SELECT remote_id FROM playlist WHERE scope=? AND id=?",scope,playlist){it.getString(1)}
        check(target.size==1&&target.single()==null){"A local playlist is required"}
        val seen=query("SELECT track_id FROM playlist_entry WHERE scope=? AND playlist_id=?",scope,playlist){it.getString(1)}.toHashSet()
        var ordinal=query("SELECT COALESCE(max(ordinal),-1)+1 FROM playlist_entry WHERE scope=? AND playlist_id=?",scope,playlist){it.getLong(1)}.single()
        var added=0
        for(track in tracks)if(seen.add(track.id)){
            if(get(scope,track.id)==null)upsert(track.copy(scope=scope))
            execute("INSERT INTO playlist_entry VALUES(?,?,?,?,?)",scope,playlist,UUID.randomUUID().toString(),ordinal++,track.id);added++
        }
        if(added>0)execute("UPDATE playlist SET updated_ms=? WHERE scope=? AND id=?",System.currentTimeMillis(),scope,playlist)
        added to (tracks.size-added)
    }
    fun count(scope:String,playlist:String):Long=store.query("SELECT count(*) FROM playlist_entry WHERE scope=? AND playlist_id=?",Scopes.validate(scope),playlist){it.getLong(1)}.single()
    /** Instant SQLite lookup of all local/scoped playlist IDs that already contain [trackId]. */
    fun playlistsContaining(scopes:Collection<String>,trackId:String):Set<String> {
        val valid=scopes.map(Scopes::validate).distinct()
        if(valid.isEmpty()||trackId.isBlank())return emptySet()
        val placeholders=valid.joinToString(","){ "?" }
        val args=valid.toTypedArray<Any>()+trackId
        return store.query("SELECT DISTINCT playlist_id FROM playlist_entry WHERE scope IN ($placeholders) AND track_id=?",*args){it.getString(1)}.toHashSet()
    }
    /** K11 (23 December 2026): puts [entry] at place [index] of the list without it. Only the rows between move. */
    fun moveTo(scope:String,playlist:String,entry:String,index:Int)=store.transaction(durable=true){
        Scopes.validate(scope)
        val order=query("SELECT entry_id,ordinal FROM playlist_entry WHERE scope=? AND playlist_id=? ORDER BY ordinal,entry_id",scope,playlist){it.getString(1) to it.getLong(2)}
        val from=order.indexOfFirst{it.first==entry};if(from<0)return@transaction
        val moved=order.map{it.first}.toMutableList().apply{add(index.coerceIn(0,size-1),removeAt(from))}
        if(moved[from]==entry)return@transaction
        // The places are taken over as they are; a list whose places repeat (an old import) is numbered again.
        val places=order.map{it.second}.takeIf{it.distinct().size==it.size}?:order.indices.map(Int::toLong)
        moved.forEachIndexed{at,id->if(order[at].first!=id||places[at]!=order[at].second)execute("UPDATE playlist_entry SET ordinal=? WHERE scope=? AND playlist_id=? AND entry_id=?",places[at],scope,playlist,id)}
        execute("UPDATE playlist SET updated_ms=? WHERE scope=? AND id=?",System.currentTimeMillis(),scope,playlist)
    }
    fun moveBy(scope:String,playlist:String,entry:String,up:Boolean)=store.transaction(durable=true){
        Scopes.validate(scope)
        val ordinal=query("SELECT ordinal FROM playlist_entry WHERE scope=? AND playlist_id=? AND entry_id=?",scope,playlist,entry){it.getLong(1)}.singleOrNull()?:return@transaction
        val adjacent=query("SELECT entry_id,ordinal FROM playlist_entry WHERE scope=? AND playlist_id=? AND ordinal ${if(up)"<"else">"} ? ORDER BY ordinal ${if(up)"DESC"else"ASC"} LIMIT 1",scope,playlist,ordinal){it.getString(1) to it.getLong(2)}.singleOrNull()?:return@transaction
        execute("UPDATE playlist_entry SET ordinal=? WHERE scope=? AND playlist_id=? AND entry_id=?",adjacent.second,scope,playlist,entry)
        execute("UPDATE playlist_entry SET ordinal=? WHERE scope=? AND playlist_id=? AND entry_id=?",ordinal,scope,playlist,adjacent.first)
    }
    fun remove(scope:String,playlist:String,entry:String)=store.transaction(durable=true){execute("DELETE FROM playlist_entry WHERE scope=? AND playlist_id=? AND entry_id=?",Scopes.validate(scope),playlist,entry)}
    fun reorder(scope:String,playlist:String,entryIds:List<String>)=store.transaction(durable=true){
        require(count(scope,playlist)<=5000){"Use occurrence moves for a large playlist"};val current=entries(scope,playlist,5000).map{it.entryId};require(current.size==entryIds.size&&current.toSet()==entryIds.toSet()&&entryIds.distinct().size==entryIds.size)
        entryIds.forEachIndexed{index,id->execute("UPDATE playlist_entry SET ordinal=? WHERE scope=? AND playlist_id=? AND entry_id=?",index,scope,playlist,id)}
    }
    fun rename(scope:String,id:String,title:String)=store.transaction(durable=true){require(title.isNotBlank()&&title.length<=300);execute("UPDATE playlist SET title=?,updated_ms=? WHERE scope=? AND id=? AND remote_id IS NULL",title,System.currentTimeMillis(),Scopes.validate(scope),id)}
    fun delete(scope:String,id:String)=store.transaction(durable=true){execute("DELETE FROM playlist WHERE scope=? AND id=? AND remote_id IS NULL",Scopes.validate(scope),id)}
    fun snapshotLocal(id:String,scope:String=Scopes.LOCAL):PlaylistUndo=store.transaction {
        val playlist=checkNotNull(list(scope).firstOrNull{it.id==id&&it.remoteId==null}){"Local playlist unavailable"}
        val occurrences=query("SELECT entry_id,track_id,ordinal FROM playlist_entry WHERE scope=? AND playlist_id=? ORDER BY ordinal,entry_id",scope,id){PlaylistOccurrence(it.getString(1),it.getString(2),it.getLong(3))}
        val remote=query("SELECT remote_id FROM playlist_copy WHERE scope=? AND playlist_id=?",scope,id){it.getString(1)}.singleOrNull()
        val copied=query("SELECT entry_id FROM playlist_copied WHERE scope=? AND playlist_id=?",scope,id){it.getString(1)}.toSet()
        val targets=query("SELECT owner_scope,remote_id FROM playlist_copy_target WHERE source_scope=? AND playlist_id=?",scope,id){it.getString(1) to it.getString(2)}.map{(owner,target)->PlaylistTargetCopyUndo(owner,target,query("SELECT entry_id FROM playlist_copy_target_entry WHERE owner_scope=? AND source_scope=? AND playlist_id=?",owner,scope,id){it.getString(1)}.toSet())}
        PlaylistUndo(playlist,occurrences,remote,copied,targets)
    }
    fun restoreLocal(undo:PlaylistUndo)=store.transaction(durable=true) {
        val p=undo.playlist;val scope=Scopes.validate(p.scope);require(p.remoteId==null)
        val existing=list(scope).firstOrNull{it.id==p.id};require(existing?.remoteId==null)
        val activeTargets=query("SELECT owner_scope,remote_id FROM playlist_copy_target WHERE source_scope=? AND playlist_id=?",scope,p.id){it.getString(1) to it.getString(2)}.map{(owner,target)->PlaylistTargetCopyUndo(owner,target,query("SELECT entry_id FROM playlist_copy_target_entry WHERE owner_scope=? AND source_scope=? AND playlist_id=?",owner,scope,p.id){it.getString(1)}.toSet())}
        val targetCopies=(activeTargets+undo.targetCopies).groupBy{it.owner}.map{(_,copies)->copies.first().copy(entries=copies.flatMap{it.entries}.toSet())}
        val originalIds=undo.occurrences.map{it.entryId}.toSet()
        val extras=query("SELECT entry_id,track_id,ordinal FROM playlist_entry WHERE scope=? AND playlist_id=? ORDER BY ordinal,entry_id",scope,p.id){PlaylistOccurrence(it.getString(1),it.getString(2),it.getLong(3))}.filter{row->row.entryId !in originalIds}
        execute("INSERT INTO playlist VALUES(?,?,?,?,?,NULL) ON CONFLICT(scope,id) DO UPDATE SET title=excluded.title,description=excluded.description,updated_ms=excluded.updated_ms",scope,p.id,p.title,p.description,System.currentTimeMillis())
        execute("DELETE FROM playlist_entry WHERE scope=? AND playlist_id=?",scope,p.id)
        (undo.occurrences+extras).forEachIndexed{index,row->execute("INSERT INTO playlist_entry VALUES(?,?,?,?,?)",scope,p.id,row.entryId,index,row.trackId)}
        undo.remoteCopyId?.let { remote->execute("INSERT INTO playlist_copy VALUES(?,?,?) ON CONFLICT(scope,playlist_id) DO NOTHING",scope,p.id,remote) }
        val retained=(undo.occurrences+extras).mapTo(hashSetOf()){it.entryId}
        undo.copiedEntries.filter{it in retained}.forEach{entry->execute("INSERT INTO playlist_copied VALUES(?,?,?) ON CONFLICT DO NOTHING",scope,p.id,entry)}
        targetCopies.forEach{copy->
            execute("INSERT INTO playlist_copy_target VALUES(?,?,?,?) ON CONFLICT DO NOTHING",copy.owner,scope,p.id,copy.remote)
            copy.entries.filter{it in retained}.forEach{entry->execute("INSERT INTO playlist_copy_target_entry VALUES(?,?,?,?) ON CONFLICT DO NOTHING",copy.owner,scope,p.id,entry)}
        }
    }
    fun sortLocal(id:String,sort:TrackSort,descending:Boolean=false,scope:String=Scopes.LOCAL)=store.transaction(durable=true) {
        check(list(scope).any{it.id==id&&it.remoteId==null})
        val direction=if(descending)"DESC"else"ASC"
        val column=when(sort){TrackSort.TITLE->"t.title COLLATE NOCASE";TrackSort.ARTIST->"t.artist COLLATE NOCASE";TrackSort.ALBUM->"t.album COLLATE NOCASE";TrackSort.DURATION->"t.duration_ms";TrackSort.DATE_ADDED->"t.added_ms"}
        val ids=query("SELECT e.entry_id FROM playlist_entry e JOIN track t ON t.scope=e.scope AND t.id=e.track_id WHERE e.scope=? AND e.playlist_id=? ORDER BY $column $direction,e.ordinal,e.entry_id",scope,id){it.getString(1)}
        ids.forEachIndexed{index,entry->execute("UPDATE playlist_entry SET ordinal=? WHERE scope=? AND playlist_id=? AND entry_id=?",index,scope,id,entry)}
    }
    fun observe(scope:String):Flow<List<PlaylistRecord>> =store.revisions.mapLatest{withContext(Dispatchers.IO){list(scope)}}.distinctUntilChanged()
}

private val CLEARED_TABLES=listOf("history_span","history_occurrence","daily_total","encore_daily","encore_lifetime","encore_hourly","encore_artist_genre","episode_progress")
class HistoryRepository(private val store:SqliteLibraryRepository,private val zone:ZoneId=ZoneId.systemDefault(),private val maximumOccurrences:Int=100000) {
    private val writes=mutableMapOf<String,Int>()
    /** DATA-07: the occurrence cap reads count(*) once per scope, then follows commits until retain/clear resets it. */
    private val retainedCounts=mutableMapOf<String,Long>()
    private fun retainedCount(scope:String):Long=retainedCounts.getOrPut(scope){store.query("SELECT count(*) FROM history_occurrence WHERE scope=?",scope){it.getLong(1)}.single()}
    private val encore=EncoreRollup(store,zone)
    init{
        require(maximumOccurrences in 1..100000)
        store.transaction{
            val scopes=(listOf(Scopes.LOCAL,Scopes.GUEST)+query("SELECT DISTINCT scope FROM history_span UNION SELECT scope FROM daily_total"){it.getString(1)}).distinct()
            scopes.forEach{ensureDaily(it);encore.ensure(it)}
        }
    }
    /** Every scope with history or a privacy choice: local, guest and each signed-in account seen on this PC. */
    fun scopes():List<String> =(listOf(Scopes.LOCAL,Scopes.GUEST)+store.query("SELECT scope FROM history_span UNION SELECT scope FROM history_occurrence UNION SELECT scope FROM daily_total UNION SELECT scope FROM privacy_preference UNION SELECT scope FROM episode_progress"){it.getString(1)}).distinct()
    fun recentOccurrences(scopes:List<String>,offset:Long=0,limit:Int=500,query:String=""):List<HistoryOccurrenceRecord>{
        require(scopes.size in 1..4&&offset>=0&&limit in 1..501);scopes.forEach(Scopes::validate)
        val words=searchWords(query)
        return store.query("SELECT h.scope AS owner,h.occurrence AS event,h.started_ms AS at,t.* FROM history_occurrence h JOIN track t ON t.scope=h.scope AND t.id=h.track_id WHERE h.scope IN(${scopes.joinToString{"?"}})${words.joinToString(""){" AND t.searchable LIKE ? ESCAPE '\\'"}} ORDER BY h.started_ms DESC,h.scope,h.occurrence LIMIT ? OFFSET ?",*scopes.toTypedArray(),*words.toTypedArray(),limit,offset){HistoryOccurrenceRecord(it.getString("owner"),it.getString("event"),it.getLong("at"),SqliteLibraryRepository.track(it))}
    }
    /** J7 (23 December 2026): how many plays of [scope] match [query]. */
    fun countOccurrences(scope:String,query:String):Long{
        val words=searchWords(query)
        return store.query("SELECT count(*) FROM history_occurrence h JOIN track t ON t.scope=h.scope AND t.id=h.track_id WHERE h.scope=?${words.joinToString(""){" AND t.searchable LIKE ? ESCAPE '\\'"}}",Scopes.validate(scope),*words.toTypedArray()){it.getLong(1)}.single()
    }
    /** Every word must appear in the title, artist or album; accents and capitals do not matter. */
    private fun searchWords(query:String):List<String> = foldSearchText(query).trim().split(Regex("\\s+")).filter{it.isNotEmpty()}.take(12)
        .map{"%"+it.replace("\\","\\\\").replace("%","\\%").replace("_","\\_")+"%"}
    fun epoch(scope:String):Long=store.query("SELECT epoch FROM history_epoch WHERE scope=?",Scopes.validate(scope)){it.getLong(1)}.singleOrNull()?:0L
    private fun ensureDaily(scope:String){
        if(store.query("SELECT version FROM history_rollup_version WHERE scope=?",scope){it.getInt(1)}.singleOrNull()==3)return
        if(!store.privacy(scope).keepTotals)rebuildDaily(scope)
        store.execute("INSERT OR REPLACE INTO history_rollup_version VALUES(?,3)",scope)
    }
    private fun rebuildDaily(scope:String){
        val days=linkedMapOf<String,Long>()
        store.forEachRow("SELECT started_ms,listened_ms FROM history_span WHERE scope=?",scope){row->
            historyDayParts(row.getLong(1),row.getLong(2),zone).forEach{(day,heard)->days[day]=(days[day]?:0)+heard}
        }
        store.execute("DELETE FROM daily_total WHERE scope=?",scope)
        days.forEach{(day,heard)->store.execute("INSERT INTO daily_total VALUES(?,?,?)",scope,day,heard)}
    }
    fun record(span:ListeningSpan,expectedEpoch:Long=epoch(span.scope)):Unit {
        try{
            store.transaction {
                require(span.listenedMs in 0..5000 && span.startedMs>=0 && span.startedMs<=Long.MAX_VALUE-span.listenedMs)
                val scope=Scopes.validate(span.scope)
                if(!privacy(scope).saveHistory||span.listenedMs==0L||epoch(scope)!=expectedEpoch)return@transaction
                ensureDaily(scope);encore.ensure(scope)
                val exists=query("SELECT 1 FROM history_span WHERE scope=? AND id=?",scope,span.id){it.getInt(1)}.isNotEmpty()
                if(exists)return@transaction
                val prior=query("SELECT track_id,listened_ms,started_ms FROM history_occurrence WHERE scope=? AND occurrence=?",scope,span.occurrence){Triple(it.getString(1),it.getLong(2),it.getLong(3))}.singleOrNull()
                require(prior==null||prior.first==span.trackId){"A listening occurrence cannot change recording identity"}
                execute("INSERT INTO history_span VALUES(?,?,?,?,?,?,?)",scope,span.id,span.occurrence,span.trackId,span.startedMs,span.listenedMs,span.completed)
                execute("""INSERT INTO history_occurrence(scope,occurrence,track_id,started_ms,updated_ms,listened_ms,completed) VALUES(?,?,?,?,?,?,?) ON CONFLICT(scope,occurrence) DO UPDATE SET
                    started_ms=min(started_ms,excluded.started_ms),updated_ms=max(updated_ms,excluded.updated_ms),
                    listened_ms=listened_ms+excluded.listened_ms,completed=max(completed,excluded.completed)""",scope,span.occurrence,span.trackId,span.startedMs,span.startedMs+span.listenedMs,span.listenedMs,span.completed)
                historyDayParts(span.startedMs,span.listenedMs,zone).forEach{(day,heard)->
                    execute("INSERT INTO daily_total VALUES(?,?,?) ON CONFLICT(scope,day) DO UPDATE SET listened_ms=listened_ms+excluded.listened_ms",scope,day,heard)
                }
                encore.add(checkNotNull(get(scope,span.trackId)),span.startedMs,span.listenedMs,if((prior?.second?:0)<5000&&(prior?.second?:0)+span.listenedMs>=5000)minOf(prior?.third?:span.startedMs,span.startedMs)else null)
                var overCap=false
                if(prior==null){
                    val count=retainedCount(scope)+1
                    retainedCounts[scope]=count
                    overCap=count>maximumOccurrences
                }
                val scopeWrites=((writes[scope]?:0)+1)%100;writes[scope]=scopeWrites
                if(overCap||scopeWrites==0)retain(scope)
            }
        }catch(error:Throwable){
            retainedCounts.remove(span.scope)
            throw error
        }
    }
    fun clear(scope:String)=store.transaction(durable=true){
        Scopes.validate(scope)
        execute("INSERT INTO history_epoch VALUES(?,1) ON CONFLICT(scope) DO UPDATE SET epoch=epoch+1",scope)
        execute("DELETE FROM history_span WHERE scope=?",scope);execute("DELETE FROM history_occurrence WHERE scope=?",scope);execute("DELETE FROM daily_total WHERE scope=?",scope);encore.clear(scope);execute("DELETE FROM encore_artist_genre WHERE scope=?",scope)
        // 0.50.0 phase 7.1: podcast resume state is listening history and is cleared with it.
        execute("DELETE FROM episode_progress WHERE scope=?",scope)
        retainedCounts.remove(scope)
    }
    /**
     * Undo for a clear: the rows of [scope] are copied aside, in memory of this run only, until [bringBack] or [forgetAside].
     * One copy at a time.
     */
    fun setAside(scope:String)=store.transaction{
        Scopes.validate(scope);forgetAside()
        CLEARED_TABLES.forEach{execute("CREATE TEMP TABLE aside_$it AS SELECT * FROM main.$it WHERE scope=?",scope)}
        asideScope=scope
    }
    /** Puts back what [setAside] kept; a play made since then stays. False when nothing is kept. */
    fun bringBack():Boolean{
        val scope=asideScope?:return false
        store.transaction(durable=true){
            CLEARED_TABLES.forEach{table->execute("INSERT OR REPLACE INTO $table SELECT * FROM temp.aside_$table")}
            execute("INSERT INTO history_epoch VALUES(?,1) ON CONFLICT(scope) DO UPDATE SET epoch=epoch+1",scope)
            retainedCounts.remove(scope);forgetAside()
        }
        return true
    }
    fun forgetAside(){asideScope=null;CLEARED_TABLES.forEach{store.execute("DROP TABLE IF EXISTS temp.aside_$it")}}
    private var asideScope:String?=null
    /** Clears history plays recorded at or after [sinceMs] for [scope], leaving earlier plays and other scopes intact. */
    fun clearSince(scope:String,sinceMs:Long)=store.transaction(durable=true){
        Scopes.validate(scope)
        execute("INSERT INTO history_epoch VALUES(?,1) ON CONFLICT(scope) DO UPDATE SET epoch=epoch+1",scope)
        execute("DELETE FROM history_span WHERE scope=? AND started_ms>=?",scope,sinceMs)
        execute("DELETE FROM history_occurrence WHERE scope=? AND started_ms>=?",scope,sinceMs)
        rebuildDaily(scope)
        encore.clear(scope)
        encore.ensure(scope)
        retainedCounts.remove(scope)
    }
    /** Per-day listened milliseconds for [scope] from [fromDay] (YYYY-MM-DD) onwards. */
    fun dailyTotals(scope:String,fromDay:String):Map<String,Long>{
        Scopes.validate(scope)
        return store.query("SELECT day,listened_ms FROM daily_total WHERE scope=? AND day>=?",scope,fromDay){
            it.getString(1) to it.getLong(2)
        }.toMap()
    }
    /** While true no play is deleted for its age (the listener has been asked how long to keep them). */
    @Volatile var agePaused=false
    fun retain(scope:String,now:Long=System.currentTimeMillis())=store.transaction {
        Scopes.validate(scope);ensureDaily(scope);encore.ensure(scope)
        val prefs=privacy(scope).let{if(agePaused)it.copy(retentionDays=0)else it};val cutoff=now-prefs.retentionDays*86_400_000L
        fun subtractDailySpan(startedMs:Long,listenedMs:Long){
            historyDayParts(startedMs,listenedMs,zone).forEach{(day,heard)->
                execute("UPDATE daily_total SET listened_ms=max(0,listened_ms-?) WHERE scope=? AND day=?",heard,scope,day)
                execute("DELETE FROM daily_total WHERE scope=? AND day=? AND listened_ms<=0",scope,day)
            }
        }
        val trackCache=mutableMapOf<String,TrackRecord?>()
        fun cachedTrack(trackId:String):TrackRecord?=trackCache.getOrPut(trackId){get(scope,trackId)}

        if(prefs.retentionDays>0){
            val agedSpans=if(!prefs.keepTotals)query("SELECT occurrence,track_id,started_ms,listened_ms FROM history_span WHERE scope=? AND started_ms<?",scope,cutoff){
                listOf(it.getString(1),it.getString(2),it.getLong(3),it.getLong(4))
            }else emptyList()
            val agedOccurrences=if(!prefs.keepTotals&&agedSpans.isNotEmpty()){
                agedSpans.map{it[0] as String}.distinct().associateWith{occ->
                    query("SELECT track_id,started_ms,listened_ms,estimated FROM history_occurrence WHERE scope=? AND occurrence=?",scope,occ){
                        listOf(it.getString(1),it.getLong(2),it.getLong(3),it.getInt(4))
                    }.singleOrNull()
                }
            }else emptyMap()
            val removedAged=execute("DELETE FROM history_span WHERE scope=? AND started_ms<?",scope,cutoff)
            execute("DELETE FROM history_occurrence WHERE scope=? AND NOT EXISTS(SELECT 1 FROM history_span s WHERE s.scope=history_occurrence.scope AND s.occurrence=history_occurrence.occurrence)",scope)
            if(removedAged>0)execute("""UPDATE history_occurrence SET (listened_ms,started_ms,updated_ms,completed)=
                (SELECT sum(s.listened_ms),min(s.started_ms),max(s.started_ms+s.listened_ms),max(s.completed) FROM history_span s WHERE s.scope=history_occurrence.scope AND s.occurrence=history_occurrence.occurrence)
                WHERE scope=? AND started_ms<?""",scope,cutoff)
            if(!prefs.keepTotals&&agedSpans.isNotEmpty()){
                agedSpans.forEach{row->
                    val trackId=row[1] as String;val started=row[2] as Long;val heard=row[3] as Long
                    subtractDailySpan(started,heard)
                    cachedTrack(trackId)?.let{encore.remove(it,started,heard,null)}
                }
                agedOccurrences.forEach{(occ,before)->
                    if(before==null)return@forEach
                    val trackId=before[0] as String;val oldStarted=before[1] as Long;val oldHeard=before[2] as Long;val oldEstimated=before[3] as Int
                    val wasCounted=oldEstimated==1||oldHeard>=5000L
                    if(!wasCounted)return@forEach
                    val after=query("SELECT started_ms,listened_ms,estimated FROM history_occurrence WHERE scope=? AND occurrence=?",scope,occ){
                        Triple(it.getLong(1),it.getLong(2),it.getInt(3))
                    }.singleOrNull()
                    val stillCounted=after!=null&&(after.third==1||after.second>=5000L)
                    val track=cachedTrack(trackId)?:return@forEach
                    if(!stillCounted){
                        encore.remove(track,oldStarted,0L,oldStarted)
                    }else if(after!=null){
                        val oldDay=Instant.ofEpochMilli(oldStarted).atZone(zone).toLocalDate()
                        val newDay=Instant.ofEpochMilli(after.first).atZone(zone).toLocalDate()
                        if(oldDay!=newDay){
                            encore.remove(track,oldStarted,0L,oldStarted)
                            encore.add(track,after.first,0L,after.first)
                        }
                    }
                }
            }
        }
        val overflow=query("SELECT occurrence FROM history_occurrence WHERE scope=? ORDER BY updated_ms DESC,occurrence LIMIT -1 OFFSET ?",scope,maximumOccurrences){it.getString(1)}
        overflow.forEach{id->
            if(!prefs.keepTotals){
                val occ=query("SELECT track_id,started_ms,listened_ms,estimated FROM history_occurrence WHERE scope=? AND occurrence=?",scope,id){
                    listOf(it.getString(1),it.getLong(2),it.getLong(3),it.getInt(4))
                }.singleOrNull()
                val spans=query("SELECT started_ms,listened_ms FROM history_span WHERE scope=? AND occurrence=?",scope,id){it.getLong(1) to it.getLong(2)}
                execute("DELETE FROM history_span WHERE scope=? AND occurrence=?",scope,id)
                execute("DELETE FROM history_occurrence WHERE scope=? AND occurrence=?",scope,id)
                val track=occ?.let{cachedTrack(it[0] as String)}
                spans.forEach{(started,heard)->
                    subtractDailySpan(started,heard)
                    track?.let{encore.remove(it,started,heard,null)}
                }
                if(occ!=null&&track!=null){
                    val started=occ[1] as Long;val heard=occ[2] as Long;val estimated=occ[3] as Int
                    if(estimated==1||heard>=5000L)encore.remove(track,started,0L,started)
                }
            }else{
                execute("DELETE FROM history_span WHERE scope=? AND occurrence=?",scope,id)
                execute("DELETE FROM history_occurrence WHERE scope=? AND occurrence=?",scope,id)
            }
        }
        // DATA-07: the cap/retention pass changed the row set; the next new occurrence re-reads count(*) once.
        retainedCounts.remove(scope)
    }
    /**
     * The same time and plays as an all-time [summary], and the time heard since [weekStartedMs]. This is read after
     * every second of music, so it is one pass over the plays: the full summary also counts songs and artists and
     * ranks a hundred of them, which took over a second with a long history and was never shown.
     */
    fun totals(scopes:List<String>,weekStartedMs:Long):ListeningTotals {
        require(scopes.size in 1..3 && scopes.distinct().size==scopes.size);scopes.forEach(Scopes::validate)
        val placeholders=scopes.joinToString(","){"?"};val owners=scopes.toTypedArray<Any>()
        val (heard,plays)=store.query("SELECT COALESCE(sum(listened_ms),0),COALESCE(sum(listened_ms>=5000 OR estimated=1),0) FROM history_occurrence WHERE scope IN($placeholders)",*owners){it.getLong(1) to it.getLong(2)}.single()
        val week=store.query("SELECT COALESCE(sum(listened_ms),0) FROM history_span WHERE scope IN($placeholders) AND started_ms>=?",*owners,weekStartedMs){it.getLong(1)}.single()
        val lifetime=if(scopes.all{store.privacy(it).keepTotals})store.query("SELECT COALESCE(sum(listened_ms),0) FROM daily_total WHERE scope IN($placeholders)",*owners){it.getLong(1)}.single()else heard
        return ListeningTotals(lifetime,plays,week)
    }
    fun summary(scope:String,from:Long=0,until:Long=Long.MAX_VALUE):EncoreSummary=summary(listOf(scope),from,until)
    fun summary(scopes:List<String>,from:Long=0,until:Long=Long.MAX_VALUE):EncoreSummary {
        require(scopes.size in 1..3 && scopes.distinct().size==scopes.size);scopes.forEach(Scopes::validate)
        val placeholders=scopes.joinToString(","){"?"};val args=arrayOf<Any>(*scopes.toTypedArray(),from,until)
        val allTime=from==0L&&until==Long.MAX_VALUE
        val source=if(allTime)"history_occurrence"else"history_span"
        val totals=store.query("SELECT COALESCE(sum(listened_ms),0),count(DISTINCT scope||char(0)||track_id) FROM $source WHERE scope IN($placeholders) AND started_ms>=? AND started_ms<?",*args){it.getLong(1) to it.getLong(2)}.single()
        val plays=store.query("SELECT count(*) FROM(SELECT occurrence FROM $source WHERE scope IN($placeholders) AND started_ms>=? AND started_ms<? GROUP BY scope,occurrence HAVING sum(listened_ms)>=5000)",*args){it.getLong(1)}.single()
        val importedPlays=store.query("SELECT count(*) FROM history_occurrence WHERE scope IN($placeholders) AND started_ms>=? AND started_ms<? AND estimated=1 AND listened_ms<5000",*args){it.getLong(1)}.single()
        val artists=store.query("SELECT count(DISTINCT t.artist) FROM $source h JOIN track t ON t.scope=h.scope AND t.id=h.track_id WHERE h.scope IN($placeholders) AND h.started_ms>=? AND h.started_ms<? AND t.artist!='' AND t.artist!='Unknown artist'",*args){it.getLong(1)}.single()
        val top=store.query("SELECT t.*,sum(h.listened_ms) AS heard FROM $source h JOIN track t ON t.scope=h.scope AND t.id=h.track_id WHERE h.scope IN($placeholders) AND h.started_ms>=? AND h.started_ms<? GROUP BY t.row_id ORDER BY heard DESC LIMIT 100",*args){SqliteLibraryRepository.track(it) to it.getLong("heard")}
        val lifetime=if(from==0L&&until==Long.MAX_VALUE&&scopes.all{store.privacy(it).keepTotals})store.query("SELECT COALESCE(sum(listened_ms),0) FROM daily_total WHERE scope IN($placeholders)",*scopes.toTypedArray()){it.getLong(1)}.single()else totals.first
        return EncoreSummary(lifetime,plays+importedPlays,totals.second,artists,top)
    }

}

/** Attribute actual heard milliseconds across local-day boundaries, including DST and date-line changes. */
internal fun historyDayParts(startedMs:Long,listenedMs:Long,zone:ZoneId):List<Pair<String,Long>>{
    if(listenedMs==0L)return emptyList()
    var at=startedMs;val end=Math.addExact(startedMs,listenedMs);val parts=mutableListOf<Pair<String,Long>>()
    while(at<end){
        val day=Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        val until=minOf(end,day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
        check(until>at){"Local-day boundary did not advance"}
        parts+=day.toString() to until-at;at=until
    }
    return parts
}

class SyncJournalRepository(private val store:SqliteLibraryRepository) {
    fun stage(scope:String,kind:String,target:String):String=store.transaction(durable=true){
        require(kind in setOf("local_import","remote_read","authorized_remote_write"));val id=UUID.randomUUID().toString()
        execute("INSERT INTO sync_operation VALUES(?,?,?,?,?,?)",Scopes.validate(scope),id,kind,target,"pending",System.currentTimeMillis());id
    }
    fun transition(scope:String,id:String,expected:String,next:String):Boolean=store.transaction(durable=true){
        require(next in setOf("pending","applied","uncertain","failed"));execute("UPDATE sync_operation SET state=? WHERE scope=? AND id=? AND state=?",next,Scopes.validate(scope),id,expected)==1
    }
    fun unresolved(scope:String):List<SyncOperation> = store.query("SELECT * FROM sync_operation WHERE scope=? AND state IN('pending','uncertain') ORDER BY created_ms",Scopes.validate(scope)){SyncOperation(it.getString("scope"),it.getString("id"),it.getString("kind"),it.getString("target"),it.getString("state"),it.getLong("created_ms"))}
}
