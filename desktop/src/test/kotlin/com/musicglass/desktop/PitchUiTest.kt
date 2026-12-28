package com.musicglass.desktop
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.pointer.*
import kotlinx.coroutines.delay
import kotlin.test.*
class PitchUiTest {
 @Test fun actualStepperClampsAtBothEndsAndOneTapResets():Unit=withOffscreenUi{ui->
  var steps by mutableIntStateOf(0);val chosen=mutableListOf<Int>();val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){PitchControls(FixtureTracks.all.first(),steps){steps=it;chosen+=it}}}
  suspend fun frames(){repeat(4){Snapshot.sendApplyNotifications();scene.render(System.nanoTime()).close();delay(10)}}
  fun nodes():List<SemanticsNode>{
   fun all(n:SemanticsNode):List<SemanticsNode> = listOf(n)+n.children.flatMap(::all)
   return scene.semanticsOwners.flatMap{all(it.rootSemanticsNode)}
  }
  suspend fun setPitch(value:Float){
   val n=nodes().first{it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any{d->d=="Pitch (Key)"}}
   assertNotNull(n.config.getOrNull(SemanticsActions.SetProgress)?.action).invoke(value)
   frames()
  }
  suspend fun click(label:String){val n=nodes().first{it.config.getOrNull(SemanticsProperties.Text).orEmpty().any{t->t.text==label}};scene.sendPointerEvent(PointerEventType.Press,n.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,n.boundsInRoot.center,buttons=PointerButtons());frames()}
  try{
   frames()
   assertTrue(scene.renderedText().any{it=="Pitch (Key)"})
   assertTrue(scene.renderedText().any{it=="0 semitones"})
   assertFalse(scene.renderedText().any{it.contains("resets when Riff restarts")})
   setPitch(10f);assertEquals(6,steps);assertTrue(scene.renderedText().any{it=="${pitchLabel(6)} semitones"})
   click("Reset pitch");assertEquals(0,steps);assertTrue(scene.renderedText().any{it=="${pitchLabel(0)} semitones"})
   setPitch(-10f);assertEquals(-6,steps);assertTrue(scene.renderedText().any{it=="${pitchLabel(-6)} semitones"})
   click("Reset pitch");assertEquals(0,steps)
  }finally{scene.close()}
  assertTrue(java.awt.Window.getWindows().isEmpty())
 }
 @Test fun liveAndLongRecordingsExplainTheUnavailableControlAndAPodcastHasNone():Unit=withOffscreenUi{ui->
  val song=FixtureTracks.all.first()
  for(blocked in listOf(song.copy(isLive=true),song.copy(durationMs=14400001))){val sent=mutableListOf<Int>();val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){PitchControls(blocked,0){sent+=it}}};try{repeat(4){Snapshot.sendApplyNotifications();scene.render(System.nanoTime()).close();delay(10)};val text=scene.renderedText();assertTrue(text.contains(pitchUnavailable(blocked)));assertFalse(text.contains("Raise pitch"));assertTrue(sent.isEmpty())}finally{scene.close()}}
  val podcast=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){PitchControls(song.copy(isEpisode=true),0){}}}
  try{podcast.render().close();assertTrue(podcast.renderedText().none{"Pitch" in it})}finally{podcast.close()}
 }
}
