package com.musicglass.desktop

/** Feature 48: why a song of a playlist is worth a look. */
internal sealed interface CheckReason {
    /** The same song stands at [first] (from 1) already. */
    data class Repeat(val first: Int) : CheckReason
    data object Unavailable : CheckReason
}
internal data class CheckedSong(val index: Int, val song: SongItem, val reason: CheckReason)

/** Two lengths this close are one recording; an edit, a live take or a remix is not a repeat. */
private const val SAME_LENGTH_MS = 3_000L

/** The repeats and the songs that cannot be played, in the list's order. The first of a song's rows that plays is the one to keep. */
internal fun checkPlaylist(songs: List<SongItem>): List<CheckedSong> {
    val kept = HashMap<String, MutableList<IndexedValue<SongItem>>>()
    return songs.withIndex().mapNotNull { row ->
        val song = row.value
        if (!song.available) return@mapNotNull CheckedSong(row.index, song, CheckReason.Unavailable)
        val name = titleKey(song.title) + "\n" + com.musicglass.desktop.automix.artistNames(song.artist).firstOrNull().orEmpty().lowercase()
        val before = kept.getOrPut(name) { ArrayList() }
        val twin = before.firstOrNull { it.value.id == song.id || it.value.durationMs > 0 && song.durationMs > 0 && kotlin.math.abs(it.value.durationMs - song.durationMs) <= SAME_LENGTH_MS }
        if (twin != null) CheckedSong(row.index, song, CheckReason.Repeat(twin.index + 1)) else { before += row; null }
    }
}
internal fun checkSummary(found: List<CheckedSong>): String {
    val repeats = found.count { it.reason is CheckReason.Repeat }; val gone = found.size - repeats
    return when {
        found.isEmpty() -> "No repeats, and every song can be played."
        gone == 0 -> "${counted(repeats, "repeat")}."
        repeats == 0 -> "$gone unavailable."
        else -> "${counted(repeats, "repeat")}, $gone unavailable."
    }
}

/** Feature 21: where a song is, as a line of a file: its place on this PC or its page on YouTube Music. */
private fun SongItem.address(): String? = accountVideoId()?.let { "https://music.youtube.com/watch?v=$it" }
    ?: sourcePath?.takeUnless { it.startsWith("http") || it.startsWith("youtube:") }?.let { runCatching { if (it.startsWith("file:")) java.nio.file.Path.of(java.net.URI(it)).toString() else it }.getOrNull() }
private fun oneLine(text: String) = text.replace(Regex("\\s+"), " ").trim()

/** An M3U8 that Riff and other players read. A song with neither file nor page is named in a remark. */
internal fun m3uFile(name: String, songs: List<SongItem>): String = buildString {
    append("#EXTM3U\r\n#PLAYLIST:").append(oneLine(name)).append("\r\n")
    songs.forEach { song ->
        val label = listOf(song.artist, song.title).filter(String::isNotBlank).joinToString(" - ", transform = ::oneLine)
        val address = song.address()
        if (address == null) append("# No file: ").append(label).append("\r\n")
        else append("#EXTINF:").append(if (song.durationMs > 0) song.durationMs / 1000 else -1).append(',').append(label).append("\r\n").append(address).append("\r\n")
    }
}
/** A table for Excel and for Riff's own import. */
internal fun csvFile(songs: List<SongItem>): String = buildString {
    // Excel reads the letters of other languages only with this mark at the start.
    append("\uFEFFTitle,Artist,Album,Duration,Link\r\n")
    songs.forEach { song ->
        append(listOf(song.title, song.artist, song.album, if (song.durationMs > 0) "%d:%02d".format(song.durationMs / 60_000, song.durationMs / 1000 % 60) else "", song.address().orEmpty())
            .joinToString(",") { "\"" + csvSafe(oneLine(it)).replace("\"", "\"\"") + "\"" }).append("\r\n")
    }
}
/** A title that begins like a formula must stay a title in Excel. */
private fun csvSafe(text: String) = if (text.firstOrNull() in setOf('=', '+', '@', '\t') || text.startsWith("-") && text.drop(1).firstOrNull()?.isDigit() == false) "'$text" else text
internal fun playlistFileName(name: String, ending: String) = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().trimEnd('.').take(80).ifBlank { "Playlist" } + ending
