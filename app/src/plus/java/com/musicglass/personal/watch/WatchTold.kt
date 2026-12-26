package com.musicglass.personal.watch

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.MediaItem
import com.musicglass.personal.BuildConfig
import com.musicglass.personal.ProviderSessionManager
import com.musicglass.personal.STREAM_QUALITY_PREFS
import com.musicglass.personal.historyEnabled
import com.musicglass.personal.isWatch
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.mediaIdOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** A stretch of a video that was really seen, in milliseconds of the video. */
internal data class SeenPart(val fromMs: Long, val toMs: Long) { val longMs: Long get() = toMs - fromMs }

/** Follows where a video is, and keeps apart what was seen from what was jumped over. */
internal class SeenParts {
    private var began = false; private var from = -1L; private var last = 0L; private var at = 0L; private var pace = 1f
    private val done = mutableListOf<SeenPart>()
    /** How much of it was seen altogether. */
    var seenMs = 0L; private set

    /** It is at [placeMs] at the time [now], and goes on [speed] times as fast as usual. */
    fun goes(placeMs: Long, now: Long, speed: Float = 1f) {
        val fast = maxOf(speed, pace, SLOWEST); pace = speed
        if (from < 0) { from = if (!began && placeMs <= FIRST_MS) 0L else placeMs; if (!began) seenMs += placeMs - from; began = true; last = placeMs; at = now; return }
        val step = placeMs - last
        if (step >= -SLACK_BACK_MS && step <= (now - at) * fast + SLACK_MS) { if (step > 0) { last = placeMs; seenMs += step } }
        else { close(); from = placeMs; last = placeMs }
        at = now
    }
    private fun close() { if (from >= 0 && last > from) done += SeenPart(from, last) }
    /** What was seen since the last time this was asked, without what is too short to tell. The part that goes on begins anew here. */
    fun take(leastMs: Long = LEAST_MS): List<SeenPart> { val open = from >= 0 && last - from >= leastMs; if (open) { close(); from = last }; return done.filter { it.longMs >= leastMs }.also { done.clear() } }
    /** Nothing of it is to be known: what comes after begins anew, where it is then. */
    fun drop() { began = true; from = -1L; seenMs = 0L; done.clear() }
    private companion object { const val FIRST_MS = 5_500L; const val SLACK_MS = 1_500L; const val SLACK_BACK_MS = 400L; const val LEAST_MS = 1_000L; const val SLOWEST = .25f }
}

/**
 * Tells YouTube what is watched, for the history of the account: that a video began, then every so often which parts of it
 * were seen, and once more when it is left. It lives as long as the app does and is told where the player is from two sides,
 * by Watch every second and by the player's own service every few, so that it goes on in the background, in the small window
 * and until the player ends. All of it is called on the main thread.
 */
internal class WatchTold(private val acts: WatchActs, private val scope: CoroutineScope, private val stamp: () -> Int, private val silent: suspend (String) -> Boolean = { false }, private val revision: () -> Int = { 0 }) {
    private class Showing(val id: String, val revision: Int) { val parts = SeenParts(); var ticket: SeenTicket? = null; var asking = false; var tries = 0; var again = 0L; var sent = 0L; var times = 0; var place = 0L; var length = 0L; var over = false; var mute = false; var short = false }
    private var one: Showing? = null; private var left: Pair<String, Long>? = null; private var said: String? = null
    // One after the other, so that YouTube hears of the beginning first and of the end last.
    private val gate = Mutex()

    /** [id] is null when nothing of YouTube's plays any more. [why]: a reason to tell nothing now, or null. */
    fun tick(id: String?, placeMs: Long, lengthMs: Long, playing: Boolean, speed: Float, now: Long, short: Boolean = false, why: String? = null) {
        if (why != said) { said = why; if (why != null) log("not told: $why") }
        // The two sides do not learn of another video in the same moment: the one that was just left does not begin again at once.
        if (id != null && one?.id != id && left?.let { it.first == id && now - it.second < FLAPS_MS } == true) return
        // What was seen under another sign-in is told to nobody: not to the account that came after it.
        val signIn = revision(); one?.takeIf { it.id != id || it.revision != signIn }?.let { gone -> if (gone.revision == signIn) leave(gone, now); left = gone.id to now; one = null }
        if (id == null || lengthMs <= 0) return
        val it = one ?: Showing(id, signIn).also { new -> one = new }
        if (why != null) { it.parts.drop(); return }
        it.place = placeMs; it.length = lengthMs; if (short) it.short = true
        it.parts.goes(placeMs, now, speed)
        if (it.mute) return
        if (it.ticket == null) { if (it.due() && now >= it.again) ask(it, now); return }
        val waited = now - it.sent; if (waited >= (if (it.times < SOON_TIMES) SOON_MS else EVERY_MS) || !playing && waited >= PAUSED_MS) tell(it, now, last = false)
    }
    private fun Showing.due() = !asking && !mute && tries < MOST_TRIES && parts.seenMs >= if (short) SHORT_BEGUN_MS else WATCH_BEGUN_MS
    private fun leave(it: Showing, now: Long) { it.over = true; if (it.ticket != null) tell(it, now, last = true) else if (it.due()) ask(it, now) }

    /** Where YouTube wants to hear of it is only read, so that may be asked again; what is told it is told once. */
    private fun ask(it: Showing, now: Long) { it.asking = true; it.tries++; it.again = now + AGAIN_MS * it.tries
        scope.launch { gate.withLock {
            if (it.revision != revision()) { it.mute = true; it.asking = false; log("not told: another sign-in"); return@launch }
            if (silent(it.id)) { it.mute = true; it.asking = false; log("not told: a download, and those do not count"); return@launch }
            val got = acts.ticket(it.id, stamp()); log("history ticket try=${it.tries} got=${got.isSuccess} went=${got.getOrNull()?.went != null}")
            // It may have become private, or been paused, while YouTube was asked.
            val ticket = got.getOrNull()?.takeIf { _ -> said == null }; if (ticket != null) { log("history began told=${acts.begun(ticket, it.place).isSuccess}"); it.ticket = ticket; it.sent = now; refused = 0 } else if (got.isFailure && it.tries >= MOST_TRIES) refused++
            it.asking = false }
            if (it.over && it.ticket != null) tell(it, now, last = true) } }
    private fun tell(it: Showing, now: Long, last: Boolean) { val ticket = it.ticket ?: return; val parts = it.parts.take(); it.sent = now; it.times++; if (parts.isEmpty()) return; val length = it.length
        scope.launch { gate.withLock { val told = parts.takeLast(MOST_PARTS).let { all -> all.mapIndexed { i, part -> acts.went(ticket, part, length, last = last && i == all.lastIndex).isSuccess } }
            log("history parts=${told.size} told=${told.count { ok -> ok }} seconds=${parts.sumOf { part -> part.longMs } / 1000} last=$last") } } }
    private fun log(what: String) { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", what) }

    companion object {
        private const val FLAPS_MS = 3_000L; private const val SOON_TIMES = 3; private const val SOON_MS = 10_000L; private const val EVERY_MS = 40_000L; private const val PAUSED_MS = 5_000L
        private const val MOST_TRIES = 3; private const val AGAIN_MS = 15_000L; private const val MOST_PARTS = 6
        /** Videos in a row that YouTube would not take into the history, however often it was asked. */
        var refused by mutableIntStateOf(0); private set
        private var shared: Pair<ProviderSessionManager, WatchTold>? = null
        /** The one for [session], the account Watch uses, on its pages and in the player. */
        fun of(context: Context, session: ProviderSessionManager): WatchTold { val app = context.applicationContext
            return shared?.takeIf { it.first === session }?.second ?: WatchTold(WatchActs(session), CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
                { playerStamp(app.getSharedPreferences(STREAM_QUALITY_PREFS, Context.MODE_PRIVATE).getString("player_bootstrap", null), System.currentTimeMillis()) },
                { id -> !WatchChoices(app).on(WatchSwitch.KeepCounts) && withContext(Dispatchers.IO) { KeepStore.get(app).media(mediaIdOf(id)) != null } }, { session.authRevision }).also { shared = session to it } }
        /** From the player's service, every few seconds and once without an item when it ends. [lengthMs] is 0 for what is live. */
        fun ticked(context: Context, item: MediaItem?, placeMs: Long, lengthMs: Long, playing: Boolean, speed: Float) { val now = SystemClock.elapsedRealtime()
            val id = item?.takeIf { isWatch(it) }?.mediaId?.removePrefix("yt:")?.takeIf(::isVideoId)
            if (id == null) shared?.second?.tick(null, 0, 0, false, 1f, now) else { val session = WatchAccounts.get(context).provider.sessionManager; of(context, session).tick(id, placeMs, lengthMs, playing, speed, now, why = untold(context, session)) } }
        /** Why nothing is told to YouTube now, for the log; null when it is told. */
        fun untold(context: Context, session: ProviderSessionManager): String? = if (!watchActs) "off in this build" else if (!session.signedIn) "signed out" else if (!historyEnabled(context)) "listening history is off" else WatchChoices(context).let { if (it.on(WatchSwitch.Private)) "private" else if (it.on(WatchSwitch.PauseHistory)) "history is paused in Riff" else null }
    }
}

/**
 * The number of YouTube's player, without which its site tells nobody where to report a video. The player that plays the music
 * keeps it ([kept]); it is the day that player was made, so a day of late stands in for it.
 */
internal fun playerStamp(kept: String?, now: Long): Int = kept?.let { STAMP.find(it) }?.groupValues?.get(1)?.toIntOrNull()?.let { if (it >= 1_000_000) it / 1_000 else it }?.takeIf { it > 10_000 } ?: (now / 86_400_000L - 2).toInt()
private val STAMP = Regex("\"signatureTimestamp\"\\s*:\\s*\"?(\\d+)")
