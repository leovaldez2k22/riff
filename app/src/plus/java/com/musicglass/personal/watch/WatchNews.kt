package com.musicglass.personal.watch

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Xml
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.musicglass.personal.AppContainer
import com.musicglass.personal.BuildConfig
import com.musicglass.personal.MainActivity
import com.musicglass.personal.R
import com.musicglass.personal.string
import java.io.StringReader
import java.time.OffsetDateTime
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
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

/*
 * Tells of new videos of the channels whose bell is on. The bells are kept on this phone and are never told to YouTube: every
 * few hours Riff looks at the public list of each such channel, the one YouTube makes for news readers, without any account.
 */

/** A channel whose bell is on. [seen] are the videos known already, [tag] and [changed] what its list was last marked with. */
internal data class Bell(val id: String, val name: String, val face: String?, val owner: String, val since: Long, val seen: List<String> = emptyList(), val looked: Long = 0, val tag: String? = null, val changed: String? = null)
/** One video of a channel's list; [at] is 0 where it does not say when. */
internal data class Upload(val id: String, val title: String, val at: Long, val short: Boolean = false)
/** What a video that is new turned out to be. */
internal enum class UploadKind { Video, Live, Waits }

/** The bells of this phone. What is shown reads them as state. */
internal class WatchBells(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("watch_bells", Context.MODE_PRIVATE)
    var all by mutableStateOf(read()); private set
    private fun read(): List<Bell> = try { JSONArray(prefs.getString("bells", "[]")).let { list -> (0 until list.length()).map { at -> list.getJSONObject(at).let { one -> fun said(name: String) = one.optString(name).ifEmpty { null }
        Bell(one.getString("id"), one.optString("name"), said("face"), one.optString("owner"), one.optLong("since"), one.optJSONArray("seen").let { ids -> (0 until (ids?.length() ?: 0)).map { ids!!.getString(it) } }, one.optLong("looked"), said("tag"), said("changed")) } } } } catch (_: JSONException) { emptyList() }
    @Synchronized private fun write(bells: List<Bell>) { all = bells; prefs.edit().putString("bells", JSONArray(bells.map { one -> JSONObject().put("id", one.id).put("name", one.name).put("face", one.face).put("owner", one.owner).put("since", one.since).put("seen", JSONArray(one.seen)).put("looked", one.looked).put("tag", one.tag).put("changed", one.changed) }).toString()).apply() }
    fun rings(owner: String, id: String): Boolean = all.any { it.id == id && it.owner == owner }
    @Synchronized fun set(owner: String, channel: WatchChannel, on: Boolean, now: Long = System.currentTimeMillis()) { if (on == rings(owner, channel.id)) return
        write(if (on) all + Bell(channel.id, channel.name, channel.avatar, owner, now) else all.filterNot { it.id == channel.id && it.owner == owner }) }
    /** What a look brought; a bell that was turned off meanwhile stays off. */
    @Synchronized fun looked(bell: Bell) { if (all.any { it.id == bell.id && it.owner == bell.owner && it.since == bell.since }) write(all.map { if (it.id == bell.id && it.owner == bell.owner) bell else it }) }
    /** When to look again after YouTube turned a look down, and how long it waits then. */
    var rests: Pair<Long, Long> get() = prefs.getLong("rests", 0) to prefs.getLong("rest", 0); set(value) { prefs.edit().putLong("rests", value.first).putLong("rest", value.second).apply() }
    companion object { @Volatile private var one: WatchBells? = null; fun get(context: Context): WatchBells = one ?: synchronized(this) { one ?: WatchBells(context).also { one = it } } }
}

/**
 * What of a channel's [uploads] is new to whoever turned its [bell] on, oldest first, and the bell as it is after this look. Never what was
 * there before, and never one twice.
 */
internal fun newsOf(bell: Bell, uploads: List<Upload>, now: Long): Pair<List<Upload>, Bell> { val known = bell.seen.toSet()
    // A list without times goes further back than the one with them: there only what stands before the first known one is new.
    val until = uploads.indexOfFirst { it.id in known }
    val fresh = uploads.filterIndexed { at, one -> one.id !in known && if (one.at > 0) one.at > bell.since && now - one.at < TOO_OLD_MS else at < until }.distinctBy { it.id }
    return fresh.sortedBy { it.at } to bell.copy(seen = (uploads.map { it.id } + bell.seen).distinct().take(SEEN_KEPT), looked = now) }
private val TOO_OLD_MS = TimeUnit.DAYS.toMillis(7); private const val SEEN_KEPT = 60

/** The list YouTube makes of a channel for news readers. Anything that is no such list is empty; entities from elsewhere are never followed. */
internal fun readUploads(xml: String): List<Upload> { if ("<!DOCTYPE" in xml || "<!ENTITY" in xml) return emptyList()
    return try { val from = Xml.newPullParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false); setInput(StringReader(xml)) }; val all = mutableListOf<Upload>(); var one: Upload? = null
        while (from.next() != XmlPullParser.END_DOCUMENT) when (from.eventType) {
            XmlPullParser.START_TAG -> when (from.name) { "entry" -> one = Upload("", "", 0); "yt:videoId" -> one = one?.copy(id = from.nextText().trim()); "title" -> one = one?.let { if (it.title.isEmpty()) it.copy(title = from.nextText().trim()) else it }
                "published" -> one = one?.let { entry -> val at = runCatching { OffsetDateTime.parse(from.nextText().trim()).toInstant().toEpochMilli() }.getOrDefault(0L); entry.copy(at = at) }
                "link" -> if (from.getAttributeValue(null, "href").orEmpty().contains("/shorts/")) one = one?.copy(short = true) }
            XmlPullParser.END_TAG -> if (from.name == "entry") { one?.takeIf { isVideoId(it.id) && it.title.isNotBlank() }?.let(all::add); one = null }
        }
        all } catch (_: XmlPullParserException) { emptyList() } catch (_: java.io.IOException) { emptyList() } }

/** An answer to a look at a channel. */
internal sealed interface Look { data class Found(val uploads: List<Upload>, val tag: String?, val changed: String?) : Look; data object Same : Look; data object Refused : Look; data object Missed : Look }

/** One round over the bells: a few channels at once, those not looked at for longest first. It stops as soon as YouTube turns one down. */
internal class NewsRound(private val bells: WatchBells, private val look: suspend (Bell) -> Look, private val kind: suspend (String) -> UploadKind, private val shorts: Boolean, private val now: () -> Long = System::currentTimeMillis) {
    suspend fun run(owner: String, tell: suspend (Bell, List<Pair<Upload, UploadKind>>) -> Unit) { if (now() < bells.rests.first) return
        for (few in bells.all.filter { it.owner == owner }.sortedBy { it.looked }.take(CHANNELS).chunked(AT_ONCE)) { val answers = coroutineScope { few.map { bell -> async { bell to look(bell) } }.awaitAll() }
            for ((bell, answer) in answers) when (answer) { Look.Refused, Look.Missed -> Unit; Look.Same -> bells.looked(bell.copy(looked = now()))
                is Look.Found -> { val (fresh, after) = newsOf(bell, answer.uploads, now()); val said = fresh.filter { shorts || !it.short }.takeLast(EACH).map { it to if (it.short) UploadKind.Video else kind(it.id) }
                    // One that has not begun is told of when it does: it stays unknown, and so does the list's mark, or the next look would hear that nothing changed.
                    val waits = said.filter { it.second == UploadKind.Waits }.map { it.first.id }.toSet()
                    // Written down first: rather one missed than one twice.
                    bells.looked(after.copy(seen = after.seen.filter { it !in waits }, tag = answer.tag.takeIf { waits.isEmpty() }, changed = answer.changed.takeIf { waits.isEmpty() }))
                    said.filter { it.second != UploadKind.Waits }.takeIf { it.isNotEmpty() }?.let { tell(bell, it) } } }
            if (answers.any { it.second == Look.Refused }) { val rest = (bells.rests.second * 2).coerceIn(REST_MS, REST_MOST_MS); bells.rests = now() + rest to rest; return } }
        if (bells.rests.second > 0) bells.rests = 0L to 0L }
    private companion object { const val CHANNELS = 40; const val AT_ONCE = 3; const val EACH = 5; val REST_MS = TimeUnit.HOURS.toMillis(6); val REST_MOST_MS = TimeUnit.HOURS.toMillis(48) }
}

/** Looks for new videos now and then, and says so. */
internal object WatchNews {
    private const val JOB = 743; const val CHANNEL = "watch-uploads"; private const val GROUP = "watch-uploads"; private const val ALL = 744
    /** What a tap on such a notification sends. */
    const val OPEN = "com.musicglass.personal.WATCH_UPLOAD"
    private val EVERY_MS = TimeUnit.HOURS.toMillis(3)
    fun started(context: Context) { plan(context); WatchRemind.plan(context) }
    /** Looks are only planned while a bell is on; the plan outlives a restart of the phone. */
    fun plan(context: Context) { val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        if (WatchBells.get(context).all.isEmpty()) { jobs.cancel(JOB); return }
        // Known from now on, so that the phone's settings can name it.
        context.getSystemService(NotificationManager::class.java)?.let(::announce)
        if (jobs.getPendingJob(JOB) == null) jobs.schedule(JobInfo.Builder(JOB, ComponentName(context, WatchNewsJob::class.java)).setPeriodic(EVERY_MS).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setRequiresBatteryNotLow(true).setPersisted(true).build()) }

    internal fun announce(to: NotificationManager) = to.createNotificationChannel(NotificationChannel(CHANNEL, string(R.string.watch_news_channel), NotificationManager.IMPORTANCE_DEFAULT))
    fun allowed(context: Context): Boolean = (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
        context.getSystemService(NotificationManager::class.java)?.let { it.areNotificationsEnabled() && it.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE } == true

    suspend fun look(context: Context) { val choices = WatchChoices(context); val bells = WatchBells.get(context)
        if (!choices.on(WatchSwitch.News) || choices.on(WatchSwitch.Private) || !allowed(context)) return
        val container = AppContainer.get(context); container.stateReady.await(); val extras = WatchExtras.shared; var told = 0
        NewsRound(bells, extras::uploads, extras::kindOf, choices.on(WatchSwitch.ShowShorts) && !choices.on(WatchSwitch.ShortsNotSubs)).run(WatchAccounts.get(context).provider.storageScopeKey()) { bell, new -> new.forEach { (one, kind) -> post(context, bell, one, kind) }; told += new.size }
        if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "news bells=${bells.all.size} told=$told rests=${bells.rests.first > System.currentTimeMillis()}") }

    internal suspend fun drawn(context: Context, address: String, size: Int): Bitmap? = try { SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(address).size(size).allowHardware(false).build()).image?.toBitmap() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    private suspend fun post(context: Context, bell: Bell, video: Upload, kind: UploadKind) { val manager = context.getSystemService(NotificationManager::class.java) ?: return
        announce(manager)
        val open = PendingIntent.getActivity(context, JOB, Intent(OPEN, Uri.parse(if (video.short) shareAddress(video.id, short = true) else videoAddress(video.id))).setClass(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val still = drawn(context, "https://i.ytimg.com/vi/${video.id}/hqdefault.jpg", 480); val face = bell.face?.let { drawn(context, it, 128) }
        val said = string(if (kind == UploadKind.Live) R.string.watch_news_live_x else R.string.watch_news_x, bell.name)
        manager.notify(video.id, JOB, Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_launcher_monochrome).setContentTitle(video.title).setContentText(said).setLargeIcon(face ?: still).setContentIntent(open).setAutoCancel(true).setGroup(GROUP).setShowWhen(true).setWhen(video.at.takeIf { it > 0 } ?: System.currentTimeMillis())
            .setCategory(Notification.CATEGORY_SOCIAL).apply { if (still != null) style = Notification.BigPictureStyle().bigPicture(still).setSummaryText(said) }.build())
        // Several lie together under one line of their own.
        val others = manager.activeNotifications.count { it.notification.group == GROUP && it.id == JOB }
        manager.notify(ALL, Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_launcher_monochrome).setContentTitle(string(R.string.watch_news_channel)).setContentText(context.resources.getQuantityString(R.plurals.watch_news_count, others, others)).setGroup(GROUP).setGroupSummary(true).setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, ALL, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()) }
}

internal class WatchNewsJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO); private var work: Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        work = scope.launch { try { withTimeout(LONGEST_MS) { WatchNews.look(this@WatchNewsJob) } } catch (_: TimeoutCancellationException) { } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            jobFinished(params, false) }
        return true
    }
    /** What was not looked at waits for the next round. */
    override fun onStopJob(params: JobParameters): Boolean { work?.cancel(); return false }
    private companion object { const val LONGEST_MS = 5 * 60_000L }
}
