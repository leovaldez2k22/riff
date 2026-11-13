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
internal fun accountLibraryUiFixture(owner:String=musicScopeFor("fixture"))=AccountLibraryView(owner,AccountLibraryKind.entries.associateWith{PageState.Ready(listOf(libraryCard(it,"Fixture ${it.label}")),cached=true)},connected=true)
class AccountLibraryUiTest {
 @Test fun accountRowsCarryTheirOwnerAndDisappearOnSignOut()=withOffscreenUi{ui->
    var state by mutableStateOf(accountLibraryUiFixture());val owner=state.owner!!;val commands=mutableListOf<DesktopCommand>()
    val scene=ImageComposeScene(1000,1000,Density(1f),ui){RiffTheme(true){AccountLibraryStage(state,{commands+=it})}}
    var tick=0L
    suspend fun frames(){repeat(6){Snapshot.sendApplyNotifications();scene.render(tick++*16000000).close();delay(10)}}
    fun nodes():List<SemanticsNode>{
        fun walk(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::walk)
        return scene.semanticsOwners.flatMap{walk(it.rootSemanticsNode)}
    }
    suspend fun click(label:String){val n=nodes().firstOrNull{it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any{description->description.contains(label)}}?:nodes().firstOrNull{it.config.getOrNull(SemanticsProperties.Text).orEmpty().any{text->text.text==label}}?:error("No target: $label; text=${scene.renderedText()}");scene.sendPointerEvent(PointerEventType.Press,n.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,n.boundsInRoot.center,buttons=PointerButtons());delay(350);frames()}
    try{frames();assertTrue(scene.renderedText().contains("Showing saved account library"));click("Fixture Playlists");assertEquals(owner,(commands.single() as DesktopCommand.BrowseProvider).accountScope);commands.clear()
        click("Liked songs");click("Fixture Liked songs");assertEquals(owner,(commands.single() as DesktopCommand.PlayTrack).track.scope);commands.clear()
        state=AccountLibraryView();frames();assertFalse(scene.renderedText().any{it.startsWith("Fixture ")});assertTrue(scene.renderedText().contains("Connect your account to view its library."));click("Account");assertEquals(DesktopCommand.SetRoute(WorkspaceRoute.Account),commands.single())
    }finally{scene.close()};assertTrue(java.awt.Window.getWindows().isEmpty())
 }
}
