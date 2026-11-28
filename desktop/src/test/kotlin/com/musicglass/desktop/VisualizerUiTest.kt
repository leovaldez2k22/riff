package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.pointer.*
import kotlinx.coroutines.delay
import org.junit.Rule
import kotlin.test.*

class VisualizerUiTest {
 @get:Rule internal val hosts=DesktopHostTestFixture()
 @Test fun actualNowPlayingMenuAndVisibilityOwnTheWorkerTap():Unit=withOffscreenUi{ui->
  val host=hosts.create()
  assertTrue(host.audioBridge.sendCommand(AudioCommand.Handshake(host.audioBridge.nextId(),AudioProtocol.BUILD_ID,0)).success)
  var visible by mutableStateOf(true);var reduced by mutableStateOf(false);var mounted by mutableStateOf(true)
  val scene=ImageComposeScene(800,600,Density(1f),ui){
   CompositionLocalProvider(LocalDesktopHost provides host,LocalLyricsVisible provides visible){RiffTheme(reduced){
    if(mounted)NowPlayingStage(nowPlayingState(host.state.collectAsState().value),remember{mutableStateOf(0L)},host::dispatch)
   }}
  }
  suspend fun frames(count:Int=6){repeat(count){Snapshot.sendApplyNotifications();scene.render(System.nanoTime()).close();delay(15)}}
  // 25 November 2026 (lane flake): frames come from the lowest-priority visualizer thread, so a loaded lane can take
  // longer than a few UI frames to deliver the first one. Wait by wall time instead of a frame count.
  suspend fun frameArrives(){val end=System.nanoTime()+20_000_000_000L;do{frames(1)}while(host.audioBridge.visualizer.value==null&&System.nanoTime()<end);assertNotNull(host.audioBridge.visualizer.value,"no visualizer frame within 20 s")}
  fun nodes():List<SemanticsNode>{
   fun all(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::all)
   return scene.semanticsOwners.flatMap{all(it.rootSemanticsNode)}
  }
  suspend fun click(label:String){val n=nodes().first{it.config.getOrNull(SemanticsProperties.Text).orEmpty().any{t->t.text==label}||it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains(label)};scene.sendPointerEvent(PointerEventType.Press,n.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,n.boundsInRoot.center,buttons=PointerButtons());frames()}
  try{
   // The shared glass menu unfolds; hit-test its rows after that animation, not while they are clipped.
   frames();assertFalse(host.snapshot.visualizerShown);assertNull(host.audioBridge.visualizer.value)
   click("Track actions");frames(60);click("Show visualizer");assertTrue(host.snapshot.visualizerShown);frameArrives()
   visible=false;frames();assertNull(host.audioBridge.visualizer.value)
   visible=true;frameArrives()
   reduced=true;frames();assertNull(host.audioBridge.visualizer.value);assertTrue(nodes().any{it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("Visualizer \u00b7 still picture")})
   reduced=false;frameArrives()
   click("Track actions");frames(60);click("Hide visualizer");assertFalse(host.snapshot.visualizerShown);assertNull(host.audioBridge.visualizer.value)
   host.dispatch(DesktopCommand.SetVisualizerShown(true));frameArrives()
   mounted=false;frames();assertNull(host.audioBridge.visualizer.value)
  }finally{scene.close()}
  assertTrue(java.awt.Window.getWindows().isEmpty())
 }
}
