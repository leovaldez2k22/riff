package com.musicglass.desktop
import com.musicglass.desktop.automix.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.*
internal fun djUiFixture(progress:DjProgress?=null):DjView {
 val entries=FixtureTracks.all.take(5).mapIndexed{i,s->QueueEntry("e$i",s)}
 val facts=entries.mapIndexed{i,e->e.queueId to if(i==2)null else DjFacts(100.0+i*10,MusicalKey(0,false))}.toMap()
 val p=DjPreview(1,"e0",entries,setOf("e1"),facts);val slots=entries.drop(1).map{DjSlot(it.queueId,facts[it.queueId],it.queueId in p.pinned)}
 return DjView(true,p,djOrder(slots,facts["e0"],DjMode.WindDown),djCoverage(slots),2,progress)
}
class DjUiTest {
 @Test fun showsCoveragePreviewModesAndLocalOnlyDisclosureWithoutAnalysing():Unit=withOffscreenUi{ui->
  val actions=mutableListOf<DesktopCommand>();val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){DjOrderPanel(djUiFixture(),DjMode.WindDown,{actions+=it})}}
  try{repeat(6){Snapshot.sendApplyNotifications();scene.render(System.nanoTime()).close();delay(10)};val text=scene.renderedText()
   assertTrue(text.contains("Steady"));assertTrue(text.contains("Build up"));assertTrue(text.contains("Wind down"));assertTrue(text.any{it.contains("3 of 4 songs analysed")});assertFalse(text.any{it.contains("completed downloads only")},"misc plan M1: the explanation is the Analyse tooltip");assertTrue(text.any{it.contains("Stays in place")});assertTrue(text.contains("Apply DJ order"));assertTrue(actions.isEmpty())
  }finally{scene.close()};assertTrue(java.awt.Window.getWindows().isEmpty())
 }
 @Test fun analysisHeldForPlaybackHasStopAndNoApply():Unit=withOffscreenUi{ui->
  val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){DjOrderPanel(djUiFixture(DjProgress(1,2,true)),DjMode.WindDown,{})}}
  try{repeat(6){Snapshot.sendApplyNotifications();scene.render(System.nanoTime()).close();delay(10)};val text=scene.renderedText();assertTrue(text.any{it.contains("paused for playback")});assertTrue(text.contains("Stop analysis"));assertFalse(text.contains("Apply DJ order"))}finally{scene.close()}
 }
}
