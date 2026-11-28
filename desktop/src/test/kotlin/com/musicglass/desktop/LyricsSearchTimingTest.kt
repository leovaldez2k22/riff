package com.musicglass.desktop

import com.musicglass.data.*
import org.junit.Test
import kotlin.test.*

/** Standalone only: do not turn desktop-lane load into timing evidence. Invented text, no audio or windows. */
class LyricsSearchTimingTest {
    @Test fun tenThousandSongCandidateBudget() {
        val start=System.nanoTime()
        val index=(0 until 10000).map {i->
            val lines=(0 until 32).map {line->LyricLine(line*1000L,line*1000L+900,"Verse $line beneath the copper sky we travel softly past the river")}.toMutableList()
            lines[16]=lines[16].copy(text="Under the copper moon")
            lines[17]=lines[17].copy(text="we were dancing slow")
            lines[31]=lines[31].copy(text="uniquebridgezz$i")
            lyricsIndexSong(EmptyDesktopTrack.copy(id="timing-$i"),LyricsDocument("fixture","",lines))!!
        }
        println("LYRICS_INDEX songs=${index.size} lines=${index.sumOf{it.lines.size}} buildMs=${(System.nanoTime()-start)/1000000.0}")
        val queries=listOf("copper moon","moon we were","no such marble galaxy phrase","uniquebridgezz9999")
        if(java.lang.Boolean.getBoolean("riff.lyrics.memoryBaseline")){
            repeat(32){lyricsSearch(index,queries[it%queries.size])}
            val p95=queries.map{query->val samples=List(40){val before=System.nanoTime();lyricsSearch(index,query);(System.nanoTime()-before)/1000000.0}.sorted()
                val value=samples[37];println("LYRICS_MEMORY query=$query medianMs=${samples[20]} p95Ms=$value");value}
            println("LYRICS_MEMORY_WORST_P95_MS=${p95.max()}");return
        }
        val dir=kotlin.io.path.createTempDirectory("riff-lyrics-timing-").toFile()
        try {SqliteLibraryRepository(dir).use {store->
            val candidates=LyricsPhraseCandidates(store)
            val build=System.nanoTime()
            candidates.replace(Scopes.GUEST,index.asSequence().map{it.track.id to LyricsPhraseCandidates.songTokens(it.keys)})
            println("LYRICS_FTS_BUILD_MS="+(System.nanoTime()-build)/1000000.0)
            val byId=index.associateBy{it.track.id}
            fun search(query:String)=lyricsSearchCandidates(candidates,Scopes.GUEST,byId,query)
            repeat(32){search(queries[it%queries.size])}
            val samples=queries.associateWith {query->List(40){
                val before=System.nanoTime();val hits=search(query)
                val elapsed=(System.nanoTime()-before)/1000000.0
                when(query){"uniquebridgezz9999"->assertEquals(listOf("timing-9999"),hits.map{it.track.id});"no such marble galaxy phrase"->assertTrue(hits.isEmpty());else->assertEquals(50,hits.size)}
                elapsed
            }.sorted()}
            samples.forEach{(q,t)->println("LYRICS_FTS query=$q medianMs=${t[t.size/2]} p95Ms=${t[(t.size*95+99)/100-1]}")}
            val worst=samples.values.maxOf{it[(it.size*95+99)/100-1]}
            println("LYRICS_FTS_WORST_P95_MS=$worst")
            assertTrue(worst<=10.0,"Warm candidate search with exact confirmation must have p95 <=10 ms; got $worst")
        }}finally{dir.deleteRecursively()}
    }
}
