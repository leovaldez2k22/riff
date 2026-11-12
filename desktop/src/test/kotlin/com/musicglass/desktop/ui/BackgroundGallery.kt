package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.File

internal object BackgroundGallery {
    fun render():List<File> {
        val article=BackgroundArticle("Glass River","An invented encyclopedia excerpt for the headless gallery. It stays plain text, with its language and source labelled.","https://en.wikipedia.org/wiki/Glass_River","en",true)
        val song=SongFacts("Glass River","The Fixtures","2018-03-02","Album of Glass River",listOf("Ann Writer","Bo Words"),"https://musicbrainz.org/recording/r-1",article)
        val artist=ArtistFacts("The Fixtures","A fixture band","Group","GB","2010","https://musicbrainz.org/artist/x",null)
        val states=listOf("loading" to null,"found-fallback" to SongBackground(BackgroundStatus.Found,song,artist),
            "no-article" to SongBackground(BackgroundStatus.Found,song.copy(article=null)),
            "ambiguous" to SongBackground(BackgroundStatus.Ambiguous),"not-found" to SongBackground(BackgroundStatus.NotFound),"unavailable" to SongBackground(BackgroundStatus.Unavailable))
        val files=states.flatMap { (name,value) -> listOf(IntSize(320,800),IntSize(600,1000)).map { size ->
            OffscreenGallery.renderScreen("Background-$name",size,1f){RiffTheme(true){Column(Modifier.fillMaxSize().padding(16.dp).riffVerticalScroll(rememberScrollState())){BackgroundContent(value,{}, {})}}}
        }}.toMutableList()
        val query:BackgroundQuery={_,_,_->SongBackground(BackgroundStatus.Found,song,artist)}
        for(size in listOf(IntSize(320,800),IntSize(600,1000)))files+=OffscreenGallery.renderScreen("Background-Inspector",size,1f,settled={"Open MusicBrainz" in it.renderedText()}) {
            RiffTheme(true){InspectorPane(InspectorTab.Background,FixtureTracks.all.first().copy(title="Glass River",artist="The Fixtures"),emptyList(),position=remember{mutableStateOf(0L)},onSelectTab={},onClose={},onPlayTrack={},onSeek={},backgroundLookup=query)}
        }
        return files
    }
}
