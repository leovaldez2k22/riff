package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import java.io.File

internal object SharingReplayGallery {
    private val song=FixtureTracks.all.first().copy(id="youtube:Ab-_12345cd",scope="guest",durationMs=200000)
    fun render():List<File> = buildList {
        for(size in listOf(IntSize(800,600),IntSize(1280,800))) {
            add(OffscreenGallery.renderScreen("Song-Link-Menu",size,1f){RiffTheme(true){RiffMenuPopup(songActions(song,ActionContext({},copyText={}))) {}}})
            for(known in listOf(false,true)) {
                val target=if(known)ReplayPeakState("song","guest",song.id,60000)else null
                add(OffscreenGallery.renderScreen("Replay-Dock-$known",size,1f){RiffTheme(true){Column(Modifier.fillMaxSize()){
                    Box(Modifier.weight(1f))
                    PlayerBar(song,false,false,position=remember{mutableStateOf(30000L)},volume=.5f,isShuffle=false,repeatMode=RepeatMode.Off,
                        onTogglePlay={},onNext={},onPrevious={},onSeek={},onVolumeChange={},onToggleShuffle={},onToggleRepeat={},onOpenFocusedPlayer={},onLyrics={},onSing={},
                        modifier=Modifier.padding(horizontal=RiffPlayerBar.sideGap,vertical=RiffPlayerBar.float),replay=target,onReplayJump={})
                }}})
                add(OffscreenGallery.renderScreen("Replay-Player-$known",size,1f){RiffTheme(true){NowPlayingStage(NowPlayingState(song,null,null,false,false,false,"song",null,null,0,false,target),remember{mutableStateOf(30000L)},{})}})
            }
        }
    }
}