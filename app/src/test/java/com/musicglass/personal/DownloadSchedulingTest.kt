package com.musicglass.personal

import android.app.ForegroundServiceStartNotAllowedException
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Q09: starting and scheduling download work any number of times, and what happens when Android refuses a foreground service. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36])
class DownloadSchedulingTest {
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private val storeField=OfflineMusicStore::class.java.getDeclaredField("instance").apply {isAccessible=true}
    private val scheduler get()=context.getSystemService(JobScheduler::class.java)
    private val settings get()=context.getSharedPreferences("offline_settings",Context.MODE_PRIVATE)
    private val store get()=OfflineMusicStore.get(context)
    private fun job(id:Int):JobInfo?=scheduler.getPendingJob(id)
    private fun events()=PlaybackEventLog(context).recent().map {it.substringAfter(' ')}.filter {it.startsWith("download_")}

    @Before fun fresh() {resetOfflineStoreForTest();store.startupReport;scheduler.cancelAll()}
    @After fun restore() {runCatching {YouTubeMusicProvider.shared(context).close()};resetOfflineStoreForTest()}

    @Test fun schedulingTheSameWorkAgainLeavesTheJobThatIsThere() {
        settings.edit().putBoolean("smart_enabled",true).commit()
        OfflineDownloadScheduler.schedule(context,immediate=true)
        val periodic=job(OfflineDownloadScheduler.SMART)!!;val now=job(OfflineDownloadScheduler.SMART_NOW)!!
        assertTrue(periodic.isPeriodic);assertTrue(periodic.isPersisted);assertEquals(6*60*60_000L,periodic.intervalMillis)
        assertTrue(periodic.extras.getBoolean("automatic"));assertTrue(periodic.isRequireBatteryNotLow);assertTrue(periodic.isRequireStorageNotLow)
        // JobScheduler replaces, and stops, a job scheduled again under its id. Asking again must not do that.
        repeat(5) {OfflineDownloadScheduler.schedule(context,immediate=true)}
        assertSame(periodic,job(OfflineDownloadScheduler.SMART));assertSame(now,job(OfflineDownloadScheduler.SMART_NOW))

        OfflineDownloadScheduler.resumeManualLater(context)
        val manual=job(OfflineDownloadScheduler.MANUAL)!!
        assertFalse(manual.extras.getBoolean("automatic",false));assertTrue(manual.isPersisted);assertFalse(manual.isRequireBatteryNotLow)
        repeat(5) {OfflineDownloadScheduler.resumeManualLater(context)}
        assertSame(manual,job(OfflineDownloadScheduler.MANUAL))
        assertEquals(3,scheduler.allPendingJobs.size)
    }
    @Test fun aChangedConditionReplacesTheJobAndSwitchingOffCancelsOnlySmartDownloads() {
        settings.edit().putBoolean("smart_enabled",true).commit()
        OfflineDownloadScheduler.schedule(context);OfflineDownloadScheduler.resumeManualLater(context)
        val wifiOnly=job(OfflineDownloadScheduler.SMART)!!;val manual=job(OfflineDownloadScheduler.MANUAL)!!
        assertFalse(wifiOnly.extras.getBoolean("mobile"));assertNull("Only when asked to run now",job(OfflineDownloadScheduler.SMART_NOW))
        settings.edit().putBoolean("allow_mobile_data",true).commit()
        OfflineDownloadScheduler.schedule(context)
        val anyNetwork=job(OfflineDownloadScheduler.SMART)!!
        assertNotSame(wifiOnly,anyNetwork);assertTrue(anyNetwork.extras.getBoolean("mobile"))
        settings.edit().putBoolean("smart_enabled",false).commit()
        OfflineDownloadScheduler.schedule(context)
        assertNull(job(OfflineDownloadScheduler.SMART));assertNull(job(OfflineDownloadScheduler.SMART_NOW))
        assertSame("Downloads asked for by hand keep their job",manual,job(OfflineDownloadScheduler.MANUAL))
    }
    @Test fun whenAndroidRefusesAForegroundServiceTheQueuedSongsWaitForTheJob() {
        val refusing=object:ContextWrapper(context) {
            override fun startForegroundService(service:Intent):ComponentName=throw ForegroundServiceStartNotAllowedException("fixture: started from the background")
        }
        store.enqueue(ProviderTrack("schedule001","Song","Artist"),scope=store.currentScope)
        assertFalse(DownloadCoordinator.start(refusing))
        assertNotNull(job(OfflineDownloadScheduler.MANUAL))
        assertEquals(DownloadState.Queued,store.song(store.currentScope,"schedule001")!!.status)
        assertEquals(listOf("download_service_refused kind=ForegroundServiceStartNotAllowedException"),events())
    }
    @Test fun startingTwiceStartsOneServiceRequestEachAndKeepsOneJob() {
        assertTrue(DownloadCoordinator.start(context));val manual=job(OfflineDownloadScheduler.MANUAL)
        assertTrue(DownloadCoordinator.start(context))
        assertSame(manual,job(OfflineDownloadScheduler.MANUAL))
        assertEquals(OfflineDownloadService::class.java.name,shadowOf(context as android.app.Application).nextStartedService.component!!.className)
        assertEquals(emptyList<String>(),events())
    }
    /** Q18-021: a download Riff was stopped in is queued again at start, and coming to the front starts it. */
    @Test fun aDownloadInterruptedByAKillStartsAgainWhenTheAppComesToTheFront() {
        val scope=store.currentScope
        store.enqueue(ProviderTrack("schedule001","Song","Artist"),scope=scope);store.update(scope,"schedule001","state" to DownloadState.Transferring.db)
        store.enqueue(ProviderTrack("schedule002","Song","Artist"),scope=scope);store.update(scope,"schedule002","state" to DownloadState.Assets.db)
        // The process ends with both in flight and no job left waiting; the next process opens the store again.
        scheduler.cancelAll();storeField.set(null,null)
        assertEquals(2,store.startupReport.requeued)
        assertEquals(listOf(DownloadState.Queued,DownloadState.Queued),listOf("schedule001","schedule002").map {store.song(scope,it)!!.status})
        assertTrue(DownloadCoordinator.resumeWaiting(context))
        assertEquals(OfflineDownloadService::class.java.name,shadowOf(context as android.app.Application).nextStartedService.component!!.className)
        assertNotNull("The job stays behind the service",job(OfflineDownloadScheduler.MANUAL))
        assertTrue(events().contains("download_resume count=2"))
    }
    @Test fun comingToTheFrontStartsNothingWhenNoHandChosenSongWaits() {
        val scope=store.currentScope
        store.enqueue(ProviderTrack("schedule001","Song","Artist"),scope=scope);store.update(scope,"schedule001","state" to DownloadState.Paused.db)
        store.enqueue(ProviderTrack("schedule002","Song","Artist"),scope=scope);store.update(scope,"schedule002","state" to DownloadState.Failed.db)
        store.enqueue(ProviderTrack("schedule003","Song","Artist"),pinned=false,scope=scope)
        store.enqueue(ProviderTrack("schedule004","Song","Artist"),scope="another-account")
        assertEquals(0,store.manualWaiting())
        assertFalse(DownloadCoordinator.resumeWaiting(context))
        assertNull(shadowOf(context as android.app.Application).nextStartedService)
        assertNull(job(OfflineDownloadScheduler.MANUAL))
    }
    @Test fun whenAndroid15sDailyLimitEndsTheServiceWhatIsLeftWaitsForTheJob() {
        // Q18-026: onTimeout is all Android gives once the dataSync allowance is used up. The run stops, the songs keep
        // their place in the queue, and the job carries on with them.
        val scope=store.currentScope
        store.enqueue(ProviderTrack("schedule001","Song","Artist"),scope=scope)
        store.enqueue(ProviderTrack("schedule002","Song","Artist"),scope=scope)
        val service=Robolectric.buildService(OfflineDownloadService::class.java).create()
        service.get().onTimeout(1,android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        assertEquals(listOf("download_foreground_timeout"),events())
        assertNotNull("the job holds the rest",job(OfflineDownloadScheduler.MANUAL))
        assertEquals(listOf(DownloadState.Queued,DownloadState.Queued),listOf("schedule001","schedule002").map {store.song(scope,it)!!.status})
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
    }
    @Test fun cancelledDownloadLeavesTheReplacementForegroundNotificationAttached() {
        val previousRuntime = OfflineDownloadService.runtimeFor
        val first = TestCoroutineScheduler()
        val second = TestCoroutineScheduler()
        var io = StandardTestDispatcher(first)
        OfflineDownloadService.runtimeFor = { service ->
            val runtime = previousRuntime(service)
            runtime.copy(dispatchers = runtime.dispatchers.copy(io = io))
        }
        val controller = Robolectric.buildService(OfflineDownloadService::class.java).create()
        val service = controller.get()
        val shadow = shadowOf(service)
        val looper = shadowOf(Looper.getMainLooper())
        try {
            service.onStartCommand(null, 0, 1)
            assertTrue(shadow.isLastForegroundNotificationAttached)
            service.onStartCommand(Intent().setAction("pause"), 0, 2)
            io = StandardTestDispatcher(second)
            service.onStartCommand(null, 0, 3)

            first.runCurrent()
            looper.idle()

            assertTrue("The replacement still owns the notification", shadow.isLastForegroundNotificationAttached)
            assertFalse(shadow.isForegroundStopped)
        } finally {
            controller.destroy()
            second.runCurrent()
            looper.idle()
            OfflineDownloadService.runtimeFor = previousRuntime
        }
    }

    @Test fun pauseFromTheNotificationPausesWhatTheUserAskedForAndNothingElse() {
        val scope=store.currentScope
        store.enqueue(ProviderTrack("schedule001","Song","Artist"),scope=scope)
        store.enqueue(ProviderTrack("schedule002","Song","Artist"),scope=scope);val ticket=store.beginDownload(scope,"schedule002")!!
        store.enqueue(ProviderTrack("schedule003","Song","Artist"),pinned=false,scope=scope)
        store.enqueue(ProviderTrack("schedule004","Song","Artist"),scope="another-account")
        val service=Robolectric.buildService(OfflineDownloadService::class.java,Intent(context,OfflineDownloadService::class.java).setAction("pause")).create()
        service.startCommand(0,1)
        assertEquals(listOf("paused","paused","queued"),listOf("schedule001","schedule002","schedule003").map {store.song(scope,it)!!.state})
        assertFalse("The transfer in flight lost its row",store.holds(scope,"schedule002",ticket))
        assertEquals(DownloadState.Queued,store.song("another-account","schedule004")!!.status)
        assertTrue(shadowOf(service.get()).isStoppedBySelf)
    }
}
