package com.musicglass.desktop

import java.io.File
import kotlinx.serialization.json.*

/** From this length on, Riff remembers where a song stopped (feature 14), as it does for episodes. */
internal const val RESUMED_SONG_MS = 20 * 60_000L
private const val PLACE_FLOOR_MS = 60_000L
private const val PLACES_KEPT = 200

/**
 * Where long mixes stopped, on this PC only: song to place, the last heard first. It is a small file beside the settings;
 * it is no part of a backup or of the phone link, and clearing the listening history clears it.
 */
internal class LongPlaces(private val file: File?) {
    private data class Place(val atMs: Long, val lengthMs: Long)
    private val places = LinkedHashMap<String, Place>()
    init {
        runCatching {
            if (file != null && file.isFile && file.length() < 200_000) (Json.parseToJsonElement(file.readText()) as JsonObject).forEach { (id, value) ->
                val pair = value.jsonArray
                places[id] = Place(pair[0].jsonPrimitive.long, pair[1].jsonPrimitive.long)
            }
        }
    }
    /** Where [song] goes on from, or 0. */
    @Synchronized fun of(song: SongItem): Long = places[song.id]?.takeIf { song.isLongSong(it.lengthMs) }?.atMs ?: 0L
    /** Notes the place; near the start or the end there is none. True when something changed. */
    @Synchronized fun note(song: SongItem, atMs: Long, lengthMs: Long): Boolean {
        if (!song.isLongSong(lengthMs)) return false
        if (atMs < PLACE_FLOOR_MS) return false
        val before = places.remove(song.id)
        if (atMs > lengthMs - PLACE_FLOOR_MS) return before != null
        places[song.id] = Place(atMs, lengthMs)
        while (places.size > PLACES_KEPT) places.remove(places.keys.first())
        return places[song.id] != before
    }
    @Synchronized fun forget(song: SongItem) { places.remove(song.id) }
    @Synchronized fun clear() { places.clear() }
    fun save() {
        val target = file ?: return
        val text = synchronized(this) { JsonObject(places.mapValues { (_, p) -> JsonArray(listOf(JsonPrimitive(p.atMs), JsonPrimitive(p.lengthMs))) }).toString() }
        runCatching {
            target.parentFile?.mkdirs()
            val next = File(target.path + ".tmp"); next.writeText(text)
            java.nio.file.Files.move(next.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        }
    }
}
private fun SongItem.isLongSong(lengthMs: Long) = !isEpisode && !isLive && maxOf(lengthMs, durationMs) >= RESUMED_SONG_MS
