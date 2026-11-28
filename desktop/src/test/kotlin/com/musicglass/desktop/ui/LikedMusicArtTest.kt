package com.musicglass.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Owner, 20 November (bug 13): Liked Music wears the phone's pink thumbs-up on black. */
class LikedMusicArtTest {
    @Test fun thePhonesCoverIsDrawnAtAnySize() {
        for (size in listOf(64, 320)) {
            val pixels = likedMusicArt(size).toPixelMap()
            fun at(x: Float, y: Float) = pixels[(x / 320f * size).toInt(), (y / 320f * size).toInt()]
            assertEquals(Color.Black, at(10f, 10f), "black around the thumb")
            val thumb = at(150f, 170f)
            assertTrue(thumb.red > .9f && thumb.green in .35f..0.5f && thumb.blue > .6f, "pink thumb at $size: $thumb")
        }
    }

    @Test fun onlyLikedMusicCardsTakeIt() {
        val liked = ProviderHomeCard("Liked Music", "Auto playlist", "https://example.invalid/x.jpg", browseId = "VLLM", kind = CatalogKind.Playlist)
        val other = liked.copy(browseId = "VLPL123")
        assertEquals(LIKED_MUSIC_ART, liked.withLikedMusicArt().artworkUrl)
        assertEquals(other, other.withLikedMusicArt())
    }
}
