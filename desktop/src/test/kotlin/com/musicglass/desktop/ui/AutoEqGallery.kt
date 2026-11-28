package com.musicglass.desktop
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
internal object AutoEqGallery {
    fun render():List<java.io.File> = listOf(IntSize(800,600),IntSize(1280,800)).flatMap{size->EqMode.entries.map{mode->
        OffscreenGallery.renderScreen("AutoEq-$mode",size,1f,settled={scene->mode==EqMode.Dynamic||scene.renderedText().any{it.contains("Measured by oratory1990")}}){
            RiffTheme(true){RiffLazyColumn(Modifier.fillMaxSize().background(RiffColors.ink).padding(RiffSpace.item)){
                item{CanonicalEqualizerControls(EqualizerConfig(enabled=true,mode=mode),null,{}, {}, {},"sennheiser hd 600")}
            }}
        }
    }}
}
