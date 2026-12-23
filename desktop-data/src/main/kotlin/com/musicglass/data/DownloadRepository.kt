package com.musicglass.data

/** Persisted explicit user intent; opportunistic range-cache coverage is never a download. */
enum class DownloadState { Queued,Resolving,Transferring,Paused,Verifying,Complete,Failed,Removing }
data class DownloadJob(val scope:String,val trackId:String,val state:DownloadState,val bytes:Long=0,val total:Long=-1,val sha256:String?=null,val errorCode:String?=null,val updatedMs:Long=System.currentTimeMillis())
class DownloadRepository(private val store:SqliteLibraryRepository,private val nowMs:()->Long={System.currentTimeMillis()}) {
    fun list():List<DownloadJob> =store.query("SELECT * FROM download_job ORDER BY updated_ms,scope,track_id"){row->DownloadJob(row.getString("scope"),row.getString("track_id"),DownloadState.valueOf(row.getString("state")),row.getLong("bytes"),row.getLong("total"),row.getString("sha256"),row.getString("error_code"),row.getLong("updated_ms"))}
    fun get(scope:String,id:String):DownloadJob?=store.query("SELECT * FROM download_job WHERE scope=? AND track_id=?",Scopes.validate(scope),id){row->DownloadJob(row.getString("scope"),row.getString("track_id"),DownloadState.valueOf(row.getString("state")),row.getLong("bytes"),row.getLong("total"),row.getString("sha256"),row.getString("error_code"),row.getLong("updated_ms"))}.singleOrNull()
    /** Songs still waiting or downloading. Finished, paused and failed ones do not count towards [MAX_WAITING] (K7). */
    fun waiting():Int=store.query("SELECT count(*) FROM download_job WHERE state IN ('Queued','Resolving','Transferring','Verifying')"){it.getInt(1)}.single()
    fun request(track:TrackRecord)=store.transaction(durable=true){
        require(track.scope==Scopes.GUEST&&track.sourceKind=="youtube"){"Only the verified public provider scope can download"}
        val old=this@DownloadRepository.get(track.scope,track.id)
        require(old!=null||waiting()<MAX_WAITING){"$MAX_WAITING songs are already waiting to download. Try again when some have finished."}
        upsert(track)
        if(old==null)execute("INSERT INTO download_job VALUES(?,?,?,0,-1,NULL,NULL,?)",track.scope,track.id,DownloadState.Queued.name,System.currentTimeMillis())
        else if(old.state in setOf(DownloadState.Paused,DownloadState.Failed))change(old.copy(state=DownloadState.Queued,errorCode=null),setOf(old.state))
    }
    /** Every request of a selection in one save. Returns how many were taken. */
    fun requestAll(tracks:List<TrackRecord>):Int=store.transaction(durable=true){tracks.count{runCatching{this@DownloadRepository.request(it)}.isSuccess}}
    /** The expected-state predicate stops late transfer completion from undoing Pause or Remove. */
    fun change(job:DownloadJob,expected:Set<DownloadState>,durable:Boolean=true):Boolean=store.transaction(durable){
        Scopes.validate(job.scope);require(expected.isNotEmpty());require(job.bytes>=0&&job.total>=-1)
        if(job.state==DownloadState.Complete)require(job.bytes>0&&job.bytes==job.total&&job.sha256!=null){"Complete requires a verified byte receipt"}
        require(job.sha256==null||job.sha256.matches(Regex("[a-f0-9]{64}")))
        require(job.errorCode==null||job.errorCode.matches(Regex("[A-Z_]{1,64}")))
        val old=this@DownloadRepository.get(job.scope,job.trackId)?:return@transaction false
        if(old.state !in expected)return@transaction false
        execute("UPDATE download_job SET state=?,bytes=?,total=?,sha256=?,error_code=?,updated_ms=? WHERE scope=? AND track_id=?",job.state.name,job.bytes,job.total,job.sha256,job.errorCode,System.currentTimeMillis(),job.scope,job.trackId)
        if(job.state==DownloadState.Complete)LyricsCacheRepository(store,nowMs).downloadCompleted(job.scope,job.trackId,checkNotNull(job.sha256))
        if(old.state==DownloadState.Complete || job.state==DownloadState.Complete)touchLyricsSearch()
        true
    }
    /** Every download at once, in one save. */
    fun removeAll()=store.transaction(durable=true){
        this@DownloadRepository.list().forEach{job->this@DownloadRepository.change(job.copy(state=DownloadState.Removing),setOf(job.state))}
    }
    fun forget(scope:String,id:String)=store.transaction(durable=true){execute("DELETE FROM download_job WHERE scope=? AND track_id=? AND state='Removing'",Scopes.validate(scope),id)}
    companion object { const val MAX_WAITING=5000 }
}
