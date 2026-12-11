package com.musicglass.data

import kotlinx.coroutines.CancellationException

data class ProviderLibraryRow(val kind:String,val id:String,val position:Long,val payload:String)
data class ProviderLibrarySnapshot(val revision:Long,val rows:List<ProviderLibraryRow>)
/** Derived remote metadata only. Replacing a complete snapshot never edits local tracks/playlists/history. */
class ProviderLibraryCache(private val store:SqliteLibraryRepository) {
    private fun owner(scope:String)=Scopes.validate(scope).also{require(it.startsWith("account_"))}
    fun load(scope:String):ProviderLibrarySnapshot? {
        owner(scope)
        return store.readSnapshot{
            val revision=store.query("SELECT revision FROM provider_library_snapshot WHERE scope=?",scope){it.getLong(1)}.singleOrNull()?:return@readSnapshot null
            val rows=store.query("SELECT kind,id,position,payload FROM provider_library_entry WHERE scope=? ORDER BY kind,position",scope){ProviderLibraryRow(it.getString(1),it.getString(2),it.getLong(3),it.getString(4))}
            ProviderLibrarySnapshot(revision,rows)
        }
    }
    fun replace(scope:String,revision:Long,rows:List<ProviderLibraryRow>,accept:()->Boolean={true}) {
        owner(scope);require(revision>=0&&rows.size<=100000)
        // Songs: the account's saved library songs, as the phone's Songs list (owner, 11 December 2026).
        require(rows.all{it.kind in setOf("Playlists","Favorites","Albums","Artists","Songs","Landing")&&it.id.matches(Regex("[A-Za-z0-9_-]{1,300}"))&&it.position>=0&&it.payload.toByteArray().size<=32768})
        require(rows.map{it.kind to it.id}.distinct().size==rows.size)
        store.transaction(durable=true){
            if(!accept())throw CancellationException("Account changed while caching library")
            val previous=query("SELECT revision FROM provider_library_snapshot WHERE scope=?",scope){it.getLong(1)}.singleOrNull()?:0
            require(revision>=previous){"Older library revision"}
            execute("DELETE FROM provider_library_entry WHERE scope=?",scope)
            execute("INSERT INTO provider_library_snapshot VALUES(?,?,?) ON CONFLICT(scope) DO UPDATE SET revision=excluded.revision,updated_ms=excluded.updated_ms",scope,revision,System.currentTimeMillis())
            // HOST-07: 500-row prepared batches inside the existing atomic replace instead of one execute per row.
            addBatch("INSERT INTO provider_library_entry VALUES(?,?,?,?,?)",rows){statement,row->
                statement.setString(1,scope);statement.setString(2,row.kind);statement.setString(3,row.id);statement.setLong(4,row.position);statement.setString(5,row.payload)
            }
            if(!accept())throw CancellationException("Account changed while caching library")
        }
    }
}
