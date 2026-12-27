package com.musicglass.desktop

import java.io.File
import kotlinx.serialization.json.*

/**
 * 0.51.0: the year a song came out, asked of YouTube Music once, by nobody in particular, and kept; 0 where it names none.
 * Only the ids of songs a smart playlist's years need are sent.
 */
internal class SongYears(private val file: File) {
    private val known: MutableMap<String, Int> by lazy {
        val found = LinkedHashMap<String, Int>()
        try { if (file.isFile && file.length() <= YEARS_BYTES) file.forEachLine { line -> val parts = line.split('\t'); if (parts.size == 2) parts[1].toIntOrNull()?.let { found[parts[0]] = it } } } catch (_: java.io.IOException) { }
        found
    }
    @Synchronized fun of(id: String): Int? = known[id]?.takeIf { it > 0 }
    @Synchronized fun asked(id: String): Boolean = id in known
    @Synchronized private fun keep(ids: List<String>, years: Map<String, Int>) {
        ids.forEach { known[it] = years[it] ?: 0 }
        while (known.size > YEARS_KEPT) known.remove(known.keys.first())
        try {
            file.parentFile.mkdirs(); val next = File(file.path + ".tmp")
            next.bufferedWriter().use { out -> known.forEach { (id, year) -> out.write("$id\t$year\n") } }
            java.nio.file.Files.move(next.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } catch (_: java.io.IOException) { }
    }
    /** Asks for those of [ids] nothing is known of, fifty at a time and at most [ASKS] times in one go. True when something new is known. */
    suspend fun learn(ids: List<String>, ask: suspend (List<String>) -> Map<String, Int>): Boolean {
        val parts = ids.distinct().filterNot(::asked).chunked(AT_ONCE).take(ASKS)
        for (some in parts) keep(some, ask(some))
        return parts.isNotEmpty()
    }
    private companion object { const val AT_ONCE = 50; const val ASKS = 8; const val YEARS_KEPT = 50_000; const val YEARS_BYTES = 4_000_000L }
}

private val YEAR = Regex("(18|19|20)\\d{2}")
/** "Artist • Album • 1999" under each song of YouTube Music's queue. */
internal fun readSongYears(root: JsonElement): Map<String, Int> {
    val found = HashMap<String, Int>()
    fun walk(node: JsonElement) {
        if (node is JsonObject) {
            (node["playlistPanelVideoRenderer"] as? JsonObject)?.let { song ->
                val id = song["videoId"]?.textOrNull ?: return@let
                catalogText(song["longBylineText"]).split("•").map(String::trim).lastOrNull(YEAR::matches)?.let { found[id] = it.toInt() }
            }
            node.values.forEach(::walk)
        } else if (node is JsonArray) node.forEach(::walk)
    }
    walk(root); return found
}
