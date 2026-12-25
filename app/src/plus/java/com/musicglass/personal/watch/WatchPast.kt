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

/** YouTube's own site for phones. It knows a few things the large one leaves out, and it is signed in with the same cookies. */
internal val PHONE_SITE: YouTubeClient by lazy { YouTubeClient.MWEB.copy(clientVersion = "2.20261222.00.00", userAgent = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36") }
internal const val PHONE_HOST = "https://m.youtube.com"

/** What YouTube's page hands its own search field: [token] says whose earlier searches it may show, [index] which of the accounts in the browser. */
internal data class FieldKeys(val token: String?, val visitor: String?, val index: String?, val page: String?)
/** The part of a page of YouTube's that is meant for its search field; null while [html] does not hold all of it yet. */
internal fun readFieldKeys(json: Json, html: CharSequence): FieldKeys? {
    val at = html.indexOf(FIELD_KEYS); if (at < 0) return null
    val from = html.indexOf("{", at); val to = if (from < 0) -1 else html.indexOf("}", from); if (to < 0) return null
    val keys = runCatching { json.parseToJsonElement(html.substring(from, to + 1)) }.getOrNull(); fun said(name: String) = keys[name].string?.takeIf { it.isNotBlank() }
    return FieldKeys(said("PSUGGEST_TOKEN"), said("VISITOR_DATA"), said("SESSION_INDEX"), PAGE_OF.find(html)?.groupValues?.get(1))
}
private const val FIELD_KEYS = "\"SBOX_SETTINGS\":"
private val PAGE_OF = Regex("\"DELEGATED_SESSION_ID\":\"(\\d+)\"")

/**
 * What the account searched for before, newest first. YouTube tells it only a search field that brings the token of its own
 * page; without one it answers politely with nothing, which is why the list stayed empty. So the page is asked once for that
 * token, and then both places YouTube's fields ask: the large site's, which also says how to forget a search, and the phone's.
 */
internal class WatchPast(private val session: ProviderSessionManager) {
    /** As last read, so that the page has them at once when it is opened again. */
    @Volatile var last: List<AskedBefore> = emptyList(); private set
    @Volatile private var keys: Pair<Int, FieldKeys>? = null
    // The page is asked with cookies, so it may not send us on to somewhere else with them.
    private val pages by lazy { session.http.config { followRedirects = false } }

    suspend fun read(): List<AskedBefore> {
        val account = if (session.signedIn) session.innerTube.sessionSnapshot().takeIf { !it.cookie.isNullOrBlank() && !it.sapisid.isNullOrBlank() } else null; if (account == null) return emptyList()
        return session.providerResult { val revision = session.authRevision
            val known = keys?.takeIf { it.first == revision }?.second ?: quietly { fieldKeys(account) }?.also { keys = revision to it }
            for (phone in listOf(false, true)) { val lines = quietly { ask(account, known, phone) }.orEmpty(); if (revision != session.authRevision) return@providerResult emptyList(); if (lines.isNotEmpty()) { last = lines; return@providerResult lines } }
            keys = null; emptyList()
        }.getOrDefault(emptyList())
    }
    /** Nothing is said when a place fails: the next one is asked, and Riff's own earlier searches are there anyway. */
    private suspend fun <T> quietly(ask: suspend () -> T?): T? = try { ask() } catch (e: CancellationException) { throw e } catch (e: Exception) { if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "searches failed ${e.javaClass.simpleName}"); null }

    private suspend fun fieldKeys(account: InnerTube.SessionSnapshot): FieldKeys? = pages.prepareGet("$PHONE_HOST/") {
        header("User-Agent", PHONE_SITE.userAgent); header("Accept-Language", account.locale.hl); header("Cookie", account.cookie)
    }.execute { answer -> val html = StringBuilder(); val part = ByteArray(PART); val body = answer.bodyAsChannel(); var found: FieldKeys? = null
        // Its keys stand in the first third of the page; the rest is not waited for.
        if (answer.status.value == 200) while (found == null && html.length < PAGE_MOST) { val read = body.readAvailable(part, 0, part.size); if (read < 0) break; html.append(String(part, 0, read, Charsets.ISO_8859_1)); if (read > 0) found = readFieldKeys(session.json, html) }
        if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "searches page=${answer.status.value} read=${html.length} keys=${found != null} token=${found?.token != null} brand=${found?.page != null}")
        found }

    private suspend fun ask(account: InnerTube.SessionSnapshot, known: FieldKeys?, phone: Boolean): List<AskedBefore> {
        val name = if (phone) "youtube-reduced" else "youtube"
        val answer = session.http.get((if (phone) PHONE_HOST else SUGGESTS) + "/complete/search") { signed(account, if (phone) PHONE_SITE else YouTubeClient.WEB, known?.page)
            parameter("client", name); parameter("gs_ri", name); parameter("ds", "yt"); parameter("hl", account.locale.hl); parameter("gl", account.locale.gl); known?.token?.let { parameter("tok", it) }; parameter("authuser", known?.index ?: account.authUser); parameter("gs_id", "0"); parameter("cp", "0"); parameter("q", "") }
        val script = if (answer.status.value >= 400) "" else answer.bodyAsText(); val lines = readSearched(session.json, script)
        if (BuildConfig.DEBUG) android.util.Log.i("RiffWatch", "searches from=$name status=${answer.status.value} ${searchedShape(session.json, script)} own=${lines.size} forgets=${lines.count { it.forget != null }}")
        return lines
    }
    private companion object { const val PART = 32 * 1024; const val PAGE_MOST = 2_000_000 }
}
/** How many lines an answer holds and of which kinds: numbers alone, never a word of what was searched. */
internal fun searchedShape(json: Json, script: String): String { val lines = suggested(json, script); fun JsonElement?.kind() = string?.takeIf { it.length < 6 && it.all(Char::isDigit) } ?: "?"
    return "lines=${lines.size} kinds=${lines.groupingBy { it.getOrNull(1).kind() }.eachCount()} signs=${lines.flatMap { it.getOrNull(2).list }.groupingBy { it.kind() }.eachCount()}" }
