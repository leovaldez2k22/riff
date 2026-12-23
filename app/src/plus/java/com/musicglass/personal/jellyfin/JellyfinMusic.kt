package com.musicglass.personal.jellyfin

import com.musicglass.personal.ProviderTrack
import com.musicglass.personal.watch.get
import com.musicglass.personal.watch.list
import com.musicglass.personal.watch.string
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A song's id in Riff: which server, and which song on it. It never looks like one of YouTube's. */
internal data class JellyfinId(val server: String, val item: String) {
    override fun toString() = "$MARK$server:$item"
    companion object {
        const val MARK = "jf:"
        private val SHAPE = Regex("jf:([A-Za-z0-9-]{1,64}):([A-Za-z0-9-]{1,64})")
        fun of(text: String): JellyfinId? = SHAPE.matchEntire(text)?.let { JellyfinId(it.groupValues[1], it.groupValues[2]) }
    }
}

internal enum class JellyfinShelf(val type: String) { Albums("MusicAlbum"), Artists("MusicArtist"), Playlists("Playlist"), Songs("Audio") }
/** An album, an artist or a playlist on the server. */
internal data class JellyfinCard(val id: String, val title: String, val subtitle: String, val artwork: String?, val shelf: JellyfinShelf)
/** Part of a list, and how many there are in all. */
internal data class JellyfinPage<T>(val items: List<T>, val total: Int)

/** What music a server has. Every call blocks and throws only [JellyfinException]. */
internal class JellyfinMusic(private val api: JellyfinApi, private val account: JellyfinAccount) {
    private val url = account.server.url
    private fun ask(path: String, vararg query: Pair<String, String>): JsonElement? {
        val token = account.token ?: throw JellyfinException(JellyfinTrouble.Refused)
        val text = api.call(url, path, token = token, query = listOf("userId" to account.userId) + query)
        return runCatching { Json.parseToJsonElement(text) }.getOrElse { throw JellyfinException(JellyfinTrouble.Failed, it) }
    }
    private fun total(all: JsonElement?, got: Int) = all["TotalRecordCount"].string?.toIntOrNull()?.coerceAtLeast(got) ?: got

    fun cards(shelf: JellyfinShelf, from: Int = 0, limit: Int = PAGE): JellyfinPage<JellyfinCard> {
        val part = arrayOf("startIndex" to "$from", "limit" to "$limit", "sortBy" to "SortName", "enableUserData" to "false")
        val all = if (shelf == JellyfinShelf.Artists) ask("/Artists/AlbumArtists", *part) else ask("/Items", *part, "recursive" to "true", "includeItemTypes" to shelf.type)
        // A playlist of films has nothing to play here.
        val list = all["Items"].list.filter { shelf != JellyfinShelf.Playlists || it["MediaType"].string.let { kind -> kind == null || kind == "Audio" } }.mapNotNull { card(it, shelf) }
        return JellyfinPage(list, total(all, list.size))
    }
    fun songs(from: Int = 0, limit: Int = PAGE): JellyfinPage<ProviderTrack> = tracks(ask("/Items", "startIndex" to "$from", "limit" to "$limit", "recursive" to "true", "includeItemTypes" to "Audio", "sortBy" to "SortName", "enableUserData" to "false"))
    fun albumsOf(artist: String): List<JellyfinCard> = ask("/Items", "recursive" to "true", "includeItemTypes" to "MusicAlbum", "albumArtistIds" to artist, "sortBy" to "ProductionYear,SortName", "sortOrder" to "Descending,Ascending", "limit" to "$MOST")["Items"].list.mapNotNull { card(it, JellyfinShelf.Albums) }
    /** The songs of an album or a playlist, in its own order. */
    fun songsIn(card: String, shelf: JellyfinShelf): List<ProviderTrack> = when (shelf) {
        JellyfinShelf.Playlists -> tracks(ask("/Playlists/$card/Items", "limit" to "$MOST")).items
        JellyfinShelf.Artists -> tracks(ask("/Items", "recursive" to "true", "includeItemTypes" to "Audio", "albumArtistIds" to card, "sortBy" to "Album,ParentIndexNumber,IndexNumber,SortName", "limit" to "$MOST")).items
        else -> tracks(ask("/Items", "parentId" to card, "recursive" to "true", "includeItemTypes" to "Audio", "sortBy" to "ParentIndexNumber,IndexNumber,SortName", "limit" to "$MOST")).items
    }
    /** Asks how [item] can be played here: the file as it is, or converted when the phone has no decoder for it. */
    fun sound(item: String): JellyfinSound {
        val token = account.token ?: throw JellyfinException(JellyfinTrouble.Refused)
        val text = api.call(url, "/Items/$item/PlaybackInfo", CAN_PLAY, token, listOf("userId" to account.userId))
        val source = runCatching { Json.parseToJsonElement(text) }.getOrNull()["MediaSources"].list.firstOrNull() ?: throw JellyfinException(JellyfinTrouble.Failed)
        val id = source["Id"].string?.takeIf(ID::matches) ?: throw JellyfinException(JellyfinTrouble.Failed)
        if (source["SupportsDirectPlay"].string == "true") return JellyfinSound("$url/Audio/$item/stream?static=true&mediaSourceId=$id", false)
        val made = source["TranscodingUrl"].string?.takeIf { it.startsWith("/") } ?: throw JellyfinException(JellyfinTrouble.Failed)
        return JellyfinSound(url + withoutToken(made), true)
    }
    private fun tracks(all: JsonElement?) = all["Items"].list.mapNotNull(::track).let { JellyfinPage(it, total(all, it.size)) }

    private fun card(item: JsonElement?, shelf: JellyfinShelf): JellyfinCard? {
        val id = item["Id"].string?.takeIf(ID::matches) ?: return null; val title = item["Name"].string?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val under = if (shelf == JellyfinShelf.Albums) listOfNotNull(item["AlbumArtist"].string, item["ProductionYear"].string).joinToString(" · ") else ""
        return JellyfinCard(id, title.take(180), under.take(180), art(id, item["ImageTags"]["Primary"].string), shelf)
    }
    private fun track(item: JsonElement?): ProviderTrack? {
        if (item["Type"].string != "Audio") return null
        val id = item["Id"].string?.takeIf(ID::matches) ?: return null; val album = item["AlbumId"].string?.takeIf(ID::matches)
        val artist = item["Artists"].list.mapNotNull { it.string }.joinToString(", ").ifEmpty { item["AlbumArtist"].string.orEmpty() }
        val own = art(id, item["ImageTags"]["Primary"].string) ?: album?.let { art(it, item["AlbumPrimaryImageTag"].string) }
        return ProviderTrack(JellyfinId(account.key, id).toString(), item["Name"].string.orEmpty().take(180), artist.take(180), own, album = item["Album"].string.orEmpty().take(180), durationMs = item["RunTimeTicks"].string?.toLongOrNull()?.div(TICKS_A_MS)?.takeIf { it > 0 })
    }
    /** A picture's address. Jellyfin gives pictures to anyone who knows it, so it carries no token. */
    private fun art(id: String, tag: String?) = tag?.takeIf(ID::matches)?.let { "$url/Items/$id/Images/Primary?maxWidth=$ART&quality=90&tag=$it" }

    companion object { const val PAGE = 100; const val MOST = 2_000; const val TICKS_A_MS = 10_000L; private const val ART = 720; private val ID = Regex("[A-Za-z0-9-]{1,64}")
        private val CAN_PLAY = Json.parseToJsonElement("""{"DeviceProfile":{"MaxStreamingBitrate":140000000,"MusicStreamingTranscodingBitrate":320000,"DirectPlayProfiles":[{"Type":"Audio","Container":"mp3,flac,aac,m4a,m4b,mp4,ogg,oga,opus,webm,webma,wav,mka","AudioCodec":"mp3,flac,aac,vorbis,opus,pcm_s16le,pcm_s24le"}],"TranscodingProfiles":[{"Type":"Audio","Container":"mp4","AudioCodec":"aac","Protocol":"hls","Context":"Streaming","MaxAudioChannels":"2"}],"CodecProfiles":[],"SubtitleProfiles":[]}}""") as JsonObject
    }
}

/** [address] without the token servers put into the ones they make up. It goes in the header instead. */
internal fun withoutToken(address: String) = address.replace(Regex("(?i)([?&])(?:api_?key)=[^&]*&?"), "$1").trimEnd('&', '?')

/** Where a song's sound is, and whether the server converts it on the way. The address carries no token. */
internal data class JellyfinSound(val url: String, val converted: Boolean)
