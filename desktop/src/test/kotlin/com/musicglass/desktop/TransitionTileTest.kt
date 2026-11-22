package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.musicglass.desktop.automix.BlendMode
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import java.io.File
import kotlin.test.*

class TransitionTileTest {
    private fun nodes(node:SemanticsNode):List<SemanticsNode> = listOf(node)+node.children.flatMap(::nodes)
    @Test fun modeChoiceEnablesTheTileAndLengthAccessibilityStaysWithinAndroidsRange() {
        var mode by mutableStateOf(BlendMode.Crossfade);var enabled by mutableStateOf(true);var length by mutableIntStateOf(2000)
        val updates=mutableListOf<Triple<Boolean,BlendMode,Int>>()
        val scene=ImageComposeScene(800,500,Density(1f),Dispatchers.Unconfined){RiffTheme(true){RiffShellSurface({FixtureTracks.all.first()},GlassQuality.Full){Column(Modifier.padding(RiffSpace.screenEdge)){TransitionTile(enabled,mode,length){on,choice,ms->updates+=Triple(on,choice,ms);enabled=on;mode=choice;length=ms}}}}}
        var frame=0L
        fun frames(){repeat(8){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000L).close()}}
        fun all()=scene.semanticsOwners.flatMap{nodes(it.rootSemanticsNode)}
        try {
            frames();val slider=all().single{it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Crossfade length in seconds")==true}
            val range=slider.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
            assertEquals(1f..12f,assertNotNull(range).range)
            assertTrue(assertNotNull(slider.config.getOrNull(SemanticsActions.SetProgress)?.action).invoke(100f));frames()
            assertEquals(12000,length)
            assertTrue(assertNotNull(all().single{it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Crossfade length in seconds")==true}.config.getOrNull(SemanticsActions.SetProgress)?.action).invoke(-10f));frames()
            assertEquals(1000,length)
            val smart=all().first{it.config.getOrNull(SemanticsProperties.Text)?.any{it.text=="Smart"}==true}.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press,smart,buttons=PointerButtons(isPrimaryPressed=true))
            scene.sendPointerEvent(PointerEventType.Release,smart,buttons=PointerButtons());frames()
            assertEquals(BlendMode.Smart,mode);assertTrue(enabled)
            assertTrue(all().none{it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Crossfade length in seconds")==true})
            assertEquals(Triple(true,BlendMode.Smart,1000),updates.last())
            // Overnight wireframe, 22 November 2026: while off, the modes and length are hidden, not shown under "off".
            enabled=false;frames()
            assertTrue(all().none{it.config.getOrNull(SemanticsProperties.Text)?.any{t->t.text=="Smart"}==true},"no modes while off")
        } finally {scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    @Test fun everyChoiceRendersAtCompactAndWideSizesWithoutAHost() {
        val previous=OffscreenGallery.output
        try {
            OffscreenGallery.output=File("../artifacts/desktop/phase7/transitions")
            for(mode in BlendMode.entries)for(size in listOf(IntSize(800,400),IntSize(1200,600))) {
                OffscreenGallery.renderScreen("Transition-${mode.name}",size,1f){RiffTheme(true){RiffShellSurface({FixtureTracks.all.first()},GlassQuality.Full){Column(Modifier.padding(RiffSpace.screenEdge)){TransitionTile(true,mode,6000){_,_,_->}}}}}
            }
        } finally {OffscreenGallery.output=previous}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
}
