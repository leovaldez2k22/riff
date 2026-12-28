package com.musicglass.desktop

import kotlinx.coroutines.*

/**
 * Task 13.12 (D34): radio keeps ONE seed for a single-song queue and extends it strictly with that seed's
 * continuation tokens (never reseeding from the tail), buffers surplus candidates across rounds, supports on-demand
 * scroll-to-end extension up to [RADIO_QUEUE_LIMIT] (Q18-096), and announces [NO_MORE_RECOMMENDATIONS] at the last page.
 */
/** Said, unless the player is waiting for the connection: that notice stands until it is back (28 December 2026). */
private fun HostContext.noMoreRecommendations() {
    // Why the song did not start stays readable: these words had taken its place (29 December 2026, found by FailedLoadTest).
    if (snapshot.notificationMessage == YOUTUBE_REFUSED && !snapshot.playWhenReady) return
    if (!streamRecovery.active) mutableState.value = snapshot.copy(noticeSerial = snapshot.noticeSerial + 1, notificationMessage = NO_MORE_RECOMMENDATIONS)
}

internal class RadioContinuation(private val host: HostContext) {
    private var job: Job? = null
    private var lastKey: String? = null
    private var attemptedAt = 0L
    /** Video ids Refresh suggestions took out; later rounds do not bring them back. */
    private val excluded = mutableSetOf<String>()
    /** The single seed video id for the active radio queue, or null if this queue is not a single-song radio. */
    internal var activeSeed: String? = null
        private set
    private var seedEntryId: String? = null
    /** YouTube's own station the songs come from (an artist's, a playlist's, or a mood); null for a song's radio. */
    internal var station: SongStation? = null
        private set
    private var continuation: String? = null
    private var ended = false
    private var singleSongQueue = true
    private var generation = 0L
    private val candidates = ArrayDeque<SongItem>()
    /** The account the active radio's songs play under ([radioOwner] of its seed). */
    private var seedOwner = com.musicglass.data.Scopes.GUEST

    /** Called when a new queue replaces the previous one. Only a 1-song queue seeds automatic radio (D34). */
    fun onQueueReplaced(entries: List<QueueEntry>) {
        generation++
        job?.cancel(); job = null; lastKey = null; attemptedAt = 0L
        excluded.clear(); candidates.clear(); continuation = null; ended = false; station = null
        if (host.snapshot.stationMoods.isNotEmpty()) host.mutableState.value = host.snapshot.copy(stationMoods = emptyList())
        if (entries.size == 1 && !entries[0].song.isLive) {
            singleSongQueue = true
            activeSeed = radioSeed(entries[0])
            seedEntryId = entries[0].queueId
            seedOwner = radioOwner(entries[0])
        } else {
            singleSongQueue = false
            activeSeed = null
            seedEntryId = null
        }
    }

    fun maybeExtend() = extend(onDemand = false)

    internal suspend fun stationPage(station: SongStation, cursor: String?): DesktopCatalogPage =
        host.catalogGateway?.invoke(DesktopCommand.BrowseProvider(station.playlistId, cursor, station.params))
            ?: host.publicCatalogProvider.value.station(station.playlistId, station.params, station.videoId, cursor)

    /** A new queue of [station]'s first songs ([page]) that goes on by itself; false when it holds nothing to play. */
    internal fun startStation(station: SongStation, page: DesktopCatalogPage, owner: String): Boolean = with(host) {
        val songs = radioCandidates(page.cards, emptyList(), snapshot.neverPlayEntries, hidden(), owner)
        if (songs.isEmpty()) return false
        handle(DesktopCommand.PlayCollection(songs.take(RADIO_ROUND_SIZE)))
        val first = snapshot.queueEntries.firstOrNull() ?: return false
        generation++
        this@RadioContinuation.station = station
        singleSongQueue = true; activeSeed = radioSeed(first); seedEntryId = first.queueId; seedOwner = owner
        continuation = page.next; ended = false
        candidates.clear(); candidates.addAll(songs.drop(RADIO_ROUND_SIZE))
        mutableState.value = snapshot.copy(stationMoods = page.moodsOfStation)
        true
    }

    /** The moods that came with a radio's first songs, shown above what comes next (feature 27). */
    private fun HostContext.showMoods(page: DesktopCatalogPage?) {
        if (page != null && page.moodsOfStation.isNotEmpty()) mutableState.value = snapshot.copy(stationMoods = page.moodsOfStation)
    }

    /** Songs the listener marked "Not interested": Riff said it would not suggest them, so no round brings them back. */
    private fun hidden(): Set<String> = host.snapshot.notInterestedEntries.asSequence().filter { it.song }
        .mapTo(HashSet()) { it.key.removePrefix("youtube:") }

    /** "Queue end" stops at the end of the queue the listener set it on; a radio that kept adding songs moved that end. */
    private fun endIsSet() = host.snapshot.sleep.mode == SleepMode.Queue

    /** Q18-096: called when the listener scrolls to the end of the queue; extends up to [RADIO_QUEUE_LIMIT]. */
    fun extendOnDemand() = extend(onDemand = true)

    private fun ensureInitialSeed(entries: List<QueueEntry>) {
        if (!singleSongQueue) return
        if (activeSeed == null) {
            if (entries.size == 1 && !entries[0].song.isLive) {
                activeSeed = radioSeed(entries[0])
                seedEntryId = entries[0].queueId
                seedOwner = radioOwner(entries[0])
            } else {
                singleSongQueue = false
            }
            return
        }
        // If the original single-song seed entry left the queue completely, stop extending the old radio.
        val id = seedEntryId
        if (id != null && entries.none { it.queueId == id }) {
            activeSeed = null; seedEntryId = null; continuation = null; ended = false; candidates.clear(); singleSongQueue = false
        }
    }

    private fun drainBuffered(entries: List<QueueEntry>, blocked: List<com.musicglass.data.NeverPlayEntry>, wanted: Int): List<QueueEntry> {
        if (wanted <= 0 || candidates.isEmpty()) return emptyList()
        val knownIds = entries.mapNotNull(::radioSeed).toMutableSet().apply { addAll(excluded); addAll(hidden()) }
        val knownRecordings = entries.map { queueRecordingKey(it.song.title, it.song.artist, radioSeed(it) ?: it.song.id) }.toMutableSet()
        val picked = mutableListOf<QueueEntry>()
        while (picked.size < wanted && candidates.isNotEmpty()) {
            val song = candidates.removeFirst()
            val vid = song.playbackSource.removePrefix("youtube:")
            val recKey = queueRecordingKey(song.title, song.artist, vid)
            if (vid in knownIds || recKey in knownRecordings || neverPlayBlocks(song, blocked)) continue
            knownIds += vid; knownRecordings += recKey
            picked += QueueEntry(song = song, automatic = true)
        }
        return picked
    }

    private fun extend(onDemand: Boolean): Unit = with(host) {
        if (!snapshot.running) return
        if (!onDemand && snapshot.repeatMode != RepeatMode.Off) return
        if (endIsSet()) return
        val entries = snapshot.queueEntries
        ensureInitialSeed(entries)
        val seed = activeSeed ?: return
        val index = entries.indexOfFirst { it.queueId == snapshot.currentEntryId }
        val remaining = if (index < 0) entries.size else entries.lastIndex - index
        if (!radioShouldExtend(onDemand, ready = index >= 0, playing = snapshot.playWhenReady, remaining = remaining, size = entries.size, busy = job?.isActive == true)) return
        val wanted = radioAdditions(entries.size, onDemand)
        if (wanted <= 0) return

        // Serve from buffered candidates first without a network round-trip.
        val buffered = drainBuffered(entries, snapshot.neverPlayEntries, wanted)
        if (buffered.isNotEmpty()) {
            commitQueue(entries + buffered)
            return
        }
        if (ended) {
            if (onDemand) noMoreRecommendations()
            return
        }

        val token = accounts.token.value
        val revision = snapshot.queueRevision
        val gen = generation
        val cursor = continuation
        val key = "${token.scope}:$seed:${station?.playlistId.orEmpty()}:${cursor.orEmpty()}:$revision:$onDemand"
        if (!onDemand && lastKey == key && System.currentTimeMillis() - attemptedAt < 60_000) return
        lastKey = key; attemptedAt = System.currentTimeMillis()

        val knownSnapshot = entries
        val blockedSnapshot = snapshot.neverPlayEntries
        val skipSnapshot = excluded + hidden()
        val owner = seedOwner

        job = tracked {
            scope.launch(Dispatchers.IO) {
                try {
                    var currentCursor = cursor
                    var pages = 0
                    var fresh = emptyList<SongItem>()
                    var hitEnd = false
                    var opening: DesktopCatalogPage? = null
                    while (fresh.isEmpty() && pages < 3) {
                        pages++
                        val page = request(seed, currentCursor)
                        if (currentCursor == null) opening = page
                        fresh = radioCandidates(page.cards, knownSnapshot, blockedSnapshot, skipSnapshot, owner)
                        val next = page.next?.takeUnless { it == currentCursor }
                        currentCursor = next
                        if (next == null) { hitEnd = true; break }
                    }
                    enqueue {
                        if (!snapshot.running || gen != generation || !accounts.isCurrent(token) || snapshot.queueRevision != revision) return@enqueue
                        continuation = currentCursor
                        showMoods(opening)
                        candidates.addAll(fresh)
                        // Set while this round was on its way: what it found stays buffered for later.
                        if (endIsSet()) return@enqueue
                        val additions = drainBuffered(snapshot.queueEntries, snapshot.neverPlayEntries, radioAdditions(snapshot.queueEntries.size, onDemand))
                        if (additions.isNotEmpty()) {
                            if (hitEnd && candidates.isEmpty()) ended = true
                            commitQueue(snapshot.queueEntries + additions)
                        } else if (hitEnd) {
                            ended = true
                            // The song stopped meanwhile (YouTube refused it, or the listener paused): what was said about that stays.
                            if (onDemand || snapshot.playWhenReady) noMoreRecommendations()
                        }
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                }
            }
        }
    }

    /**
     * Owner, 13 Nov: the queue's refresh button. The autoplay entries after the song playing go; the ones the user
     * chose stay where they are. A fresh batch follows, seeded by the song playing now, keeping its continuation.
     */
    fun refresh(steer: StationMood? = null): Unit = with(host) {
        if (!snapshot.running) return
        val entries = snapshot.queueEntries
        val current = entries.indexOfFirst { it.queueId == snapshot.asPresented().currentEntryId }
        if (current < 0) return
        val entry = entries[current]
        if (entry.song.isLive) return
        val seed = radioSeed(entry) ?: return
        if (seed != activeSeed) excluded.clear()
        // A chosen mood is a station of its own; a plain refresh goes back to the radio of the song that plays.
        station = steer?.station
        generation++
        job?.cancel(); job = null; lastKey = null; attemptedAt = 0L
        singleSongQueue = true
        activeSeed = seed
        seedEntryId = entry.queueId
        seedOwner = radioOwner(entry)
        continuation = null
        ended = false
        candidates.clear()

        val removed = entries.drop(current + 1).filter { it.automatic }
        removed.forEach { song -> radioSeed(song)?.let(excluded::add) }
        val kept = entries.take(current + 1) + entries.drop(current + 1).filterNot { it.automatic }
        if (removed.isNotEmpty()) commitQueue(kept)

        val known = snapshot.queueEntries
        val blocked = snapshot.neverPlayEntries
        val skip = excluded + hidden()
        val owner = seedOwner
        val token = accounts.token.value
        val revision = snapshot.queueRevision
        val gen = generation
        job = tracked {
            scope.launch(Dispatchers.IO) {
                try {
                    var cursor: String? = null
                    var pages = 0
                    var found = emptyList<SongItem>()
                    var hitEnd = false
                    var opening: DesktopCatalogPage? = null
                    while (found.isEmpty() && pages < 3) {
                        pages++
                        val page = request(seed, cursor)
                        if (cursor == null) opening = page
                        found = radioCandidates(page.cards, known, blocked, skip, owner)
                        val next = page.next?.takeUnless { it == cursor }
                        cursor = next
                        if (next == null) { hitEnd = true; break }
                    }
                    enqueue {
                        if (!snapshot.running || gen != generation || !accounts.isCurrent(token) || snapshot.queueRevision != revision) return@enqueue
                        continuation = cursor
                        // A mood's own answer offers other moods or none; the row it was picked from stays, with it marked.
                        if (steer == null) showMoods(opening)
                        else mutableState.value = snapshot.copy(stationMoods = snapshot.stationMoods.map { it.copy(selected = it.label == steer.label) })
                        candidates.addAll(found)
                        val additions = drainBuffered(snapshot.queueEntries, snapshot.neverPlayEntries, radioAdditions(snapshot.queueEntries.size, onDemand = true))
                        if (additions.isNotEmpty()) {
                            if (hitEnd && candidates.isEmpty()) ended = true
                            commitQueue(snapshot.queueEntries + additions)
                        } else {
                            if (hitEnd) ended = true
                            noMoreRecommendations()
                        }
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    // 23 December 2026: offline, the suggestions went and nothing came or was said. They go back.
                    enqueue {
                        if (!snapshot.running || gen != generation || !accounts.isCurrent(token)) return@enqueue
                        lastKey = null
                        if (removed.isNotEmpty() && snapshot.queueRevision == revision) {
                            removed.forEach { song -> radioSeed(song)?.let(excluded::remove) }
                            commitQueue(entries)
                        }
                        mutableState.value = snapshot.copy(noticeSerial = snapshot.noticeSerial + 1, notificationMessage = QUEUE_REFRESH_FAILED)
                    }
                }
            }
        }
    }

    private suspend fun HostContext.request(seed: String, cursor: String?): DesktopCatalogPage =
        asked(seed, cursor).let { it.copy(cards = songVersions.inRadio(it.cards)) }
    private suspend fun HostContext.asked(seed: String, cursor: String?): DesktopCatalogPage =
        station?.let { stationPage(it, cursor) } ?: catalogGateway?.invoke(DesktopCommand.BrowseProvider(radioVideoId = seed, cursor = cursor))
            ?: publicCatalogProvider.value.recommendations(seed, cursor)
}

internal const val QUEUE_REFRESH_FAILED = "New songs could not be loaded; the queue is as it was"
