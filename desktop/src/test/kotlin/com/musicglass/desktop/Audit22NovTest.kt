package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.*

/** The pasted desktop audit of 22 November 2026: the findings with a test of their own (W1 and W2 are in DefaultOutputSwitchTest). */
class Audit22NovTest {
    // The real recordings are only in the native lane; a download's bytes are checked by hash, so any file does here.
    private val recording by lazy { File.createTempFile("riff-audit-song",".media").apply{deleteOnExit();writeBytes(kotlin.random.Random(7).nextBytes(300_000))} }
    private val track get()=TrackRecord(Scopes.GUEST,"youtube:abcdefghijk","Actual compressed recording",sourceKind="youtube")
    private fun await(condition:()->Boolean){val until=System.nanoTime()+20_000_000_000L;while(!condition()){check(System.nanoTime()<until){"Condition not reached"};Thread.sleep(10)}}
    private fun awaitState(manager:DesktopDownloads,state:DownloadState){val until=System.nanoTime()+60_000_000_000L;while(true){val job=manager.repository.get(track.scope,track.id);if(job?.state==state)return;check(System.nanoTime()<until){"Download is ${job?.state} (${job?.errorCode}), not $state"};Thread.sleep(10)}}
    private fun withDir(test:(File)->Unit){val dir=kotlin.io.path.createTempDirectory("riff-audit-").toFile();try{test(dir)}finally{dir.deleteRecursively()}}

    /** W3: a Pause retires the Play it supersedes; neither waits on the other. */
    @Test fun aPauseRetiresTheWaitingPlay() {
        val mixer=DesktopDualDeckMixer(outputFactory={TestPcmOutput()},decoderFactory=TestDecoderFactory)
        try {
            mixer.loadQueue(listOf("track-1"),startIndex=0,startPositionMs=0L)
            val play=mixer.requestPlaying(true)
            val pause=mixer.requestPlaying(false)
            play.get(2,TimeUnit.SECONDS);pause.get(2,TimeUnit.SECONDS)
            assertFalse(mixer.isPlaying(),"the later intent wins")
        } finally { mixer.close() }
    }

    /** W7: a finished download on a drive that is away stays downloaded, and plays again when the drive is back. */
    @Test fun aDriveThatIsAwayIsNotADamagedFile()=withDir{dir->
        SqliteLibraryRepository(File(dir,"library")).use{store->
            val drive=File(dir,"usb").apply{mkdirs()};val away=File(dir,"usb-away")
            DesktopDownloads(store,File(dir,"downloads"),{downloadRecording(recording)},verify={}).use{manager->
                manager.selectFolder(drive);manager.request(track);manager.resume(track.scope,track.id)
                awaitState(manager,DownloadState.Complete)
            }
            assertTrue(drive.renameTo(away))
            DesktopDownloads(store,File(dir,"downloads"),{downloadRecording(recording)},verify={}).use{manager->
                Thread.sleep(500)
                assertEquals(DownloadState.Complete,manager.repository.get(track.scope,track.id)?.state,"still downloaded")
                assertEquals("STORAGE_UNAVAILABLE",assertFailsWith<DownloadFailure>{manager.playbackSource(track.scope,track.id)}.message)
                assertEquals(DownloadState.Complete,manager.repository.get(track.scope,track.id)?.state,"a play attempt does not fail it either")
                // As the earlier rule left it: failed while the drive was away.
                val job=manager.repository.get(track.scope,track.id)!!
                manager.repository.change(job.copy(state=DownloadState.Failed,errorCode="INTEGRITY_FAILED"),setOf(DownloadState.Complete))
            }
            assertTrue(away.renameTo(drive))
            DesktopDownloads(store,File(dir,"downloads"),{downloadRecording(recording)},verify={}).use{manager->
                awaitState(manager,DownloadState.Complete)
                assertContentEquals(recording.readBytes(),File(checkNotNull(manager.playbackSource(track.scope,track.id))).readBytes())
            }
        }
    }

    /** W9: a killed worker's scratch folder goes at the next start; a live one's and this process's stay. */
    @Test fun abandonedScratchIsReclaimed()=withDir{cache->
        val me=AudioScratch.directory(cache).also{File(it,"riff-range-1.media").writeText("x")}
        val dead=File(cache,"scratch-999999991").apply{mkdirs();File(this,"riff-range-2.media").writeText("x")}
        val alive=File(cache,"scratch-999999992").apply{mkdirs();File(this,"riff-sabr-3.media").writeText("x")}
        val loose=File(cache,"riff-range-old.media").apply{writeText("x")}
        val kept=File(cache,"verified-blocks").apply{mkdirs()}
        AudioScratch.reclaim(cache){it==999999992L}
        assertFalse(dead.exists());assertFalse(loose.exists())
        assertTrue(alive.exists()&&me.listFiles()!!.isNotEmpty()&&kept.isDirectory)
    }
}
