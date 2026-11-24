package com.musicglass.desktop

import org.junit.Test
import kotlin.test.*

/** Every Android SongSelectionTest case, plus desktop range/sort behavior. */
class SongSelectionTest {
    private fun song(id:String,live:Boolean=false)=FixtureTracks.all.first().copy(id="youtube:$id",title=id,scope="guest",sourcePath=null,isLive=live)
    @Test fun picksKeepTapOrderAndTwoRowsOfOneSongAreTwoPicks(){
        val songs=listOf(song("songBBBBBBB"),song("songDDDDDDD"),song("songCCCCCCC"),song("songBBBBBBB"))
        val selection=RowSelection(listOf("row:1","row:3","row:2","row:7"));selection.rememberSongs(selection.order.zip(songs).toMap())
        selection.toggle("row:1");selection.toggle("row:3");selection.toggle("row:2")
        assertEquals(listOf("songBBBBBBB","songDDDDDDD","songCCCCCCC"),selection.resolve(selection.picks).map{it.title})
        selection.toggle("row:7");assertEquals(4,selection.picks.size);assertTrue("row:1" in selection.selected&&"row:7" in selection.selected)
        selection.toggle("row:3");assertEquals(listOf("songBBBBBBB","songCCCCCCC","songBBBBBBB"),selection.resolve(selection.picks).map{it.title})
        selection.clear();assertTrue(selection.selected.isEmpty())
    }
    @Test fun playNextLeavesOutQueuedSongsRepeatsAndLiveStreams(){
        val result=playNextSelection(listOf(song("songBBBBBBB"),song("songDDDDDDD"),song("songBBBBBBB"),song("songAAAAAAA"),song("liveLLLLLLL",true)),listOf(song("songAAAAAAA")))
        assertEquals(listOf("songBBBBBBB","songDDDDDDD"),result.tracks.map{it.title});assertEquals(3,result.skipped)
        assertEquals(SelectionQueuePlan(emptyList(),0),playNextSelection(emptyList(),emptyList()))
    }
    @Test fun reverseSortDoesNotReversePicksAndRangesAppendInListOrder(){
        val selection=RowSelection(listOf("A","B","C","D","E"))
        selection.toggle("B");selection.toggle("D");selection.toggle("C")
        selection.update(listOf("E","D","C","B","A"));assertEquals(listOf("B","D","C"),selection.picks)
        selection.clear();selection.toggle("A");selection.click("C",true,true)
        assertEquals(listOf("A","C","B"),selection.picks,"range is appended in current visible order")
        selection.all();assertEquals(listOf("A","C","B","E","D"),selection.picks)
    }
    @Test fun disappearedRowsPruneWhilePagingKeepsCapturedSongs(){
        val selection=RowSelection(listOf("a","b"));selection.rememberSongs(mapOf("a" to song("songAAAAAAA")))
        selection.toggle("a");selection.update(listOf("b","c"),true);assertEquals(listOf("a"),selection.picks);assertEquals(1,selection.resolve(selection.picks).size)
        selection.update(listOf("c"));assertTrue(selection.picks.isEmpty())
    }
    @Test fun liveFlagSurvivesProviderAndSessionConversion(){
        val live=ProviderHomeCard("Live","Artist",null,videoId="liveLLLLLLL",kind=CatalogKind.Live).song()
        assertTrue(live.isLive);assertTrue(songFromSession(live.toSessionJson()).isLive)
    }
    /**
     * DESK-UI-KIT-1-02: a plain Shift-click used to union with the earlier picks, so a bulk like, queue or playlist
     * action hit songs the user never selected.
     */
    @Test fun aPlainShiftClickReplacesThePicksWhileCtrlShiftExtendsThem(){
        val selection=RowSelection(listOf("A","B","C","D","E"))
        selection.click("A",true,false);selection.click("E",true,false)
        assertEquals(listOf("A","E"),selection.picks)
        selection.click("C",false,true)
        assertEquals(listOf("C","D","E"),selection.picks,"plain Shift takes only the range")
        selection.click("B",true,true)
        assertEquals(listOf("C","D","E","B"),selection.picks,"Ctrl+Shift still adds the range")
    }

    @Test fun aClickPlaysUntilSomethingIsPickedThenItTicks(){
        val selection=RowSelection(listOf("A","B","C"));var played=0
        songClick(selection,"A",false,false){played++}
        assertEquals(1,played,"a click plays");assertTrue(selection.selected.isEmpty())
        selection.toggle("B") // a long press starts picking
        songClick(selection,"C",false,false){played++}
        assertEquals(1,played);assertEquals(listOf("B","C"),selection.picks)
        songClick(selection,"B",false,false){played++}
        assertEquals(listOf("C"),selection.picks)
        songClick(selection,"C",false,false){played++}
        assertTrue(selection.selected.isEmpty())
        songClick(selection,"A",false,false){played++};assertEquals(2,played,"plays again once nothing is picked")
        songClick(selection,"A",true,false){played++};assertEquals(setOf("A"),selection.selected,"Ctrl+click still picks")
    }
}
