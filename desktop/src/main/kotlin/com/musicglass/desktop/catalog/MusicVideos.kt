package com.musicglass.desktop

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/*
 * 0.51.0 (owner, 27 December 2026): from a song to its official music video, and back. YouTube Music names a song's video
 * only to its own apps, so it is looked for among its videos and checked by the phone's rule (OfficialVideoPolicy.kt).
 */

private val UNWANTED = Regex("\\b(lyrics?|lyric video|audio|visuali[sz]er|karaoke|cover|reaction|fan made|fanmade|sped up|slowed|instrumental|teaser|trailer|behind the scenes)\\b", RegexOption.IGNORE_CASE)
private val ON_STAGE = Regex("\\b(live|concert|performance|session)\\b", RegexOption.IGNORE_CASE)
private val DESCRIPTORS = Regex("\\b(official (?:music |hd )?video|music video|official|video|4k upgrade|remastered|4k|1080p|hd|hq)\\b", RegexOption.IGNORE_CASE)
private val GUESTS = Regex("[\\[(](?:feat|ft|with)\\b[^\\])]*[\\])]|\\s(?:feat|ft)\\.?\\s.*$", RegexOption.IGNORE_CASE)
private fun leadArtist(names: String) = names.removeSuffix(" - Topic").substringBefore(",").substringBefore(" feat.").substringBefore(" & ").trim()

/** Whether [video] is the video of [song] itself: YouTube calls it official, it is by the same artist, and no other words stand in its name. */
internal fun officialVideoMatches(song: SongItem, video: ProviderHomeCard): Boolean {
    if (!video.officialMusicVideo || video.videoId == null || UNWANTED.containsMatchIn(video.title)) return false
    if (!ON_STAGE.containsMatchIn(song.title) && ON_STAGE.containsMatchIn(video.title)) return false
    val artist = leadArtist(song.artist); val name = lyricsNormalize(artist); if (name.isBlank()) return false
    val by = lyricsNormalize(leadArtist(video.subtitle.substringBefore(" • ")))
    if (!(song.artistId != null && song.artistId == video.artistId) && by != name) return false
    fun plain(title: String) = lyricsNormalize(DESCRIPTORS.replace(GUESTS.replace(title, " "), " "))
    val wanted = plain(song.title)
    // The whole name has to be the same, with the artist before or behind it: a part of it is also in medleys and remixes.
    return wanted.isNotBlank() && plain(video.title).let { it == wanted || it == name + wanted || it == wanted + name }
}
/**
 * YouTube also calls a cover "Yellow" by "Coldplay" official and names it first (28 December 2026): of several, the one
 * as long as the song. Without a length (a mixed Search row names none), the one watched most: the cover had 1M views
 * and the video 1.4B.
 */
internal fun officialVideo(song: SongItem, cards: List<ProviderHomeCard>): ProviderHomeCard? {
    val found = cards.take(VIDEOS_LOOKED_AT).filter { officialVideoMatches(song, it) }
    if (song.durationMs <= 0) return found.maxByOrNull { it.facts?.number ?: Long.MIN_VALUE }
    return found.minByOrNull { video -> video.durationMs?.let { kotlin.math.abs(it - song.durationMs) } ?: Long.MAX_VALUE }
}
private const val VIDEOS_LOOKED_AT = 20

/** Which song a video was opened from, for the way back. In memory only. */
internal object VideoSongs {
    private val songs = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, SongItem>() { override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SongItem>) = size > 50 })
    fun remember(videoId: String, song: SongItem) { songs[videoId] = song }
    fun of(video: SongItem): SongItem? = video.accountVideoId()?.let(songs::get)
}

/**
 * Puts [other] in the place of the playing song. 28 December 2026: this went through "Play next", which calls a video with
 * the song's own name and artist "Already playing", so nothing was added and the next song of the queue played instead.
 */
internal fun HostContext.playInPlace(other: SongItem) {
    val playing = snapshot.asPresented().currentEntryId
    val held = snapshot.queueEntries.firstOrNull { it.song.id == other.id && it.queueId != playing }
    val entry = held?.copy(song = other, automatic = false) ?: QueueEntry(song = other)
    val list = snapshot.queueEntries.filterTo(mutableListOf()) { it !== held }
    list.add(queueOrder.nextSlot(list.map { it.queueId }, playing), entry)
    commitQueue(list); queueOrder.userAdded(entry.queueId)
    handle(DesktopCommand.NextTrack)
}

/** Finds the official video of [song] and plays it with its picture; the queue goes on after it. */
internal fun HostContext.watchMusicVideo(song: SongItem) {
    fun watch(video: SongItem) {
        // Beside the song that plays, the rest of the queue keeps its place; any other one starts as a video does everywhere.
        if (snapshot.currentTrack.id == song.id && snapshot.remoteTargetPeerId == null) playInPlace(video)
        else handle(DesktopCommand.PlayTrack(video))
        handle(DesktopCommand.OpenVideoPlayer)
    }
    if (song.isVideo) { if (snapshot.currentTrack.id == song.id) handle(DesktopCommand.OpenVideoPlayer) else watch(song); return }
    fun say(words: String) { mutableState.value = snapshot.copy(noticeSerial = snapshot.noticeSerial + 1, notificationMessage = words) }
    val token = accounts.token.value; val ticket = ++musicVideoTicket
    say("Looking for the music video…")
    scope.launch(Dispatchers.IO) {
        var offline = false
        val found = try { officialVideo(song, musicVideoSearch("${song.title.take(120)} ${leadArtist(song.artist).take(70)}")) }
            catch (cancel: CancellationException) { throw cancel } catch (error: Exception) { offline = isOfflineFailure(error); null }
        enqueue {
            if (!snapshot.running || ticket != musicVideoTicket || !accounts.isCurrent(token)) return@enqueue
            if (found == null) { say(if (offline) "You are offline, so the video cannot be looked for" else "No official video found for ${song.title}"); return@enqueue }
            VideoSongs.remember(checkNotNull(found.videoId), song)
            watch(found.song(token.scope).copy(isVideo = true, artist = song.artist, artistId = song.artistId ?: found.artistId))
        }
    }
}
