package com.musicglass.personal

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.WeakHashMap

/** A show as its tile needs it. */
@Immutable internal data class PodcastShow(val id: String, val title: String, val author: String = "", val cover: String? = null) {
    val card get() = ProviderHomeCard(title, author, cover, browseId = id, kind = CatalogKind.Podcast)
}
internal fun Episode.card() = ProviderHomeCard(title, show, picture, id, kind = CatalogKind.Episode, albumId = showId, album = show, durationMs = (seconds * 1000L).takeIf { it > 0 },
    facts = CardFacts(views, views?.let(::countNumber), wide = true, description = about.takeIf { it.isNotEmpty() }, date = age))

/**
 * What the shelves leave out: each show's cover and author, and its newest episodes where no shelf had one. One request for a
 * show, three at a time, kept while the app runs.
 */
@Stable internal class PodcastShows private constructor(private val provider: YouTubeMusicProvider) {
    private val heads = mutableStateMapOf<String, PodcastShow>()
    private val newest = mutableStateMapOf<String, List<Episode>>()
    private val gate = Semaphore(AT_ONCE)
    fun show(id: String?): PodcastShow? = id?.let { heads[it] }
    fun episodes(id: String): List<Episode> = newest[id].orEmpty()
    /** An episode as a show sent it, with what is written under it. */
    fun known(id: String): Episode? = newest.values.firstNotNullOfOrNull { list -> list.firstOrNull { it.id == id } }
    /** Everything known by now, for the page to work with. */
    val latest: Map<String, List<Episode>> get() = newest
    /** A tile that came with its cover. */
    fun met(card: ProviderHomeCard) { val id = card.browseId ?: return; if (id !in heads && showId(id) && card.artworkUrl != null) heads[id] = PodcastShow(id, card.title, "", card.artworkUrl) }
    fun took(id: String, page: CatalogPage) { if (!showId(id)) return
        heads[id] = PodcastShow(id, page.title.ifBlank { heads[id]?.title.orEmpty() }, page.artistName, page.artworkUrl ?: heads[id]?.cover)
        newest[id] = page.cards.mapNotNull { it.of(id, page.title).episode() } }
    suspend fun want(ids: List<String>) = coroutineScope { ids.filter { it !in newest }.forEach { id -> launch { gate.withPermit { if (id !in newest)
        try { provider.inLine(); if (id !in newest) provider.browseCatalog(id).getOrNull()?.let { took(id, it) } } catch (e: CancellationException) { throw e } } } } }
    companion object {
        private const val AT_ONCE = 3
        private val known = WeakHashMap<YouTubeMusicProvider, PodcastShows>()
        fun get(provider: YouTubeMusicProvider): PodcastShows = synchronized(known) { known.getOrPut(provider) { PodcastShows(provider) } }
    }
}

/** The page's parts. [front]: the newest episode of each show; [all]: every episode at hand, for the ruler. */
@Immutable internal data class PodcastParts(val front: List<Episode> = emptyList(), val showIds: List<String> = emptyList(), val topics: List<Pair<String, List<Episode>>> = emptyList(), val all: List<Episode> = emptyList())
internal const val PODCAST_FRONT = 12
private const val TOPIC_LEAST = 3

/** The shows the shelves know, YouTube's own choice first, then one from each topic in turn. */
internal fun podcastShowIds(shelves: List<ProviderHomeSection>): List<String> = LinkedHashSet<String>().apply {
    shelves.forEach { s -> s.cards.forEach { c -> if (c.kind == CatalogKind.Podcast) c.browseId?.takeIf(::showId)?.let(::add) } }
    val lists = shelves.map { s -> s.cards.mapNotNull { it.episode()?.showId } }
    for (i in 0 until (lists.maxOfOrNull { it.size } ?: 0)) lists.forEach { it.getOrNull(i)?.let(::add) }
}.toList()

/** An episode that has a place on the stage keeps it: [latest] only fills in the shows no shelf has an episode of. */
internal fun podcastParts(shelves: List<ProviderHomeSection>, latest: Map<String, List<Episode>>): PodcastParts {
    val ids = podcastShowIds(shelves)
    val topics = shelves.map { s -> s.title to s.cards.mapNotNull { it.episode() } }
    val sent = topics.flatMap { it.second }; val first = LinkedHashMap<String, Episode>(); sent.forEach { e -> e.showId?.let { first.getOrPut(it) { e } } }
    val fromShows = ids.take(PODCAST_FRONT).mapNotNull { first[it] ?: latest[it]?.firstOrNull() }
    val front = fromShows.ifEmpty { sent.distinctBy { it.id }.take(PODCAST_FRONT) }
    return PodcastParts(front, ids, topics.filter { it.second.size >= TOPIC_LEAST }, (front + sent + ids.flatMap { latest[it].orEmpty() }).distinctBy { it.id }.filter { it.seconds > 0 })
}

/**
 * At most three of [all] that fit into [minutes], the longest first, from different shows as long as there are enough. Half a minute
 * over still fits.
 */
internal fun rulerPicks(all: List<Episode>, minutes: Int): List<Episode> {
    val fit = all.filter { it.seconds in 1..minutes * 60 + 30 }.sortedByDescending { it.seconds }
    val picked = fit.distinctBy { it.showId ?: it.id }.take(RULER_PICKS)
    return (picked + fit.filter { it !in picked }.take(RULER_PICKS - picked.size)).sortedByDescending { it.seconds }
}
internal fun rulerFits(all: List<Episode>, minutes: Int) = all.count { it.seconds in 1..minutes * 60 + 30 }
internal const val RULER_PICKS = 3
internal const val RULER_LEAST = 5
internal const val RULER_MOST = 245
