package com.musicglass.desktop
import androidx.compose.ui.unit.IntSize
internal object BlendGallery {
 fun render():List<java.io.File> = listOf(IntSize(800,600),IntSize(1280,800)).flatMap{size->
  listOf(BlendPhase.Preview,BlendPhase.Code,BlendPhase.Looking,BlendPhase.Saved,BlendPhase.Problem).map{phase->
   OffscreenGallery.renderScreen("Blend-$phase",size,1f){RiffTheme(true){BlendPanel(blendUiFixture(phase,if(phase==BlendPhase.Code)100 else 8),{},paste={})}}
  }
 }
}
