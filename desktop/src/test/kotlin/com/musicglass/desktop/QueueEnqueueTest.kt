package com.musicglass.desktop

import org.junit.Test
import kotlin.test.*

/** Q18-018 and owner 13 Nov: Add to queue says what the queue did; a song already queued moves to play next. */
class QueueEnqueueTest {
    private fun song(id:String,title:String,artist:String)=FixtureTracks.cinnamonGirl.copy(id=id,title=title,artist=artist)
    private val first=song("youtube:fixtureA001","First Song","Artist One")
    private val second=song("youtube:fixtureB002","Second Song (Official Video)","Artist Two")
    private val third=song("youtube:fixtureC003","Third Song","Artist Three")
    private val queue=listOf(QueueEntry("e1",first),QueueEntry("e2",second),QueueEntry("e3",third))
    private val fresh=song("youtube:fixtureD004","Fourth Song","Artist Four")
    private val queued=song("youtube:fixtureC003","Third Song","Artist Three")
    private val otherUpload=song("youtube:fixtureX999","Second Song","Artist Two feat. Guest")

    @Test fun aSongNotQueuedIsAdded() {
        assertEquals(EnqueueOutcome.Added,enqueueOutcome(queue,0,fresh))
        assertEquals("Added to queue",enqueueNotice(EnqueueOutcome.Added))
    }

    @Test fun addToQueueOnAQueuedSongMovesItToPlayNext() {
        assertEquals(EnqueueOutcome.MovedNext,enqueueOutcome(queue,0,queued))
        assertEquals("Moved to play next",enqueueNotice(EnqueueOutcome.MovedNext))
        assertEquals(EnqueueOutcome.MovedNext,enqueueOutcome(queue,0,otherUpload),"another upload of the same song counts as queued")
        assertEquals(EnqueueOutcome.Playing,enqueueOutcome(queue,2,queued),"the song playing stays")
        assertEquals("Already playing",enqueueNotice(EnqueueOutcome.Playing))
    }

    @Test fun aQueuedSongLandsRightAfterTheCurrentOne() {
        // Later songs go to current + 1; earlier ones to current, which shifts up one when the earlier entry is removed.
        assertEquals(3,playNextIndex(existing=7,current=2))
        assertEquals(3,playNextIndex(existing=3,current=2))
        assertEquals(4,playNextIndex(existing=0,current=4))
        assertNull(playNextIndex(existing=2,current=2))
        val after=mutableListOf("a","b","c","d","e").apply{add(playNextIndex(existing=0,current=3)!!,removeAt(0))}
        assertEquals(listOf("b","c","d","a","e"),after,"the moved song plays right after the current one (d)")
    }

    @Test fun twoUntitledSongsAreNeverOneRecording() {
        val one=song("youtube:fixtureE005","","Unknown artist")
        val two=song("youtube:fixtureF006","   ","Unknown artist")
        assertFalse(sameRecording(QueueEntry("u1",one),two))
        assertEquals(EnqueueOutcome.Added,enqueueOutcome(listOf(QueueEntry("u1",one)),0,two))
    }

    @Test fun localFilesOfTheSameTagsAreDifferentRecordings() {
        val file=FixtureTracks.cinnamonGirl.copy(id="track-1",sourcePath="C:/music/one.flac")
        val copy=FixtureTracks.cinnamonGirl.copy(id="track-2",sourcePath="C:/music/two.flac")
        assertFalse(sameRecording(QueueEntry("l1",file),copy),"a local file is only ever itself")
        assertTrue(sameRecording(QueueEntry("l1",file),file))
    }
}
