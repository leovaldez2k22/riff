package com.musicglass.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long rows asking for play counts are gathered into one request batch. */
internal const val PLAY_COUNT_GATHER_MS = 120L

/**
 * Owner, 10 December 2026: every song row shows its public play count (Home, playlists, albums, the artist page, search,
 * the library and the rest). One app-wide [PlayCountEnricher]; rows ask for their song as they are drawn, and the asks of
 * about [PLAY_COUNT_GATHER_MS] are sent together, up to [PLAY_COUNT_MAX_BATCH] at a time. Nothing is asked under Data Saver.
 */
internal class PlayCounts(
    private val enricher: PlayCountEnricher = PlayCountEnricher(),
    private val dataSaver: () -> Boolean = { false },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : AutoCloseable {
    /** `videoId -> "1.7B plays"`, observable from composition. */
    val counts: Map<String, String> get() = enricher.counts
    private val lock = Any()
    private val wanted = LinkedHashMap<String, ProviderHomeCard>()
    private var draining = false

    fun want(card: ProviderHomeCard) {
        val id = card.videoId?.takeIf { it.isNotBlank() } ?: return
        if (card.kind != CatalogKind.Song && card.kind != CatalogKind.Episode) return
        if (id in enricher.counts || dataSaver()) return
        synchronized(lock) { wanted[id] = card; if (draining) return; draining = true }
        scope.launch {
            delay(PLAY_COUNT_GATHER_MS)
            while (true) {
                val batch = synchronized(lock) {
                    if (wanted.isEmpty()) { draining = false; null }
                    else wanted.values.take(PLAY_COUNT_MAX_BATCH).also { picked -> picked.forEach { wanted.remove(it.videoId) } }
                } ?: break
                try { enricher.enrich(batch, dataSaver()) } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { }
            }
        }
    }

    override fun close() { scope.cancel(); enricher.close() }
}

internal val LocalPlayCounts = staticCompositionLocalOf<PlayCounts?> { null }

/** A count YouTube printed on the card itself ("851M plays", "406M views"), as a play count; null for other facts. */
internal fun ProviderHomeCard.printedPlayCount(): String? =
    facts?.count?.trim()?.takeIf { it.contains("play", true) || it.contains("view", true) }?.let(::normalizePlayCountLabel)?.takeIf { it.isNotBlank() }

/** The play count for a song card, printed or looked up; null for albums, playlists, artists and before it arrives. */
@Composable internal fun rememberPlayCount(card: ProviderHomeCard): String? {
    card.printedPlayCount()?.let { return it }
    val counts = LocalPlayCounts.current ?: return null
    val id = card.videoId?.takeIf { card.kind == CatalogKind.Song || card.kind == CatalogKind.Episode } ?: return null
    LaunchedEffect(counts, id) { counts.want(card) }
    // N7: a row is drawn again only when its own count arrives, not for every batch of the others'.
    val own = remember(counts, id) { derivedStateOf { counts.counts[id]?.takeIf(String::isNotBlank) } }
    return own.value
}

/** [rememberPlayCount] for a song row; a song with no YouTube identity (a local file) has none. */
@Composable internal fun rememberSongPlayCount(song: SongItem): String? {
    val id = collectionPlayCountKey(song) ?: return null
    return rememberPlayCount(ProviderHomeCard(song.title, song.artist, song.artworkUrl, videoId = id, kind = CatalogKind.Song,
        albumId = song.albumId, album = song.album))
}

/** YouTube's own " • " between two facts is the app's " · " wherever a card's second line is shown. */
internal fun inRiffDots(line: String): String = inRiffCounts(line.replace(" \u2022 ", " \u00b7 "))

/** "Artist · 1.7B plays": [said] with the play count after it, unless the line already states one. */
internal fun withPlayCount(said: String, plays: String?): String {
    val line = inRiffDots(said)
    if (plays.isNullOrBlank() || line.contains(" plays", true) || line.contains(" views", true) || line.contains(plays, true)) return line
    return if (line.isBlank()) plays else "$line \u00b7 $plays"
}
