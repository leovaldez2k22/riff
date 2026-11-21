package com.musicglass.personal

import android.app.job.JobScheduler
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Automix 2.7's night acceptance, by hand on the side-by-side debug build: [prepareTheNight] downloads up to
 * [SONGS] songs of the account's saved queue (no song is played, nothing is written to the account), then clears
 * the analyses, so the analysis-ahead job finds work when the phone is idle; [reportTheMorning] counts, among the newest
 * [ANALYSIS_AHEAD_SONGS] downloads (one run's batch), those whose tail and head are back. Both log to `files/analysis-night.txt`.
 */
class AnalysisNightDeviceTest {
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private fun note(line:String) {File(context.filesDir,"analysis-night.txt").appendText("${System.currentTimeMillis()} $line\n")
        instrumentation.sendStatus(0,Bundle().apply {putString("analysis_night",line)})}
    private fun complete(store:OfflineMusicStore)=store.rows(store.currentScope).filter {it.status==DownloadState.Complete && store.audio(store.currentScope,it.track.videoId)!=null}

    @Test fun prepareTheNight() {
        val activity=instrumentation.startActivitySync(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            val store=OfflineMusicStore.get(context)
            val queue=phoneSavedQueue(context)?.queue.orEmpty().filter {it.mediaId.startsWith("yt:") && !it.live && it.music}
            val tracks=queue.map {ProviderTrack(it.mediaId.removePrefix("yt:"),it.title,it.artist,it.artworkUrl,it.artistId,it.albumId,it.album)}
                .distinctBy {it.videoId}.take(SONGS)
            assumeTrue("songs in the saved queue",tracks.isNotEmpty())
            note("prepare queued=${store.enqueueSongs(tracks)} before=${complete(store).size}")
            DownloadCoordinator.start(context)
            val end=SystemClock.elapsedRealtime()+30*60_000L
            while(SystemClock.elapsedRealtime()<end && store.rows(store.currentScope).any {it.status?.pending==true}) Thread.sleep(5_000)
            val done=complete(store)
            AnalysisStore.get(context).clear()
            val job=context.getSystemService(JobScheduler::class.java).allPendingJobs.any {it.service.className.endsWith("AnalysisAheadJob")}
            note("prepared downloads=${done.size} analyses_cleared=true job_pending=$job")
            assertTrue("downloads",done.isNotEmpty())
            assertTrue("the job is pending",job)
        } finally { activity.finish() }
    }

    @Test fun reportTheMorning() {
        val store=OfflineMusicStore.get(context)
        val analyses=AnalysisStore.get(context)
        val model=effectiveBlendMode(context.getSharedPreferences(CROSSFADE_PREFS,Context.MODE_PRIVATE))==BlendMode.Automix && Edition.plus
        val rows=complete(store)
        fun ready(row:OfflineSong)=analyses.read("yt:${row.track.videoId}:tail",model)!=null && analyses.read("yt:${row.track.videoId}:head",model)!=null
        // One run takes the newest [ANALYSIS_AHEAD_SONGS]; the job repeats every 6 h at most, so a short night is one run.
        val batch=rows.sortedByDescending {it.downloadedAt}.take(ANALYSIS_AHEAD_SONGS)
        val inBatch=batch.count(::ready)
        note("morning downloads=${rows.size} both_windows=${rows.count(::ready)} newest=${batch.size} newest_both_windows=$inBatch")
        assertTrue("downloads",rows.isNotEmpty())
        assertTrue("$inBatch of the newest ${batch.size} have both windows (90 % wanted)",inBatch*10>=batch.size*9)
    }

    private companion object { const val SONGS=20 }
}
