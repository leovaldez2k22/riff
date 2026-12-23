package com.musicglass.personal

/**
 * Songs from the user's own server (Jellyfin, the full Riff only). Such a song's id is "jf:server:song" everywhere, also as a
 * [ProviderTrack]'s, so it never looks like one of YouTube's and nothing made for YouTube is asked about it.
 */
internal const val OWN_SERVER = "jf:"
private val OWN_SONG = Regex("jf:[A-Za-z0-9-]{1,64}:[A-Za-z0-9-]{1,64}")
internal fun ownServer(id: String) = id.startsWith(OWN_SERVER)
/** The id a song has in the player and in history: a server's song keeps its own, a YouTube one gets its mark. */
internal fun mediaIdOf(videoId: String) = if (ownServer(videoId)) videoId else "yt:$videoId"
/** Whether [mediaId] is a song a queue is built from: one of YouTube's or one of the user's server. */
internal fun fromCatalog(mediaId: String) = mediaId.startsWith("yt:") || ownServer(mediaId)
/** Whether [videoId] has the shape of either. */
internal fun playableId(videoId: String) = PLAYABLE_ID.matches(videoId) || OWN_SONG.matches(videoId)
/** Which of the two a queue holds: a server's songs, others, or both. */
internal fun queueKinds(ids: List<String>): Set<Boolean> = ids.mapTo(HashSet(), ::ownServer)
/** The big cover of a song in the player. One of the user's server without a picture gets the artwork its list shows. */
internal fun coverOf(mediaId: String, artwork: String?): String? = artwork
    ?: if (ownServer(mediaId)) "android.resource://${BuildConfig.APPLICATION_ID}/${artworkPlaceholder(mediaId)}" else providerArtworkUrl(mediaId.removePrefix("yt:"))
