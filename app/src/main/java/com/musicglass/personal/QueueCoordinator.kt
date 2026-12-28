package com.musicglass.personal

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.metrolist.innertubex.sabr.SabrBootstrap
import com.metrolist.innertubex.sabr.requireAllowedSabrUrl
import kotlinx.coroutines.CancellationException
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** True while the service itself changes play/pause, so that is not read as the user pressing a button. Main thread. */
internal class InternalChange {
    var active = false
    inline fun <T> run(block: () -> T): T { val was = active; active = true; try { return block() } finally { active = was } }
}

/** 5.8.2: the one compiled form of an 11-character video id; every check of one uses it. */
internal val PLAYABLE_ID = Regex("[A-Za-z0-9_-]{11}")

/** A whole new queue built off main (2.1): its songs and their entries, and how the request asked for it to start. */
internal class PreparedQueue(val tracks: List<ProviderTrack>, val items: List<MediaItem>, val index: Int,
    val shuffle: Boolean, val title: String, val autoplay: Boolean, val automatic: Boolean, val growing: String? = null,
    /** Wi-Fi sync handoff (Phase 3): where the chosen song starts, and the repeat mode the other device had. */
    val startPositionMs: Long = 0, val repeat: Int = Player.REPEAT_MODE_OFF)
internal val STREAM_HEADERS = setOf("user-agent", "accept", "accept-language", "referer", "origin")
private fun providerMediaHost(uri: Uri) = uri.scheme == "https" && (uri.host == "googlevideo.com" || uri.host.orEmpty().endsWith(".googlevideo.com"))

/** A stream the app resolved itself and now asks the service to play. */
internal class ProviderStreamRequest(val track: ProviderTrack, val stream: ProviderStream)

/**
 * Reads and checks a request to play a resolved stream. Null when any part of it is not what the app itself would
 * send: a media address outside the provider's media hosts, a malformed identifier, or a SABR selection that was not
 * registered for this video.
 */
internal fun providerStreamRequest(args: Bundle): ProviderStreamRequest? {
    val url = args.getString("url").orEmpty()
    val sabrKey = args.getString("sabrKey")
    val bootstrap = sabrKey?.let(SabrPlaybackRegistry::take)
    if (sabrKey != null && bootstrap == null) return null
    if (bootstrap == null && !providerMediaHost(Uri.parse(url))) return null
    val videoId = args.getString("videoId").orEmpty()
    if (!videoId.matches(PLAYABLE_ID)) return null
    val streamVideoId = args.getString("streamVideoId") ?: videoId
    if (!streamVideoId.matches(PLAYABLE_ID)) return null
    if (bootstrap != null && (bootstrap.videoId != streamVideoId || runCatching { requireAllowedSabrUrl(bootstrap.serverAbrStreamingUrl) }.isFailure)) return null
    val track = ProviderTrack(videoId, args.getString("title").orEmpty().take(180),
        args.getString("artist").orEmpty().take(180), validProviderArtworkUrl(args.getString("artworkUrl")),
        args.getString("artistId"), args.getString("albumId"), args.getString("album").orEmpty().take(180), args.getBoolean("live"), args.getBoolean("music", true), watch = args.getBoolean(WATCH_ITEM), short = args.getBoolean("short"))
    val headers = args.getBundle("headers")?.keySet()?.associateWith { key ->
        args.getBundle("headers")?.getString(key).orEmpty()
    }.orEmpty().filterKeys { it.lowercase() in STREAM_HEADERS }
    val videoBootstrap = args.getString("sabrVideoKey")?.let(SabrPlaybackRegistry::take)
    val videoUrl = args.getString("videoUrl")
    if (videoBootstrap != null && (videoBootstrap.videoId != streamVideoId || runCatching { requireAllowedSabrUrl(videoBootstrap.serverAbrStreamingUrl) }.isFailure)) return null
    if (videoUrl != null && videoBootstrap == null && !providerMediaHost(Uri.parse(videoUrl))) return null
    return ProviderStreamRequest(track, ProviderStream(url, headers, args.getString("mimeType"), bootstrap, args.getString("profileId"), videoUrl, args.getString("videoMimeType"), videoBootstrap, sourceVideoId = streamVideoId,
        itag = args.getInt("itag"), bitrate = args.getInt("bitrate"), includesVideo = args.getBoolean("includesVideo")))
}

/**
 * What is in the queue and why: the entries the user chose, the recommendations added after them, and the streams
 * resolved for entries so far. Builds the queue's items and applies the commands that replace or extend it. Owned by
 * the playback service; everything here runs on the main thread except the stream maps, which loader threads read.
 * It does not decide retries (RecoveryCoordinator) or store anything (PlaybackPersistence).
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
internal class QueueCoordinator(private val context: Context, private val scope: CoroutineScope, private val provider: YouTubeMusicProvider,
    private val sessions: SessionCoordinator, private val offline: OfflineMusicStore, private val events: PlaybackEventLog,
    private val order: PlaybackCommandOrder, private val audio: AudioTransitionCoordinator, private val persistence: () -> PlaybackPersistence,
    private val selfChange: InternalChange, private val player: () -> Player?, private val onReset: () -> Unit) {
    /** The item this class put in place of a failed one. Its arrival is not a new play. */
    var replacement: MediaItem? = null
    /** Entries added by recommendations. Only these may be passed over when they cannot be played. */
    private val autoEntries = ConcurrentHashMap.newKeySet<String>()
    /** The stream resolved for each queue entry, by entry id (4.2): not by the whole MediaItem, whose hash covers its metadata. */
    private val resolvedStreams = ConcurrentHashMap<String, ProviderStream>()
    private var radioJob: Job? = null
    /** Changes whenever the queue is replaced; work started for an earlier queue must not touch this one. */
    var generation = 0
        private set
    var radioSeed: String? = null
        private set
    private var radioContinuation: String? = null
    /** YouTube Music gave its last page of recommendations for this queue (Q18-096). */
    private var radioEnded = false
    private val candidates = ArrayDeque<ProviderTrack>()
    /** The mixes offered with [radioSeed], the one the queue goes on with (null: the whole of it), and the one being loaded. */
    private var mixes = emptyList<QueueMix>()
    private var mix: QueueMix? = null
    private var wanted: QueueMix? = null
    /** The mixes are being read; and more songs were asked for meanwhile, which follow then. */
    private var reading: Job? = null
    private var moreWanted = false
    val radioMix: String? get() = mix?.encode()
    private val queuedIds = linkedSetOf<String>()
    private val streamHeaders = ConcurrentHashMap<String, Map<String, String>>()
    private val sabrSelections = ConcurrentHashMap<String, SabrBootstrap>()
    /** What one built copy of an entry holds (4.2), by slot: the entry id, or the entry id and ":tail" for a crossfade's copy. */
    private class Held(val sabrKeys: List<String>, val headerUris: List<String>)
    private val held = ConcurrentHashMap<String, Held>()
    /** How many built copies use each header address: a main copy and its crossfade copy can share one. */
    private val headerUses = ConcurrentHashMap<String, Int>()
    /** Queue entries whose audio was last opened from a download rather than from the provider. */
    private val downloadServed = ConcurrentHashMap.newKeySet<String>()

    /** Feature 5: the entry the user picked to start this queue; it plays even when on the never-play list (Q5). */
    private var chosenEntry: String? = null
    fun isAutomatic(entry: String) = entry in autoEntries
    private fun streamKey(item: MediaItem) = item.entryId().ifEmpty { "item:${item.mediaId}" }
    fun streamFor(item: MediaItem): ProviderStream? = resolvedStreams[streamKey(item)]
    fun remember(item: MediaItem, stream: ProviderStream) { resolvedStreams[streamKey(item)] = stream }
    fun headersFor(uri: String): Map<String, String> = streamHeaders[uri].orEmpty()
    fun sabrSelection(key: String): SabrBootstrap? = sabrSelections[key]
    fun servedFromDownload(entry: String, served: Boolean) { if (served) downloadServed.add(entry) else downloadServed.remove(entry) }
    fun isServedFromDownload(entry: String) = entry in downloadServed

    fun newEntryId() = UUID.randomUUID().toString()
    /** A replacement for an entry already queued keeps that entry's identifier. */
    fun keepEntry(item: MediaItem?) = item?.entryId()?.takeIf { it.isNotEmpty() } ?: newEntryId()

    fun trackFromItem(item: MediaItem): ProviderTrack {
        val m = item.mediaMetadata; val e = m.extras
        return ProviderTrack(item.mediaId.removePrefix("yt:"), m.title?.toString().orEmpty(), m.artist?.toString().orEmpty(),
            m.artworkUri?.toString(), e?.getString("artistId"), e?.getString("albumId"), m.albumTitle?.toString().orEmpty(), e?.getBoolean("live") == true, e?.getBoolean("music", true) != false, m.durationMs, watch = isWatch(item), short = e?.getBoolean("short") == true)
    }
    /** An entry whose stream is looked up only when the player reaches it. */
    fun catalogItem(track: ProviderTrack, entryId: String = newEntryId(), automatic: Boolean = false): MediaItem =
        buildCatalogItem(track, entryId, offline.indexedArtwork(offline.currentScope, track.videoId), automatic)
    /** Any thread: [catalogItem] with the downloaded artwork already looked up. Touches no store and no coordinator state. */
    fun buildCatalogItem(track: ProviderTrack, entryId: String, artwork: File?, automatic: Boolean = false): MediaItem = MediaItem.Builder().setMediaId(mediaIdOf(track.videoId))
        .setUri("catalog://${track.videoId}").setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist)
            .setAlbumTitle(track.album).setArtworkUri(artwork?.let(Uri::fromFile) ?: validProviderArtworkUrl(track.artworkUrl)?.let(Uri::parse))
            .setDurationMs(track.durationMs)
            .setExtras(Bundle().apply { putString(ENTRY_ID, entryId); putString("artistId", track.artistId); putString("albumId", track.albumId); putBoolean("live", track.isLive); putBoolean("video", track.watch && ownServer(track.videoId)); if (track.watch) putBoolean(WATCH_ITEM, true); putBoolean("music", track.isMusic); putBoolean(AUTOMATIC, automatic) }).build()).build()
    /** An entry with its stream. The stream's address and headers stay in this process and are never saved. */
    fun providerItem(listedTrack: ProviderTrack, stream: ProviderStream, entryId: String = newEntryId(), tail: Boolean = false): MediaItem {
        val track = resolvedPlaybackTrack(listedTrack, stream)
        // A copy built again for the same slot (a recovery, a re-prepare) replaces the older copy's keys (4.2).
        val slot = if (tail) "$entryId:tail" else entryId
        release(slot)
        val sabrKeys = ArrayList<String>(2); val headerUris = ArrayList<String>(2)
        fun sabr(bootstrap: SabrBootstrap, fixed: String? = null) = (fixed ?: UUID.randomUUID().toString()).also { sabrSelections[it] = bootstrap; sabrKeys += it }
        fun headers(uri: Uri) { val text = uri.toString(); streamHeaders[text] = stream.headers.filterKeys { it.lowercase() in STREAM_HEADERS }
            headerUses.merge(text, 1, Int::plus); headerUris += text }
        val uri = stream.sabrBootstrap?.let { Uri.parse("sabr://${sabr(it)}") } ?: Uri.parse(stream.url)
        headers(uri)
        // A Short's picture keeps one name, the one its warm-fetch (ShortVideoWarm) also knows it by: opening it reads what is already on its way.
        val videoUri = stream.sabrVideoBootstrap?.let { b -> Uri.parse("sabrvideo://${sabr(b, if (track.short) ShortVideoWarm.key(track.videoId) else null)}") } ?: stream.videoUrl?.let(Uri::parse)
        videoUri?.let(::headers)
        held[slot] = Held(sabrKeys, headerUris)
        val extra = Bundle().apply { if (track.watch) putBoolean(WATCH_ITEM, true); if (track.short) putBoolean("short", true); putString(ENTRY_ID, entryId); putString("videoUri", videoUri?.toString()); putString("videoMimeType", stream.videoMimeType); putBoolean("video", videoUri != null || stream.includesVideo); putString("artistId", track.artistId); putString("albumId", track.albumId); putBoolean("live", track.isLive); putString("profileId", stream.profileId); putString("sourceVideoId", stream.sourceVideoId ?: track.videoId); putBoolean("music", track.isMusic); putInt("itag", stream.itag); putInt("bitrate", stream.bitrate); putBoolean(AUTOMATIC, entryId in autoEntries) }
        val hls = stream.mimeType?.contains("mpegurl", true) == true
        // HLS forbids MediaItem custom cache keys; live/video also bypass the audio cache.
        val cacheKey = if (!hls && !track.isLive && !stream.includesVideo && videoUri == null)
            stream.cachedKey ?: audioStreamCacheKey(if (track.watch) cacheScope(Edition.watchProvider(context, provider), provider, offline.currentScope) else offline.currentScope, stream.sourceVideoId ?: track.videoId, stream.itag,
                stream.mimeType, stream.bitrate, stream.sabrBootstrap != null) else null
        return MediaItem.Builder().setMediaId("yt:${track.videoId}").setUri(uri).setCustomCacheKey(cacheKey)
            .apply { if (hls) setMimeType(MimeTypes.APPLICATION_M3U8) }
            .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album)
                .setArtworkUri(validProviderArtworkUrl(track.artworkUrl)?.let(Uri::parse)).setDurationMs(track.durationMs).setExtras(extra).build()).build()
            .also { resolvedStreams[entryId] = stream; audio.learnLoudness(it, stream.loudnessDb) }
    }
    /** The outgoing song's copy for a crossfade: its resolved stream when there is one. */
    fun tailItem(item: MediaItem): MediaItem = resolvedStreams[streamKey(item)]?.let { providerItem(trackFromItem(item), it, keepEntry(item), tail = true) } ?: item
    /** The crossfade let its copy of [item] go: that copy's keys go with it. */
    fun tailReleased(item: MediaItem) { release("${keepEntry(item)}:tail") }

    /** Forgets one built copy's keys. A SABR reader already open keeps its bootstrap by reference. */
    private fun release(slot: String) {
        val gone = held.remove(slot) ?: return
        gone.sabrKeys.forEach { key -> sabrSelections.remove(key); SabrAcquisitions.close("sabr:$key"); SabrAcquisitions.close("sabrvideo:$key") }
        gone.headerUris.forEach { uri -> headerUses.compute(uri) { _, uses -> if (uses == null || uses <= 1) { streamHeaders.remove(uri); null } else uses - 1 } }
    }

    /**
     * Main thread, when the timeline changes (4.2): entries no longer in the player give back their streams and keys at
     * once, rather than at the next new queue. Crossfade copies are released by the crossfade. Returns how many went.
     */
    fun trim(player: Player): Int {
        val keep = HashSet<String>(player.mediaItemCount * 2)
        for (i in 0 until player.mediaItemCount) keep += player.getMediaItemAt(i).entryId()
        var released = 0
        for (slot in held.keys) if (!slot.endsWith(":tail") && slot !in keep) { release(slot); released++ }
        resolvedStreams.keys.retainAll { it in keep || it.startsWith("item:") }
        return released
    }
    /** For the event log and tests: copies held, SABR keys, header addresses. */
    fun heldCounts() = Triple(held.size, sabrSelections.size, streamHeaders.size)

    /** Ends recommendations and forgets what was resolved for the queue. Retries in progress end with it. */
    /** The queue's order: shuffle once, and where a song the user adds goes. */
    val queueOrder = QueueOrder()
    fun reset() {
        queueOrder.forget()
        replacement = null; resolvedStreams.clear(); downloadServed.clear()
        onReset(); autoEntries.clear(); chosenEntry = null
        generation++; radioJob?.cancel(); radioJob = null; radioSeed = null; radioContinuation = null; radioEnded = false; candidates.clear()
        mixes = emptyList(); mix = null; wanted = null; reading = null; moreWanted = false
        player()?.setPlaylistMetadata(MediaMetadata.EMPTY)
    }
    /** [reset], and the addresses handed to the player for the old queue stop being answerable. */
    /**
     * 4.3.2: the request id of a collection that was started before all its pages had loaded. Its later pages may
     * be appended only while the queue is still the one that request installed; any other new queue clears it.
     */
    var growingCollection: String? = null; private set

    fun resetForNewQueue(keepQueuedIds: Boolean = false) {
        growingCollection = null
        reset(); sabrSelections.clear(); streamHeaders.clear(); held.clear(); headerUses.clear(); SabrAcquisitions.closeAll()
        if (!keepQueuedIds) queuedIds.clear()
    }

    /** Releases outgoing stream slots after [Player.setMediaItems] has detached the previous media sources. */
    private fun releaseOldSlots(slots: List<String>) {
        slots.forEach(::release)
        if (held.isEmpty()) { sabrSelections.clear(); streamHeaders.clear(); headerUses.clear(); SabrAcquisitions.closeAll() }
    }

    /** Loads an owner's saved queue paused. Never starts playback. */
    fun restore(player: Player, stored: StoredSnapshot) {
        val saved = stored.snapshot
        val items = saved.queue.map { q -> if (fromCatalog(q.mediaId)) catalogItem(ProviderTrack(q.mediaId.removePrefix("yt:"),
            q.title, q.artist, q.artworkUrl, q.artistId, q.albumId, q.album, q.live, q.music, q.durationMs.takeIf { it > 0 }), automatic = q.automatic)
            .also { if (q.automatic) autoEntries.add(it.entryId()) } else MediaItem.Builder().setMediaId(q.mediaId).setUri(q.localUri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(q.title).setArtist(q.artist).setAlbumTitle(q.album).setExtras(Bundle().apply { putString(ENTRY_ID, newEntryId()) }).build()).build() }
        // The selected song carries its saved length: nothing is prepared before Play, so the player has none (Q18-019).
        val shown = items.mapIndexed { i, item -> if (i != saved.index || saved.durationMs <= 0) item
            else item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setDurationMs(saved.durationMs).build()).build() }
        player.setMediaItems(shown, saved.index, saved.positionMs)
        queueOrder.loaded(saved.shuffle)
        player.shuffleModeEnabled = saved.shuffle; player.repeatMode = saved.repeat; player.playWhenReady = false
        radioSeed = saved.radioSeed; mix = QueueMix.decode(saved.radioMix).takeIf { Edition.queueMixes && radioSeed != null }; queuedIds.addAll(saved.queue.filter { fromCatalog(it.mediaId) }.map { it.mediaId.removePrefix("yt:") })
        player.setPlaylistMetadata(MediaMetadata.Builder().setTitle(saved.collectionTitle).setSubtitle(if (radioSeed == null) "Album order" else string(R.string.restored_queue_paused)).build())
        events.append("session_restored count=${items.size} index=${saved.index}")
        persistence().adopt(stored.ownerKey)
    }
    /** The other side of the app is open: what plays stops and leaves the player. Listen's queue is saved first, to come back paused. */
    fun clearForSide(player: Player) {
        val saved = persistence().capture(player); audio.cancelBlend(); player.pause()
        saved?.let(persistence()::keep); persistence().release()
        resetForNewQueue(); player.stop(); player.clearMediaItems(); events.append("side_left saved=${saved != null}")
    }
    /** The user asked for the saved queue of the owner they are in. It replaces the player's queue, paused. */
    fun replaceWithSaved(player: Player, stored: StoredSnapshot) {
        audio.cancelBlend(); player.stop(); resetForNewQueue()
        restore(player, stored)
    }

    /** A queue of catalog entries from the app: a whole collection, one entry to add, or a replacement for the selected one. */
    fun playCatalogQueue(player: Player, args: Bundle, saved: PlaybackSnapshot?, ticket: PlaybackCommandOrder.Ticket, stale: () -> Boolean): SessionResult {
        if (stale() || order.superseded(ticket)) return SessionResult(SessionError.INFO_CANCELLED)
        if (saved == null || saved.queue.any { !fromCatalog(it.mediaId) }) return SessionResult(SessionError.ERROR_BAD_VALUE)
        val tracks = saved.queue.map { q -> ProviderTrack(q.mediaId.removePrefix("yt:"), q.title, q.artist, q.artworkUrl, q.artistId, q.albumId, q.album, q.live, q.music, q.durationMs.takeIf { it > 0 }, watch = q.watch) }
        if (tracks.any { !playableId(it.videoId) }) return SessionResult(SessionError.ERROR_BAD_VALUE)
        if (args.containsKey("appendTo")) {
            // 4.3.2: the rest of a collection that started playing from its loaded part. Dropped when the queue has
            // been replaced since (another play, an account switch, a car queue): it belongs to that request only.
            val request = args.getString("appendTo")
            if (request == null || request != growingCollection || player.mediaItemCount == 0) {
                events.append("collection_append_dropped count=${tracks.size}")
                return SessionResult(SessionError.INFO_CANCELLED)
            }
            // Every occurrence keeps its own entry, as in the loaded part: a duplicate on page three is appended too.
            val items = tracks.map { catalogItem(it) }
            queuedIds.addAll(tracks.map { it.videoId })
            player.addMediaItems(player.mediaItemCount, items)
            if (args.getBoolean("last")) growingCollection = null
            events.append("collection_appended count=${tracks.size}")
            persistence().save(player)
            return SessionResult(SessionResult.RESULT_SUCCESS)
        }
        if (args.containsKey("enqueueNext") && tracks.size > 1 && player.mediaItemCount > 0) {
            // Feature 22: each song not already queued goes in after the last one the user added next, in the
            // order given; the current song and the rest of the queue stay where they are.
            // The queue is read once: each song is then checked in constant time, and a song that repeats one
            // earlier in the same batch is refused as the single-song path would refuse it.
            val ids = HashSet<String>(); val recordings = HashSet<String>()
            for (i in 0 until player.mediaItemCount) { val item = player.getMediaItemAt(i); ids += item.mediaId; recordings += item.recordingKey() }
            val fresh = tracks.filter { ids.add(mediaIdOf(it.videoId)) && recordings.add(it.recordingKey()) }
            val items = fresh.map { catalogItem(it) }
            if (items.isNotEmpty()) {
                queuedIds.addAll(fresh.map { it.videoId })
                player.addMediaItems(queueOrder.nextSlot(player), items); items.forEach(queueOrder::userAdded)
            }
            events.append("batch_play_next count=${fresh.size}")
            return SessionResult(SessionResult.RESULT_SUCCESS)
        }
        if (args.containsKey("enqueueNext") && tracks.size == 1 && player.mediaItemCount > 0) {
            val track = tracks[0]; val existing = indexOfRecording(player, track)
            // Feature 26: Undo puts a removed song back at the row it left.
            val insertAt = args.getInt("insertAt", -1)
            if (existing == null) { queuedIds.add(track.videoId); val item = catalogItem(track)
                if (insertAt >= 0) player.addMediaItem(insertAt.coerceAtMost(player.mediaItemCount), item)
                else { player.addMediaItem(queueOrder.nextSlot(player), item); queueOrder.userAdded(item) } }
            else if (insertAt < 0) {
                // Owner, 13 Nov: Add to queue on a song already queued moves it to play right after the current one.
                val current = player.currentMediaItemIndex
                val target = playNextIndex(existing, current)
                if (target != null) {
                    if (target != existing) player.moveMediaItem(existing, target)
                    // Now the user's choice: no longer a recommendation passed over when it cannot play.
                    val moved = player.getMediaItemAt(target); autoEntries.remove(moved.entryId()); queueOrder.userAdded(moved)
                    events.append("queued_song_moved_next")
                    persistence().save(player)
                }
            }
            return SessionResult(SessionResult.RESULT_SUCCESS)
        }
        if (args.containsKey("replacePosition") && tracks.size == 1 && player.mediaItemCount > 0) {
            // Meant for the entry that was selected when it was asked for; the user has since moved on.
            args.getString("expectedEntry")?.let { if (it != player.currentMediaItem?.entryId()) return SessionResult(SessionError.INFO_CANCELLED) }
            val index = player.currentMediaItemIndex; val wants = player.playWhenReady
            player.replaceMediaItem(index, catalogItem(tracks[0], keepEntry(player.currentMediaItem))); player.seekTo(index, args.getLong("replacePosition")); player.prepare(); player.playWhenReady = wants
            return SessionResult(SessionResult.RESULT_SUCCESS)
        }
        return install(player, prepareCatalogQueue(saved, args, offline.currentScope) ?: return SessionResult(SessionError.ERROR_BAD_VALUE), ticket, stale)
    }

    /**
     * Any thread (2.1): a whole new queue, its songs checked and its entries built, ready for [install]. Touches no
     * Player and no coordinator state; [scope] is the account read on main before the hop. Null rejects the request,
     * as one bad entry always has: nothing is silently dropped.
     */
    fun prepareCatalogQueue(saved: PlaybackSnapshot, args: Bundle, scope: String): PreparedQueue? {
        if (saved.queue.any { !fromCatalog(it.mediaId) }) return null
        val tracks = saved.queue.map { q -> ProviderTrack(q.mediaId.removePrefix("yt:"), q.title, q.artist, q.artworkUrl, q.artistId, q.albumId, q.album, q.live, q.music, q.durationMs.takeIf { it > 0 }, watch = q.watch) }
        if (tracks.any { !playableId(it.videoId) }) return null
        val items = tracks.map { buildCatalogItem(it, newEntryId(), offline.indexedArtwork(scope, it.videoId)) }
        return PreparedQueue(tracks, items, saved.index, saved.shuffle, saved.collectionTitle, args.getBoolean("autoplay", true), args.getBoolean("automatic"),
            growing = args.getString("growing"), startPositionMs = args.getLong("startPosition").coerceAtLeast(0),
            repeat = args.getInt("repeat", Player.REPEAT_MODE_OFF).takeIf { it in Player.REPEAT_MODE_OFF..Player.REPEAT_MODE_ALL } ?: Player.REPEAT_MODE_OFF)
    }

    /** Any thread: [tracks] as a whole new queue that plays at once, asked for by a home widget. One song goes on with its radio. */
    fun prepareTracks(tracks: List<ProviderTrack>, title: String, scope: String): PreparedQueue { val playable = tracks.filter { it.videoId.matches(PLAYABLE_ID) }
        return PreparedQueue(playable, playable.map { buildCatalogItem(it, newEntryId(), offline.indexedArtwork(scope, it.videoId)) }, 0, shuffle = false, title, autoplay = true, automatic = playable.size == 1) }

    /** Main thread: puts a [prepareCatalogQueue] result on the player. Only checks and player changes are left here. */
    fun install(player: Player, prepared: PreparedQueue, ticket: PlaybackCommandOrder.Ticket, stale: () -> Boolean): SessionResult {
        if (stale() || order.superseded(ticket)) return SessionResult(SessionError.INFO_CANCELLED)
        val items = prepared.items; val tracks = prepared.tracks
        val shouldPlay = order.autoplay(ticket, prepared.autoplay)
        audio.cancelBlend()
        val oldSlots = if (shouldPlay) held.keys.toList() else emptyList()
        if (shouldPlay) {
            // Keep MediaCodec and AudioTrack warm across song switches; detach outgoing SABR/header slots right after setMediaItems().
            growingCollection = null; reset(); queuedIds.clear()
        } else {
            player.stop(); resetForNewQueue()
        }
        // Shuffled once, here: the list is the play order from now on, with the chosen song first.
        queueOrder.loaded(prepared.shuffle, if (prepared.shuffle) items.map { it.entryId() } else null)
        player.shuffleModeEnabled = prepared.shuffle; player.repeatMode = prepared.repeat
        queuedIds.addAll(tracks.map { it.videoId })
        // Media3's own share of the main thread, recorded apart from the app's.
        PerfTrace.block("queue_set_items") {
            if (prepared.shuffle) player.setMediaItems(shuffledAround(items, prepared.index), 0, prepared.startPositionMs) else player.setMediaItems(items, prepared.index, prepared.startPositionMs) }
        if (shouldPlay) releaseOldSlots(oldSlots)
        chosenEntry = player.currentMediaItem?.entryId()
        growingCollection = prepared.growing
        // YouTube's radio for an episode is songs that have nothing to do with it.
        if (prepared.automatic) tracks.firstOrNull()?.takeIf { !it.isLive && it.isMusic && !ownServer(it.videoId) }?.let { radioSeed = it.videoId }
        player.setPlaylistMetadata(MediaMetadata.Builder().setTitle(prepared.title).setSubtitle(if (prepared.title.isBlank()) "Album order" else "Collection order").build())
        // A pause made after this was asked for wins: the queue loads, silent.
        if (shouldPlay) { player.prepare(); player.play() } else player.playWhenReady = false
        persistence().save(player); events.append("album_queue_selected count=${tracks.size}")
        return SessionResult(SessionResult.RESULT_SUCCESS)
    }

    /** Feature 14: a queue chosen in the car replaces the current one; the session sets the returned items on the player. */
    fun carQueue(player: Player, tracks: List<ProviderTrack>): List<MediaItem> {
        audio.cancelBlend(); player.stop(); resetForNewQueue()
        queueOrder.loaded(false)
        player.shuffleModeEnabled = false; player.repeatMode = Player.REPEAT_MODE_OFF
        queuedIds.addAll(tracks.map { it.videoId })
        events.append("car_queue_selected count=${tracks.size}")
        return tracks.map { catalogItem(it) }
    }

    /** Feature 14: a song the car adds to the queue. */
    fun carItem(track: ProviderTrack): MediaItem { queuedIds.add(track.videoId); return catalogItem(track) }

    /** One on-device file replaces the queue. The caller has checked that the file may be read. */
    fun playLocal(player: Player, item: MediaItem, ticket: PlaybackCommandOrder.Ticket): SessionResult {
        resetForNewQueue(keepQueuedIds = true)
        player.setMediaItem(item)
        player.repeatMode = Player.REPEAT_MODE_OFF
        player.prepare()
        if (order.autoplay(ticket, true)) player.play() else player.playWhenReady = false
        events.append("local_audio_selected")
        return SessionResult(SessionResult.RESULT_SUCCESS)
    }

    /** A resolved stream from the app: replaces the selected entry, joins the queue, or starts a new queue with recommendations. */
    fun playProviderStream(player: Player, args: Bundle, request: ProviderStreamRequest, ticket: PlaybackCommandOrder.Ticket, stale: () -> Boolean): SessionResult {
        val track = request.track; val stream = request.stream; val videoId = track.videoId
        if (stale()) return SessionResult(SessionError.INFO_CANCELLED)
        if (args.getBoolean("replaceCurrent") && player.mediaItemCount > 0) {
            args.getString("expectedEntry")?.let { if (it != player.currentMediaItem?.entryId()) return SessionResult(SessionError.INFO_CANCELLED) }
            val index = player.currentMediaItemIndex; val wants = player.playWhenReady
            player.replaceMediaItem(index, providerItem(track, stream, keepEntry(player.currentMediaItem))); player.seekTo(index, args.getLong("position").coerceAtLeast(0))
            player.prepare(); player.playWhenReady = wants
        } else if (args.getBoolean("enqueue") && player.mediaItemCount > 0) {
            val existing = indexOfRecording(player, track)
            if (existing != null) return SessionResult(SessionResult.RESULT_SUCCESS)
            val item = providerItem(track, stream)
            queuedIds.add(videoId); player.addMediaItem(queueOrder.nextSlot(player), item); queueOrder.userAdded(item)
        } else {
            resetForNewQueue()
            queuedIds.add(videoId)
            player.setMediaItem(providerItem(track, stream).also { chosenEntry = it.entryId() }, if (track.isLive) androidx.media3.common.C.TIME_UNSET else args.getLong("position", 0L).coerceAtLeast(0))
            player.repeatMode = Player.REPEAT_MODE_OFF; player.prepare()
            if (order.autoplay(ticket, true)) player.play() else player.playWhenReady = false
            events.append("provider_stream_selected")
            if (!track.isLive && track.isMusic) { radioSeed = videoId; replenish(player) }
        }
        return SessionResult(SessionResult.RESULT_SUCCESS)
    }

    /** Where the same video or the same recording already is in the queue. */
    private fun indexOfRecording(player: Player, track: ProviderTrack) = (0 until player.mediaItemCount).firstOrNull {
        val item = player.getMediaItemAt(it); val m = item.mediaMetadata
        sameRecording(item.mediaId, m.title?.toString(), m.artist?.toString(), track)
    }
    private fun status(player: Player, loading: Boolean, message: String) {
        say(player, MediaMetadata.Builder().setSubtitle(message), loading)
    }
    /** Extras alone do not make a difference to the player, so the mix in use is written where it does. */
    private fun say(player: Player, about: MediaMetadata.Builder, loading: Boolean) {
        val extras = mixExtras(loading)
        player.setPlaylistMetadata(about.setExtras(extras).setDescription(extras.getStringArrayList("mixes")?.let { "${extras.getString("mix")} $it" }).build())
    }
    private fun mixExtras(loading: Boolean) = Bundle().apply {
        putBoolean("queueLoading", loading)
        if (mixes.isEmpty()) return@apply
        val now = wanted ?: mix ?: mixes.first(QueueMix::whole)
        // A mix from a saved queue may no longer be among those offered; it stays on the list while it is in use.
        putStringArrayList("mixes", ArrayList((mixes.map(QueueMix::title) + now.title).distinct())); putString("mix", now.title)
    }
    private fun playable(player: Player, tracks: List<ProviderTrack>, leaving: Set<Int> = emptySet()): List<ProviderTrack> {
        val staying = (0 until player.mediaItemCount).filter { it !in leaving }.map(player::getMediaItemAt)
        val never = NeverPlayStore.get(context).set(offline.currentScope)
        val taken = queuedIds - leaving.map { player.getMediaItemAt(it).mediaId.removePrefix("yt:") }.toSet() + NotInterestedStore.get(context).keys
        return queueCandidates(tracks, taken, staying.mapTo(HashSet()) { it.recordingKey() }).filterNot { never.blocks(it.videoId, it.artistId) }
    }
    /** Where the songs autoplay added after the one playing are. */
    private fun added(player: Player) = (player.currentMediaItemIndex + 1 until player.mediaItemCount).filter { player.getMediaItemAt(it).entryId() in autoEntries }.toSet()

    /** The queue was opened: a queue that was restored has not been told its mixes yet. */
    fun readMixes(player: Player) {
        val seed = radioSeed ?: return
        if (!Edition.queueMixes || mixes.isNotEmpty() || radioJob?.isActive == true) return
        val started = generation; val owner = sessions.capture()
        moreWanted = false
        reading = scope.launch {
            try {
                val page = provider.upNext(seed, null, null).getOrThrow()
                if (started != generation || !sessions.accepts(owner)) return@launch
                mixes = page.mixes
                if (mix == null && radioContinuation == null && !radioEnded && candidates.isEmpty()) {
                    radioContinuation = page.next; radioEnded = page.next == null; candidates.addAll(playable(player, page.tracks))
                }
                if (mixes.isNotEmpty()) say(player, player.playlistMetadata.buildUpon(), false)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* The queue is as good as before; the next opening asks again. */ }
            if (started == generation && moreWanted) { radioJob = null; reading = null; replenish(player, onDemand = true) }
        }
        radioJob = reading
    }

    /**
     * Goes on with the mix called [title]. The songs autoplay added after the one playing stay until the new ones are
     * here, so a lost connection takes nothing away; the ones the user chose stay in any case. A song that left can
     * come back with another mix.
     */
    fun chooseMix(player: Player, title: String) {
        val seed = radioSeed ?: return
        val next = mixes.firstOrNull { it.title == title } ?: return
        if (next == (wanted ?: mix ?: mixes.first(QueueMix::whole))) return
        radioJob?.cancel(); reading = null; wanted = next
        val by = next.takeUnless(QueueMix::whole)
        val started = generation; val owner = sessions.capture()
        status(player, true, string(R.string.finding_more_music_on_youtube_music))
        radioJob = scope.launch {
            try {
                var token: String? = null; var pages = 0; var found = emptyList<ProviderTrack>()
                do {
                    val page = provider.upNext(seed, token, by).getOrThrow(); pages++
                    if (started != generation || !sessions.accepts(owner)) return@launch
                    if (page.mixes.isNotEmpty()) mixes = page.mixes
                    token = page.next; found = playable(player, page.tracks, added(player))
                } while (found.isEmpty() && token != null && pages < 3)
                wanted = null
                if (found.isEmpty()) return@launch status(player, false, string(R.string.no_more_playable_recommendations_right_now))
                mix = by; radioContinuation = token; radioEnded = token == null; candidates.clear(); candidates.addAll(found)
                for (index in added(player).sortedDescending()) {
                    val item = player.getMediaItemAt(index)
                    player.removeMediaItem(index); autoEntries.remove(item.entryId()); queuedIds.remove(item.mediaId.removePrefix("yt:"))
                }
                take(player)
                status(player, false, string(R.string.music_from_youtube_music))
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (started == generation) { wanted = null; status(player, false, string(R.string.couldn_t_load_recommendations_your_current_s)) } }
        }
    }
    /** Puts up to six of the [candidates] at the end of the queue; how many. */
    private fun take(player: Player): Int {
        var added = 0; var attempted = 0
        while (candidates.isNotEmpty() && added < 6 && attempted < 12) {
            val track = candidates.removeFirst(); attempted++
            val key = track.recordingKey()
            if (track.videoId in queuedIds || (0 until player.mediaItemCount).any { player.getMediaItemAt(it).recordingKey() == key }) continue
            queuedIds.add(track.videoId)
            player.addMediaItem(catalogItem(track, automatic = true).also { autoEntries.add(it.entryId()) }); added++
        }
        return added
    }
    /**
     * Adds recommendations when a queue that was started from one song is close to its end, or at once when the open
     * queue was scrolled to its last song ([onDemand], Q18-096).
     */
    fun replenish(player: Player, onDemand: Boolean = false) {
        val seed = radioSeed ?: return
        if (onDemand && reading?.isActive == true) { moreWanted = true; return }
        if (!radioShouldExtend(onDemand, player.playbackState == Player.STATE_READY, player.isPlaying,
                player.mediaItemCount - player.currentMediaItemIndex, player.mediaItemCount, radioJob?.isActive == true)) return
        if (radioEnded && candidates.isEmpty()) { if (onDemand) status(player, false, string(R.string.no_more_playable_recommendations_right_now)); return }
        val started = generation; val owner = sessions.capture()
        radioJob = scope.launch {
            status(player, true, string(R.string.finding_more_music_on_youtube_music))
            try {
                // A page with nothing new (after Refresh suggestions, every song on the first page was just taken
                // out) is followed by the next one, up to three.
                var pages = 0
                while (candidates.isEmpty() && pages < 3 && !(radioEnded && pages > 0)) {
                    pages++
                    val page = provider.upNext(seed, radioContinuation, mix).getOrThrow()
                    if (started != generation || !sessions.accepts(owner)) return@launch
                    if (page.mixes.isNotEmpty()) mixes = page.mixes
                    radioContinuation = page.next; radioEnded = page.next == null
                    candidates.addAll(playable(player, page.tracks))
                    if (radioEnded) break
                }
                if (started != generation || !isActive || !sessions.accepts(owner)) return@launch
                val added = take(player)
                status(player, false, if (added > 0) string(R.string.music_from_youtube_music) else string(R.string.no_more_playable_recommendations_right_now))
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (started == generation) status(player, false, string(R.string.couldn_t_load_recommendations_your_current_s)) }
        }
    }

    /** 0.46.0: autoplay's song [entry] now stands among the user's own, so "New ones" leaves it alone and the page lists it as theirs. */
    fun choose(player: Player, entry: String) {
        val index = (player.currentMediaItemIndex + 1 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).entryId() == entry } ?: return
        if (!autoEntries.remove(entry)) return
        val item = player.getMediaItemAt(index)
        val extras = Bundle(item.mediaMetadata.extras ?: Bundle.EMPTY).apply { putBoolean(AUTOMATIC, false) }
        player.replaceMediaItem(index, item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(extras).build()).build())
    }

    /**
     * Owner, 13 Nov: the queue's refresh button. The songs autoplay added after the one playing go; the ones the user
     * chose stay where they are. A fresh batch follows, seeded by the song playing now. Songs taken out stay in
     * [queuedIds], so the new batch does not bring them back. With a mix chosen, the batch is the next of that mix.
     */
    fun refreshSuggestions(player: Player) {
        val current = player.currentMediaItem ?: return
        if (current.mediaMetadata.extras?.getBoolean("live") == true || !current.mediaId.startsWith("yt:")) return
        radioJob?.cancel(); radioJob = null; reading = null; wanted = null
        for (index in player.mediaItemCount - 1 downTo player.currentMediaItemIndex + 1) {
            val entry = player.getMediaItemAt(index).entryId()
            if (entry in autoEntries) { player.removeMediaItem(index); autoEntries.remove(entry) }
        }
        if (mix == null) { radioSeed = current.mediaId.removePrefix("yt:"); radioContinuation = null; radioEnded = false; candidates.clear() }
        else if (radioEnded && candidates.isEmpty()) { radioContinuation = null; radioEnded = false }
        replenish(player, onDemand = true)
    }

    /**
     * Feature 5: when the entry now selected is on the current owner's never-play list, playback moves on to the next
     * one that is not; with none left within [NEVER_PLAY_SKIP_LIMIT] it pauses and says why. The entry the user picked
     * to start the queue plays once (Q5's one-time override); so does anything not from YouTube Music.
     */
    fun passNeverPlay(player: Player) {
        val current = player.currentMediaItem ?: return
        if (current.entryId() == chosenEntry) return
        val never = NeverPlayStore.get(context).set(offline.currentScope)
        if (never.isEmpty) return
        fun blocked(index: Int) = player.getMediaItemAt(index).let { item -> item.mediaId.startsWith("yt:") && item.entryId() != chosenEntry &&
            never.blocks(item.mediaId.removePrefix("yt:"), item.mediaMetadata.extras?.getString("artistId")) }
        val index = player.currentMediaItemIndex
        if (!blocked(index)) return
        val next = neverPlayNext(index, player.mediaItemCount, ::blocked)
        events.append("never_play_skip found=${next >= 0}")
        if (next >= 0) selfChange.run { player.seekTo(next, 0) }
        else { selfChange.run { player.pause() }; status(player, false, string(R.string.never_play_all_blocked)) }
    }

    /** One recovery attempt: loads the entry again, keeping queue order, position and whether the user wants playback. */
    suspend fun reload(entry: String, step: RecoveryStep.Attempt, fault: (MediaItem, Throwable) -> PlaybackFault): AttemptOutcome {
        val player = player() ?: return AttemptOutcome.Obsolete
        val item = player.currentMediaItem?.takeIf { it.entryId() == entry } ?: return AttemptOutcome.Obsolete
        val extras = item.mediaMetadata.extras
        val scheme = item.localConfiguration?.uri?.scheme
        val track = trackFromItem(item)
        val previous = resolvedStreams[streamKey(item)]
        val sourceId = if (track.isLive) track.videoId else extras?.getString("sourceVideoId") ?: previous?.sourceVideoId ?: track.videoId
        val who = providerOf(context, provider, item)
        if (item.mediaId.startsWith("yt:") && step.action != RecoveryAction.Prepare) who.invalidateStream(sourceId)
        if (item.mediaId.startsWith("yt:") && scheme == "file" && step.action != RecoveryAction.Prepare) {
            // A download that could not be read: look the entry up again, which uses the files only when they are complete.
            val fresh = catalogItem(track, keepEntry(item))
            replacement = fresh
            return if (selfChange.run { replaceFailedStream(player, item, fresh) }) AttemptOutcome.Applied else AttemptOutcome.Obsolete
        }
        if (step.action == RecoveryAction.Prepare || !item.mediaId.startsWith("yt:")) {
            selfChange.run { player.prepare() }
            return AttemptOutcome.Applied
        }
        // A catalog entry reaches this point too: its own source only repeats a plain lookup, which could not refresh the
        // attestation or leave out a refused profile. A usable download would have become a file entry already.
        val started = generation
        val video = previous?.includesVideo == true || extras?.getBoolean("video") == true
        return try {
            if (step.action == RecoveryAction.RefreshAttestation) who.invalidateAttestation()
            val stream = who.resolve(sourceId, track.isLive, step.excluded, video = video).getOrThrow()
            if (started != generation || player.currentMediaItem !== item) return AttemptOutcome.Obsolete
            val fresh = providerItem(track, stream, keepEntry(item))
            replacement = fresh
            if (selfChange.run { replaceFailedStream(player, item, fresh, if (track.isLive) androidx.media3.common.C.TIME_UNSET else null) }) AttemptOutcome.Applied else AttemptOutcome.Obsolete
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { AttemptOutcome.Failed(fault(item, e)) }
    }
    /** The entry again with its picture or without it; [forceFresh] drops cached stream and flushes buffer for an immediate quality switch. */
    suspend fun reloadPicture(entry: String, picture: Boolean, forceFresh: Boolean = false): Boolean {
        val player = player() ?: return false; val item = player.currentMediaItem?.takeIf { it.entryId() == entry } ?: return false
        // The one file of the user's own server has both; there is nothing else to ask for.
        if (ownServer(item.mediaId) || Edition.keptHere(item.mediaId)) return true
        val track = trackFromItem(item); val started = generation
        val sourceId = if (track.isLive) track.videoId else item.mediaMetadata.extras?.getString("sourceVideoId") ?: track.videoId
        val who = providerOf(context, provider, item); if (forceFresh) who.invalidateStream(sourceId)
        // Without sound alone Listen and Watch are one playlist: nothing is asked again unless forcing a fresh resolution.
        val same = if (forceFresh) null else streamFor(item)?.takeIf { track.isLive && it.mimeType?.contains("mpegurl", true) == true && !isLiveSound(android.net.Uri.parse(it.url)) && !who.givesLiveSound() }?.copy(includesVideo = picture)
        val stream = same ?: who.resolve(sourceId, track.isLive, video = picture, maxVideoHeight = effectiveVideoSize(PlaybackModes.quality, false).second).getOrNull() ?: return false
        if (started != generation || player.currentMediaItem !== item) return false
        return selfChange.run { replaceFailedStream(player, item, providerItem(track, stream, keepEntry(item)), if (track.isLive) androidx.media3.common.C.TIME_UNSET else null) }
    }
    /** An automatic entry that cannot be played is passed over; one the user chose never is. */
    fun skipUnavailable(entry: String): Boolean {
        val player = player() ?: return false
        if (entry !in autoEntries || player.currentMediaItem?.entryId() != entry || !player.hasNextMediaItem()) return false
        selfChange.run { player.seekToNextMediaItem(); player.prepare() }
        return true
    }
}

/** One recording in the queue: the same video, or the same song by the same main artist from another upload. */
internal fun sameRecording(mediaId: String, title: String?, artist: String?, track: ProviderTrack) =
    mediaId == mediaIdOf(track.videoId) || queueRecordingKey(title, artist, mediaId.removePrefix("yt:")) == track.recordingKey()

internal enum class EnqueueOutcome { Added, MovedNext, Playing }
/**
 * What Add to queue does to [queue] (its song at [current] playing), by the rule the service follows: a recording already
 * queued is never added twice (Q18-018); it moves to play right after the current song instead (owner, 13 Nov), unless
 * it is the song playing.
 */
internal fun enqueueOutcome(queue: List<QueueEntry>, current: Int, track: ProviderTrack): EnqueueOutcome {
    val at = queue.indexOfFirst { sameRecording(it.mediaId, it.title, it.artist, track) }
    return when { at < 0 -> EnqueueOutcome.Added; at == current -> EnqueueOutcome.Playing; else -> EnqueueOutcome.MovedNext }
}
/**
 * Where a queued song at [existing] goes to play right after the song at [current], as Media3's moveMediaItem target;
 * null for the song playing. A song from earlier in the queue lands at [current], since the current song shifts up one.
 */
internal fun playNextIndex(existing: Int, current: Int): Int? = when {
    existing == current -> null
    existing < current -> current
    else -> current + 1
}
/** The notice for [outcome]: it says what happened. */
internal fun enqueueNotice(outcome: EnqueueOutcome) = when (outcome) {
    EnqueueOutcome.MovedNext -> string(R.string.moved_to_play_next)
    EnqueueOutcome.Playing -> string(R.string.already_playing)
    EnqueueOutcome.Added -> string(R.string.added_to_queue)
}
