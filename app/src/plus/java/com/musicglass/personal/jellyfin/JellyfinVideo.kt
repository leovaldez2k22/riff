package com.musicglass.personal.jellyfin

import android.media.MediaCodecList
import com.musicglass.personal.keep.KeepFile
import com.musicglass.personal.keep.KeepPlan
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.keep.KeptWords
import com.musicglass.personal.watch.VideoPart
import com.musicglass.personal.watch.get
import com.musicglass.personal.watch.list
import com.musicglass.personal.watch.string
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

internal enum class JellyfinKind(val type: String) { Film("Movie"), Series("Series"), Episode("Episode"), /** A recording or a video of one's own. */ Video("Video") }
/** A film, a series or an episode on the server. [id] carries the server's mark, as a song's does. */
internal data class JellyfinFilm(val id: String, val kind: JellyfinKind, val title: String, val year: String = "", val seconds: Int = 0, val overview: String = "", val rating: String = "", val score: String = "",
    val genres: String = "", val series: String = "", val seriesId: String? = null, val season: Int? = null, val episode: Int? = null, val placeMs: Long = 0, val seen: Boolean = false) {
    /** How much of it was watched, 0 to 100. */
    val part get() = if (seen) 100 else if (seconds > 0) (placeMs / 10 / seconds).toInt().coerceIn(0, 100) else 0
}
internal data class JellyfinSeason(val id: String, val name: String)

/** The films and series of a server. Every call blocks and throws only [JellyfinException]. */
internal class JellyfinVideos(api: JellyfinApi, account: JellyfinAccount) : JellyfinAsk(api, account) {
    fun resume(): List<JellyfinFilm> = films(ask("/UserItems/Resume", "mediaTypes" to "Video", "limit" to "$SHELF", MORE))
    fun nextUp(): List<JellyfinFilm> = films(ask("/Shows/NextUp", "limit" to "$SHELF", MORE))
    /** What was added last, or everything by name. */
    fun all(kind: JellyfinKind, from: Int = 0, limit: Int = JellyfinMusic.PAGE, newest: Boolean = false): JellyfinPage<JellyfinFilm> {
        val sort = if (newest) arrayOf("sortBy" to "DateCreated,SortName", "sortOrder" to "Descending,Ascending") else arrayOf("sortBy" to "SortName")
        val all = ask("/Items", "recursive" to "true", "includeItemTypes" to kind.type, "startIndex" to "$from", "limit" to "$limit", MORE, *sort)
        return films(all).let { JellyfinPage(it, total(all, it.size)) }
    }
    fun find(words: String): List<JellyfinFilm> = films(ask("/Items", "recursive" to "true", "searchTerm" to words, "includeItemTypes" to JellyfinKind.entries.joinToString(",") { it.type }, "limit" to "$FOUND", MORE))
    /** The intro, the credits and the like, where the server knows them. */
    fun parts(item: String): List<VideoPart> = ask("/MediaSegments/$item")["Items"].list.mapNotNull { part ->
        fun at(name: String) = part[name].string?.toLongOrNull()?.div(JellyfinMusic.TICKS_A_MS) ?: 0
        VideoPart(part["Id"].string ?: return@mapNotNull null, partKind(part["Type"].string) ?: return@mapNotNull null, at("StartTicks"), at("EndTicks")).takeIf { it.endMs > it.startMs } }
    fun one(item: String): JellyfinFilm = film(ask("/Items/$item")) ?: throw JellyfinException(JellyfinTrouble.Failed)
    fun seasons(series: String): List<JellyfinSeason> = ask("/Shows/$series/Seasons")["Items"].list.mapNotNull { JellyfinSeason(it["Id"].string?.takeIf(ID::matches) ?: return@mapNotNull null, it["Name"].string.orEmpty().take(80)) }
    fun episodes(series: String, season: String? = null): List<JellyfinFilm> = films(ask("/Shows/$series/Episodes", MORE, "limit" to "${JellyfinMusic.MOST}", *(if (season == null) emptyArray() else arrayOf("seasonId" to season))))

    /** Where the picture and sound of [item] are: the file as it is, or converted by the server when [profile] says this phone cannot play it. */
    fun stream(item: String, profile: JsonObject): JellyfinStream { val all = playing(item, profile); val source = all["MediaSources"].list.firstOrNull() ?: throw JellyfinException(JellyfinTrouble.Failed); return stream(item, source).copy(session = JellyfinSession(all["PlaySessionId"].string, source["Id"].string)) }
    private fun stream(item: String, source: JsonElement?): JellyfinStream {
        val id = source["Id"].string?.takeIf(ID::matches) ?: throw JellyfinException(JellyfinTrouble.Failed)
        val words = source["MediaStreams"].list.filter { it["Type"].string == "Subtitle" && it["DeliveryMethod"].string == "External" }.mapNotNull { sub ->
            val at = sub["DeliveryUrl"].string?.takeIf { it.startsWith("/") } ?: return@mapNotNull null
            JellyfinWords(url + withoutToken(at), sub["Language"].string, sub["DisplayTitle"].string.orEmpty().take(80), sub["IsDefault"].string == "true") }
        if (source["SupportsDirectPlay"].string == "true") return JellyfinStream("$url/Videos/$item/stream?static=true&mediaSourceId=$id", false, words)
        val made = source["TranscodingUrl"].string?.takeIf { it.startsWith("/") } ?: throw JellyfinException(JellyfinTrouble.Failed)
        return JellyfinStream(url + withoutToken(made), true, words)
    }
    /** The files of [item] to keep on the phone: its own, or a converted one when [profile] says the phone cannot play that, with its pictures and subtitles. */
    fun keep(item: String, profile: JsonObject, headers: Map<String, String>): KeepPlan { val source = sourceOf(item, profile); val id = source["Id"].string?.takeIf(ID::matches) ?: throw JellyfinException(JellyfinTrouble.Failed); val film = stream(item, source)
        val media = if (!film.converted) KeepFile(KeepStore.MEDIA, "$url/Items/$item/Download") else KeepFile(KeepStore.MEDIA, "$url/Videos/$item/stream.ts?videoCodec=h264&audioCodec=aac&audioBitRate=192000&videoBitRate=8000000&mediaSourceId=$id", whole = false)
        val words = film.words.mapIndexed { at, one -> KeptWords("words-$at.vtt", one.language, one.name, one.first) to one.url }; val pictures = "$url/Items/$item/Images"
        return KeepPlan(listOf(media, KeepFile(KeepStore.PICTURE, "$pictures/Primary?maxWidth=720&quality=90", needed = false), KeepFile(KeepStore.WIDE, "$pictures/Backdrop/0?maxWidth=1280&quality=90", needed = false)) + words.map { (one, at) -> KeepFile(one.file, at, needed = false, whole = false) }, headers, words.map { it.first }) }
    private fun films(all: JsonElement?) = all["Items"].list.mapNotNull(::film)
    private fun film(item: JsonElement?): JellyfinFilm? {
        val kind = JellyfinKind.entries.firstOrNull { it.type == item["Type"].string } ?: return null
        val id = item["Id"].string?.takeIf(ID::matches) ?: return null; val title = item["Name"].string?.trim()?.takeIf { it.isNotEmpty() } ?: return null; val user = item["UserData"]
        return JellyfinFilm(mark(id), kind, title.take(180), item["ProductionYear"].string.orEmpty(), item["RunTimeTicks"].string?.toLongOrNull()?.div(JellyfinMusic.TICKS_A_MS * 1000)?.coerceIn(0, Int.MAX_VALUE.toLong())?.toInt() ?: 0,
            item["Overview"].string.orEmpty().take(4_000), item["OfficialRating"].string.orEmpty().take(20), item["CommunityRating"].string?.toFloatOrNull()?.let { "%.1f".format(it) }.orEmpty(), item["Genres"].list.mapNotNull { it.string }.take(4).joinToString(", "),
            item["SeriesName"].string.orEmpty().take(180), item["SeriesId"].string?.takeIf(ID::matches), item["ParentIndexNumber"].string?.toIntOrNull(), item["IndexNumber"].string?.toIntOrNull(),
            user["PlaybackPositionTicks"].string?.toLongOrNull()?.div(JellyfinMusic.TICKS_A_MS) ?: 0, user["Played"].string == "true")
    }
    private companion object { const val SHELF = 20; const val FOUND = 30; val MORE = "fields" to "Overview,Genres" }
}

internal data class JellyfinWords(val url: String, val language: String?, val name: String, val first: Boolean)
/** What plays a film, whether the server converts it, and the subtitles that come apart from it. No address carries the token. */
internal data class JellyfinStream(val url: String, val converted: Boolean, val words: List<JellyfinWords>, val session: JellyfinSession = JellyfinSession())
/** What the server calls this playing: named when it ends, so that a tuner or a conversion ends with it. */
internal data class JellyfinSession(val play: String? = null, val source: String? = null, val live: String? = null)

/** What this phone can decode, as the server wants to hear it. Whatever is missing here, the server converts to H.264 and AAC. */
internal fun jellyfinProfile(live: Boolean = false, has: (String) -> Boolean = ::decodes): JsonObject {
    val video = listOf("h264" to "video/avc", "hevc" to "video/hevc", "vp8" to "video/x-vnd.on2.vp8", "vp9" to "video/x-vnd.on2.vp9", "av1" to "video/av01", "mpeg4" to "video/mp4v-es").filter { it.first == "h264" || has(it.second) }.joinToString(",") { it.first }
    val sound = listOf("aac" to "", "mp3" to "", "opus" to "", "vorbis" to "", "flac" to "", "ac3" to "audio/ac3", "eac3" to "audio/eac3", "dts" to "audio/vnd.dts", "truehd" to "audio/true-hd").filter { it.second.isEmpty() || has(it.second) }.joinToString(",") { it.first }
    return buildJsonObject { putJsonObject("DeviceProfile") {
        put("MaxStreamingBitrate", 140_000_000)
        putJsonArray("DirectPlayProfiles") { addJsonObject { put("Type", "Video"); put("Container", "mp4,m4v,mov,mkv,webm,ts,mpegts"); put("VideoCodec", video); put("AudioCodec", sound) } }
        // A server sends live TV in pieces of TS only: asked for MP4 it never answers.
        putJsonArray("TranscodingProfiles") { addJsonObject { put("Type", "Video"); put("Container", if (live) "ts" else "mp4"); put("VideoCodec", "h264"); put("AudioCodec", "aac"); put("Protocol", "hls"); put("Context", "Streaming"); put("MaxAudioChannels", "2") } }
        put("CodecProfiles", buildJsonArray { })
        putJsonArray("SubtitleProfiles") { listOf("srt", "subrip", "ass", "ssa", "vtt", "webvtt", "pgssub").forEach { format -> addJsonObject { put("Format", format); put("Method", "Embed") } }; addJsonObject { put("Format", "vtt"); put("Method", "External") } }
    } }
}
private val decoders: Set<String> by lazy { runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filterNot { it.isEncoder }.flatMapTo(HashSet()) { it.supportedTypes.map(String::lowercase) } }.getOrDefault(HashSet()) }
private fun decodes(type: String) = type in decoders
