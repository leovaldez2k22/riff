package com.musicglass.desktop

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/**
 * Parity register, YouTubeMusicProvider / ProviderCatalogRepository albumFor and artistFor: a streamed song that came
 * without its album or artist id (some Home cards and radio rows do) has them looked up from YouTube Music's watch
 * answer before View album or View artist opens. Before this the desktop opened a local-library page for the name,
 * which is empty for a song that is not in the library.
 */
internal fun songLinksFrom(root: JsonElement, videoId: String): Pair<String?, String?> =
    parseDesktopCatalogPage(root).cards.firstOrNull { it.videoId == videoId }?.let { it.albumId to it.artistId } ?: (null to null)

internal const val ALBUM_UNAVAILABLE = "Album is unavailable"
internal const val ARTIST_UNAVAILABLE = "Artist is unavailable"

/** Actor. Opens the song's album or artist; a YouTube Music song with no id asks the provider first, as Android does. */
internal fun HostContext.openSongLink(song: SongItem, album: Boolean) {
    val known = if (album) song.albumId else song.artistId
    val videoId = song.accountVideoId()
    fun open(id: String) = handle(if (album) DesktopCommand.OpenAlbumDetail(id) else DesktopCommand.OpenArtistDetail(id))
    if (known != null || videoId == null) { open(known ?: if (album) "album:${song.album}:${song.artist}" else "artist:${song.artist}"); return }
    scope.launch(Dispatchers.IO) {
        val found = try { songLinkLookup(videoId, song.artist).let { if (album) it.first else it.second } }
            catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { null }
        enqueue {
            if (!snapshot.running) return@enqueue
            if (found != null) open(found)
            else mutableState.value = snapshot.copy(noticeSerial=snapshot.noticeSerial+1,notificationMessage = if (album) ALBUM_UNAVAILABLE else ARTIST_UNAVAILABLE)
        }
    }
}
