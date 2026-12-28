package com.musicglass.personal.watch

import android.content.SharedPreferences
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.musicglass.personal.GUEST_SCOPE_KEY
import com.musicglass.personal.ProviderSessionManager
import com.musicglass.personal.R
import com.musicglass.personal.UNVERIFIED_SCOPE_KEY
import com.musicglass.personal.cookieIdentityDigest
import com.musicglass.personal.sha256Hex
import com.musicglass.personal.string
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The account's history as it comes, page after page, or what a search in it found. [load] is given null for the first page. */
@Stable internal class PastFeed(private val scope: CoroutineScope, private val load: suspend (String?) -> Result<PastPage>) {
    var page by mutableStateOf<PastPage?>(null); private set
    var loading by mutableStateOf(false); private set
    var failure by mutableStateOf<Throwable?>(null); private set
    /** When its first page came, on the clock of the wall. */
    var since = 0L; private set
    private var turn = 0; private var pages = 0
    /** Taken out by the user, by id: false while YouTube is being told, true once it has said yes. */
    private val gone = mutableStateMapOf<String, Boolean>()
    val days: List<PastDay> by derivedStateOf { val all = page?.days.orEmpty(); if (gone.isEmpty()) all else all.map { day -> day.copy(entries = day.entries.filter { it.id !in gone }) }.filter { it.entries.isNotEmpty() } }

    fun start(again: Boolean = false) { if (again || (page == null && !loading)) ask(null) }
    /** On opening: what is a few minutes old is asked for anew, but not while more than its beginning is there, or the place in the list were lost. */
    fun fresh(now: Long = System.currentTimeMillis()) { if (page == null) start() else if (!loading && now - since > if (pages > 1) OLD_MS else STALE_MS) ask(null) }
    /** As [fresh], for a page that shows only the newest of it (the row on You): what lies deeper is not being looked at, so more of it having been read holds nothing (owner, 28 December 2026: the row did not update). */
    fun newest(now: Long = System.currentTimeMillis()) { if (page == null) start() else if (!loading && now - since > STALE_MS) ask(null) }
    fun more() { val next = page?.next ?: return; if (!loading && failure == null) ask(next) }
    fun retry() { val next = page?.next; failure = null; if (page == null || next == null) ask(null) else ask(next) }
    private fun ask(token: String?) { val mine = ++turn; loading = true; failure = null
        scope.launch { val answer = load(token); if (mine != turn) return@launch
            answer.onSuccess { came -> if (token == null) { page = came; pages = 1; since = System.currentTimeMillis(); gone.keys.toList().forEach { id -> if (gone[id] == true) gone.remove(id) } } else { page = page?.then(came) ?: came; pages++ } }.onFailure { failure = it }
            loading = false } }

    /** What makes YouTube forget the video [id], wherever it stands in the days that are there; null when it is in none of them. */
    fun forgets(id: String): List<String>? = page?.days.orEmpty().flatMap { it.entries }.filter { it.id == id }.takeIf { it.isNotEmpty() }?.mapNotNull { it.forget }?.distinct()
    fun hide(id: String) { gone[id] = false }
    fun hidden(id: String, really: Boolean) { if (really) gone[id] = true else gone.remove(id) }

    /** True while something is being changed at YouTube; a second tap does nothing then. */
    var acting by mutableStateOf(false); private set
    fun act(what: suspend () -> Unit) { if (acting) return; acting = true; scope.launch { try { what() } finally { acting = false } } }
    /** As [act], but each waits for none: entries are taken out one after the other. */
    fun tell(what: suspend () -> Unit) { scope.launch { what() } }
    private companion object { const val STALE_MS = 60_000L; const val OLD_MS = 30 * 60_000L }
}

/**
 * Takes a video out of the history: here at once, and at YouTube when it is in the account's list there. It is said to be
 * gone only once that is so; when YouTube says no, it is back in the list. What was watched just now stands at YouTube before
 * the list that shows knows of it, so then its newest is read once more.
 */
internal fun WatchModel.forgetWatched(video: WatchVideo) {
    val lists = listOfNotNull(past, sought); val known = if (signedIn) lists.mapNotNull { it.forgets(video.id) } else emptyList(); val here = known.flatten().distinct().take(MOST_TOKENS)
    change { forget(owner, video.id) }
    if (!signedIn) { notice(string(R.string.watch_forgotten)); return }
    if (!watchActs) { notice(string(R.string.watch_past_here_only)); return }
    if (known.isNotEmpty() && here.isEmpty()) { notice(string(R.string.watch_past_stays)); return }
    lists.forEach { it.hide(video.id) }
    past.tell { val tokens = here.ifEmpty { val newest = catalog.history().getOrNull(); val there = newest?.days.orEmpty().flatMap { it.entries }.filter { it.id == video.id }
            if (newest == null || there.any { it.forget == null }) { lists.forEach { it.hidden(video.id, really = false) }; notice(string(R.string.watch_past_here_only)); return@tell }
            there.mapNotNull { it.forget }.distinct().take(MOST_TOKENS) }
        val no = tokens.firstNotNullOfOrNull { token -> acts.past(token).exceptionOrNull() }; lists.forEach { it.hidden(video.id, really = no == null) }; notice(no?.message ?: string(R.string.watch_forgotten)) }
}
/** The same video may stand on several days, each with a token of its own. */
private const val MOST_TOKENS = 5

// ---- Whose history it is

private const val WHO = "unverified_who"; private const val SINCE = "unverified_since"
/** Marks the sign-in itself, for as long as it is not known whose account it is. Nothing can be read from it. */
internal fun signInMark(session: ProviderSessionManager): String? = session.innerTube.sessionSnapshot().let { account -> cookieIdentityDigest(account.cookie)?.let { sha256Hex("$it:${account.authUser}") } }
/**
 * What is watched before the account is known is written under a key that names nobody. Once it is known, those lines are moved
 * to it, but only when the sign-in is the very same one ([who]) and only what was written under it; everything else stays where
 * it is, so that nothing of one account ever shows with another. How many were moved.
 */
internal fun WatchStore.settleOwner(prefs: SharedPreferences, owner: String, who: String?, now: Long): Int {
    if (who == null || owner == GUEST_SCOPE_KEY) return 0
    if (owner == UNVERIFIED_SCOPE_KEY) { if (prefs.getString(WHO, null) != who) prefs.edit().putString(WHO, who).putLong(SINCE, now).apply(); return 0 }
    if (prefs.getString(WHO, null) != who) return 0
    return move(UNVERIFIED_SCOPE_KEY, owner, prefs.getLong(SINCE, now)).also { prefs.edit().remove(WHO).remove(SINCE).apply() }
}
/** The kind of key the history is kept under, for the log: never the key itself. */
internal fun ownerKind(owner: String) = when (owner) { GUEST_SCOPE_KEY -> "guest"; UNVERIFIED_SCOPE_KEY -> "unverified"; else -> "account" }
