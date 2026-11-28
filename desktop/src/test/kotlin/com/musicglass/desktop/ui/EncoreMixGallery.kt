package com.musicglass.desktop
import androidx.compose.ui.unit.IntSize
import com.musicglass.data.PageState
internal object EncoreMixGallery {
    fun render():List<java.io.File> = listOf(IntSize(800,600),IntSize(1280,800)).flatMap{size->listOf(1f,1.5f).flatMap{density->listOf(false,true).map{empty->
        OffscreenGallery.renderScreen(if(empty)"EncoreMixEmpty"else"EncoreMixHome",size,density){RiffTheme(true){HomeStage(HomeScreenState(PageState.Ready(emptyList()),emptyList(),null,emptyList(),false,emptyList(),mixes=if(empty)emptyList()else encoreMixUiFixture()),{},null)}}
    }}}
}
