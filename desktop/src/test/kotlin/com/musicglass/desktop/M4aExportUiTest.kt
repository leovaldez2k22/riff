package com.musicglass.desktop
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import androidx.compose.ui.semantics.getOrNull
import org.junit.Test
import kotlin.test.*
class M4aExportUiTest {
 @Test fun conversionWarningAndOptInLyricsAreVisibleBeforeChoosing():Unit=withOffscreenUi{ui->
    val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){M4aExportPanel(M4aView(1,M4aPhase.Asking,"Fixture song",M4aMode.ConvertAac,hasLyrics=true),{})}}
    try{repeat(6){Snapshot.sendApplyNotifications();scene.render(System.nanoTime()).close();delay(10)}
        val text=scene.renderedText();assertTrue(text.any{it.contains("loses some quality")&&it.contains("256 kbps")});assertTrue("Include plain lyrics" in text);assertTrue("Convert and choose destination…" in text)
    }finally{scene.close()};assertTrue(java.awt.Window.getWindows().isEmpty())
 }
 @Test fun exportIsOfferedOnlyForDownloadedPublicSongsAndDispatchesTheRealTrack(){
    val song=FixtureTracks.all.first().copy(id="youtube:m4a00000001",scope="guest");val commands=mutableListOf<DesktopCommand>()
    assertTrue(songActions(song,ActionContext({})).none{it.id=="m4a"})
    songActions(song,ActionContext({commands+=it},downloaded=true)).single{it.id=="m4a"}.run()
    assertEquals(M4aAction.Begin(song),assertIs<DesktopCommand.M4aExport>(commands.single()).action)
    assertTrue(songActions(song.copy(scope=musicScopeFor("private")),ActionContext({},downloaded=true)).none{it.id=="m4a"})
    assertTrue(songActions(song.copy(isEpisode=true),ActionContext({},downloaded=true)).none{it.id=="m4a"})
 }


 @Test fun choosingWaitsForTheConversionWarningSwitch():Unit=withOffscreenUi{ui->
    val scene=ImageComposeScene(800,700,Density(1f),ui){RiffTheme(true){M4aExportPanel(M4aView(2,M4aPhase.Asking,"Fixture song",M4aMode.ConvertAac),{})}}
    try{repeat(8){Snapshot.sendApplyNotifications();scene.render(System.nanoTime()).close();delay(10)}
        val text=scene.renderedText();assertTrue(text.any{it.contains("I understand the conversion loses some quality")})
        fun nodes():List<androidx.compose.ui.semantics.SemanticsNode>{
            fun walk(n:androidx.compose.ui.semantics.SemanticsNode):List<androidx.compose.ui.semantics.SemanticsNode> =
                listOf(n)+n.children.flatMap{child->walk(child)}
            return scene.semanticsOwners.flatMap{owner->walk(owner.rootSemanticsNode)}
        }
        val choose=nodes().first{node->
            node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription).orEmpty()
                .any{description->description.contains("Convert and choose destination")}
        }
        assertTrue(choose.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Disabled),"the save action is gated by the switch")
    }finally{scene.close()};assertTrue(java.awt.Window.getWindows().isEmpty())
 }
}
