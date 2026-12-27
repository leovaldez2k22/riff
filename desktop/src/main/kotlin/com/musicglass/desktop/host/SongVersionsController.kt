package com.musicglass.desktop

import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Finds the songs behind music videos in the background (SongVersions.kt) and shows each batch as it is found. */
internal class SongVersionsController(private val host: HostContext) {
    val kept = SongVersions(if (host.enableDataLayer) File(host.directory, "song-versions.json") else null)
    /** Songs named like the words given, and what YouTube calls the ids given. Null in tests that give none: nothing is asked. */
    var search: (suspend (String) -> List<ProviderHomeCard>)? = if (host.enableDataLayer) { words -> host.publicCatalogProvider.value.searchKind(words, "Songs").first } else null
    var describe: (suspend (List<String>) -> List<ProviderHomeCard>)? = if (host.enableDataLayer) { ids -> host.publicCatalogProvider.value.queueCards(ids) } else null
    private val turn = Mutex()
    /** Raised when the history is cleared: a search still under way then keeps nothing. */
    @Volatile private var epoch = 0

    /** Null where YouTube is not asked: Speed dial then shows every play. */
    private fun trueSongs(): Set<String>? = if (describe == null) null else kept.trueSongs()

    /** Before the first page: what the last start found. */
    fun load() = with(host) { mutableState.value = snapshot.copy(songVersions = kept.songs(), knownSongs = trueSongs(), homeChart = kept.chart(checkedChartsCountry(snapshot.chartsCountry))) }

    fun cleared() = with(host) { epoch++; kept.clear(); mutableState.value = snapshot.copy(songVersions = emptyMap(), knownSongs = trueSongs()); scope.launch(Dispatchers.IO) { kept.save() }; Unit }

    /** Songs of Speed dial and Recently played. Those from the history do not say whether they are videos, so YouTube is asked. */
    fun ask(cards: List<ProviderHomeCard>): Unit = with(host) {
        val new = cards.filter { it.kind == CatalogKind.Song && it.songId == null && it.videoId?.let(PLAYABLE_ID::matches) == true && !kept.isKnown(it.videoId) }.distinctBy { it.videoId }
        if (new.isEmpty()) return
        val at = epoch
        scope.launch(Dispatchers.IO) { turn.withLock {
            if (at != epoch) return@withLock
            val described = new.filterNot { it.musicVideo }.chunked(DESCRIBED_AT_ONCE).flatMap { part -> tried { describe?.invoke(part.map { checkNotNull(it.videoId) }) }.orEmpty() }.associateBy { it.videoId }
            val videos = new.mapNotNull { card ->
                if (card.musicVideo) return@mapNotNull card
                val said = described[card.videoId] ?: return@mapNotNull null
                if (said.musicVideo) said.songId?.let { kept.put(checkNotNull(card.videoId), said.heard()); null } ?: said.takeIf { it.songId == null }
                else { kept.put(checkNotNull(card.videoId), null, video = false); null }
            }
            find(videos); show()
        } }
    }

    /** The chart of [country]: its songs fill Speed dial. Called on a background thread once the lists have come. */
    suspend fun chart(country: String, entries: List<ChartEntry>, others: List<ChartEntry>) = turn.withLock {
        val cards = entries.map { it.card }.filter { it.kind == CatalogKind.Song && it.videoId != null && !it.unavailable }
        // What an earlier start left stays on the page for this one; the new chart comes with the next.
        val fresh = kept.chart(country).isEmpty()
        fun songs(upTo: Int): List<ProviderHomeCard> { val found = kept.songs(); return cards.take(upTo).map { it.asSong(found) }.filter { it.playsSong }.map { it.heard() }.distinctBy { it.key() } }
        for (end in (CHART_AT_ONCE..cards.size + CHART_AT_ONCE - 1 step CHART_AT_ONCE)) {
            find(cards.subList(end - CHART_AT_ONCE, minOf(end, cards.size))); show(country, if (fresh) songs(end) else null)
        }
        val all = songs(cards.size)
        if (all.isNotEmpty()) kept.setChart(country, all)
        find(others.map { it.card }); show(); kept.save()
    }

    /**
     * 28 December 2026: what YouTube names for a radio also holds music videos and fans' uploads (a lyric video called
     * "The Scientist" by "Coldplay"), and Autoplay played their sound. Each is played by its song. An upload whose song
     * is not found is left out where the answer is mostly songs; a radio made of uploads (remixes, say) keeps them.
     */
    suspend fun inRadio(cards: List<ProviderHomeCard>, waitMs: Long = RADIO_WAIT_MS): List<ProviderHomeCard> {
        if (search == null || cards.none { it.kind == CatalogKind.Song && !it.playsSong }) return cards
        val before = kept.songs().size
        withTimeoutOrNull(waitMs) { find(cards) }
        val songs = kept.songs()
        if (songs.size != before) kept.save()
        val named = cards.map { it.asSong(songs) }
        val without = named.filter { it.kind != CatalogKind.Song || it.playsSong || it.officialMusicVideo }
        return (if (without.count { it.playsSong } * 2 >= named.size) without else named).map { it.heard() }
    }

    private suspend fun find(videos: List<ProviderHomeCard>) = coroutineScope {
        val ask = search ?: return@coroutineScope
        val open = videos.filter { it.kind == CatalogKind.Song && it.musicVideo && it.songId == null && it.videoId != null && !kept.isKnown(it.videoId) }.distinctBy { it.videoId }
        val at = epoch
        val left = java.util.concurrent.ConcurrentLinkedQueue(open)
        repeat(minOf(SEARCHES_AT_ONCE, open.size)) { launch {
            while (true) {
                val video = left.poll() ?: break
                // A search that failed is not an answer: it is asked again next time.
                val found = tried { ask(songSearchWords(video)) } ?: continue
                if (at != epoch) break
                kept.put(checkNotNull(video.videoId), found.take(SONGS_LOOKED_AT).withIndex().firstOrNull { songOfVideo(video, it.value, it.index) }?.value)
            }
        } }
    }
    private fun show(country: String? = null, chart: List<ProviderHomeCard>? = null) = with(host) {
        val songs = kept.songs(); val known = trueSongs()
        enqueue { if (snapshot.running) mutableState.value = snapshot.copy(songVersions = songs, knownSongs = known,
            homeChart = if (chart != null && checkedChartsCountry(snapshot.chartsCountry) == country) chart else snapshot.homeChart) }
        if (chart == null) kept.save()
    }
    private suspend fun <T> tried(block: suspend () -> T): T? = try { block() } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { null }

    private companion object {
        const val SEARCHES_AT_ONCE = 4
        const val SONGS_LOOKED_AT = 5
        const val DESCRIBED_AT_ONCE = 50
        const val RADIO_WAIT_MS = 6_000L
        /** Speed dial's three pages and a few that are not found. */
        const val CHART_AT_ONCE = 34
    }
}
