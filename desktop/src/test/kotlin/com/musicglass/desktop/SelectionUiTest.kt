@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)
package com.musicglass.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.input.key.*
import kotlinx.coroutines.yield
import org.junit.Test
import kotlin.test.*

class SelectionUiTest {
    @Test fun keyboardOnlySelectionRangeTapOrderActionsAndEscape()=withOffscreenUi{ui->
        val songs=FixtureTracks.all.take(4);val keys=songs.indices.map{"row:$it"};val commands=mutableListOf<DesktopCommand>()
        lateinit var selection:RowSelection;var volumeShortcuts=0
        val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){RiffTrackSelectionScope(keys,keys.zip(songs).toMap(),dispatch=commands::add,
            modifier=Modifier.onKeyEvent{event->if(ShortcutRegistry.match(event,false)?.id=="volume-up"){volumeShortcuts++;true}else false}){
            selection=checkNotNull(LocalRowSelection.current)
            Column{songs.forEachIndexed{index,song->TrackListRow(song,selectionKey=keys[index]){}}}
        }}}
        var frame=0L
        suspend fun frames(){repeat(5){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000L).close();yield()}}
        suspend fun key(value:Key,ctrl:Boolean=false,shift:Boolean=false){scene.sendKeyEvent(KeyEvent(value,KeyEventType.KeyDown,isCtrlPressed=ctrl,isShiftPressed=shift));scene.sendKeyEvent(KeyEvent(value,KeyEventType.KeyUp,isCtrlPressed=ctrl,isShiftPressed=shift));frames()}
        try{
            frames();key(Key.Tab);key(Key.Spacebar);assertEquals<List<DesktopCommand>>(listOf(DesktopCommand.TogglePlayPause),commands,"Space plays or pauses until songs are picked");commands.clear()
            key(Key.Spacebar,ctrl=true);assertEquals(listOf("row:0"),selection.picks)
            key(Key.DirectionUp,ctrl=true);assertEquals(1,volumeShortcuts);assertEquals("row:0",selection.focusedKey)
            key(Key.DirectionDown,shift=true);assertEquals(listOf("row:0","row:1"),selection.picks)
            key(Key.DirectionDown);key(Key.Spacebar);assertEquals(listOf("row:0","row:1","row:2"),selection.picks)
            key(Key.Enter,ctrl=true)
            assertEquals(1,commands.size);assertEquals(songs.take(3),assertIs<DesktopCommand.QueueSelection>(commands.single()).tracks)
            assertTrue(selection.picks.isEmpty())
            key(Key.A,ctrl=true);assertEquals(4,selection.picks.size);key(Key.Escape);assertTrue(selection.selected.isEmpty())
            assertTrue(java.awt.Window.getWindows().isEmpty())
        }finally{scene.close()}
    }
    @Test fun shiftArrowsContinueBeyondTheLazyViewport()=withOffscreenUi{ui->
        val song=FixtureTracks.all.first();val keys=List(40){"row:$it"};lateinit var selection:RowSelection
        val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){RiffTrackSelectionScope(keys,keys.associateWith{song},dispatch={}){
            selection=checkNotNull(LocalRowSelection.current)
            RiffLazyColumn{items(keys.size){index->TrackListRow(song.copy(title="Viewport song $index"),selectionKey=keys[index]){}}}
        }}}
        var frame=0L
        suspend fun frames(){repeat(5){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000L).close();yield()}}
        suspend fun key(value:Key,shift:Boolean=false){scene.sendKeyEvent(KeyEvent(value,KeyEventType.KeyDown,isShiftPressed=shift));scene.sendKeyEvent(KeyEvent(value,KeyEventType.KeyUp,isShiftPressed=shift));frames()}
        try{
            frames();key(Key.Tab);key(Key.Spacebar)
            repeat(20){key(Key.DirectionDown,true)}
            assertEquals(keys.take(21),selection.picks)
            assertEquals(keys[20],selection.focusedKey)
            assertTrue("Viewport song 20" in scene.renderedText(),"keyboard focus must scroll the selected row into view")
            key(Key.Escape);assertTrue(selection.picks.isEmpty());assertTrue(java.awt.Window.getWindows().isEmpty())
        }finally{scene.close()}
    }
    @Test fun albumPagingLoadingDoesNotDisposeEarlierOccurrencePicks()=withOffscreenUi{ui->
        val songs=FixtureTracks.all.take(2)
        var state by mutableStateOf(CollectionScreenState("album-id","album","Album","Artist",songs,com.musicglass.data.PageState.Ready(songs),1000))
        val commands=mutableListOf<DesktopCommand>()
        val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){AlbumDetailStage(state,commands::add)}}
        var frame=0L
        suspend fun frames(){repeat(5){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000L).close();yield()}}
        suspend fun key(value:Key,ctrl:Boolean=false){scene.sendKeyEvent(KeyEvent(value,KeyEventType.KeyDown,isCtrlPressed=ctrl));scene.sendKeyEvent(KeyEvent(value,KeyEventType.KeyUp,isCtrlPressed=ctrl));frames()}
        try{
            frames();key(Key.Tab);key(Key.A,true);assertTrue("2 selected" in scene.renderedText())
            state=state.copy(tracks=emptyList(),page=com.musicglass.data.PageState.Loading);frames()
            assertTrue("2 selected" in scene.renderedText(),"loading the rest is not leaving the album")
            state=state.copy(tracks=songs+songs,page=com.musicglass.data.PageState.Ready(songs+songs));frames()
            key(Key.A,true);assertTrue("4 selected" in scene.renderedText(),"the place in the list tells the same song twice apart")
            key(Key.Enter,true)
            assertEquals(songs+songs,assertIs<DesktopCommand.QueueSelection>(commands.single()).tracks)
        }finally{scene.close()}
    }
    @Test fun accountChangeAndLeavingListDisposeSelection()=withOffscreenUi{ui->
        var token by mutableStateOf(AccountToken("guest",0,"test"));var visible by mutableStateOf(true)
        lateinit var selection:RowSelection
        val song=FixtureTracks.all.first()
        val scene=ImageComposeScene(800,600,Density(1f),ui){RiffTheme(true){if(visible)RiffTrackSelectionScope(listOf("a"),mapOf("a" to song),accountToken=token){selection=checkNotNull(LocalRowSelection.current);TrackListRow(song,selectionKey="a") {}}}}
        var frame=0L
        suspend fun frames(){repeat(5){Snapshot.sendApplyNotifications();scene.render(frame++*16_000_000L).close();yield()}}
        try{
            frames();selection.toggle("a");frames();val old=selection
            token=token.copy(generation=1);frames();assertTrue(old.selected.isEmpty());assertTrue(selection.selected.isEmpty());assertNotSame(old,selection)
            selection.toggle("a");frames();val last=selection;visible=false;frames();assertTrue(last.selected.isEmpty());assertTrue(java.awt.Window.getWindows().isEmpty())
        }finally{scene.close()}
    }
}
