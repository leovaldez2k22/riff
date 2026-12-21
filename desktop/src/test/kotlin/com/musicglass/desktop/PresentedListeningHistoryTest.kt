package com.musicglass.desktop

import com.musicglass.data.*
import org.junit.Test
import java.io.File
import kotlin.test.*

/** Actual SQLite/Encore receipts for hardware-time ownership, with no decoder or audio device. */
class PresentedListeningHistoryTest {
    private fun withLibrary(test:(DesktopLibraryController,File)->Unit){
        val directory=kotlin.io.path.createTempDirectory("riff-presented-history-").toFile()
        val bridge=testAudioBridge(directory)
        try{DesktopLibraryController(directory,bridge,{},{}).use{test(it,directory)}}finally{bridge.close();directory.deleteRecursively()}
    }
    private val a=FixtureTracks.all[0].copy(scope=Scopes.LOCAL)
    private val b=FixtureTracks.all[1].copy(scope=Scopes.LOCAL)
    private fun anchor(frame:Long,id:String,cycle:Long=0,start:Long=0,epoch:Long=1,primary:String=id)=
        AudioEvent.ClockAnchor(frame,epoch,frame/48,System.nanoTime(),48000,frame,0f,currentEntryId=primary,
            presentation=AudioPresentation(id,frame/48,1f,cycle,start))
    private fun awaitHeard(data:DesktopLibraryController,ms:Long){
        data.stopped()
        val deadline=System.nanoTime()+10_000_000_000
        while(data.history.summary(Scopes.LOCAL).listenedMs!=ms){check(System.nanoTime()<deadline){"Expected $ms heard ms, got ${data.history.summary(Scopes.LOCAL)}"};Thread.sleep(5)}
    }
    private fun occurrences(directory:File):List<Pair<String,Long>> = java.sql.DriverManager.getConnection("jdbc:sqlite:${File(directory,"library/library.sqlite").absolutePath}").use{connection->
        connection.createStatement().use{statement->statement.executeQuery("SELECT track_id,listened_ms FROM history_occurrence ORDER BY listened_ms").use{rows->
            buildList{while(rows.next())add(rows.getString(1) to rows.getLong(2))}
        }}
    }
    @Test fun incomingStartSplitsOneAnchorAndHandoffDoesNotCreateAnotherPlay()=withLibrary{data,directory->
        for(second in 0L..7)data.presented(anchor(second*48000,"a"),a)
        data.presented(anchor(8*48000,"b",1,360000,primary="a"),b)
        for(second in 9L..15)data.presented(anchor(second*48000,"b",1,360000),b)
        awaitHeard(data,15000)
        assertEquals(2,data.history.summary(Scopes.LOCAL).plays)
        assertEquals(mapOf(a.id to 7500L,b.id to 7500L),occurrences(directory).toMap())
        assertEquals(2,occurrences(directory).size)
    }
    @Test fun abortReturnsToTheSameOutgoingOccurrenceWithoutOverlapCredit()=withLibrary{data,directory->
        for(second in 0L..7)data.presented(anchor(second*48000,"a"),a)
        for(second in 8L..15)data.presented(anchor(second*48000,"b",1,360000,primary="a"),b)
        for(second in 16L..20)data.presented(anchor(second*48000,"a",0,744000),a)
        awaitHeard(data,20000)
        assertEquals(2,data.history.summary(Scopes.LOCAL).plays)
        assertEquals(mapOf(a.id to 12000L,b.id to 8000L),occurrences(directory).toMap())
        assertEquals(2,occurrences(directory).size)
    }
    @Test fun repeatCycleIsANewPlayWhilePauseAndResumeKeepTheSamePlay()=withLibrary{data,directory->
        for(second in 0L..6)data.presented(anchor(second*48000,"a"),a)
        data.stopped()
        for(second in 6L..7)data.presented(anchor(second*48000,"a"),a)
        for(second in 8L..14)data.presented(anchor(second*48000,"a",1,360000),a)
        awaitHeard(data,14000)
        assertEquals(2,data.history.summary(Scopes.LOCAL).plays)
        assertEquals(listOf(6500L,7500L),occurrences(directory).map{it.second})
    }
    @Test fun epochChangesAndBackwardHardwareFramesNeverInventListenedTime()=withLibrary{data,_->
        for(second in 0L..6)data.presented(anchor(second*48000,"a"),a)
        for(second in 0L..6)data.presented(anchor(second*48000,"b",epoch=2),b)
        data.presented(anchor(240000,"b",epoch=2),b)
        data.presented(anchor(7*48000,"b",epoch=2),b)
        awaitHeard(data,13000)
        assertEquals(2,data.history.summary(Scopes.LOCAL).plays)
    }
    @Test fun aSilenceJumpAdvancesLyricsPositionWithoutCreditingUnheardTime()=withLibrary{data,_->
        data.presented(anchor(0,"a").copy(contentPositionMs=0,presentation=AudioPresentation("a",0,1f,0,0)),a)
        data.presented(anchor(48000,"a").copy(contentPositionMs=9000,presentation=AudioPresentation("a",9000,1f,0,0)),a)
        data.presented(anchor(96000,"a").copy(contentPositionMs=10000,presentation=AudioPresentation("a",10000,1f,0,0)),a)
        awaitHeard(data,2000)
        assertEquals(0,data.history.summary(Scopes.LOCAL).plays)
    }
    @Test fun fractionalAnchorFramesDoNotLoseMilliseconds()=withLibrary{data,_->
        data.presented(anchor(0,"a"),a)
        for(frame in 1L..48000L step 97)data.presented(anchor(frame,"a"),a)
        data.presented(anchor(48000,"a"),a)
        awaitHeard(data,1000)
        assertEquals(0,data.history.summary(Scopes.LOCAL).plays)
        assertEquals(1,data.history.summary(Scopes.LOCAL).distinctTracks)
    }
    @Test fun downloadedYouTubeTrackKeepsYouTubeSourceKindAndSanitizesFields(){
        val downloaded=a.copy(id="youtube:dQw4w9WgXcQ",scope=Scopes.GUEST,sourcePath="C:\\Users\\demo\\downloads\\song.m4a",durationMs=-50L,trackNumber=0)
        val record=downloaded.record()
        assertEquals("youtube",record.sourceKind)
        assertEquals(0L,record.durationMs)
        assertNull(record.trackNumber)
    }
    @Test fun invalidSpanDoesNotKillSubsequentListeningRecording()=withLibrary{data,_->
        val blank=a.copy(id="")
        data.queueHeard(blank,ListeningSpan(Scopes.LOCAL,"bad-1","occ-bad","",System.currentTimeMillis(),5000),0L)
        data.queueHeard(a,ListeningSpan(Scopes.LOCAL,"bad-2","occ-bad-2",a.id,System.currentTimeMillis(),9999),0L)
        for(second in 0L..6)data.presented(anchor(second*48000,"a"),a)
        awaitHeard(data,6000)
        assertEquals(1,data.history.summary(Scopes.LOCAL).plays)
    }
}
