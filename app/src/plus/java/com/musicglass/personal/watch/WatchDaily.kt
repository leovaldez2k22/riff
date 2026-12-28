package com.musicglass.personal.watch

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.musicglass.personal.AppContainer
import com.musicglass.personal.BuildConfig
import com.musicglass.personal.MainActivity
import com.musicglass.personal.R
import com.musicglass.personal.quantity
import com.musicglass.personal.string
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** When the hour [hour] comes next after [now]. */
internal fun nextHour(hour: Int, now: LocalDateTime): LocalDateTime { val today = now.toLocalDate().atTime(hour, 0); return if (today.isAfter(now)) today else today.plusDays(1) }

/**
 * Once a day, at the hour the user chose: what is new from the channels that are followed, and whether kept searches found
 * something. One notification for each, and none when there is nothing. Channels whose videos are to be kept are looked at too.
 */
internal object WatchDaily {
    private const val JOB = 746; private const val USUAL = 9
    @Volatile var app: Context? = null; private set
    suspend fun plan(context: Context) { app = context.applicationContext; val jobs = context.getSystemService(JobScheduler::class.java) ?: return; val choices = WatchChoices(context); val hour = choices.pick(WatchPick.Digest)
        val container = AppContainer.get(context); container.stateReady.await(); val owner = WatchAccounts.get(context).provider.storageScopeKey(); val store = WatchStore.get(context)
        val wanted = hour > 0 || store.things(owner, ThingKind.Search).isNotEmpty() || store.things(owner, ThingKind.Fetch).isNotEmpty() || choices.on(WatchSwitch.LaterKept) || choices.pick(WatchPick.KeepDays) > 0
        if (!wanted) { jobs.cancel(JOB); return }
        // Channels that are downloaded are looked at more often than once a day.
        val often = store.things(owner, ThingKind.Fetch).isNotEmpty() || choices.on(WatchSwitch.LaterKept); val now = LocalDateTime.now(); val at = nextHour(if (hour > 0) hour else USUAL, now); val whole = java.time.Duration.between(now, at).toMillis().let { if (often) minOf(it, TimeUnit.HOURS.toMillis(OFTEN_HOURS)) else it }
        // Opening Watch again and again must not put it off again and again.
        val clock = System.currentTimeMillis(); val before = choices.dailyAt.takeIf { it > clock && jobs.getPendingJob(JOB) != null } ?: Long.MAX_VALUE; val wait = minOf(whole, before - clock); choices.dailyAt = clock + wait
        jobs.schedule(JobInfo.Builder(JOB, ComponentName(context, WatchDailyJob::class.java)).setMinimumLatency(wait).setOverrideDeadline(wait + TimeUnit.MINUTES.toMillis(20)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build()) }

    suspend fun look(context: Context) { val choices = WatchChoices(context); val container = AppContainer.get(context); container.stateReady.await(); val provider = WatchAccounts.get(context).provider; val owner = provider.storageScopeKey(); val store = WatchStore.get(context); val catalog = WatchCatalog(provider.sessionManager)
        KeepNew(context, store, owner, catalog).run()
        val hour = choices.pick(WatchPick.Digest).takeIf { it > 0 } ?: USUAL; val today = LocalDateTime.now(); if (today.hour < hour || choices.lastDigest == today.toLocalDate().toEpochDay()) return; choices.lastDigest = today.toLocalDate().toEpochDay()
        val may = WatchNews.allowed(context) && !choices.on(WatchSwitch.Private); val hidden = store.hidden(owner); val seen = store.places(owner).mapTo(HashSet()) { it.video.id } + store.calledSeen(owner)
        if (choices.pick(WatchPick.Digest) > 0 && may) { val new = newest(provider.signedIn, catalog, store, owner).filter { it.id !in hidden && it.channelId !in hidden && it.id !in seen }; if (new.isNotEmpty()) tell(context, "digest", quantity(R.plurals.watch_digest_n, new.size), new.map { "${it.channel}: ${it.title}" }, "https://www.youtube.com/feed/subscriptions") }
        for (one in store.searches(owner)) { val found = catalog.search(one.words, WatchFilter.All, null, NEWEST).getOrNull()?.page?.videos.orEmpty().filter { it.id !in hidden && it.channelId !in hidden }; val after = one.after(found.map { it.id }); store.keep(owner, after.thing())
            if (after.fresh > one.fresh && may) tell(context, "search:${one.id}", string(R.string.watch_search_new_x, one.words), found.filter { it.id !in one.known }.map { it.title }, "https://www.youtube.com/results?search_query=" + Uri.encode(one.words)) }
        if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "daily look searches=${store.searches(owner).size}") }
    /** Of the last day: with an account from its list, without one from the public lists of the channels. */
    private suspend fun newest(signedIn: Boolean, catalog: WatchCatalog, store: WatchStore, owner: String): List<WatchVideo> = if (signedIn) catalog.list(WatchList.Subscriptions).getOrNull()?.videos.orEmpty().filter { !it.upcoming && ageOf(it.age) < DAY_MINUTES }
        else coroutineScope { val since = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1); store.followed(owner).takeLast(ASKED).chunked(AT_ONCE).flatMap { few -> few.map { one -> async { (WatchExtras.shared.uploads(Bell(one.id, one.name, one.avatar, owner, since)) as? Look.Found)?.uploads.orEmpty().filter { it.at > since }.map { WatchVideo(it.id, it.title, one.name, one.id) } } }.awaitAll().flatten() } }
    private fun tell(context: Context, tag: String, title: String, lines: List<String>, address: String) { val manager = context.getSystemService(NotificationManager::class.java) ?: return; WatchNews.announce(manager)
        val open = PendingIntent.getActivity(context, tag.hashCode(), Intent(WatchNews.OPEN, Uri.parse(address)).setClass(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT); val list = Notification.InboxStyle().setBigContentTitle(title); lines.take(6).forEach { list.addLine(it) }
        manager.notify(tag, JOB, Notification.Builder(context, WatchNews.CHANNEL).setSmallIcon(R.drawable.ic_launcher_monochrome).setContentTitle(title).setContentText(lines.firstOrNull()).setStyle(list).setContentIntent(open).setAutoCancel(true).setShowWhen(true).build()) }
    private const val DAY_MINUTES = 1_440L; private const val ASKED = 60; private const val AT_ONCE = 4; private const val OFTEN_HOURS = 4L
}
internal class WatchDailyJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO); private var work: Job? = null
    override fun onStartJob(params: JobParameters): Boolean { work = scope.launch { try { withTimeout(LONGEST_MS) { WatchDaily.look(this@WatchDailyJob) } } catch (_: TimeoutCancellationException) { } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            jobFinished(params, false); WatchDaily.plan(this@WatchDailyJob) }
        return true }
    override fun onStopJob(params: JobParameters): Boolean { work?.cancel(); return true }
    private companion object { const val LONGEST_MS = 5 * 60_000L }
}
