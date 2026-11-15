package com.musicglass.desktop

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import kotlin.test.*

class PointerContractsTest {
    private fun scene(scale:Float=1f,content:@Composable ()->Unit)=ImageComposeScene((300*scale).toInt(),(200*scale).toInt(),Density(scale),Dispatchers.Unconfined) {
        RiffTheme(true) { content() }
    }
    private fun frames(scene:ImageComposeScene,start:Long=0L) {repeat(5){Snapshot.sendApplyNotifications();scene.render(start+it*16_000_000L).close()}}
    private fun drag(scene:ImageComposeScene,from:Offset,to:Offset) {
        scene.sendPointerEvent(PointerEventType.Move,from)
        scene.sendPointerEvent(PointerEventType.Press,from,buttons=PointerButtons(isPrimaryPressed=true))
        for(i in 1..6)scene.sendPointerEvent(PointerEventType.Move,from+(to-from)*(i/6f),buttons=PointerButtons(isPrimaryPressed=true))
        scene.sendPointerEvent(PointerEventType.Release,to,buttons=PointerButtons())
        frames(scene,200_000_000L)
    }
    @Test fun scrollStateThumbDragMovesContentAtBothDensities() {
        for(scale in listOf(1f,1.5f)) {
            lateinit var state:ScrollState
            val scene=scene(scale){state=rememberScrollState();Column(Modifier.size(200.dp,150.dp).riffVerticalScroll(state)){repeat(60){Box(Modifier.size(180.dp,30.dp))}}}
            try {frames(scene);assertEquals(0,state.value);drag(scene,Offset(198f,10f)*scale,Offset(198f,100f)*scale);assertTrue(state.value>0,"scale=$scale value=${state.value}")}
            finally{scene.close()}
        }
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    @Test fun lazyListThumbDragMovesList() {
        lateinit var state:LazyListState
        val scene=scene {state=rememberLazyListState();RiffLazyColumn(Modifier.size(200.dp,150.dp),state){items(100){Box(Modifier.size(180.dp,30.dp))}}}
        try {frames(scene);drag(scene,Offset(198f,10f),Offset(198f,110f));assertTrue(state.firstVisibleItemIndex>0)}finally{scene.close()}
    }
    @Test fun dividerGesturePreviewsThenPersistsOnce() {
        for(scale in listOf(1f,1.5f)) {
            val commits=mutableListOf<Float>();val previews=mutableListOf<Float?>()
            val scene=scene(scale){WorkspaceDivider("Sidebar",224.dp,180.dp,320.dp,224.dp,true,{commits+=it.value},onPreviewWidthChange={previews+=it?.value})}
            try {frames(scene);drag(scene,Offset(4f,50f)*scale,Offset(64f,50f)*scale)
                assertEquals(1,commits.size);assertTrue(commits.single() in 250f..284f,"$scale: $commits")
                assertTrue(previews.filterNotNull().size>1);assertNull(previews.last())
            }finally{scene.close()}
        }
    }
    @Test fun artworkSeekClampsFiveAndThirtySecondSteps() {
        assertEquals(0L,artworkSeekPosition(1000,100000,false))
        assertEquals(100000L,artworkSeekPosition(98000,100000,true))
        assertEquals(35000L,artworkSeekPosition(5000,100000,true,true))
        assertEquals(0L,artworkSeekPosition(5000,0,true))
    }
    @Test fun selectionRangesAndDuplicateOccurrenceKeysStayIndependent() {
        val selection=RowSelection(listOf("song:0","song:1","other:2","last:3"))
        selection.click("song:0",false,false);selection.click("other:2",false,true)
        assertEquals(setOf("song:0","song:1","other:2"),selection.selected)
        selection.click("song:1",true,false);assertEquals(setOf("song:0","other:2"),selection.selected)
        selection.all();selection.update(listOf("song:1","last:3"));assertEquals(setOf("song:1","last:3"),selection.selected)
    }
    @Test fun actualSongDragReachesRegisteredPlaylistTarget() {
        val state=SongDragState();val received=mutableListOf<SongItem>();val song=FixtureTracks.all.first()
        val scene=scene {CompositionLocalProvider(LocalSongDrag provides state) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.size(100.dp).riffSongDragSource(song))
                Spacer(Modifier.width(50.dp))
                Box(Modifier.size(100.dp).riffSongDropTarget{received+=it})
            }
        }}
        try {frames(scene);drag(scene,Offset(40f,40f),Offset(200f,40f));assertEquals(listOf(song),received);assertNull(state.song)}finally{scene.close()}
    }
    @Test fun dragDropUsesSmallestLiveTargetAndClearsPayload() {
        val state=SongDragState();val received=mutableListOf<String>();val song=FixtureTracks.all.first()
        state.register("outer",Rect(0f,0f,200f,200f)){received+="outer"}
        state.register("inner",Rect(20f,20f,80f,80f)){received+="inner"}
        state.begin(song,Offset.Zero);state.move(Offset(40f,40f));assertTrue(state.drop());assertEquals(listOf("inner"),received);assertNull(state.song)
        state.unregister("inner");state.begin(song,Offset(40f,40f));assertTrue(state.drop());assertEquals(listOf("inner","outer"),received)
        state.begin(song,Offset(400f,400f));assertFalse(state.drop());assertNull(state.song)
    }
}
