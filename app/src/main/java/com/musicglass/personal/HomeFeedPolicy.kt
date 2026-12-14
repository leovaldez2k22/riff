package com.musicglass.personal

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

internal fun ProviderTrack.homeCard() = ProviderHomeCard(title, artist, artworkUrl, videoId = videoId,
    kind = when { isLive -> CatalogKind.Live; !isMusic -> CatalogKind.Episode; else -> CatalogKind.Song },
    artistId = artistId, albumId = albumId, album = album)

internal fun ProviderHomeCard.podcastLike() =
    kind in setOf(CatalogKind.Podcast, CatalogKind.Episode) || subtitle.contains("podcast", true)

internal fun listenAgainShelf(shelf: ProviderHomeSection) = shelf.title.contains(HomeShelfNames.LISTEN_AGAIN, true)
internal fun homeDiscoveryShelves(shelves: List<ProviderHomeSection>) = shelves.filterNot(::listenAgainShelf)

/** Speed dial pages: three grids of nine. */
internal const val SPEED_DIAL_SIZE = 27
/** Upper bound on Home/mood continuation shelves kept in memory per feed. */
internal const val MAX_HOME_SHELVES = 60

/** Pinned cards come first, in the order they were pinned; the rest of speed dial fills in behind them. */
internal fun withSpeedDialPins(pins: List<ProviderHomeCard>, candidates: List<ProviderHomeCard>) =
    (pins + candidates).distinctBy { it.key() }.take(SPEED_DIAL_SIZE)

/** Three pages of Listen again songs; a short shelf is topped up with other songs, never podcasts or collections. */
internal fun homeSpeedDialCandidates(recent: List<ProviderHomeCard>, shelves: List<ProviderHomeSection>): List<ProviderHomeCard> {
    fun ProviderHomeCard.playableSong() = kind == CatalogKind.Song && videoId != null && !podcastLike()
    val musicShelves = shelves.filterNot(::podcastShelf)
    val listen = musicShelves.filter(::listenAgainShelf).flatMap { it.cards }.filter { it.playableSong() }
    val other = recent + musicShelves.filterNot(::listenAgainShelf).flatMap { it.cards }
    return (listen + other.filter { it.playableSong() }).distinctBy { it.key() }.take(SPEED_DIAL_SIZE)
}

/** Home's can't-load row offers Downloads only when the phone has no internet at all, not when YouTube Music failed. */
internal fun offlineDownloadsShortcut(error: String?, online: Boolean): Boolean = error != null && !online

/** Whether any network the phone uses now offers the internet. */
internal fun phoneHasInternet(context: android.content.Context): Boolean {
    val manager = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return true
    return manager.getNetworkCapabilities(manager.activeNetwork)
        ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}

/** Home's shelves in YouTube's order. Shelves without a name or without cards are left out. */
internal fun parseHomeSections(root: JsonElement): List<ProviderHomeSection> {
    val sections = mutableListOf<ProviderHomeSection>()
    fun visit(node: JsonElement) {
        when (node) {
            is JsonObject -> {
                val shelf = listOf("musicCarouselShelfRenderer", "musicShelfRenderer", "musicImmersiveCarouselShelfRenderer").firstNotNullOfOrNull { node[it] as? JsonObject }
                if (shelf != null) {
                    val header = (shelf["header"] as? JsonObject)?.get("musicCarouselShelfBasicHeaderRenderer") as? JsonObject
                    val title = catalogText(header?.get("title")).ifBlank { catalogText(shelf["title"]) }
                    val cards = (shelf["contents"] as? JsonArray)?.mapNotNull { parseCatalogCards(it).firstOrNull() }?.distinctBy { it.videoId ?: it.browseId ?: it.title }.orEmpty()
                    if (title.isNotBlank() && cards.isNotEmpty()) sections += ProviderHomeSection(title, cards, line = catalogText(header?.get("strapline")).trim())
                }
                node.values.forEach(::visit)
            }
            is JsonArray -> node.forEach(::visit)
            else -> Unit
        }
    }
    visit(root)
    return sections.distinctBy(ProviderHomeSection::title)
}
