package com.musicglass.desktop
import androidx.compose.ui.unit.IntSize
internal object AccountWriteGallery {
 fun render():List<java.io.File> = listOf(IntSize(800,600),IntSize(1280,800)).flatMap{size->listOf(AccountWritePhase.Playlists,AccountWritePhase.Sources,AccountWritePhase.ConfirmCopy,AccountWritePhase.Working,AccountWritePhase.Result).map{phase->
    OffscreenGallery.renderScreen("AccountWrite-${phase.name}",size,1f){RiffTheme(true){AccountWritePanel(accountWriteUiFixture(phase),{})}}
 }}
}
