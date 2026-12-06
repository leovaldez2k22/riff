package com.musicglass.data

/** Podcasts (0.50.0 phase 7.1): one resumable position per scoped episode, checked in on pause, skip and close. */
data class EpisodeProgressRecord(
    val scope:String,
    val episodeId:String,
    val showId:String?=null,
    val positionMs:Long,
    val durationMs:Long,
    val completed:Boolean=false,
    val updatedMs:Long=System.currentTimeMillis()
)

/** Clean scoped access to `episode_progress`; every identifier is a bound parameter and every scope is validated. */
class EpisodeProgressRepository(private val store:SqliteLibraryRepository) {
    private fun validScopes(values:Collection<String>):List<String> {
        val valid=values.map(Scopes::validate).distinct()
        require(valid.size in 1..4){"Episode progress reads one to four scopes"}
        return valid
    }
    private fun row(value:java.sql.ResultSet)=EpisodeProgressRecord(
        value.getString("scope"),value.getString("episode_id"),value.getString("show_id"),value.getLong("position_ms"),
        value.getLong("duration_ms"),value.getBoolean("completed"),value.getLong("updated_ms")
    )
    fun save(progress:EpisodeProgressRecord)=store.transaction {
        require(progress.episodeId.length in 1..32768)
        require(progress.showId==null||progress.showId.length in 1..32768)
        require(progress.positionMs>=0&&progress.durationMs>=0&&progress.updatedMs>=0)
        execute("""INSERT INTO episode_progress(scope,episode_id,show_id,position_ms,duration_ms,completed,updated_ms) VALUES(?,?,?,?,?,?,?)
            ON CONFLICT(scope,episode_id) DO UPDATE SET show_id=COALESCE(excluded.show_id,episode_progress.show_id),
            position_ms=excluded.position_ms,duration_ms=excluded.duration_ms,completed=excluded.completed,updated_ms=excluded.updated_ms""",
            Scopes.validate(progress.scope),progress.episodeId,progress.showId,progress.positionMs,progress.durationMs,progress.completed,progress.updatedMs)
    }
    fun get(scope:String,episodeId:String):EpisodeProgressRecord? {
        Scopes.validate(scope);require(episodeId.length in 1..32768)
        return store.query("SELECT * FROM episode_progress WHERE scope=? AND episode_id=?",scope,episodeId){row(it)}.singleOrNull()
    }
    fun recent(scopes:Collection<String>,limit:Int=20):List<EpisodeProgressRecord> {
        val valid=validScopes(scopes);require(limit in 1..200)
        val args=buildList<Any?>{addAll(valid);add(limit)}
        return store.query("SELECT * FROM episode_progress WHERE scope IN(${valid.joinToString(","){"?"}}) ORDER BY updated_ms DESC,episode_id LIMIT ?",*args.toTypedArray()){row(it)}
    }
    fun forShow(scopes:Collection<String>,showId:String):List<EpisodeProgressRecord> {
        val valid=validScopes(scopes);require(showId.length in 1..32768)
        val args=buildList<Any?>{addAll(valid);add(showId)}
        return store.query("SELECT * FROM episode_progress WHERE scope IN(${valid.joinToString(","){"?"}}) AND show_id=? ORDER BY updated_ms DESC,episode_id",*args.toTypedArray()){row(it)}
    }
    fun all(scopes:Collection<String>):List<EpisodeProgressRecord> {
        val valid=validScopes(scopes)
        return store.query("SELECT * FROM episode_progress WHERE scope IN(${valid.joinToString(","){"?"}}) ORDER BY updated_ms DESC,scope,episode_id",*valid.toTypedArray()){row(it)}
    }
    fun clear(scope:String)=store.transaction {execute("DELETE FROM episode_progress WHERE scope=?",Scopes.validate(scope))}
}
