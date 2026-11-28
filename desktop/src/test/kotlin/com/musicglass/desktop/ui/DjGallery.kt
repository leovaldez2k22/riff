package com.musicglass.desktop
import com.musicglass.desktop.automix.*
import androidx.compose.ui.unit.IntSize
internal object DjGallery {
 fun render()=listOf(IntSize(800,600),IntSize(1280,800)).flatMap{size->listOf(false,true).map{held->
  OffscreenGallery.renderScreen("Dj-${if(held)"Held"else"Preview"}",size,1f){RiffTheme(true){DjOrderPanel(djUiFixture(if(held)DjProgress(1,2,true)else null),DjMode.WindDown,{})}}
 }}
}
