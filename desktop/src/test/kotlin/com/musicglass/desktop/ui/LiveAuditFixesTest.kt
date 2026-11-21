package com.musicglass.desktop

import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Live audit, 21 November 2026: the clear-cut bugs a walk through the real window found. */
class LiveAuditFixesTest {
    @Test fun artworkRefsArePrunedOnlyAboveTheLimitOldestFirst() {
        val directory = Files.createTempDirectory("riff-refs").toFile()
        try {
            val refs = (0 until 5).map { i ->
                File(directory, "$i.ref").apply { writeText("k"); setLastModified(1_000_000L + i * 10_000L) }
            }
            File(directory, "keep.png").writeText("not a ref")
            assertEquals(0, pruneArtworkRefs(directory, 5), "at the limit nothing is touched")
            assertTrue(refs.all(File::isFile))
            assertEquals(2, pruneArtworkRefs(directory, 3))
            assertEquals(listOf(false, false, true, true, true), refs.map(File::isFile), "the two oldest go")
            assertTrue(File(directory, "keep.png").isFile)
        } finally { directory.deleteRecursively() }
    }

    @Test fun artistShelvesEndWhereTheNameDoes() {
        // A shelf's › arrow sat on the window's right edge, half cut, because the shelves had a start inset only.
        val lead = 72.dp
        val padding = artistShelfPadding(lead)
        assertEquals(lead + RiffCollection.overPad, padding.calculateStartPadding(LayoutDirection.Ltr))
        assertEquals(RiffCollection.overPad, padding.calculateEndPadding(LayoutDirection.Ltr))
        assertTrue(RiffCollection.overPad > 0.dp)
    }

    @Test fun encoreEndsClearOfThePlayerBar() {
        // Its last row of cards sat under the player bar and could not be scrolled into view.
        val source = File("src/main/kotlin/com/musicglass/desktop/DesktopEncore.kt").readText()
        val list = source.lines().single { it.trimStart().startsWith("RiffLazyColumn(modifier.fillMaxSize()") }
        assertTrue("contentPadding=PaddingValues(bottom=RiffPlayerBar.clearance)" in list, list)
    }

    @Test fun theTopResultNamesItsKindOnce() {
        fun card(kind: CatalogKind, subtitle: String) = ProviderHomeCard("Radiohead", subtitle, null, browseId = "UC1", kind = kind)
        assertEquals("Artist • 206M monthly audience", topResultLine(card(CatalogKind.Artist, "Artist • 206M monthly audience")))
        assertEquals("Album · Radiohead • 1997", topResultLine(card(CatalogKind.Album, "Radiohead • 1997")))
        assertEquals("Artist", topResultLine(card(CatalogKind.Artist, "")))
        // A subtitle that merely begins with the same letters still gets the kind.
        assertEquals("Album · Albumen", topResultLine(card(CatalogKind.Album, "Albumen")))
    }

    @Test fun aSearchRowsTypeWordIsNotItsArtist() {
        assertEquals("Radiohead", playerArtistLabel("Song • Radiohead • OK Computer • 4:24"))
        assertEquals("Radiohead", playerArtistLabel("Video • Radiohead • 12M views"))
        assertEquals("", playerArtistLabel("Song • 259M plays"))
        assertEquals("Lana Del Rey", playerArtistLabel("Lana Del Rey • 259M plays"))
        assertEquals("Single", playerArtistLabel("Single"), "a lone word is kept: it may be the artist's name")
    }

    @Test fun filesSortOldestFirst() {
        val directory = Files.createTempDirectory("riff-order").toFile()
        try {
            val newer = File(directory, "a").apply { writeText("a"); setLastModified(2_000_000L) }
            val older = File(directory, "b").apply { writeText("b"); setLastModified(1_000_000L) }
            assertEquals(listOf(older, newer), oldestFirst(arrayOf(newer, older)))
        } finally { directory.deleteRecursively() }
    }
}
