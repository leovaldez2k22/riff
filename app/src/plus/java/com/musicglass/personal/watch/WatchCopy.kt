package com.musicglass.personal.watch

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.musicglass.personal.AppContainer
import com.musicglass.personal.SIDE_BODY_MOST
import com.musicglass.personal.SIDE_NAME_MOST
import com.musicglass.personal.SideData
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/*
 * Everything Watch keeps, for a copy of the user's data and for their other devices: videos that were begun and how far, channels
 * that are followed without an account, what was hidden, lists on the phone, and the many small things ([ThingKind]) that make sense elsewhere.
 * Each record has a name with its kind in front, and its time: of two, the later one stays.
 */
internal class WatchCopy(private val store: WatchStore, private val ready: suspend () -> String?) : SideData {
    override suspend fun owners(): List<String> { val now = ready(); return (listOfNotNull(now) + store.scopes()).filter { it.isNotBlank() }.distinct() }

    override fun all(owner: String) = gather(owner, null)
    override fun one(owner: String, id: String): String? = gather(owner, id)[id]
    /** All of [owner], or, with [only], no more than that one: the others are passed over unread. */
    private fun gather(owner: String, only: String?): Map<String, String> { val out = LinkedHashMap<String, String>()
        fun add(id: String, body: JsonObjectBuilder.() -> Unit) { if (only != null && id != only) return; val text = buildJsonObject(body).toString(); if (id.length <= SIDE_NAME_MOST && text.length <= SIDE_BODY_MOST) out[id] = text }
        val db = store.readableDatabase; val mine = arrayOf(owner)
        db.rawQuery("SELECT id,title,channel,channel_id,place,length,at FROM watched WHERE scope=? ORDER BY at DESC", mine).use { c -> while (c.moveToNext()) add("w|" + c.getString(0)) {
            put("title", c.getString(1)); put("channel", c.getString(2)); c.getString(3)?.let { put("channelId", it) }; put("place", c.getLong(4)); put("length", c.getLong(5)); put("at", c.getLong(6)) } }
        db.rawQuery("SELECT id,name,avatar,at FROM followed WHERE scope=?", mine).use { c -> while (c.moveToNext()) add("f|" + c.getString(0)) { put("name", c.getString(1)); c.getString(2)?.let { put("avatar", it) }; put("at", c.getLong(3)) } }
        db.rawQuery("SELECT id FROM hidden WHERE scope=?", mine).use { c -> while (c.moveToNext()) add("h|" + c.getString(0)) { put("at", 0) } }
        db.rawQuery("SELECT id,name,at,about FROM lists WHERE scope=?", mine).use { c -> while (c.moveToNext()) add("l|" + c.getString(0)) { put("name", c.getString(1)); put("at", c.getLong(2)); put("about", c.getString(3)) } }
        db.rawQuery("SELECT list,id,title,channel,channel_id,seconds,at,place FROM saved WHERE scope=?", mine).use { c -> while (c.moveToNext()) add("s|${c.getString(0)}|${c.getString(1)}") {
            put("title", c.getString(2)); put("channel", c.getString(3)); c.getString(4)?.let { put("channelId", it) }; put("seconds", c.getInt(5)); put("at", c.getLong(6)); put("place", c.getInt(7)) } }
        for (kind in ThingKind.entries) if (kind.shared && (only == null || only.startsWith("t|${kind.key}|"))) store.things(owner, kind).forEach { one -> add("t|${kind.key}|${one.id}") { put("at", one.at); put("body", one.body.toString()) } }
        return out }

    override fun put(owner: String, id: String, body: String): Boolean { if (body.length > SIDE_BODY_MOST || id.length > SIDE_NAME_MOST || owner.isBlank()) return false
        val node = runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return false; val at = (node["at"].long ?: 0L).coerceAtLeast(0L)
        fun words(name: String, most: Int) = node[name].string.orEmpty().filter { it >= ' ' || it == '\n' }.take(most)
        fun whole(name: String) = (node[name].long ?: 0L).coerceAtLeast(0L)
        val parts = id.split('|', limit = 3); val name = parts.getOrNull(1)?.takeIf(::plain) ?: return false; val row = ContentValues().apply { put("scope", owner); put("at", at) }
        fun later(table: String, where: String, vararg with: String): Boolean { val here = store.readableDatabase.rawQuery("SELECT at FROM $table WHERE scope=? AND $where", arrayOf(owner, *with)).use { c -> if (c.moveToFirst()) c.getLong(0) else null }
            return here == null || at > here }
        fun into(table: String) { store.writableDatabase.insertWithOnConflict(table, null, row, SQLiteDatabase.CONFLICT_REPLACE) }
        when (parts[0]) {
            "w" -> { if (!isVideoId(name)) return false; if (later("watched", "id=?", name)) { row.put("id", name); row.put("title", words("title", TITLE)); row.put("channel", words("channel", NAME)); row.put("channel_id", node["channelId"].string?.takeIf(::plain)); row.put("place", whole("place")); row.put("length", whole("length")); into("watched") } }
            "f" -> if (later("followed", "id=?", name)) { row.put("id", name); row.put("name", words("name", NAME)); row.put("avatar", node["avatar"].string?.takeIf { it.startsWith("https://") }?.take(PICTURE)); into("followed") }
            "h" -> { row.remove("at"); row.put("id", name); store.writableDatabase.insertWithOnConflict("hidden", null, row, SQLiteDatabase.CONFLICT_IGNORE) }
            "l" -> if (later("lists", "id=?", name)) { row.put("id", name); row.put("name", words("name", LIST_NAME)); row.put("about", words("about", ABOUT)); into("lists") }
            "s" -> { val video = parts.getOrNull(2)?.takeIf(::isVideoId) ?: return false; if (later("saved", "list=? AND id=?", name, video)) { row.put("list", name); row.put("id", video); row.put("title", words("title", TITLE)); row.put("channel", words("channel", NAME))
                row.put("channel_id", node["channelId"].string?.takeIf(::plain)); row.put("seconds", whole("seconds")); row.put("place", whole("place")); into("saved") } }
            "t" -> { val kind = ThingKind.entries.firstOrNull { it.key == name && it.shared } ?: return false; val one = parts.getOrNull(2)?.takeIf { it.isNotBlank() } ?: return false
                val said = node["body"].string?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() } as? JsonObject ?: return false
                if ((store.thing(owner, kind, one)?.at ?: -1L) < at) store.keep(owner, Thing(kind, one, said, at)) }
            else -> return false }
        when (parts[0]) { "w" -> store.changed(WatchStore.WATCHED); "f" -> store.changed(WatchStore.FOLLOWED); "h" -> store.changed(WatchStore.HIDDEN); "l", "s" -> store.changed(WatchStore.LISTS) }; return true }

    override fun drop(owner: String, id: String) { val parts = id.split('|', limit = 3); val name = parts.getOrNull(1) ?: return
        when (parts[0]) { "w" -> store.forget(owner, name); "f" -> store.unfollow(owner, name); "h" -> store.hide(owner, name, false); "l" -> store.dropList(owner, name)
            "s" -> { store.writableDatabase.delete("saved", "scope=? AND list=? AND id=?", arrayOf(owner, name, parts.getOrNull(2) ?: return)); store.changed(WatchStore.LISTS) }
            "t" -> ThingKind.entries.firstOrNull { it.key == name && it.shared }?.let { store.drop(owner, it, parts.getOrNull(2) ?: return) } } }

    private fun plain(name: String) = name.length in 1..80 && name.all { it.isLetterOrDigit() || it in "._-:@" }
    companion object {
        private const val TITLE = 200; private const val NAME = 120; private const val PICTURE = 512; private const val LIST_NAME = 80; private const val ABOUT = 5_000
        fun of(context: Context) = WatchCopy(WatchStore.get(context)) { AppContainer.get(context).stateReady.await(); WatchAccounts.get(context).provider.storageScopeKey() }
    }
}

/** Every account there is something kept for. */
internal fun WatchStore.scopes(): List<String> = listOf("watched", "followed", "hidden", "lists", "saved", "things").flatMap { table ->
    readableDatabase.rawQuery("SELECT DISTINCT scope FROM $table", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } } }.distinct()
