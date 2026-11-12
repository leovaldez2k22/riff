package com.musicglass.personal

import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Roadmap 1.3: moving the lyric offset moves the highlight and the scroll target without a new document. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LyricsOffsetCursorTest {
    @get:Rule val compose = createComposeRule()

    private val lyrics = LyricsDocument("test", "", listOf(
        LyricLine(0, 1000, "one"), LyricLine(1000, 2000, "two"), LyricLine(2000, 3000, "three")))

    @Test fun anOffsetChangeMovesTheActiveLineAndScrollWhilePaused() {
        val position = mutableLongStateOf(1500)
        val offset = mutableLongStateOf(0)
        lateinit var cursor: LyricCursor
        compose.setContent { cursor = rememberLyricCursor(lyrics) { position.longValue + offset.longValue } }
        compose.runOnIdle { assertEquals(listOf(1), cursor.activeLines.value); assertEquals(1, cursor.scrollIndex.value) }
        offset.longValue = 1000
        compose.runOnIdle { assertEquals(listOf(2), cursor.activeLines.value); assertEquals(2, cursor.scrollIndex.value) }
        offset.longValue = -1000
        compose.runOnIdle { assertEquals(listOf(0), cursor.activeLines.value); assertEquals(0, cursor.scrollIndex.value) }
    }

    @Test fun aNewLambdaIsReadEvenWhenTheDocumentStaysTheSame() {
        val lead = mutableLongStateOf(0)
        lateinit var cursor: LyricCursor
        compose.setContent { val shift = lead.longValue; cursor = rememberLyricCursor(lyrics) { 500 + shift } }
        compose.runOnIdle { assertEquals(0, cursor.scrollIndex.value) }
        lead.longValue = 2000
        compose.runOnIdle { assertEquals(2, cursor.scrollIndex.value) }
    }

    @Test fun untimedLyricsHaveNoCursor() {
        lateinit var cursor: LyricCursor
        compose.setContent { cursor = rememberLyricCursor(LyricsDocument("test", "", listOf(LyricLine(-1, -1, "plain")))) { 0 } }
        compose.runOnIdle { assertEquals(emptyList<Int>(), cursor.activeLines.value); assertEquals(-1, cursor.scrollIndex.value) }
    }
}
