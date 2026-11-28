package com.musicglass.desktop

import org.junit.Test
import org.junit.Rule
import kotlin.test.*
import kotlin.random.Random

class QueueOrderTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()
    @Test fun selectedOccurrenceIsFirstAndEveryOtherOccurrenceAppearsOnce() {
        val ids=listOf("same:0","same:1","other:2","last:3")
        for(selected in ids.indices)for(seed in 0..20) {
            val result=shuffledAround(ids,selected,Random(seed))
            assertEquals(ids[selected],result.first());assertEquals(ids.toSet(),result.toSet());assertEquals(ids.size,result.size)
        }
    }
    @Test fun offRestoresSurvivorsWithJoinedOccurrencesAfterCurrent() {
        val original=listOf("a","b","c","d")
        assertEquals(listOf("a","b","x","y","d"),unshuffledOrder(listOf("b","x","d","y","a"),original,"b"))
        assertEquals(listOf("x","y"),unshuffledOrder(listOf("x","y"),original,"x"))
    }
    @Test fun additionsStayInUserOrderAndManualMovesEndTheInsertionRun() {
        val order=QueueOrder(Random(1));val ids=mutableListOf("a","b","c")
        for(id in listOf("first","second","same:0","same:1")){ids.add(order.nextSlot(ids,"a"),id);order.userAdded(id)}
        assertEquals(listOf("a","first","second","same:0","same:1","b","c"),ids)
        order.edited();assertEquals(1,order.nextSlot(ids,"a"))
        order.userAdded("first");order.removed("first");assertEquals(1,order.nextSlot(ids,"a"))
    }
    @Test fun shuffleFlagIsHandledOnceAndReshuffleKeepsThePlayingOccurrence() {
        val order=QueueOrder(Random(9));val ids=(0..12).map(Int::toString)
        val shuffled=order.shuffleChanged(ids,"4",true)
        assertEquals("4",shuffled.first());assertEquals(shuffled,order.shuffleChanged(shuffled,"4",true))
        val again=order.reshuffle(shuffled,"4");assertEquals("4",again.first());assertEquals(ids.toSet(),again.toSet())
        assertEquals(ids,order.shuffleChanged(again,"4",false))
    }
    @Test fun hostAdditionsPatchAfterCurrentWithoutStartingPausedPlayback() {
        val host=hosts.create();val before=host.state.value;val current=before.currentEntryId
        // Two songs the queue does not hold: an add, not the new "already queued moves to play next" rule.
        val first=FixtureTracks.all.last().copy(id="added-one",sourcePath="C:/music/added-one.flac",title="Added One")
        val second=FixtureTracks.all.last().copy(id="added-two",sourcePath="C:/music/added-two.flac",title="Added Two")
        host.dispatch(DesktopCommand.AddTrackToQueue(first))
        host.dispatch(DesktopCommand.AddTrackToQueue(second))
        val after=host.state.value
        assertEquals(current,after.currentEntryId);assertFalse(after.playWhenReady)
        assertEquals(before.queueEntries.drop(1),after.queueEntries.drop(3))
        assertNotEquals(after.queueEntries[1].queueId,after.queueEntries[2].queueId)
        host.dispatch(DesktopCommand.ToggleShuffle);host.dispatch(DesktopCommand.ReshuffleQueue)
        assertEquals(current,host.state.value.queueEntries.first().queueId)
        host.dispatch(DesktopCommand.ToggleShuffle)
        assertEquals(before.queueEntries.drop(1),host.state.value.queueEntries.drop(3))
    }
}
