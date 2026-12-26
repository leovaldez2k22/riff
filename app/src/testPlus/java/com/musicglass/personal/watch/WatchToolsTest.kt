package com.musicglass.personal.watch

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchToolsTest {
    @Test fun aJumpIsOfferedBackAndOneAfterAnotherIsOne() { val undo = SeekUndo()
        assertFalse(undo.at("a", 60_000, 0, 1f)); assertFalse("It only played on", undo.at("a", 61_000, 1_000, 1f)); assertTrue(undo.at("a", 300_000, 2_000, 1f)); assertEquals(61_000L, undo.from)
        assertTrue(undo.at("a", 400_000, 3_000, 1f)); assertEquals("From where the first began", 61_000L, undo.from); assertTrue(undo.at("a", 405_000, 8_000, 1f)); assertFalse("After a while nobody wants it", undo.at("a", 406_500, 9_500, 1f)); assertNull(undo.from) }
    @Test fun whatRiffDoesItselfIsNoAccident() { val undo = SeekUndo(); undo.at("a", 60_000, 0, 1f); undo.moves(200_000); assertFalse(undo.at("a", 200_100, 100, 1f)); assertFalse("Another video is another clock", undo.at("b", 0, 200, 1f)); assertFalse("Right at the beginning there is nothing to go back to", undo.at("b", 90_000, 300, 1f)) }
    @Test fun aSmallStepAndDoubleSpeedAreNoJump() { val undo = SeekUndo(); undo.at("a", 60_000, 0, 2f); assertFalse(undo.at("a", 80_000, 10_000, 2f)); assertFalse(undo.at("a", 90_200, 10_100, 2f)) }

    /** What the player shows: the first picture that is not before where it was sent. */
    private fun shows(sent: Long, frameMs: Double) = kotlin.math.ceil(sent / frameMs - 1e-9).toInt()
    @Test fun everyPictureIsMetOnceForwardAndBack() { listOf(1000.0 / 23.976, 40.0, 1000.0 / 30, 1000.0 / 60).forEach { frame -> var at = 1_000L; var sent: Long? = null; var before = kotlin.math.floor(at / frame + .01).toInt()
        repeat(200) { val to = framePlace(at, frame, 1, sent); assertEquals("$frame", before + 1, shows(to, frame)); before++; sent = to; at = to }
        repeat(100) { val to = framePlace(at, frame, -1, sent); assertEquals("$frame", before - 1, shows(to, frame)); before--; sent = to; at = to } }
        assertEquals(0L, framePlace(0, 40.0, -1, null)) }

    @Test fun slidesInTheMiddleChangeNothing() { val plain = floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f); assertArrayEquals(plain, colourMatrix(0f, 0f, 0f, 0f), 1e-3f)
        val grey = colourMatrix(0f, 0f, -1f, 0f); assertEquals("Without colour the three are one", grey[0], grey[5], 1e-3f); assertEquals(grey[2], grey[12], 1e-3f); assertTrue(colourMatrix(1f, 0f, 0f, 0f)[4] > 0) }

    @Test fun aMannerAndAMarkAreReadAsTheyWereWritten() { val manner = Manner(1.5f, 720, true, .4f); assertEquals(manner, Manner.of(manner.body())); assertEquals(Manner(), Manner.of(Manner().body()))
        val mark = MomentMark(WatchVideo("abc", "A walk", "Someone", "UC1", seconds = 90), 61_500, "here", 7); assertEquals("abc|61500", mark.id); val read = MomentMark.of(Thing(ThingKind.Mark, mark.id, mark.body(), 7))!!; assertEquals(mark, read); assertNull(MomentMark.of(Thing(ThingKind.Mark, "abc", mark.body(), 7))) }

    @Test fun buttonsKeepTheirOrderAndNewOnesAreNotLost() { val first = readButtons(null); assertEquals(PlayerButton.entries, first.map { it.first }); assertFalse(first.first { it.first == PlayerButton.Mark }.second)
        val mine = listOf(PlayerButton.Save to true, PlayerButton.Share to false) + first.filter { it.first != PlayerButton.Save && it.first != PlayerButton.Share }; assertEquals(mine, readButtons(writeButtons(mine)))
        val old = readButtons("Save,-Share,Nothing,Save"); assertEquals(PlayerButton.entries.size, old.size); assertEquals(PlayerButton.entries.toSet(), old.map { it.first }.toSet()); assertEquals(PlayerButton.Save to true, old.first { it.first == PlayerButton.Save }); assertFalse(old.first { it.first == PlayerButton.Share }.second) }
}
