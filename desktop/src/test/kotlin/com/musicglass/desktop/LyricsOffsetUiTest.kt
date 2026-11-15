package com.musicglass.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.*

/** R3.20 A5: moving the lyric offset moves the highlighted line without building a new document. */
class LyricsOffsetUiTest {
    @Test fun theOffsetIsReadAtRunTime()=withOffscreenUi {ui->
        val document=LyricsDocument("test","",listOf(LyricLine(1_000,5_000,"First line"),LyricLine(5_000,8_000,"Second line")))
        var loaded by mutableStateOf(LyricsLoadState.Loaded(document,0))
        val song=FixtureTracks.cinnamonGirl.copy(lyrics=document.lines)
        val scene=ImageComposeScene(900,1000,Density(1f),ui){RiffTheme(true){
            LyricsPanel(song,loaded,loaded,{4_500+loaded.offsetMs},{},{_,_->},{})
        }}
        var frame=0L
        suspend fun frames(){repeat(10){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000L).close();delay(10)}}
        fun nodes():List<SemanticsNode>{
            fun all(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::all)
            return scene.semanticsOwners.flatMap{all(it.rootSemanticsNode)}
        }
        fun texts(n:SemanticsNode):List<String> = n.config.getOrNull(SemanticsProperties.Text).orEmpty().map{it.text}+n.children.flatMap(::texts)
        fun activeTexts()=nodes().filter{it.config.getOrNull(SemanticsProperties.Selected)==true}.flatMap(::texts)
        try {
            frames()
            assertTrue(activeTexts().contains("First line"),"at 4.5 s the first line is sung: ${activeTexts()}")
            loaded=LyricsLoadState.Loaded(document,1_000)
            frames()
            assertTrue(activeTexts().contains("Second line"),"with +1000 ms the second line is sung: ${activeTexts()}")
        } finally {scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
