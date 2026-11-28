package com.musicglass.desktop
import androidx.compose.ui.unit.IntSize
internal object M4aExportGallery {
 fun render():List<java.io.File> = listOf(IntSize(800,600),IntSize(1280,800)).flatMap{size->
    listOf(M4aView(1,M4aPhase.Asking,"Fixture song",M4aMode.CopyAac,true),M4aView(2,M4aPhase.Asking,"Fixture song",M4aMode.ConvertAac,true),M4aView(3,M4aPhase.Working,"Fixture song",M4aMode.ConvertAac,progress=.45f),M4aView(4,M4aPhase.Result,message="Export cancelled. No unfinished export was kept.")).map{view->
        OffscreenGallery.renderScreen("M4aExport-${view.operation}-${view.phase}",size,1f){RiffTheme(true){M4aExportPanel(view,{})}}
    }
 }
}
