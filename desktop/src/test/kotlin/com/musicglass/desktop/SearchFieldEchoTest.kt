package com.musicglass.desktop

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Test
import kotlin.test.assertEquals

/**
 * Owner, 21 November 2026: after one letter the search cursor jumped to the start, because the host's copy of the words
 * arrives a moment after each key. Late copies of what was typed must leave the field and its cursor alone.
 */
class SearchFieldEchoTest {
    private fun type(field: TextFieldValue, sent: ArrayDeque<String>, letter: Char): TextFieldValue {
        val next = TextFieldValue(field.text + letter, TextRange(field.text.length + 1))
        sent.addLast(next.text)
        return next
    }

    @Test fun lateEchoesOfTypingKeepTheWordsAndTheCursorAtTheEnd() {
        val sent = ArrayDeque<String>()
        var field = TextFieldValue("")
        for (letter in "abba") field = type(field, sent, letter)
        // The host's copies arrive afterwards, one per key, oldest first.
        for (echo in listOf("a", "ab", "abb")) {
            field = searchFieldEcho(field, sent, echo)
            assertEquals("abba", field.text, "the late copy \"$echo\" does not replace the words")
            assertEquals(TextRange(4), field.selection, "the cursor stays after the last letter")
        }
        field = searchFieldEcho(field, sent, "abba")
        assertEquals("abba", field.text)
        assertEquals(TextRange(4), field.selection)
        assertEquals(0, sent.size, "everything typed has been echoed")
    }

    @Test fun wordsFromOutsideReplaceTheFieldWithTheCursorAtTheEnd() {
        val sent = ArrayDeque<String>()
        var field = type(TextFieldValue(""), sent, 'a')
        field = searchFieldEcho(field, sent, "a")
        // Escape clears, and a suggestion fills the box: neither was typed here.
        field = searchFieldEcho(field, sent, "")
        assertEquals("", field.text)
        field = searchFieldEcho(field, sent, "abba gold")
        assertEquals("abba gold", field.text)
        assertEquals(TextRange(9), field.selection)
    }
}
