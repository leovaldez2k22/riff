package com.musicglass.personal.watch

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import com.musicglass.personal.BuildConfig
import com.musicglass.personal.ProviderSessionManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrl

/** YouTube's own site for phones. It knows a few things the large one leaves out, and it is signed in with the same cookies. */
internal val PHONE_SITE: YouTubeClient by lazy { YouTubeClient.MWEB.copy(clientVersion = "2.20261222.00.00", userAgent = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36") }
internal const val PHONE_HOST = "https://m.youtube.com"

/** What YouTube's page hands its own search field: [token] says whose earlier searches it may show, [index] which of the accounts in the browser. [page] is a channel that is not the account's first, [sync] whichever it speaks for. [bare]: YouTube only named the right account
 * once it was not told whom it had last shown its pages to. */
internal data class FieldKeys(val token: String?, val visitor: String?, val index: String?, val page: String?, val sync: String? = null, val bare: Boolean = false)
/** The part of a page of YouTube's that is meant for its search field; null while [html] does not hold all of it yet. */
internal fun readFieldKeys(json: Json, html: CharSequence, after: Int = 0): FieldKeys? {
    val at = html.indexOf(FIELD_KEYS, after); if (at < 0) return null
    val from = html.indexOf("{", at); val to = if (from < 0) -1 else html.indexOf("}", from); if (to < 0) return null
    val keys = runCatching { json.parseToJsonElement(html.substring(from, to + 1)) }.getOrNull(); fun said(name: String) = keys[name].string?.takeIf { it.isNotBlank() }
    return FieldKeys(said("PSUGGEST_TOKEN"), said("VISITOR_DATA"), said("SESSION_INDEX"), PAGE_OF.find(html)?.groupValues?.get(1), SYNC_OF.find(html)?.groupValues?.get(1))
}
/** The same from a page that has them somewhere else, once all of it is there. */
private fun looseKeys(json: Json, html: CharSequence): FieldKeys? = TOKEN_OF.find(html)?.groupValues?.get(1)?.let { said -> runCatching { json.parseToJsonElement("\"$said\"") }.getOrNull().string }?.takeIf { it.isNotBlank() }?.let { FieldKeys(it, null, INDEX_OF.find(html)?.groupValues?.get(1), PAGE_OF.find(html)?.groupValues?.get(1), SYNC_OF.find(html)?.groupValues?.get(1)) }
private val TOKEN_OF = Regex("\"PSUGGEST_TOKEN\":\"([^\"]+)\""); private val INDEX_OF = Regex("\"SESSION_INDEX\":\"?(\\d+)")
private const val FIELD_KEYS = "\"SBOX_SETTINGS\":"
private val PAGE_OF = Regex("\"DELEGATED_SESSION_ID\":\"(\\d+)\""); private val SYNC_OF = Regex("\"DATASYNC_ID\":\"(\\d+)")

/**
 * What the account searched for before, newest first. YouTube tells it only a search field that brings the token of its own
 * page; without one it answers politely with nothing, which is why the list stayed empty. That token stands behind everything
 * else the page carries, some 800 KB into it, so the page takes its time and is read as seldom as can be: the token is kept on
 * the phone ([keep]) with the searches it brought, and asked for anew only once it brings nothing any more. Then the places
 * YouTube's fields ask are asked, one after the other until one of them answers. The first is asked with the cookies alone, as
 * a browser does; the others are signed.
 *
 * Several Google accounts may be signed in here at once, and YouTube then likes to answer for the one it saw last. So every
 * question names the account, and nothing is shown or even asked for before a page has said that it is this account's own.
 */
internal class WatchPast(private val session: ProviderSessionManager, private val keep: PastKeep? = null, private val clock: () -> Long = System::currentTimeMillis) {
    private enum class Way(val host: String, val phone: Boolean, val signs: Boolean) { Plain(SITE, false, false), Site(SITE, false, true), Field(SUGGESTS, false, true), Phone(PHONE_HOST, true, true) }
    /** How a page is asked for, until one is the account's own. [bare]: without YouTube's note of whom it saw last. [named]: the account is a channel beside its owner's first. The phone's page is the smaller one. */
    private enum class Look(val address: String, val phone: Boolean, val bare: Boolean = false, val named: Boolean = false) { Site("$SITE/account", false), Phone("$PHONE_HOST/", true), PhoneBare("$PHONE_HOST/", true, bare = true), SiteBare("$SITE/account", false, bare = true), PhoneNamed("$PHONE_HOST/", true, bare = true, named = true) }
    /** Without [keys] no page was this account's own, so nobody's searches may be shown. */
    private class Kept(val revision: Int, val at: Long, val keys: FieldKeys?)
    /** As last read, on this phone also from the time before; the search field shows them as they come. */
    var last: List<AskedBefore> by mutableStateOf(emptyList()); private set
    /** YouTube could not be brought to tell this account's searches; whoever looks at them should know that some are missing. */
    var missing by mutableStateOf(false); private set
    @Volatile private var kept: Kept? = null
    /** When all of them had nothing: for a while only the first is asked then. */
    @Volatile private var nothing: Pair<Int, Long>? = null
    @Volatile private var recalled = -1
    private val turn = Mutex()
    // The page is asked with cookies, so it may not send us on to somewhere else with them.
    private val pages by lazy { session.http.config { followRedirects = false } }

    private fun account() = if (session.signedIn) session.innerTube.sessionSnapshot().takeIf { !it.cookie.isNullOrBlank() && !it.sapisid.isNullOrBlank() } else null

    /** What the phone kept of this account's searches is there again, without asking anyone. */
    fun recall() { val revision = session.authRevision; if (recalled == revision) return; if (recalled >= 0) { last = emptyList(); missing = false }; recalled = revision; val store = keep ?: return; store.guards(session)
        val held = store.of(searchesMark(session)) ?: return; if (revision != session.authRevision) return
        if (kept?.revision != revision && held.keys != null) kept = Kept(revision, held.at, held.keys); if (last.isEmpty()) last = held.lines }
    private fun remember(revision: Int) { if (revision == session.authRevision && revision == recalled) keep?.keep(searchesMark(session), PastHeld(kept?.takeIf { it.revision == revision }?.keys, kept?.at ?: 0L, last)) }
    /** Nothing of it stays on the phone. YouTube still has its own, and tells them again the next time it is asked. */
    fun wipe() { last = emptyList(); keep?.wipe(searchesMark(session)) }

    /** [again]: the user asks, so nothing that went wrong a moment ago holds it up. */
    suspend fun asked(again: Boolean = false): List<AskedBefore> { val account = account() ?: return emptyList()
        return session.providerResult { turn.withLock { recall(); val revision = session.authRevision; if (again) { nothing = null; if (kept?.keys == null) kept = null }
            val quiet = nothing?.let { it.first == revision && clock() - it.second < QUIET_MS } == true
            val old = kept?.takeIf { it.revision == revision && (it.keys != null || clock() - it.at < KEEPS_MS) }; var keys = if (old != null) old.keys else fieldKeys(account, revision)
            var heard = false
            suspend fun around(): List<AskedBefore> { val with = keys ?: return emptyList(); val ways = Way.entries.filter { it.signs || with.page == null }
                for (way in if (quiet) ways.take(1) else ways) { val answer = quietly { ask(account, with, way) }; if (answer != null) heard = true; val lines = answer.orEmpty(); if (revision != session.authRevision) return emptyList(); if (lines.isNotEmpty()) { works = way; return lines } }; return emptyList() }
            var lines = around()
            // It had some before, or the token is from another day: then it may have grown old, and is asked for anew.
            if (lines.isEmpty() && heard && !quiet && old != null && (last.isNotEmpty() || clock() - old.at > DAY_MS) && revision == session.authRevision) { keys = fieldKeys(account, revision); heard = false; lines = around() }
            if (revision != session.authRevision) return@withLock emptyList<AskedBefore>()
            if (keys == null) log("searches none: no page is this account's")
            missing = lines.isEmpty() && !quiet && (keys == null || !heard) || missing && lines.isEmpty() && quiet
            // With a token that is new, nothing means nothing: they were deleted at YouTube.
            if (lines.isNotEmpty()) { nothing = null; last = withOlder(lines, last); remember(revision) } else if (keys != null) { nothing = revision to clock(); if (heard && !quiet && last.isNotEmpty()) { last = emptyList(); remember(revision) } }; lines
        } }.getOrDefault(emptyList())
    }
    /** The place that answered last. */
    @Volatile private var works: Way? = null
    /** Those of the account's earlier searches that go with [typed], also from long ago: without words YouTube tells only the latest few. One question, and nothing when it fails. */
    suspend fun matching(typed: String): List<AskedBefore> { val words = typed.trim().take(100); val account = account() ?: return emptyList(); val revision = session.authRevision; val with = kept?.takeIf { it.revision == revision }?.keys
        if (words.isEmpty() || with == null) return emptyList(); val way = works?.takeIf { it.signs || with.page == null } ?: if (with.page == null) Way.Plain else Way.Site
        return session.providerResult { quietly { ask(account, with, way, words) }.orEmpty() }.getOrDefault(emptyList()).takeIf { revision == session.authRevision }.orEmpty() }
    /** The channel its keys belong to, when that is not the account's first. */
    val page: String? get() = kept?.takeIf { it.revision == session.authRevision }?.keys?.page

    /** What makes YouTube forget [one]: the address its own field uses, or the one that came with the line. Null when neither is known. */
    fun forgetting(one: AskedBefore): String? { val token = kept?.takeIf { it.revision == session.authRevision }?.keys?.token ?: return one.forget
        return SITE.toHttpUrl().newBuilder().encodedPath("/complete/deleteitems").addQueryParameter("client", "youtube").addQueryParameter("delq", one.words).addQueryParameter("tok", token).build().toString() }
    fun forgot(words: String) { last = last.filterNot { it.words.equals(words, ignoreCase = true) }; remember(session.authRevision) }
    /** [words] were just looked for again: YouTube has them on top now, and so has this list, before it is asked the next time. */
    fun again(words: String) { val known = last.firstOrNull { it.words.equals(words, ignoreCase = true) } ?: return; last = listOf(known) + (last - known) }

    /** Nothing is said when a place fails: the next one is asked, and Riff's own earlier searches are there anyway. */
    private suspend fun <T> quietly(ask: suspend () -> T?): T? = try { ask() } catch (e: CancellationException) { throw e } catch (e: Exception) { log("searches failed ${e.javaClass.simpleName}"); null }

    /** The keys of this account's own field, from the first page that proves to be its own. Those of another account in the same cookies are never used, and nor are those of a page that does not say whose it is. */
    private suspend fun fieldKeys(account: InnerTube.SessionSnapshot, revision: Int): FieldKeys? {
        val known = Look.entries.firstNotNullOfOrNull { look -> val found = quietly { fromPage(account, look) }; val own = found?.isOf(account) == true
            if (found != null) log("searches look=${look.name} own=$own index=${found.index == null || found.index == account.authUser} channel=${if (own) "same" else if (found.sync == null && found.page == null) "unsaid" else "other"} token=${found.token != null}")
            found?.takeIf { own && it.token != null }?.copy(bare = look.bare) }
        if (revision == session.authRevision) kept = Kept(revision, clock(), known); return known
    }
    private fun InnerTube.SessionSnapshot.channel() = (delegatedSessionId ?: dataSyncId)?.substringBefore("||")?.takeIf { it.isNotBlank() }
    private fun FieldKeys.isOf(account: InnerTube.SessionSnapshot): Boolean = (index == null || index == account.authUser) && (page ?: sync).let { it != null && it == account.channel() }
    /** What YouTube notes in LOGIN_INFO is whom it showed its pages to last, which with several accounts is not always the one that is meant. */
    private fun InnerTube.SessionSnapshot.cookies(bare: Boolean) = if (!bare) cookie else cookie?.split(';')?.filterNot { it.trim().startsWith("LOGIN_INFO=") }?.joinToString(";")

    private suspend fun fromPage(account: InnerTube.SessionSnapshot, look: Look): FieldKeys? {
        val agent = if (look.phone) PHONE_SITE.userAgent else YouTubeClient.WEB.userAgent; val channel = account.delegatedSessionId?.takeIf { it.isNotBlank() } ?: account.channel().takeIf { look.named }
        // The first account is named as well: without a name YouTube answers for the one that was used last.
        var at = look.address.toHttpUrl().newBuilder().addQueryParameter("authuser", account.authUser.ifBlank { "0" }).apply { channel?.let { addQueryParameter("pageid", it) } }.build()
        repeat(MOST_HOPS + 1) { hop ->
            val (found, next) = pages.prepareGet(at.toString()) { header("User-Agent", agent); header("Accept-Language", account.locale.hl); header("Referer", SITE); header("X-Goog-AuthUser", account.authUser.ifBlank { "0" }); header("Cookie", account.cookies(look.bare)) }.execute { answer ->
                val html = StringBuilder(); val part = ByteArray(PART); var found: FieldKeys? = null; var looked = 0; val leads = answer.headers["Location"]?.takeIf { answer.status.value in 300..399 }
                // Its keys stand behind the page's settings, and whose they are just before them; the rest is not waited for. What was looked through is not looked through again.
                if (answer.status.value == 200) { val body = answer.bodyAsChannel(); var until = 0; while ((found == null || found.sync == null && html.length < until) && html.length < PAGE_MOST) { val read = body.readAvailable(part, 0, part.size); if (read < 0) break; html.append(String(part, 0, read, Charsets.ISO_8859_1)); if (read > 0) { found = readFieldKeys(session.json, html, looked); if (found != null && until == 0) until = html.length + WHOSE_WITHIN; if (found == null) looked = html.indexOf(FIELD_KEYS, looked).let { at -> if (at >= 0) at else (html.length - FIELD_KEYS.length).coerceAtLeast(0) } } }; if (found == null) found = looseKeys(session.json, html) }
                log("searches page=${at.host} hop=$hop status=${answer.status.value} read=${html.length} keys=${found != null} token=${found?.token != null} brand=${found?.page != null}")
                Pair(found, leads) }
            if (found != null || next == null) return found
            at = at.resolve(next)?.takeIf { it.isHttps && (it.host == "www.youtube.com" || it.host == "m.youtube.com") } ?: return null.also { log("searches page leads elsewhere") }
        }
        return null
    }

    /** Null when the place did not answer at all, which says nothing about the searches. */
    private suspend fun ask(account: InnerTube.SessionSnapshot, known: FieldKeys, way: Way, typed: String = ""): List<AskedBefore>? {
        val name = if (way.phone) "youtube-reduced" else "youtube"
        val answer = session.http.get("${way.host}/complete/search") {
            if (way.signs) signed(account.copy(cookie = account.cookies(known.bare)), if (way.phone) PHONE_SITE else YouTubeClient.WEB, known.page) else { header("User-Agent", YouTubeClient.WEB.userAgent); header("Referer", SITE); header("X-Goog-AuthUser", account.authUser.ifBlank { "0" }); header("Cookie", account.cookies(known.bare)) }
            parameter("client", name); parameter("gs_ri", name); parameter("ds", "yt"); parameter("hl", account.locale.hl); parameter("gl", account.locale.gl); parameter("tok", known.token)
            parameter("authuser", account.authUser.ifBlank { "0" }); parameter("gs_id", "0"); parameter("cp", typed.length.toString()); parameter("q", typed) }
        val script = if (answer.status.value >= 400) "" else answer.bodyAsText(); val lines = readSearched(session.json, script)
        log("searches way=${way.name} status=${answer.status.value} ${searchedShape(session.json, script)} own=${lines.size} forgets=${lines.count { it.forget != null }}")
        return if (answer.status.value >= 400) null else lines
    }
    private fun log(what: String) { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", what) }
    private companion object { const val PART = 32 * 1024; const val PAGE_MOST = 2_000_000; const val WHOSE_WITHIN = 256 * 1024; const val KEEPS_MS = 600_000L; const val DAY_MS = 86_400_000L; const val QUIET_MS = 120_000L; const val MOST_HOPS = 2 }
}
/**
 * [new] is as far back as YouTube tells, which is only the latest few. What [was] known from before that is still true, so it
 * stays behind them. A short answer is all there is, and one that has nothing in common with what was known begins anew.
 */
internal fun withOlder(new: List<AskedBefore>, was: List<AskedBefore>): List<AskedBefore> { if (new.size < TELLS) return new; val names = new.mapTo(HashSet()) { it.words.lowercase() }
    val at = was.indexOfLast { it.words.lowercase() in names }; return if (at < 0) new else (new + was.drop(at + 1)).take(REMEMBERS) }
private const val TELLS = 8; private const val REMEMBERS = 60
/** How many lines an answer holds and of which kinds: numbers alone, never a word of what was searched. */
internal fun searchedShape(json: Json, script: String): String { val lines = suggested(json, script); fun JsonElement?.kind() = string?.takeIf { it.length < 6 && it.all(Char::isDigit) } ?: "?"
    return "lines=${lines.size} kinds=${lines.groupingBy { it.getOrNull(1).kind() }.eachCount()} signs=${lines.flatMap { it.getOrNull(2).list }.groupingBy { it.kind() }.eachCount()}" }
