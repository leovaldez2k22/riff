package com.musicglass.personal

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * The mixes last for the day and the part of it (Q13: rebuilt on opening at most daily; Time of day follows the
 * clock). The key also holds the owner and where their history starts, so a cleared history or another account
 * rebuilds them. Only the derived song lists are kept, in memory.
 */
internal object EncoreMixCache {
    private var key: String? = null
    private var mixes: List<EncoreMix> = emptyList()

    fun cacheKey(scopes: List<String>, today: LocalDate, part: DayPart, historyStart: LocalDate?, genresOn: Boolean, neverRevision: Int = 0) =
        "${scopes.joinToString("|")}#$today#$part#$historyStart#$genresOn#$neverRevision"

    @Synchronized fun get(key: String): List<EncoreMix>? = mixes.takeIf { this.key == key }
    @Synchronized fun put(key: String, value: List<EncoreMix>) { this.key = key; mixes = value }
    @Synchronized fun clear() { key = null; mixes = emptyList() }
}

/**
 * AND-LIBRARY-4-01: Encore stats rows do not store artist channel IDs, so blocklist checks match both
 * `NeverPlaySet.blocks(videoId, artistId)` and canonical split artist names from blocked artist entries.
 */
internal fun isEncoreMixTrackBlocked(track: ProviderTrack, neverSet: NeverPlaySet, blockedArtistNames: Set<String>): Boolean {
    if (neverSet.blocks(track.videoId, track.artistId)) return true
    if (blockedArtistNames.isEmpty() || track.artist.isBlank()) return false
    return encoreArtists(track.artist, track.artistId).any { (_, name) -> name.lowercase() in blockedArtistNames }
}

internal fun buildEncoreMixes(context: Context, process: AppContainer, scopes: List<String>, today: LocalDate, hour: Int): List<EncoreMix> {
    val zone = ZoneId.systemDefault()
    val genresOn = encoreGenresOn(context)
    val neverStore = NeverPlayStore.get(context)
    val neverRevision = neverStore.revision
    val key = EncoreMixCache.cacheKey(scopes, today, DayPart.of(hour), process.encore.historyStart(scopes), genresOn, neverRevision)
    EncoreMixCache.get(key)?.let { return it }
    val neverEntries = neverStore.entries(scopes.first())
    val never = NeverPlaySet(neverEntries)
    val blockedArtistNames = neverEntries.filter { it.artist && it.name.isNotBlank() }.mapTo(HashSet()) { it.name.lowercase() }
    val mixes = EncoreMixer(process.libraryState.readableDatabase, scopes, today, hour, zone, { names -> process.encoreGenres.cached(names) },
        { track -> isEncoreMixTrackBlocked(track, never, blockedArtistNames) }).build()
    EncoreMixCache.put(key, mixes)
    return mixes
}

/** Feature 13 (Riff+): "Made from your listening", below speed dial on Home; nothing while there is too little history. */
@Composable internal fun EncoreMixShelf(provider: YouTubeMusicProvider, playback: PlaybackGateway, onCover: (String?) -> Unit) {
    val context = LocalContext.current
    val process = remember(context) { AppContainer.get(context) }
    val accountKey = remember(provider.authRevision, provider.storageRevision) { provider.storageScopeKey() }
    val scopes = remember(accountKey) { encoreScopes(accountKey) }
    val neverRev = NeverPlayStore.get(context).revision
    var mixes by remember(scopes) { mutableStateOf<List<EncoreMix>>(emptyList()) }
    LaunchedEffect(scopes, neverRev) {
        mixes = withContext(Dispatchers.IO) { suspendCatching { buildEncoreMixes(context, process, scopes, LocalDate.now(), LocalTime.now().hour) }.getOrDefault(emptyList()) }
    }
    val row = rememberLazyListState(); val front by rememberFront(row, mixes.size)
    val cover = mixes.getOrNull(front)?.tracks?.firstOrNull()?.artworkUrl
    LaunchedEffect(cover) { onCover(cover) }
    if (mixes.isEmpty()) return
    Column(Modifier.fillMaxWidth().testTag("encore_mixes")) {
        HomeHead(string(R.string.mix_shelf))
        HomeRow(row) {
            items(mixes, key = { it.id }, contentType = { "encore_mix" }) { mix ->
                MixCard(mix) {
                    val primaryScope = scopes.firstOrNull()
                    val playable = if (primaryScope == null) mix.tracks else {
                        val entries = NeverPlayStore.get(context).entries(primaryScope)
                        val set = NeverPlaySet(entries)
                        val artistNames = entries.filter { it.artist && it.name.isNotBlank() }.mapTo(HashSet()) { it.name.lowercase() }
                        mix.tracks.filterNot { isEncoreMixTrackBlocked(it, set, artistNames) }
                    }
                    if (playable.isNotEmpty()) playback.playCollection(playable, 0, mix.title)
                }
            }
        }
    }
}

@Composable private fun MixCard(mix: EncoreMix, onPlay: () -> Unit) {
    // Three different covers from the mix, so cards differ even when one song leads two of them.
    val covers = remember(mix.tracks) { mix.tracks.distinctBy { it.artworkUrl }.take(3).map(ProviderTrack::homeCard) }
    HomeMixCard(covers, mix.title, mix.detail, string(R.string.mix_play, mix.title, mix.tracks.size), "encore_mix", onPlay)
}
