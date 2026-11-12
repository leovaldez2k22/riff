package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import java.io.File

/** Real nonfocusable selection popup and occurrence checks; no provider, window or audio output. */
internal object SelectionGallery {
    fun render():List<File> = listOf(IntSize(800,600),IntSize(1280,800)).flatMap{size->listOf(false,true).map{reduced->
        var ready=false
        OffscreenGallery.renderScreen("Selection-ThreePicks-reduced$reduced",size,1f,ready={ready}){
            RiffTheme(true){CompositionLocalProvider(LocalMotionPolicy provides MotionPolicy(reduced,1f)){
                val songs=remember{FixtureTracks.all.take(4)};val keys=remember{songs.indices.map{"occurrence:$it"}}
                RiffShellSurface({songs.first()},GlassQuality.Full){
                    RiffTrackSelectionScope(keys,keys.zip(songs).toMap(),dispatch={}){
                        val selection=checkNotNull(LocalRowSelection.current)
                        var seeded by remember{mutableStateOf(false)}
                        SideEffect{if(!seeded){listOf(1,3,2).forEach{selection.toggle(keys[it])};seeded=true};ready=selection.picks.size==3}
                        Column(Modifier.fillMaxSize().padding(RiffSpace.screenEdge),verticalArrangement=Arrangement.spacedBy(RiffSpace.item)){
                            RiffText("Songs · selected in tap order",style=RiffText.sectionHeading)
                            songs.forEachIndexed{index,song->TrackListRow(song,selectionKey=keys[index]){}}
                        }
                    }
                }
            }}
        }
    }}
}
