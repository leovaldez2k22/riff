package com.musicglass.desktop

import java.io.File
import kotlinx.serialization.json.*

/*
 * Owner, 27 December 2026 ("speed dial still plays audio of the videos"): YouTube's charts are lists of music videos, and
 * no row names its song; a song once played as a video is kept by the video's id. The song is looked for by name instead.
 */

/** Words that make another recording of a song. One the other title does not have means another recording. */
private val OTHER_TAKE = Regex("\\b(live|ao vivo|en vivo|acoustic|unplugged|remix|mix|sped up|slowed|instrumental|karaoke|cover|edit|extended|medley|version|reverb|mashup|lofi)\\b", RegexOption.IGNORE_CASE)
private val BRACKETS = Regex("[\\[(][^\\])]*[\\])]")
private fun singersOf(names: String) = names.substringBefore(" • ").removeSuffix(" - Topic").split(",", "&", " feat. ", " ft. ", " x ", " X ").map(::lyricsNormalize).filter(String::isNotBlank).toSet()
/** YouTube writes a title now in its own script, now in Latin letters; then the first song of that singer with this length is it. */
private const val SAME_LENGTH_MS = 5_000L

/** Whether [song], place [place] of a search for [video], is the song that video shows. */
internal fun songOfVideo(video: ProviderHomeCard, song: ProviderHomeCard, place: Int): Boolean {
    if (song.kind != CatalogKind.Song || song.videoId == null || song.musicVideo || song.unavailable || song.videoId == video.videoId) return false
    fun singers(card: ProviderHomeCard) = singersOf(card.subtitle) + card.singers.map { lyricsNormalize(it.name) }
    if (!(video.artistId != null && video.artistId == song.artistId) && singers(video).intersect(singers(song)).isEmpty()) return false
    fun takes(title: String) = OTHER_TAKE.findAll(title).mapTo(HashSet()) { it.value.lowercase() }
    if (takes(video.title) != takes(song.title)) return false
    fun plain(title: String) = lyricsNormalize(BRACKETS.replace(lyricsQueryTitle(title), " ").substringBefore(" | "))
    val wanted = plain(video.title); val found = plain(song.title)
    if (wanted.isNotBlank() && wanted == found) return true
    // "yung kai - blue (official music video)": many videos carry the singer before or behind the name.
    if (found.isNotBlank() && (singers(video) + singers(song)).any { wanted == it + found || wanted == found + it }) return true
    val a = video.durationMs; val b = song.durationMs
    return place == 0 && a != null && b != null && kotlin.math.abs(a - b) <= SAME_LENGTH_MS && scriptOf(video.title) != scriptOf(song.title)
}
private fun scriptOf(title: String): Character.UnicodeScript? = title.firstOrNull(Char::isLetter)?.let { Character.UnicodeScript.of(it.code) }

internal fun songSearchWords(video: ProviderHomeCard) =
    "${BRACKETS.replace(lyricsQueryTitle(video.title), " ").trim().ifBlank { video.title }.take(120)} ${video.subtitle.substringBefore(" • ").substringBefore(",").substringBefore(" & ").take(70)}".trim()

/** The card keeps the id it is known by (pins, ranks); [heard] then plays the song, with the album's cover and length. */
internal fun ProviderHomeCard.withSong(song: ProviderHomeCard) = copy(title = song.title, songId = song.videoId, musicVideo = true, artworkUrl = song.artworkUrl ?: artworkUrl,
    durationMs = song.durationMs ?: durationMs, albumId = song.albumId ?: albumId, album = song.album.ifBlank { album }, artistId = artistId ?: song.artistId)
internal fun ProviderHomeCard.asSong(songs: Map<String, ProviderHomeCard>) = if (kind != CatalogKind.Song || songId != null) this else songs[videoId]?.let(::withSong) ?: this
internal fun SongItem.asSong(songs: Map<String, ProviderHomeCard>) = if (isVideo || isEpisode || isLive) this else accountVideoId()?.let(songs::get)?.song(scope)?.copy(isVideo = false) ?: this
/** Whether the card plays a song, and not the sound of a music video. */
internal val ProviderHomeCard.playsSong get() = kind == CatalogKind.Song && videoId != null && (!musicVideo || songId != null)
/**
 * Speed dial shows songs only (a pinned card stays): one whose song was found, or that YouTube itself calls a song. A play from
 * the history ([asked]) does not say which it is, so it waits until YouTube has said so. [songs] is null where nothing is asked.
 */
internal fun List<ProviderHomeCard>.songsOnly(songs: Set<String>?, asked: Boolean) = if (songs == null) this else filter { it.kind != CatalogKind.Song || it.songId != null || (if (asked) it.videoId in songs else !it.musicVideo) }
internal fun List<EncoreMix>.withSongs(songs: Map<String, ProviderHomeCard>) = if (songs.isEmpty()) this else map { mix -> mix.copy(tracks = mix.tracks.map { it.asSong(songs) }.distinctBy { it.id }) }
internal fun ChartsData.withSongs(songs: Map<String, ProviderHomeCard>): ChartsData {
    if (songs.isEmpty()) return this
    fun List<ChartEntry>.named() = map { entry -> entry.card.asSong(songs).let { if (it === entry.card) entry else entry.copy(card = it) } }
    return copy(topSongs = topSongs.named(), trending = trending.named())
}

/** What was found, kept on this PC: for each id the song, or that there is none (asked again after a week). */
internal class SongVersions(private val file: File?, private val clock: () -> Long = System::currentTimeMillis) {
    private class Known(val song: ProviderHomeCard?, val atMs: Long, val video: Boolean)
    private val known = LinkedHashMap<String, Known>()
    private var chartCountry = ""
    private var chart: List<ProviderHomeCard> = emptyList()

    init {
        runCatching {
            if (file != null && file.isFile && file.length() < MOST_BYTES) {
                val root = Json.parseToJsonElement(file.readText()) as JsonObject
                (root["songs"] as? JsonObject)?.forEach { (id, value) -> val o = value.jsonObject; val song = o["song"]?.let(::decoded)
                    // An answer without a song that does not say whether it is a video is from an earlier build: it is asked again.
                    val video = o["video"]?.jsonPrimitive?.booleanOrNull ?: if (song != null) true else return@forEach
                    known[id] = Known(song, o["at"]?.jsonPrimitive?.longOrNull ?: 0L, video) }
                chart = (root["chart"] as? JsonArray).orEmpty().mapNotNull(::decoded); chartCountry = root["country"]?.textOrNull.orEmpty()
            }
        }
    }
    @Synchronized fun songs(): Map<String, ProviderHomeCard> = buildMap { known.forEach { (id, it) -> it.song?.let { song -> put(id, song) } } }
    /** The ids that YouTube calls songs, however long ago it was asked. */
    @Synchronized fun trueSongs(): Set<String> = known.filterValues { !it.video }.keys.toSet()
    @Synchronized fun isKnown(id: String) = known[id]?.let { it.song != null || clock() - it.atMs in 0 until ASK_AGAIN_MS } == true
    @Synchronized fun put(id: String, song: ProviderHomeCard?, video: Boolean = true) {
        known.remove(id); known[id] = Known(song, clock(), video)
        while (known.size > MOST_KEPT) known.remove(known.keys.first())
    }
    /** The songs of the last chart of [country], so that Speed dial is full at once at the next start. */
    @Synchronized fun chart(country: String): List<ProviderHomeCard> = if (country == chartCountry) chart else emptyList()
    @Synchronized fun setChart(country: String, songs: List<ProviderHomeCard>) { chartCountry = country; chart = songs.take(MOST_CHART) }
    /** With the history: the ids are of songs that were played. The chart is everyone's. */
    @Synchronized fun clear() { known.clear() }
    fun save() {
        val target = file ?: return
        val text = synchronized(this) { buildJsonObject {
            put("country", chartCountry); put("chart", JsonArray(chart.map(::encoded)))
            put("songs", JsonObject(known.mapValues { (_, it) -> buildJsonObject { put("at", it.atMs); put("video", it.video); it.song?.let { song -> put("song", encoded(song)) } } }))
        }.toString() }
        runCatching {
            target.parentFile?.mkdirs()
            val next = File(target.path + ".tmp"); next.writeText(text)
            java.nio.file.Files.move(next.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        }
    }
    private fun encoded(card: ProviderHomeCard) = JsonObject(encodeSpeedDialPins(listOf(card)).single().jsonObject + listOfNotNull(card.durationMs?.let { "duration" to JsonPrimitive(it) }))
    private fun decoded(value: JsonElement) = decodeSpeedDialPins(JsonArray(listOf(value))).singleOrNull()?.copy(durationMs = value.jsonObject["duration"]?.jsonPrimitive?.longOrNull?.takeIf { it > 0 })
    private companion object {
        const val MOST_BYTES = 4_000_000L
        const val MOST_KEPT = 2_000
        const val MOST_CHART = 100
        const val ASK_AGAIN_MS = 7L * 24 * 3600 * 1000
    }
}
