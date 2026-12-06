package com.musicglass.data

/** Radio Building (0.50.0 phase 7.2): a scoped `Your rooms` membership by provider browse handle. */
data class RadioRoomRecord(
    val scope:String,
    val handle:String,
    val title:String,
    val artworkUrl:String?=null,
    val addedMs:Long=System.currentTimeMillis()
)

/** Clean scoped access to `radio_room`; re-adding a handle refreshes its title and keeps its first-added order. */
class RadioRoomRepository(private val store:SqliteLibraryRepository) {
    private fun validScopes(values:Collection<String>):List<String> {
        val valid=values.map(Scopes::validate).distinct()
        require(valid.size in 1..4){"Radio rooms read one to four scopes"}
        return valid
    }
    private fun row(value:java.sql.ResultSet)=RadioRoomRecord(
        value.getString("scope"),value.getString("handle"),value.getString("title"),value.getString("artwork_url"),value.getLong("added_ms")
    )
    fun add(room:RadioRoomRecord)=store.transaction {
        require(room.handle.length in 1..32768)
        require(room.title.length in 1..16384&&(room.artworkUrl==null||room.artworkUrl.length<=32768)&&room.addedMs>=0)
        execute("""INSERT INTO radio_room(scope,handle,title,artwork_url,added_ms) VALUES(?,?,?,?,?)
            ON CONFLICT(scope,handle) DO UPDATE SET title=excluded.title,artwork_url=COALESCE(excluded.artwork_url,radio_room.artwork_url)""",
            Scopes.validate(room.scope),room.handle,room.title,room.artworkUrl,room.addedMs)
    }
    fun remove(scope:String,handle:String)=store.transaction {
        require(handle.length in 1..32768);execute("DELETE FROM radio_room WHERE scope=? AND handle=?",Scopes.validate(scope),handle)
    }
    fun list(scopes:Collection<String>):List<RadioRoomRecord> {
        val valid=validScopes(scopes)
        return store.query("SELECT * FROM radio_room WHERE scope IN(${valid.joinToString(","){"?"}}) ORDER BY added_ms,scope,handle",*valid.toTypedArray()){row(it)}
    }
    fun contains(scopes:Collection<String>,handle:String):Boolean {
        val valid=validScopes(scopes);require(handle.length in 1..32768)
        val args=buildList<Any?>{addAll(valid);add(handle)}
        return store.query("SELECT 1 FROM radio_room WHERE scope IN(${valid.joinToString(","){"?"}}) AND handle=? LIMIT 1",*args.toTypedArray()){it.getInt(1)}.isNotEmpty()
    }
}
