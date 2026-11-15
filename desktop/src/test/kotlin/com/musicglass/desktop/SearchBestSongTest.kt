package com.musicglass.desktop

import org.junit.Test
import kotlin.test.*

/** 5.6.2, ported from SearchBestSongTest: the Songs request is skipped only when All already shows the song. */
class SearchBestSongTest {
    private fun song(id:String,title:String,by:String)=ProviderHomeCard(title,by,null,videoId=id)
    private fun artist(name:String)=ProviderHomeCard(name,"Artist",null,browseId="UC$name",kind=CatalogKind.Artist)
    private val stars=song("ats","All the Stars","Kendrick Lamar & SZA")
    private val cover=song("cover","All the Stars (cover)","Someone")

    @Test fun theSongsRequestIsSkippedOnlyWhenAllAlreadyShowsTheSongItself() {
        assertTrue(hasStrongSongMatch(listOf(stars,cover),"all the stars"))
        assertTrue(hasStrongSongMatch(listOf(artist("Waterloo"),song("w","Waterloo","ABBA")),"waterloo"))
        assertTrue(hasStrongSongMatch(listOf(song("w","Waterloo","ABBA")),"waterloo abba"))
        assertFalse(hasStrongSongMatch(listOf(cover,stars),"all the stars"),"a cover is not the song")
        assertFalse(hasStrongSongMatch(emptyList(),"all the stars"))
        assertFalse(hasStrongSongMatch(listOf(artist("Other"),cover,stars),"all the stars"))
    }

    @Test fun aSongMissingFromAllGoesFirst() {
        val all=listOf(cover,song("x","Stars","Other"))
        assertEquals(listOf("ats","cover","x"),searchWithBestSong(all,listOf(stars),"all the stars").map{it.videoId})
    }

    @Test fun aSongAlreadyFirstChangesNothing() {
        val all=listOf(stars,cover)
        assertSame(all,searchWithBestSong(all,listOf(stars),"all the stars"))
    }
}
