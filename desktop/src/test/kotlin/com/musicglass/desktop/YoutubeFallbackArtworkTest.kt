package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Owner's bug round, 10 December 2026 (HO1): a YouTube song saved without a cover uses its video thumbnail. */
class YoutubeFallbackArtworkTest {
    private fun song(id: String, scope: String = "account_x", url: String? = null, key: String? = null, path: String? = null) =
        SongItem(id, "t", "a", "", 0, Color.Black, IntArray(0), emptyList(), scope = scope, sourcePath = path, artworkKey = key, artworkUrl = url)

    @Test fun aCoverlessYoutubeSongUsesItsThumbnail() {
        assertEquals("https://i.ytimg.com/vi/-dhSWZTpwyE/hqdefault.jpg", youtubeFallbackArtwork(song("youtube:-dhSWZTpwyE")))
    }

    @Test fun aSongWithACoverOrAFileIsLeftAlone() {
        assertNull(youtubeFallbackArtwork(song("youtube:-dhSWZTpwyE", url = "https://lh3.googleusercontent.com/x")))
        assertNull(youtubeFallbackArtwork(song("youtube:-dhSWZTpwyE", key = "k")))
        assertNull(youtubeFallbackArtwork(song("abc", scope = "local", path = "C:/m.mp3")))
        assertNull(youtubeFallbackArtwork(song("youtube:not-an-id")))
    }
}
