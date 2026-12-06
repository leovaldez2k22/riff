package com.musicglass.desktop

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.musicglass.desktop.storage.DesktopSessionDb
import kotlinx.serialization.json.*
import java.io.File

internal object DesktopPaths {
    /** Task 11.1: the release channel. One channel for now; a later beta would live beside it in its own folder. */
    const val channel = "stable"
    val root: File get() = File(
        System.getProperty("riff.data.dir") ?: defaultRoot(
            localAppData = System.getenv("LOCALAPPDATA"),
            home = System.getProperty("user.home"),
            xdgDataHome = System.getenv("XDG_DATA_HOME"),
        ).path,
    )
    /** `%LOCALAPPDATA%\Riff\stable` on Windows, `$XDG_DATA_HOME/riff/stable` on Linux when set, or `~/.riff/stable`. */
    internal fun defaultRoot(localAppData: String?, home: String, xdgDataHome: String? = null): File = when {
        !localAppData.isNullOrBlank() -> File(localAppData, "Riff/$channel")
        !xdgDataHome.isNullOrBlank() -> File(xdgDataHome, "riff/$channel")
        else -> File(home, ".riff/$channel")
    }
    /** Where the preview builds (0.1.0) kept their data. */
    internal fun legacyRoot(localAppData: String?, home: String): File =
        localAppData?.let { File(it, "Riff/desktop-preview") } ?: File(home, ".riff/desktop-preview")
}

/** What [migrateDesktopData] did, for its tests and the start-up log. */
internal enum class DataMigration { NotNeeded, Moved, KeptLegacy }

/**
 * Task 11.1: the preview builds' data folder becomes the release channel's. It is moved whole, in one rename on the same
 * drive, so nothing is copied twice and nothing beside it is touched. If the move cannot happen (an old build still
 * has its files open, say), the old folder is used as it is and nothing is lost; the next start tries again.
 */
internal fun migrateDesktopData(legacy: File, target: File): DataMigration {
    if (!legacy.isDirectory) return DataMigration.NotNeeded
    if (target.exists() && (target.list()?.isNotEmpty() != false)) return DataMigration.NotNeeded
    return try {
        target.parentFile?.mkdirs()
        if (target.isDirectory) java.nio.file.Files.delete(target.toPath()) // an empty folder only
        java.nio.file.Files.move(legacy.toPath(), target.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        DataMigration.Moved
    } catch (_: java.io.IOException) { DataMigration.KeptLegacy }
      catch (_: SecurityException) { DataMigration.KeptLegacy }
}

/**
 * FULL-synchronous SQLite checkpoint. No URI leases, tokens or signed URLs are serialized.
 *
 * PLAN.md Task 2.13: the queue and settings checkpoint is written only when it changes. The playing position has its own
 * small row ([savePosition]); [load] lays it over the checkpoint's own position when both are for the same queue
 * revision. A checkpoint save clears the row, so a row on disk is always newer than the checkpoint beside it. Sessions
 * saved before this have no row and load as before.
 */
internal class DesktopSessionRepository(directory: File) : AutoCloseable {
    private val driver: JdbcSqliteDriver
    private val db: DesktopSessionDb
    init {
        check(directory.mkdirs() || directory.isDirectory) { "Cannot create desktop session directory" }
        driver = JdbcSqliteDriver("jdbc:sqlite:${File(directory, "session.sqlite").absolutePath}")
        val version=driver.executeQuery(null,"PRAGMA user_version",{cursor->cursor.next();QueryResult.Value(cursor.getLong(0)?:0)},0).value
        if(version>4) {driver.close();error("Session database was written by a newer app version")}
        driver.execute(null, "PRAGMA journal_mode=WAL", 0)
        driver.execute(null, "PRAGMA synchronous=FULL", 0)
        driver.execute(null, "PRAGMA busy_timeout=5000", 0)
        driver.execute(null, "PRAGMA foreign_keys=ON", 0)
        // DATA-08 (G6b confirmed): keep FULL durability; only cheap read-path tuning is added beside it.
        driver.execute(null, "PRAGMA cache_size=-16384", 0)
        driver.execute(null, "PRAGMA temp_store=MEMORY", 0)
        val exists = driver.executeQuery(null, "SELECT count(*) FROM sqlite_master WHERE type='table' AND name='session_checkpoint'",
            { cursor -> cursor.next(); QueryResult.Value(cursor.getLong(0) == 1L) }, 0).value
        if (!exists) DesktopSessionDb.Schema.create(driver)
        driver.execute(null,"CREATE TABLE IF NOT EXISTS command_receipt(command_id TEXT NOT NULL PRIMARY KEY,revision INTEGER NOT NULL,payload_sha256 TEXT NOT NULL,committed_ms INTEGER NOT NULL)",0)
        driver.execute(null,"CREATE INDEX IF NOT EXISTS receipt_age ON command_receipt(committed_ms)",0)
        driver.execute(null,"CREATE TABLE IF NOT EXISTS session_position(scope TEXT NOT NULL PRIMARY KEY,revision INTEGER NOT NULL,entry_id TEXT NOT NULL,position_ms INTEGER NOT NULL,secondary_id TEXT,secondary_ms INTEGER NOT NULL,updated_ms INTEGER NOT NULL)",0)
        val hasPresentation=driver.executeQuery(null,"SELECT count(*) FROM pragma_table_info('session_position') WHERE name='presented_id'",{cursor->cursor.next();QueryResult.Value(cursor.getLong(0)==1L)},0).value
        if(!hasPresentation)driver.execute(null,"ALTER TABLE session_position ADD COLUMN presented_id TEXT",0)
        val hasDeck=driver.executeQuery(null,"SELECT count(*) FROM pragma_table_info('session_position') WHERE name='presented_secondary'",{cursor->cursor.next();QueryResult.Value(cursor.getLong(0)==1L)},0).value
        if(!hasDeck)driver.execute(null,"ALTER TABLE session_position ADD COLUMN presented_secondary INTEGER NOT NULL DEFAULT 0",0)
        driver.execute(null,"PRAGMA user_version=4",0)
        db = DesktopSessionDb(driver)
    }
    /** Durable writes since open, for the write-rate tests. */
    val queueWrites = java.util.concurrent.atomic.AtomicLong()
    val positionWrites = java.util.concurrent.atomic.AtomicLong()
    @Synchronized fun load(): JsonObject? = db.sessionQueries.readCheckpoint("default").executeAsOneOrNull()?.let {
        check(it.payload.length <= 8 * 1024 * 1024) { "Session checkpoint exceeds limit" }
        val value = normalizeSavedQueue(Json.parseToJsonElement(it.payload).jsonObject.also { value -> check(value["schema"]?.jsonPrimitive?.int == 1) { "Unsupported session version" } })
        val position = db.sessionQueries.readPosition("default").executeAsOneOrNull()?.takeIf { row -> row.revision == it.revision }
            ?: return@let value
        JsonObject(value + mapOf("current" to JsonPrimitive(position.entry_id), "position" to JsonPrimitive(position.position_ms),
            "secondary" to (position.secondary_id?.let(::JsonPrimitive) ?: JsonNull), "secondaryPosition" to JsonPrimitive(position.secondary_ms),
            "presented" to (position.presented_id?.let(::JsonPrimitive)?:JsonNull),
            "presentedSecondary" to JsonPrimitive(position.presented_secondary!=0L||position.presented_id==null&&position.secondary_ms>0)))
    }
    /**
     * T1.6 (c273fcb3): a provider song queued from a podcast page could be checkpointed with `episode=true` even
     * though it is ordinary music. A real episode keeps an `MPSP...` album identity or an explicit Episode kind with a
     * show; only the clearly misclassified song-in-podcast is normalized back to music.
     */
    private fun normalizeSavedQueue(value: JsonObject): JsonObject {
        val queue = value["queue"] as? JsonArray ?: return value
        var changed = false
        val entries = queue.map { element ->
            val entry = element as? JsonObject ?: return@map element
            val song = entry["song"] as? JsonObject ?: return@map entry
            if ((song["episode"] as? JsonPrimitive)?.booleanOrNull != true) return@map entry
            val artist = (song["artist"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val albumId = (song["albumId"] as? JsonPrimitive)?.contentOrNull
            val explicitEpisode = (song["kind"] as? JsonPrimitive)?.contentOrNull?.equals("Episode", ignoreCase = true) == true &&
                listOf("show", "showId", "showTitle").any { field -> !(song[field] as? JsonPrimitive)?.contentOrNull.isNullOrBlank() }
            if (artist.isBlank() || albumId?.startsWith("MPSP") == true || explicitEpisode) entry
            else {
                changed = true
                JsonObject(entry + ("song" to JsonObject(song + ("episode" to JsonPrimitive(false)))))
            }
        }
        return if (changed) JsonObject(value + ("queue" to JsonArray(entries))) else value
    }
    /** Writes the queue and settings checkpoint; see [save]. */
    fun saveQueue(revision: Long, snapshot: JsonObject): String = save(snapshot, revision)
    /** Writes the playing position for queue [revision]. A position for any other revision than the saved checkpoint's is dropped. */
    @Synchronized fun savePosition(revision: Long, entryId: String, positionMs: Long, secondaryId: String? = null, secondaryMs: Long = 0, presentedId: String? = null, presentedSecondary:Boolean=false) {
        require(entryId.length in 1..256 && (secondaryId == null || secondaryId.length in 1..256))
        require(presentedId==null||presentedId==entryId||presentedId==secondaryId){"Presented entry must belong to a saved deck"}
        require(!presentedSecondary||(presentedId!=null&&presentedId==secondaryId)){"Presented incoming deck is not saved"}
        db.transaction {
            if (db.sessionQueries.readCheckpoint("default").executeAsOneOrNull()?.revision != revision) return@transaction
            db.sessionQueries.writePosition("default", revision, entryId, positionMs.coerceAtLeast(0), secondaryId, secondaryMs.coerceAtLeast(0), presentedId, if(presentedSecondary)1L else 0L, System.currentTimeMillis())
            positionWrites.incrementAndGet()
        }
    }
    @Synchronized fun save(value: JsonObject, revision: Long, commandId: String = java.util.UUID.randomUUID().toString()): String {
        val text = value.toString()
        require(text.length <= 8 * 1024 * 1024)
        require(commandId.length in 1..128)
        val digest=java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString(""){"%02x".format(it)}
        db.transaction {
            val receipt=db.sessionQueries.readReceipt(commandId).executeAsOneOrNull()
            if(receipt!=null) { check(receipt.revision==revision && receipt.payload_sha256==digest){"Command identity reused with different checkpoint"};return@transaction }
            val current = db.sessionQueries.readCheckpoint("default").executeAsOneOrNull()
            check(current == null || current.revision <= revision) { "A newer queue checkpoint exists" }
            val now=System.currentTimeMillis()
            db.sessionQueries.writeCheckpoint("default", revision, text, now)
            db.sessionQueries.clearPosition("default")
            queueWrites.incrementAndGet()
            db.sessionQueries.writeReceipt(commandId,revision,digest,now)
            db.sessionQueries.pruneReceipts()
        }
        return commandId
    }
    @Synchronized fun pragma(name: String): String {
        require(name in setOf("journal_mode", "synchronous", "cache_size", "temp_store", "integrity_check"))
        return driver.executeQuery(null, "PRAGMA $name", { c -> c.next(); QueryResult.Value(c.getString(0).orEmpty()) }, 0).value
    }
    @Synchronized override fun close() = driver.close()
}

internal fun SongItem.toSessionJson(): JsonObject = buildJsonObject {
    require(!id.startsWith("http:") && !id.startsWith("https:") && !id.startsWith("riff:")) { "Expiring URLs cannot be checkpointed" }
    put("id", id); put("title", title); put("artist", artist); put("album", album); put("duration", durationMs)
    put("video",isVideo);trackNumber?.let{put("trackNumber",it)};put("episode",isEpisode);put("live",isLive);put("scope",scope); sourcePath?.let{put("path",it)}; artworkKey?.let{put("artwork",it)}; albumId?.let{put("albumId",it)}; artistId?.let{put("artistId",it)}; put("available",available)
    put("color", dominantColor.value.toString()); put("mesh", JsonArray(deckMesh.map(::JsonPrimitive)))
}
internal fun songFromSession(value: JsonObject): SongItem = SongItem(
    value.getValue("id").jsonPrimitive.content,
    value.getValue("title").jsonPrimitive.content,
    value.getValue("artist").jsonPrimitive.content,
    value.getValue("album").jsonPrimitive.content,
    value.getValue("duration").jsonPrimitive.long,
    androidx.compose.ui.graphics.Color(value.getValue("color").jsonPrimitive.content.toULong()),
    value.getValue("mesh").jsonArray.map { it.jsonPrimitive.int }.toIntArray(), emptyList(),
    scope=value["scope"]?.jsonPrimitive?.content ?: "local",
    sourcePath=value["path"]?.jsonPrimitive?.contentOrNull,
    artworkKey=value["artwork"]?.jsonPrimitive?.contentOrNull,
    albumId=value["albumId"]?.jsonPrimitive?.contentOrNull,
    artistId=value["artistId"]?.jsonPrimitive?.contentOrNull,
    available=value["available"]?.jsonPrimitive?.boolean ?: true,
    isEpisode=value["episode"]?.jsonPrimitive?.boolean?:false,
    isLive=value["live"]?.jsonPrimitive?.boolean?:false,
    isVideo=value["video"]?.jsonPrimitive?.boolean?:false,
    trackNumber=value["trackNumber"]?.jsonPrimitive?.intOrNull?.takeIf{it in 1..1000000}
)
