package com.musicglass.desktop

/**
 * Owner, 27 December 2026: a new listener's Home stood empty beside Speed dial for days, because YouTube sent no mixes and
 * Riff's own need eight songs each. Until a real mix takes its place, each of the three places there holds a starter.
 */
internal data class HomeStarters(
    /** The songs played last, newest first; null while they are being read. */
    val recent: List<SongItem>? = null,
    val releases: List<ProviderHomeCard> = emptyList(),
    /** The songs of the chart, for when YouTube lists its music videos too (SongVersions.kt). */
    val charts: List<ProviderHomeCard> = emptyList(),
    /** The charts' second list, for when Speed dial shows most of the first. */
    val trending: List<ProviderHomeCard> = emptyList(),
    val moods: List<HomeMood> = emptyList(),
    /** [recent] as Speed dial's tiles. */
    val recentCards: List<ProviderHomeCard> = emptyList(),
    /** Downloaded songs: with songs of this PC, all that plays without the internet. */
    val downloaded: Set<String> = emptySet(),
)

internal sealed interface HomeStarter {
    data class Recent(val songs: List<SongItem>) : HomeStarter
    data class MoreLike(val song: SongItem, val station: SongStation) : HomeStarter
    data class Releases(val cards: List<ProviderHomeCard>) : HomeStarter
    data class TopSongs(val cards: List<ProviderHomeCard>) : HomeStarter
    data class MoreCharts(val cards: List<ProviderHomeCard>) : HomeStarter
    data class Mood(val mood: HomeMood) : HomeStarter
}

internal const val HOME_RECENT_SONGS = 50
/** Fewer songs than a fan of covers needs is not yet a list worth playing. */
internal const val HOME_RECENT_MIN = 3
/** How long a place waits for its starter before the others close up. */
internal const val HOME_STARTER_WAIT_MS = 10_000L

/**
 * The starter of each of the three places, in order; null where nothing can play (yet). When Speed dial is
 * filled from the charts, the songs it shows ([inDial]) are left out of the charts' card (YouTube's three lists share their
 * first songs); while [waiting] that place stays open for the lists still on their way.
 */
internal fun homeStarterSlots(from: HomeStarters, offline: Boolean, inDial: Set<String> = emptySet(), waiting: Boolean = false): List<HomeStarter?> {
    val recent = from.recent.orEmpty().filter { !offline || it.sourcePath != null || it.id in from.downloaded }
    val played = recent.takeIf { it.size >= HOME_RECENT_MIN }?.let(HomeStarter::Recent)
    // Everything else comes from the internet.
    if (offline) return listOf(played, null, null)
    fun playable(cards: List<ProviderHomeCard>) = cards.filter { it.playsSong && !it.unavailable }.takeIf { it.isNotEmpty() }
    val like = recent.firstNotNullOfOrNull { song -> neverPlayVideoId(song)?.let { HomeStarter.MoreLike(song, songStation(it)) } }
    val moods = from.moods.filter { it.title != "All" && it.title != "Speed dial" }
        .sortedBy { mood -> CALM_MOODS.indexOfFirst { it.equals(mood.title, true) }.let { if (it < 0) CALM_MOODS.size else it } }.map(HomeStarter::Mood)
    val mood = moods.firstOrNull()
    val top = if (inDial.isEmpty()) playable(from.charts)?.let(HomeStarter::TopSongs)
        else playable((from.charts + from.trending).oncePerSong().filterNot { it.key() in inDial || it.heard().key() in inDial })
            ?.takeIf { it.size >= HOME_RECENT_MIN }?.let(HomeStarter::MoreCharts)
            ?: if (waiting) null else moods.getOrNull(if (like == null) 1 else 0)
    val releases = from.releases.takeIf { it.isNotEmpty() }?.let(HomeStarter::Releases)
    // While history is being read its places stay open, so that the charts do not flash there first.
    val first = if (from.recent == null) null else played ?: top
    return listOf(first, if (from.recent == null) null else like ?: mood, releases ?: top.takeIf { first is HomeStarter.Recent })
}

private val CALM_MOODS = listOf("Chill", "Relax")

/** A played song as a tile of Speed dial; null for a file of this PC, which is not a YouTube song. */
internal fun SongItem.dialCard(): ProviderHomeCard? = neverPlayVideoId(this)?.let { id ->
    ProviderHomeCard(title, artist, artworkUrl ?: providerArtworkUrl(id), videoId = id, artistId = artistId, albumId = albumId, album = album, durationMs = durationMs.takeIf { it > 0 })
}

/** What Speed dial shows: [cards], of which some are chart songs with [charts]. */
internal data class HomeDial(val cards: List<ProviderHomeCard>, val charts: Boolean)

/**
 * Owner, 27 December 2026: an account YouTube sends no songs for had no Speed dial. YouTube's songs ([own], pins first) come
 * first, as always; [recent] plays and then [charts] fill what they leave empty of its three pages. The charts give songs only,
 * never the sound of a music video.
 */
internal fun homeDial(own: List<ProviderHomeCard>, recent: List<ProviderHomeCard>, charts: List<ProviderHomeCard>, size: Int = SPEED_DIAL_SIZE): HomeDial {
    if (own.size >= size) return HomeDial(own, false)
    val mine = (own + recent).oncePerSong().take(size)
    val shown = mine.dialKeys()
    val filling = charts.filter { it.playsSong && !it.unavailable && it.key() !in shown && it.heard().key() !in shown }.oncePerSong().take(size - mine.size)
    return HomeDial(mine + filling, filling.isNotEmpty())
}

/** Every id the cards are known by: their own and the song they play. */
internal fun List<ProviderHomeCard>.dialKeys(): Set<String> = flatMapTo(HashSet()) { listOf(it.key(), it.heard().key()) }

/** The recent plays in Speed dial keep their places while others are played; new ones join at the end while there is room. */
internal fun heldRecent(held: List<ProviderHomeCard>, recent: List<ProviderHomeCard>, size: Int = SPEED_DIAL_SIZE): List<ProviderHomeCard> {
    // Only the place is held, never the card: the old card of a music video does not know the song found for it since.
    val now = recent.associateBy { it.key() }
    return (held.mapNotNull { now[it.key()] } + recent).distinctBy { it.key() }.take(size)
}

/** The covers of the Recently played card: not the newest one, which already stands in front on the card beside it. */
internal fun recentCovers(songs: List<SongItem>): List<SongItem> = if (songs.size > HOME_RECENT_MIN) songs.drop(1).take(HOME_RECENT_MIN) else songs
