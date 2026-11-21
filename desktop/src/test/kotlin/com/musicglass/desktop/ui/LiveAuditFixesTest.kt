package com.musicglass.desktop

import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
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
        // Artist markup (owner, 21 November 2026): the shelves now run to the edge with More pills, as on Home, and
        // each shelf carries its own end inset; the page padding has none.
        assertEquals(0.dp, padding.calculateEndPadding(LayoutDirection.Ltr))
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
        assertEquals("", playerArtistLabel("Song • 3:49"), "a length is not an artist")
    }

    @Test fun countsJoinedByANoBreakSpaceAreNotArtists() {
        // The live en-GB response: "7.1m plays" showed as the artist of every song in the top card.
        assertEquals("", playerArtistLabel("7.1m plays"))
        assertEquals("", playerArtistLabel("71 lakh plays"))
        assertEquals("", playerArtistLabel("1.7 crore plays"))
        assertEquals("", playerArtistLabel("Song • 12M views"))
        assertEquals("Radiohead", playerArtistLabel("Radiohead • 7.1m plays"))
        assertEquals("The 1975", playerArtistLabel("The 1975"), "a name with a number is still a name")
    }

    @Test fun songsInAnArtistsTopCardTakeThatArtist() {
        // The live response for "radiohead": the card's songs read "Song • 3:49" and name no artist.
        fun run(text: String, browse: String? = null, page: String? = null) = buildJsonObject {
            put("text", text)
            if (browse != null) putJsonObject("navigationEndpoint") { putJsonObject("browseEndpoint") {
                put("browseId", browse)
                if (page != null) putJsonObject("browseEndpointContextSupportedConfigs") {
                    putJsonObject("browseEndpointContextMusicConfig") { put("pageType", page) } }
            } }
        }
        fun column(vararg runs: JsonObject) = buildJsonObject { putJsonObject("musicResponsiveListItemFlexColumnRenderer") {
            putJsonObject("text") { put("runs", JsonArray(runs.toList())) } } }
        fun song(title: String, id: String, vararg byline: JsonObject) = buildJsonObject { putJsonObject("musicResponsiveListItemRenderer") {
            put("flexColumns", JsonArray(listOf(column(run(title)), column(*byline))))
            putJsonObject("playlistItemData") { put("videoId", id) }
        } }
        val root = buildJsonObject { putJsonObject("contents") { put("items", JsonArray(listOf(
            buildJsonObject { putJsonObject("musicCardShelfRenderer") {
                putJsonObject("title") { put("runs", JsonArray(listOf(run("Radiohead", "UCradiohead00000000000", "MUSIC_PAGE_TYPE_ARTIST")))) }
                putJsonObject("subtitle") { put("runs", JsonArray(listOf(run("Artist • 206M monthly audience")))) }
                putJsonObject("onTap") { putJsonObject("browseEndpoint") { put("browseId", "UCradiohead00000000000")
                    putJsonObject("browseEndpointContextSupportedConfigs") { putJsonObject("browseEndpointContextMusicConfig") {
                        put("pageType", "MUSIC_PAGE_TYPE_ARTIST") } } } }
                put("contents", JsonArray(listOf(song("Go Slowly", "aaaaaaaaaaa", run("Song"), run(" • "), run("3:49")))))
            } },
            song("Creep", "bbbbbbbbbbb", run("Song"), run(" • "), run("3:49")),
        ))) } }
        val result = parseDesktopSearchResult(root)
        assertEquals("Radiohead", result.topResult?.title)
        val cards = result.cards.associateBy { it.title }
        assertEquals("Radiohead", cards.getValue("Go Slowly").subtitle)
        assertEquals("UCradiohead00000000000", cards.getValue("Go Slowly").artistId)
        assertEquals("", cards.getValue("Creep").subtitle, "a row outside the card is not given the card's artist")
    }

    @Test fun menuLabelsEndInAnEllipsisAndTheOutputMenuIsWider() {
        // "This PC (Windows default)" read "This PC (Windows" and device names were cut mid-word: desktop text is 1.12x
        // the phone's, the menu the phone's 290 dp.
        assertTrue(RiffDesktop.outputMenuWidth >= RiffMenu.maxWidth * RiffDesktop.textScale + 24.dp)
        val player = File("src/main/kotlin/com/musicglass/desktop/ui/screens/FullPlayer.kt").readText()
        val chooser = player.substringAfter("private fun OutputChooser(").substringBefore("RiffMenuGroupLabel(")
        assertTrue("width = RiffDesktop.outputMenuWidth" in chooser, chooser)
        val popup = File("src/main/kotlin/com/musicglass/desktop/ui/glass/RiffGlassPopup.kt").readText()
        val row = popup.substringAfter("internal fun RiffGlassMenuRow(").substringBefore("detail?.let")
        assertTrue("TextOverflow.Ellipsis" in row, row)
    }

    @Test fun theQueuesDjOrderPillOpensThePlayersDjPanel() {
        // Inside the full player the pill only sent Dj(Open), which nothing there shows; the ⋮ menu also switched panels.
        val sent = mutableListOf<DesktopCommand>()
        val panels = mutableListOf<PlayerPanel>()
        openPlayerDj({ sent += it }, { panels += it })
        assertEquals(listOf<DesktopCommand>(DesktopCommand.Dj(DjAction.Open)), sent)
        assertEquals(listOf(PlayerPanel.DjOrder), panels)
        val panel = File("src/main/kotlin/com/musicglass/desktop/ui/player/PlayerPanels.kt").readText()
        // Queue markup (owner, 21 November 2026): the queue's waveform button opens it now.
        assertTrue("QueuePill(RiffIcons.GraphicEq, \"DJ order\", false, Modifier.weight(1f)) { openPlayerDj(dispatch, onPanel) }" in panel)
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
