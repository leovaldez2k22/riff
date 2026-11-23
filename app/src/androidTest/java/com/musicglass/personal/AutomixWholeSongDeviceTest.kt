package com.musicglass.personal

import android.app.job.JobScheduler
import android.content.Context
import android.os.Bundle
import android.os.Debug
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Automix plan 2.7 and 2.8 on the phone, with no sound and nothing from the provider: a generated song of 3.5 minutes
 * (chords and a kick in sections, AAC in MP4 as a download is stored), placed beforehand in the app's cache as
 * `automix-device-test/song.m4a` (the phone's own encoder stalled on a song this long), read whole as 2.7's idle job
 * reads it in Riff+; without the file the read is not run (the lane places none);
 * the time and the most memory it took are reported (instrumentation status and logcat tag AutomixDevice). And the idle
 * job is scheduled with its constraints once Automix is on. Riff, which reads no whole songs, only checks the job.
 * The app's own settings are put back afterwards.
 */
@RunWith(AndroidJUnit4::class)
class AutomixWholeSongDeviceTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context: Context get() = instrumentation.targetContext

    private fun report(key: String, value: String) {
        Log.i("AutomixDevice", "$key=$value")
        instrumentation.sendStatus(0, Bundle().apply { putString(key, value) })
    }

    @Test fun aWholeSongIsReadOnThePhone() {
        val dir = File(context.cacheDir, "automix-device-test")
        val audio = File(dir, "song.m4a")
        if (!Edition.plus || !Edition.hasBeatModel(context) || !audio.isFile) return
        // The phone's maker freezes an app with nothing on screen after a few seconds of work (seen on this phone,
        // 14 November), so the app is brought to the front while it reads.
        context.startActivity(android.content.Intent(context, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        Thread.sleep(3_000)
        try {
            val runtime = Runtime.getRuntime()
            System.gc()
            val javaBase = runtime.totalMemory() - runtime.freeMemory(); val nativeBase = Debug.getNativeHeapAllocatedSize()
            var javaPeak = javaBase; var nativePeak = nativeBase
            val running = java.util.concurrent.atomic.AtomicBoolean(true)
            val sampler = Thread {
                val watchdog = System.nanoTime() + 180_000_000_000L
                while (running.get()) {
                    if (System.nanoTime() > watchdog) {
                        Thread.getAllStackTraces().forEach { (t, stack) -> Log.w("AutomixDevice", "thread ${t.name} ${t.state} " + stack.joinToString(" | ")) }
                        break
                    }
                    javaPeak = maxOf(javaPeak, runtime.totalMemory() - runtime.freeMemory())
                    nativePeak = maxOf(nativePeak, Debug.getNativeHeapAllocatedSize())
                    Thread.sleep(20)
                }
            }.apply { start() }
            val id = "yt:automixDeviceTest"
            val started = System.nanoTime()
            // A control run (-e control <ms>) waits as long instead of reading, so the app's own screen is measured apart.
            val control = InstrumentationRegistry.getArguments().getString("control")?.toLongOrNull()
            if (control != null) Thread.sleep(control) else Edition.analyseSong(context, id, audio)
            val ms = (System.nanoTime() - started) / 1_000_000
            running.set(false); sampler.join()
            val song = Edition.songStructure(context, id)
            if (control != null) report("control", "waited instead of reading")
            report("song_ms", "$ms")
            report("song_java_peak_mb", "%.1f".format((javaPeak - javaBase) / 1_048_576.0))
            report("song_native_peak_mb", "%.1f".format((nativePeak - nativeBase) / 1_048_576.0))
            report("song_cues", "${song?.cues?.map { it.atMs }} outro=${song?.outroStartMs} entry=${song?.entryMs}")
            if (control != null) return
            assertNotNull("the structure is kept", song)
            assertTrue("cues on the sections: ${song!!.cues.map { it.atMs }}", song.cues.isNotEmpty())
        } finally { dir.deleteRecursively() }
    }

    @Test fun theIdleJobIsScheduledForAutomix() {
        val crossfade = context.getSharedPreferences(CROSSFADE_PREFS, Context.MODE_PRIVATE)
        val saved = crossfade.all
        try {
            assertTrue(crossfade.edit().putBoolean("enabled", true).putString(BLEND_MODE_KEY, BlendMode.Automix.wire).commit())
            assertTrue(context.getSharedPreferences(CROSSFADE_PREFS, Context.MODE_PRIVATE).edit().putBoolean(ANALYSIS_AHEAD_KEY, true).commit())
            AnalysisAhead.schedule(context)
            val job = context.getSystemService(JobScheduler::class.java).allPendingJobs.firstOrNull { it.service.className == AnalysisAheadJob::class.java.name }
            assertNotNull("the job is pending", job)
            assertTrue(job!!.isRequireDeviceIdle); assertTrue(job.isRequireBatteryNotLow); assertTrue(job.isPeriodic); assertTrue(job.isPersisted)
            assertEquals(6 * 3_600_000L, job.intervalMillis)
            report("job", "pending id=${job.id} idle=${job.isRequireDeviceIdle} batteryNotLow=${job.isRequireBatteryNotLow} every=${job.intervalMillis / 60_000} min")
        } finally {
            crossfade.edit().clear().apply {
                saved.forEach { (k, v) ->
                    when (v) { is Boolean -> putBoolean(k, v); is Int -> putInt(k, v); is Long -> putLong(k, v); is Float -> putFloat(k, v); is String -> putString(k, v) }
                }
            }.commit()
            AnalysisAhead.schedule(context)
        }
    }
}
