package com.musicglass.desktop
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import kotlin.test.*
class SingUiTest {
 @Test fun prepareStopAndConfirmedClearAreActualPanelActions():Unit=withOffscreenUi{ui->
  var view by mutableStateOf(SingView("song","Fixture",status=SingSongStatus.CanPrepare,bytes=100));val sent=mutableListOf<SingPanelAction>()
  val scene=ImageComposeScene(800,700,Density(1f),ui){RiffTheme(true){SingPanel(view){sent+=it}}}
  suspend fun frames(){repeat(4){Snapshot.sendApplyNotifications();scene.render(System.nanoTime()).close();delay(10)}}
  fun nodes():List<SemanticsNode>{
   fun all(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::all)
   return scene.semanticsOwners.flatMap{all(it.rootSemanticsNode)}
  }
  suspend fun click(label:String){val n=nodes().first{it.config.getOrNull(SemanticsProperties.Text).orEmpty().any{t->t.text==label}||it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains(label)};scene.sendPointerEvent(PointerEventType.Press,n.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,n.boundsInRoot.center,buttons=PointerButtons());frames()}
  try{
   frames();click("Remove vocals: Off");assertEquals(SingPanelAction.Enabled(true),sent.last());click("Prepare instrumental");assertEquals(SingPanelAction.Prepare,sent.last())
   view=view.copy(job=SingJob("song",.4f));frames();assertTrue("Preparing instrumental: 40%" in scene.renderedText());click("Stop preparation");assertEquals(SingPanelAction.Stop,sent.last())
   view=view.copy(job=null,status=SingSongStatus.Ready);frames();val before=sent.size;click("Clear Sing instrumentals");assertEquals(before,sent.size);click("Clear instrumentals");assertEquals(SingPanelAction.Clear,sent.last());click("Done");assertEquals(SingPanelAction.Close,sent.last())
  }finally{scene.close()};assertTrue(java.awt.Window.getWindows().isEmpty())
 }
 @Test fun loadingUnsupportedMissingModelAndOtherJobDoNotOfferPreparation():Unit=withOffscreenUi{ui->
  for(view in listOf(SingView(status=SingSongStatus.Loading),SingView(status=SingSongStatus.Unavailable),SingView(status=SingSongStatus.NoModel),SingView("current",status=SingSongStatus.CanPrepare,job=SingJob("another",.1f)))){
   val scene=ImageComposeScene(800,700,Density(1f),ui){RiffTheme(true){SingPanel(view){error("No action expected")}}}
   try{repeat(4){Snapshot.sendApplyNotifications();scene.render(System.nanoTime()).close();delay(10)};assertFalse("Prepare instrumental" in scene.renderedText())}finally{scene.close()}
  }
 }
}
