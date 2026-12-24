package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import java.io.File
import java.util.concurrent.TimeUnit

/** Actual lyrics surfaces with a memory host; no OS window or clipboard is used. */
internal object PhaseEightGallery {
    fun render(host:DesktopHost):List<File> {
        val files=mutableListOf<File>()
        val track=host.snapshot.currentTrack
        val lines=listOf(
            LyricLine(0,6000,"A quiet opening line",knownEnd=true),
            LyricLine(6000,12000,"तुम ही हो",parts=listOf(LyricPart(6000,8500,0,3),LyricPart(8500,12000,4,9)),knownEnd=true,romanized="tum hi ho"),
            LyricLine(16000,22000,"ありがとう",knownEnd=true,romanized="arigatou",romanizedAuto=true),
            LyricLine(22000,28000,"The last light of the evening",knownEnd=true))
        val document=LyricsDocument("Gallery word source","",lines)
        host.dispatch(DesktopCommand.SeekTo(8000));host.awaitIdle().get(20,TimeUnit.SECONDS)
        val context=DesktopHost::class.java.getDeclaredField("context").apply{isAccessible=true}.get(host) as HostContext
        for(reduced in listOf(false,true))for(mode in LyricsRomanMode.entries){
            val loaded=LyricsLoadState.Loaded(document,200,romanMode=mode,documentId="gallery-lyrics")
            context.enqueue{context.mutableState.value=context.snapshot.copy(lyricsState=loaded,lyricsTrackId=track.id,lyricsTrackScope=track.scope,lyricsRomanMode=mode)}
            host.awaitIdle().get(20,TimeUnit.SECONDS)
            for(surface in LyricsSurface.entries){
                val sizes=if(surface==LyricsSurface.Mini)listOf(IntSize(360,460))else listOf(IntSize(1280,800),IntSize(800,600))
                for(size in sizes){
                    files+=OffscreenGallery.renderScreen("Lyrics-${surface.name}-${mode.name}-${if(reduced)"Reduced"else"Full"}",size,1f){
                        CompositionLocalProvider(LocalDesktopHost provides host,LocalGlassStyle provides desktopGlassStyle(if(reduced)GlassQuality.Solid else GlassQuality.Full)){
                            RiffTheme(reduced){RiffShellSurface({track},if(reduced)GlassQuality.Solid else GlassQuality.Full){
                                val position=remember{mutableStateOf(8000L)}
                                when(surface){
                                    LyricsSurface.Inspector->Box(Modifier.fillMaxSize().padding(RiffSpace.screenEdge)){LyricsView(track,position,{},surface=surface)}
                                    LyricsSurface.Player->Box(Modifier.fillMaxSize().padding(RiffSpace.screenEdge)){LyricsView(track,position,{},surface=surface)}
                                    LyricsSurface.Mini,LyricsSurface.MiniExpanded->MiniPlayerContent(track,false,position=position,volume=1f,isExpanded=true,onTogglePlay={},onNext={},onPrevious={},onToggleExpand={},onRestoreMain={})
                                }
                            }}
                        }
                    }
                }
            }
        }
        for(size in listOf(IntSize(800,600),IntSize(1280,800)))files+=OffscreenGallery.renderScreen("Lyrics-Timing",size,1f){RiffTheme(true){Box(Modifier.fillMaxSize()){LyricsTiming(LyricsLoadState.Loaded(document,350,findingFiner=true),{},{}){}}}}
        return files
    }
}
