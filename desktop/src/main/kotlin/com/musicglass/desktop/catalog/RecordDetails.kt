package com.musicglass.desktop

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger

/** The most album fetches `RecordDetails` runs at once; a record shelf asks for several rows as it scrolls past. */
internal const val MAX_CONCURRENT_RECORD_FETCHES = 2

/**
 * 0.50.0 Phase 2.3 (T4.3), ported from `app/src/main/java/com/musicglass/personal/RecordDetails.kt`: the songs of the
 * records a page shows, asked for one record at a time, only when it is the one in front or tapped. [load] is the album
 * page's own request with its own cache, so a record opened before costs nothing.
 *
 * At most [MAX_CONCURRENT_RECORD_FETCHES] loaders run at once, [maxPages] records are kept, and leaving the caller (a fast
 * browse) cancels its wait and its loader cleanly: nothing is remembered as failed.
 */
@Stable
internal class RecordDetails(
    private val load: suspend (String) -> Result<DesktopCatalogPage>,
    private val maxPages: Int = MAX_RECORD_PAGES,
) {
    private val gate = Semaphore(MAX_CONCURRENT_RECORD_FETCHES)
    private val pages = mutableStateMapOf<String, DesktopCatalogPage>()
    private val failed = mutableStateMapOf<String, String>()
    private val lock = Any()
    private val order = ArrayList<String>()
    private val active = AtomicInteger()

    /** How many loaders are running now, for the tests and the diagnostics page; never above two. */
    val activeLoads: Int get() = active.get()
    /** How many record pages are remembered now; bounded by [maxPages]. */
    val pageCount: Int get() = pages.size

    fun page(card: ProviderHomeCard): DesktopCatalogPage? = card.browseId?.let { pages[it] }
    fun error(card: ProviderHomeCard): String? = card.browseId?.let { failed[it] }

    /** The record's page, or null when it could not be had. Leaving the caller gives up waiting. */
    suspend fun want(card: ProviderHomeCard): DesktopCatalogPage? {
        val id = card.browseId ?: return null
        pages[id]?.let { return it }
        failed.remove(id)
        val result = gate.withPermit {
            active.incrementAndGet()
            try { load(id) } finally { active.decrementAndGet() }
        }
        return result.fold(
            onSuccess = { page -> remember(id, page); page },
            onFailure = { error ->
                // A cancelled browse is not a broken record: leave no failure behind, and let the caller stop.
                if (error is CancellationException) throw error
                failed[id] = error.message ?: "This album is unavailable."
                null
            },
        )
    }

    /** The page a previous [want] already loaded, without fetching again. */
    fun remember(id: String, page: DesktopCatalogPage) {
        synchronized(lock) {
            pages[id] = page
            order.remove(id)
            order += id
            while (order.size > maxPages.coerceAtLeast(1)) pages.remove(order.removeAt(0))
        }
    }

    fun clear() {
        synchronized(lock) { pages.clear(); failed.clear(); order.clear() }
    }
}

/**
 * An album's songs with what each of them leaves to the album: its name, cover and artist. Pages built by other callers
 * may carry only [DesktopCatalogPage.cards], so those stand in when the ordered tracklist is absent.
 */
internal fun recordTracks(card: ProviderHomeCard, page: DesktopCatalogPage): List<ProviderHomeCard> {
    val tracks = page.albumTracks.ifEmpty { page.cards }
    return tracks.filter { it.videoId != null }.map {
        it.copy(
            albumId = card.browseId ?: it.albumId,
            album = page.title.ifBlank { card.title },
            artworkUrl = page.artworkUrl ?: it.artworkUrl ?: card.artworkUrl,
            subtitle = it.subtitle.ifBlank { page.artistName },
            artistId = it.artistId ?: page.artistId,
        )
    }
}

/** "2015 · 13 songs · 51 min"; only what is known. YouTube's own " • " becomes the app's " · ". */
internal fun recordLine(card: ProviderHomeCard, page: DesktopCatalogPage?): String =
    listOfNotNull(
        card.subtitle.replace(" • ", " · ").takeIf(String::isNotBlank),
        page?.let { collectionSummary(it.headerSongCount, it.albumTracks.ifEmpty { it.cards }.mapNotNull(ProviderHomeCard::durationMs), true) },
    ).joinToString(" · ")
