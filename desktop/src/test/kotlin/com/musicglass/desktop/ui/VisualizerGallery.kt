package com.musicglass.desktop
import androidx.compose.ui.unit.IntSize
internal object VisualizerGallery {
 fun render()=listOf(IntSize(800,600),IntSize(1280,800)).flatMap{size->listOf(false,true).map{still->OffscreenGallery.renderScreen("Visualizer-${if(still)"still"else"bars"}",size,1f){RiffTheme(true){VisualizerBars(visualizerStill(),still)}}}}
}
