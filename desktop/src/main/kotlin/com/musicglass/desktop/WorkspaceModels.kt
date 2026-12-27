package com.musicglass.desktop

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** A Living Glow palette: the two bands and an optional accent, all low-luminance. */
internal data class AmbientPalette(val top: Color, val middle: Color, val accent: Color = top)

/** The five rail destinations whose tab or Search button lights for itself and any deeper page opened from it (§6). */
internal enum class RailSection { Home, Podcasts, Radio, Library, Search }

/** Route for main workspace navigation. */
internal enum class WorkspaceRoute(val label: String) {
    Home("Home"),
    Discover("Discover"),
    Search("Search"),
    Library("Library"),
    ImportPlaylist("Import playlist"),
    Downloads("Downloads"),
    Jellyfin("Jellyfin"),
    Diagnostics("Diagnostics"),
    Podcasts("Podcasts"),
    Radio("Radio"),
    AlbumDetail("Album"),
    ArtistDetail("Artist"),
    PlaylistDetail("Playlist"),
    FocusedPlayer("Now Playing"),
    Settings("Settings"),
    Account("Account"),
    SignIn("Sign in"),
    Encore("Encore"),
    Charts("Charts"),
    ThisPc("On this PC"),
    History("History"),
    Browse("Mood"),
    SeeAll("See all"),
    WifiSync("Wi-Fi sync"),
    VideoPlayer("Video")
}

/** Stable queue entry identity supporting duplicate tracks and deterministic reorder operations. */
internal data class QueueEntry(
    val queueId: String = java.util.UUID.randomUUID().toString(),
    val song: SongItem,
    /** True when radio continuation appended it (owner, 13 Nov); the user's own picks are false. */
    val automatic: Boolean = false
)

/** Album container model. */
internal data class AlbumItem(
    val id: String,
    val title: String,
    val artist: String,
    val year: Int,
    val dominantColor: Color,
    val tracks: List<SongItem>
)

/** Artist container model. */
internal data class ArtistItem(
    val id: String,
    val name: String,
    val monthlyListeners: String,
    val dominantColor: Color,
    val topTracks: List<SongItem>,
    val albums: List<String>
)

/** Playlist container model. */
internal data class PlaylistItem(
    val id: String,
    val name: String,
    val description: String,
    val dominantColor: Color,
    val tracks: List<SongItem>,
    val entryIds:List<String> = emptyList(),
    val trackCount:Long=tracks.size.toLong(),
    val scope:String="local",
    val storageId:String=id
)

/** Podcast show model. */
internal data class PodcastItem(
    val id: String,
    val title: String,
    val publisher: String,
    val description: String,
    val episodeCount: Int,
    val dominantColor: Color
)

/** Radio station model. */
internal data class RadioStationItem(
    val id: String,
    val name: String,
    val genre: String,
    val dominantColor: Color,
    val seedTrack: SongItem
)

/** Open tab in the right-hand Inspector pane. */
internal enum class InspectorTab {
    None,
    Queue,
    Lyrics,
    Background
}

/** Top-level desktop window display mode. */
internal enum class WindowMode {
    Main,
    MiniCompact,
    MiniExpanded
}

/** Repeat modes for playback. */
internal enum class RepeatMode {
    Off,
    All,
    One
}

/**
 * Immutable display metadata; source identity is separate from queue occurrence identity.
 *
 * [Immutable] plus content-based [equals]/[hashCode] lets Compose skip a screen when a copy of the same song arrives
 * with a fresh `IntArray` deck mesh but identical pixels (UI-08). [deckMesh] is treated as read-only, which every
 * producer in the app honours (`copy(deckMesh = ...)` only).
 */
@Immutable
internal data class SongItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val dominantColor: Color,
    val deckMesh: IntArray,
    val lyrics: List<LyricLine>,
    val scope: String = "local",
    val sourcePath: String? = null,
    val artworkKey: String? = null,
    val albumId: String? = null,
    val artistId: String? = null,
    val available: Boolean = true,
    val artworkUrl:String?=null,
    val isEpisode:Boolean=false,
    val isLive:Boolean=false,
    val isVideo:Boolean=false,
    val trackNumber:Int?=null,
    /** Every singer YouTube names, when there are several; [artist] stays the first, so counts and lookups do not change. */
    val singers:List<Singer> = emptyList(),
    val explicit:Boolean=false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SongItem) return false
        return id == other.id && title == other.title && artist == other.artist && album == other.album && durationMs == other.durationMs && dominantColor == other.dominantColor && deckMesh.contentEquals(other.deckMesh) && lyrics == other.lyrics && scope == other.scope && sourcePath == other.sourcePath && artworkKey == other.artworkKey && albumId == other.albumId && artistId == other.artistId && available == other.available && artworkUrl == other.artworkUrl && isEpisode==other.isEpisode && isLive==other.isLive && isVideo==other.isVideo && trackNumber==other.trackNumber && singers==other.singers && explicit==other.explicit
    }
    val playbackSource: String get() = sourcePath ?: id
    /** Cached once: [deckMesh] is compared by pixels, never by array identity. */
    private val deckMeshHash: Int = deckMesh.contentHashCode()
    private val contentHash: Int = run {
        var result = id.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + artist.hashCode()
        result = 31 * result + album.hashCode()
        result = 31 * result + durationMs.hashCode()
        result = 31 * result + dominantColor.hashCode()
        result = 31 * result + deckMeshHash
        result = 31 * result + lyrics.hashCode()
        result = 31 * result + scope.hashCode()
        result = 31 * result + (sourcePath?.hashCode() ?: 0)
        result = 31 * result + (artworkKey?.hashCode() ?: 0)
        result = 31 * result + (albumId?.hashCode() ?: 0)
        result = 31 * result + (artistId?.hashCode() ?: 0)
        result = 31 * result + available.hashCode()
        result = 31 * result + (artworkUrl?.hashCode() ?: 0)
        result = 31 * result + isEpisode.hashCode()
        result = 31 * result + isLive.hashCode()
        result = 31 * result + isVideo.hashCode()
        result = 31 * result + (trackNumber ?: 0)
        result
    }
    override fun hashCode(): Int = contentHash
}

/** 2:13, or 1:43:39 from an hour up, as the phone's playerClock (owner, 27 November 2026: "615:51" read wrongly). */
internal fun formatDuration(ms: Long): String {
    val totalSeconds = ms.coerceAtLeast(0L) / 1000L
    val hours = totalSeconds / 3600
    fun two(n: Long) = n.toString().padStart(2, '0')
    return if (hours > 0) "$hours:${two(totalSeconds % 3600 / 60)}:${two(totalSeconds % 60)}" else "${totalSeconds / 60}:${two(totalSeconds % 60)}"
}


internal fun playlistPresentationId(scope:String,id:String)=if(scope=="local")id else "owner/$scope/$id"
