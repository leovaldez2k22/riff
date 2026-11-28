package com.musicglass.desktop

import androidx.compose.ui.unit.IntSize
import java.io.File

internal object LyricsSearchGallery {
    fun state(status:String?=null)=SearchScreenState("moon we were",DesktopCatalog(emptyList(),emptyList(),emptyList()),SearchSuggestions(),emptyList(),status,null,emptyList(),SearchMode.Lyrics,
        if(status==null)listOf(LyricsSearchHit(FixtureTracks.all.first(),"Under the copper moon / we were dancing slow",0,lyricsSearchHighlight("Under the copper moon / we were dancing slow","moon we were")))else emptyList())
    fun render():List<File> = listOf(null,"Enter at least four letters, or two non-Latin characters.","No matching downloaded lyrics.").flatMapIndexed {i,status->
        listOf(IntSize(800,600),IntSize(1280,800)).map {size->OffscreenGallery.renderScreen("Lyrics-Search-$i",size,1f){RiffTheme(true){SearchStage(state(status),{})}}}
    }
}
