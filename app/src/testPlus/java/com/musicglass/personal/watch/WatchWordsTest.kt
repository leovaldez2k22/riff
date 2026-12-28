package com.musicglass.personal.watch

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchWordsTest {
    private fun track(language: String, auto: Boolean = false) = WordTrack("https://www.youtube.com/api/timedtext?v=a&fmt=srv3&lang=$language", language, language, auto)

    @Test fun whatPeopleWroteComesBeforeAMachineAndTheRestIsTranslated() {
        val en = track("en"); val gb = track("en-GB"); val hi = track("hi", auto = true)
        assertEquals(en to null, chooseTrack(listOf(gb, en, hi), "en", 0)); assertEquals(gb to null, chooseTrack(listOf(gb, hi), "en", 0)); assertEquals(hi to null, chooseTrack(listOf(gb, hi), "hi", 0))
        assertEquals("With people's there, a machine's is not taken", gb to "hi", chooseTrack(listOf(gb, hi), "hi", 1)); assertEquals(hi to null, chooseTrack(listOf(hi), "hi", 1)); assertNull(chooseTrack(listOf(hi), "hi", 2)); assertNull(chooseTrack(emptyList(), "en", 0))
        assertEquals("https://www.youtube.com/api/timedtext?v=a&lang=en&fmt=json3&tlang=hi", en.asked("hi"))
    }
    @Test fun theNewestLineComesWordByWord() {
        val lines = readSpoken(Json.parseToJsonElement("""{"events":[{"tStartMs":0,"dDurationMs":9000,"id":1},{"tStartMs":1000,"dDurationMs":4000,"segs":[{"utf8":"all"},{"utf8":" right","tOffsetMs":500}]},{"tStartMs":2500,"dDurationMs":10,"aAppend":1,"segs":[{"utf8":"\n"}]},{"tStartMs":3000,"dDurationMs":4000,"segs":[{"utf8":"so"},{"utf8":" here","tOffsetMs":600}]}]}"""))
        assertEquals(2, lines.size); assertEquals("", lines.at(999, false)); assertEquals("all", lines.at(1000, false)); assertEquals("all right", lines.at(1500, false)); assertEquals("all right\nso", lines.at(3000, false)); assertEquals("all right\nso here", lines.at(3000, true))
        assertEquals("so here", lines.at(5000, false)); assertEquals("", lines.at(7000, false)); assertEquals("", emptyList<SpokenLine>().at(5, false))
    }
    @Test fun onlyYouTubesOwnAddressesAreTaken() {
        val root = Json.parseToJsonElement("""{"captions":{"playerCaptionsTracklistRenderer":{"captionTracks":[{"baseUrl":"https://www.youtube.com/api/timedtext?v=a","languageCode":"en","name":{"runs":[{"text":"English"}]},"kind":"asr"},{"baseUrl":"https://elsewhere.example/api/timedtext","languageCode":"en","name":{"simpleText":"English"}}]}}}""")
        assertEquals(listOf(WordTrack("https://www.youtube.com/api/timedtext?v=a", "en", "English", true)), readWordTracks(root)); assertEquals(emptyList<WordTrack>(), readWordTracks(null))
    }
}
