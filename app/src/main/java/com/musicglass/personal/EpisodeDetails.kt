package com.musicglass.personal

import androidx.compose.runtime.Immutable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** An episode as the Podcasts pages need it. Everything but its id and title can be missing. */
@Immutable
internal data class Episode(val id: String, val title: String, val show: String = "", val showId: String? = null, val picture: String? = null,
    val seconds: Int = 0, val views: String? = null, val age: String? = null, val about: String = "") {
    val track get() = ProviderTrack(id, title, show, picture, albumId = showId, album = show, isMusic = false, durationMs = (seconds * 1000L).takeIf { it > 0 })
}

/**
 * The artist a music channel's name stands for: "AdelaMusicVEVO" is Adela, "Mitski - Topic" is Mitski. Names without such
 * words come back as they are (trimmed).
 */
internal fun channelArtistName(channel: String): String {
    var name = playerArtistLabel(channel).ifBlank { channel }.trim()
    name = name.replace(Regex("\\s*-\\s*Topic$", RegexOption.IGNORE_CASE), "")
    name = name.replace(Regex("\\s*VEVO$", RegexOption.IGNORE_CASE), "")
    name = name.replace(Regex("(?<=\\S)\\s*(Official|Music|TV|Channel)$", RegexOption.IGNORE_CASE), "")
    return name.trim().ifBlank { channel.trim() }
}

internal fun ProviderHomeCard.episode(): Episode? = videoId?.takeIf { kind == CatalogKind.Episode }?.let {
    Episode(it, title, album.ifBlank { subtitle }, albumId?.takeIf(::showId), artworkUrl, ((durationMs ?: 0L) / 1000).toInt(), facts?.count, facts?.date, facts?.description.orEmpty()) }
/** On a show's own page its episodes do not say whose they are. */
internal fun ProviderHomeCard.of(id: String, show: String): ProviderHomeCard = if (kind != CatalogKind.Episode || albumId != null) this else copy(subtitle = show, albumId = id, album = show)
internal fun showId(id: String) = id.startsWith("MPSP")

private val lengthPart = Regex("""(\d+)\s*([a-z]+)""")
/** "28 min", "1 hr 5 min", "9 min 4 sec". Null where the words are not known. */
internal fun lengthSeconds(words: String): Int? {
    var all = 0; var any = false
    for (found in lengthPart.findAll(words.lowercase())) { val (n, unit) = found.destructured; any = true
        all += (n.toIntOrNull() ?: return null) * when { unit.startsWith("h") -> 3600; unit.startsWith("min") -> 60; unit.startsWith("sec") -> 1; else -> return null } }
    return all.takeIf { any }
}

/** What an episode's own kind of row says besides its title: its show, length, views, age and description. */
internal fun episodeCard(card: ProviderHomeCard, row: JsonObject): ProviderHomeCard {
    fun runs(node: JsonElement?) = ((node as? JsonObject)?.get("runs") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    val show = runs(row["secondTitle"]).firstOrNull(); val id = catalogValue(show, "browseId")?.takeIf(::showId)
    val line = runs(row["subtitle"]).map { it["text"]?.textOrNull.orEmpty().trim() }.filter { it.any(Char::isLetterOrDigit) }
    val length = catalogText((row["playbackProgress"] as? JsonObject)?.let { catalogRenderer(it, "musicPlaybackProgressRenderer") }?.get("durationText"))
    // "873K views • 1d ago": what can be counted in full is the views, the rest is the age.
    val views = line.firstOrNull { countNumber(it) != null }; val byline = show == null && card.artistId != null; val name = if (byline) card.subtitle else show?.get("text")?.textOrNull.orEmpty()
    return card.copy(subtitle = name, kind = CatalogKind.Episode, albumId = id, album = name, artistId = card.artistId.takeIf { byline }, durationMs = lengthSeconds(length)?.let { it * 1000L } ?: card.durationMs,
        facts = CardFacts(views, views?.let(::countNumber), wide = true, description = catalogText(row["description"]).trim().takeIf { it.isNotEmpty() }, date = line.firstOrNull { it != views }))
}

@Immutable internal data class Chapter(val startMs: Long, val title: String)
private val chapterTime = Regex("""(?<![\d:.])(?:(\d{1,2}):)?(\d{1,2}):(\d{2})(?![\d:])""")
private const val EDGES = " \t-–—−|:;,.•·*#>~=()[]{}→"
private fun momentOf(found: MatchResult): Long { val (h, m, s) = found.destructured; return ((h.toLongOrNull() ?: 0) * 3600 + m.toLong() * 60 + s.toLong()) * 1000 }
/** The words of a chapter: without dashes around them, and without the "3." or "#3 --" some put before them. */
private fun chapterTitle(words: String) = words.trim { it in EDGES || it.category == CharCategory.OTHER_SYMBOL || it == '️' }.replace(Regex("""^\d{1,3}\s*[.)\-–—]+\s*"""), "").trim { it in EDGES }

/**
 * The times in an episode's [about]: one chapter for each line with a time, named by the words after it, or before it. They go
 * forward and stay within the episode; a lone time is no chapter.
 */
internal fun chapters(about: String, lengthMs: Long): List<Chapter> {
    val lines = about.lines().mapNotNull { line ->
        val found = chapterTime.find(line) ?: return@mapNotNull null
        // "00:00 - 03:12 Intro": the second time is where it ends.
        val rest = line.substring(found.range.last + 1).replaceFirst(Regex("""^[\s\-–—)\]]+(?:\d{1,2}:)?\d{1,2}:\d{2}"""), "")
        val title = chapterTitle(line.substring(0, found.range.first)).takeIf { it.any(Char::isLetter) } ?: chapterTitle(rest)
        Chapter(momentOf(found), title.take(CHAPTER_TITLE)).takeIf { title.isNotEmpty() && (lengthMs <= 0 || it.startMs < lengthMs) }
    }
    // Where the list starts at nothing, times before it ("live at 10:30") are not chapters.
    val from = lines.indexOfFirst { it.startMs == 0L }.coerceAtLeast(0)
    val forward = ArrayList<Chapter>()
    for (c in lines.drop(from)) if (forward.isEmpty() || c.startMs > forward.last().startMs) forward += c
    return if (forward.size < 2) emptyList() else forward.take(CHAPTERS)
}
private const val CHAPTER_TITLE = 160
private const val CHAPTERS = 200
/** The chapter at [ms], or -1 before the first. */
internal fun chapterAt(chapters: List<Chapter>, ms: Long): Int = chapters.indexOfLast { it.startMs <= ms }

/** One size of the small pictures YouTube keeps of a video: [count] of them, [columns] by [rows] on a sheet. */
@Immutable internal data class FrameLevel(val width: Int, val height: Int, val count: Int, val columns: Int, val rows: Int, val everyMs: Long, private val address: String) {
    fun sheet(n: Int) = address.replace("\$M", n.toString())
    fun at(ms: Long, lengthMs: Long): FrameSpot {
        val index = (if (everyMs > 0) ms / everyMs else if (lengthMs > 0) ms * count / lengthMs else 0L).coerceIn(0L, count - 1L).toInt()
        val on = index % (columns * rows)
        return FrameSpot(sheet(index / (columns * rows)), on % columns * width, on / columns * height)
    }
}
@Immutable internal data class FrameSpot(val sheet: String, val x: Int, val y: Int)

/** "base|w#h#count#columns#rows#every#name#signature|…", the smallest size first. */
internal fun frameLevels(spec: String): List<FrameLevel> {
    val parts = spec.split('|'); val base = parts.first()
    if (!base.startsWith("https://i.ytimg.com/") && !base.startsWith("https://i9.ytimg.com/")) return emptyList()
    return parts.drop(1).mapIndexedNotNull { level, text ->
        val f = text.split('#'); if (f.size < 8) return@mapIndexedNotNull null
        val n = f.take(6).map { it.toIntOrNull() ?: return@mapIndexedNotNull null }
        if (n.take(5).any { it <= 0 } || n[0] > 640 || n[3] * n[4] > 400) return@mapIndexedNotNull null
        FrameLevel(n[0], n[1], n[2], n[3], n[4], n[5].toLong(), base.replace("\$L", level.toString()).replace("\$N", f[6]) + (if ('?' in base) "&" else "?") + "sigh=" + f[7])
    }
}
internal fun storyboardSpec(root: JsonElement): String? = catalogRenderer(root, "playerStoryboardSpecRenderer")?.get("spec")?.textOrNull
