package com.musicglass.desktop

import org.junit.Test
import kotlin.test.*

/** The one song row and menu (25 December 2026): sorting by a column's title, every singer, and what a cover offers. */
class SongRowRulesTest {
    private val songs = listOf("Beta" to 200L, "\u00c1lpha" to 300L, "Gamma" to 0L).map { (t, ms) -> FixtureTracks.cinnamonGirl.copy(id = "local:$t", title = t, durationMs = ms) }
    private fun ColumnSort.titles() = sorted(songs) { song, on -> songColumn(song, on) }.map { it.title }

    @Test fun aColumnSortsThenTurnsRoundThenLetsGo() {
        val sort = ColumnSort(); assertEquals(songs.map { it.title }, sort.titles())
        sort.click(SongColumn.Title); assertEquals(listOf("\u00c1lpha", "Beta", "Gamma"), sort.titles())
        sort.click(SongColumn.Title); assertEquals(listOf("Gamma", "Beta", "\u00c1lpha"), sort.titles())
        sort.click(SongColumn.Title); assertNull(sort.column)
        sort.click(SongColumn.Time); assertEquals(listOf("Beta", "\u00c1lpha", "Gamma"), sort.titles())
        sort.click(SongColumn.Time); assertEquals(listOf("\u00c1lpha", "Beta", "Gamma"), sort.titles(), "without a length it stays last")
    }
    @Test fun everySingerIsNamed() {
        val song = FixtureTracks.cinnamonGirl
        assertEquals(listOf(Singer(song.artist, song.artistId)), song.singerLinks)
        val three = song.copy(singers = listOf(Singer("A", "UCa"), Singer("B", null), Singer("C", "UCc")))
        assertEquals("A, B & C", three.artistLine); assertEquals(3, three.singerLinks.size)
    }
    @Test fun aCoverOffersWhatItCanDo() {
        val sent = mutableListOf<DesktopCommand>()
        fun ids(card: ProviderHomeCard, phone: String? = null) = collectionActions(card, "guest", phone, { sent += it }).map { it.id }
        val playlist = ProviderHomeCard("Mix", "", null, browseId = "VLPLabc", kind = CatalogKind.Playlist)
        assertEquals(listOf("open", "play", "shuffle", "queue", "radio"), ids(playlist)); assertTrue("play-on" in ids(playlist, "Phone"))
        assertEquals(listOf("open", "play", "shuffle"), ids(ProviderHomeCard("Band", "", null, browseId = "UCabc", kind = CatalogKind.Artist)))
        assertEquals(listOf("open"), ids(ProviderHomeCard("Show", "", null, browseId = "MPSPabc", kind = CatalogKind.Podcast)))
        collectionActions(playlist, "guest", null) { sent += it }.single { it.id == "play" }.run()
        assertEquals<DesktopCommand>(DesktopCommand.PlayOnline("VLPLabc", "Mix", CollectionUse.Play, null), sent.last())
    }
}
