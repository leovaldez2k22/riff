package com.musicglass.desktop

import java.net.URI
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*

internal data class ImportTrack(val videoId:String,val title:String,val artist:String="",val artistId:String?=null,val durationMs:Long=0,val localPath:String?=null)
/**
 * Feature 12 (owner, Q12): playlists brought in from a file (a CSV such as a Spotify export, an M3U or M3U8, or the
 * playlist file of Spotify's own account-data download), kept as named playlists on this device for each account.
 * Pure readers extract metadata without fetching addresses. Desktop admission below checks local audio paths,
 * and the host probes them before preview; saving revalidates them. CSV YouTube links are taken directly;
 * every other row is looked up with a YouTube Music song search, one at a time. Copying a playlist to the YouTube
 * Music account is a separate step that runs only when confirmed, each time.
 */
internal const val IMPORT_MAX_BYTES = 2_000_000
internal const val IMPORT_MAX_ROWS = 5_000
internal const val PHONE_PLAYLISTS_LIMIT = 200
private const val IMPORT_FIELD = 300

/** One row of an imported file, at [position] (from 1) in its list; repeats are kept as separate rows. */
internal data class ImportRow(val position: Int, val title: String, val artist: String = "", val album: String = "",
    val durationMs: Long? = null, val videoId: String? = null, val localPath:String? = null)

/** One list read from a file. [unreadable] counts rows that had neither a title nor a YouTube link. */
internal data class ImportedList(val name: String, val rows: List<ImportRow>, val unreadable: Int = 0, val cut: Boolean = false)

private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
private val YOUTUBE_HOSTS = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be")

/**
 * The video id in a YouTube or YouTube Music link; with [bare], also an id on its own (only in a column named for
 * links: a title can be eleven letters too). Null for anything else. Nothing is fetched.
 */
internal fun importVideoId(text: String, bare: Boolean = false): String? {
    val value = text.trim()
    if (VIDEO_ID.matches(value)) return value.takeIf { bare }
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    if (uri.scheme?.lowercase() !in setOf("https", "http")) return null
    val host = uri.host?.lowercase() ?: return null
    if (host !in YOUTUBE_HOSTS) return null
    val id = if (host == "youtu.be") uri.path.orEmpty().trim('/').substringBefore('/')
        else uri.rawQuery.orEmpty().split('&').firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
            ?: uri.path.orEmpty().split('/').let { parts -> parts.getOrNull(parts.indexOf("shorts").takeIf { it >= 0 }?.plus(1) ?: -1) }
    return id?.takeIf(VIDEO_ID::matches)
}

private fun field(text: String?) = text.orEmpty().filter { it >= ' ' }.trim().take(IMPORT_FIELD)

/** "3:25", "1:02:03", seconds or milliseconds; null when it is none of these. */
internal fun importDuration(text: String): Long? {
    val value = text.trim()
    if (value.isEmpty()) return null
    if (':' in value) {
        val parts = value.split(':').map { it.toLongOrNull() ?: return null }
        if (parts.size > 3 || parts.drop(1).any { it !in 0..59 }) return null
        return parts.fold(0L) { total, part -> total * 60 + part } * 1000
    }
    val number = value.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 } ?: return null
    // Spotify's exports give milliseconds; a plain count of seconds is never this large for a song.
    return if (number >= 10_000) number.toLong() else (number * 1000).toLong()
}

/** RFC 4180 rows: quoted fields, doubled quotes, line breaks inside quotes; the delimiter is the first line's commonest. */
internal fun csvRows(text: String): List<List<String>> {
    val first = text.lineSequence().firstOrNull().orEmpty()
    val delimiter = listOf(',', ';', '\t').maxBy { d -> first.count { it == d } }
    val rows = ArrayList<List<String>>(); var row = ArrayList<String>(); val cell = StringBuilder()
    var quoted = false; var i = 0
    while (i < text.length && rows.size <= IMPORT_MAX_ROWS + 1) {
        val c = text[i]
        when {
            quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
            c == '"' && (quoted || cell.isEmpty()) -> quoted = !quoted
            !quoted && c == delimiter -> { row.add(cell.toString()); cell.clear() }
            !quoted && (c == '\n' || c == '\r') -> {
                if (c == '\r' && text.getOrNull(i + 1) == '\n') i++
                row.add(cell.toString()); cell.clear()
                if (row.any { it.isNotBlank() }) rows.add(row)
                row = ArrayList()
            }
            else -> if (cell.length < 4 * IMPORT_FIELD) cell.append(c)
        }
        i++
    }
    require(!quoted) { "Unclosed quoted CSV field" }
    row.add(cell.toString()); if (row.any { it.isNotBlank() }) rows.add(row)
    return rows
}

private fun header(cell: String) = cell.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z()]+"), " ").trim()
private val TITLE_HEADERS = setOf("track name", "title", "name", "song", "track", "song name", "track title")
private val ARTIST_HEADERS = setOf("artist name(s)", "artist name", "artist", "artists", "artist names", "creator", "album artist name(s)")
private val ALBUM_HEADERS = setOf("album name", "album", "album title")
private val DURATION_HEADERS = setOf("duration (ms)", "duration ms", "duration", "length", "time", "track duration (ms)")
private val LINK_HEADERS = setOf("url", "link", "youtube url", "youtube link", "video id", "videoid", "youtube id", "track uri", "spotify uri", "uri")

/** A CSV with a header row naming its columns; without one, the columns are title, artist and album. */
internal fun readCsvImport(name: String, text: String): ImportedList {
    val rows = csvRows(text)
    val head = rows.firstOrNull()?.map(::header).orEmpty()
    fun column(names: Set<String>) = head.indexOfFirst { it in names }
    val title = column(TITLE_HEADERS); val artist = column(ARTIST_HEADERS)
    val named = title >= 0 || column(LINK_HEADERS) >= 0
    val t = if (named) title else 0
    val a = if (named) artist else 1
    val al = if (named) column(ALBUM_HEADERS) else 2
    val d = if (named) column(DURATION_HEADERS) else -1
    val l = if (named) column(LINK_HEADERS) else -1
    val body = if (named) rows.drop(1) else rows
    var unreadable = 0
    val out = body.take(IMPORT_MAX_ROWS).mapIndexedNotNull { index, cells ->
        fun at(i: Int) = if (i >= 0) field(cells.getOrNull(i)) else ""
        val link = importVideoId(at(l), bare = true) ?: cells.firstNotNullOfOrNull { importVideoId(it) }
        val row = ImportRow(index + 1, at(t), at(a), at(al), at(d).let(::importDuration), link)
        if (row.title.isBlank() && row.videoId == null) { unreadable++; null } else row
    }
    return ImportedList(name, out, unreadable, body.size > IMPORT_MAX_ROWS)
}

/** M3U or M3U8: `#EXTINF:seconds,Artist - Title` before each entry; `#PLAYLIST:` names it. Paths are never opened. */
internal fun readM3uImport(name: String, text: String): ImportedList {
    var listName = name; var info: Pair<Long?, String>? = null; var unreadable = 0; var cut = false
    val rows = ArrayList<ImportRow>()
    for (raw in text.lineSequence()) {
        val line = raw.trim()
        when {
            line.isEmpty() -> Unit
            line.startsWith("#PLAYLIST:", ignoreCase = true) -> listName = field(line.substringAfter(':')).ifBlank { listName }
            line.startsWith("#EXTINF:", ignoreCase = true) -> {
                val body = line.substringAfter(':')
                val seconds = body.substringBefore(',').substringBefore(' ').toLongOrNull()?.takeIf { it > 0 }
                info = seconds?.times(1000) to body.substringAfter(',', "")
            }
            line.startsWith("#") -> Unit
            else -> {
                if (rows.size >= IMPORT_MAX_ROWS) { cut = true; break }
                val id = importVideoId(line)
                // Without EXTINF a file's own name is all there is: "Artist - Title.mp3".
                val label = info?.second?.takeIf(String::isNotBlank)
                    ?: if (id == null) line.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.') else ""
                val artist = label.substringBefore(" - ", "").trim()
                val title = if (artist.isEmpty()) label else label.substringAfter(" - ")
                if (field(title).isBlank() && id == null) unreadable++
                else rows.add(ImportRow(rows.size + 1, field(title), field(artist), durationMs = info?.first, videoId = id))
                info = null
            }
        }
    }
    return ImportedList(listName, rows, unreadable, cut)
}

/** The playlist file of Spotify's account-data download: `{"playlists":[{"name","items":[{"track":{...}}]}]}`. */
internal fun readSpotifyJsonImport(root: JsonElement): List<ImportedList> {
    val lists = ((root as? JsonObject)?.get("playlists") as? JsonArray) ?: return emptyList()
    return lists.take(PHONE_PLAYLISTS_LIMIT).mapNotNull { node ->
        val list = node as? JsonObject ?: return@mapNotNull null
        val items = list["items"] as? JsonArray ?: return@mapNotNull null
        var unreadable = 0
        val rows = items.take(IMPORT_MAX_ROWS).mapNotNull { item ->
            val track = ((item as? JsonObject)?.get("track") as? JsonObject)
            fun text(key: String) = field((track?.get(key) as? JsonPrimitive)?.contentOrNull)
            val title = text("trackName")
            if (title.isBlank()) { unreadable++; null } else ImportRow(0, title, text("artistName"), text("albumName"))
        }.mapIndexed { i, row -> row.copy(position = i + 1) }
        ImportedList(field((list["name"] as? JsonPrimitive)?.contentOrNull).ifBlank { "Spotify" }, rows, unreadable, items.size > IMPORT_MAX_ROWS)
    }.filter { it.rows.isNotEmpty() }
}

/** Reads a picked file by what it holds; an empty list when it is none of the kinds above or holds nothing. */
internal fun readImportFile(fileName: String, bytes: ByteArray, baseDirectory:java.io.File?=null): List<ImportedList> {
    if (bytes.size > IMPORT_MAX_BYTES) return emptyList()
    val text = decodeTextFile(bytes)
    val name = field(fileName.substringBeforeLast('.')).ifBlank { "Imported" }
    val lower = fileName.lowercase(Locale.ROOT)
    val trimmed = text.trimStart()
    val lists = try { when {
        trimmed.startsWith("{") -> runCatching { readSpotifyJsonImport(Json.parseToJsonElement(text)) }.getOrDefault(emptyList())
        trimmed.startsWith("#EXTM3U", ignoreCase = true) || lower.endsWith(".m3u") || lower.endsWith(".m3u8") -> listOf(readM3uImport(name, text))
        else -> listOf(readCsvImport(name, text))
    }
    } catch(_:IllegalArgumentException){return emptyList()}
    if(lists.any { it.cut } || lists.sumOf { it.rows.size+it.unreadable } > IMPORT_MAX_ROWS) return emptyList()
    val m3u=trimmed.startsWith("#EXTM3U",true)||lower.endsWith(".m3u")||lower.endsWith(".m3u8")
    if(!m3u)return lists.filter { it.rows.isNotEmpty() }
    val lines=text.lineSequence().map(String::trim).filter { it.isNotBlank()&&!it.startsWith("#") }.toList()
    if(lines.size>IMPORT_MAX_ROWS)return emptyList()
    // Release path: reject every URL (including YouTube) and any non-audio/unreadable path. Never fetch an entry.
    if(lines.any { it.contains("://") || it.startsWith("\\\\") || it.startsWith("//") })return emptyList()
    val files=lines.map { java.io.File(it).let { f->if(f.isAbsolute)f else java.io.File(baseDirectory?:return emptyList(),it) } }
    if(files.any { !it.isFile||!it.canRead()||it.extension.lowercase(Locale.ROOT) !in setOf("mp3","flac","wav","m4a","ogg","opus","aac","aiff","wma") })return emptyList()
    if(lists.sumOf{it.rows.size}!=files.size)return emptyList()
    return lists.filter { it.rows.isNotEmpty() }.map { list->list.copy(rows=list.rows.mapIndexed { i,row->row.copy(localPath=files[i].canonicalPath) }) }
}

// ---- Matching ----

internal enum class ImportStatus { Matched, Ambiguous, Missing }

/** A row and what was found for it: [chosen] is what will be saved (null skips it); [options] the closest songs. */
internal data class ImportMatch(val row: ImportRow, val status: ImportStatus, val chosen: ImportTrack?, val options: List<ImportTrack> = emptyList(),
    val failed: Boolean = false)

/** A search answer: a song and its stated length, when YouTube Music shows one. */
internal data class ImportCandidate(val track: ImportTrack, val durationMs: Long?)

private val MARKS = Regex("\\p{M}+")
private val BRACKETS = Regex("[(\\[][^)\\]]*[)\\]]")
private val FEATURING = Regex("\\s(feat\\.?|ft\\.?|featuring|with)\\s.*$")
private val VERSION_WORDS = setOf("live", "remix", "acoustic", "instrumental", "karaoke", "cover", "sped", "slowed", "demo", "edit", "remaster", "remastered", "version", "mix", "reprise", "unplugged")

private fun fold(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKD).replace(MARKS, "").lowercase(Locale.ROOT)
private fun words(text: String) = fold(text).split(Regex("[^\\p{L}\\p{N}]+")).filter(String::isNotEmpty)
/** A title without what is in brackets, after " - " or after "feat.". */
private fun baseTitle(text: String) = fold(text).replace(BRACKETS, " ").substringBefore(" - ").replace(FEATURING, "").trim()
private fun versions(text: String) = words(text).filter { it in VERSION_WORDS }.mapTo(HashSet()) { if (it == "remastered") "remaster" else it }
/** M8: the same recording listed twice (the single and the album, say): title, version and artists agree, and the length does if known. */
private fun sameSong(a: ImportCandidate, b: ImportCandidate): Boolean {
    val (x, y) = a.durationMs to b.durationMs
    return words(baseTitle(a.track.title)) == words(baseTitle(b.track.title)) && versions(a.track.title) == versions(b.track.title) &&
        words(a.track.artist).toSet() == words(b.track.artist).toSet() && x != null && y != null && kotlin.math.abs(x - y) <= 5_000
}

private fun overlap(a: List<String>, b: List<String>): Double {
    if (a.isEmpty() || b.isEmpty()) return 0.0
    val common = a.toSet().intersect(b.toSet()).size
    return common.toDouble() / maxOf(a.toSet().size, b.toSet().size)
}

/** 0–1: how well [candidate] fits [row] by title, artist, length and version (live, remix and the like). */
internal fun importScore(row: ImportRow, candidate: ImportCandidate): Double {
    val title = overlap(words(baseTitle(row.title)), words(baseTitle(candidate.track.title)))
    val rowArtists = row.artist.split(Regex(",|&|;| x | and ")).map { words(it) }.filter { it.isNotEmpty() }
    val artistWords = words(candidate.track.artist)
    val artist = if (rowArtists.isEmpty()) .5 else rowArtists.maxOf { overlap(it, artistWords).let { o -> if (artistWords.containsAll(it)) 1.0 else o } }
    var score = .6 * title + .4 * artist
    val (a, b) = row.durationMs to candidate.durationMs
    if (a != null && b != null) { val gap = kotlin.math.abs(a - b); if (gap <= 3_000) score += .05 else if (gap > 15_000) score -= .25 }
    if (versions(row.title) != versions(candidate.track.title)) score -= .2
    return score.coerceIn(0.0, 1.0)
}

internal const val IMPORT_STRONG = .85
internal const val IMPORT_POSSIBLE = .5

/** What the closest search answers mean for [row]: one clear song, a few to choose from, or none. */
internal fun classifyImport(row: ImportRow, found: List<ImportCandidate>): ImportMatch {
    val ranked = found.distinctBy { it.track.videoId }.map { it to importScore(row, it) }.sortedByDescending { it.second }
    val best = ranked.firstOrNull() ?: return ImportMatch(row, ImportStatus.Missing, null)
    val next = ranked.drop(1).firstOrNull { !sameSong(best.first, it.first) }?.second ?: 0.0
    val options = ranked.filter { it.second >= IMPORT_POSSIBLE }.take(3).map { it.first.track }
    return when {
        best.second >= IMPORT_STRONG && best.second - next >= .1 -> ImportMatch(row, ImportStatus.Matched, best.first.track, options)
        best.second >= IMPORT_POSSIBLE -> ImportMatch(row, ImportStatus.Ambiguous, null, options)
        else -> ImportMatch(row, ImportStatus.Missing, null)
    }
}

/**
 * Matches every row, in order and one search at a time ([pauseMs] apart). A row with a YouTube link is taken as it
 * is; a repeated row is searched once. A search that fails marks its row [ImportMatch.failed], to try again later.
 */
internal suspend fun matchImport(rows: List<ImportRow>, search: suspend (String) -> Result<List<ImportCandidate>>,
    pauseMs: Long = 350, onMatch: (ImportMatch) -> Unit = {}, progress: (Int) -> Unit = {}): List<ImportMatch> {
    val answers = HashMap<String, Result<List<ImportCandidate>>>()
    return rows.mapIndexed { index, row ->
        progress(index)
        matchImportRow(row, answers, search, pauseMs).also(onMatch)
    }
}

private suspend fun matchImportRow(row: ImportRow, answers: HashMap<String, Result<List<ImportCandidate>>>,
    search: suspend (String) -> Result<List<ImportCandidate>>, pauseMs: Long): ImportMatch {
    row.localPath?.let { path->return ImportMatch(row,ImportStatus.Matched,ImportTrack("",row.title,row.artist,localPath=path,durationMs=row.durationMs?:0)) }
    row.videoId?.let { id -> return ImportMatch(row, ImportStatus.Matched, ImportTrack(id, row.title.ifBlank { id }, row.artist,durationMs=row.durationMs?:0)) }
    val query = listOf(baseTitle(row.title).ifBlank { row.title }, row.artist.substringBefore(',')).filter(String::isNotBlank).joinToString(" ")
    val key = fold(query)
    val answer = answers[key] ?: run {
        if (answers.isNotEmpty()) delay(pauseMs)
        runCatching { search(query) }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; Result.failure(it) }
            .also { answers[key] = it }
    }
    return answer.fold(onSuccess = { classifyImport(row, it) }, onFailure = { ImportMatch(row, ImportStatus.Missing, null, failed = true) })
}
