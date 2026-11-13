package com.musicglass.desktop
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import org.junit.Test
import kotlinx.coroutines.delay
import kotlin.test.*
internal fun blendUiFixture(phase:BlendPhase,count:Int=8)=BlendView(1,"guest",phase,blendTestIds(count).mapIndexed{i,id->BlendEntry(id,"Fixture song $i","Fixture artist")},done=3,total=12,name="Blend · 13 Nov",count=16,shared=4,message=if(phase==BlendPhase.Problem)"This image does not contain a Riff Blend code."else null)
class BlendUiTest {
 @Test fun previewDisclosesThePayloadAndLocalSaveWithoutStartingAnything():Unit=withOffscreenUi{ui->
  val actions=mutableListOf<DesktopCommand>();val scene=ImageComposeScene(800,800,Density(1f),ui){RiffTheme(true){BlendPanel(blendUiFixture(BlendPhase.Preview),{actions+=it},paste={})}}
  try{repeat(6){Snapshot.sendApplyNotifications();scene.render(System.nanoTime()).close();delay(10)}
   val text=scene.renderedText();assertTrue(text.any{it.contains("only ordered song IDs")&&it.contains("YouTube Music")});assertTrue(actions.isEmpty());assertTrue(text.contains("Show my code"))
  }finally{scene.close()};assertTrue(java.awt.Window.getWindows().isEmpty())
 }
 @Test fun sparseHistoryHasNoShareOrImageReadControl():Unit=withOffscreenUi{ui->
  val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){BlendPanel(blendUiFixture(BlendPhase.Preview,4),{},paste={})}}
  try{repeat(6){Snapshot.sendApplyNotifications();scene.render(System.nanoTime()).close();delay(10)};val text=scene.renderedText();assertTrue(text.any{it.contains("at least five")});assertFalse(text.contains("Show my code"));assertFalse(text.contains("Paste code image (Ctrl+V)"))}finally{scene.close()}
 }
 @Test fun theLargestRenderedCodeIsFullyVisibleAndReadsBackFromTheActualPanel():Unit=withOffscreenUi{ui->
  val ids=blendTestIds(100)
  val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){BlendPanel(blendUiFixture(BlendPhase.Code,100),{},paste={})}}
  try{repeat(6){Snapshot.sendApplyNotifications();scene.render(System.nanoTime()).close();delay(10)}
   val png=scene.render(System.nanoTime()).use{it.encodeToData()!!.bytes}
   val image=javax.imageio.ImageIO.read(png.inputStream())
   assertEquals(BlendRead.Songs(ids),readBlendImage(BlendImage.Bitmap(image)))
  }finally{scene.close()}
 }

}
