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

class LyricsSearchUiTest {
    @Test fun resultsHighlightThePhraseAndPlayTheRealDownloadWithoutShowingCatalogHistory()=withOffscreenUi {ui->
        val actions=mutableListOf<DesktopCommand>()
        var state by mutableStateOf(LyricsSearchGallery.state().copy(recent=listOf("private history"),suggestions=SearchSuggestions(listOf("provider suggestion"))))
        val scene=ImageComposeScene(900,700,Density(1f),ui){RiffTheme(true){SearchStage(state,{command->actions+=command;if(command is DesktopCommand.SetSearchMode)state=state.copy(mode=command.mode)})}}
        var frame=0L;var eventTime=1000L
        suspend fun frames(){repeat(8){Snapshot.sendApplyNotifications();scene.render(frame++*16000000).close();delay(10)}}
        fun click(text:String){fun find(n:SemanticsNode):SemanticsNode?=if(n.config.getOrNull(SemanticsProperties.Text).orEmpty().any{it.text==text})n else n.children.firstNotNullOfOrNull(::find)
            val node=scene.semanticsOwners.firstNotNullOf{find(it.rootSemanticsNode)}
            // Use valid synthetic double-click spacing; back-to-back wall-clock events can be below Compose's minimum.
            scene.sendPointerEvent(PointerEventType.Press,node.boundsInRoot.center,timeMillis=eventTime,buttons=PointerButtons(isPrimaryPressed=true))
            scene.sendPointerEvent(PointerEventType.Release,node.boundsInRoot.center,timeMillis=eventTime+10,buttons=PointerButtons());eventTime+=100}
        try{frames();val text=scene.renderedText();assertFalse("private history" in text);assertFalse("provider suggestion" in text)
            assertTrue(state.lyricHits.single().excerpt in text)
            val annotated=lyricsSearchExcerpt(state.lyricHits.single());assertEquals(1,annotated.spanStyles.size)
            click(state.lyricHits.single().track.title);click(state.lyricHits.single().track.title);frames();assertEquals(DesktopCommand.PlayTrack(state.lyricHits.single().track),actions.last())
            click("All");frames();assertEquals(DesktopCommand.SetSearchMode(SearchMode.Catalog,"All"),actions.last())
            click("Lyrics in downloads");frames();assertEquals(DesktopCommand.SetSearchMode(SearchMode.Lyrics),actions.last())
        }finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
