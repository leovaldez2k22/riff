package com.musicglass.desktop

import org.junit.Test
import kotlin.test.*

/**
 * Parity audit of Android's WebBoundaries.kt (22 November 2026): the addresses an attacker would try against
 * httpsAddressOn are refused by the desktop checks that guard every page Riff opens from an answer it was given.
 */
class WebBoundariesParityTest {
    private val hostile=listOf(
        "http://musicbrainz.org/artist/abc",                  // another scheme
        "javascript:alert(1)",
        "file:///C:/Windows/win.ini",
        "https://user:pass@musicbrainz.org/artist/abc",       // user info before the host
        "https://musicbrainz.org@evil.example/artist/abc",
        "https://musicbrainz.org:8443/artist/abc",            // another port
        "https://musicbrainz.org\\@evil.example/artist/abc",  // a backslash
        "https://musicbrainz.org/artist/a b",                 // a control or space character
        "https://musicbrainz.org/artist/a\u0007b",
        "https://evilmusicbrainz.org/artist/abc",             // a look-alike host
        "https://musicbrainz.org.evil.example/artist/abc")

    @Test fun aboutThisSongLinksRefuseWhatAndroidRefuses() {
        assertTrue(backgroundLink("https://musicbrainz.org/artist/0383dadf-2a4e-4d10-a46a-e9e041da8eb3"))
        assertTrue(backgroundLink("https://en.wikipedia.org/wiki/Riff"))
        hostile.forEach{assertFalse(backgroundLink(it),it)}
        assertFalse(backgroundLink("https://en.wikipedia.org.evil.example/wiki/Riff"))
    }

    @Test fun lyricSourcePagesRefuseWhatAndroidRefuses() {
        assertTrue(lyricsSourcePage("https://lrclib.net/api/get/1"))
        hostile.map{it.replace("musicbrainz.org","lrclib.net")}.forEach{assertFalse(lyricsSourcePage(it),it)}
    }
}
