package com.musicglass.desktop
import com.musicglass.data.*
import kotlinx.coroutines.*
import org.junit.Test
import kotlin.test.*
internal fun seedM4aDownload(directory:java.io.File,lyrics:Boolean=false):SongItem {
    val song=FixtureTracks.all.first().copy(id="youtube:m4a00000001",scope=Scopes.GUEST,sourcePath=null,isEpisode=false,isLive=false)
    SqliteLibraryRepository(java.io.File(directory,"library")).use{store->
        val repo=DownloadRepository(store);repo.request(song.record().copy(sourceKind="youtube"))
        val folder=java.io.File(directory,"downloads").apply{mkdirs()}
        val file=java.io.File(folder,SqliteLibraryRepository.digest(Scopes.GUEST+"\u0000"+song.id)+".media").apply{writeBytes(ByteArray(4096){it.toByte()})}
        repo.change(checkNotNull(repo.get(Scopes.GUEST,song.id)).copy(state=DownloadState.Complete,bytes=file.length(),total=file.length(),sha256=m4aDigest(file)),setOf(DownloadState.Queued))
        if(lyrics)SyncedLyricsRepository(store).accept(song,"plain fixture lyrics","txt","Fixture","",markSearched=false)
    };return song
}
class DownloadExportLeaseTest {
 @Test fun removalWaitsForTheExportLeaseWithoutChangingTheInput():Unit=runBlocking{
    val dir=kotlin.io.path.createTempDirectory("riff-export-lease-").toFile()
    try{val song=seedM4aDownload(dir);SqliteLibraryRepository(java.io.File(dir,"library")).use{store->
        DesktopDownloads(store,java.io.File(dir,"downloads"),{error("no network")},verify={}).use{downloads->
            val lease=downloads.exportSource(song);val before=m4aDigest(lease.file)
            downloads.remove(Scopes.GUEST,song.id);delay(150);assertTrue(lease.file.isFile);assertEquals(before,m4aDigest(lease.file))
            lease.close();lease.close();withTimeout(10000){while(lease.file.exists())delay(10)}
        }
    }}finally{dir.deleteRecursively()}
 }
 @Test fun recoveredCompletionNotifiesAnalysisWithoutOpeningAProviderAndLeasesDelayRemoval():Unit=runBlocking{
  val dir=kotlin.io.path.createTempDirectory("riff-prime-download-").toFile();val notified=java.util.concurrent.CompletableFuture<Pair<TrackRecord,DownloadExportLease>>()
  try{val song=seedM4aDownload(dir);SqliteLibraryRepository(java.io.File(dir,"library")).use{store->
   DesktopDownloads(store,java.io.File(dir,"downloads"),{error("Recovery must not open a provider")},verify={},completed={track,lease->notified.complete(track to lease())}).use{downloads->
    val (track,lease)=notified.get(10,java.util.concurrent.TimeUnit.SECONDS);assertEquals(song.id,track.id);assertTrue(lease.file.isFile)
    downloads.remove(Scopes.GUEST,song.id);delay(100);assertTrue(lease.file.isFile)
    lease.close();withTimeout(10000){while(lease.file.exists())delay(10)}
   }
  }}finally{dir.deleteRecursively()}
 }

}
