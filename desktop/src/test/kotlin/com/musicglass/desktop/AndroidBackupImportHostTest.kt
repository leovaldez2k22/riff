package com.musicglass.desktop

import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.*

class AndroidBackupImportHostTest {
    @get:Rule internal val hosts=DesktopHostTestFixture()
    @get:Rule val folder=TemporaryFolder()
    @Test fun importingSettingsSearchesAndPinsSurvivesRestartAndSecondImportAddsNothing(){
        val directory=folder.newFolder();val host=hosts.create(directory,enableDataLayer=true)
        fun idle()=host.awaitIdle().get(60,TimeUnit.SECONDS)
        idle()
        val source=File(directory,"android.jsonl").apply{writeText("""
            {"riff":"local-data","schema":1}
            {"t":"owner","kind":"device"}
            {"t":"setting","k":"accessibility_display.reduce_motion","v":true}
            {"t":"setting","k":"audio_boost.percent","v":250}
            {"t":"setting","k":"riff_equalizer.tone_x","v":3}
            {"t":"pin","id":"fixture0001","title":"Pinned song","kind":"Song"}
            {"t":"hidden","key":"fixture0002"}
            {"t":"owner","kind":"guest"}
            {"t":"search","q":"a restored search"}
            {"t":"end"}
        """.trimIndent()+"\n")}
        host.dispatch(DesktopCommand.PreviewAndroidBackup(source));idle()
        assertTrue(host.snapshot.dataTransfer.preview!!.valid)
        host.dispatch(DesktopCommand.ImportAndroidBackup);idle()
        assertTrue(host.snapshot.reducedMotion);assertEquals(250,host.snapshot.boostPercent);assertEquals(3,host.snapshot.equalizerConfig.toneX)
        assertEquals(1,host.snapshot.speedDialPins.size);assertEquals(listOf("a restored search"),host.snapshot.recentSearches["guest"])
        assertNull(host.snapshot.dataTransfer.preview!!.notImported["hidden"])
        assertTrue(NotInterestedStore(File(directory, "not-interested.json")).contains("fixture0002"))
        host.dispatch(DesktopCommand.ImportAndroidBackup);idle()
        assertEquals(1,host.snapshot.speedDialPins.size);assertEquals(1,host.snapshot.recentSearches["guest"]!!.size)
        assertTrue(host.snapshot.dataTransfer.message!!.startsWith("Imported 0 entries"))
        host.close()
        val reopened=hosts.create(directory,enableDataLayer=true);reopened.awaitIdle().get(60,TimeUnit.SECONDS)
        assertTrue(reopened.snapshot.reducedMotion);assertEquals(250,reopened.snapshot.boostPercent);assertEquals(1,reopened.snapshot.speedDialPins.size)
        assertEquals(listOf("a restored search"),reopened.snapshot.recentSearches["guest"])
    }
    @Test fun rejectedPreviewCannotChangeSettingsOrExposeImport(){
        val host=hosts.create(enableDataLayer=true);host.awaitIdle().get(60,TimeUnit.SECONDS)
        val f=folder.newFile().apply{writeText("{}")}
        val before=DesktopSettings.from(host.snapshot)
        host.dispatch(DesktopCommand.PreviewAndroidBackup(f));host.awaitIdle().get(60,TimeUnit.SECONDS)
        assertFalse(host.snapshot.dataTransfer.preview!!.valid)
        host.dispatch(DesktopCommand.ImportAndroidBackup);host.awaitIdle().get(60,TimeUnit.SECONDS)
        assertEquals(before,DesktopSettings.from(host.snapshot));assertFalse(host.snapshot.dataTransfer.busy)
    }
    @Test fun importingAShorterRetentionNeverDeletesExistingHistory(){
        val host=hosts.create(enableDataLayer=true);host.awaitIdle().get(60,TimeUnit.SECONDS)
        val before=host.snapshot.historyPrivacy
        val context=DesktopHost::class.java.getDeclaredField("context").apply{isAccessible=true}.get(host) as HostContext
        val data=checkNotNull(context.library)
        data.store.upsert(com.musicglass.data.TrackRecord("guest","youtube:fixture0009","Existing old play",sourceKind="youtube"))
        data.history.record(com.musicglass.data.ListeningSpan("guest","old-span","old-occurrence","youtube:fixture0009",System.currentTimeMillis()-100*86_400_000L,5000))
        val f=folder.newFile().apply{writeText("""
            {"riff":"local-data","schema":1}
            {"t":"owner","kind":"device"}
            {"t":"setting","k":"music_collections.history_retention_days","v":30}
            {"t":"setting","k":"music_collections.history_enabled","v":false}
            {"t":"end"}
        """.trimIndent()+"\n")}
        host.dispatch(DesktopCommand.PreviewAndroidBackup(f));host.awaitIdle().get(60,TimeUnit.SECONDS)
        host.dispatch(DesktopCommand.ImportAndroidBackup);host.awaitIdle().get(60,TimeUnit.SECONDS)
        assertEquals(before.retentionDays,host.snapshot.historyPrivacy.retentionDays)
        assertTrue(host.snapshot.dataTransfer.message?.startsWith("Imported")==true,host.snapshot.dataTransfer.toString())
        assertFalse(data.store.privacy("local").saveHistory)
        assertFalse(host.snapshot.historyPrivacy.saveHistory)
        assertEquals(1L,data.history.summary("guest").plays)
    }

}
