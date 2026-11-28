package com.musicglass.desktop
import androidx.compose.ui.unit.IntSize
internal object PitchGallery {
 fun render()=listOf(IntSize(800,600),IntSize(1280,800)).flatMap{size->listOf("neutral","up","down","episode","live").map{kind->val song=FixtureTracks.all.first().copy(isEpisode=kind=="episode",isLive=kind=="live");val steps=when(kind){"up"->6;"down"-> -6;else->0};OffscreenGallery.renderScreen("Pitch-$kind",size,1f){RiffTheme(true){PitchControls(song,steps){}}}}}
}
