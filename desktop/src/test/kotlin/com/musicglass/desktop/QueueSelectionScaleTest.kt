package com.musicglass.desktop

import org.junit.Test
import kotlin.test.*

/** R3.20 B1: Play next stays linear and untitled songs are never one recording. */
class QueueSelectionScaleTest {
    private fun song(id:String,title:String="T"):SongItem=FixtureTracks.cinnamonGirl.copy(id="youtube:$id",title=title,sourcePath=null)
    private fun id(prefix:String,n:Int):String="$prefix%010d".format(n)

    @Test fun fiveThousandPicksAgainstFiveThousandQueuedAreLinear() {
        val queued=(0 until 5000).map{song(id("q",it))}
        val picks=(0 until 5000).map{song(id("p",it))}
        val started=System.nanoTime()
        val plan=playNextSelection(picks,queued)
        val ms=(System.nanoTime()-started)/1_000_000
        assertEquals(5000,plan.tracks.size)
        assertEquals(0,plan.skipped)
        assertTrue(ms<200,"a 5,000 by 5,000 selection took $ms ms")
    }

    @Test fun picksAlreadyQueuedAreSkippedOnceEach() {
        val queued=(0 until 100).map{song(id("q",it))}
        val picks=(0 until 100).map{song(id("q",it))}+(0 until 10).map{song(id("p",it))}
        val plan=playNextSelection(picks,queued)
        assertEquals(10,plan.tracks.size);assertEquals(100,plan.skipped)
    }

    @Test fun twoUntitledSongsAreBothAdded() {
        val first=song(id("a",1),"")
        val second=song(id("a",2),"")
        val plan=playNextSelection(listOf(first,second),emptyList())
        assertEquals(listOf(first.id,second.id),plan.tracks.map{it.id})
    }

    @Test fun radioSuggestionsKeepTwoUntitledSongsApart() {
        val one=ProviderHomeCard("","Artist",null,videoId=id("u",1))
        val two=ProviderHomeCard("","Artist",null,videoId=id("u",2))
        assertEquals(2,radioCandidates(listOf(one,two),emptyList()).size)
        val queued=QueueEntry("e",song(id("u",1),""))
        assertEquals(listOf(id("u",2)),radioCandidates(listOf(one,two),listOf(queued)).map{it.id.removePrefix("youtube:")})
    }
}
