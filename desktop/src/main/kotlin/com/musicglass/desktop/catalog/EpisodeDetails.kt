package com.musicglass.desktop

import androidx.compose.runtime.Immutable
import com.musicglass.data.EpisodeProgressRecord
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlin.math.abs

/**
 * 0.50.0 Phase 7.2 (T7.2), ported from `app/src/main/java/com/musicglass/personal/EpisodeDetails.kt`,
 * `EpisodeProgress.kt`, `EpisodeFilm.kt` and `PodcastFilm.kt`.
 *
 * An episode as the Podcasts pages need it, the chapters read out of its description, and the storyboard frame
 * address maths. Everything here is pure: no network, no bitmap, no Compose state, so the phone's rules can be tested
 * headlessly and the same numbers drive the film strip, the seek bar's ticks and the scrub preview.
 */

/** An episode as the Podcasts pages need it. Everything but its id and title can be missing. */
@Immutable
internal data class Episode(
    val id: String,
    val title: String,
    val show: String = "",
    val showId: String? = null,
    val picture: String? = null,
    val seconds: Int = 0,
    val views: String? = null,
    val age: String? = null,
    val about: String = "",
) {
    val lengthMs: Long get() = seconds * 1000L
    val thumbnail: String get() = picture ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
    /** The catalogue card the shared tile, menu and Play command take, so an episode row is an ordinary row. */
    fun card() = ProviderHomeCard(title, show, picture, videoId = id, kind = CatalogKind.Episode,
        albumId = showId, album = show, durationMs = lengthMs.takeIf { it > 0 }, facts = CardFacts(count = views, date = age, wide = true, description = about.takeIf { it.isNotBlank() }))
}

/** The episode a catalogue card names, or null for every other kind. */
internal fun ProviderHomeCard.episode(): Episode? = videoId?.takeIf { kind == CatalogKind.Episode }?.let {
    Episode(it, title, album.ifBlank { subtitle }, albumId?.takeIf(::showId), artworkUrl, ((durationMs ?: 0L) / 1000).toInt(),
        facts?.count, facts?.date, facts?.description.orEmpty())
}

/**
 * Owner, 11 December 2026 (episodes all said 0:00): an episode row (`musicMultiRowListItemRenderer`) carries its length
 * in its playback progress, its show in its second title, and its views, date and description; the phone reads them
 * here and the desktop did not.
 */
internal fun episodeCard(card: ProviderHomeCard, row: JsonObject): ProviderHomeCard {
    val show = runs(row["secondTitle"]).firstOrNull(); val id = catalogValue(show, "browseId")?.takeIf(::showId)
    val line = runs(row["subtitle"]).map { it["text"]?.textOrNull.orEmpty().trim() }.filter { it.any(Char::isLetterOrDigit) }
    val length = catalogText((row["playbackProgress"] as? JsonObject)?.let { catalogRenderer(it, "musicPlaybackProgressRenderer") }?.get("durationText"))
    // "873K views • 1d ago": what can be counted in full is the views, the rest is the age.
    val views = line.firstOrNull { countNumber(it) != null }; val byline = show == null && card.artistId != null
    val name = if (byline) card.subtitle else show?.get("text")?.textOrNull.orEmpty()
    return card.copy(subtitle = name, kind = CatalogKind.Episode, albumId = id, album = name, artistId = card.artistId.takeIf { byline },
        durationMs = lengthSeconds(length)?.let { it * 1000L } ?: card.durationMs,
        facts = CardFacts(views, views?.let(::countNumber), wide = true, description = catalogText(row["description"]).trim().takeIf { it.isNotEmpty() }, date = line.firstOrNull { it != views }))
}

/** A show's own id starts with `MPSP`, as YouTube Music mints them. */
internal fun showId(id: String) = id.startsWith("MPSP")

private val lengthPart = Regex("""(\d+)\s*([a-z]+)""")
/** "28 min", "1 hr 5 min", "9 min 4 sec". Null where the words are not known. */
internal fun lengthSeconds(words: String): Int? {
    var all = 0; var any = false
    for (found in lengthPart.findAll(words.lowercase())) {
        val (n, unit) = found.destructured; any = true
        all += (n.toIntOrNull() ?: return null) * when {
            unit.startsWith("h") -> 3600; unit.startsWith("min") -> 60; unit.startsWith("sec") -> 1; else -> return null
        }
    }
    return all.takeIf { any }
}

/** One chapter of an episode's description. */
@Immutable internal data class Chapter(val startMs: Long, val title: String)

private val chapterTime = Regex("""(?<![\d:.])(?:(\d{1,2}):)?(\d{1,2}):(\d{2})(?![\d:])""")
private const val EDGES = " \t-–—−|:;,.•·*#>~=()[]{}→"
private fun momentOf(found: MatchResult): Long {
    val (h, m, s) = found.destructured
    return ((h.toLongOrNull() ?: 0) * 3600 + m.toLong() * 60 + s.toLong()) * 1000
}

/** The words of a chapter: without dashes around them, and without the "3." or "#3 --" some put before them. */
private fun chapterTitle(words: String) = words.trim { it in EDGES || it.category == CharCategory.OTHER_SYMBOL || it == '\uFE0F' }
    .replace(Regex("""^\d{1,3}\s*[.)\-–—]+\s*"""), "").trim { it in EDGES }

/**
 * The times in an episode's [about]: one chapter for each line with a time, named by the words after it, or before it.
 * They go forward and stay within the episode; a lone time is no chapter.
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

/** The chapter that holds [ms], or null. */
internal fun chapterFor(chapters: List<Chapter>, ms: Long): Chapter? = chapters.getOrNull(chapterAt(chapters, ms))

/** Where a chapter ends: the next one's start, or the episode's own end. */
internal fun chapterEnd(chapters: List<Chapter>, index: Int, lengthMs: Long): Long =
    chapters.getOrNull(index + 1)?.startMs ?: lengthMs.coerceAtLeast((chapters.getOrNull(index)?.startMs ?: 0L) + 1)

/** True when every chapter's start is inside the episode and strictly after the one before. */
internal fun chaptersAreOrdered(chapters: List<Chapter>, lengthMs: Long): Boolean =
    chapters.zipWithNext().all { (a, b) -> b.startMs > a.startMs } && chapters.all { lengthMs <= 0 || it.startMs < lengthMs }

/** The text of an episode above its list of chapters: the description without the chapter list itself. */
internal fun aboutWithout(about: String, chapters: List<Chapter>): String {
    if (chapters.isEmpty()) return about.trim()
    val lines = about.lines(); val first = lines.indexOfFirst { line -> chapters.first().title in line && line.any(Char::isDigit) }
    if (first < 0) return about.trim()
    return lines.take(first).dropLastWhile { it.isBlank() || it.length < HEADING && (it.trimEnd().endsWith(':') || HEADINGS.any { word -> word in it.lowercase() }) }
        .joinToString("\n").trim()
}
private const val HEADING = 40
private val HEADINGS = listOf("chapters", "timestamps", "time stamps", "timecodes")

/** "1:02:03", "4:05". */
internal fun episodeClock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1000
    val h = seconds / 3600; val m = seconds % 3600 / 60; val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** "28 min", "1 h 5 min", "2 h". */
internal fun episodeSpan(seconds: Int): String {
    val minutes = maxOf(1, (seconds + 30) / 60)
    return when {
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0 -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
}

/** An episode's film is this many of its own pictures, from its start to its end. */
internal const val FILM_FRAMES = 20
/** The middle of the film's picture [k]. */
internal fun frameMs(k: Int, lengthMs: Long): Long = ((k + .5) / FILM_FRAMES * lengthMs).toLong()
/** The film's picture at [ms]. */
internal fun frameAt(ms: Long, lengthMs: Long): Int =
    if (lengthMs <= 0) 0 else (ms * FILM_FRAMES / lengthMs).coerceIn(0L, FILM_FRAMES - 1L).toInt()

/** One size of the small pictures YouTube keeps of a video: [count] of them, [columns] by [rows] on a sheet. */
@Immutable internal data class FrameLevel(
    val width: Int, val height: Int, val count: Int, val columns: Int, val rows: Int, val everyMs: Long,
    private val address: String,
) {
    val perSheet: Int get() = columns * rows
    val sheets: Int get() = (count + perSheet - 1) / perSheet
    fun sheet(n: Int) = address.replace("\$M", n.toString())
    /** Which picture of which sheet stands at [ms], and where inside that sheet. */
    fun at(ms: Long, lengthMs: Long): FrameSpot {
        val index = (if (everyMs > 0) ms / everyMs else if (lengthMs > 0) ms * count / lengthMs else 0L).coerceIn(0L, count - 1L).toInt()
        val on = index % perSheet
        return FrameSpot(sheet(index / perSheet), on % columns * width, on / columns * height)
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
        FrameLevel(n[0], n[1], n[2], n[3], n[4], n[5].toLong(),
            base.replace("\$L", level.toString()).replace("\$N", f[6]) + (if ('?' in base) "&" else "?") + "sigh=" + f[7])
    }
}

/** YouTube's storyboard specification for a player response, or null when it sent none. */
internal fun storyboardSpec(root: JsonElement): String? = catalogRenderer(root, "playerStoryboardSpecRenderer")?.get("spec")?.textOrNull

/**
 * The mean difference of two ARGB pictures in one colour, 0 to 255. Used by [framesStill] to decide whether an
 * episode's "video" is a cover with sound.
 */
internal fun frameDifference(a: IntArray, b: IntArray): Double {
    if (a.isEmpty() || a.size != b.size) return 255.0
    var sum = 0L
    for (i in a.indices) {
        sum += abs((a[i] shr 16 and 255) - (b[i] shr 16 and 255)) +
            abs((a[i] shr 8 and 255) - (b[i] shr 8 and 255)) +
            abs((a[i] and 255) - (b[i] and 255))
    }
    return sum / (a.size * 3.0)
}

/** How many sampled pictures must differ before the film is treated as moving; the phone's `STILL_MOST`. */
internal const val STILL_FRAME_DIFFERENCE = 4.0
/** At most this many sample pairs may differ and the episode still be "Sound only". */
internal const val STILL_ALLOWED_MOVING = 1

/**
 * True when the sampled storyboard pictures are all but the same: the episode is a cover with sound, so Watch is not
 * offered and the player says "Sound only". When unsure: false, and Watch stays available.
 */
internal fun framesStill(samples: List<IntArray>): Boolean {
    if (samples.size < 2) return false
    return samples.zipWithNext().count { (a, b) -> frameDifference(a, b) > STILL_FRAME_DIFFERENCE } <= STILL_ALLOWED_MOVING
}

/** How far one episode has been heard, as the Podcasts pages show it. */
@Immutable internal data class EpisodePlace(
    val id: String, val title: String, val show: String, val showId: String?, val picture: String?,
    val placeMs: Long, val lengthMs: Long, val finished: Boolean, val updatedMs: Long,
) {
    val part: Float get() = if (finished) 1f else if (lengthMs > 0) (placeMs.toFloat() / lengthMs).coerceIn(0f, 1f) else 0f
    val leftMs: Long get() = (lengthMs - placeMs).coerceAtLeast(0)
    /** Where it goes on: not for a finished one, and not for the first seconds. */
    val resumeMs: Long get() = if (finished || placeMs < STARTED_MS) 0L else placeMs
    val episode: Episode get() = Episode(id, title, show, showId, picture, (lengthMs / 1000).toInt())
}

/** Less than this is a start and nothing to carry on with. */
internal const val STARTED_MS = 20_000L

/** Heard to within its last 30 seconds, or 97 of 100; what is shorter than two minutes only by the second rule. */
internal fun episodeFinished(placeMs: Long, lengthMs: Long) = lengthMs > 0 &&
    (placeMs >= lengthMs * 97 / 100 || (lengthMs >= 120_000 && lengthMs - placeMs <= 30_000))

/** What a stored checkpoint says, or null when it has no length to draw. */
internal fun EpisodeProgressRecord.place(): EpisodePlace? = if (durationMs <= 0 || episodeId.isBlank()) null else
    EpisodePlace(episodeId, "", "", showId, null, positionMs, durationMs, completed || episodeFinished(positionMs, durationMs), updatedMs)

/** The newest checkpoint per episode, the last heard first. */
internal fun recentPlaces(records: List<EpisodeProgressRecord>): Map<String, EpisodePlace> =
    records.sortedByDescending { it.updatedMs }.mapNotNull { it.place() }.distinctBy { it.id }.associateBy { it.id }

/** Applies what the catalogue knows about an episode to a stored place, so the row has a title and a picture. */
internal fun EpisodePlace.with(episode: Episode) = copy(title = title.ifBlank { episode.title }, show = show.ifBlank { episode.show },
    showId = showId ?: episode.showId, picture = picture ?: episode.picture)

/** "Carry on": places that were left part way, the last heard first. */
internal fun carryOn(places: Map<String, EpisodePlace>, episodes: List<Episode>): List<EpisodePlace> =
    episodes.mapNotNull { episode -> places[episode.id]?.takeIf { it.resumeMs > 0 }?.with(episode) }
        .sortedByDescending { it.updatedMs }

/** The episode's length beside the longest one's, never thinner than [minimum]. */
internal fun lengthShare(seconds: Int, longest: Int, minimum: Float = .04f): Float =
    if (longest <= 0 || seconds <= 0) minimum else (seconds.toFloat() / longest).coerceIn(minimum, 1f)

/** "How long have you got?": episodes whose length is at most [minutes], the closest to it first. */
internal fun rulerFits(episodes: List<Episode>, minutes: Int): Int = episodes.count { it.seconds in 1..minutes * 60 }

/** The episodes shown under the ruler: the longest that still fits, the closest to [minutes] first. */
internal fun rulerPicks(episodes: List<Episode>, minutes: Int, limit: Int = 4): List<Episode> =
    episodes.filter { it.seconds in 1..minutes * 60 }.sortedByDescending { it.seconds }.take(limit)

/** The ruler's least and most minutes, and its first position (the phone's `PodcastRuler`). */
internal const val RULER_LEAST = 10
internal const val RULER_MOST = 120
internal const val RULER_FIRST = 45

/** Whether [episode] belongs to the "Carry on" shelf for at least one stored place. */
internal fun carriesOn(place: EpisodePlace?) = place != null && place.resumeMs > 0

/** The one episode per show that the endless carousel shows: the first (newest) the feed names. */
internal fun newestPerShow(episodes: List<Episode>): List<Episode> {
    val seen = HashSet<String>()
    return episodes.filter { episode ->
        val key = episode.showId ?: episode.show.ifBlank { episode.id }
        seen.add(key)
    }
}

/** A feed's shelf cards as episodes, distinct by id, in the order YouTube sent them. */
internal fun episodeCards(sections: List<ProviderHomeSection>): List<Episode> =
    sections.flatMap { it.cards }.mapNotNull { it.episode() }.distinctBy { it.id }

/** The storyboard levels a manifest's spec names, the smallest first (the film strip's own choice). */
internal fun stripLevel(levels: List<FrameLevel>): FrameLevel? = levels.firstOrNull { it.width >= STRIP_WIDTH } ?: levels.lastOrNull()
private const val STRIP_WIDTH = 160

/** The largest level, for the scrub preview's card. */
internal fun previewLevel(levels: List<FrameLevel>): FrameLevel? = levels.lastOrNull()

/** Which picture of [level] is closest to [ms]; the identity YouTube's sheets are indexed by. */
internal fun FrameLevel.indexAt(ms: Long, lengthMs: Long): Int =
    (if (everyMs > 0) ms / everyMs else if (lengthMs > 0) ms * count / lengthMs else 0L).coerceIn(0L, count - 1L).toInt()

/** The level's picture as an ARGB read of the sheet, given the sheet's size; null when the spot falls outside it. */
internal fun frameSpotInside(level: FrameLevel, spot: FrameSpot, sheetWidth: Int, sheetHeight: Int): Boolean =
    spot.x >= 0 && spot.y >= 0 && spot.x + level.width <= sheetWidth && spot.y + level.height <= sheetHeight

/** Counts the frames of [level] that stand on its sheets. */
internal fun framesOnSheets(level: FrameLevel): IntArray = (0 until level.sheets).map { n -> minOf(level.perSheet, level.count - n * level.perSheet) }.toIntArray()

/** An episode's chapters and film index for a scrubbed position: what the seek bar's hover preview names. */
internal data class EpisodeMoment(val chapter: Chapter?, val frame: Int, val clock: String)

internal fun episodeMoment(episode: Episode, chapters: List<Chapter>, ms: Long): EpisodeMoment =
    EpisodeMoment(chapterFor(chapters, ms), frameAt(ms, episode.lengthMs), episodeClock(ms))

/** A JSON array is a row's runs; a show's second title is the first run's browse id. */
internal fun runs(node: JsonElement?): List<JsonObject> =
    ((node as? JsonObject)?.get("runs") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
