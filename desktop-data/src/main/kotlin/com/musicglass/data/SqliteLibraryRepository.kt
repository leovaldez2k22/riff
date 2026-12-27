package com.musicglass.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.musicglass.data.db.LibraryDb
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext

/** One serialized connection owns real relational SQLite. Flows invalidate only after a committed transaction. */
enum class TrackSort(internal val column:String) { TITLE("title COLLATE NOCASE"), ARTIST("artist COLLATE NOCASE"), ALBUM("album COLLATE NOCASE"), DURATION("duration_ms"), DATE_ADDED("added_ms") }

enum class LibraryMigrationCheckpoint { BEFORE_DDL, AFTER_DDL, BEFORE_COMMIT, AFTER_COMMIT }

class SqliteLibraryRepository(
    val directory:File,
    private val migrationObserver:(LibraryMigrationCheckpoint)->Unit={}
):AutoCloseable {
    private var connection:Connection
    private val statements=linkedMapOf<String,PreparedStatement>()
    private val trackPages = TrackMetadataCache()
    private var cachedTrackOrder: Pair<String, List<String>>? = null
    private var cachedDataVersion = -1L
    private val revision=MutableStateFlow(0L)
    val revisions:StateFlow<Long> = revision
    private val metadataRevision=MutableStateFlow(0L)
    val metadataRevisions:StateFlow<Long> = metadataRevision
    private var metadataTouched=false
    /** J6: rows of this PC's own songs. Every YouTube page writes tracks too, and those must not reload the whole local library. */
    private val localTrackRevision=MutableStateFlow(0L)
    val localTrackRevisions:StateFlow<Long> = localTrackRevision
    private var localTracksTouched=false
    private val playlistRevision=MutableStateFlow(0L)
    val playlistRevisions:StateFlow<Long> = playlistRevision
    private var playlistTouched=false
    private val downloadRevision=MutableStateFlow(0L)
    val downloadRevisions:StateFlow<Long> = downloadRevision
    private var downloadTouched=false
    private val scanIssueRevision=MutableStateFlow(0L)
    val scanIssueRevisions:StateFlow<Long> = scanIssueRevision
    private var scanIssueTouched=false
    private val lyricsSearchRevision=MutableStateFlow(0L)
    val lyricsSearchRevisions:StateFlow<Long> = lyricsSearchRevision
    private var lyricsSearchTouched=false
    /** DATA-06: history, Encore, privacy and track metadata writes gate history/Encore readers once per commit. */
    private val historyRevision=MutableStateFlow(0L)
    val historyRevisions:StateFlow<Long> = historyRevision
    private var historyTouched=false
    private val lyricsWrite=Regex("(?i)\\b(?:INSERT(?:\\s+OR\\s+\\w+)?\\s+INTO|UPDATE|DELETE\\s+FROM)\\s+(?:lyrics_cache|downloaded_lyrics)\\b")
    internal fun touchLyricsSearch(){lyricsSearchTouched=true}
    private val metadataWrite=Regex("""(?i)\b(?:INSERT(?:\s+OR\s+\w+)?\s+INTO|UPDATE|DELETE\s+FROM)\s+(?:track|album|artist)\b""")
    private val trackWrite=Regex("""(?i)\b(?:INSERT(?:\s+OR\s+\w+)?\s+INTO|UPDATE|DELETE\s+FROM)\s+track\b""")
    private val playlistWrite=Regex("""(?i)\b(?:INSERT(?:\s+OR\s+\w+)?\s+INTO|UPDATE|DELETE\s+FROM)\s+(?:playlist|playlist_entry)\b""")
    private val downloadWrite=Regex("""(?i)\b(?:INSERT(?:\s+OR\s+\w+)?\s+INTO|UPDATE|DELETE\s+FROM)\s+download_job\b""")
    private val scanIssueWrite=Regex("""(?i)\b(?:INSERT(?:\s+OR\s+\w+)?\s+INTO|UPDATE|DELETE\s+FROM)\s+scan_issue\b""")
    /** DATA-06 contract: track/album/artist and every maintained history/Encore rollup bump [historyRevisions]. */
    private val historyWrite=Regex("""(?i)\b(?:INSERT(?:\s+OR\s+\w+)?\s+INTO|UPDATE|DELETE\s+FROM)\s+(?:history_span|history_occurrence|history_epoch|daily_total|encore_daily|encore_lifetime|encore_hourly|privacy_preference|track|album|artist)\b""")
    /** DATA-02+04: each distinct SQL string is classified once; [execute] then reuses the bitmask. */
    private val writeClasses=HashMap<String,Int>()
    /** Test/diagnostic counter proving unrelated writes never evict the 64 MB metadata page cache. */
    internal var trackCacheClearCount:Long=0L
        private set
    init {
        check(directory.mkdirs()||directory.isDirectory)
        val url="jdbc:sqlite:${File(directory,"library.sqlite").absolutePath}"
        JdbcSqliteDriver(url).use {driver->
            val version=driver.executeQuery(null,"PRAGMA user_version",{c->c.next();app.cash.sqldelight.db.QueryResult.Value(c.getLong(0)?:0)},0).value
            check(version in 0..19){"Library was written by a newer app"}
            if(version==0L){LibraryDb(driver).transaction{LibraryDb.Schema.create(driver);driver.execute(null,"PRAGMA user_version=19",0)}}
            if(version in 1L..18L){LibraryDb(driver).transaction{
                val collisions=driver.executeQuery(null,"SELECT count(*) FROM(SELECT scope,occurrence FROM history_span GROUP BY scope,occurrence HAVING count(DISTINCT track_id)>1)",{c->c.next();app.cash.sqldelight.db.QueryResult.Value(c.getLong(0)?:0)},0).value
                check(collisions==0L){"Legacy listening occurrence contains multiple recording identities; database preserved for review"}
                migrationObserver(LibraryMigrationCheckpoint.BEFORE_DDL)
                LibraryDb.Schema.migrate(driver,version,19)
                migrationObserver(LibraryMigrationCheckpoint.AFTER_DDL)
                driver.execute(null,"PRAGMA user_version=19",0)
                migrationObserver(LibraryMigrationCheckpoint.BEFORE_COMMIT)
            };migrationObserver(LibraryMigrationCheckpoint.AFTER_COMMIT)}
        }
        connection=DriverManager.getConnection(url)
        connection.createStatement().use{statement->
            statement.execute("PRAGMA journal_mode=WAL");statement.execute("PRAGMA synchronous=NORMAL");statement.execute("PRAGMA foreign_keys=ON");statement.execute("PRAGMA busy_timeout=5000")
            // N3 (23 December 2026): the disc number is added beside the versioned schema, as the tables below are, because
            // raising the version would keep the released 0.50.0 from opening the library again.
            if(statement.executeQuery("SELECT count(*) FROM pragma_table_info('track') WHERE name='disc_number'").use{it.next();it.getInt(1)==0})
                statement.execute("ALTER TABLE track ADD COLUMN disc_number INTEGER CHECK(disc_number IS NULL OR disc_number BETWEEN 0 AND $MOST_DISCS)")
            val ftsSql=statement.executeQuery("SELECT sql FROM sqlite_master WHERE name='track_fts'").use{if(it.next())it.getString(1).orEmpty() else ""}
            val trigramReady=ftsSql.contains("trigram",ignoreCase=true)&&ftsSql.contains("searchable",ignoreCase=true)
            val complete=trigramReady&&statement.executeQuery("SELECT count(*) FROM sqlite_master WHERE name IN('track_fts','track_ai','track_ad','track_au')").use{it.next();it.getInt(1)==4}
            // Lag audit (11 December 2026): on an ordinary start everything below already exists; one look at the schema
            // replaces sixteen statements and a write transaction.
            val extras=listOf("library_sort_artist","library_sort_album","library_sort_duration","library_sort_added","album_scope_title",
                "artist_scope_name","album_scope_artist","encore_repeat","track_album_order","track_artist_order","sync_seq",
                "sync_account_alias","lyrics_phrase_fts")
            val extrasReady=complete&&statement.executeQuery("SELECT count(*) FROM sqlite_master WHERE name IN(${extras.joinToString(","){"'$it'"}})").use{it.next();it.getInt(1)==extras.size}
                &&statement.executeQuery("SELECT count(*) FROM sync_seq").use{it.next();it.getInt(1)>0}
            if(!extrasReady){
            connection.autoCommit=false
            try{
            for ((name,column) in listOf("artist" to "artist COLLATE NOCASE","album" to "album COLLATE NOCASE","duration" to "duration_ms","added" to "added_ms"))
                statement.execute("CREATE INDEX IF NOT EXISTS library_sort_${name} ON track(scope,$column,id)")
            statement.execute("CREATE INDEX IF NOT EXISTS album_scope_title ON album(scope,title COLLATE NOCASE,id)")
            statement.execute("CREATE INDEX IF NOT EXISTS artist_scope_name ON artist(scope,name COLLATE NOCASE,id)")
            statement.execute("CREATE INDEX IF NOT EXISTS album_scope_artist ON album(scope,artist_id,title COLLATE NOCASE,id)")
            statement.execute("CREATE INDEX IF NOT EXISTS encore_repeat ON encore_daily(kind,day,key,scope,plays,title)")
            // DATA-01: 100k-track album/artist pages seek the scope's added-order rows without a table scan.
            statement.execute("CREATE INDEX IF NOT EXISTS track_album_order ON track(scope, album_id, added_ms, id)")
            statement.execute("CREATE INDEX IF NOT EXISTS track_artist_order ON track(scope, artist_id, added_ms, id)")
            statement.execute("CREATE TABLE IF NOT EXISTS sync_seq(next INTEGER NOT NULL)")
            statement.execute("INSERT INTO sync_seq(next) SELECT COALESCE(MAX(seq), 0) + 1 FROM sync_change_log WHERE NOT EXISTS(SELECT 1 FROM sync_seq)")
            statement.execute("CREATE TABLE IF NOT EXISTS sync_account_alias(wire_account TEXT PRIMARY KEY, local_scope TEXT NOT NULL UNIQUE, updated_ms INTEGER NOT NULL)")
            statement.execute("CREATE VIRTUAL TABLE IF NOT EXISTS lyrics_phrase_fts USING fts5(scope UNINDEXED,track UNINDEXED,tokens,detail=none)")
            if(!complete){
                statement.execute("DROP TRIGGER IF EXISTS track_ai")
                statement.execute("DROP TRIGGER IF EXISTS track_ad")
                statement.execute("DROP TRIGGER IF EXISTS track_au")
                statement.execute("DROP TABLE IF EXISTS track_fts")
                val pending=mutableListOf<Pair<Long,String>>()
                statement.executeQuery("SELECT row_id,title,artist,album FROM track WHERE searchable='' AND (title!='' OR artist!='' OR album!='')").use{rows->
                    while(rows.next())pending+=rows.getLong(1) to foldSearchText("${rows.getString(2)} ${rows.getString(3)} ${rows.getString(4)}")
                }
                if(pending.isNotEmpty()){
                    connection.prepareStatement("UPDATE track SET searchable=? WHERE row_id=?").use{ps->
                        for((rowId,folded) in pending){ps.setString(1,folded);ps.setLong(2,rowId);ps.addBatch()}
                        ps.executeBatch()
                    }
                }
            }
            statement.execute("CREATE VIRTUAL TABLE IF NOT EXISTS track_fts USING fts5(searchable,scope UNINDEXED,content='track',content_rowid='row_id',tokenize='trigram case_sensitive 0')")
            statement.execute("CREATE TRIGGER IF NOT EXISTS track_ai AFTER INSERT ON track BEGIN INSERT INTO track_fts(rowid,searchable,scope) VALUES(new.row_id,new.searchable,new.scope); END")
            statement.execute("CREATE TRIGGER IF NOT EXISTS track_ad AFTER DELETE ON track BEGIN INSERT INTO track_fts(track_fts,rowid,searchable,scope) VALUES('delete',old.row_id,old.searchable,old.scope); END")
            statement.execute("CREATE TRIGGER IF NOT EXISTS track_au AFTER UPDATE OF searchable ON track BEGIN INSERT INTO track_fts(track_fts,rowid,searchable,scope) VALUES('delete',old.row_id,old.searchable,old.scope); INSERT INTO track_fts(rowid,searchable,scope) VALUES(new.row_id,new.searchable,new.scope); END")
            if(!complete)statement.execute("INSERT INTO track_fts(track_fts) VALUES('rebuild')")
            connection.commit()
            }catch(error:Throwable){connection.rollback();connection.close();throw error}
            finally{if(!connection.isClosed)connection.autoCommit=true}
            }
        }
    }
    @Synchronized fun <T> transaction(durable:Boolean=false,action:SqliteLibraryRepository.()->T):T {
        if(!connection.autoCommit)return action()
        if(durable)connection.createStatement().use{it.execute("PRAGMA synchronous=FULL")}
        connection.autoCommit=false
        try {val result=action();connection.commit();revision.value++;if(metadataTouched)metadataRevision.value++;if(localTracksTouched)localTrackRevision.value++;localTracksTouched=false;if(playlistTouched)playlistRevision.value++;if(downloadTouched)downloadRevision.value++;if(scanIssueTouched)scanIssueRevision.value++;if(lyricsSearchTouched)lyricsSearchRevision.value++;if(historyTouched)historyRevision.value++;metadataTouched=false;playlistTouched=false;downloadTouched=false;scanIssueTouched=false;lyricsSearchTouched=false;historyTouched=false;return result}
        catch(error:Throwable){connection.rollback();metadataTouched=false;playlistTouched=false;downloadTouched=false;scanIssueTouched=false;lyricsSearchTouched=false;historyTouched=false;clearTrackCache();throw error}
        finally{connection.autoCommit=true;if(durable)connection.createStatement().use{it.execute("PRAGMA synchronous=NORMAL")}}
    }
    /** Export reads one committed generation without emitting a write revision. Caller holds the swap read gate. */
    @Synchronized internal fun <T> readSnapshot(action:()->T):T {
        if(!connection.autoCommit)return action()
        connection.autoCommit=false
        try{val result=action();connection.commit();return result}
        catch(error:Throwable){connection.rollback();throw error}
        finally{connection.autoCommit=true}
    }
    @Synchronized internal fun <T> savepoint(action:()->T):T {
        val point=connection.setSavepoint()
        val priorMetadataTouched=metadataTouched
        val priorPlaylistTouched=playlistTouched
        val priorDownloadTouched=downloadTouched
        val priorScanIssueTouched=scanIssueTouched
        val priorLyricsTouched=lyricsSearchTouched
        val priorHistoryTouched=historyTouched
        try {val result=action();connection.releaseSavepoint(point);return result}
        catch(error:Throwable){connection.rollback(point);connection.releaseSavepoint(point);metadataTouched=priorMetadataTouched;playlistTouched=priorPlaylistTouched;downloadTouched=priorDownloadTouched;scanIssueTouched=priorScanIssueTouched;lyricsSearchTouched=priorLyricsTouched;historyTouched=priorHistoryTouched;clearTrackCache();throw error}
    }
    private fun statement(sql:String,args:Array<out Any?>):PreparedStatement=statements.getOrPut(sql){connection.prepareStatement(sql)}.also{statement->
        statement.clearParameters();args.forEachIndexed{index,value->statement.setObject(index+1,value)}
    }
    /** DATA-02+04: one regex sweep per distinct SQL string, reused for every later execution. */
    private fun classifyWrite(sql:String):Int=writeClasses.getOrPut(sql){
        var mask=0
        if(metadataWrite.containsMatchIn(sql))mask=mask or WriteClass.METADATA
        if(trackWrite.containsMatchIn(sql))mask=mask or WriteClass.LOCAL_TRACK
        if(playlistWrite.containsMatchIn(sql))mask=mask or WriteClass.PLAYLIST
        if(downloadWrite.containsMatchIn(sql))mask=mask or WriteClass.DOWNLOAD
        if(scanIssueWrite.containsMatchIn(sql))mask=mask or WriteClass.SCAN_ISSUE
        if(lyricsWrite.containsMatchIn(sql))mask=mask or WriteClass.LYRICS
        if(historyWrite.containsMatchIn(sql))mask=mask or WriteClass.HISTORY
        mask
    }
    /** Marks the same revision families [execute] used to mark per statement, from one cached bitmask. */
    private fun markWrites(mask:Int){
        if(mask and WriteClass.METADATA!=0){metadataTouched=true}
        if(mask and WriteClass.LOCAL_TRACK!=0)localTracksTouched=true
        if(mask and (WriteClass.METADATA or WriteClass.PLAYLIST)!=0)playlistTouched=true
        if(mask and (WriteClass.METADATA or WriteClass.DOWNLOAD)!=0)downloadTouched=true
        if(mask and WriteClass.SCAN_ISSUE!=0)scanIssueTouched=true
        if(mask and (WriteClass.METADATA or WriteClass.LYRICS)!=0)lyricsSearchTouched=true
        if(mask and WriteClass.HISTORY!=0)historyTouched=true
        // DATA-02: only metadata or saved-lyric writes can change the decoded rows the page cache holds.
        if(mask and (WriteClass.METADATA or WriteClass.LYRICS)!=0)clearTrackCache()
    }
    @Synchronized internal fun execute(sql:String,vararg args:Any?):Int {
        val mask=classifyWrite(sql)
        val changed=statement(sql,args).executeUpdate()
        if(changed>0)markWrites(mask)
        return changed
    }
    /** NET-08/HOST-07: prepared-statement batches inside the caller's transaction; 500 rows per round trip. */
    @Synchronized internal fun <T> addBatch(sql:String,values:Iterable<T>,bind:(PreparedStatement,T)->Unit):Int {
        val batch=statements.getOrPut(sql){connection.prepareStatement(sql)}
        var total=0
        var pending=0
        try{
            batch.clearBatch()
            for(value in values){
                bind(batch,value);batch.addBatch();pending++
                if(pending==BATCH_ROWS){total+=batch.executeBatch().size;pending=0}
            }
            if(pending>0)total+=batch.executeBatch().size
        }catch(error:Throwable){runCatching{batch.clearBatch()};throw error}
        return total
    }
    @Synchronized internal fun <T> query(sql:String,vararg args:Any?,map:(ResultSet)->T):List<T> = statement(sql,args).executeQuery().use{rows->buildList{while(rows.next())add(map(rows))}}
    /** Large history rebuilds retain day totals, not every listening span, in JVM memory. */
    @Synchronized internal fun forEachRow(sql:String,vararg args:Any?,read:(ResultSet)->Unit){
        statement(sql,args).executeQuery().use{rows->while(rows.next())read(rows)}
    }
    private val upsertTrackSql="""INSERT INTO track(scope,id,title,artist,album,duration_ms,source_kind,source_path,file_identity,artist_id,album_id,artwork_key,artwork_url,available,codec,added_ms,is_episode,is_live,is_video,track_number,disc_number,searchable)
        VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(scope,id) DO UPDATE SET title=excluded.title,artist=excluded.artist,album=excluded.album,duration_ms=excluded.duration_ms,
        source_path=excluded.source_path,file_identity=excluded.file_identity,artist_id=excluded.artist_id,album_id=excluded.album_id,
        artwork_key=COALESCE(excluded.artwork_key,track.artwork_key),artwork_url=COALESCE(excluded.artwork_url,track.artwork_url),available=excluded.available,codec=excluded.codec,is_episode=MAX(track.is_episode,excluded.is_episode),is_live=MAX(track.is_live,excluded.is_live),is_video=MAX(track.is_video,excluded.is_video),track_number=COALESCE(excluded.track_number,track.track_number),disc_number=COALESCE(excluded.disc_number,track.disc_number),searchable=excluded.searchable
        RETURNING *"""
    private fun validate(track:TrackRecord){
        Scopes.validate(track.scope);require(track.id.length in 1..32768 && track.title.length<=16384 && track.durationMs>=0 && (track.trackNumber==null||track.trackNumber in 1..1000000)&&(track.discNumber==null||track.discNumber in 0..MOST_DISCS))
        require(track.sourceKind in setOf("local","youtube"))
    }
    /** DATA-03: one canonical row comes straight back from SQLite; a second [get] decode is never needed. */
    private fun writeTrack(track:TrackRecord,artists:MutableSet<String>?,albums:MutableSet<String>?):TrackRecord {
        validate(track)
        val artistId=track.artistId?:track.artist.takeIf{it.isNotBlank()&&it!="Unknown artist"}?.let{"local-artist:${digest(it)}"}
        val albumId=track.albumId?:track.album.takeIf{it.isNotBlank()}?.let{localAlbumId(track.artist,it)}
        val filed=albumId!=null&&albumId.startsWith(LOCAL_ALBUM)&&albumId!=localAlbumId(track.artist,track.album)
        if(artistId!=null&&(artists==null||artists.add(track.scope+"\u0000"+artistId+"\u0000"+track.artist+"\u0000"+track.artworkUrl)))
            execute("INSERT INTO artist(scope,id,name,artwork_url) VALUES(?,?,?,?) ON CONFLICT(scope,id) DO UPDATE SET name=excluded.name,artwork_url=COALESCE(excluded.artwork_url,artist.artwork_url)",track.scope,artistId,track.artist,track.artworkUrl)
        if(albumId!=null&&(albums==null||albums.add(track.scope+"\u0000"+albumId+"\u0000"+track.album+"\u0000"+track.artist+"\u0000"+artistId+"\u0000"+track.artworkUrl)))
            if(filed)execute("INSERT INTO album(scope,id,title,artist,artist_id,artwork_url) VALUES(?,?,?,?,?,?) ON CONFLICT(scope,id) DO UPDATE SET artwork_url=COALESCE(album.artwork_url,excluded.artwork_url)",track.scope,albumId,track.album,track.artist,artistId,track.artworkUrl)
            else execute("INSERT INTO album(scope,id,title,artist,artist_id,artwork_url) VALUES(?,?,?,?,?,?) ON CONFLICT(scope,id) DO UPDATE SET title=excluded.title,artist=excluded.artist,artist_id=excluded.artist_id,artwork_url=COALESCE(excluded.artwork_url,album.artwork_url)",track.scope,albumId,track.album,track.artist,artistId,track.artworkUrl)
        val searchable=foldSearchText("${track.title} ${track.artist} ${track.album}")
        val canonical=statement(upsertTrackSql,arrayOf<Any?>(track.scope,track.id,track.title,track.artist,track.album,track.durationMs,track.sourceKind,track.sourcePath,track.fileIdentity,artistId,albumId,track.artworkKey,track.artworkUrl,track.available,track.codec,track.addedMs,track.isEpisode,track.isLive,track.isVideo,track.trackNumber,track.discNumber,searchable)).executeQuery().use{rows->
            check(rows.next()){"Track upsert returned no canonical row"};SqliteLibraryRepository.track(rows)
        }
        markWrites(WriteClass.METADATA or WriteClass.HISTORY or if(track.scope==Scopes.LOCAL)WriteClass.LOCAL_TRACK else 0)
        return canonical
    }
    @Synchronized fun upsert(track:TrackRecord):Unit {
        transaction {writeTrack(track,null,null)}
    }
    @Synchronized fun upsertAll(tracks: Sequence<TrackRecord>) {
        val imported = TrackMetadataCache()
        val before = query("PRAGMA data_version") { it.getLong(1) }.single()
        var importedScope: String? = null
        var mixedScopes = false
        var order: List<String>? = null
        transaction {
            // DATA-03: repeated artists/albums inside one import batch are written once.
            val artists = HashSet<String>()
            val albums = HashSet<String>()
            tracks.forEach { value ->
                if (importedScope == null) importedScope = value.scope
                else if (importedScope != value.scope) mixedScopes = true
                imported.put(writeTrack(value, artists, albums))
            }
            if (!mixedScopes && importedScope != null) {
                order = readTrackOrder(checkNotNull(importedScope))
            }
        }
        refreshTrackCache()
        if (cachedDataVersion == before) {
            imported.values().forEach(trackPages::put)
            order?.let { cachedTrackOrder = checkNotNull(importedScope) to it }
        }
    }
    @Synchronized fun tracks(scope: String, limit: Int = 500, offset: Long = 0): List<TrackRecord> {
        Scopes.validate(scope)
        require(limit in 1..5000 && offset >= 0)
        refreshTrackCache()
        // The covering title index supplies page identity/order without decoding every metadata column again.
        val order = cachedTrackOrder?.takeIf { it.first == scope }?.second
        val cached = if (order != null) {
            val start = offset.coerceAtMost(order.size.toLong()).toInt()
            order.subList(start, (start + limit).coerceAtMost(order.size)).map { trackPages.get(scope, it) }
        } else {
            query("SELECT id FROM track WHERE scope=? ORDER BY title COLLATE NOCASE,id LIMIT ? OFFSET ?", scope, limit, offset) { row ->
                trackPages.get(scope, row.getString(1))
            }
        }
        val version = cachedDataVersion
        refreshTrackCache()
        if (version == cachedDataVersion && cached.all { it != null }) return cached.filterNotNull()
        return query("SELECT * FROM track WHERE scope=? ORDER BY title COLLATE NOCASE,id LIMIT ? OFFSET ?", scope, limit, offset) { row ->
            track(row).also(trackPages::put)
        }
    }

    /** Enum-owned SQL keeps sorting safe and stable; metadata is decoded only for the requested page. */
    @Synchronized fun pagedTracks(scope:String,sort:TrackSort,offset:Int,limit:Int,descending:Boolean=false):List<TrackRecord> {
        Scopes.validate(scope);require(offset>=0&&limit in 1..5000)
        if(sort==TrackSort.TITLE&&!descending)return tracks(scope,limit,offset.toLong())
        val direction=if(descending)"DESC" else "ASC"
        return query("SELECT * FROM track WHERE scope=? ORDER BY ${sort.column} $direction,id $direction LIMIT ? OFFSET ?",scope,limit,offset,map=::track)
    }
    @Synchronized fun trackIdentities(scope:String,sort:TrackSort,descending:Boolean=false):List<String> {
        val direction=if(descending)"DESC" else "ASC"
        return query("SELECT id FROM track WHERE scope=? ORDER BY ${sort.column} $direction,id $direction",Scopes.validate(scope)){it.getString(1)}
    }

    /** An import may retain one scope's actual SQLite order, bounded by rows and identifier bytes. */
    private fun readTrackOrder(scope: String): List<String>? {
        val sql = "SELECT id FROM track WHERE scope=? ORDER BY title COLLATE NOCASE,id LIMIT 50001"
        return statement(sql, arrayOf<Any>(scope)).executeQuery().use { rows ->
            val ids = ArrayList<String>()
            var bytes = 0L
            while (rows.next()) {
                val id = rows.getString(1)
                bytes += 48L + id.length.toLong() * 2
                if (ids.size == 50_000 || bytes > 8L * 1024 * 1024) return@use null
                ids.add(id)
            }
            ids
        }
    }

    private fun clearTrackCache() {
        trackCacheClearCount++
        trackPages.clear()
        cachedTrackOrder = null
    }

    private fun refreshTrackCache() {
        val version = query("PRAGMA data_version") { it.getLong(1) }.single()
        if (version != cachedDataVersion) {
            clearTrackCache()
            cachedDataVersion = version
        }
    }

    fun get(scope:String,id:String):TrackRecord?=query("SELECT * FROM track WHERE scope=? AND id=?",Scopes.validate(scope),id,map=::track).singleOrNull()
    fun byIdentity(identity:String):TrackRecord?=query("SELECT * FROM track WHERE scope='local' AND file_identity=? LIMIT 1",identity,map=::track).singleOrNull()
    fun count(scope:String)=query("SELECT count(*) AS n FROM track WHERE scope=?",Scopes.validate(scope)){it.getLong("n")}.single()
    fun search(scope:String,text:String,limit:Int=100,offset:Long=0):List<TrackRecord>{
        Scopes.validate(scope);require(text.length<=500&&limit in 1..5000&&offset>=0)
        val words=foldSearchText(text).trim().split(Regex("\\s+")).filter{it.isNotEmpty()}.take(12)
        if(words.isEmpty())return tracks(scope,limit,offset)
        val trigramWords=words.filter{it.length>=3}
        val shortWords=words.filter{it.length<3}
        val args=mutableListOf<Any?>()
        val sql=StringBuilder()
        if(trigramWords.isNotEmpty()){
            val ftsQuery=trigramWords.joinToString(" AND "){"\"${it.replace("\"","\"\"")}\""}
            sql.append("SELECT t.* FROM track_fts CROSS JOIN track t ON t.row_id=track_fts.rowid WHERE track_fts MATCH ? AND t.scope=?")
            args+=ftsQuery;args+=scope
        }else{
            sql.append("SELECT t.* FROM track t WHERE t.scope=?")
            args+=scope
        }
        for(word in shortWords){
            sql.append(" AND t.searchable LIKE ? ESCAPE '\\'")
            val escaped=word.replace("\\","\\\\").replace("%","\\%").replace("_","\\_")
            args+="%$escaped%"
        }
        sql.append(" LIMIT ? OFFSET ?")
        args+=limit;args+=offset
        return query(sql.toString(),*args.toTypedArray(),map=::track)
    }
    fun observe(scope:String,text:String="",limit:Int=500):Flow<List<TrackRecord>> = revisions.mapLatest{withContext(Dispatchers.IO){if(text.isBlank())tracks(scope,limit)else search(scope,text,limit)}}.distinctUntilChanged()
    fun collection(scope:String,kind:String,id:String,limit:Int=500,offset:Long=0):List<TrackRecord>{
        require(kind in setOf("album","artist"));require(limit in 1..5000&&offset>=0)
        // N3: an album goes by disc, then by track number; a song that names no disc is on the first. Local songs without
        // either number follow by title; others keep the order they came in.
        val order=if(kind=="album")"track_number IS NULL AND COALESCE(disc_number,0)=0,MAX(COALESCE(disc_number,1),1),track_number IS NULL,track_number,CASE WHEN source_kind='local' THEN title END COLLATE NOCASE,added_ms,id" else "added_ms,id"
        return query("SELECT * FROM track WHERE scope=? AND ${kind}_id=? ORDER BY $order LIMIT ? OFFSET ?",Scopes.validate(scope),id,limit,offset,map=::track)
    }
    fun collectionCount(scope:String,kind:String,id:String):Long {
        require(kind in setOf("album","artist"));return query("SELECT count(*) FROM track WHERE scope=? AND ${kind}_id=?",Scopes.validate(scope),id){it.getLong(1)}.single()
    }
    /** The web address of a song whose saved cover is [key]; null when no song has one. */
    fun artworkAddress(key:String):String? =query("SELECT artwork_url FROM track WHERE artwork_key=? AND artwork_url IS NOT NULL LIMIT 1",key){it.getString(1)}.firstOrNull()
    fun setArtwork(scope:String,id:String,key:String)=transaction{execute("UPDATE track SET artwork_key=? WHERE scope=? AND id=?",key,Scopes.validate(scope),id)}
    fun registerRoot(root:LocalRoot)=transaction{execute("INSERT INTO local_root(id,path,recursive,generation) VALUES(?,?,?,0) ON CONFLICT(id) DO UPDATE SET path=excluded.path,recursive=excluded.recursive",root.id,root.path,root.recursive)}
    fun roots():List<LocalRoot> =query("SELECT * FROM local_root ORDER BY path"){LocalRoot(it.getString("id"),it.getString("path"),it.getBoolean("recursive"))}
    fun rootSummaries():Map<String,RootSummary> =query("SELECT root_id,count(DISTINCT track_id),coalesce(sum(size_bytes),0) FROM file_location WHERE available=1 AND root_id IS NOT NULL GROUP BY root_id"){it.getString(1) to RootSummary(it.getInt(2),it.getLong(3))}.toMap()
    /** Feature 36: Riff stops looking at this folder and leaves its songs out. No file is touched; adding the folder again brings them back. */
    fun forgetRoot(root:String)=transaction{markRootUnavailable(root);execute("DELETE FROM scan_issue WHERE root_id=?",root);execute("DELETE FROM local_root WHERE id=?",root)}
    fun scanIssue(root:String,path:String,reason:String)=transaction{
        execute("INSERT INTO scan_issue VALUES(?,?,?,?) ON CONFLICT(root_id,path) DO UPDATE SET reason=excluded.reason,observed_ms=excluded.observed_ms",root,path.take(32768),reason.take(300),System.currentTimeMillis())
        execute("DELETE FROM scan_issue WHERE root_id=? AND rowid IN(SELECT rowid FROM scan_issue WHERE root_id=? ORDER BY observed_ms DESC LIMIT -1 OFFSET 5000)",root,root)
    }
    fun scanIssues():List<Pair<String,String>> =query("SELECT path,reason FROM scan_issue ORDER BY observed_ms DESC LIMIT 100"){it.getString(1) to it.getString(2)}
    fun nextScan(root:String):Long=transaction{execute("DELETE FROM scan_issue WHERE root_id=?",root);execute("UPDATE local_root SET generation=generation+1 WHERE id=?",root);query("SELECT generation FROM local_root WHERE id=?",root){it.getLong(1)}.single()}
    fun location(path:String):Triple<String,Long,Long>?=query("SELECT track_id,modified_ms,size_bytes FROM file_location WHERE path=? AND available=1",path){Triple(it.getString(1),it.getLong(2),it.getLong(3))}.singleOrNull()
    /** Preserves an existing file location across a transient per-file read/probe error during a root scan. */
    fun touchLocationGeneration(path:String,root:String,generation:Long):Boolean=transaction{
        execute("UPDATE file_location SET generation=? WHERE path=? AND root_id=? AND available=1",generation,path,root)>0
    }
    /** The same for every file under [folder], which Windows would not let this scan open (N2). */
    fun touchLocationsUnder(folder:String,root:String,generation:Long):Int=transaction{
        val prefix=folder.trimEnd('\\','/')+java.io.File.separator
        execute("UPDATE file_location SET generation=? WHERE root_id=? AND available=1 AND substr(path,1,?)=? COLLATE NOCASE",generation,root,prefix.length,prefix)
    }
    fun recordLocation(path:String,root:String?,trackId:String,identity:String,modified:Long,bytes:Long,generation:Long)=transaction{
        val previous=query("SELECT track_id FROM file_location WHERE path=?",path){it.getString(1)}.singleOrNull()
        execute("INSERT INTO file_location(path,root_id,track_id,file_identity,modified_ms,size_bytes,generation,available) VALUES(?,?,?,?,?,?,?,1) ON CONFLICT(path) DO UPDATE SET root_id=COALESCE(excluded.root_id,file_location.root_id),track_id=excluded.track_id,file_identity=excluded.file_identity,modified_ms=excluded.modified_ms,size_bytes=excluded.size_bytes,generation=CASE WHEN excluded.root_id IS NULL THEN file_location.generation ELSE excluded.generation END,available=1",path,root,trackId,identity,modified,bytes,generation)
        if(previous!=null&&previous!=trackId)execute("UPDATE track SET available=EXISTS(SELECT 1 FROM file_location f WHERE f.track_id=track.id AND f.available=1) WHERE scope='local' AND id=?",previous)
    }
    /** J9 (23 December 2026): what the last scan knew about each file under [root]: when it changed, and its size. */
    fun locationStamps(root:String):Map<String,Pair<Long,Long>> = query("SELECT f.path,f.modified_ms,f.size_bytes FROM file_location f JOIN track t ON t.scope='local' AND t.id=f.track_id AND t.available=1 WHERE f.root_id=? AND f.available=1",root){it.getString(1) to (it.getLong(2) to it.getLong(3))}.toMap()
    /**
     * N3 (23 December 2026): songs saved before Riff read disc numbers. Only the files that need one are read again: every
     * song of an album in which two have the same track number (the longer disc's last tracks clash with none).
     */
    fun filesWithoutDisc(root:String):Set<String> = query("""SELECT f.path FROM file_location f JOIN track t ON t.scope='local' AND t.id=f.track_id
        WHERE f.root_id=? AND f.available=1 AND t.available=1 AND t.disc_number IS NULL
        AND t.album COLLATE NOCASE IN(SELECT album FROM track WHERE scope='local' AND available=1 AND album!='' AND track_number IS NOT NULL GROUP BY album COLLATE NOCASE,track_number HAVING count(*)>1)""",root){it.getString(1)}.toSet()
    /** Files that have not changed since the last scan: seen again, and nothing else is written. */
    fun touchLocations(root:String,generation:Long,paths:List<String>)=transaction{addBatch("UPDATE file_location SET generation=? WHERE path=? AND root_id=?",paths){row,path->row.setLong(1,generation);row.setString(2,path);row.setString(3,root)}}
    /**
     * N12 (23 December 2026): songs of one album name in one folder belong together, also when a guest is named on some of
     * them. They move to the album with the most songs when they share its first artist, or when every song has a track
     * number and none is used twice on one disc, as in a compilation. Returns how many songs moved.
     */
    fun joinSplitAlbums():Int=transaction{
        class Song(val id:String,val artist:String,val albumId:String,val disc:Int,val number:Int?)
        val folders=HashMap<Pair<String,String>,MutableList<Song>>()
        forEachRow("SELECT id,artist,album,album_id,track_number,source_path,disc_number FROM track WHERE scope='local' AND album!='' AND album_id LIKE 'local-album:%' AND source_path IS NOT NULL AND available=1 ORDER BY id"){row->
            val folder=row.getString(6).substringBeforeLast('\\').substringBeforeLast('/')
            folders.getOrPut(folder to row.getString(3).trim().lowercase()){ArrayList()}+=Song(row.getString(1),row.getString(2),row.getString(4),row.getInt(7).coerceAtLeast(1),(row.getObject(5) as? Number)?.toInt())
        }
        var moved=0
        for(songs in folders.values){
            val albums=songs.groupBy{it.albumId};if(albums.size<2)continue
            val main=albums.entries.maxWith(compareBy<Map.Entry<String,List<Song>>>{it.value.size}.thenByDescending{it.key})
            val numbered=songs.all{it.number!=null}&&songs.distinctBy{it.disc to it.number}.size==songs.size
            val lead=firstArtist(main.value.first().artist)
            for((id,others) in albums){
                if(id==main.key||!(numbered||others.all{firstArtist(it.artist)==lead}))continue
                others.forEach{moved+=execute("UPDATE track SET album_id=? WHERE scope='local' AND id=?",main.key,it.id)}
            }
        }
        moved
    }
    fun markRootUnavailable(root:String)=transaction{
        execute("UPDATE file_location SET available=0 WHERE root_id=?",root)
        execute("UPDATE track SET available=EXISTS(SELECT 1 FROM file_location f WHERE f.track_id=track.id AND f.available=1) WHERE scope='local' AND id IN(SELECT track_id FROM file_location WHERE root_id=?)",root)
    }
    /** Files not seen by scan [generation] are gone. J9: while none is, the songs are not rewritten. */
    fun reconcile(root:String,generation:Long)=transaction {
        val gone=execute("UPDATE file_location SET available=0 WHERE root_id=? AND generation<? AND available=1",root,generation)
        if(gone>0)execute("UPDATE track SET available=EXISTS(SELECT 1 FROM file_location f WHERE f.track_id=track.id AND f.available=1),source_path=COALESCE((SELECT path FROM file_location f WHERE f.track_id=track.id AND f.available=1 ORDER BY path LIMIT 1),source_path) WHERE scope='local' AND id IN(SELECT track_id FROM file_location WHERE root_id=?)",root)
    }
    fun queryHistoryEpoch(scope:String):Long=query("SELECT epoch FROM history_epoch WHERE scope=?",Scopes.validate(scope)){it.getLong(1)}.singleOrNull()?:0L
    fun privacy(scope:String):PrivacyPreferences=query("SELECT * FROM privacy_preference WHERE scope=?",Scopes.validate(scope)){PrivacyPreferences(it.getBoolean("save_history"),it.getInt("retention_days"),it.getBoolean("keep_totals"),it.getBoolean("genre_lookup"))}.singleOrNull()?:PrivacyPreferences()
    fun setPrivacy(scope:String,value:PrivacyPreferences)=transaction{
        require(value.retentionDays in setOf(0,30,90,365))
        val prior=privacy(scope)
        if(prior.saveHistory!=value.saveHistory)execute("INSERT INTO history_epoch VALUES(?,1) ON CONFLICT(scope) DO UPDATE SET epoch=epoch+1",scope)
        if(prior.keepTotals!=value.keepTotals){execute("DELETE FROM history_rollup_version WHERE scope=?",scope);execute("DELETE FROM encore_rollup_version WHERE scope=?",scope)}
        execute("INSERT OR REPLACE INTO privacy_preference VALUES(?,?,?,?,?)",Scopes.validate(scope),value.saveHistory,value.retentionDays,value.keepTotals,value.genreLookup)
    }
    fun integrity():String=query("PRAGMA integrity_check"){it.getString(1)}.single()
    @Synchronized fun backup(destination:File){
        require(!destination.exists())
        statements.values.forEach{it.close()};statements.clear()
        connection.prepareStatement("VACUUM INTO ?").use{it.setString(1,destination.absolutePath);it.execute()}
    }
    internal interface SwapReader {
        fun suspendForSwap()
        fun resumeAfterSwap()
    }
    private val swapGate=java.util.concurrent.locks.ReentrantReadWriteLock(true)
    internal fun <T> withDatabaseRead(action:()->T):T {
        val gate=swapGate.readLock();gate.lock();try{return action()}finally{gate.unlock()}
    }
    private val swapReaders=java.util.concurrent.CopyOnWriteArrayList<SwapReader>()
    internal fun registerSwapReader(reader:SwapReader){swapReaders.add(reader)}
    internal fun unregisterSwapReader(reader:SwapReader){swapReaders.remove(reader)}
    private fun reopenConnection():Connection=DriverManager.getConnection("jdbc:sqlite:${File(directory,"library.sqlite").absolutePath}").also{db->
        db.createStatement().use{it.execute("PRAGMA journal_mode=WAL");it.execute("PRAGMA synchronous=NORMAL");it.execute("PRAGMA foreign_keys=ON");it.execute("PRAGMA busy_timeout=5000")}
    }
    /** Serialize all writers and suspend registered Encore readers during the atomic file replacement. */
    internal fun <T> importCopy(action:(SqliteLibraryRepository)->T):Pair<T,File> {
        // Acquire this before the writer monitor: Encore callbacks may need that monitor.
        val gate=swapGate.writeLock();gate.lock();try{return importCopyLocked(action)}finally{gate.unlock()}
    }
    @Synchronized private fun <T> importCopyLocked(action:(SqliteLibraryRepository)->T):Pair<T,File> {
        check(connection.autoCommit){"Cannot import inside a transaction"}
        val staging=java.nio.file.Files.createTempDirectory(directory.toPath(),"android-import-").toFile()
        val candidate=File(staging,"library.sqlite")
        val backup=File(directory,"library.before-import-${java.util.UUID.randomUUID()}.sqlite")
        try{
            backup(candidate)
            val result=SqliteLibraryRepository(staging).use{copy->val value=action(copy);check(copy.integrity()=="ok");value}
            val readers=swapReaders.toList()
            fun publish() {
                readers.forEach{it.suspendForSwap()}
                var closed=false;var published=false
                try {
                    val busy=query("PRAGMA wal_checkpoint(TRUNCATE)"){it.getInt(1)}.single()
                    check(busy==0){"Database is busy; retry import"}
                    java.nio.file.Files.copy(File(directory,"library.sqlite").toPath(),backup.toPath())
                    java.nio.channels.FileChannel.open(backup.toPath(),java.nio.file.StandardOpenOption.WRITE).use{it.force(true)}
                    statements.values.forEach{it.close()};statements.clear();connection.close();closed=true
                    java.nio.file.Files.move(candidate.toPath(),File(directory,"library.sqlite").toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                    published=true;connection=reopenConnection();closed=false
                    clearTrackCache();cachedDataVersion=-1;revision.value++;metadataRevision.value++;localTrackRevision.value++;historyRevision.value++
                }catch(error:Throwable){
                    if(published){
                        if(!closed){connection.close();closed=true}
                        val restore=File(staging,"restore.sqlite");java.nio.file.Files.copy(backup.toPath(),restore.toPath())
                        java.nio.file.Files.move(restore.toPath(),File(directory,"library.sqlite").toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                    }
                    if(closed)connection=reopenConnection()
                    throw error
                }finally{readers.forEach{it.resumeAfterSwap()}}
            }
            publish()
            return result to backup
        }finally{staging.listFiles()?.forEach{it.delete()};staging.delete()}
    }
    @Synchronized override fun close(){clearTrackCache();statements.values.forEach{it.close()};statements.clear();connection.close()}
    /** DATA-02+04: one bit per revision family a statement can touch. */
    private object WriteClass {
        const val METADATA=1
        const val PLAYLIST=2
        const val DOWNLOAD=4
        const val SCAN_ISSUE=8
        const val LYRICS=16
        const val HISTORY=32
        const val LOCAL_TRACK=64
    }
    companion object {
        private const val BATCH_ROWS=500
        private const val LOCAL_ALBUM="local-album:"
        /** The album a local song belongs to by its own tags. */
        fun localAlbumId(artist:String,album:String)=LOCAL_ALBUM+digest(artist+"\u0000"+album)
        private val guests=Regex("""(?i)\s*(?:[(\[]\s*)?\b(?:feat|ft|featuring|with)\b.*|\s*[,;/&].*|\s+x\s+.*""")
        /** "A feat. B", "A, B" and "A & B" all begin with A. */
        fun firstArtist(artist:String)=artist.replace(guests,"").trim().lowercase().ifEmpty{artist.trim().lowercase()}
        fun digest(text:String):String {
            val bytes=MessageDigest.getInstance("SHA-256").digest(text.toByteArray());val hex="0123456789abcdef"
            return buildString(bytes.size*2){for(value in bytes){val n=value.toInt() and 255;append(hex[n ushr 4]);append(hex[n and 15])}}
        }
        internal fun track(row:ResultSet)=TrackRecord(row.getString("scope"),row.getString("id"),row.getString("title"),row.getString("artist"),row.getString("album"),row.getLong("duration_ms"),row.getString("source_kind"),row.getString("source_path"),row.getString("file_identity"),row.getString("artist_id"),row.getString("album_id"),row.getString("artwork_key"),row.getString("artwork_url"),row.getBoolean("available"),row.getString("codec"),row.getLong("added_ms"),row.getBoolean("is_episode"),row.getBoolean("is_live"),row.getBoolean("is_video"),row.getObject("track_number")?.let{(it as Number).toInt()},row.getObject("disc_number")?.let{(it as Number).toInt()})
    }
}

/** Case- and accent-folded searchable text (D32, matching Android CatalogIndex). */
fun foldSearchText(text: String): String {
    if (text.isEmpty()) return ""
    val decomposed = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
    val out = StringBuilder(decomposed.length)
    for (c in decomposed) {
        if (Character.getType(c) != Character.NON_SPACING_MARK.toInt()) {
            out.append(c.lowercaseChar())
        }
    }
    return out.toString()
}

/** Shared across scopes, with both a row cap and an estimated retained-metadata budget. */
private class TrackMetadataCache {
    private data class Key(val scope: String, val id: String)
    private data class Entry(val track: TrackRecord, val bytes: Long)
    private val entries = LinkedHashMap<Key, Entry>(16, 0.75f, true)
    private var bytes = 0L

    fun get(scope: String, id: String): TrackRecord? = entries[Key(scope, id)]?.track

    fun put(track: TrackRecord) {
        val size = 384L + listOf(
            track.scope, track.id, track.title, track.artist, track.album, track.sourceKind, track.sourcePath,
            track.fileIdentity, track.artistId, track.albumId, track.artworkKey, track.artworkUrl, track.codec
        ).sumOf { (it?.length ?: 0).toLong() * 2 }
        val key = Key(track.scope, track.id)
        entries.remove(key)?.let { bytes -= it.bytes }
        if (size > MAX_BYTES) return
        entries[key] = Entry(track, size)
        bytes += size
        val oldest = entries.entries.iterator()
        while (entries.size > MAX_ROWS || bytes > MAX_BYTES) {
            bytes -= oldest.next().value.bytes
            oldest.remove()
        }
    }

    fun values(): List<TrackRecord> = entries.values.map { it.track }

    fun clear() {
        entries.clear()
        bytes = 0L
    }

    companion object {
        private const val MAX_ROWS = 50_000
        private const val MAX_BYTES = 64L * 1024 * 1024
    }
}
