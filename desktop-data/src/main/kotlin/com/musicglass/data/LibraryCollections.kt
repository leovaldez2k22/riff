package com.musicglass.data

/** Only enum-owned identifiers are interpolated; ids and scope always remain bound parameters. */
enum class LibraryCollectionKind(val table:String,val titleColumn:String,val trackColumn:String) {
    ALBUM("album","title","album_id"), ARTIST("artist","name","artist_id")
}
data class LibraryCollectionRecord(val id:String,val title:String,val subtitle:String,val trackCount:Long,val representative:TrackRecord)

fun SqliteLibraryRepository.collectionIdentities(scope:String,kind:LibraryCollectionKind,artistId:String?=null):List<String> = synchronized(this) {
    Scopes.validate(scope);require(artistId==null||kind==LibraryCollectionKind.ALBUM)
    val filter=if(artistId==null)""else" AND c.artist_id=?"
    val args=if(artistId==null)arrayOf<Any?>(scope)else arrayOf(scope,artistId)
    query("SELECT c.id FROM ${kind.table} c WHERE c.scope=?$filter AND c.${kind.titleColumn}<>'' AND EXISTS(SELECT 1 FROM track t WHERE t.scope=c.scope AND t.${kind.trackColumn}=c.id) ORDER BY c.${kind.titleColumn} COLLATE NOCASE,c.id",*args){it.getString(1)}
}

/** At most one metadata row per collection is decoded, for the requested identities only. */
fun SqliteLibraryRepository.collectionRecords(scope:String,kind:LibraryCollectionKind,ids:List<String>):List<LibraryCollectionRecord> = synchronized(this) {
    Scopes.validate(scope);require(ids.size<=128&&ids.distinct().size==ids.size)
    if(ids.isEmpty())return@synchronized emptyList()
    val subtitle=if(kind==LibraryCollectionKind.ALBUM)"c.artist"else"''"
    val rows=query("""SELECT t.*,c.id AS collection_id,c.${kind.titleColumn} AS collection_title,$subtitle AS collection_subtitle,
        (SELECT count(*) FROM track n WHERE n.scope=c.scope AND n.${kind.trackColumn}=c.id) AS collection_count
        FROM ${kind.table} c JOIN track t ON t.row_id=(SELECT min(p.row_id) FROM track p WHERE p.scope=c.scope AND p.${kind.trackColumn}=c.id)
        WHERE c.scope=? AND c.id IN (${ids.joinToString(","){"?"}})""",*(listOf(scope)+ids).toTypedArray()) {
        LibraryCollectionRecord(it.getString("collection_id"),it.getString("collection_title"),it.getString("collection_subtitle"),it.getLong("collection_count"),SqliteLibraryRepository.track(it))
    }.associateBy{it.id}
    ids.mapNotNull(rows::get)
}
