package com.musicglass.personal

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * 0.46.0: the songs of the records a page shows, asked for one record at a time, only when it is the one in front or
 * tapped. [load] is the album page's own request with its own cache, so a record opened before costs nothing.
 */
@Stable internal class RecordDetails(private val load: suspend (String) -> Result<CatalogPage>) {
    private val gate = Semaphore(2)
    private val pages = mutableStateMapOf<String, CatalogPage>()
    private val failed = mutableStateMapOf<String, String>()
    fun page(card: ProviderHomeCard): CatalogPage? = pages[card.browseId]
    fun error(card: ProviderHomeCard): String? = failed[card.browseId]
    /** The record's page, or null when it could not be had. Leaving the caller gives up waiting. */
    suspend fun want(card: ProviderHomeCard): CatalogPage? {
        val id = card.browseId ?: return null
        pages[id]?.let { return it }
        failed.remove(id)
        return gate.withPermit { load(id) }.fold(onSuccess = { pages[id] = it; it }, onFailure = { failed[id] = it.message ?: string(R.string.album_is_unavailable); null })
    }
}

/** Plays the record, or its song [at]. Asked for the record that is playing, it pauses it or goes on. */
internal suspend fun RecordDetails.play(card: ProviderHomeCard, at: Int?, playback: PlaybackGateway, onNotice: (String) -> Unit) {
    val known = page(card); val playing = playback.state.mediaId.removePrefix("yt:")
    if (at == null && known != null && known.albumTracks.any { it.videoId == playing }) { playback.toggle(); return }
    val tracks = (known ?: want(card))?.let { recordTracks(card, it) }.orEmpty()
    if (tracks.isEmpty()) onNotice(error(card) ?: string(R.string.album_is_unavailable)) else playback.playCollection(tracks, (at ?: 0).coerceIn(tracks.indices), card.title)
}

/** An album's songs with what each of them leaves to the album: its name, cover and artist. */
internal fun recordTracks(card: ProviderHomeCard, page: CatalogPage): List<ProviderTrack> = page.albumTracks.mapNotNull { it.track() }.map {
    it.copy(albumId = card.browseId, album = page.title.ifBlank { card.title }, artworkUrl = page.artworkUrl ?: it.artworkUrl ?: card.artworkUrl,
        artist = it.artist.ifBlank { page.artistName }, artistId = it.artistId ?: page.artistId) }

/** "2015 · 13 songs · 51 min"; only what is known. YouTube's own " • " becomes the app's " · ". */
internal fun recordLine(card: ProviderHomeCard, page: CatalogPage?): String =
    listOfNotNull(card.subtitle.replace(" • ", " · ").takeIf(String::isNotBlank), page?.let { collectionSummary(it.headerSongCount, it.albumTracks, true) }).joinToString(" · ")
