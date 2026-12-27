package com.musicglass.desktop

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What to do with an album, playlist or artist that lives on YouTube Music, without opening its page. */
internal enum class CollectionUse { Play, Shuffle, Next, Phone,
    /** Feature 47: only the artist's songs that were never played. */
    NewToMe }

/**
 * Play from a cover (24 December 2026, problem 35 and feature 30). The songs are asked for once; the first part starts at
 * once and the rest of a long playlist joins behind it. An artist plays the songs its page leads with.
 */
internal class OnlineCollections(private val host: HostContext) {
    private var job: Job? = null
    private var generation = 0L
    /** Tests: scripted pages instead of YouTube's. */
    internal var pages: (suspend (DesktopCommand.BrowseProvider, MusicSessionLease?) -> DesktopCatalogPage)? = null

    fun play(command: DesktopCommand.PlayOnline) = with(host) {
        val token = accounts.token.value
        val lease = command.accountScope?.takeIf { it.startsWith("account_") }?.let { owner -> musicSessions.lease(token)?.takeIf { it.token.scope == owner } }
        if (command.accountScope?.startsWith("account_") == true && lease == null) { say("Sign in again to play ${command.title}"); return@with }
        val owner = lease?.token?.scope ?: com.musicglass.data.Scopes.GUEST
        val ticket = ++generation
        job?.cancel()
        say("Opening ${command.title}\u2026")
        fun current() = ticket == generation && accounts.isCurrent(token) && snapshot.running
        job = scope.launch(Dispatchers.IO) {
            try {
                val load = pages ?: { request, held -> providerPage(request, held) }
                suspend fun page(cursor: String?) = load(DesktopCommand.BrowseProvider(command.id, cursor, accountScope = lease?.token?.scope), lease)
                var page = page(null)
                val first = page
                if (command.id.startsWith("UC") || command.id.startsWith(LIBRARY_ARTIST)) {
                    // An artist's page shows five songs and says where the rest are.
                    val shelf = page.sections.firstOrNull { section -> section.cards.any { it.videoId != null && it.kind == CatalogKind.Song } }
                    val more = shelf?.more
                    page = (if (more == null) null else try { load(DesktopCommand.BrowseProvider(more.browseId, null, more.params, accountScope = lease?.token?.scope), lease) }
                        catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { null })?.takeIf { it.cards.any { card -> card.videoId != null } }
                        ?: page.copy(cards = shelf?.cards.orEmpty(), next = null)
                }
                fun songs(part: DesktopCatalogPage) = part.cards.filter { it.videoId != null }.map { card ->
                    if (!command.id.startsWith("MPRE")) { if (listsVideos(command.title)) card.song(owner) else card.listed(owner) }
                    else card.copy(subtitle = card.subtitle.ifBlank { first.artistName }, artistId = card.artistId ?: first.artistId, albumId = card.albumId ?: command.id,
                        album = card.album.ifBlank { first.title }, artworkUrl = first.artworkUrl ?: card.artworkUrl).listed(owner)
                }
                val all = ArrayList(songs(page)); var next = page.next
                // A shuffle or a Play next needs every song first; Play starts with what came.
                val whole = command.use != CollectionUse.Play
                var anchor: String? = null
                if (!whole && all.isNotEmpty()) enqueue { if (current()) { handle(DesktopCommand.PlayCollection(all.toList())); quiet(command); anchor = snapshot.queueEntries.lastOrNull()?.queueId } }
                val seen = HashSet<String>()
                while (next != null && seen.add(next) && all.size < ONLINE_COLLECTION_LIMIT && current()) {
                    val part = try { page(next) } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { break }
                    val more = songs(part); next = part.next
                    if (more.isEmpty()) break
                    all += more
                    if (!whole) enqueue {
                        // The rest goes behind the songs of this collection, unless another queue has taken their place.
                        val at = snapshot.queueEntries.indexOfFirst { it.queueId == anchor }
                        if (current() && at >= 0 && snapshot.queueEntries.size + more.size <= 5000) {
                            val added = more.map { QueueEntry(song = it) }
                            queueOrder.edited()
                            commitQueue(snapshot.queueEntries.toMutableList().apply { addAll(at + 1, added) })
                            anchor = added.last().queueId
                        }
                    }
                }
                val known = if (command.use == CollectionUse.NewToMe) knownTitles(command.title) else emptySet()
                enqueue {
                    if (!current()) return@enqueue
                    val songs = all.take(ONLINE_COLLECTION_LIMIT)
                    if (command.use == CollectionUse.NewToMe) {
                        val fresh = newSongs(songs, known)
                        if (fresh.isEmpty()) say(if (songs.isEmpty()) "${command.title} has no songs to play" else "You know every song of ${command.title} on this page")
                        else { handle(DesktopCommand.PlayCollection(fresh)); say("${counted(fresh.size, "song")} by ${command.title} you have not played") }
                        return@enqueue
                    }
                    when {
                        songs.isEmpty() -> say("${command.title} has no songs to play")
                        command.use == CollectionUse.Phone -> handle(DesktopCommand.SendToPhone(songs))
                        command.use == CollectionUse.Next -> handle(DesktopCommand.AddTracksToQueue(songs))
                        command.use == CollectionUse.Shuffle -> { handle(DesktopCommand.PlayCollection(songs.fairlyShuffled())); quiet(command) }
                        else -> Unit
                    }
                }
            } catch (cancel: CancellationException) { throw cancel
            } catch (error: Exception) {
                if (error is MusicSessionRefused && lease != null) accountRuntime.checkSession(token, forced = true)
                enqueue { if (current()) say(if (isOfflineFailure(error)) "You're offline: ${command.title} could not load" else "Could not load ${command.title}. Try again") }
            }
        }
    }

    /** Feature 20: one of YouTube Music's moods, and in it one of its playlists, both by chance. A mood without one is passed over. */
    fun surprise() = with(host) {
        val token = accounts.token.value
        val ticket = ++generation
        job?.cancel()
        say("Looking for something\u2026")
        fun current() = ticket == generation && accounts.isCurrent(token) && snapshot.running
        val shown = snapshot.exploreMoods
        job = scope.launch(Dispatchers.IO) {
            try {
                val load = pages ?: { request, held -> providerPage(request, held) }
                val moods = shown.ifEmpty { load(DesktopCommand.BrowseProvider(EXPLORE_MOODS_BROWSE_ID), null).raw?.let { parseExploreMoods(kotlinx.serialization.json.Json.parseToJsonElement(it)) }.orEmpty() }
                for (mood in moods.shuffled().take(SURPRISE_TRIES)) {
                    val page = try { load(DesktopCommand.BrowseProvider(mood.browseId, null, mood.params), null) } catch (cancel: CancellationException) { throw cancel } catch (error: Exception) { if (isOfflineFailure(error)) throw error; continue }
                    val list = (page.sections.flatMap { it.cards } + page.cards).filter { it.kind == CatalogKind.Playlist && it.browseId != null }.distinctBy { it.browseId }.randomOrNull() ?: continue
                    enqueue { if (current()) play(DesktopCommand.PlayOnline(checkNotNull(list.browseId), "${mood.title}: ${list.title}", CollectionUse.Play)) }
                    return@launch
                }
                enqueue { if (current()) say("Could not find a playlist. Try again") }
            } catch (cancel: CancellationException) { throw cancel
            } catch (error: Exception) { enqueue { if (current()) say(if (isOfflineFailure(error)) "You're offline: nothing could be found" else "Could not find a playlist. Try again") } }
        }
    }

    /** An artist's or a playlist's own station: its first songs play, and more join as the end comes near. */
    fun playStation(command: DesktopCommand.PlayStation) = with(host) {
        val token = accounts.token.value
        val owner = command.accountScope?.takeIf { it.startsWith("account_") && it == token.scope } ?: com.musicglass.data.Scopes.GUEST
        val ticket = ++generation
        val opening = "Opening ${command.title}\u2026"
        job?.cancel()
        say(opening)
        fun current() = ticket == generation && accounts.isCurrent(token) && snapshot.running
        job = scope.launch(Dispatchers.IO) {
            try {
                // Someone waits for it to start, so its songs are looked for only a moment.
                val page = radioContinuation.stationPage(command.station, null).let { it.copy(cards = songVersions.inRadio(it.cards, STATION_WAIT_MS)) }
                enqueue {
                    if (!current()) return@enqueue
                    if (radioContinuation.startStation(command.station, page, owner)) {
                        if (snapshot.notificationMessage == opening) mutableState.value = snapshot.copy(notificationMessage = null)
                    } else say("${command.title} has no songs to play")
                }
            } catch (cancel: CancellationException) { throw cancel
            } catch (error: Exception) {
                enqueue { if (current()) say(if (isOfflineFailure(error)) "You're offline: ${command.title} could not load" else "Could not load ${command.title}. Try again") }
            }
        }
    }

    private fun HostContext.say(words: String) { mutableState.value = snapshot.copy(noticeSerial = snapshot.noticeSerial + 1, notificationMessage = words) }
    /** The "Opening" line has done its work once the music starts, unless something newer is shown. */
    private fun HostContext.quiet(command: DesktopCommand.PlayOnline) {
        if (snapshot.notificationMessage == "Opening ${command.title}\u2026") mutableState.value = snapshot.copy(notificationMessage = null)
    }
}

/** Feature 47: [songs] without those whose title is among [known], and each title once. */
internal fun newSongs(songs: List<SongItem>, known: Set<String>): List<SongItem> = songs.filterNot { titleKey(it.title) in known }.distinctBy { titleKey(it.title) }

private const val STATION_WAIT_MS = 1_500L
private const val SURPRISE_TRIES = 4
private const val ONLINE_COLLECTION_LIMIT = 5000

/** How YouTube Music's library names an artist: MPLA before the channel's own id. */
internal const val LIBRARY_ARTIST = "MPLAUC"
