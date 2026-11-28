package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.pointer.*
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.*

internal val TranslationFixture=LyricsDocument("Better Lyrics","https://betterlyrics.org",listOf(
    LyricLine(1000,4000,"하늘",listOf(LyricPart(1000,4000,0,2)),knownEnd=true,romanized="ha neul",translations=linkedMapOf("en-US" to "Sky","es" to "Cielo")),
    LyricLine(5000,8000,"바다 노래",knownEnd=true,romanized="bada norae",translations=mapOf("en-US" to "Sea song"))))
class LyricsTranslationUiTest {
    @Test fun originalTranslationRomanizationOrderAndRealTranslationChipCycle()=withOffscreenUi {ui->
        val track=FixtureTracks.all.first().copy(durationMs=10000)
        val loaded=LyricsLoadState.Loaded(TranslationFixture,romanMode=LyricsRomanMode.Both)
        val scene=ImageComposeScene(800,1000,Density(1f),ui){RiffTheme(true){LyricsPanel(track,loaded,loaded,{1500L},{},{_,_->},{})}}
        var frame=0L
        suspend fun frames(){repeat(8){Snapshot.sendApplyNotifications();scene.render(frame++*16000000).close();delay(10)}}
        fun click(text:String){fun find(n:SemanticsNode):SemanticsNode?=if(n.config.getOrNull(SemanticsProperties.Text).orEmpty().any{it.text==text}||n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any{it.toString()==text})n else n.children.firstNotNullOfOrNull(::find)
            val n=scene.semanticsOwners.firstNotNullOf {find(it.rootSemanticsNode)};scene.sendPointerEvent(PointerEventType.Press,n.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,n.boundsInRoot.center,buttons=PointerButtons())}
        // Recovery R3.8: the translation tool is an icon; its wording is a content description.
        fun descriptions():List<String>{fun walk(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::walk)
            return scene.semanticsOwners.flatMap{walk(it.rootSemanticsNode)}.flatMap{n->n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()}.map{it.toString()}}
        try {
            frames();assertTrue("Translation: Off" in descriptions());assertFalse("Sky" in scene.renderedText())
            val languages=lyricsTranslationOrder(TranslationFixture.translationLanguages,listOf(java.util.Locale.getDefault()))
            var label="Translation: Off"
            for(language in languages){click(label);frames();label="Translation: "+lyricLanguageName(language);val text=scene.renderedText();assertTrue(label in descriptions())
                val translated=TranslationFixture.lines.first().translations.getValue(language)
                assertTrue(text.indexOf("하늘")>=0);assertTrue(text.indexOf("하늘")<text.indexOf(translated));assertTrue(text.indexOf(translated)<text.indexOf("ha neul"))
            }
            click(label);frames();assertTrue("Translation: Off" in descriptions());assertFalse("Sky" in scene.renderedText());assertFalse("Cielo" in scene.renderedText())
        }finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    @Test fun sourceMenuShowsAutomaticNoMatchAndOnlyOwnYouTubeChoice()=withOffscreenUi {ui->
        val song=FixtureTracks.all.first().copy(id="youtube:abcdefghijk",sourcePath=null)
        var chosen=false;var source:String?="sentinel"
        val selection=LyricsSourceSelection(missed=setOf("Lyrics.ovh"),fallback=LyricsFallback.Miss,fallbackSource="Lyrics.ovh")
        val scene=ImageComposeScene(800,1000,Density(1f),ui){RiffTheme(true){androidx.compose.foundation.layout.Column {LyricsSourceControl(song,"LRCLIB",selection,onChoose={chosen=true;source=it})}}}
        var frame=0L
        suspend fun frames(){repeat(8){Snapshot.sendApplyNotifications();scene.render(frame++*16000000).close();delay(10)}}
        fun click(text:String){fun find(n:SemanticsNode):SemanticsNode?=if(n.config.getOrNull(SemanticsProperties.Text).orEmpty().any{it.text==text})n else n.children.firstNotNullOfOrNull(::find)
            val n=scene.semanticsOwners.firstNotNullOf{find(it.rootSemanticsNode)};scene.sendPointerEvent(PointerEventType.Press,n.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,n.boundsInRoot.center,buttons=PointerButtons())}
        try {frames();click("LRCLIB");frames();val text=scene.renderedText();assertTrue("Automatic" in text);assertTrue("No match" in text);assertTrue("YouTube Music" in text)
            click("Lyrics.ovh");frames();assertFalse(chosen);click("Automatic");frames();assertTrue(chosen);assertNull(source)
        }finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    @Test fun aSourcePageRequiresAnApprovedHttpsPageAndTranslationCycleEndsOff() {
        assertTrue(lyricsSourcePage("https://betterlyrics.org"));assertFalse(lyricsSourcePage("https://evil.example"));assertFalse(lyricsSourcePage("http://lrclib.net"))
        assertEquals("en",nextLyricsTranslation(listOf("en","es"),null));assertEquals("es",nextLyricsTranslation(listOf("en","es"),"en"));assertNull(nextLyricsTranslation(listOf("en","es"),"es"))
    }
}
