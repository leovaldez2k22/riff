package com.musicglass.desktop
import androidx.compose.ui.unit.IntSize
internal object AccountLibraryGallery {
 fun render():List<java.io.File> = listOf(IntSize(800,600),IntSize(1280,800)).flatMap{size->listOf("Saved","Refreshing","Reconnect","SignedOut").map{name->
    val saved=accountLibraryUiFixture()
    val state=when(name){"Refreshing"->saved.copy(refreshing=true);"Reconnect"->saved.copy(connected=false,message="Reconnect to refresh your account library.");"SignedOut"->AccountLibraryView();else->saved}
    OffscreenGallery.renderScreen("AccountLibrary-$name",size,1f){RiffTheme(true){AccountLibraryStage(state,{})}}
 }}
}
