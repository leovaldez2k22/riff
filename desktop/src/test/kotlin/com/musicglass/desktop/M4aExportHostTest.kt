package com.musicglass.desktop
import java.io.File
import kotlinx.coroutines.*
import org.junit.Test
import kotlin.test.*
class M4aExportHostTest {
 private suspend fun waitFor(test:()->Boolean){withTimeout(20000){while(!test())delay(10)}}
 private fun host(dir:File,backend:M4aBackend)=DesktopHost(directory=dir,audioBridge=testAudioBridge(dir),executor=java.util.concurrent.Executor{it.run()},audioExecutor=java.util.concurrent.Executor{it.run()},enableDataLayer=true,lyricsLookup=LocalOnlyTestLyricsLookup,searchProvider={emptyList()},catalogGateway={DesktopCatalogPage(emptyList(),null)},m4aBackend=backend)
 @Test fun warningAndChooserPrecedeConversionAndLyricsAreOptIn():Unit=runBlocking{
    val dir=kotlin.io.path.createTempDirectory("riff-export-host-").toFile()
    try{val song=seedM4aDownload(dir,lyrics=true);val fake=FakeM4aBackend(M4aMode.ConvertAac)
        host(dir,fake).use{host->waitFor{host.snapshot.initialized}
            host.dispatch(DesktopCommand.M4aExport(M4aAction.Begin(song)));waitFor{host.snapshot.m4aExport.phase==M4aPhase.Asking}
            val view=host.snapshot.m4aExport;assertEquals(M4aMode.ConvertAac,view.mode);assertTrue(view.hasLyrics);assertFalse(view.lyrics);assertEquals(0,fake.writes)
            host.dispatch(DesktopCommand.M4aExport(M4aAction.Choose(view.operation)));assertEquals(M4aPhase.Choosing,host.snapshot.m4aExport.phase);assertEquals(0,fake.writes)
            val target=File(dir,"first.m4a");host.dispatch(DesktopCommand.M4aExport(M4aAction.Destination(view.operation,target)))
            // A duplicate asynchronous picker answer must not launch a second export.
            host.dispatch(DesktopCommand.M4aExport(M4aAction.Destination(view.operation,target)))
            waitFor{host.snapshot.m4aExport.phase==M4aPhase.Result};assertTrue(target.exists());assertEquals(1,fake.writes);assertEquals("",fake.captured?.lyrics)
            host.dispatch(DesktopCommand.M4aExport(M4aAction.Begin(song)));waitFor{host.snapshot.m4aExport.phase==M4aPhase.Asking}
            val next=host.snapshot.m4aExport.operation;host.dispatch(DesktopCommand.M4aExport(M4aAction.Lyrics(next)));host.dispatch(DesktopCommand.M4aExport(M4aAction.Choose(next)))
            val target2=File(dir,"second.m4a");host.dispatch(DesktopCommand.M4aExport(M4aAction.Destination(next,target2)))
            waitFor{host.snapshot.m4aExport.phase==M4aPhase.Result};assertEquals("plain fixture lyrics",fake.captured?.lyrics);assertEquals(2,fake.writes)
        }
    }finally{dir.deleteRecursively()}
 }
 @Test fun replacementAndStaleChooserAnswersRequireTheCurrentExplicitOperation():Unit=runBlocking{
    val dir=kotlin.io.path.createTempDirectory("riff-export-replace-").toFile()
    try{val song=seedM4aDownload(dir);val fake=FakeM4aBackend()
        host(dir,fake).use{host->waitFor{host.snapshot.initialized}
            host.dispatch(DesktopCommand.M4aExport(M4aAction.Begin(song)));waitFor{host.snapshot.m4aExport.phase==M4aPhase.Asking};val op=host.snapshot.m4aExport.operation
            host.dispatch(DesktopCommand.M4aExport(M4aAction.Choose(op)));val target=File(dir,"existing.m4a").apply{writeText("keep")}
            host.dispatch(DesktopCommand.M4aExport(M4aAction.Destination(op,target)));waitFor{host.snapshot.m4aExport.phase==M4aPhase.Replace}
            assertEquals("keep",target.readText());assertEquals(0,fake.writes)
            host.dispatch(DesktopCommand.M4aExport(M4aAction.Cancel(op)));host.dispatch(DesktopCommand.M4aExport(M4aAction.Destination(op,target)));delay(100)
            assertEquals(M4aPhase.Idle,host.snapshot.m4aExport.phase);assertEquals(0,fake.writes);assertEquals("keep",target.readText())
        }
    }finally{dir.deleteRecursively()}
 }
}
