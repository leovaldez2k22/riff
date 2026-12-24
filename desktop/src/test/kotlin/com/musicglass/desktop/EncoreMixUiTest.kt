package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.pointer.*
import com.musicglass.data.PageState
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.*

internal fun encoreMixUiFixture():List<EncoreMix> = MixKind.entries.map{kind->EncoreMix(kind.name,kind,if(kind==MixKind.OnRepeat)"On repeat" else kind.name,"Made on this PC",(1..8).map{n->FixtureTracks.all[n%FixtureTracks.all.size].copy(id="youtube:mix%08d".format(n),scope="guest",artworkUrl=null,sourcePath=null)})}
class EncoreMixUiTest {
    private suspend fun frames(scene:ImageComposeScene){repeat(6){Snapshot.sendApplyNotifications();scene.render(System.nanoTime()).close();delay(10)}}
    private fun nodes(scene:ImageComposeScene):List<SemanticsNode>{fun walk(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap{walk(it.rootSemanticsNode)}
    }
    @Test fun shelfIsHiddenForEmptyHistory():Unit=withOffscreenUi{ui->
        val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){EncoreMixShelf(emptyList(),{})}}
        try{frames(scene);assertFalse(scene.renderedText().contains("Made from your listening"))}finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    @Test fun aCardQueuesItsActualTracksInRankingOrder():Unit=withOffscreenUi{ui->
        val mixes=encoreMixUiFixture();val commands=mutableListOf<DesktopCommand>()
        val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){EncoreMixShelf(mixes,{commands+=it})}}
        try{frames(scene);val card=nodes(scene).first{it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("Play On repeat, 8 songs")}
            scene.sendPointerEvent(PointerEventType.Press,card.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,card.boundsInRoot.center,buttons=PointerButtons());delay(350);frames(scene)
            assertEquals(mixes.first().tracks,assertIs<DesktopCommand.PlayCollection>(commands.single()).tracks)
        }finally{scene.close()}
    }
    @Test fun homePlacesShelfBelowSpeedDialAndLoadsOnlyAfterInitialization():Unit=withOffscreenUi{ui->
        var ready by mutableStateOf(false);val commands=mutableListOf<DesktopCommand>()
        val card=ProviderHomeCard("Speed song","Fixture",null,videoId="mix00000001")
        val scene=ImageComposeScene(1000,1400,Density(1f),ui){RiffTheme(true){HomeStage(HomeScreenState(PageState.Ready(listOf(ProviderHomeSection("Listen again",listOf(card)))),emptyList(),null,emptyList(),false,emptyList(),mixes=encoreMixUiFixture(),initialized=ready),{commands+=it},null)}}
        try{frames(scene);assertTrue(commands.none{it==DesktopCommand.LoadEncoreMixes});ready=true;frames(scene)
            assertEquals(1,commands.count{it==DesktopCommand.LoadEncoreMixes})
            val text=scene.renderedText()
            // Without mixes from YouTube, Riff's own stand beside Speed dial, once, and the shelf below is left out (24 December 2026).
            assertTrue("Speed dial" in text&&text.count{it==encoreMixUiFixture().first().title}==1&&"Made from your listening" !in text,"$text")
        }finally{scene.close()}
    }
}
