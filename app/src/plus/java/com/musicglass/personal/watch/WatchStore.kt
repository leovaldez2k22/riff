package com.musicglass.personal.watch

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.musicglass.personal.ProviderTrack

/** A video that was begun in Watch, and how far it got. */
internal data class WatchPlace(val video: WatchVideo, val placeMs: Long, val lengthMs: Long, val at: Long) {
    val part: Float get() = if (lengthMs <= 0) 0f else (placeMs.toFloat() / lengthMs).coerceIn(0f, 1f)
    /** The last seconds are thanks and end cards. */
    val finished: Boolean get() = lengthMs > 0 && lengthMs - placeMs < maxOf(FINISHED_MS, lengthMs / 20)
}
private const val FINISHED_MS = 10_000L
/** A wrong tap leaves nothing behind. */
internal const val WATCH_BEGUN_MS = 10_000L

/**
 * What Watch keeps on the phone, apart for each account ([scope], the same key Listen uses): videos watched, channels
 * followed while signed out, and what was hidden. Every call reads or writes a file, so none belongs on the main thread.
 */
internal class WatchStore(context: Context, name: String? = "watch.db") : SQLiteOpenHelper(context.applicationContext, name, null, 1) {
    /** Rises after every change, for screens that show what is kept. */
    var revision by mutableIntStateOf(0)
        private set

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE watched(scope TEXT NOT NULL,id TEXT NOT NULL,title TEXT NOT NULL,channel TEXT NOT NULL,channel_id TEXT,place INTEGER NOT NULL,length INTEGER NOT NULL,at INTEGER NOT NULL,PRIMARY KEY(scope,id))")
        db.execSQL("CREATE INDEX watched_at ON watched(scope,at)")
        db.execSQL("CREATE TABLE followed(scope TEXT NOT NULL,id TEXT NOT NULL,name TEXT NOT NULL,avatar TEXT,at INTEGER NOT NULL,PRIMARY KEY(scope,id))")
        db.execSQL("CREATE TABLE hidden(scope TEXT NOT NULL,id TEXT NOT NULL,PRIMARY KEY(scope,id))")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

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
    fun forget(scope: String, id: String) { writableDatabase.delete("watched", "scope=? AND id=?", arrayOf(scope, id)); revision++ }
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
        private const val KEPT = 500; private const val NAMES = 40
        @Volatile private var shared: WatchStore? = null
        fun get(context: Context): WatchStore = shared ?: synchronized(this) { shared ?: WatchStore(context).also { shared = it } }
    }
}

/** Whether what is watched may be written down. */
internal fun keepsHistory(context: Context): Boolean = WatchChoices(context).let { !it.on(WatchSwitch.Private) && !it.on(WatchSwitch.PauseHistory) }
