package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimatedArtworkModelsTest {

    @Test
    fun cleanCatalogTitleStripsVideoPackagingNoiseAndKeepsMusicalQualifiers() {
        assertEquals(
            "Blinding Lights",
            cleanCatalogTitle("Blinding Lights (Official Music Video) [4K Remaster] | The Weeknd"),
        )
        assertEquals(
            "Starboy",
            cleanCatalogTitle("Starboy (Official Audio) - Official Video"),
        )
        assertEquals(
            "Everlong (Acoustic)",
            cleanCatalogTitle("Everlong (Acoustic) [Official Visualizer]"),
        )
        assertEquals(
            "Hotel California (Live)",
            cleanCatalogTitle("Hotel California (Live) (HD)"),
        )
        assertEquals(
            "[4K]",
            cleanCatalogTitle("[4K]"),
        )
    }

    @Test
    fun normalizeAndSplitArtistsHandleDiacriticsAndCollaborators() {
        assertEquals("beyonce deja vu", normalizeForArtworkMatch("Beyoncé — Déjà Vu!"))
        assertEquals(
            listOf("daft punk", "pharrell williams", "nile rodgers"),
            splitArtworkArtists("Daft Punk feat. Pharrell Williams & Nile Rodgers"),
        )
        assertEquals(
            listOf("fred again", "skrillex", "four tet"),
            splitArtworkArtists("Fred again.., Skrillex x Four Tet"),
        )
        assertEquals(
            listOf("rosalia", "the weeknd"),
            splitArtworkArtists("ROSALÍA with The Weeknd"),
        )
    }

    @Test
    fun compilationAndPlaylistGateRejectsCompilationsButAllowsNormalSongs() {
        assertTrue(isCompilationOrPlaylistCandidate("Song", "The Weeknd Essentials"))
        assertTrue(isCompilationOrPlaylistCandidate("Song", "Today's Hits 2026"))
        assertTrue(isCompilationOrPlaylistCandidate("Song", "Apple Music Sessions"))
        assertTrue(isCompilationOrPlaylistCandidate("Song", "Now That's What I Call Music"))
        assertTrue(isCompilationOrPlaylistCandidate("DJ Mix: Late Night", "Album"))
        assertFalse(isCompilationOrPlaylistCandidate("Obsession", "Confessions"))
    }

    @Test
    fun variantGateRejectsLiveRemixAcousticMismatch() {
        assertNull(
            scoreAppleCandidate(
                wantTitle = "Blinding Lights",
                wantArtist = "The Weeknd",
                wantAlbum = "After Hours",
                hitTitle = "Blinding Lights (Live)",
                hitArtist = "The Weeknd",
                hitAlbum = "After Hours",
            ),
        )
        assertNull(
            scoreAppleCandidate(
                wantTitle = "Levitating (Remix)",
                wantArtist = "Dua Lipa",
                wantAlbum = "Future Nostalgia",
                hitTitle = "Levitating",
                hitArtist = "Dua Lipa",
                hitAlbum = "Future Nostalgia",
            ),
        )
        assertNotNull(
            scoreAppleCandidate(
                wantTitle = "Alive",
                wantArtist = "Pearl Jam",
                wantAlbum = "Ten",
                hitTitle = "Alive",
                hitArtist = "Pearl Jam",
                hitAlbum = "Ten",
            ),
        )
    }

    @Test
    fun appleScoringEnforcesFloorsShortTitleGuardAndEditionAdjustments() {
        // Exact match with album: 10 + 15 + 20 = 45
        assertEquals(
            45,
            scoreAppleCandidate(
                wantTitle = "Midnight City (Official Video)",
                wantArtist = "M83",
                wantAlbum = "Hurry Up, We're Dreaming",
                hitTitle = "Midnight City",
                hitArtist = "M83",
                hitAlbum = "Hurry Up, We're Dreaming",
            ),
        )

        // Short 2-letter title must not match via substring containment.
        assertNull(
            scoreAppleCandidate(
                wantTitle = "Up",
                wantArtist = "Cardi B",
                wantAlbum = null,
                hitTitle = "Wake Me Up",
                hitArtist = "Cardi B",
                hitAlbum = null,
            ),
        )

        // Without album, floor is 25 so partial title (10 + 7 = 17) is rejected while exact (10 + 15 = 25) passes.
        assertNull(
            scoreAppleCandidate(
                wantTitle = "Midnight",
                wantArtist = "M83",
                wantAlbum = null,
                hitTitle = "Midnight City",
                hitArtist = "M83",
                hitAlbum = "Hurry Up, We're Dreaming",
            ),
        )
        assertEquals(
            25,
            scoreAppleCandidate(
                wantTitle = "Midnight City",
                wantArtist = "M83",
                wantAlbum = null,
                hitTitle = "Midnight City",
                hitArtist = "M83",
                hitAlbum = "Hurry Up, We're Dreaming",
            ),
        )

        // Album mismatch drops score by 5 (10 + 15 - 5 = 20 < 22) -> rejected.
        assertNull(
            scoreAppleCandidate(
                wantTitle = "Midnight City",
                wantArtist = "M83",
                wantAlbum = "Hurry Up, We're Dreaming",
                hitTitle = "Midnight City",
                hitArtist = "M83",
                hitAlbum = "Completely Different Album",
            ),
        )

        // When no album is provided, an exact song+artist match on a deluxe edition (e.g. evermore deluxe) still passes at floor 25.
        assertEquals(
            25,
            scoreAppleCandidate(
                wantTitle = "willow",
                wantArtist = "Taylor Swift",
                wantAlbum = null,
                hitTitle = "willow",
                hitArtist = "Taylor Swift",
                hitAlbum = "evermore (deluxe version)",
            ),
        )
        // When a non-deluxe album IS known, unrequested deluxe subtracts 3 as a tiebreaker (10 + 15 + 10 - 3 = 32).
        assertEquals(
            32,
            scoreAppleCandidate(
                wantTitle = "willow",
                wantArtist = "Taylor Swift",
                wantAlbum = "evermore",
                hitTitle = "willow",
                hitArtist = "Taylor Swift",
                hitAlbum = "evermore (deluxe version)",
            ),
        )
        // Matching deluxe edition adds +4.
        assertEquals(
            49,
            scoreAppleCandidate(
                wantTitle = "Midnight City",
                wantArtist = "M83",
                wantAlbum = "Hurry Up, We're Dreaming (Deluxe)",
                hitTitle = "Midnight City",
                hitArtist = "M83",
                hitAlbum = "Hurry Up, We're Dreaming (Deluxe)",
            ),
        )
    }

    @Test
    fun matchesAppleAlbumCandidateAcceptsStandardAndDeluxeEditionsAndRejectsCompilations() {
        assertTrue(matchesAppleAlbumCandidate("Kanye West", listOf("Graduation"), "Graduation", "Kanye West"))
        assertTrue(matchesAppleAlbumCandidate("Taylor Swift", listOf("evermore"), "evermore (deluxe version)", "Taylor Swift"))
        assertFalse(matchesAppleAlbumCandidate("Kanye West", listOf("Graduation"), "Kanye West Essentials", "Kanye West"))
        assertFalse(matchesAppleAlbumCandidate("Kanye West", listOf("Graduation"), "Graduation", "Other Artist"))
    }

    @Test
    fun tidalCandidateAndUuidValidationWorkStrictly() {
        assertTrue(
            matchesTidalCandidate(
                wantTitle = "Get Lucky (Official Audio)",
                wantArtist = "Daft Punk, Pharrell Williams",
                hitTitle = "Get Lucky",
                hitArtists = listOf("Daft Punk", "Pharrell Williams", "Nile Rodgers"),
                hitAlbum = "Random Access Memories",
            ),
        )
        assertFalse(
            matchesTidalCandidate(
                wantTitle = "Get Lucky",
                wantArtist = "Daft Punk, Pharrell Williams",
                hitTitle = "Get Lucky",
                hitArtists = listOf("Daft Punk"),
                hitAlbum = "Random Access Memories",
            ),
        )
        assertEquals(
            "https://resources.tidal.com/videos/12345678/90ab/cdef/1234/567890abcdef/1280x1280.mp4",
            tidalVideoUrl("12345678-90ab-cdef-1234-567890abcdef"),
        )
        assertNull(validateTidalUuid("../etc/passwd"))
        assertNull(tidalVideoUrl("not-a-uuid"))
    }
}
