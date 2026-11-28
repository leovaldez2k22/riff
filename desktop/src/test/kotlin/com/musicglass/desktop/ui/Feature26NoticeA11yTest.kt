@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.*

/** Feature 26: the notice is announced politely, and its Undo is a named button a screen reader or keyboard can press. */
class Feature26NoticeA11yTest {
    private fun nodes(scene:ImageComposeScene):List<SemanticsNode> {
        fun walk(n:SemanticsNode):List<SemanticsNode> =listOf(n)+n.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap{walk(it.unmergedRootSemanticsNode)}
    }

    @Test fun theNoticeIsALiveRegionAndUndoIsANamedButton()=withOffscreenUi{ui->
        var undone=0
        val scene=ImageComposeScene(900,400,Density(1f),ui){
            RiffTheme(true){CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)){
                RiffNotice(REMOVED_FROM_QUEUE,undoLabel="Undo",onUndo={undone++},onDismiss={})
            }}
        }
        try {
            repeat(10){Snapshot.sendApplyNotifications();scene.render(it*16_000_000L).close();yield()}
            val all=nodes(scene)
            val message=all.first{REMOVED_FROM_QUEUE in it.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString()}
            assertEquals(LiveRegionMode.Polite,message.config.getOrNull(SemanticsProperties.LiveRegion))
            val undo=all.first{"Undo" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()}
            assertEquals(Role.Button,undo.config.getOrNull(SemanticsProperties.Role))
            assertTrue(undo.config.contains(SemanticsActions.OnClick),"a screen reader can press it")
            assertTrue(undo.config.contains(SemanticsActions.RequestFocus)||undo.config.getOrNull(SemanticsProperties.Focused)!=null,"the keyboard can reach it")
            undo.config[SemanticsActions.OnClick].action?.invoke()
            assertEquals(1,undone)
        } finally { scene.close() }
    }

    @Test fun aNoticeWithoutAnOfferHasNoUndo()=withOffscreenUi{ui->
        val scene=ImageComposeScene(900,400,Density(1f),ui){
            RiffTheme(true){CompositionLocalProvider(LocalGlassStyle provides desktopGlassStyle(GlassQuality.Full)){
                RiffNotice("Changing Windows audio output",undoLabel=null,onUndo=null,onDismiss={})
            }}
        }
        try {
            repeat(10){Snapshot.sendApplyNotifications();scene.render(it*16_000_000L).close();yield()}
            assertTrue(nodes(scene).none{"Undo" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()})
        } finally { scene.close() }
    }
}
