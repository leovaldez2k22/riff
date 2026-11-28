package com.musicglass.desktop

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.pointer.*
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.*

internal fun importPreviewFixture():PlaylistImportState {
    val a=ImportTrack("song0000001","First Light","Fixture Band",durationMs=200000)
    val b=a.copy(videoId="song0000002")
    val rows=listOf(ImportRow(1,a.title,a.artist),ImportRow(2,a.title,a.artist),ImportRow(3,"Missing","Other"))
    return PlaylistImportState("fixture-preview","guest",listOf(ImportedList("Evening",rows)),0,"Evening",listOf(ImportMatch(rows[0],ImportStatus.Matched,a,listOf(a)),ImportMatch(rows[1],ImportStatus.Ambiguous,null,listOf(a,b)),ImportMatch(rows[2],ImportStatus.Missing,null,failed=true)))
}
class PlaylistImportUiTest {
    @Test fun pickerRoutesAFileToPreviewAndAccountCopyIsAbsent()=withOffscreenUi {ui->
        val commands=mutableListOf<DesktopCommand>();val file=java.io.File("fixture.csv")
        val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){ImportStage(PlaylistImportState(),{commands+=it},chooseFile={file})}}
        var frame=0L
        suspend fun frames(){repeat(6){Snapshot.sendApplyNotifications();scene.render(frame++*16000000L).close();delay(10)}}
        fun nodes():List<SemanticsNode>{
            fun all(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::all)
            return scene.semanticsOwners.flatMap{all(it.rootSemanticsNode)}
        }
        try{frames();assertFalse(scene.renderedText().any{it.contains("Copy to YouTube")})
            val choose=nodes().first{it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("Choose playlist file")}
            scene.sendPointerEvent(PointerEventType.Press,choose.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,choose.boundsInRoot.center,buttons=PointerButtons());frames()
            assertEquals(DesktopCommand.PlaylistImport(PlaylistImportAction.Read(file),""),commands.single())
        }finally{scene.close()}
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    @Test fun previewReportsCategoriesAndSaveUsesTheTypedName()=withOffscreenUi {ui->
        val state=importPreviewFixture();val commands=mutableListOf<DesktopCommand>()
        val scene=ImageComposeScene(1280,1000,Density(1f),ui){RiffTheme(true){ImportStage(state,{commands+=it})}}
        var frame=0L
        suspend fun frames(){repeat(8){Snapshot.sendApplyNotifications();scene.render(frame++*16000000L).close();delay(10)}}
        fun nodes():List<SemanticsNode>{
            fun all(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::all)
            return scene.semanticsOwners.flatMap{all(it.rootSemanticsNode)}
        }
        try{frames();assertTrue(scene.renderedText().any{it=="1 found · 1 to choose · 1 not found"});assertFalse(scene.renderedText().any{it.contains("Copy to YouTube")})
            val field=nodes().first{it.config.getOrNull(SemanticsProperties.TestTag)=="import_name"}
            assertTrue(field.config[SemanticsActions.SetText].action!!.invoke(androidx.compose.ui.text.AnnotatedString("My mix")));frames()
            val save=nodes().first{it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("Save 1 song locally")}
            scene.sendPointerEvent(PointerEventType.Press,save.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,save.boundsInRoot.center,buttons=PointerButtons());frames()
            assertEquals(DesktopCommand.PlaylistImport(PlaylistImportAction.Save("My mix"),state.id),commands.single())
        }finally{scene.close()}
    }
}
