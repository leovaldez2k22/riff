package com.musicglass.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.input.pointer.*
import org.junit.Test
import kotlin.test.*

class DataTransferStageTest {
    @Test fun choosingAndCancellingUsesTheInjectedPickerWithoutAWindow()=withOffscreenUi{ui->
        var picked=0;val commands=mutableListOf<DesktopCommand>()
        val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){DataTransferStage(DataTransferState(),commands::add,chooseFile={picked++;null})}}
        try{
            repeat(4){Snapshot.sendApplyNotifications();scene.render(it*16_000_000L).close()}
            fun find(node:SemanticsNode):SemanticsNode?=if(node.config.getOrNull(SemanticsProperties.Text).orEmpty().any{it.text=="Choose backup file"})node else node.children.firstNotNullOfOrNull(::find)
            val node=scene.semanticsOwners.firstNotNullOf{find(it.rootSemanticsNode)}
            scene.sendPointerEvent(PointerEventType.Press,node.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true))
            scene.sendPointerEvent(PointerEventType.Release,node.boundsInRoot.center,buttons=PointerButtons())
            repeat(2){Snapshot.sendApplyNotifications();scene.render((it+4)*16_000_000L).close()}
            assertEquals(1,picked);assertTrue(commands.isEmpty());assertTrue(java.awt.Window.getWindows().isEmpty())
        }finally{scene.close()}
    }
    @Test fun settingsDataTransferSectionReachesTheImportScreen()=withOffscreenUi{ui->
        val scene=ImageComposeScene(1280,800,Density(1f),ui){RiffTheme(true){SettingsStage(DesktopSettings(),{})}}
        try{
            repeat(4){Snapshot.sendApplyNotifications();scene.render(it*16_000_000L).close()}
            fun find(node:SemanticsNode):SemanticsNode?=if(node.config.getOrNull(SemanticsProperties.Text).orEmpty().any{it.text=="Data transfer"})node else node.children.firstNotNullOfOrNull(::find)
            val node=scene.semanticsOwners.firstNotNullOf{find(it.rootSemanticsNode)}
            scene.sendPointerEvent(PointerEventType.Press,node.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true))
            scene.sendPointerEvent(PointerEventType.Release,node.boundsInRoot.center,buttons=PointerButtons())
            repeat(6){Snapshot.sendApplyNotifications();scene.render((it+4)*16_000_000L).close()}
            assertTrue(scene.renderedText().contains("Import Android backup"));assertTrue(java.awt.Window.getWindows().isEmpty())
        }finally{scene.close()}
    }

    @Test fun exportPickerDispatchesOnlyForAChosenFileAndCancellationIsSilent()=withOffscreenUi{ui->
        val destination=java.io.File("test-export.jsonl");var selected:java.io.File?=null;var picked=0
        val commands=mutableListOf<DesktopCommand>()
        val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){DataTransferStage(DataTransferState(),commands::add,chooseSaveFile={picked++;selected})}}
        try{
            repeat(4){Snapshot.sendApplyNotifications();scene.render(it*16_000_000L).close()}
            // The clickable parent may expose merged text through its child.
            fun button(node:SemanticsNode):SemanticsNode?=if(node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)!=null&&containsExport(node))node else node.children.firstNotNullOfOrNull(::button)
            val node=scene.semanticsOwners.firstNotNullOf{button(it.rootSemanticsNode)}
            fun tap(){scene.sendPointerEvent(PointerEventType.Press,node.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,node.boundsInRoot.center,buttons=PointerButtons())}
            tap();assertEquals(1,picked);assertTrue(commands.isEmpty())
            selected=destination;tap();assertEquals(2,picked);assertEquals(listOf<DesktopCommand>(DesktopCommand.ExportDesktopBackup(destination)),commands)
            assertTrue(java.awt.Window.getWindows().isEmpty())
        }finally{scene.close()}
    }
    private fun containsExport(node:SemanticsNode):Boolean=node.config.getOrNull(SemanticsProperties.Text).orEmpty().any{it.text=="Export backup"}||node.children.any(::containsExport)

}
