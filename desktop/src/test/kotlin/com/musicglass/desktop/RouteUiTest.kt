package com.musicglass.desktop
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import org.junit.Test
import kotlin.test.*
class RouteUiTest {
 @Test fun soundControlsDiscloseSameDeviceWindowAndUnlimitedUnmute():Unit=withOffscreenUi{ui->
  val sent=mutableListOf<DesktopCommand>();val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){RouteOptions(false,false){sent+=it}}}
  try{repeat(5){Snapshot.sendApplyNotifications();scene.render(System.nanoTime()).close();delay(10)};val text=scene.renderedText()
   assertTrue(text.contains("Resume when the output comes back: Off"));assertTrue(text.contains("Pause on mute: Off"));assertTrue(text.any{it.contains("same device")&&it.contains("ten minutes")});assertTrue(text.any{it.contains("no time limit")});assertTrue(sent.isEmpty())
  }finally{scene.close()};assertTrue(java.awt.Window.getWindows().isEmpty())
 }
}
