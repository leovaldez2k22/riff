package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeedDialPinSyncArtworkTest {

    @Test
    fun pinRecordPreservesCleanArtworkWhenQueryParamsPresentAndFallsBackToVideoThumb() {
        val withQuery = ProviderHomeCard(
            title = "Cry (Full Album)",
            subtitle = "Cigarettes After Sex",
            artworkUrl = "https://i.ytimg.com/vi/3XqqkrJENB4/sddefault.jpg?sqp=-oaymwEWCJADEOEB&rs=AOn4CL",
            videoId = "3XqqkrJENB4",
            kind = CatalogKind.Song,
        )
        assertEquals("https://i.ytimg.com/vi/3XqqkrJENB4/sddefault.jpg", syncablePinArtwork(withQuery))

        val noArtSong = ProviderHomeCard(
            title = "Rasputin",
            subtitle = "Boney M.",
            artworkUrl = null,
            videoId = "16y1AkoZkmQ",
            kind = CatalogKind.Song,
        )
        assertEquals("https://i.ytimg.com/vi/16y1AkoZkmQ/hqdefault.jpg", syncablePinArtwork(noArtSong))
    }
}
