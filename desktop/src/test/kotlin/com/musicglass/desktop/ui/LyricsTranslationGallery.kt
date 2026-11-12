package com.musicglass.desktop

import androidx.compose.ui.unit.IntSize
import java.io.File

internal object LyricsTranslationGallery {
    fun render():List<File> = listOf(LyricsRomanMode.Original,LyricsRomanMode.Both).flatMap {mode->listOf(IntSize(360,900),IntSize(900,1000)).map {size->
        val loaded=LyricsLoadState.Loaded(TranslationFixture,romanMode=mode)
        OffscreenGallery.renderScreen("Lyrics-Translation-${mode.name}",size,1f,settled={"Sky" in it.renderedText()}) {RiffTheme(true){
            LyricsPanel(FixtureTracks.all.first().copy(durationMs=10000),loaded,loaded,{1500L},{},{_,_->},{},initialTranslation="en-US",onChooseSource={})
        }}
    }}
}
