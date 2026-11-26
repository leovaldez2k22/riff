package com.musicglass.desktop

import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.*

/**
 * Android's account-switch queue (MusicPlaybackService quiesceForAccountSwitch / restoreForCurrentOwner; parity
 * register, MusicPlaybackService (1)): the outgoing account's queue is saved paused and taken away, and an account
 * that comes back gets its own queue again. A queue of only on-device songs belongs to the computer and stays.
 * One file per account, named by a hash of its scope, so no account id reaches a file name.
 */
internal class OwnerQueues(directory: File) {
    private val root = File(directory, "owner-queues")

    private fun file(scope: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(scope.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(root, digest.take(32) + ".json")
    }

    fun save(scope: String, saved: JsonObject) {
        root.mkdirs()
        val target = file(scope)
        val staging = File(root, target.name + ".tmp")
        staging.writeText(saved.toString())
        java.nio.file.Files.move(staging.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            java.nio.file.StandardCopyOption.ATOMIC_MOVE)
    }

    /** The saved queue for [scope], removed as it is read: it is the live queue again from here on. */
    fun take(scope: String): JsonObject? {
        val source = file(scope).takeIf { it.isFile } ?: return null
        val text = runCatching { source.readText() }.getOrNull()
        source.delete()
        return text?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
    }

    fun has(scope: String) = file(scope).isFile
}

/** The account that owns [entries]: the scope of its first streamed account song, or null for an on-device queue. */
internal fun queueOwner(entries: List<QueueEntry>): String? =
    entries.firstOrNull { it.song.scope.startsWith("account_") && it.song.playbackSource.startsWith("youtube:") }?.song?.scope

internal fun ownerQueueJson(state: HostSnapshot): JsonObject = buildJsonObject {
    put("schema", 1)
    put("queue", JsonArray(state.queueEntries.map { entry -> buildJsonObject {
        put("entry", entry.queueId); if (entry.automatic) put("auto", true); put("song", entry.song.toSessionJson()) } }))
    put("current", state.currentEntryId?.let(::JsonPrimitive) ?: JsonNull)
    put("position", state.playbackPositionMs)
    put("shuffle", state.isShuffle); put("seed", state.shuffleSeed)
    put("unshuffled", JsonArray(state.unshuffledOrder.map(::JsonPrimitive)))
}

internal data class OwnerQueue(val entries: List<QueueEntry>, val current: String?, val positionMs: Long, val shuffle: Boolean,
    val seed: Long, val unshuffled: List<String>)

internal fun ownerQueueFrom(json: JsonObject): OwnerQueue? = runCatching {
    val entries = json.getValue("queue").jsonArray.map { element -> val item = element.jsonObject
        QueueEntry(item.getValue("entry").jsonPrimitive.content, songFromSession(item.getValue("song").jsonObject), item["auto"]?.jsonPrimitive?.booleanOrNull ?: false) }
    check(entries.isNotEmpty() && entries.map { it.queueId }.toSet().size == entries.size)
    val ids = entries.map { it.queueId }.toSet()
    val unshuffled = json["unshuffled"]?.jsonArray?.map { it.jsonPrimitive.content }?.takeIf { it.toSet() == ids } ?: entries.map { it.queueId }
    OwnerQueue(entries, json["current"]?.jsonPrimitive?.contentOrNull?.takeIf { it in ids }, json["position"]?.jsonPrimitive?.longOrNull?.coerceAtLeast(0) ?: 0,
        json["shuffle"]?.jsonPrimitive?.booleanOrNull ?: false, json["seed"]?.jsonPrimitive?.longOrNull ?: 0, unshuffled)
}.getOrNull()
