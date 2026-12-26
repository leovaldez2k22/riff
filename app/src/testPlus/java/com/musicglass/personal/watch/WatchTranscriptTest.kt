package com.musicglass.personal.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchTranscriptTest {
    private fun line(from: Long, to: Long, said: String) = SpokenLine(from, to, listOf(0L to said))
    @Test fun aSubripFileIsRead() { val read = readCaptionFile("\uFEFF1\r\n00:00:01,500 --> 00:00:03,000\r\n<i>Good</i> morning\r\nall\r\n\r\n2\r\n01:00:04,000 --> 01:00:05,250 X1:10\r\n{\\an8}Later &amp; after\r\n\r\n3\r\n00:00:09,000 --> 00:00:08,000\r\nbackwards\r\n")
        assertEquals(listOf(line(1_500, 3_000, "Good morning\nall"), line(3_604_000, 3_605_250, "Later & after")), read) }
    @Test fun aWebFileIsReadToo() { val read = readCaptionFile("WEBVTT\nKind: captions\n\nNOTE nothing\n\nfirst\n00:01.000 --> 00:02.000 align:start position:0%\n<c.yellow>Hello</c><00:00:01.500> there\n\n00:02.000 --> 00:03.000\nyou")
        assertEquals(listOf(line(1_000, 2_000, "Hello there"), line(2_000, 3_000, "you")), read); assertTrue(readCaptionFile("no captions here").isEmpty()); assertEquals(2, readCaptionFile("1\n00:00:01,000 --> 00:00:02,000\none\n2\n00:00:02,000 --> 00:00:03,000\ntwo").size) }
    @Test fun whatIsWrittenIsReadAgain() { val lines = listOf(line(0, 5_000, "one"), line(3_000, 6_000, "two")); val back = readCaptionFile(captionFile(lines)); assertEquals("Lines of a machine no longer overlap", listOf(line(0, 3_000, "one"), line(3_000, 6_000, "two")), back)
        assertEquals("one two", transcriptText(lines, false)); assertEquals("0:00  one\n0:03  two", transcriptText(lines, true)); assertEquals("a.srt" to lines, wordsIn(wordsBody("a.srt", lines))) }
    @Test fun oldLettersAreNotLost() { assertEquals("é", captionText(byteArrayOf(0xE9.toByte()))); assertEquals("é", captionText("é".toByteArray())); assertEquals("ab", captionText(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "ab".toByteArray(Charsets.UTF_16LE)).trimStart('\uFEFF')) }
    @Test fun wordsStandWithoutWhatIsAroundThem() { assertEquals(listOf("Don't", "say", "that", "again"), wordsOf("\"Don't say -- that, (again)!\" that")); assertEquals(2, lit("The sea, the sky", "the").spanStyles.size)
        val word = StudyWord("Sea", "Meer", "The sea\nis", "", WatchVideo("abc", "A walk", "Someone"), 5, 9); assertEquals(word, StudyWord.of(Thing(ThingKind.Word, word.id, word.body(), 9))); assertEquals("Sea\tMeer\tThe sea is\t", studyFile(listOf(word))) }
    @Test fun aNameIsFitForAFile() { assertEquals("a b c", fileName("a/b:c")); assertEquals("Riff", fileName("???")) }
}
