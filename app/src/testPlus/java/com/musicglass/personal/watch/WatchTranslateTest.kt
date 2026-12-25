package com.musicglass.personal.watch

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Translation in place: what is asked, what is kept, and that nothing is claimed when the phone cannot. */
class WatchTranslateTest {
    private class Turner(var language: String? = "de", var works: Boolean = true) : TextTurner {
        val asked = ArrayList<List<String>>()
        override suspend fun languageOf(text: String) = language
        override suspend fun turned(lines: List<String>, from: String, to: String): List<String>? { asked += lines; return if (works) lines.map { "$to:$it" } else null }
    }

    @Test fun aTextIsTranslatedOnceAndKeepsItsEmptyLines() = runTest {
        val turner = Turner(); val all = WatchTranslations(turner) { listOf("en") }
        assertNull(all.known("Guten Tag\n\n---\nBis bald"))
        assertEquals("en:Guten Tag\n\n---\nen:Bis bald", all.translated("Guten Tag\n\n---\nBis bald").getOrNull())
        all.translated("Guten Tag\n\n---\nBis bald")
        assertEquals(listOf(listOf("Guten Tag", "Bis bald")), turner.asked); assertEquals("en:Guten Tag\n\n---\nen:Bis bald", all.known("Guten Tag\n\n---\nBis bald"))
    }

    @Test fun aPhoneThatCannotSaysSoAndIsAskedAgain() = runTest {
        val turner = Turner(works = false); val all = WatchTranslations(turner) { listOf("en") }
        assertTrue(all.translated("Guten Tag").isFailure); assertNull(all.known("Guten Tag")); turner.works = true; assertTrue(all.translated("Guten Tag").isSuccess)
        turner.language = null; assertTrue(all.translated("Bis bald").isFailure)
    }

    @Test fun onlyAnotherLanguageIsOffered() = runTest {
        val turner = Turner(); val all = WatchTranslations(turner) { listOf("en", "fr") }
        assertTrue(all.isForeign("Guten Tag")); turner.language = "fr"; assertFalse(all.isForeign("Bonjour")); turner.language = null; assertTrue(all.isForeign("Hm")); assertFalse(all.isForeign("12:30 !"))
    }

    @Test fun aShortenedAddressStillLeadsWhereItDid() {
        val text = "Mehr hier: example.com/abc... und Schluss"; val from = text.indexOf("example"); val link = WatchTextLink(from, from + "example.com/abc...".length, "https://example.com/abcdef")
        val there = linksAfter(text, listOf(link), "And more over here: example.com/abc... and end").single()
        assertEquals("https://example.com/abcdef", there.url); assertEquals("example.com/abc...", "And more over here: example.com/abc... and end".substring(there.from, there.to))
        assertTrue(linksAfter(text, listOf(link), "Nothing left").isEmpty())
    }
}
