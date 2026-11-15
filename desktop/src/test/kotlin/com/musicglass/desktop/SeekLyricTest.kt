package com.musicglass.desktop

import org.junit.Test
import kotlin.test.*

/** Owner, 13 Nov: the lyric shown under the seek bar while it is dragged. */
class SeekLyricTest {
    private fun line(start:Long,end:Long,text:String,gap:Boolean=false)=LyricLine(start,end,text,gap=gap)
    private val timed=LyricsDocument("test","",listOf(line(1_000,4_000,"First line"),line(20_000,24_000,"Second line")))
    private fun loaded(document:LyricsDocument=timed,offsetMs:Long=0)=LyricsLoadState.Loaded(document,offsetMs)

    @Test fun theLineSungAtTheDragPosition() {
        assertEquals("First line",seekLyricLine(loaded(),2_000))
        assertEquals("Second line",seekLyricLine(loaded(),21_000))
        assertNull(seekLyricLine(loaded(),12_000),"nothing between lines")
    }

    @Test fun untimedLyricsHaveNoLine() {
        val plain=LyricsDocument("test","",listOf(LyricLine(-1,-1,"Words")))
        assertNull(seekLyricLine(loaded(plain),5_000))
    }

    @Test fun theSharedOffsetMovesTheLineWithTheDrag() {
        assertEquals("First line",seekLyricLine(loaded(offsetMs=1_000),1_500),"1.5 s + 1.0 s = 2.5 s")
    }

    @Test fun aGapOrBlankTextShowsNothing() {
        val gapped=LyricsDocument("test","",listOf(line(0,2_000,"",gap=true),line(5_000,8_000,"   ")))
        assertNull(seekLyricLine(loaded(gapped),1_000))
        assertNull(seekLyricLine(loaded(gapped),6_000))
    }

    @Test fun noLoadedLyricsShowsNothing() {
        assertNull(seekLyricLine(null,2_000))
    }
}
