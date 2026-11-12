package com.musicglass.desktop

import androidx.compose.runtime.*
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.pointer.*
import com.musicglass.data.NeverPlayEntry
import java.io.File

internal object NeverPlayGallery {
    fun render():List<File>{
        val token=AccountToken("guest",0,"gallery")
        val song=NeverPlayEntry("Ab-_12345cd",false,"A song I do not want in automatic playback")
        val artist=NeverPlayEntry("UCabcdefghijklmnopqrstuv",true,"An artist blocked only for this account")
        val files=mutableListOf<File>()
        for(size in listOf(IntSize(800,600),IntSize(1280,800)))for(empty in listOf(false,true)){
            var clicked=false
            fun settled(scene:ImageComposeScene):Boolean{
                if("Not interested" in scene.renderedText())return true
                if(!clicked){
                    fun find(node:SemanticsNode):SemanticsNode?=if(node.config.getOrNull(SemanticsProperties.Text).orEmpty().any{it.text=="Library"})node else node.children.firstNotNullOfOrNull(::find)
                    val node=scene.semanticsOwners.firstNotNullOf{find(it.rootSemanticsNode)}
                    scene.sendPointerEvent(PointerEventType.Press,node.boundsInRoot.center,buttons=PointerButtons(isPrimaryPressed=true));scene.sendPointerEvent(PointerEventType.Release,node.boundsInRoot.center,buttons=PointerButtons());clicked=true
                }
                return false
            }
            files+=OffscreenGallery.renderScreen("NeverPlay-Settings-empty$empty",size,1f,settled=::settled){RiffTheme(true){SettingsStage(DesktopSettings(),{},neverPlay=if(empty)emptyList()else listOf(song,artist),neverPlayToken=token)}}
        }
        for(blocked in listOf(false,true))files+=OffscreenGallery.renderScreen("NeverPlay-Menu-blocked$blocked",IntSize(800,600),1f){RiffTheme(true){
            val track=FixtureTracks.all.first().copy(id="youtube:${song.key}",scope="guest",sourcePath=null,artistId=artist.key)
            RiffMenuPopup(neverPlayActions(track,if(blocked)listOf(song,artist)else emptyList(),token,{})){}
        }}
        files+=SelectionGallery.render()
        return files
    }
}
