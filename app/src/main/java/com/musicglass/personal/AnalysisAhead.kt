package com.musicglass.personal

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/*
 * Automix plan 2.7 (owner, section 9 Q4): downloads analysed ahead, so their first blend already knows them. A
 * JobScheduler job (part of Android; no WorkManager) runs while the phone is idle and its battery is not low, charging
 * or not, at most every few hours, and reads up to [ANALYSIS_AHEAD_SONGS] downloads that lack a current analysis of
 * their end or start, newest first. Behind a switch in Settings → Sound, on by default, and only while a smart blend
 * or the silence skip would use what it reads. The job stops when Android asks (the phone is in use again).
 */

private const val JOB = 15401
internal const val ANALYSIS_AHEAD_SONGS = 20
private const val ANALYSIS_AHEAD_EVERY_MS = 6 * 3_600_000L
internal const val ANALYSIS_AHEAD_KEY = "analyse_ahead"

/** A download the job may read: whether its end and start are already kept at the current version. */
internal data class AnalysisCandidate(val mediaId: String, val downloadedAt: Long, val hasTail: Boolean, val hasHead: Boolean,
    /** Automix plan 2.8: its whole-song structure is kept, or not wanted (Riff, Smart). */
    val hasSong: Boolean = true)

/** 2.7: the downloads to read in one run: those missing a part, newest first, at most [limit]. */
internal fun analysisQueue(candidates: List<AnalysisCandidate>, limit: Int = ANALYSIS_AHEAD_SONGS): List<String> =
    candidates.filter { !it.hasTail || !it.hasHead || !it.hasSong }.sortedByDescending { it.downloadedAt }.take(limit).map { it.mediaId }

/** 2.7: whether the job should be scheduled: the switch on, and a smart blend or the end-silence skip in use. */
internal fun analysisAheadWanted(switchOn: Boolean, crossfadeOn: Boolean, mode: BlendMode, skipEndSilence: Boolean): Boolean =
    switchOn && (crossfadeOn && mode != BlendMode.Crossfade || skipEndSilence)

internal object AnalysisAhead {
    fun on(context: Context) = context.getSharedPreferences(CROSSFADE_PREFS, Context.MODE_PRIVATE).getBoolean(ANALYSIS_AHEAD_KEY, true)

    /** Schedules or cancels the job for the current settings. Idempotent; cheap enough to call at start and on a change. */
    fun schedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        val crossfade = context.getSharedPreferences(CROSSFADE_PREFS, Context.MODE_PRIVATE)
        val silence = context.getSharedPreferences(AUDIO_BOOST_PREFS, Context.MODE_PRIVATE).getBoolean(SKIP_END_SILENCE_KEY, false)
        if (!analysisAheadWanted(on(context), crossfade.getBoolean("enabled", false), effectiveBlendMode(crossfade), silence)) {
            scheduler.cancel(JOB); return
        }
        if (scheduler.getPendingJob(JOB) != null) return
        scheduler.schedule(JobInfo.Builder(JOB, ComponentName(context, AnalysisAheadJob::class.java))
            .setRequiresDeviceIdle(true).setRequiresBatteryNotLow(true)
            .setPeriodic(ANALYSIS_AHEAD_EVERY_MS).setPersisted(true).build())
    }

    /** One run: the current account's downloads, through the same reading as after a download. */
    suspend fun run(context: Context, scope: CoroutineScope) {
        val store = OfflineMusicStore.get(context)
        val analyses = AnalysisStore.get(context)
        val model = effectiveBlendMode(context.getSharedPreferences(CROSSFADE_PREFS, Context.MODE_PRIVATE)) == BlendMode.Automix && Edition.plus
        val rows = store.rows(store.currentScope).filter { it.status == DownloadState.Complete }
        val candidates = rows.map { row ->
            val id = "yt:${row.track.videoId}"
            AnalysisCandidate(id, row.downloadedAt, analyses.read("$id:tail", model)?.let { !shortLocalTail(it) } == true, analyses.read("$id:head", model) != null,
                !model || !Edition.wantsSongStructure(context, id))
        }
        for (id in analysisQueue(candidates)) {
            scope.ensureActive()
            val audio = store.audio(store.currentScope, id.removePrefix("yt:")) ?: continue
            try { analyseDownload(context, id, audio) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            // Automix plan 2.8 (Riff+, Automix): the whole song, tens of seconds of the model, so only here.
            scope.ensureActive()
            if (model && Edition.wantsSongStructure(context, id)) try { Edition.analyseSong(context, id, audio) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
    }
}

class AnalysisAheadJob : JobService() {
    private var work: Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        work = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try { AnalysisAhead.run(this@AnalysisAheadJob, this) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            jobFinished(params, false)
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean { work?.cancel(); return false }
}
