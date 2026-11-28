package com.musicglass.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * PLAN.md Task 15.7: Desktop port of phone `NotInterested.kt` — stores locally hidden songs/collections
 * (including Hidden items imported from phone backups) and records which account scope received a dislike
 * so Undo only undoes a dislike on that exact account.
 */
internal enum class NotInterestedSent { None, Feedback, Disliked }

internal data class NotInterestedEntry(
    val key: String,
    val title: String = "",
    val subtitle: String = "",
    val artworkUrl: String? = null,
    val song: Boolean = true,
    val at: Long = 0L,
    val dislikedFor: String? = null,
)

internal fun addNotInterested(
    entries: List<NotInterestedEntry>,
    entry: NotInterestedEntry,
    limit: Int = 2_000,
): List<NotInterestedEntry> = (entries.filterNot { it.key == entry.key } + entry).takeLast(limit)

internal fun encodeNotInterested(entries: List<NotInterestedEntry>): String = buildJsonArray {
    entries.forEach { e ->
        addJsonObject {
            put("key", e.key)
            put("title", e.title.take(180))
            put("subtitle", e.subtitle.take(180))
            put("artwork", e.artworkUrl ?: "")
            put("song", e.song)
            put("at", e.at)
            e.dislikedFor?.let { put("disliked_for", it) }
        }
    }
}.toString()

internal fun decodeNotInterested(json: String?): List<NotInterestedEntry> {
    if (json.isNullOrBlank()) return emptyList()
    fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull.orEmpty()
    return runCatching {
        Json.parseToJsonElement(json).jsonArray.mapNotNull { item ->
            (item as? JsonObject)?.let { o ->
                NotInterestedEntry(
                    key = o.text("key").takeIf(String::isNotBlank) ?: return@let null,
                    title = o.text("title"),
                    subtitle = o.text("subtitle"),
                    artworkUrl = o.text("artwork").takeIf { it.startsWith("https://") },
                    song = (o["song"] as? JsonPrimitive)?.booleanOrNull ?: true,
                    at = (o["at"] as? JsonPrimitive)?.longOrNull ?: 0L,
                    dislikedFor = o.text("disliked_for").takeIf(String::isNotBlank),
                )
            }
        }
    }.getOrDefault(emptyList())
}

internal fun notInterestedNotice(sent: Result<NotInterestedSent>, song: Boolean): String = when (sent.getOrNull()) {
    NotInterestedSent.Feedback -> "Got it. YouTube Music will suggest this less."
    NotInterestedSent.Disliked -> "Got it. Disliked on YouTube Music too."
    else -> if (sent.isFailure) {
        "Hidden in Riff. YouTube Music was not told."
    } else if (song) {
        "Got it. Riff won't suggest this."
    } else {
        "Got it. Riff will hide this."
    }
}

/** Finds a "Not interested" feedback token for [videoId] in a `/youtubei/v1/next` response tree. */
internal fun notInterestedTokenFor(root: JsonElement?, videoId: String): String? = when (root) {
    is JsonObject -> {
        val id = (root["videoId"] as? JsonPrimitive)?.contentOrNull
        val token = if (id == videoId) notInterestedToken(root["menu"]) else null
        token ?: root.values.firstNotNullOfOrNull { notInterestedTokenFor(it, videoId) }
    }
    is JsonArray -> root.firstNotNullOfOrNull { notInterestedTokenFor(it, videoId) }
    else -> null
}

/** Persistent store for Hidden / "Not interested" items (`not-interested.json` in desktop data dir). */
internal class NotInterestedStore(private val file: File) {
    @Synchronized
    fun entries(): List<NotInterestedEntry> =
        if (file.isFile) decodeNotInterested(runCatching { file.readText(Charsets.UTF_8) }.getOrNull()) else emptyList()

    @Synchronized
    fun keys(): Set<String> = entries().mapTo(HashSet()) { it.key }

    @Synchronized
    operator fun contains(key: String?): Boolean = key != null && entries().any { it.key == key }

    @Synchronized
    fun add(entry: NotInterestedEntry): List<NotInterestedEntry> {
        val next = addNotInterested(entries(), entry)
        write(next)
        return next
    }

    @Synchronized
    fun remove(key: String): List<NotInterestedEntry> {
        val next = entries().filterNot { it.key == key }
        write(next)
        return next
    }

    @Synchronized
    fun markDisliked(key: String, scope: String) {
        val now = entries()
        if (now.any { it.key == key }) {
            write(now.map { if (it.key == key) it.copy(dislikedFor = scope) else it })
        }
    }

    /** Additive import (e.g. from phone backups): preserves existing entries and returns count added. */
    @Synchronized
    fun addAll(imported: List<NotInterestedEntry>, limit: Int = 2_000): Int {
        val kept = entries()
        val known = kept.mapTo(HashSet()) { it.key }
        val fresh = imported.filter { it.key.isNotBlank() && known.add(it.key) }
            .takeLast((limit - kept.size).coerceAtLeast(0))
        if (fresh.isEmpty()) return 0
        val next = (fresh + kept).sortedBy { it.at }
        write(next)
        return fresh.size
    }

    private fun write(list: List<NotInterestedEntry>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(encodeNotInterested(list), Charsets.UTF_8)
        try {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}

/** Android withoutNotInterested: cards whose key is hidden leave Home, the speed dial and the pins. */
internal fun List<ProviderHomeCard>.withoutNotInterested(keys: Set<String>): List<ProviderHomeCard> =
    if (keys.isEmpty()) this else filterNot { it.key() in keys }

/** Android withoutNotInterestedCards: a shelf emptied by hiding goes too, except the "forgotten favourites" shelf. */
internal fun com.musicglass.data.PageState<ProviderHomeSection>.withoutNotInterested(keys: Set<String>): com.musicglass.data.PageState<ProviderHomeSection> =
    if (keys.isEmpty() || this !is com.musicglass.data.PageState.Ready) this
    else copy(items = items.map { it.copy(cards = it.cards.withoutNotInterested(keys)) }
        .filter { it.cards.isNotEmpty() || it.title.contains("forgotten fav", true) })
