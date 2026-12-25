package com.musicglass.personal

import android.content.Context
import kotlinx.coroutines.CancellationException
import java.io.File
import java.util.UUID

/**
 * Playback startup speed plan, Phase 1: in-process queue handoff between [MusicPlaybackGateway] and
 * [MusicPlaybackService] (same process, mirroring [SabrPlaybackRegistry]). Eliminates JSON serialization,
 * up to ~6 MB temp-file disk I/O, and JSON decoding on every song/playlist tap, while preserving the
 * `queueInline` / `queueFile` fallback path for external callers and instrumentation tests.
 */
internal object CatalogQueueRegistry {
    const val MAX_ENTRIES = 4
    private val pending = LinkedHashMap<String, PlaybackSnapshot>()

    @Synchronized fun register(snapshot: PlaybackSnapshot): String {
        while (pending.size >= MAX_ENTRIES) pending.remove(pending.keys.first())
        return UUID.randomUUID().toString().also { pending[it] = snapshot }
    }

    @Synchronized fun take(key: String): PlaybackSnapshot? = pending.remove(key)

    @Synchronized fun remove(key: String) { pending.remove(key) }

    @Synchronized fun clear() { pending.clear() }

    @Synchronized fun size(): Int = pending.size
}

/** Builds a [PlaybackSnapshot] directly in memory without JSON serialization. */
internal fun buildCatalogSnapshot(
    tracks: List<ProviderTrack>,
    index: Int,
    shuffle: Boolean,
    title: String,
): PlaybackSnapshot = PlaybackSnapshot(
    queue = tracks.map { t ->
        SavedQueueItem(
            mediaId = mediaIdOf(t.videoId),
            title = t.title.take(180),
            artist = t.artist.take(180),
            artworkUrl = t.artworkUrl,
            album = t.album.take(180),
            artistId = t.artistId,
            albumId = t.albumId,
            live = t.isLive,
            music = t.isMusic,
            durationMs = t.durationMs ?: 0L,
            watch = t.watch,
        )
    },
    index = index,
    positionMs = 0L,
    shuffle = shuffle,
    collectionTitle = title.take(180),
)

/**
 * Resolves a `PLAY_CATALOG_QUEUE` payload: consumes an in-process [CatalogQueueRegistry] key first,
 * falling back to [readQueueRequest] for `queueInline` / `queueFile`.
 */
internal fun resolveQueueRequest(key: String?, inline: String?, file: File?): PlaybackSnapshot? =
    key?.let(CatalogQueueRegistry::take) ?: readQueueRequest(inline, file)

/**
 * Phase 1.2: tap-time stream resolution overlap. Runs on I/O right as a song is tapped so the YouTube `/player`
 * lookup overlaps MediaSession IPC and ExoPlayer queue setup. Skips the network when the song is already a
 * verified download or playable in [MusicDiskCache]. Because [ProviderStreamResolver] deduplicates by
 * `streamFlights`, [DeferredProviderSource] joins the in-flight lookup automatically; cancelling the caller's
 * coroutine cancels the flight if nobody else joined.
 */
internal suspend fun tapOverlapResolve(
    hasDownload: () -> Boolean,
    hasDiskCache: () -> Boolean,
    resolve: suspend () -> Unit,
) {
    if (hasDownload() || hasDiskCache()) return
    try {
        resolve()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // DeferredProviderSource owns error surfacing if the real playback lookup also fails.
    }
}

/** True when a tapped item should pre-resolve with video already requested so podcast Watch mode avoids double-resolving. */
internal fun tapOverlapWantVideo(track: ProviderTrack, watchPicture: Boolean): Boolean =
    !track.isLive && !track.isMusic && watchPicture

internal suspend fun tapOverlapResolve(context: Context, track: ProviderTrack, provider: YouTubeMusicProvider) {
    if (track.isLive || ownServer(track.videoId)) return
    val wantVideo = tapOverlapWantVideo(track, PlaybackModes.picture)
    val offline = OfflineMusicStore.get(context)
    val scopeKey = offline.currentScope
    val who = if (track.watch) Edition.watchProvider(context, provider) else provider
    tapOverlapResolve(
        hasDownload = { !wantVideo && offline.audio(scopeKey, track.videoId) != null },
        hasDiskCache = { !wantVideo && MusicDiskCache.playable(context, cacheScope(who, provider, scopeKey), track.videoId, who.streamQualityName()) != null },
        resolve = { who.resolve(track.videoId, live = false, video = wantVideo) },
    )
}
