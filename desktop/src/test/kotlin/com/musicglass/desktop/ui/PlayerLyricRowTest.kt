package com.musicglass.desktop

import androidx.compose.foundation.background
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Owner, 20 November (bug 8): the player's lyric line follows the phone's rules. */
class PlayerLyricRowTest {
    private val lines = listOf(
        LyricLine(5_000, 7_000, "First", knownEnd = true),
        LyricLine(7_500, 9_000, "Second", knownEnd = true),
        // 9 s to 20 s: an instrumental break the source marked by the line's own end.
        LyricLine(20_000, 22_000, "Third", knownEnd = true),
    )
    private val lyrics = PlayerLyrics.of(LyricsDocument("fixture", "", lines))!!

    @Test fun theLineJustSungIsNeverDarkerThanTheLinesAroundIt() {
        val around = (3..9).map { restingLyricAlpha(it, 5) }
        assertEquals(around.max(), restingLyricAlpha(5, 5)); assertTrue(restingLyricAlpha(3, 5) < restingLyricAlpha(4, 5))
        assertEquals(restingLyricAlpha(0, -1), restingLyricAlpha(7, -1), "before the first line all stand alike")
    }

    @Test fun anIntroAndABreakShowTheDotsFillingAsTheyPass() {
        val intro = assertIs<PlayerLyricRow.Gap>(lyrics.rowAt(2_500))
        assertEquals(.5f, intro.progress, .01f)
        assertIs<PlayerLyricRow.Gap>(lyrics.rowAt(15_000))
    }

    @Test fun aShortPauseHoldsTheLastLineDimmedUntilTheNextStarts() {
        assertEquals(PlayerLyricRow.Line("First", past = false), lyrics.rowAt(6_000))
        assertEquals(PlayerLyricRow.Line("First", past = true), lyrics.rowAt(7_200), "under 4 s: no dots, the line holds")
        assertEquals(PlayerLyricRow.Line("Second", past = false), lyrics.rowAt(7_600))
        assertEquals(PlayerLyricRow.Line("Third", past = true), lyrics.rowAt(30_000), "after the last line it stays")
    }

    @Test fun noLyricsOrAnInstrumentalSongHaveNoRowAndUntimedShowTheFirstLine() {
        assertNull(PlayerLyrics.of(null))
        assertNull(PlayerLyrics.of(LyricsDocument("fixture", "", lines, instrumental = true)))
        val untimed = PlayerLyrics.of(LyricsDocument("fixture", "", listOf(LyricLine(-1, 0, ""), LyricLine(-1, 0, "Only words"))))!!
        assertEquals(PlayerLyricRow.Line("Only words", past = false), untimed.rowAt(60_000))
        assertTrue(!untimed.timed)
    }

    /** Owner, 22 November 2026: the line lights word by word, as on the phone. */
    private val sung = LyricLine(1_000, 3_000, "One Two", parts = listOf(LyricPart(1_000, 2_000, 0, 3), LyricPart(2_000, 3_000, 4, 7)), knownEnd = true)

    @Test fun aWordTimedLineCarriesItsWordsOnlyWhileItIsSung() {
        val timed = PlayerLyrics.of(LyricsDocument("fixture", "", listOf(sung)))!!
        assertEquals(sung.parts, assertIs<PlayerLyricRow.Line>(timed.rowAt(1_500)).parts)
        val held = assertIs<PlayerLyricRow.Line>(timed.rowAt(3_500))
        assertTrue(held.past && held.parts.isEmpty(), "a line held after it ends is dim, not swept")
    }

    @Test fun eachWordSweepsFromItsStartToItsEnd() {
        val word = LyricPart(1_000, 2_000, 0, 3)
        assertEquals(0f, playerLyricSweep(word, 500)); assertEquals(.5f, playerLyricSweep(word, 1_500)); assertEquals(1f, playerLyricSweep(word, 2_500))
        assertEquals(1f, playerLyricSweep(LyricPart(1_000, 1_000, 0, 3), 1_000), "a zero-length word lights when it starts")
    }

    @Test fun theSungWordIsBrighterThanTheOneToCome():Unit=withOffscreenUi{ui->
        val scene=ImageComposeScene(240,60,Density(1f),ui){
            SweptPlayerLyric(sung.text,sung.parts,TextStyle(fontSize=32.sp),{2_000L},Modifier.background(Color.Black))
        }
        try {
            repeat(3){androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications();scene.render(it*16_000_000L).close();kotlinx.coroutines.yield()}
            val pixels=scene.render(64_000_000L).toComposeImageBitmap().toPixelMap()
            fun brightest(from:Int,to:Int)=(from until to).maxOf{x->(0 until pixels.height).maxOf{y->pixels[x,y].red}}
            val inked=(0 until pixels.width).filter{x->(0 until pixels.height).any{y->pixels[x,y].red>.2f}}
            val middle=(inked.first()+inked.last())/2
            val lit=brightest(inked.first(),middle);val dim=brightest(middle,inked.last()+1)
            assertTrue(lit>.85f&&dim<.6f,"One is sung (${lit}), Two is not yet (${dim})")
        } finally { scene.close() }
    }
}
