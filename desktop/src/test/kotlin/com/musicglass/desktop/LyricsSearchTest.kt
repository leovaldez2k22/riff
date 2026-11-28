package com.musicglass.desktop

import org.junit.Assert.*
import org.junit.Test

/** Feature 7 (owner, Q7): a phrase found in the lyrics held with downloads; made-up lyrics only. */
class LyricsSearchTest {
    private fun track(id: String, title: String) = EmptyDesktopTrack.copy(id=id,title=title,artist="Someone")
    private fun doc(vararg lines: String) = LyricsDocument("LRCLIB", "https://lrclib.net", lines.mapIndexed { i, text -> LyricLine(i * 1000L, i * 1000L + 900, text) })
    private val index = listOfNotNull(
        lyricsIndexSong(track("a", "Untitled one"), doc("Under the copper moon", "we were dancing, slow")),
        lyricsIndexSong(track("b", "Canción"), doc("Mi corazón está en la playa")),
        lyricsIndexSong(track("c", "Song C"), doc("夜空に光る星", "遠くへ行こう")),
        lyricsIndexSong(track("d", "Empty"), doc()),
        lyricsIndexSong(track("e", "Instrumental"), LyricsDocument("LRCLIB", "x", emptyList(), true)))

    @Test fun aVerseFindsASongWhoseTitleHasNoneOfItsWords() {
        val hits = lyricsSearch(index, "copper moon")
        assertEquals(listOf("a"), hits.map { it.track.id })
        assertEquals("Under the copper moon", hits.single().excerpt)
    }

    @Test fun accentsCasePunctuationAndLineBreaksDoNotMatter() {
        assertEquals(listOf("b"), lyricsSearch(index, "CORAZON esta").map { it.track.id })
        val across = lyricsSearch(index, "moon, we were")
        assertEquals("Under the copper moon / we were dancing, slow", across.single().excerpt)
    }

    @Test fun scriptsWithoutSpacesMatchInsideALine() {
        assertEquals(listOf("c"), lyricsSearch(index, "光る星").map { it.track.id })
    }

    @Test fun tooShortOrMissingPhrasesFindNothing() {
        assertTrue(lyricsSearch(index, "the").isEmpty())
        assertTrue(lyricsSearch(index, "  ,, ").isEmpty())
        assertTrue(lyricsSearch(index, "nothing like this").isEmpty())
        assertTrue(lyricsSearch(emptyList(), "copper moon").isEmpty())
        assertEquals(3, index.size)
    }

    @Test fun widthMinimumAndCapMatchAndroid() {
        val many=(0..60).map{lyricsIndexSong(track("$it","No title match"),doc("Ｆｕｌｌ width chorus", "夜空"))!!}
        assertEquals(50,lyricsSearch(many,"full width").size)
        assertEquals((0..49).map{it.toString()},lyricsSearch(many,"full width").map{it.track.id})
        assertTrue(lyricsSearch(many,"夜").isEmpty());assertEquals(50,lyricsSearch(many,"夜空").size)
        assertTrue(lyricsSearch(many,"ful").isEmpty())
    }
    @Test fun singleLineHasPriorityAndThreeLinesNeverJoin() {
        val song=lyricsIndexSong(track("x","x"),doc("copper", "moon", "copper moon later"))!!
        assertEquals(2,lyricsSearch(listOf(song),"copper moon").single().line)
        assertTrue(lyricsSearch(listOf(lyricsIndexSong(track("y","y"),doc("alpha","beta","gamma"))!!),"alpha beta gamma").isEmpty())
    }
    @Test fun onlyOriginalNonGapLinesAreIndexed() {
        val line=LyricLine(0,1000,"Original text",romanized="secret romanization",translations=mapOf("en" to "secret translation"))
        val song=lyricsIndexSong(track("x","x"),LyricsDocument("fixture","",listOf(line,line.copy(text="secret gap",gap=true))))!!
        assertTrue(lyricsSearch(listOf(song),"secret").isEmpty())
        assertEquals("Original text",lyricsSearch(listOf(song),"original").single().excerpt)
    }
    @Test fun highlightsPreserveOriginalAccentsWidthAndLineSeparators() {
        for((text,query,expected) in listOf(Triple("Mi corazón está","corazon","corazón"),Triple("ＡＢＣＤ text","abcd","ＡＢＣＤ"),Triple("moon / we were","moon we","moon / we"),Triple("𐐀𐐁 song","𐐨𐐩","𐐀𐐁"))){
            val span=checkNotNull(lyricsSearchHighlight(text,query));assertEquals(expected,text.substring(span))
            val annotated=lyricsSearchExcerpt(LyricsSearchHit(track("x","x"),text,0,span))
            assertEquals(expected,annotated.text.substring(annotated.spanStyles.single().start,annotated.spanStyles.single().end))
        }
    }
}
