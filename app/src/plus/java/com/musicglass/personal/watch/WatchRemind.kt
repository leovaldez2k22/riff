package com.musicglass.personal.watch

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.musicglass.personal.AppContainer
import com.musicglass.personal.BuildConfig
import com.musicglass.personal.MainActivity
import com.musicglass.personal.R
import com.musicglass.personal.ownServer
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import java.time.DateTimeException
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/*
 * "Notify me" for streams and premieres that have not begun. The reminder is Riff's own and lies on this phone: a little before
 * the start Riff asks YouTube, without any account, whether it still begins then, and says so. Where YouTube sends its own
 * button for it, the account is told too, so that YouTube's app and site know of it.
 */

// ---- what YouTube sends

/** Something YouTube wants to hear, as its answer said it: where to, and with what. */
@Immutable internal data class SiteCommand(val path: String, val body: JsonObject)
/** YouTube's own reminder for a video: whether it is on, and what turns it on and off. */
@Immutable internal data class YouTubeReminder(val set: Boolean, val add: SiteCommand? = null, val remove: SiteCommand? = null)

/** The object in here that has [key] of its own. */
internal fun JsonElement?.holding(key: String): JsonObject? = when (this) { is JsonObject -> if (key in this) this else values.firstNotNullOfOrNull { it.holding(key) }; is JsonArray -> firstNotNullOfOrNull { it.holding(key) }; else -> null }
/** The command called [key] with the address YouTube names for it; only an address [allowed] here is ever sent to. */
internal fun commandIn(node: JsonElement?, key: String, allowed: Regex): SiteCommand? { val held = node.holding(key) ?: return null
    val path = held.at("commandMetadata", "webCommandMetadata", "apiUrl").string?.removePrefix("/youtubei/v1/")?.takeIf(allowed::matches) ?: return null
    return SiteCommand(path, held[key] as? JsonObject ?: return null) }
internal fun feedback(token: String) = SiteCommand("feedback", buildJsonObject { putJsonArray("feedbackTokens") { add(token) }; put("isFeedbackTokenUnencrypted", false); put("shouldMerge", false) })
private val REMIND_AT = Regex("notification/[a-z_]{3,60}")

/** The reminder in the card or the page of a video that has not begun; null where YouTube says nothing of one, as to whoever is signed out. */
internal fun readReminder(node: JsonElement?): YouTubeReminder? { val add = commandIn(node, "addUpcomingEventReminderEndpoint", REMIND_AT); val remove = commandIn(node, "removeUpcomingEventReminderEndpoint", REMIND_AT); val told = node["upcomingEventData"]["isReminderSet"].string
    val button = (node.every("toggleButtonRenderer") + node.every("toggleButtonViewModel")).firstOrNull { one -> (one.every("iconType") + one.every("iconName")).any { it.string.orEmpty().startsWith("NOTIFICATION") } }
    val on = told == "true" || button["isToggled"].string == "true"
    if (add != null || remove != null) return YouTubeReminder(on, add, remove)
    fun token(vararg names: String) = names.firstNotNullOfOrNull { button[it].first("feedbackToken").string }?.let(::feedback)
    val asks = token("defaultServiceEndpoint", "defaultButtonViewModel"); val undoes = token("toggledServiceEndpoint", "toggledButtonViewModel")
    return if (asks == null && undoes == null && !on) null else YouTubeReminder(on, asks, undoes) }

/** Sends [command] as it came, once. */
internal suspend fun WatchActs.tellSite(command: SiteCommand): Result<Unit> = send(command.path, true, { command.body.forEach { (name, value) -> put(name, value) } }) { root ->
    accepted((root.every("status") + root.every("isProcessed")).none { it.string == "STATUS_FAILED" || it.string == "false" }) }

/** How it stands with a video that was to begin. */
internal sealed interface Starts {
    /** It has not begun; [ms] is 0 where YouTube names no time. */
    data class At(val ms: Long) : Starts
    data object Live : Starts
    /** It can be watched like any other: a premiere that is over, or a stream that was missed. */
    data object There : Starts
    data object Gone : Starts
    /** YouTube did not say. */
    data object Unknown : Starts
}
internal fun readStart(root: JsonElement?): Starts { val state = root["playabilityStatus"]; val status = state["status"].string ?: return Starts.Unknown; val video = root["videoDetails"]; val cast = root.first("liveBroadcastDetails")
    val at = state.first("scheduledStartTime").string?.toLongOrNull()?.times(1000) ?: cast["startTimestamp"].string?.let { try { OffsetDateTime.parse(it).toInstant().toEpochMilli() } catch (_: DateTimeException) { null } } ?: 0L
    return when { cast["endTimestamp"] != null -> Starts.There; video["isUpcoming"].string == "true" -> Starts.At(at); cast["isLiveNow"].string == "true" || video["isLive"].string == "true" -> Starts.Live
        status == "LIVE_STREAM_OFFLINE" -> Starts.At(at); status == "OK" -> Starts.There; status == "ERROR" -> Starts.Gone; else -> Starts.Unknown } }
internal suspend fun WatchExtras.startOf(videoId: String): Starts = readStart(web("player") { put("videoId", videoId) })

// ---- what the phone keeps

/** A video to be told of. [since] is when that was asked for, [seen] when YouTube was last asked about it, [told] that it has been said. */
@Immutable internal data class StartReminder(val id: String, val title: String, val channel: String, val owner: String, val startsAt: Long, val since: Long, val premiere: Boolean = false, val told: Boolean = false, val seen: Long = since)
/** What is said of one. */
internal enum class Say { Soon, Live, There, Gone }

private val EARLY_MS = TimeUnit.MINUTES.toMillis(10); private val DAY_MS = TimeUnit.DAYS.toMillis(1); private val AGAIN_MS = TimeUnit.HOURS.toMillis(1)
/** A stream that never begins is forgotten in the end, and one that was told of as soon as it may have begun. */
private val LONGEST_MS = TimeUnit.DAYS.toMillis(400); private val DONE_MS = TimeUnit.HOURS.toMillis(3)

/** When to ask about it next: a day before, for it may be moved, and shortly before it begins. Null once it was told of. */
internal fun StartReminder.looks(): Long? = if (told) null else if (seen < startsAt - DAY_MS) startsAt - DAY_MS else startsAt - EARLY_MS
/** What an answer means for it: what there is to say, and the reminder as it is from now on, or null when it is done with. */
internal fun StartReminder.after(said: Starts, now: Long): Pair<Say?, StartReminder?> { val due = now >= startsAt - EARLY_MS
    return when (said) {
        Starts.Live -> Say.Live to null; Starts.There -> Say.There to null; Starts.Gone -> Say.Gone to null
        // Without an answer it goes by what was known.
        Starts.Unknown -> if (due) Say.Soon to copy(told = true, seen = now) else null to copy(seen = now)
        is Starts.At -> { val moved = copy(seen = now, startsAt = if (said.ms > 0) said.ms else if (due) now + EARLY_MS + AGAIN_MS else startsAt)
            if (now - since > LONGEST_MS) null to null else if (said.ms > 0 && now >= said.ms - EARLY_MS) Say.Soon to moved.copy(told = true) else null to moved } } }

/** The reminders of this phone. What is shown reads them as state. */
internal class WatchReminders(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("watch_reminders", Context.MODE_PRIVATE)
    var all by mutableStateOf(read()); private set
    private fun read(): List<StartReminder> = try { JSONArray(prefs.getString("all", "[]")).let { list -> (0 until list.length()).map { at -> list.getJSONObject(at).let { one ->
        StartReminder(one.getString("id"), one.optString("title"), one.optString("channel"), one.optString("owner"), one.optLong("at"), one.optLong("since"), one.optBoolean("premiere"), one.optBoolean("told"), one.optLong("seen")) } } } } catch (_: JSONException) { emptyList() }
    private fun write(now: List<StartReminder>) { all = now; prefs.edit().putString("all", JSONArray(now.map { JSONObject().put("id", it.id).put("title", it.title).put("channel", it.channel).put("owner", it.owner).put("at", it.startsAt).put("since", it.since).put("premiere", it.premiere).put("told", it.told).put("seen", it.seen) }).toString()).apply() }
    fun of(owner: String, id: String): StartReminder? = all.firstOrNull { it.id == id && it.owner == owner }
    @Synchronized fun set(one: StartReminder) = write(all.filterNot { it.id == one.id && it.owner == one.owner } + one)
    @Synchronized fun remove(owner: String, id: String) = write(all.filterNot { it.id == id && it.owner == owner })
    /** What a look brought; one that was taken back meanwhile stays away. */
    @Synchronized fun looked(was: StartReminder, now: StartReminder?) { if (was in all) write(all.mapNotNull { if (it == was) now else it }) }
    /** Those that were told of and have begun by now need not stay. */
    @Synchronized fun tidy(now: Long) { val kept = all.filterNot { it.told && now > it.startsAt + DONE_MS }; if (kept.size != all.size) write(kept) }
    companion object { @Volatile private var one: WatchReminders? = null; fun get(context: Context): WatchReminders = one ?: synchronized(this) { one ?: WatchReminders(context).also { one = it } } }
}

// ---- telling

/**
 * Looks when it is time, and says so. An alarm that need not be exact is on time even while the phone rests; the job beside it
 * outlives a restart of the phone, and sets the alarm again.
 */
internal object WatchRemind {
    private const val JOB = 745; private val turn = Mutex()
    private fun alarm(context: Context) = PendingIntent.getBroadcast(context, JOB, Intent(context, WatchRemindAlarm::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    fun plan(context: Context, now: Long = System.currentTimeMillis()) { val all = WatchReminders.get(context); all.tidy(now); val jobs = context.getSystemService(JobScheduler::class.java) ?: return; val alarms = context.getSystemService(AlarmManager::class.java)
        val next = all.all.mapNotNull { it.looks() }.minOrNull(); if (next == null) { jobs.cancel(JOB); alarms?.cancel(alarm(context)); return }
        val wait = (next - now).coerceAtLeast(SOONEST_MS)
        jobs.schedule(JobInfo.Builder(JOB, ComponentName(context, WatchRemindJob::class.java)).setMinimumLatency(wait).setOverrideDeadline(wait + LATEST_MS).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build())
        alarms?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, now + wait, alarm(context)) }

    /** Asks about those whose time it is. One after another, and never two of these at once, or a start would be told twice. */
    suspend fun look(context: Context) = turn.withLock { val container = AppContainer.get(context); container.stateReady.await(); val owner = WatchAccounts.get(context).provider.storageScopeKey(); val all = WatchReminders.get(context); var told = 0
        for (one in all.all.filter { (it.looks() ?: Long.MAX_VALUE) <= System.currentTimeMillis() + SOONEST_MS }) {
            // What another account wanted to hear is not said to this one.
            if (one.owner != owner) { val now = System.currentTimeMillis(); all.looked(one, one.copy(seen = now, told = now >= one.startsAt - EARLY_MS)); continue }
            val (say, after) = one.after(WatchExtras.shared.startOf(one.id), System.currentTimeMillis())
            // Written down first: rather one missed than one twice.
            all.looked(one, after); if (say != null && WatchNews.allowed(context)) { post(context, after ?: one, say); told++ } }
        if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "reminders=${all.all.size} told=$told") }

    private suspend fun post(context: Context, one: StartReminder, say: Say) { val manager = context.getSystemService(NotificationManager::class.java) ?: return; WatchNews.announce(manager)
        val open = PendingIntent.getActivity(context, JOB, Intent(WatchNews.OPEN, Uri.parse("https://www.youtube.com/watch?v=${one.id}")).setClass(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val said = remindWords(say, one); val still = WatchNews.drawn(context, "https://i.ytimg.com/vi/${one.id}/hqdefault.jpg", 480)
        manager.notify(one.id, JOB, Notification.Builder(context, WatchNews.CHANNEL).setSmallIcon(R.drawable.ic_launcher_monochrome).setContentTitle(one.title).setContentText(said).setSubText(one.channel.ifBlank { null }).setLargeIcon(still).setContentIntent(open).setAutoCancel(true).setShowWhen(true).setCategory(Notification.CATEGORY_REMINDER).build()) }
    private val SOONEST_MS = TimeUnit.SECONDS.toMillis(5); private val LATEST_MS = TimeUnit.MINUTES.toMillis(5)
}
internal fun remindWords(say: Say, one: StartReminder): String = when (say) { Say.Soon -> string(if (one.premiere) R.string.watch_remind_premieres_x else R.string.watch_remind_begins_x, momentWords(one.startsAt)); Say.Live -> string(R.string.watch_remind_live); Say.There -> string(R.string.watch_remind_there); Say.Gone -> string(R.string.watch_remind_gone) }

internal class WatchRemindJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO); private var work: Job? = null
    override fun onStartJob(params: JobParameters): Boolean { work = scope.launch { looked(this@WatchRemindJob, LONGEST); jobFinished(params, false)
            // Only now: a job that is planned while it runs is stopped.
            WatchRemind.plan(this@WatchRemindJob) }
        return true }
    override fun onStopJob(params: JobParameters): Boolean { work?.cancel(); return true }
    private companion object { const val LONGEST = 60_000L }
}
internal class WatchRemindAlarm : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { val wait = goAsync(); val app = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { try { looked(app, LONGEST); WatchRemind.plan(app) } finally { wait.finish() } } }
    /** The phone gives an alarm ten seconds. */
    private companion object { const val LONGEST = 8_000L }
}
private suspend fun looked(context: Context, longest: Long) { try { withTimeoutOrNull(longest) { WatchRemind.look(context) } } catch (e: CancellationException) { throw e } catch (_: Exception) { } }

// ---- the button

/** Turns the reminder for [video] on or off, here and, for who is signed in, at YouTube. In private mode YouTube hears nothing of it. */
internal fun WatchModel.remind(context: Context, video: WatchVideo, on: Boolean) = inBackground { val all = WatchReminders.get(context)
    suspend fun tell(command: SiteCommand?) { if (command != null && signedIn && watchActs && !choices.on(WatchSwitch.Private)) acts.tellSite(command).let { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "reminder at YouTube on=$on done=${it.isSuccess}") } }
    if (!on) { all.remove(owner, video.id); reminded[video.id] = false; WatchRemind.plan(context); notice(string(R.string.watch_remind_off)); tell(video.reminder?.remove); return@inBackground }
    val starts = if (video.startsAt > 0) Starts.At(video.startsAt) else extras.startOf(video.id)
    if (starts !is Starts.At || starts.ms in 1..System.currentTimeMillis()) { notice(string(if (starts == Starts.Unknown || starts == Starts.Gone) R.string.watch_remind_unknown else R.string.watch_remind_begun)); return@inBackground }
    // Without a time it is looked for again and again until there is one.
    val now = System.currentTimeMillis(); all.set(StartReminder(video.id, video.title, video.channel, owner, starts.ms.takeIf { it > 0 } ?: (now + EARLY_MS + AGAIN_MS), now, video.premiere)); reminded[video.id] = true
    WatchRemind.plan(context); notice(if (starts.ms > 0) string(R.string.watch_remind_set_x, momentWords(starts.ms)) else string(R.string.watch_remind_set)); tell(video.reminder?.add) }
/** Whether a reminder is set for it, by Riff or at YouTube. */
internal fun WatchModel.reminds(context: Context, video: WatchVideo): Boolean = WatchReminders.get(context).of(owner, video.id) != null || (reminded[video.id] ?: (video.reminder?.set == true))

/** The button for a video that has not begun, drawn by [draw] where it stands. Where the phone lets Riff tell nothing, that is asked about first. */
@Composable internal fun WatchRemindAction(video: WatchVideo, model: WatchModel, onDone: () -> Unit = {}, draw: @Composable (ImageVector, String, String, () -> Unit) -> Unit) { val context = LocalContext.current; val on = model.reminds(context, video)
    draw(if (on) WatchSigns.BellRing else WatchSigns.Bell, string(if (on) R.string.watch_remind_is_set else R.string.watch_remind), "watch_remind:${video.id}") { onDone(); if (on || WatchNews.allowed(context)) model.remind(context, video, !on) else model.reminding = video } }
/** Who sets a reminder from a card, which knows only its video. */
internal val LocalReminds = staticCompositionLocalOf<WatchModel?> { null }
/** The same button on the card of a video that has not begun. */
@Composable internal fun RemindPill(video: WatchVideo) { val model = LocalReminds.current ?: return; if (ownServer(video.id)) return
    WatchRemindAction(video, model) { icon, words, tag, onClick -> Box(Modifier.heightIn(min = WatchLook.touch).clip(CircleShape).clickable(role = Role.Button) { uiHaptic(); onClick() }.testTag("$tag:card"), contentAlignment = Alignment.CenterStart) {
        Row(Modifier.heightIn(min = WatchLook.chip).clip(CircleShape).background(WatchLook.pill).padding(horizontal = WatchLook.chipEdge), Arrangement.spacedBy(WatchLook.headingTop), Alignment.CenterVertically) { Icon(icon, null, tint = White, modifier = Modifier.size(WatchLook.card)); Text(words, color = White, style = WatchLook.button, maxLines = 1) } } } }

/** Asks the phone for leave to tell; it is asked only once someone wants to be reminded. */
@Composable internal fun WatchRemindSheet(video: WatchVideo, model: WatchModel, onClose: () -> Unit) { val context = LocalContext.current; var may by remember { mutableStateOf(mayAsk(context)) }; var done by remember { mutableStateOf(false) }
    // The phone's answer and the way back from its question both come here; it is set once.
    fun set() { if (done) return; done = true; onClose(); model.remind(context, video, true) }
    LifecycleResumeEffect(Unit) { may = mayAsk(context); if (WatchNews.allowed(context)) set(); onPauseOrDispose { } }
    val asks = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { yes -> phoneAsked(context); may = mayAsk(context); if (yes && WatchNews.allowed(context)) set() }
    WatchWideSheet("watch_remind_sheet", onClose) { _ ->
        Text(string(R.string.watch_remind), color = White, style = WatchLook.heading, modifier = Modifier.padding(horizontal = WatchLook.edge).semantics { heading() })
        Text(string(if (may) R.string.watch_remind_help else R.string.watch_bell_off_help), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(top = WatchLook.badgePadH, bottom = WatchLook.gap))
        if (may) BellRow(WatchSigns.BellRing, string(R.string.watch_remind_allow), "watch_remind_allow") { asks.launch(Manifest.permission.POST_NOTIFICATIONS) } else BellRow(WatchSigns.BellOff, string(R.string.watch_bell_disabled), "watch_remind_settings", WatchSigns.Right) { phoneSettings(context) } } }
