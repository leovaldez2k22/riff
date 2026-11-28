package com.musicglass.desktop

import java.io.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.*

internal class FakeM4aBackend(var mode:M4aMode=M4aMode.CopyAac):M4aBackend {
    var writes=0;var captured:Mp4Tag?=null;var before:(()->Unit)?=null;var conversion:Boolean?=null
    override fun inspect(source:File)=M4aInfo(mode,2000)
    override fun audio(source:File,output:File,convert:Boolean,progress:M4aProgress){
        writes++;conversion=convert;before?.invoke();if(!progress.update(.5f))throw IOException("cancelled")
        output.writeBytes(Mp4Tags.box("ftyp","M4A ".toByteArray())+Mp4Tags.box("mdat",source.readBytes())+Mp4Tags.box("moov",ByteArray(0)))
    }
    override fun verify(output:File,tag:Mp4Tag,durationMs:Long){captured=tag;check(output.length()>0)}
}
class M4aExporterTest {
    @get:Rule val temp=TemporaryFolder()
    private fun source()=temp.newFile().apply{writeBytes(ByteArray(4096){it.toByte()})}
    private fun parts(dir:File)=dir.listFiles().orEmpty().filter{it.name.startsWith(".riff-m4a-")}
    @Test fun successLeavesTheDownloadUnchangedAndReplacesOnlyAnApprovedDestination():Unit=runBlocking{
        val source=source();val before=source.readBytes();val target=File(temp.root,"export.m4a").apply{writeText("previous")}
        val backend=FakeM4aBackend();val stamp=M4aDestination.capture(target)
        M4aExporter(backend).export(source,stamp,Mp4Tag("Title","Artist","Album"),false)
        assertContentEquals(before,source.readBytes());assertFalse(target.readText().contains("previous"));assertEquals(false,backend.conversion);assertTrue(parts(temp.root).isEmpty())
    }
    @Test fun conversionCannotStartWithoutTheWarningAndUnsupportedCodecsStayUnsupported():Unit=runBlocking{
        val source=source();val target=File(temp.root,"export.m4a");val backend=FakeM4aBackend(M4aMode.ConvertAac)
        assertFailsWith<IllegalArgumentException>{M4aExporter(backend).export(source,M4aDestination.capture(target),Mp4Tag("T","A"),false)}
        assertEquals(0,backend.writes);assertFalse(target.exists());assertTrue(parts(temp.root).isEmpty())
        backend.mode=M4aMode.Unsupported
        assertFailsWith<IllegalArgumentException>{M4aExporter(backend).export(source,M4aDestination.capture(target),Mp4Tag("T","A"),true)}
        assertEquals(0,backend.writes)
    }
    @Test fun cancellationAndFullDiskRemoveBothStagesAndPreserveAnExistingTarget():Unit=runBlocking{
        val source=source();val before=m4aDigest(source);val target=File(temp.root,"export.m4a").apply{writeText("keep me")};val stamp=M4aDestination.capture(target)
        assertFailsWith<CancellationException>{M4aExporter(FakeM4aBackend()).export(source,stamp,Mp4Tag("T","A"),false,progress={throw CancellationException("test")})}
        assertEquals("keep me",target.readText());assertTrue(parts(temp.root).isEmpty())
        val full=M4aExporter(FakeM4aBackend()){object:OutputStream(){override fun write(b:Int){throw IOException("simulated full disk")}}}
        assertFailsWith<IOException>{full.export(source,stamp,Mp4Tag("T","A"),false)}
        assertEquals("keep me",target.readText());assertEquals(before,m4aDigest(source));assertTrue(parts(temp.root).isEmpty())
    }
    @Test fun changedDestinationAndTheSourceItselfCannotBeOverwritten():Unit=runBlocking{
        val source=source();val before=m4aDigest(source);val target=File(temp.root,"export.m4a");val stamp=M4aDestination.capture(target)
        val backend=FakeM4aBackend().apply{this.before={target.writeText("new external file")}}
        assertFailsWith<java.nio.file.FileAlreadyExistsException>{M4aExporter(backend).export(source,stamp,Mp4Tag("T","A"),false)}
        assertEquals("new external file",target.readText());assertEquals(before,m4aDigest(source));assertTrue(parts(temp.root).isEmpty())
        assertFailsWith<IllegalArgumentException>{M4aExporter(backend).export(source,M4aDestination.capture(source),Mp4Tag("T","A"),false)}
    }
    @Test fun theGlobalGateRejectsASecondExportAndIsReleasedAfterCompletion():Unit=runBlocking{
        val source=source();val entered=CountDownLatch(1);val release=CountDownLatch(1)
        val first=FakeM4aBackend().apply{this.before={entered.countDown();check(release.await(10,TimeUnit.SECONDS))}}
        val task=async(Dispatchers.IO){M4aExporter(first).export(source,M4aDestination.capture(File(temp.root,"one.m4a")),Mp4Tag("T","A"),false)}
        assertTrue(withContext(Dispatchers.IO){entered.await(10,TimeUnit.SECONDS)})
        try{assertFailsWith<IllegalStateException>{M4aExporter(FakeM4aBackend()).export(source,M4aDestination.capture(File(temp.root,"two.m4a")),Mp4Tag("T","A"),false)}}finally{release.countDown()}
        task.await();M4aExporter(FakeM4aBackend()).export(source,M4aDestination.capture(File(temp.root,"three.m4a")),Mp4Tag("T","A"),false)
    }
}
