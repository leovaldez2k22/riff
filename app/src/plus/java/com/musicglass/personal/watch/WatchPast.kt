package com.musicglass.personal.watch

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import com.musicglass.personal.BuildConfig
import com.musicglass.personal.ProviderSessionManager
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrl

/** YouTube's own site for phones. It knows a few things the large one leaves out, and it is signed in with the same cookies. */
internal val PHONE_SITE: YouTubeClient by lazy { YouTubeClient.MWEB.copy(clientVersion = "2.20261222.00.00", userAgent = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36") }
internal const val PHONE_HOST = "https://m.youtube.com"

/** What YouTube's page hands its own search field: [token] says whose earlier searches it may show, [index] which of the accounts in the browser. [page] is a channel that is not the account's first, [sync] whichever it speaks for. */
internal data class FieldKeys(val token: String?, val visitor: String?, val index: String?, val page: String?, val sync: String? = null)
/** The part of a page of YouTube's that is meant for its search field; null while [html] does not hold all of it yet. */
internal fun readFieldKeys(json: Json, html: CharSequence): FieldKeys? {
    val at = html.indexOf(FIELD_KEYS); if (at < 0) return null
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
 * page; without one it answers politely with nothing, which is why the list stayed empty. So a page is asked for that token,
 * once in ten minutes, and then the places YouTube's fields ask, one after the other until one of them answers. The first is
 * asked with the cookies alone, as a browser does; the others are signed.
 */
internal class WatchPast(private val session: ProviderSessionManager, private val clock: () -> Long = System::currentTimeMillis) {
    private enum class Way(val host: String, val phone: Boolean, val signs: Boolean) { Plain(SITE, false, false), Site(SITE, false, true), Field(SUGGESTS, false, true), Phone(PHONE_HOST, true, true) }
    /** [elsewhere]: YouTube's pages speak for another channel than the one signed in here, so none of its searches may be shown. */
    private class Kept(val revision: Int, val at: Long, val keys: FieldKeys?, val elsewhere: Boolean)
    /** As last read, so that the page has them at once when it is opened again. */
    @Volatile var last: List<AskedBefore> = emptyList(); private set
    @Volatile private var kept: Kept? = null
    /** When all of them had nothing: for a while only the first is asked then. */
    @Volatile private var nothing: Pair<Int, Long>? = null
    // The page is asked with cookies, so it may not send us on to somewhere else with them.
    private val pages by lazy { session.http.config { followRedirects = false } }

    private fun account() = if (session.signedIn) session.innerTube.sessionSnapshot().takeIf { !it.cookie.isNullOrBlank() && !it.sapisid.isNullOrBlank() } else null

    suspend fun read(): List<AskedBefore> { val account = account() ?: return emptyList()
        return session.providerResult { val revision = session.authRevision; val quiet = nothing?.let { it.first == revision && clock() - it.second < QUIET_MS } == true
            val old = kept?.takeIf { it.revision == revision && clock() - it.at < KEEPS_MS }; var keys = if (old != null) old.keys else fieldKeys(account, revision)
            if (kept?.let { it.revision == revision && it.elsewhere } == true) return@providerResult emptyList<AskedBefore>()
            suspend fun around(): List<AskedBefore> { for (way in Way.entries) { if (quiet && way != Way.entries.first { it.usable(keys) }) continue; if (!way.usable(keys)) continue
                val lines = quietly { ask(account, keys, way) }.orEmpty(); if (revision != session.authRevision) return emptyList(); if (lines.isNotEmpty()) return lines }; return emptyList() }
            var lines = around()
            // It had some before: then the token may have grown old, and is asked for anew.
            if (lines.isEmpty() && !quiet && old != null && last.isNotEmpty() && revision == session.authRevision) { keys = fieldKeys(account, revision); lines = around() }
            if (revision != session.authRevision) return@providerResult emptyList<AskedBefore>()
            if (lines.isEmpty()) nothing = revision to clock() else { nothing = null; last = lines }; lines
        }.getOrDefault(emptyList())
    }
    /** Without a token cookies alone bring nothing; and they may speak for the first channel of an account, so another one is asked for in signed ways only. */
    private fun Way.usable(keys: FieldKeys?) = signs || keys?.token != null && keys.page == null
    /** The channel its keys belong to, when that is not the account's first. */
    val page: String? get() = kept?.takeIf { it.revision == session.authRevision }?.keys?.page

    /** What makes YouTube forget [one]: the address its own field uses, or the one that came with the line. Null when neither is known. */
    fun forgetting(one: AskedBefore): String? { val token = kept?.takeIf { it.revision == session.authRevision }?.keys?.token ?: return one.forget
        return SITE.toHttpUrl().newBuilder().encodedPath("/complete/deleteitems").addQueryParameter("client", "youtube").addQueryParameter("delq", one.words).addQueryParameter("tok", token).build().toString() }
    fun forgot(words: String) { last = last.filterNot { it.words.equals(words, ignoreCase = true) } }

    /** Nothing is said when a place fails: the next one is asked, and Riff's own earlier searches are there anyway. */
    private suspend fun <T> quietly(ask: suspend () -> T?): T? = try { ask() } catch (e: CancellationException) { throw e } catch (e: Exception) { log("searches failed ${e.javaClass.simpleName}"); null }

    /** The keys of this account's own field, from the large site's page or else the phone's. Those of another account in the same cookies are never used. */
    private suspend fun fieldKeys(account: InnerTube.SessionSnapshot, revision: Int): FieldKeys? {
        var known: FieldKeys? = null; var strange = false
        for ((address, agent) in listOf("$SITE/account" to YouTubeClient.WEB.userAgent, "$PHONE_HOST/" to PHONE_SITE.userAgent)) { val found = quietly { fromPage(account, address, agent) } ?: continue; val other = found.elsewhere(account); if (other) strange = true; val fits = found.fits(account); log("searches keys fit=$fits channel=${if (other) "other" else if (found.sync == null && found.page == null) "unsaid" else "same"} token=${found.token != null}")
            if (fits) { if (found.token != null) { known = found; break }; if (known == null) known = found } }
        kept = Kept(revision, clock(), known, strange && known == null); return known
    }
    private fun FieldKeys.fits(account: InnerTube.SessionSnapshot): Boolean = (index == null || index == account.authUser) && !elsewhere(account)
    private fun FieldKeys.elsewhere(account: InnerTube.SessionSnapshot): Boolean { val mine = (account.delegatedSessionId ?: account.dataSyncId)?.substringBefore("||")?.takeIf { it.isNotBlank() }; return if (page != null) page != mine else sync != null && mine != null && sync != mine }

    private suspend fun fromPage(account: InnerTube.SessionSnapshot, address: String, agent: String): FieldKeys? {
        var at = address.toHttpUrl().newBuilder().apply { if (account.authUser != "0") addQueryParameter("authuser", account.authUser); account.delegatedSessionId?.takeIf { it.isNotBlank() }?.let { addQueryParameter("pageid", it) } }.build()
        repeat(MOST_HOPS + 1) { hop ->
            val (found, next) = pages.prepareGet(at.toString()) { header("User-Agent", agent); header("Accept-Language", account.locale.hl); header("Referer", SITE); header("Cookie", account.cookie) }.execute { answer ->
                val html = StringBuilder(); val part = ByteArray(PART); var found: FieldKeys? = null; val leads = answer.headers["Location"]?.takeIf { answer.status.value in 300..399 }
                // Its keys stand in the first part of the page, and near them whose they are; the rest is not waited for.
                if (answer.status.value == 200) { val body = answer.bodyAsChannel(); var until = 0; while ((found == null || found.sync == null && html.length < until) && html.length < PAGE_MOST) { val read = body.readAvailable(part, 0, part.size); if (read < 0) break; html.append(String(part, 0, read, Charsets.ISO_8859_1)); if (read > 0) { found = readFieldKeys(session.json, html); if (found != null && until == 0) until = html.length + WHOSE_WITHIN } }; if (found == null) found = looseKeys(session.json, html) }
                log("searches page=${at.host} hop=$hop status=${answer.status.value} read=${html.length} keys=${found != null} token=${found?.token != null} brand=${found?.page != null}")
                Pair(found, leads) }
            if (found != null || next == null) return found
            at = at.resolve(next)?.takeIf { it.isHttps && (it.host == "www.youtube.com" || it.host == "m.youtube.com") } ?: return null.also { log("searches page leads elsewhere") }
        }
        return null
    }

    private suspend fun ask(account: InnerTube.SessionSnapshot, known: FieldKeys?, way: Way): List<AskedBefore> {
        val name = if (way.phone) "youtube-reduced" else "youtube"
        val answer = session.http.get("${way.host}/complete/search") {
            if (way.signs) signed(account, if (way.phone) PHONE_SITE else YouTubeClient.WEB, known?.page) else { header("User-Agent", YouTubeClient.WEB.userAgent); header("Referer", SITE); header("Cookie", account.cookie) }
            parameter("client", name); parameter("gs_ri", name); parameter("ds", "yt"); parameter("hl", account.locale.hl); parameter("gl", account.locale.gl); known?.token?.let { parameter("tok", it) }
            if (way.signs || account.authUser != "0") parameter("authuser", known?.index ?: account.authUser); parameter("gs_id", "0"); parameter("cp", "0"); parameter("q", "") }
        val script = if (answer.status.value >= 400) "" else answer.bodyAsText(); val lines = readSearched(session.json, script)
        log("searches way=${way.name} status=${answer.status.value} token=${known?.token != null} ${searchedShape(session.json, script)} own=${lines.size} forgets=${lines.count { it.forget != null }}")
        return lines
    }
    private fun log(what: String) { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", what) }
    private companion object { const val PART = 32 * 1024; const val PAGE_MOST = 2_000_000; const val WHOSE_WITHIN = 256 * 1024; const val KEEPS_MS = 600_000L; const val QUIET_MS = 120_000L; const val MOST_HOPS = 2 }
}
/** How many lines an answer holds and of which kinds: numbers alone, never a word of what was searched. */
internal fun searchedShape(json: Json, script: String): String { val lines = suggested(json, script); fun JsonElement?.kind() = string?.takeIf { it.length < 6 && it.all(Char::isDigit) } ?: "?"
    return "lines=${lines.size} kinds=${lines.groupingBy { it.getOrNull(1).kind() }.eachCount()} signs=${lines.flatMap { it.getOrNull(2).list }.groupingBy { it.kind() }.eachCount()}" }
