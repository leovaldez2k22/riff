package com.musicglass.personal.watch

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject

/*
 * Small things a user makes in Watch: a bookmark, a group of channels, a note. They all lie in one table, each under its kind and a name of
 * its own, with what it says as one object. So what is new needs no table, and a copy of everything, or another device, takes them all alike.
 */

/** [shared]: goes along to the user's other devices and into a copy; what only makes sense on this phone does not. */
internal enum class ThingKind(val key: String, val shared: Boolean = true) {
    /** A moment of a video with a note: "video|ms". */
    Mark("mark"),
    /** How videos of a channel play, by the channel. */
    Manner("manner"),
    /** A group of channels with a feed of its own. */
    Group("group"),
    /** Words about a channel, by the channel. */
    Note("note"),
    /** A channel that stands first. */
    Pin("pin"),
    /** A search that is looked at again by itself. */
    Search("search"),
    /** A list made by a rule. */
    Smart("smart"),
    /** A comment that was kept. */
    Said("said"),
    /** A word that was looked up. */
    Word("word"),
    /** A Home of its own: its subjects and what it leaves out. */
    Home("home"),
    /** A channel that children may watch. */
    Kid("kid"),
    /** A daily limit for a channel or a subject. */
    Limit("limit"),
    /** What a channel or a subject had of a day: "day|channel". */
    Spent("spent", shared = false),
    /** A channel whose new videos are downloaded. */
    Fetch("fetch"),
    /** A folder of downloads. */
    Folder("folder", shared = false),
    /** Captions of the user's own, by the video. */
    Words("words", shared = false),
    /** Videos that were called watched, all in one. */
    Seen("seen"),
    /** The queue as it stands, and the one before it. */
    Queue("queue", shared = false),
    /** Data used on a day. */
    Data("data", shared = false),
}

/** One of them. */
internal data class Thing(val kind: ThingKind, val id: String, val body: JsonObject, val at: Long)

internal fun SQLiteDatabase.makeThings() {
    execSQL("CREATE TABLE IF NOT EXISTS things(scope TEXT NOT NULL,kind TEXT NOT NULL,id TEXT NOT NULL,at INTEGER NOT NULL,body TEXT NOT NULL,PRIMARY KEY(scope,kind,id))")
}

/** Keeps [body] as [id], in the place of what was there. */
internal fun WatchStore.keep(scope: String, kind: ThingKind, id: String, now: Long, body: JsonObjectBuilder.() -> Unit) = keep(scope, Thing(kind, id, buildJsonObject(body), now))
internal fun WatchStore.keep(scope: String, thing: Thing) {
    writableDatabase.insertWithOnConflict("things", null, ContentValues().apply { put("scope", scope); put("kind", thing.kind.key); put("id", thing.id); put("at", thing.at); put("body", thing.body.toString()) }, SQLiteDatabase.CONFLICT_REPLACE)
    changed(thing.kind.key)
}
internal fun WatchStore.drop(scope: String, kind: ThingKind, id: String) { if (writableDatabase.delete("things", "scope=? AND kind=? AND id=?", arrayOf(scope, kind.key, id)) > 0) changed(kind.key) }
internal fun WatchStore.dropAll(scope: String, kind: ThingKind) { if (writableDatabase.delete("things", "scope=? AND kind=?", arrayOf(scope, kind.key)) > 0) changed(kind.key) }
private fun WatchStore.reading(kind: ThingKind): SQLiteDatabase { reads(kind.key); return readableDatabase }
/** The newest first. [from]: only those whose name begins so. */
internal fun WatchStore.things(scope: String, kind: ThingKind, from: String = ""): List<Thing> =
    reading(kind).rawQuery("SELECT id,at,body FROM things WHERE scope=? AND kind=? AND substr(id,1,?)=? ORDER BY at DESC", arrayOf(scope, kind.key, "${from.length}", from)).use { c ->
        buildList { while (c.moveToNext()) objectOf(c.getString(2))?.let { add(Thing(kind, c.getString(0), it, c.getLong(1))) } } }
internal fun WatchStore.thing(scope: String, kind: ThingKind, id: String): Thing? =
    reading(kind).rawQuery("SELECT at,body FROM things WHERE scope=? AND kind=? AND id=?", arrayOf(scope, kind.key, id)).use { c -> if (c.moveToFirst()) objectOf(c.getString(1))?.let { Thing(kind, id, it, c.getLong(0)) } else null }

/** What cannot be read counts as not there: one bad line must not take the others with it. */
private fun objectOf(text: String): JsonObject? = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject
internal val JsonElement?.long: Long? get() = string?.toLongOrNull()
internal val JsonElement?.flag: Boolean get() = string == "true"
