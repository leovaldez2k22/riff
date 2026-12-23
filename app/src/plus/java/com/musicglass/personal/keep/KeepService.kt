package com.musicglass.personal.keep

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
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
import com.musicglass.personal.MainActivity
import com.musicglass.personal.R
import com.musicglass.personal.jellyfin.JellyfinAccounts
import com.musicglass.personal.jellyfin.jellyfinKeepPlan
import com.musicglass.personal.string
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
    private val one = Mutex()
    fun add(context: Context, what: List<Kept>) { val app = context.applicationContext; KeepStore.get(app).add(what) { start(app) } }
    /** At the app's start: what it was stopped in goes on. */
    fun started(context: Context) = resume(context)
    fun resume(context: Context) { val app = context.applicationContext; val store = KeepStore.get(app); store.again { if (store.next() != null) start(app) } }
    fun start(context: Context) {
        try { context.startForegroundService(Intent(context, KeepService::class.java)) } catch (_: RuntimeException) { /* Not allowed from the background: the job below does it. */ }
        later(context)
    }
    fun later(context: Context) { val free = KeepStore.get(context).all.value.none { it.state == KeepState.Waiting && !it.film } && KeepStore.wifiOnly(context)
        context.getSystemService(JobScheduler::class.java).schedule(JobInfo.Builder(JOB, ComponentName(context, KeepJob::class.java)).setRequiredNetworkType(if (free) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(30_000).setPersisted(true).build()) }
    fun done(context: Context) = context.getSystemService(JobScheduler::class.java).cancel(JOB)
    /** @return whether nothing waits any more. While another run goes on, that one takes up what is new. */
    suspend fun run(context: Context, onNow: (Kept) -> Unit): Boolean {
        if (!one.tryLock()) return true
        try {
            val store = KeepStore.get(context); val links = context.getSystemService(ConnectivityManager::class.java); val conditions = AppContainer.get(context).runtime.networkConditions
            return KeepRun(store, KeepRun.client(JellyfinAccounts.api(context).streaming), { if (it.id.startsWith("yt:")) com.musicglass.personal.watch.videoKeepPlan(context, it) else jellyfinKeepPlan(context, it) }, { context.noBackupFilesDir.usableSpace }, { links.activeNetwork != null }, { !it.film || !KeepStore.wifiOnly(context) || conditions().unmetered }).run(onNow)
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
        manager.createNotificationChannel(NotificationChannel(CHANNEL, string(R.string.keep_channel), NotificationManager.IMPORTANCE_LOW))
        fun said(what: String): Notification { val flag = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), flag); val stop = PendingIntent.getService(this, 1, Intent(this, KeepService::class.java).setAction(STOP), flag)
            return Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle(string(R.string.keep_channel)).setContentText(what).setContentIntent(open).setOngoing(true)
                .addAction(Notification.Action.Builder(null, string(R.string.keep_stop), stop).build()).build() }
        try { startForeground(NOTE, said(string(R.string.keep_starting))) } catch (_: RuntimeException) { Keeping.later(this); if (work?.isActive != true) stopSelf(); return START_NOT_STICKY }
        if (work?.isActive != true) work = scope.launch {
            var done = false
            try { done = Keeping.run(this@KeepService) { manager.notify(NOTE, said(string(R.string.keep_now_x, it.title))) } }
            finally { if (done) Keeping.done(this@KeepService) else Keeping.later(this@KeepService); work = null; stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
        }
        return START_NOT_STICKY
    }
    /** Android 15 limits how long this may run in a day; the job goes on with what is left. */
    override fun onTimeout(startId: Int, fgsType: Int) { work?.cancel(); Keeping.later(this); stopSelf() }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
    private companion object { const val STOP = "stop"; const val CHANNEL = "kept-downloads"; const val NOTE = 742 }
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
