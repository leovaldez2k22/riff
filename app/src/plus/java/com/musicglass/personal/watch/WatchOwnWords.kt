package com.musicglass.personal.watch

import android.content.Context
import com.musicglass.personal.ProviderSessionManager
import com.musicglass.personal.SavedAccounts
import com.musicglass.personal.UNVERIFIED_SCOPE_KEY

/*
 * What was searched for in Watch on this phone, the searches that were taken out of the list, and the pictures beside them. Each
 * account has its own, and so has whoever is signed out: until test build 14 there was one list for all of them, so the searches
 * of one account stood with the other's. [whose] in every call here is a name from [ownWords].
 */
private const val RECENT_WORDS = 12
private const val GONE_WORDS = 100
private const val SEARCHES = "searches"; private const val GONE = "searches_gone"; private const val PICTURES = "searches_pictures"
private val KINDS = listOf(SEARCHES, GONE, PICTURES)
private fun lines(context: Context, key: String) = prefs(context).getString(key, null).orEmpty().split('\n').filter { it.isNotEmpty() }

/** The name the searches of [owner] are kept under. An account that is not known yet is told from others by its sign-in, [mark]. */
internal fun ownWords(owner: String, mark: String?): String = if (owner == UNVERIFIED_SCOPE_KEY) "$owner.${mark.orEmpty()}" else owner

internal fun recentWords(context: Context, whose: String): List<String> = tidyWords(lines(context, "$SEARCHES:$whose"))
/** [words] as they are kept and shown: each once, whatever its capitals, and the last [RECENT_WORDS] of them. */
internal fun tidyWords(words: List<String>): List<String> = words.map { it.replace('\n', ' ').trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(RECENT_WORDS)
internal fun keepWords(context: Context, whose: String, words: List<String>) = prefs(context).edit().putString("$SEARCHES:$whose", tidyWords(words).joinToString("\n")).apply()
/** Searches the user took out of the list, so that YouTube does not bring them back before it has forgotten them as well. */
internal fun goneWords(context: Context, whose: String): List<String> = lines(context, "$GONE:$whose")
internal fun keepGone(context: Context, whose: String, words: List<String>) = prefs(context).edit().putString("$GONE:$whose", words.map { it.lowercase().replace('\n', ' ') }.distinct().take(GONE_WORDS).joinToString("\n")).apply()
/** Beside an earlier search stands the video that was opened from it last. */
internal fun wordPictures(context: Context, whose: String): Map<String, String> = lines(context, "$PICTURES:$whose").mapNotNull { line -> line.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
internal fun keepPicture(context: Context, whose: String, words: String, id: String, among: List<String>) = prefs(context).edit().putString("$PICTURES:$whose", (wordPictures(context, whose).filterKeys { it in among } + (words to id)).entries.joinToString("\n") { "${it.key}\t${it.value}" }).apply()

/** Whose searches show for [owner], once everything that was kept another way is where it belongs. */
internal fun settledWords(context: Context, owner: String, session: ProviderSessionManager): String {
    val mark = signInMark(session); val whose = ownWords(owner, mark); val kept = prefs(context)
    // Made before it was known whose account this is, under this very sign-in.
    val before = ownWords(UNVERIFIED_SCOPE_KEY, mark)
    if (session.signedIn && whose != before && KINDS.any { kept.contains("$it:$before") }) {
        keepWords(context, whose, recentWords(context, before) + recentWords(context, whose)); keepGone(context, whose, goneWords(context, before) + goneWords(context, whose))
        kept.edit().apply { KINDS.forEach { remove("$it:$before") } }.apply() }
    // The one list of all: it is somebody's only where there was never more than one to search. Otherwise nobody can say whose each search was.
    if (KINDS.any(kept::contains)) { val alone = SavedAccounts(context).all().size.let { if (session.signedIn) it <= 1 else it == 0 }
        kept.edit().apply { KINDS.forEach { kind -> kept.getString(kind, null)?.takeIf { alone && !kept.contains("$kind:$whose") }?.let { putString("$kind:$whose", it) }; remove(kind) } }.apply() }
    return whose
}
