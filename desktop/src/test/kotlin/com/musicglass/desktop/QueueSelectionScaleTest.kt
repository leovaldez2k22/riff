package com.musicglass.desktop

import org.junit.Test
import kotlin.test.*

/** R3.20 B1: Play next stays linear and untitled songs are never one recording. */
class QueueSelectionScaleTest {
    private fun song(id:String,title:String="T"):SongItem=FixtureTracks.cinnamonGirl.copy(id="youtube:$id",title=title,sourcePath=null)
    private fun id(prefix:String,n:Int):String="$prefix%010d".format(n)

    @Test fun fiveThousandPicksAgainstFiveThousandQueuedAreLinear() {
        val queued=(0 until 5000).map{QueueEntry(song=song(id("q",it)))}
        val picks=(0 until 5000).map{song(id("p",it))}
        val started=System.nanoTime()
        val plan=playNextPlan(queued,queued.first().queueId,picks,20_000)
        val ms=(System.nanoTime()-started)/1_000_000
        assertEquals(5000,plan.placed.size)
        assertEquals(0,plan.skipped)
        assertTrue(ms<200,"a 5,000 by 5,000 selection took $ms ms")
    }

    @Test fun picksAlreadyQueuedMoveInsteadOfPlayingTwice() {
        val queued=(0 until 100).map{QueueEntry("q$it",song(id("q",it)),automatic=true)}
        val picks=listOf(90,40,0).map{song(id("q",it))}+song(id("p",0))
        val plan=playNextPlan(queued,"q0",picks)
        assertEquals(listOf("q0","q90","q40"),plan.entries.take(3).map{it.queueId});assertEquals(id("p",0),plan.entries[3].song.id.removePrefix("youtube:"))
        assertEquals(101,plan.entries.size);assertEquals(2,plan.moved);assertEquals(1,plan.skipped,"the song playing stays")
        assertTrue(plan.placed.none{it.automatic})
    }

    @Test fun aFullQueueStillMovesWhatItHolds() {
        val queued=(0 until 5).map{QueueEntry("q$it",song(id("q",it)))}
        val plan=playNextPlan(queued,"q1",listOf(song(id("p",1)),song(id("q",4)),song(id("q",0))),limit=5)
        assertEquals(listOf("q1","q4","q0","q2","q3"),plan.entries.map{it.queueId});assertEquals(1,plan.skipped)
    }

    @Test fun twoUntitledSongsAreBothAdded() {
        val first=song(id("a",1),"")
        val second=song(id("a",2),"")
        val plan=playNextPlan(emptyList(),null,listOf(first,second))
        assertEquals(listOf(first.id,second.id),plan.placed.map{it.song.id})
    }

    @Test fun radioSuggestionsKeepTwoUntitledSongsApart() {
        val one=ProviderHomeCard("","Artist",null,videoId=id("u",1))
        val two=ProviderHomeCard("","Artist",null,videoId=id("u",2))
        assertEquals(2,radioCandidates(listOf(one,two),emptyList()).size)
        val queued=QueueEntry("e",song(id("u",1),""))
        assertEquals(listOf(id("u",2)),radioCandidates(listOf(one,two),listOf(queued)).map{it.id.removePrefix("youtube:")})
    }
}
