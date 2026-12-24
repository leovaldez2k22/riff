package com.musicglass.desktop

import com.musicglass.data.PageState

/** One of YouTube's own stations: `RDEM...` for an artist, `RDAMPL...` and a playlist's id for a playlist, or a mood of either. */
internal data class SongStation(val playlistId: String, val params: String? = null, val videoId: String? = null)
/** The ids of YouTube's stations, and of an artist's whole list of records. */
internal const val STATION_ID = "RD"
internal const val DISCOGRAPHY_ID = "MPAD"
internal const val PLAYLIST_STATION = "RDAMPL"

/** One song's radio, as YouTube plays it. */
internal fun songStation(videoId: String) = SongStation("RDAMVM$videoId", "wAEB", videoId)

/** The station made from a playlist ([id] with or without its "VL"); null for a list YouTube makes none of. */
internal fun playlistStation(id: String?): SongStation? = id?.removePrefix("VL")?.takeIf { it.startsWith("PL") || it.startsWith("RDCLAK") || it.startsWith("OLAK5uy_") }
    ?.let { SongStation(PLAYLIST_STATION + it, "wAEB") }

/** Another order YouTube offers for a page, and the token that asks for it. */
internal data class ProviderSort(val label: String, val token: String)

/**
 * What an artist's or album's page says about itself, beside its songs (24 December 2026, problem 44): it arrived with
 * every answer and was thrown away.
 */
internal data class CatalogFacts(val description: String = "", val artist: ArtistHeader? = null, val artistId: String? = null,
    val sorts: List<ProviderSort> = emptyList()) {
    /** Another order of the same page says less about itself; what the first answer said stays. */
    fun over(earlier: CatalogFacts?): CatalogFacts = if (earlier == null) this else CatalogFacts(description.ifBlank { earlier.description },
        artist ?: earlier.artist, artistId ?: earlier.artistId, sorts.ifEmpty { earlier.sorts })
}
internal val DesktopCatalogPage.facts: CatalogFacts get() = CatalogFacts(description, artist, artistId, sorts)

/** The card on the pages now loaded that leads to [id]: its title and cover stand on the page while it loads. */
internal fun HostSnapshot.cardFor(id: String): ProviderHomeCard? {
    if (id.length < 8 || id.startsWith("FE")) return null
    fun cards(page: PageState<ProviderHomeCard>?) = (page as? PageState.Ready)?.items.orEmpty().asSequence()
    fun shelves(page: PageState<ProviderHomeSection>?) = (page as? PageState.Ready)?.items.orEmpty().asSequence().flatMap { it.cards }
    return (searchCards.asSequence() + listOfNotNull(searchTopResult) + cards(catalogPage) + catalogSections.asSequence().flatMap { it.cards } +
        shelves(homeFeed) + shelves(podcastFeed) + exploreNewReleases + speedDialPins + accountLibrary.pages.values.asSequence().flatMap(::cards) + chartsData.lists)
        .firstOrNull { it.browseId == id && it.title.isNotBlank() }
}
