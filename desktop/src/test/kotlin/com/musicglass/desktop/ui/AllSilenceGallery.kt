package com.musicglass.desktop
import androidx.compose.ui.unit.IntSize
internal object AllSilenceGallery {
 fun render()=listOf(IntSize(800,600),IntSize(1280,800)).flatMap{size->listOf(false,true).map{enabled->
  OffscreenGallery.renderScreen("All-silence-${if(enabled)"on"else"off"}",size,1f){RiffTheme(true){SilenceOptions(enabled,false){}}}
 }}
}
