package com.musicglass.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoWordsTest {
    @Test fun theWordsAreInThePhonesLanguageThenEnglishThenWhateverThereIs() {
        assertEquals(2, wordsTrack(listOf("en", "fr", "de"), "de")); assertEquals(1, wordsTrack(listOf("fr", "eng"), "hi")); assertEquals(0, wordsTrack(listOf("fr", "es"), "hi"))
        assertEquals(1, wordsTrack(listOf(null, "hin"), "hi")); assertEquals(0, wordsTrack(listOf(null), "hi")); assertNull(wordsTrack(emptyList(), "en"))
    }
}
