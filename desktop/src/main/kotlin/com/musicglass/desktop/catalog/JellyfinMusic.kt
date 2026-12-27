package com.musicglass.desktop

import com.musicglass.data.Scopes
import java.io.IOException
import java.net.URI
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A song's id in Riff: which server, and which song on it. It never looks like one of YouTube's. */
internal data class JellyfinId(val server: String, val item: String) {
    override fun toString() = "$MARK$server:$item"
    /** What the sound program is asked to open. */
    val ticket get() = "$TICKET$server:$item"
    companion object {
        const val MARK = "jf:"
        private const val TICKET = "riff-jf:"
        private val SHAPE = Regex("([A-Za-z0-9-]{1,64}):([A-Za-z0-9-]{1,64})")
        private fun read(text: String, mark: String) = if (!text.startsWith(mark)) null else SHAPE.matchEntire(text.substring(mark.length))?.let { JellyfinId(it.groupValues[1], it.groupValues[2]) }
        fun of(text: String): JellyfinId? = read(text, MARK)
        fun ofTicket(text: String): JellyfinId? = read(text, TICKET)
    }
}
/** Whether this song is on the user's own server. */
internal val SongItem.onJellyfin: Boolean get() = JellyfinId.of(id) != null

internal enum class JellyfinShelf(val type: String, val label: String) { Albums("MusicAlbum", "Albums"), Artists("MusicArtist", "Artists"), Playlists("Playlist", "Playlists"), Songs("Audio", "Songs") }
/** An album, an artist or a playlist on the server. */
internal data class JellyfinCard(val id: String, val title: String, val subtitle: String, val artwork: String?, val shelf: JellyfinShelf)
/** Part of a list. [next] is where the next part begins, or null at the end. */
internal data class JellyfinPage<T>(val items: List<T>, val next: Int?)
internal data class JellyfinFound(val songs: List<SongItem> = emptyList(), val cards: List<JellyfinCard> = emptyList()) { val empty get() = songs.isEmpty() && cards.isEmpty() }
/** Where a song's sound is, and whether the server converts it on the way. The address carries no token. */
internal data class JellyfinSound(val url: String, val converted: Boolean, val durationMs: Long)

/** What music a server has, asked as one user. Every call blocks and throws only [JellyfinException]. */
internal class JellyfinMusic(private val api: JellyfinApi, private val account: JellyfinAccount) {
    private val url = account.server.url
    private val token get() = account.token ?: throw JellyfinException(JellyfinTrouble.SignedOut)
    private fun ask(path: String, vararg query: Pair<String, String>): JsonElement? = read(api.call(url, path, token = token, query = listOf("userId" to account.userId) + query))
    private fun read(text: String) = runCatching { Json.parseToJsonElement(text) }.getOrElse { throw JellyfinException(JellyfinTrouble.Failed, it) }

    fun cards(shelf: JellyfinShelf, from: Int = 0, limit: Int = PAGE): JellyfinPage<JellyfinCard> {
        val part = arrayOf("startIndex" to "$from", "limit" to "$limit", "sortBy" to "SortName", "enableUserData" to "false")
        val all = if (shelf == JellyfinShelf.Artists) ask("/Artists/AlbumArtists", *part) else ask("/Items", *part, "recursive" to "true", "includeItemTypes" to shelf.type)
        // A playlist of films has nothing to play here.
        val list = all.at("Items").all
        return JellyfinPage(list.filter { shelf != JellyfinShelf.Playlists || it.at("MediaType").said.let { kind -> kind == null || kind == "Audio" } }.mapNotNull { card(it, shelf) }, next(all, from, list.size))
    }
    fun songs(from: Int = 0, limit: Int = PAGE): JellyfinPage<SongItem> {
        val all = ask("/Items", "startIndex" to "$from", "limit" to "$limit", "recursive" to "true", "includeItemTypes" to "Audio", "sortBy" to "SortName", "enableUserData" to "false")
        return JellyfinPage(tracks(all), next(all, from, all.at("Items").all.size))
    }
    fun albumsOf(artist: String): List<JellyfinCard> = ask("/Items", "recursive" to "true", "includeItemTypes" to "MusicAlbum", "albumArtistIds" to artist, "sortBy" to "ProductionYear,SortName", "sortOrder" to "Descending,Ascending", "limit" to "$MOST").at("Items").all.mapNotNull { card(it, JellyfinShelf.Albums) }
    /** The songs of an album or a playlist, in its own order; those of an artist album by album. */
    fun songsIn(card: String, shelf: JellyfinShelf): List<SongItem> = tracks(when (shelf) {
        JellyfinShelf.Playlists -> ask("/Playlists/$card/Items", "limit" to "$MOST")
        JellyfinShelf.Artists -> ask("/Items", "recursive" to "true", "includeItemTypes" to "Audio", "albumArtistIds" to card, "sortBy" to "Album,ParentIndexNumber,IndexNumber,SortName", "limit" to "$MOST")
        else -> ask("/Items", "parentId" to card, "recursive" to "true", "includeItemTypes" to "Audio", "sortBy" to "ParentIndexNumber,IndexNumber,SortName", "limit" to "$MOST")
    })
    /** The album a song is on, or the artist it is by. */
    fun homeOf(item: String, album: Boolean): JellyfinCard? {
        val song = ask("/Items", "ids" to item).at("Items").all.firstOrNull() ?: return null
        val of = if (album) null else song.at("AlbumArtists").all.firstOrNull() ?: song.at("ArtistItems").all.firstOrNull() ?: return null
        val id = (if (album) song.at("AlbumId") else of.at("Id")).said?.takeIf(JellyfinApi.ID::matches) ?: return null
        val title = (if (album) song.at("Album") else of.at("Name")).said?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return JellyfinCard(id, title.take(180), if (album) song.at("AlbumArtist").said.orEmpty().take(180) else "", if (album) art(id, song.at("AlbumPrimaryImageTag").said) else null, if (album) JellyfinShelf.Albums else JellyfinShelf.Artists)
    }
    /** What of the server's music [words] name. */
    fun find(words: String): JellyfinFound {
        val songs = tracks(ask("/Items", "recursive" to "true", "searchTerm" to words, "includeItemTypes" to "Audio", "limit" to "$FOUND", "enableUserData" to "false"))
        val cards = ask("/Items", "recursive" to "true", "searchTerm" to words, "includeItemTypes" to "MusicArtist,MusicAlbum,Playlist", "limit" to "$FOUND", "enableUserData" to "false").at("Items").all
        return JellyfinFound(songs, cards.mapNotNull { one -> JellyfinShelf.entries.firstOrNull { it.type == one.at("Type").said }?.let { card(one, it) } })
    }
    /** The lyrics the server has of a song, with their times where it has them, or null. */
    fun lyrics(item: String, durationMs: Long): LyricsDocument? = jellyfinLyrics(ask("/Audio/$item/Lyrics"), durationMs)
    /** Asks how [item] can be played here: the file as it is, or converted when Riff has no decoder for it. */
    fun sound(item: String): JellyfinSound {
        val source = read(api.call(url, "/Items/$item/PlaybackInfo", CAN_PLAY, token, listOf("userId" to account.userId))).at("MediaSources").all.firstOrNull()
        val id = source.at("Id").said?.takeIf(JellyfinApi.ID::matches) ?: throw JellyfinException(JellyfinTrouble.Failed)
        val whole = source.at("SupportsDirectPlay").said == "true"; val long = source.at("RunTimeTicks").said?.toLongOrNull()?.div(TICKS_A_MS)?.coerceAtLeast(0) ?: 0L
        return JellyfinSound(if (whole) "$url/Audio/$item/stream?static=true&mediaSourceId=$id" else "$url/Audio/$item/stream.mp3?audioCodec=mp3&audioBitRate=320000&mediaSourceId=$id", !whole, long)
    }
    /** Tells the server of a song that plays, for its own "recently played" and its figures. */
    fun tell(path: String, body: JsonObject) { api.call(url, path, body, token) }
    val header get() = api.device.header(token)

    private fun next(all: JsonElement?, from: Int, got: Int) = (from + got).takeIf { got > 0 && it < (all.at("TotalRecordCount").said?.toIntOrNull() ?: 0) }
    private fun tracks(all: JsonElement?): List<SongItem> = all.at("Items").all.mapNotNull(::track)
    private fun card(item: JsonElement?, shelf: JellyfinShelf): JellyfinCard? {
        val id = item.at("Id").said?.takeIf(JellyfinApi.ID::matches) ?: return null; val title = item.at("Name").said?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val under = if (shelf == JellyfinShelf.Albums) listOfNotNull(item.at("AlbumArtist").said, item.at("ProductionYear").said).joinToString(" \u00b7 ") else ""
        return JellyfinCard(id, title.take(180), under.take(180), art(id, item.at("ImageTags").at("Primary").said), shelf)
    }
    private fun track(item: JsonElement?): SongItem? {
        if (item.at("Type").said != "Audio") return null
        val id = item.at("Id").said?.takeIf(JellyfinApi.ID::matches) ?: return null; val album = item.at("AlbumId").said?.takeIf(JellyfinApi.ID::matches)
        val artist = item.at("Artists").all.mapNotNull { it.said }.joinToString(", ").ifEmpty { item.at("AlbumArtist").said.orEmpty() }
        val own = art(id, item.at("ImageTags").at("Primary").said) ?: album?.let { art(it, item.at("AlbumPrimaryImageTag").said) }
        return EmptyDesktopTrack.copy(id = JellyfinId(account.key, id).toString(), title = item.at("Name").said.orEmpty().take(180), artist = artist.take(180), album = item.at("Album").said.orEmpty().take(180),
            durationMs = item.at("RunTimeTicks").said?.toLongOrNull()?.div(TICKS_A_MS)?.coerceAtLeast(0) ?: 0L, scope = Scopes.GUEST, artworkUrl = own, trackNumber = item.at("IndexNumber").said?.toIntOrNull()?.takeIf { it in 1..1_000_000 })
    }
    /** A picture's address. Jellyfin gives pictures to anyone who knows it, so it carries no token. */
    private fun art(id: String, tag: String?) = tag?.takeIf(JellyfinApi.ID::matches)?.let { "$url/Items/$id/Images/Primary?maxWidth=$ART&quality=90&tag=$it" }

    companion object {
        const val PAGE = 100; const val MOST = 2_000; private const val FOUND = 24; const val TICKS_A_MS = 10_000L; private const val ART = 720
        /** What Riff's own FFmpeg opens (scripts/desktop/build-ffmpeg-audio-only.sh). */
        private val CAN_PLAY = Json.parseToJsonElement("""{"DeviceProfile":{"MaxStreamingBitrate":140000000,"MusicStreamingTranscodingBitrate":320000,"DirectPlayProfiles":[{"Type":"Audio","Container":"mp3,flac,aac,m4a,m4b,mp4,ogg,oga,opus,webm,webma,wav,mka,aiff,aif,wv,ape,tta","AudioCodec":"mp3,flac,aac,alac,vorbis,opus,wavpack,ape,tta,pcm_s16le,pcm_s24le,pcm_s16be,pcm_s24be"}],"TranscodingProfiles":[{"Type":"Audio","Container":"mp3","AudioCodec":"mp3","Protocol":"http","Context":"Streaming","MaxAudioChannels":"2"}],"CodecProfiles":[],"SubtitleProfiles":[]}}""") as JsonObject
    }
}

/** Lyrics as a server writes them. */
internal fun jellyfinLyrics(all: JsonElement?, durationMs: Long): LyricsDocument? {
    val lines = all.at("Lyrics").all.map { it.at("Text").said.orEmpty() to it.at("Start").said?.toLongOrNull()?.div(JellyfinMusic.TICKS_A_MS) }.filter { it.first.isNotBlank() }; if (lines.isEmpty()) return null
    val timed = lines.all { it.second != null }; val sorted = if (timed) lines.sortedBy { it.second } else lines
    return LyricsDocument("Jellyfin", "", sorted.mapIndexed { at, (text, start) -> if (!timed) LyricLine(-1, -1, text.trim()) else LyricLine(start!!, sorted.getOrNull(at + 1)?.second ?: maxOf(durationMs, start + 1), text.trim()) })
}

/**
 * Opens a server's song for the decoder: read in pieces as it is, or taken as it comes while the server converts it. The
 * sign-in is in the header, and nothing is kept on this PC once the song is done.
 */
internal fun openJellyfin(id: JellyfinId, servers: JellyfinServers, directory: java.io.File): CachedByteSource {
    val account = servers.state.value.all.firstOrNull { it.key == id.server } ?: throw JellyfinException(JellyfinTrouble.SignedOut)
    val music = JellyfinMusic(servers.api(), account); val sound = music.sound(id.item); val headers = mapOf("Authorization" to music.header)
    return if (sound.converted) GrowingMediaByteSource(directory, sound.durationMs, comingBytes(URI(sound.url), headers))
        else HttpRangeByteSource(URI(sound.url), headers, directory, sound.durationMs, client = JellyfinApi.plain, loadWholeSong = true)
}
private fun comingBytes(at: URI, headers: Map<String, String>): Flow<ByteArray> = flow {
    val request = HttpRequest.newBuilder(at).timeout(Duration.ofSeconds(30)).apply { headers.forEach { (k, v) -> header(k, v) } }.GET().build()
    val answer = runInterruptible { JellyfinApi.plain.send(request, HttpResponse.BodyHandlers.ofInputStream()) }
    answer.body().use { stream ->
        if (answer.statusCode() != 200) throw IOException("The server answered ${answer.statusCode()}")
        val room = ByteArray(32 * 1024)
        while (true) { val n = runInterruptible { stream.read(room) }; if (n < 0) break; if (n > 0) emit(room.copyOf(n)) }
    }
}.flowOn(Dispatchers.IO)
