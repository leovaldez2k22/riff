package com.musicglass.desktop
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
internal object PlaylistImportGallery {
    fun render():List<java.io.File>{
        val p=importPreviewFixture()
        val states=listOf("Picker" to PlaylistImportState(),"Lists" to p.copy(picked=null,matches=emptyList(),lists=p.lists+ImportedList("Morning",p.lists.single().rows)),"Matching" to p.copy(busy=true,progress=1,message="Matching 2 of 3"),"Preview" to p,"Error" to PlaylistImportState(message="No readable playlist. M3U URLs are refused."),"Saved" to p.copy(saved=true,message="Saved 1 song to Evening"))
        return states.flatMap{(name,state)->listOf(IntSize(800,600),IntSize(1280,800)).map{size->OffscreenGallery.renderScreen("Import-$name",size,1f){RiffTheme(true){Box(Modifier.fillMaxSize().background(RiffColors.ink)){ImportStage(state,{})}}}}}
    }
}
