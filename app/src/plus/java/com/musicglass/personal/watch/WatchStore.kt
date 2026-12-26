package com.musicglass.personal.watch

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.musicglass.personal.ProviderTrack
import com.musicglass.personal.R
import com.musicglass.personal.quantity

/** A video that was begun in Watch, and how far it got. */
internal data class WatchPlace(val video: WatchVideo, val placeMs: Long, val lengthMs: Long, val at: Long) {
    val part: Float get() = if (lengthMs <= 0) 0f else (placeMs.toFloat() / lengthMs).coerceIn(0f, 1f)
    /** The last seconds are thanks and end cards. */
    val finished: Boolean get() = lengthMs > 0 && lengthMs - placeMs < maxOf(FINISHED_MS, lengthMs / 20)
}
private const val FINISHED_MS = 10_000L
/** A wrong tap leaves nothing behind. */
internal const val WATCH_BEGUN_MS = 10_000L
/** A Short is over before that; seen this long it counts, and YouTube learns from it what to show next. */
internal const val SHORT_BEGUN_MS = 2_000L

/**
 * What Watch keeps on the phone, apart for each account ([scope], the same key Listen uses): videos watched, channels
 * followed while signed out, and what was hidden. Every call reads or writes a file, so none belongs on the main thread.
 */
internal class WatchStore(context: Context, name: String? = "watch.db") : SQLiteOpenHelper(context.applicationContext, name, null, 4) {
    /** Rises after every change, for screens that show what is kept. */
    var revision by mutableIntStateOf(0)
        private set
    /** Something was changed by who keeps their things here from outside this class. */
    internal fun changed() { revision++ }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE watched(scope TEXT NOT NULL,id TEXT NOT NULL,title TEXT NOT NULL,channel TEXT NOT NULL,channel_id TEXT,place INTEGER NOT NULL,length INTEGER NOT NULL,at INTEGER NOT NULL,PRIMARY KEY(scope,id))")
        db.execSQL("CREATE INDEX watched_at ON watched(scope,at)")
        db.execSQL("CREATE TABLE followed(scope TEXT NOT NULL,id TEXT NOT NULL,name TEXT NOT NULL,avatar TEXT,at INTEGER NOT NULL,PRIMARY KEY(scope,id))")
        db.execSQL("CREATE TABLE hidden(scope TEXT NOT NULL,id TEXT NOT NULL,PRIMARY KEY(scope,id))")
        lists(db); db.makeThings()
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { if (oldVersion < 2) lists(db) else if (oldVersion < 3) ordered(db); if (oldVersion < 4) db.makeThings() }
    /** Version 3: lists have a description, and their videos an order of the user's own. */
    private fun ordered(db: SQLiteDatabase) { db.execSQL("ALTER TABLE lists ADD COLUMN about TEXT NOT NULL DEFAULT ''"); db.execSQL("ALTER TABLE saved ADD COLUMN place INTEGER NOT NULL DEFAULT 0") }
    private fun lists(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE lists(scope TEXT NOT NULL,id TEXT NOT NULL,name TEXT NOT NULL,at INTEGER NOT NULL,about TEXT NOT NULL DEFAULT '',PRIMARY KEY(scope,id))")
        db.execSQL("CREATE TABLE saved(scope TEXT NOT NULL,list TEXT NOT NULL,id TEXT NOT NULL,title TEXT NOT NULL,channel TEXT NOT NULL,channel_id TEXT,seconds INTEGER NOT NULL,at INTEGER NOT NULL,place INTEGER NOT NULL DEFAULT 0,PRIMARY KEY(scope,list,id))")
    }

    // ---- Lists of someone signed out. Watch later is there without being made.
    fun makeList(scope: String, id: String, name: String, now: Long) { writableDatabase.insertWithOnConflict("lists", null, ContentValues().apply { put("scope", scope); put("id", id); put("name", name.trim().take(80)); put("at", now) }, SQLiteDatabase.CONFLICT_REPLACE); revision++ }
    fun dropList(scope: String, id: String) { writableDatabase.delete("saved", "scope=? AND list=?", arrayOf(scope, id)); writableDatabase.delete("lists", "scope=? AND id=?", arrayOf(scope, id)); revision++ }
    fun save(scope: String, list: String, video: WatchVideo, on: Boolean, now: Long) {
        if (!on) writableDatabase.delete("saved", "scope=? AND list=? AND id=?", arrayOf(scope, list, video.id))
        else writableDatabase.insertWithOnConflict("saved", null, ContentValues().apply { put("scope", scope); put("list", list); put("id", video.id); put("title", video.title.take(200)); put("channel", video.channel.take(120)); put("channel_id", video.channelId); put("seconds", video.seconds); put("at", now) }, SQLiteDatabase.CONFLICT_REPLACE)
        revision++
    }
    fun inList(scope: String, list: String): List<WatchVideo> = rows(scope, list).map { it.video }
    /** In the user's own order, with what was added since on top of it: that has no place yet. */
    fun rows(scope: String, list: String): List<ListRow> = readableDatabase.rawQuery("SELECT id,title,channel,channel_id,seconds,at FROM saved WHERE scope=? AND list=? ORDER BY $PLACED", arrayOf(scope, list)).use { c ->
        buildList { while (c.moveToNext()) add(ListRow(WatchVideo(c.getString(0), c.getString(1), c.getString(2), c.getString(3), seconds = c.getInt(4)), at = c.getLong(5))) } }
    /** A list and what it says of itself; null when there is none of that name. */
    fun listAbout(scope: String, id: String): Pair<String, String>? = readableDatabase.rawQuery("SELECT name,about FROM lists WHERE scope=? AND id=?", arrayOf(scope, id)).use { c -> if (c.moveToFirst()) c.getString(0) to c.getString(1) else null }
    fun renameList(scope: String, id: String, name: String) = reword(scope, id, "name", name.trim().take(80))
    fun describeList(scope: String, id: String, about: String) = reword(scope, id, "about", about.trim().take(ABOUT_LONGEST))
    private fun reword(scope: String, id: String, column: String, words: String) { writableDatabase.update("lists", ContentValues().apply { put(column, words) }, "scope=? AND id=?", arrayOf(scope, id)); revision++ }
    /** Puts the videos of a list in the order of [ids]; one that is not named stays on top. */
    fun orderList(scope: String, list: String, ids: List<String>) { val db = writableDatabase; db.beginTransaction()
        try { ids.forEachIndexed { at, id -> db.update("saved", ContentValues().apply { put("place", at + 1) }, "scope=? AND list=? AND id=?", arrayOf(scope, list, id)) }; db.setTransactionSuccessful() } finally { db.endTransaction() }; revision++ }
    /** Every list, the newest first, and whether it holds [videoId]. */
    fun savedIn(scope: String, videoId: String): List<SaveList> { val holding = readableDatabase.rawQuery("SELECT list FROM saved WHERE scope=? AND id=?", arrayOf(scope, videoId)).use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }
        // A list of somebody else's that is only kept takes no videos.
        return listOf(SaveList(LATER, "", LATER in holding)) + readableDatabase.rawQuery("SELECT id,name FROM lists WHERE scope=? ORDER BY at DESC", arrayOf(scope)).use { c -> buildList { while (c.moveToNext()) if (c.getString(0).startsWith(ON_PHONE)) add(SaveList(c.getString(0), c.getString(1), c.getString(0) in holding)) } } }
    fun lists(scope: String): List<WatchPlaylist> = readableDatabase.rawQuery("SELECT l.id,l.name,(SELECT COUNT(*) FROM saved s WHERE s.scope=l.scope AND s.list=l.id),(SELECT s.id FROM saved s WHERE s.scope=l.scope AND s.list=l.id ORDER BY s.$PLACED LIMIT 1) FROM lists l WHERE l.scope=? ORDER BY l.at DESC", arrayOf(scope)).use { c ->
        buildList { while (c.moveToNext()) add(WatchPlaylist(c.getString(0), c.getString(1), count = if (c.getString(0).startsWith(ON_PHONE)) quantity(R.plurals.watch_n_videos, c.getInt(2)) else "", picture = c.getString(3)?.let { watchPicture(it, large = false) })) } }

    /** Names that came after their video began: YouTube lists many Shorts without one. */
    private val names = object : LinkedHashMap<String, WatchVideo>() { override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, WatchVideo>) = size > NAMES }
    fun learn(video: WatchVideo) { if (video.title.isNotBlank()) synchronized(names) { names[video.id] = video } }

    fun watched(scope: String, track: ProviderTrack, placeMs: Long, lengthMs: Long, now: Long) {
        if (scope.isBlank() || track.isLive || placeMs < WATCH_BEGUN_MS || !isVideoId(track.videoId)) return
        // What its page said is better than what it was started with: a link names no title.
        val known = synchronized(names) { names[track.videoId] }
        writableDatabase.insertWithOnConflict("watched", null, ContentValues().apply {
            put("scope", scope); put("id", track.videoId); put("title", (known?.title ?: track.title).take(200)); put("channel", known?.channel.orEmpty().ifBlank { track.artist }.take(120)); put("channel_id", track.artistId ?: known?.channelId)
            put("place", placeMs); put("length", lengthMs); put("at", now) }, SQLiteDatabase.CONFLICT_REPLACE)
        writableDatabase.execSQL("DELETE FROM watched WHERE scope=? AND id NOT IN (SELECT id FROM watched WHERE scope=? ORDER BY at DESC LIMIT $KEPT)", arrayOf(scope, scope))
        revision++
    }
    fun places(scope: String, limit: Int = KEPT): List<WatchPlace> = readableDatabase.rawQuery(
        "SELECT id,title,channel,channel_id,place,length,at FROM watched WHERE scope=? ORDER BY at DESC LIMIT ?", arrayOf(scope, "$limit")).use { c ->
        buildList { while (c.moveToNext()) { val length = c.getLong(5); val place = c.getLong(4)
            add(WatchPlace(WatchVideo(c.getString(0), c.getString(1), c.getString(2), c.getString(3), seconds = (length / 1000).toInt(),
                watched = if (length > 0) (place * 100 / length).toInt().coerceIn(0, 100) else 0), place, length, c.getLong(6))) } } }
    fun place(scope: String, id: String): Long = readableDatabase.rawQuery("SELECT place,length FROM watched WHERE scope=? AND id=?", arrayOf(scope, id)).use { c ->
        if (!c.moveToFirst()) 0L else c.getLong(0).takeUnless { WatchPlace(WatchVideo(id, ""), it, c.getLong(1), 0).finished } ?: 0L }
    fun placeAt(scope: String, id: String): WatchPlace? = readableDatabase.rawQuery("SELECT place,length,at FROM watched WHERE scope=? AND id=?", arrayOf(scope, id)).use { c -> if (c.moveToFirst()) WatchPlace(WatchVideo(id, ""), c.getLong(0), c.getLong(1), c.getLong(2)) else null }
    fun forget(scope: String, id: String) { writableDatabase.delete("watched", "scope=? AND id=?", arrayOf(scope, id)); revision++ }
    /** What was watched before [at] and not again since. */
    fun forgetBefore(scope: String, at: Long) { if (writableDatabase.delete("watched", "scope=? AND at<?", arrayOf(scope, "$at")) > 0) revision++ }
    /** Moves what [from] saw since [since] to [to]. Where both know a video, the later time counts. How many went over. */
    fun move(from: String, to: String, since: Long): Int { val db = writableDatabase; var moved = 0; val those = arrayOf(from, "$since"); if (from == to) return 0
        db.beginTransaction(); try {
            db.execSQL("DELETE FROM watched WHERE scope=? AND at>=? AND EXISTS(SELECT 1 FROM watched n WHERE n.scope=? AND n.id=watched.id AND n.at>=watched.at)", arrayOf<Any>(from, since, to))
            db.execSQL("DELETE FROM watched WHERE scope=? AND id IN (SELECT id FROM watched WHERE scope=? AND at>=?)", arrayOf<Any>(to, from, since))
            moved = db.update("watched", ContentValues().apply { put("scope", to) }, "scope=? AND at>=?", those); db.setTransactionSuccessful() } finally { db.endTransaction() }
        if (moved > 0) revision++; return moved }
    fun clear(scope: String) { writableDatabase.delete("watched", "scope=?", arrayOf(scope)); revision++ }

    fun follow(scope: String, channel: WatchChannel, now: Long) {
        writableDatabase.insertWithOnConflict("followed", null, ContentValues().apply { put("scope", scope); put("id", channel.id); put("name", channel.name.take(120)); put("avatar", channel.avatar); put("at", now) }, SQLiteDatabase.CONFLICT_REPLACE)
        revision++
    }
    fun unfollow(scope: String, id: String) { writableDatabase.delete("followed", "scope=? AND id=?", arrayOf(scope, id)); revision++ }
    fun followed(scope: String): List<WatchChannel> = readableDatabase.rawQuery("SELECT id,name,avatar FROM followed WHERE scope=? ORDER BY at", arrayOf(scope)).use { c ->
        buildList { while (c.moveToNext()) add(WatchChannel(c.getString(0), c.getString(1), c.getString(2), subscribed = true)) } }

    /** [id] is a video's or a channel's. */
    fun hide(scope: String, id: String, hidden: Boolean) {
        if (hidden) writableDatabase.insertWithOnConflict("hidden", null, ContentValues().apply { put("scope", scope); put("id", id) }, SQLiteDatabase.CONFLICT_IGNORE)
        else writableDatabase.delete("hidden", "scope=? AND id=?", arrayOf(scope, id))
        revision++
    }
    fun unhide(scope: String) { writableDatabase.delete("hidden", "scope=?", arrayOf(scope)); revision++ }
    fun hidden(scope: String): Set<String> = readableDatabase.rawQuery("SELECT id FROM hidden WHERE scope=?", arrayOf(scope)).use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }

    companion object {
        private const val KEPT = 500; private const val NAMES = 40; private const val PLACED = "place,at DESC"; private const val ABOUT_LONGEST = 5_000
        @Volatile private var shared: WatchStore? = null
        fun get(context: Context): WatchStore = shared ?: synchronized(this) { shared ?: WatchStore(context).also { shared = it } }
    }
}

/** Whether what is watched may be written down. */
internal fun keepsHistory(context: Context): Boolean = WatchChoices(context).let { !it.on(WatchSwitch.Private) && !it.on(WatchSwitch.PauseHistory) }
