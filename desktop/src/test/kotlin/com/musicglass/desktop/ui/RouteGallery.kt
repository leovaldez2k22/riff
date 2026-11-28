package com.musicglass.desktop
import androidx.compose.ui.unit.IntSize
internal object RouteGallery {
 fun render()=listOf(IntSize(800,600),IntSize(1280,800)).flatMap{size->listOf(false,true).map{enabled->OffscreenGallery.renderScreen("OutputRoutes-$enabled",size,1f){RiffTheme(true){RouteOptions(enabled,enabled){}}}}}
}
