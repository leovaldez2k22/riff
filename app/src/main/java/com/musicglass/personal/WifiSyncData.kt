package com.musicglass.personal

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.musicglass.sync.ChangeBatch
import com.musicglass.sync.SYNC_PLAYLIST_COUNT_FIELD
import com.musicglass.sync.SYNC_PLAYLIST_MAX_BYTES
import com.musicglass.sync.SyncKind
import com.musicglass.sync.SyncRecord
import com.musicglass.sync.SyncStore
import com.musicglass.sync.mergeRecord
import com.musicglass.sync.syncPlaylistComplete
import com.musicglass.sync.syncPlaylistFitting
import org.json.JSONArray
import org.json.JSONObject

/**
 * Wi-Fi sync Phase 2 on the phone: the change log. Riff's stores were not built with ids, change times and deletion
 * markers, so the log keeps what was last synced of each record and [refresh] compares the stores with it: a record that
 * is new or different is a change made here now, and one that went is a deletion. A record taken from the laptop is
 * written into the stores and logged as the laptop made it, so it is not sent back as a change of this phone.
 */
internal class WifiSyncLog(context: Context, name: String? = "wifi_sync.db") : SyncStore {
    private val helper = object : SQLiteOpenHelper(context.applicationContext, name, null, 2) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE log(kind TEXT NOT NULL, account TEXT NOT NULL, id TEXT NOT NULL, seq INTEGER NOT NULL, changed_at INTEGER NOT NULL, " +
                "device TEXT NOT NULL, deleted INTEGER NOT NULL, body BLOB NOT NULL, PRIMARY KEY(kind, account, id))")
            db.execSQL("CREATE INDEX log_seq ON log(seq)")
            db.execSQL("CREATE TABLE cursors(peer TEXT PRIMARY KEY, upto INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE seq(next INTEGER NOT NULL)")
            db.execSQL("INSERT INTO seq(next) VALUES(1)")
        }
        override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
            // C5-01: existing logs start the issuing counter above every number already handed out.
            if (old < 2) {
                db.execSQL("CREATE TABLE IF NOT EXISTS seq(next INTEGER NOT NULL)")
                db.execSQL("INSERT INTO seq(next) SELECT COALESCE(MAX(seq), 0) + 1 FROM log WHERE NOT EXISTS(SELECT 1 FROM seq)")
            }
        }
    }
    private val db get() = helper.writableDatabase

    /**
     * Reserves [count] numbers and returns the first. The counter lives in its own row, not as `MAX(seq) + 1`: pruning
     * a deletion marker removes the highest row, and a number taken from what is left can sit at or below a peer's
     * cursor, so [changesSince] would never return the change made with it (C5-01).
     */
    private fun reserve(d: SQLiteDatabase, count: Int): Long {
        val first = d.rawQuery("SELECT next FROM seq", null).use { it.moveToFirst(); it.getLong(0) }
        d.execSQL("UPDATE seq SET next = ?", arrayOf<Any>(first + count))
        return first
    }

    private fun put(d: SQLiteDatabase, r: SyncRecord, seq: Long) {
        d.insertWithOnConflict("log", null, ContentValues().apply {
            put("kind", r.kind); put("account", r.account); put("id", r.id); put("seq", seq); put("changed_at", r.changedAt)
            put("device", r.device); put("deleted", if (r.deleted) 1 else 0); put("body", r.body)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun read(c: android.database.Cursor) = SyncRecord(c.getString(0), c.getString(1), c.getString(2), c.getLong(4), c.getString(5), c.getInt(6) != 0, c.getBlob(7))
    private val columns = "kind, account, id, seq, changed_at, device, deleted, body"

    @Synchronized override fun changesSince(after: Long, limit: Int): ChangeBatch {
        val rows = db.rawQuery("SELECT $columns FROM log WHERE seq > ? ORDER BY seq LIMIT ?", arrayOf(after.toString(), (limit + 1).toString())).use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(3) to read(c)) }
        }
        val batch = rows.take(limit)
        return ChangeBatch(batch.map { it.second }, batch.lastOrNull()?.first ?: after, rows.size > limit)
    }

    @Synchronized override fun current(kind: String, account: String, id: String): SyncRecord? =
        db.rawQuery("SELECT $columns FROM log WHERE kind=? AND account=? AND id=?", arrayOf(kind, account, id)).use { c -> if (c.moveToFirst()) read(c) else null }

    @Synchronized override fun apply(records: List<SyncRecord>) {
        val d = db; d.beginTransaction()
        try { var seq = reserve(d, records.size); records.forEach { put(d, it, seq++) }; d.setTransactionSuccessful() } finally { d.endTransaction() }
    }

    /** One lock for the read, the decision and the write: two links to this phone cannot undo each other. */
    @Synchronized override fun merge(incoming: List<SyncRecord>): List<SyncRecord> {
        val winners = incoming.mapNotNull { mergeRecord(current(it.kind, it.account, it.id), it) }
        if (winners.isNotEmpty()) apply(winners)
        return winners
    }

    @Synchronized override fun cursor(peer: String): Long =
        db.rawQuery("SELECT upto FROM cursors WHERE peer=?", arrayOf(peer)).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }

    @Synchronized override fun setCursor(peer: String, upto: Long) {
        db.execSQL("INSERT INTO cursors(peer, upto) VALUES(?, ?) ON CONFLICT(peer) DO UPDATE SET upto=MAX(upto, excluded.upto)", arrayOf<Any>(peer, upto))
    }

    @Synchronized override fun pruneDeleted(upto: Long) { db.delete("log", "deleted=1 AND seq<=?", arrayOf(upto.toString())) }

    /** Forgets a laptop's cursor (Forget device). */
    @Synchronized fun forgetPeer(peer: String) { db.delete("cursors", "peer=?", arrayOf(peer)) }

    /**
     * Logs what changed in the stores since the last call: [snapshot] is every synced record as the stores hold it now,
     * by key. Only [accounts] are compared: a record of an account this phone does not hold (taken from the laptop and
     * kept to pass on) is not a deletion. Returns how many changes were logged.
     */
    @Synchronized fun refresh(snapshot: Map<Triple<String, String, String>, ByteArray>, accounts: Set<String>, device: String, now: Long): Int {
        val d = db; d.beginTransaction()
        try {
            var changed = 0
            val known = HashMap<Triple<String, String, String>, Pair<Boolean, ByteArray>>()
            d.rawQuery("SELECT kind, account, id, deleted, body FROM log", null).use { c ->
                while (c.moveToNext()) if (c.getString(1) in accounts) known[Triple(c.getString(0), c.getString(1), c.getString(2))] = (c.getInt(3) != 0) to c.getBlob(4)
            }
            // One reservation for the whole pass: gaps in the numbering are harmless, a reused number is not (C5-01).
            var seq = reserve(d, snapshot.size + known.size)
            for ((key, body) in snapshot) {
                val was = known[key]
                if (was == null || was.first || !was.second.contentEquals(body)) {
                    put(d, SyncRecord(key.first, key.second, key.third, now, device, false, body), seq++); changed++
                }
            }
            for ((key, was) in known) if (!was.first && key !in snapshot && key.first != SyncKind.History.key) {
                // Plays are never deleted by sync: each device's own history setting clears its own.
                put(d, SyncRecord(key.first, key.second, key.third, now, device, true), seq++); changed++
            }
            d.setTransactionSuccessful()
            return changed
        } finally { d.endTransaction() }
    }

    fun close() = helper.close()
}

/** The account a record belongs to, the same on every device: an account's opaque digest, the guest, or the device's own data. */
internal const val SYNC_ACCOUNT_DEVICE = "device"
internal const val SYNC_ACCOUNT_GUEST = "guest"

/** The one history setting, shared by every paired device (owner, 22 November 2026). */
internal const val SYNC_HISTORY_SETTING = "history"

internal fun syncHistorySetting(enabled: Boolean, days: Int?): ByteArray =
    JSONObject().put("on", enabled).put("days", days ?: 0).toString().toByteArray()

/** Maximum serialized byte size for one synced playlist record (leaves headroom under SYNC_MAX_FRAME). */
internal const val MAX_SYNC_PLAYLIST_BYTES = SYNC_PLAYLIST_MAX_BYTES

/**
 * A playlist on this phone as one record: its name, when it was made, its full song count and its songs in order
 * (bounded under 1 MiB). A playlist too large for one record carries only the songs that fit, and its count says so:
 * every receiver then keeps its own copy ([syncPlaylistComplete]) instead of losing the rest.
 */
internal fun syncPlaylistBody(list: PhonePlaylist): ByteArray {
    val header = JSONObject().put("name", list.name).put("at", list.createdAt).put(SYNC_PLAYLIST_COUNT_FIELD, list.songs.size)
    val encoded = list.songs.map { encodeRecord(DataRecord.PhoneSong(list.id, it.track)) }
    val headerBytes = header.toString().toByteArray().size + 32
    val fitting = syncPlaylistFitting(headerBytes, encoded.asSequence().map { it.toByteArray().size + 2 })
    val songs = JSONArray()
    encoded.take(fitting).forEach { songs.put(JSONObject(it)) }
    return header.put("songs", songs).toString().toByteArray()
}

/** The playlist a record holds, or null when it does not parse or holds only part of the playlist. */
internal fun parseSyncPlaylist(id: String, body: ByteArray, now: Long): PhonePlaylist? = runCatching {
    val o = JSONObject(String(body))
    val songs = o.optJSONArray("songs") ?: JSONArray()
    val declared = if (o.has(SYNC_PLAYLIST_COUNT_FIELD)) o.getInt(SYNC_PLAYLIST_COUNT_FIELD) else null
    if (!syncPlaylistComplete(songs.length(), declared, body.size)) return null
    PhonePlaylist(id, o.optString("name").take(300).ifBlank { return null }, o.optLong("at"), (0 until songs.length()).mapNotNull { i ->
        (parseRecord(OwnerKind.Provider, songs.getJSONObject(i), now) as? DataRecord.PhoneSong)?.let { PhonePlaylistSong(java.util.UUID.randomUUID().toString(), it.track) }
    })
}.getOrNull()

/** The id of a saved-list entry and of a never-play entry: what makes it unique within its account. */
internal fun syncSavedId(list: String, videoId: String) = "$list:$videoId"
internal fun syncNeverPlayId(entry: NeverPlayEntry) = (if (entry.artist) "artist:" else "song:") + entry.key
