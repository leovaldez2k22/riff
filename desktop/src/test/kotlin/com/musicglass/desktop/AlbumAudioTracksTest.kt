package com.musicglass.desktop

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** Owner, 9 December 2026: an album's songs play their audio tracks, not their music videos' sound (as the phone's). */
class AlbumAudioTracksTest {
    private val video = "VIDEOID0001"
    private val song = "AUDIOID0001"

    @Test
    fun creditsLinkNamesTheAudioTrack() {
        val menu = Json.parseToJsonElement("""{"menuRenderer":{"items":[{"menuNavigationItemRenderer":{"navigationEndpoint":{"browseEndpoint":{"browseId":"MPTC$song"}}}}]}}""")
        assertEquals(song, creditsSongId(menu))
        assertNull(creditsSongId(Json.parseToJsonElement("""{"browseId":"MPREb_x"}""")))
    }

    @Test
    fun albumRowsPlayTheirAudioTrackAndOtherRowsKeepTheirId() {
        val paired = ProviderHomeCard("360", "Charli xcx", null, videoId = video, musicVideo = true, officialMusicVideo = true, songId = song)
        val plain = ProviderHomeCard("Club classics", "Charli xcx", null, videoId = "AUDIOID0002")
        val page = DesktopCatalogPage(listOf(paired, plain), null, albumTracks = listOf(paired, plain),
            sections = listOf(ProviderHomeSection("More", listOf(paired)))).albumAudioTracks()
        assertEquals(listOf(song, "AUDIOID0002"), page.cards.map { it.videoId })
        assertEquals(listOf(song, "AUDIOID0002"), page.albumTracks.map { it.videoId })
        assertEquals(song, page.sections.single().cards.single().videoId)
        assertFalse(page.cards.first().musicVideo)
        assertEquals(true, page.cards.first().isMusic)
    }
}
