package com.musicglass.personal

import androidx.compose.runtime.*
import java.text.Collator
import kotlinx.coroutines.flow.first

/** What the Library can show, in the order of its chips. "Favorites" is Liked songs. */
internal val LIBRARY_KINDS = listOf("All", "Albums", "Artists", "Playlists", "Favorites", "Songs", "Podcasts")
/** The Library's own card for the playlists kept on this phone: no page of YouTube's. */
internal const val PHONE_PLAYLISTS = "riff_phone_playlists"

/**
 * The library as far as it is loaded, one list for each kind. Kept by the shell, so that coming back from an album finds
 * everything where it was. [load] answers one page of a kind; a null token is its first.
 */
@Stable internal class LibraryItems(val authRevision: Int, private val load: suspend (String, String?) -> Result<CatalogPage>) {
    @Stable inner class Kind(val name: String) {
        /** Null until YouTube has answered once. */
        var cards by mutableStateOf<List<ProviderHomeCard>?>(null); private set
        var next by mutableStateOf<String?>(null); private set
        var loading by mutableStateOf(false); private set
        var problem by mutableStateOf<String?>(null); private set
        /** A later page could not be had; what is shown stays. */
        var moreProblem by mutableStateOf<String?>(null); private set
        /** Every page is being fetched, for a search or for A to Z. */
        var filling by mutableStateOf(false); private set
        private var first: List<String>? = null
        private var tokens = PageTokens()
        private var asked = 0

        /** Its first page again. Pages loaded after it stay when it has not changed. */
        suspend fun refresh() {
            val mine = ++asked
            loading = true; problem = null; moreProblem = null
            try {
                load(name, null).fold(onSuccess = { page ->
                    if (mine != asked) return
                    val keys = page.cards.map { it.key() }
                    if (keys == first && cards != null) return
                    first = keys; tokens = PageTokens(); cards = page.cards.distinctBy { it.key() }; next = tokens.next(page.next)
                }, onFailure = { if (mine == asked) problem = it.message ?: string(R.string.collection_is_unavailable) })
            } finally { if (mine == asked) loading = false }
        }

        suspend fun more() {
            val token = next ?: return
            if (loading) return
            val mine = ++asked
            loading = true; moreProblem = null
            try {
                load(name, token).fold(onSuccess = { page ->
                    if (mine != asked) return
                    cards = (cards.orEmpty() + page.cards).distinctBy { it.key() }; next = tokens.next(page.next)
                }, onFailure = { if (mine == asked) moreProblem = it.message ?: string(R.string.could_not_load_more) })
            } finally { if (mine == asked) loading = false }
        }

        /** All that is left, one page after the other; stops at the first that fails. */
        suspend fun fill() {
            if (filling) return
            filling = true
            try { while (next != null && moreProblem == null) { if (loading) snapshotFlow { loading }.first { !it } else more() } } finally { filling = false }
        }
    }
    private val kinds = HashMap<String, Kind>()
    operator fun get(kind: String): Kind = kinds.getOrPut(kind) { Kind(kind) }
    /** The item each kind's field stood on when it was left. */
    val stands = HashMap<String, String>()
}

/** What the Library shows for one kind, and which of it is saved on this phone alone. */
@Immutable internal data class LibraryView(val cards: List<ProviderHomeCard>, val onPhone: Set<String> = emptySet())

/**
 * The cards of [kind]: [loaded] from YouTube; Liked songs ([liked]) once, whatever YouTube sent, and first among playlists,
 * with the playlists on this phone ([phone]) after it; [playlists], the last full scan, knows playlists made or deleted since; [local] songs last.
 */
internal fun libraryView(kind: String, loaded: List<ProviderHomeCard>, complete: Boolean, playlists: List<ProviderHomeCard>?, liked: ProviderHomeCard?, phone: ProviderHomeCard?,
    local: List<ProviderTrack>): LibraryView {
    val known = playlists?.mapTo(HashSet()) { it.key() }
    val own = when (kind) {
        "Playlists" -> playlists ?: loaded
        "All" -> loaded.filter { it.kind != CatalogKind.Playlist || known == null || it.key() in known || it.browseId == LIKED_MUSIC } +
            // A new one is at the top of YouTube's own list; those it has not come to yet follow at the end.
            playlists.orEmpty().takeIf { complete }.orEmpty()
        else -> loaded
    }
    val likedSent = own.firstOrNull { it.browseId == LIKED_MUSIC }
    val ours = if (kind == "All" || kind == "Playlists") liked?.let { l -> l.copy(subtitle = likedSent?.subtitle?.ifBlank { null } ?: l.subtitle) } else null
    val rest = own.filter { it.browseId != LIKED_MUSIC || liked == null }
    // Among everything it keeps YouTube's place, so the middle of the field is what was used last.
    val at = if (kind == "All") (if (likedSent == null) LIKED_PLACE else own.indexOf(likedSent)).coerceAtMost(rest.size) else 0
    val shown = (listOfNotNull(phone) + rest).toMutableList().apply { if (ours != null) add(at, ours) }.distinctBy { it.key() }
    val songs = shown.mapNotNullTo(HashSet()) { it.videoId }
    val here = local.filterNot { it.videoId in songs }.distinctBy { it.videoId }.map { it.homeCard() }
    return LibraryView(shown + here, here.mapTo(HashSet()) { it.key() })
}
internal const val LIKED_MUSIC = "VLLM"
private const val LIKED_PLACE = 4

private val ARTICLE = Regex("""^(the|an|a)\s+(?=\S)""", RegexOption.IGNORE_CASE)
/** "The Beatles" stands under B. */
internal fun withoutArticle(title: String): String = title.trim().replace(ARTICLE, "")

/** The rows of the list: those [query] is in, as they come or by name. */
internal fun libraryRows(cards: List<ProviderHomeCard>, query: String, byName: Boolean): List<ProviderHomeCard> {
    val found = collectionView(cards, query, CollectionSort.Original, { it.title }, { it.subtitle }).map { it.value }
    if (!byName) return found
    val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }
    return found.map { it to collator.getCollationKey(withoutArticle(it.title)) }.sortedWith { a, b -> a.second.compareTo(b.second) }.map { it.first }
}

/** What a playlist, a podcast, an album or an artist plays when its button in the Library is pressed. */
internal fun libraryTracks(card: ProviderHomeCard, page: CatalogPage): List<ProviderTrack> = when (card.kind) {
    CatalogKind.Album -> recordTracks(card, page)
    CatalogKind.Artist -> artistSections(page.shelves).songs?.cards.orEmpty().mapNotNull { it.track() }.map { it.copy(artistId = it.artistId ?: card.browseId) }
    else -> page.albumTracks.ifEmpty { page.cards }.mapNotNull { it.track() }
}

/** Plays [card], an album, an artist, a playlist or a podcast, without opening it. */
internal suspend fun playCollectionCard(provider: YouTubeMusicProvider, playback: PlaybackGateway, card: ProviderHomeCard, shuffle: Boolean, onNotice: (String) -> Unit) {
    val id = card.browseId.orEmpty()
    (if (collectionNeedsAll(id)) provider.completeCollection(id) else provider.browseCatalog(id)).fold(onSuccess = { page ->
        val tracks = libraryTracks(card, page)
        if (tracks.isEmpty()) onNotice(string(R.string.collection_is_unavailable)) else playback.playCollection(tracks, 0, card.title, shuffle)
    }, onFailure = { onNotice(it.message ?: string(R.string.collection_is_unavailable)) })
}
