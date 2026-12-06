package com.musicglass.data

/** Search (0.50.0 phase 6.2): a recent find with enough presentation data to redraw it without the network. */
data class RecentSearchRecord(
    val scope:String,
    val queryKey:String,
    val kind:String,
    val itemId:String?=null,
    val title:String,
    val subtitle:String="",
    val artworkUrl:String?=null,
    val updatedMs:Long=System.currentTimeMillis()
)

/**
 * Clean scoped access to `recent_search`. At most [MAX_PER_SCOPE] finds are retained per scope; the table is
 * deliberately excluded from `riff-sync` and portable export so the wire format stays backward compatible.
 */
class RecentSearchRepository(private val store:SqliteLibraryRepository) {
    companion object { const val MAX_PER_SCOPE=30 }
    private fun row(value:java.sql.ResultSet)=RecentSearchRecord(
        value.getString("scope"),value.getString("query_key"),value.getString("kind"),value.getString("item_id"),
        value.getString("title"),value.getString("subtitle"),value.getString("artwork_url"),value.getLong("updated_ms")
    )
    fun record(recent:RecentSearchRecord)=store.transaction {
        require(recent.queryKey.length in 1..512)
        require(recent.kind.length in 1..64&&recent.kind.none{it<' '})
        require(recent.itemId==null||recent.itemId.length in 1..32768)
        require(recent.title.length in 1..16384&&recent.subtitle.length<=16384&&(recent.artworkUrl==null||recent.artworkUrl.length<=32768))
        require(recent.updatedMs>=0)
        val scope=Scopes.validate(recent.scope)
        execute("""INSERT INTO recent_search(scope,query_key,kind,item_id,title,subtitle,artwork_url,updated_ms) VALUES(?,?,?,?,?,?,?,?)
            ON CONFLICT(scope,query_key) DO UPDATE SET kind=excluded.kind,item_id=excluded.item_id,title=excluded.title,
            subtitle=excluded.subtitle,artwork_url=excluded.artwork_url,updated_ms=excluded.updated_ms""",
            scope,recent.queryKey,recent.kind,recent.itemId,recent.title,recent.subtitle,recent.artworkUrl,recent.updatedMs)
        execute("DELETE FROM recent_search WHERE scope=? AND query_key NOT IN(SELECT query_key FROM recent_search WHERE scope=? ORDER BY updated_ms DESC,query_key LIMIT ?)",scope,scope,MAX_PER_SCOPE)
    }
    fun list(scope:String,limit:Int=MAX_PER_SCOPE):List<RecentSearchRecord> {
        Scopes.validate(scope);require(limit in 1..MAX_PER_SCOPE)
        return store.query("SELECT * FROM recent_search WHERE scope=? ORDER BY updated_ms DESC,query_key LIMIT ?",scope,limit){row(it)}
    }
    fun remove(scope:String,queryKey:String)=store.transaction {
        require(queryKey.length in 1..512);execute("DELETE FROM recent_search WHERE scope=? AND query_key=?",Scopes.validate(scope),queryKey)
    }
    fun clear(scope:String)=store.transaction {execute("DELETE FROM recent_search WHERE scope=?",Scopes.validate(scope))}
}
