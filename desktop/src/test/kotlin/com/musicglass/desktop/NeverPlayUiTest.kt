@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.*

class NeverPlayUiTest {
    private fun click(scene:ImageComposeScene,label:String){
        fun find(node:SemanticsNode):SemanticsNode?=if(node.config.getOrNull(SemanticsProperties.Text).orEmpty().any{it.text==label})node else node.children.firstNotNullOfOrNull(::find)
        val node=scene.semanticsOwners.firstNotNullOf{find(it.rootSemanticsNode)}
        scene.sendPointerEvent(PointerEventType.Press,node.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,node.boundsInRoot.center,buttons=PointerButtons())
    }
    @Test fun selectionBarDispatchesNeverPlayInTapOrderWithoutAWindow()=withOffscreenUi{ui->
        val songs=FixtureTracks.all.take(3).mapIndexed{i,s->s.copy(id="youtube:fixture000$i",scope="guest",sourcePath=null)};val keys=listOf("a","b","c")
        val commands=mutableListOf<DesktopCommand>();lateinit var selection:RowSelection
        val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){RiffTrackSelectionScope(keys,keys.zip(songs).toMap(),dispatch=commands::add){selection=checkNotNull(LocalRowSelection.current);Column{songs.forEachIndexed{i,s->TrackListRow(s,selectionKey=keys[i]){}}}}}}
        var frame=0L
        suspend fun frames(){repeat(5){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000L).close();yield()}}
        try{
            frames();selection.toggle("c");selection.toggle("a");frames();assertTrue("Never play · Ctrl+Shift+B" in scene.renderedText())
            click(scene,"Never play · Ctrl+Shift+B");frames()
            assertEquals(listOf(songs[2],songs[0]),assertIs<DesktopCommand.NeverPlaySelection>(commands.single()).tracks);assertTrue(selection.selected.isEmpty());assertTrue(java.awt.Window.getWindows().isEmpty())
        }finally{scene.close()}
    }
}
