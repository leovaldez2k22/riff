package com.musicglass.personal.keep

import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.delay
import com.musicglass.personal.dataSaverOn
import android.app.NotificationManager
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import com.musicglass.personal.AppContainer
import com.musicglass.personal.jellyfin.JellyfinAccounts
import com.musicglass.personal.jellyfin.jellyfinKeepPlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeout

/** Starts and shares the one run that fetches what is to be kept. */
internal object Keeping {
    private const val JOB = 741
    private val one = Mutex(); private val apart = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    fun add(context: Context, what: List<Kept>) { val app = context.applicationContext; KeepNotes.clear(app, what.map { it.id }); KeepStore.get(app).add(what) { start(app) } }
    /** Takes [ids] off the list, and what there is of them in Riff. A whole file outside Riff stays; half a one goes. */
    fun remove(context: Context, ids: Collection<String>) { val app = context.applicationContext; val store = KeepStore.get(app); val halves = store.all.value.filter { it.id in ids && it.state != KeepState.Done }.mapNotNull { it.out }
        KeepNotes.clear(app, ids); store.remove(ids); if (halves.isNotEmpty()) apart.launch { halves.forEach { KeepCopy.delete(app, it) } } }
    fun pause(context: Context, ids: Collection<String>) = KeepStore.get(context).pause(ids)
    /** Deletes the file that stands outside Riff; false when Android did not allow it. */
    suspend fun erase(context: Context, one: Kept): Boolean = withContext(Dispatchers.IO) { val at = one.out; val gone = at == null || KeepCopy.delete(context, at) || !KeepCopy.stands(context, at); if (gone) remove(context, listOf(one.id)); gone }
    /** What was deleted in another app leaves the list too. */
    suspend fun look(context: Context) = withContext(Dispatchers.IO) { val store = KeepStore.get(context); store.settled(); val gone = store.all.value.filter { it.phone && it.state == KeepState.Done && it.out?.let { at -> !KeepCopy.stands(context, at) } != false }
        if (gone.isNotEmpty()) remove(context, gone.map { it.id }) }
    /** Whether videos wait for a connection that costs nothing: asked for by itself, or because all of Riff is to spare mobile data. */
    fun sparing(context: Context) = KeepStore.wifiOnly(context) || dataSaverOn(context)
    fun waitsForWifi(context: Context) = sparing(context) && !AppContainer.get(context).runtime.networkConditions().unmetered
    /** At the app's start: what it was stopped in goes on. */
    fun started(context: Context) { resume(context); val app = context.applicationContext; apart.launch { look(app) } }
    fun resume(context: Context) { val app = context.applicationContext; val store = KeepStore.get(app); store.again { if (store.next() != null) start(app) } }
    fun start(context: Context) { if (holds(context)) return later(context)
        try { context.startForegroundService(Intent(context, KeepService::class.java)) } catch (_: RuntimeException) { /* Not allowed from the background: the job below does it. */ }
        later(context)
    }
    /** Nothing that waits may be fetched yet: the job wakes Riff when it may, and until then nothing shows. */
    private fun holds(context: Context) = KeepStore.get(context).all.value.filter { it.state == KeepState.Waiting }.let { all -> all.isNotEmpty() && all.all { KeepRules.hold(context, it) != null } }
    /** Fetches [id] now, whatever hours or charging were asked for. */
    fun now(context: Context, id: String) { KeepRules.now(id); start(context) }
    fun later(context: Context) { val free = KeepStore.get(context).all.value.none { it.state == KeepState.Waiting && !it.film } && sparing(context)
        context.getSystemService(JobScheduler::class.java).schedule(JobInfo.Builder(JOB, ComponentName(context, KeepJob::class.java)).setRequiredNetworkType(if (free) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(maxOf(30_000L, if (holds(context)) KeepRules.waitMs(context) else 0L)).setRequiresCharging(holds(context) && KeepRules.of(context).charging).setPersisted(true).build()) }
    fun done(context: Context) = context.getSystemService(JobScheduler::class.java).cancel(JOB)
    /** @return whether nothing waits any more. While another run goes on, that one takes up what is new. */
    suspend fun run(context: Context, onNow: (Kept) -> Unit): Boolean {
        if (!one.tryLock()) return true
        try {
            val store = KeepStore.get(context); val links = context.getSystemService(ConnectivityManager::class.java); val conditions = AppContainer.get(context).runtime.networkConditions
            val http = KeepRun.client(JellyfinAccounts.api(context).streaming)
            return KeepRun(store, http, { if (it.media.startsWith("yt:")) com.musicglass.personal.watch.videoKeepPlan(context, it) else jellyfinKeepPlan(context, it.copy(id = it.media)) }, { context.noBackupFilesDir.usableSpace }, { links.activeNetwork != null }, { store.ready(it) != null || KeepRules.hold(context, it) == null && (!it.film || !sparing(context) || conditions().unmetered) },
                make = { it, from, begun, progress -> KeepCopy.make(context, it, from, begun, progress) }, drop = { KeepCopy.delete(context, it) },
                cuts = { cutSources(context, http, it) != null }, cut = { it, files, begun, progress -> KeepCopy.cut(context, it, cutSources(context, http, files).orEmpty(), begun, progress) }).run({ KeepNotes.over(context, it); if (KeepStore.toCard(context)) apart.launch { store.move(it.id, card = true) } }, onNow)
        } finally { one.unlock() }
    }
}

/** Fetches in the foreground, with a notification that can stop it. */
internal class KeepService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate); private var work: Job? = null
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        if (intent?.action == STOP) { val store = KeepStore.get(this); work?.cancel(); store.again { store.remove(store.all.value.filter { it.state == KeepState.Waiting }.map { it.id }) }; stopSelf(); return START_NOT_STICKY }
        if (intent?.action == PAUSE) { val store = KeepStore.get(this); store.pause(store.all.value.filter { it.moving }.map { it.id }); work?.cancel(); KeepNotes.paused(this); stopSelf(); return START_NOT_STICKY }
        if (intent?.action == AGAIN) { val id = intent.getStringExtra(ID); if (id != null) KeepNotes.clear(this, listOf(id)); KeepStore.get(this).goOn { if (id != null) it.id == id else it.state == KeepState.Paused } }
        KeepNotes.channel(this)
        try { startForeground(NOTE, KeepNotes.running(this, null)) } catch (_: RuntimeException) { Keeping.later(this); if (work?.isActive != true) stopSelf(); return START_NOT_STICKY }
        if (work?.isActive != true) work = scope.launch {
            var done = false; KeepNotes.unpaused(this@KeepService)
            val tells = launch { KeepStore.get(this@KeepService).all.map { all -> all.firstOrNull { it.state == KeepState.Running } }.distinctUntilChanged().conflate().collect { one -> if (one != null) manager.notify(NOTE, KeepNotes.running(this@KeepService, one)); delay(TELL_MS) } }
            try { done = Keeping.run(this@KeepService) {} }
            finally { tells.cancel(); if (done) Keeping.done(this@KeepService) else Keeping.later(this@KeepService); work = null; stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
        }
        return START_NOT_STICKY
    }
    /** Android 15 limits how long this may run in a day; the job goes on with what is left. */
    override fun onTimeout(startId: Int, fgsType: Int) { work?.cancel(); Keeping.later(this); stopSelf() }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
    companion object { const val STOP = "stop"; const val PAUSE = "pause"; const val AGAIN = "again"; const val ID = "id"; const val NOTE = 742; private const val TELL_MS = 700L }
}

internal class KeepJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate); private var work: Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        work = scope.launch { var done = false
            // Android stops a job after about ten minutes; what was fetched by then is kept and the next one goes on.
            try { done = withTimeout(8 * 60_000L) { Keeping.run(this@KeepJob) {} } } catch (_: TimeoutCancellationException) { } catch (e: CancellationException) { throw e }
            jobFinished(params, !done) }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean { work?.cancel(); return true }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
