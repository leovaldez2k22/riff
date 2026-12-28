package com.musicglass.personal.watch

import android.content.Context
import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * What Home and Subscriptions showed last, for each account: it stands there at once when Watch is opened again, until YouTube
 * has answered. Only what a card needs is written down, in Riff's own folder for things that may go; nothing that is live or
 * still to come, for that would no longer be true. After two days it is too old to be shown.
 */
internal class FirstPages(private val folder: File, private val now: () -> Long = System::currentTimeMillis) {
    constructor(context: Context) : this(File(context.cacheDir, "watch_first"))

    fun read(owner: String, key: String): WatchPage? = runCatching {
        val file = fileOf(owner, key); if (!file.isFile || now() - file.lastModified() !in 0..OLDEST_MS) return null
        val items = (Json.parseToJsonElement(file.readText()) as JsonArray).mapNotNull { (it as? JsonObject)?.let(::itemOf) }
        if (items.isEmpty()) null else WatchPage(listOf(WatchShelf("", items)))
    }.getOrNull()

    fun keep(owner: String, key: String, page: WatchPage) { runCatching {
        // Rows with a name of their own are left out: kept in one list with the others they would come back without it.
        val items = page.shelves.filter { it.section == null }.flatMap { it.items }.filter { it is WatchVideo && !it.live && !it.upcoming || it is WatchShort }.take(MOST); if (items.isEmpty()) return
        folder.mkdirs(); folder.listFiles()?.filter { now() - it.lastModified() > OLDEST_MS }?.forEach { it.delete() }
        // Written beside it first: a page that was cut short must not take the place of a whole one.
        val file = fileOf(owner, key); val beside = File(folder, "${file.name}.new"); beside.writeText(JsonArray(items.mapNotNull(::written)).toString()); if (!beside.renameTo(file)) { file.delete(); beside.renameTo(file) }
        file.setLastModified(now()) } }
    fun drop(owner: String, key: String) { fileOf(owner, key).delete() }

    /** The account's key stays out of the file's name. */
    private fun fileOf(owner: String, key: String) = File(folder, MessageDigest.getInstance("SHA-256").digest("$owner|$key".toByteArray()).take(12).joinToString("") { "%02x".format(it) })
    private fun written(item: WatchItem): JsonObject? = when (item) {
        is WatchVideo -> buildJsonObject { put("id", item.id); put("title", item.title); put("channel", item.channel); put("channelId", item.channelId); put("avatar", item.avatar); put("views", item.views); put("age", item.age); put("seconds", item.seconds)
            put("watched", item.watched); put("members", item.members); put("short", item.short); put("verified", item.verified); putJsonArray("marks") { item.marks.forEach { add(it) } }; putJsonArray("makers") { item.makers.forEach { add(it) } } }
        is WatchShort -> buildJsonObject { put("shortId", item.id); put("title", item.title); put("views", item.views); put("channelId", item.channelId) }
        else -> null }
    private fun itemOf(node: JsonObject): WatchItem? {
        fun text(name: String) = (node[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
        fun flag(name: String) = (node[name] as? JsonPrimitive)?.content == "true"
        fun number(name: String) = (node[name] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0
        fun all(name: String) = (node[name] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
        text("shortId")?.takeIf(::isVideoId)?.let { return WatchShort(it, text("title").orEmpty(), text("views").orEmpty(), text("channelId")) }
        return WatchVideo(text("id")?.takeIf(::isVideoId) ?: return null, text("title")?.ifBlank { null } ?: return null, text("channel").orEmpty(), text("channelId"), text("avatar"), text("views").orEmpty(), text("age").orEmpty(), number("seconds"),
            watched = number("watched"), members = flag("members"), marks = all("marks"), short = flag("short"), verified = flag("verified"), makers = all("makers")) }

    private companion object { const val MOST = 24; const val OLDEST_MS = 172_800_000L }
}
