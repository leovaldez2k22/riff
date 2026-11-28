package com.musicglass.desktop

import kotlin.test.*

class QueueInspectorProjectionTest {
    @Test fun currentOccurrenceIsNotRepeatedAndDuplicateRecordingRemainsUpNext(){
        val track=EmptyDesktopTrack.copy(id="same-recording")
        val before=QueueEntry(song=track);val current=QueueEntry(song=track);val after=QueueEntry(song=track)
        val projection=queueInspectorProjection(listOf(before,current,after),current.queueId)
        assertEquals(1,projection.upNextCount)
        assertEquals(listOf(before.queueId,after.queueId),projection.rows.map{it.entry.queueId})
        assertEquals(listOf(0,2),projection.rows.map{it.queueIndex})
        assertEquals(listOf(true,false),projection.rows.map{it.earlier})
    }
    @Test fun noSelectedOccurrenceKeepsEveryRealQueueEntry(){
        val entries=List(3){QueueEntry(song=EmptyDesktopTrack)}
        assertEquals(entries,queueInspectorProjection(entries,null).rows.map{it.entry})
        assertEquals(0,queueInspectorProjection(entries,entries.last().queueId).upNextCount)
        assertTrue(queueInspectorProjection(emptyList(),null).rows.isEmpty())
    }
    @Test fun historySitsAboveUpNextInPlayOrder(){
        // Owner, 27 November 2026: played songs showed at the very end of the queue; the phone puts them above.
        val e=List(5){QueueEntry(song=EmptyDesktopTrack.copy(id="s$it"))}
        val rows=queueInspectorProjection(e,e[2].queueId).rows
        assertEquals(listOf("s0","s1","s3","s4"),rows.map{it.entry.song.id})
        assertEquals(listOf(true,true,false,false),rows.map{it.earlier})
    }
}
