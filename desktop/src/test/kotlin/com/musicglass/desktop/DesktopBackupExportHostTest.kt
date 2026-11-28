package com.musicglass.desktop

import com.musicglass.data.*
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.*

class DesktopBackupExportHostTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()
    @get:Rule val folder=TemporaryFolder()
    @Test fun hostExportsSharedSettingsPinsAndSearchesAndReimportsWithoutDuplicates(){
        val root=folder.newFolder();val host=hosts.create(File(root,"host"),enableDataLayer=true)
        fun idle()=host.awaitIdle().get(60,TimeUnit.SECONDS)
        idle();host.dispatch(DesktopCommand.SetReducedMotion(true));host.dispatch(DesktopCommand.SetBoostPercent(250));host.dispatch(DesktopCommand.SetRouteOptions(true,true));host.dispatch(DesktopCommand.SetSkipAllSilence(true));idle()
        val source=File(root,"source.jsonl").apply{writeText("""
            {"riff":"local-data","schema":1}
            {"t":"owner","kind":"device"}
            {"t":"pin","id":"fixture0001","title":"Pinned","kind":"Song"}
            {"t":"owner","kind":"guest"}
            {"t":"search","q":"query"}
            {"t":"end"}
        """.trimIndent()+"\n")}
        host.dispatch(DesktopCommand.PreviewAndroidBackup(source));idle();host.dispatch(DesktopCommand.ImportAndroidBackup);idle()
        val out=File(root,"export.jsonl");host.dispatch(DesktopCommand.ExportDesktopBackup(out));idle()
        assertTrue(out.isFile);assertFalse(host.snapshot.dataTransfer.busy);assertNotNull(host.snapshot.dataTransfer.exportResult)
        val context=DesktopHost::class.java.getDeclaredField("context").apply{isAccessible=true}.get(host) as HostContext
        val records=runBlocking{AndroidBackupImporter(context.library!!.store).import(AndroidBackupImporter(context.library!!.store).preview(out))}.deviceRecords
        assertTrue(records.any{it.value["k"].toString()=="\"audio_boost.percent\""&&it.value["v"].toString()=="250"})
        assertTrue(records.any{it.value["k"].toString()=="\"audio_boost.bluetooth_resume\""&&it.value["v"].toString()=="true"})
        assertTrue(records.any{it.value["k"].toString()=="\"audio_boost.pause_on_mute\""&&it.value["v"].toString()=="true"})
        assertTrue(records.any{it.value["k"].toString()=="\"audio_boost.skip_all_silence\""&&it.value["v"].toString()=="true"})
        host.dispatch(DesktopCommand.SetSkipAllSilence(false));host.dispatch(DesktopCommand.SetRouteOptions(false,false));idle()
        host.dispatch(DesktopCommand.PreviewAndroidBackup(out));idle();host.dispatch(DesktopCommand.ImportAndroidBackup);idle()
        assertTrue(host.snapshot.skipAllSilence);assertTrue(host.snapshot.resumeOutput);assertTrue(host.snapshot.pauseOnMute);assertTrue(host.snapshot.reducedMotion);assertEquals(250,host.snapshot.boostPercent)
        assertEquals(1,host.snapshot.speedDialPins.size);assertEquals(listOf("query"),host.snapshot.recentSearches["guest"])
        assertTrue(java.awt.Window.getWindows().isEmpty())
    }
    @Test fun failedExportReportsFailureAndPreservesApplicationStorage(){
        val root=folder.newFolder();val host=hosts.create(root,enableDataLayer=true);host.awaitIdle().get(60,TimeUnit.SECONDS)
        val protected=File(root,"protected").apply{writeText("original")}
        host.dispatch(DesktopCommand.ExportDesktopBackup(protected));host.awaitIdle().get(60,TimeUnit.SECONDS)
        assertEquals("original",protected.readText());assertNull(host.snapshot.dataTransfer.exportResult)
        assertTrue(host.snapshot.dataTransfer.message!!.startsWith("Export failed"));assertFalse(host.snapshot.dataTransfer.busy)
    }
}
