package com.musicglass.personal.watch

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pictures of a post seen large: their addresses, which of them move, and how fingers make them larger. */
class WatchPicturesTest {
    @Test fun theWholePictureIsAskedForAndOneThatMovesStaysOne() {
        assertEquals("https://yt3.ggpht.com/a_b=s2160-rw-nd-v1", wholePicture("https://yt3.ggpht.com/a_b=s1186-c-fcrop64=1,1bdd0000e422ffff-rw-nd-v1"))
        assertEquals("https://yt3.ggpht.com/a_b=s2160-nd-v1-rwa", wholePicture("https://yt3.ggpht.com/a_b=s900-c-fcrop64=1,00000000ffffffff-nd-v1-rwa"))
        listOf("https://i.ytimg.com/vi/x/hq.jpg?a=s90", "https://yt3.ggpht.com/plain", "https://yt3.ggpht.com/a=other").forEach { assertEquals(it, wholePicture(it)) }
    }
    @Test fun onlyFilesThatMoveGoToTheOtherReader() {
        fun webp(flags: Int) = Buffer().writeUtf8("RIFF").writeIntLe(99).writeUtf8("WEBPVP8X").writeIntLe(10).writeByte(flags).writeUtf8("rest")
        assertTrue(moves(webp(0x12))); assertFalse(moves(webp(0x10)))
        assertTrue(moves(Buffer().writeUtf8("GIF89a..."))); assertFalse(moves(Buffer().writeUtf8("RIFF1234WEBPVP8 ............"))); assertFalse(moves(Buffer())); val one = webp(2); val size = one.size; moves(one); assertEquals("nothing of it is used up", size, one.size)
    }
    private fun zoom() = PictureZoom().apply { screen = Size(1000f, 2000f); own = Size(500f, 500f) }
    @Test fun aPictureGrowsAboutTheFingersAndKeepsItsEdgesOut() {
        val one = zoom(); assertEquals(Size(1000f, 1000f), one.fit); one.by(3f, Offset(200f, 0f)); assertEquals(3f, one.scale, .001f); assertEquals(Offset(-400f, 0f), one.offset)
        assertEquals("room to one side only as far as its edge", Offset(-600f, 0f), one.pan(Offset(-5000f, 0f))); assertEquals(Offset.Zero, one.pan(Offset(-10f, 0f))); one.by(.01f, Offset.Zero); assertEquals(1f, one.scale, 0f); assertEquals(Offset.Zero, one.offset); one.by(99f, Offset.Zero); assertEquals(6f, one.scale, 0f)
    }
    @Test fun twoTapsFillTheScreenWhereThatIsNotFar() { assertEquals(2f, zoom().tapped, 0f); assertEquals(2.5f, zoom().apply { own = Size(1000f, 1900f) }.tapped, 0f) }
    @Test fun onlyAPullDownPutsThemAway() { assertTrue(picturesLeave(400f, 2000f, 0f)); assertTrue(picturesLeave(60f, 2000f, 2000f)); assertFalse(picturesLeave(60f, 2000f, 0f)); assertFalse(picturesLeave(400f, 2000f, -2000f)); assertFalse(picturesLeave(0f, 2000f, 3000f)) }
}
