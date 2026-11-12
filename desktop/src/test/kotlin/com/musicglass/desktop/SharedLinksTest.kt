package com.musicglass.desktop

import org.junit.Test
import kotlin.test.*

class SharedLinksTest {
    private val id="dQw4w9WgXcQ"
    @Test fun songsFromEveryFormOfLink(){for(url in listOf("https://music.youtube.com/watch?v=$id&list=RDAMVM","https://www.youtube.com/watch?v=$id","https://youtu.be/$id?si=tracking","https://youtube.com/shorts/$id"))assertEquals(DesktopSharedTarget.Song(id),parseYouTubeLink(url))}
    @Test fun aStartTimeIsKept(){assertEquals(DesktopSharedTarget.Song(id,90000),parseYouTubeLink("https://youtu.be/$id?t=90"));assertEquals(DesktopSharedTarget.Song(id,90000),parseYouTubeLink("https://www.youtube.com/watch?v=$id&t=1m30s"));assertEquals(0L,linkStartMs("nonsense"))}
    @Test fun collectionsOpenAsCollections(){assertEquals(DesktopSharedTarget.Collection("VLPLabc123"),parseYouTubeLink("https://music.youtube.com/playlist?list=PLabc123"));assertEquals(DesktopSharedTarget.Collection("MPREb_album01"),parseYouTubeLink("https://music.youtube.com/browse/MPREb_album01"));assertEquals(DesktopSharedTarget.Collection("UCartist01"),parseYouTubeLink("https://music.youtube.com/channel/UCartist01"))}
    @Test fun aSharedTitleBeforeTheLinkIsSkipped(){assertEquals(DesktopSharedTarget.Song(id),parseYouTubeLink("Listen to this! https://music.youtube.com/watch?v=$id"))}
    @Test fun anythingElseIsIgnored(){for(url in listOf("https://example.com/watch?v=$id","https://music.youtube.com/watch?v=short","https://music.youtube.com/browse/FEmusic_home","no link here",null))assertNull(parseYouTubeLink(url))}
    @Test fun theOrdinaryLinkIsUnchanged(){assertEquals("Song · Artist\nhttps://music.youtube.com/watch?v=9bZkp7q19f0",songShareText("Song","Artist","9bZkp7q19f0"))}
    @Test fun theUniversalLinkWrapsTheCanonicalSongAddress(){assertEquals("Song · Artist\nhttps://song.link/https://music.youtube.com/watch?v=Ab-_12345cd",songShareText("Song","Artist","Ab-_12345cd",true))}
    @Test fun anythingButAPublicSongIdHasNothingToShare(){for(id in listOf("","local:42","short","9bZkp7q19f0&t=1","9bZkp7q19f0/x","../../etc"))for(universal in listOf(false,true))assertNull(songShareText("Song","Artist",id,universal))}
    @Test fun onlyPublicSongsOfferBothCopyActionsAndDownloadsKeepTheirId(){val texts=mutableListOf<String>();val song=EmptyDesktopTrack.copy(id="youtube:$id",title="Song",artist="Artist",sourcePath="C:/downloads/held.audio")
        val actions=songActions(song,ActionContext({},copyText=texts::add)).filter{it.id in setOf("song-share","song-link")};assertEquals(listOf("Copy song link","Copy song.link"),actions.map{it.label});actions.forEach{it.run()};assertEquals(listOf(false,true).map{songShareText(song.title,song.artist,id,it)},texts)
        for(local in listOf("local:42","C:/music/track.flac","youtube:short",id))assertTrue(songLinkActions(song.copy(id=local),texts::add).isEmpty())
        assertTrue(songLinkActions(song,null).isEmpty())
    }
}
