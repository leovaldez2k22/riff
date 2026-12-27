package com.musicglass.personal

import android.os.SystemClock
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.content.OutgoingContent
import io.ktor.http.takeFrom
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import okhttp3.Call
import okhttp3.EventListener

/**
 * YouTube begins a SABR stream on one media server and, after its first part, may move it to another. When that one does
 * not answer, the second server that YouTube names is asked, and then the one the stream began on. That one may insist
 * on the move and only lead back; then nothing is left but a fresh address, and Riff gets it at once. Without this, every
 * part was asked for three times, ten seconds each, while the picture stood still (two videos on 27 December 2026).
 */
internal object SabrServers {
    /** Servers that did not answer while the first one did, and until when they are passed by. */
    private val silent = ConcurrentHashMap<String, Long>()
    /** Notes what happened, never which server it was. */
    @Volatile var says: (String) -> Unit = {}
    @Volatile internal var now: () -> Long = SystemClock::elapsedRealtime

    fun isSilent(host: String): Boolean = silent[host]?.let { if (now() < it) true else { silent.remove(host, it); false } } == true
    fun passBy(host: String) { silent[host] = now() + SILENT_FOR_MS }
    internal fun forget() = silent.clear()

    /** The connection every SABR stream is fetched over. */
    fun client(): HttpClient = HttpClient(OkHttp) { engine {
        sharePlaybackConnections()
        config { connectTimeout(HOME_CONNECTS_MS, TimeUnit.MILLISECONDS); readTimeout(READS_MS, TimeUnit.MILLISECONDS); eventListenerFactory { Falters() } }
    } }

    /** What [ask] fetches of one stream that begins at [home], over [client]. Throws [NoServerAnswers] when only a fresh address can help. */
    fun <T> stream(client: HttpClient, home: String, ask: (HttpClient) -> Flow<T>): Flow<T> = flow {
        val nowhere = AtomicBoolean(); val own = client.config { install(goesOn(Url(home), nowhere)) }
        try { emitAll(ask(own)) }
        catch (error: CancellationException) { throw error }
        catch (error: Exception) { throw if (nowhere.get()) NoServerAnswers() else error }
        finally { own.close() }
    }

    private fun goesOn(home: Url, nowhere: AtomicBoolean) = createClientPlugin("SabrServers") {
        var moved = false
        /** Servers this stream has given up on, and those of them that did not answer at all. */
        val left = ConcurrentHashMap.newKeySet<String>(); val mute = ConcurrentHashMap.newKeySet<String>()
        /** What was asked last, and who stood in for the silent server then. */
        var question: ByteArray? = null; var stoodIn: String? = null
        on(Send) { request ->
            if (request.url.host == home.host) return@on proceed(request)
            if (nowhere.get()) throw NoServerAnswers()
            if (!moved) { moved = true; says("sabr_server_moved") }
            val asked = (request.body as? OutgoingContent.ByteArrayContent)?.bytes()
            // The same question once more: whoever stood in had no media and only led back to the silent one.
            stoodIn?.let { if (asked != null && asked.contentEquals(question)) { left += it; says("sabr_server_leads_back") } }
            question = asked; stoodIn = null; var last: IOException? = null
            val to = request.url.build(); val number = to.parameters["rn"]; val before = isSilent(to.host)
            for ((n, way) in listOfNotNull(to, second(to), second(home), home).distinctBy { it.host }.withIndex()) {
                val host = way.host; if (host in left || way != home && isSilent(host)) continue
                if (n > 0) request.leadTo(way, number)
                request.timeout { connectTimeoutMillis = if (n == 0) MOVED_CONNECTS_MS else if (way == home) HOME_CONNECTS_MS else SECOND_CONNECTS_MS }
                // YouTube's own player counts its fallbacks too; without that a server only leads back.
                if (n > 0) request.url.parameters["fallback_count"] = "1"
                try { val call = proceed(request); mute.forEach(::passBy); if (n > 0) { stoodIn = host; says("sabr_server_changed attempt=$n") }; return@on call }
                catch (error: CancellationException) { throw error }
                catch (error: IOException) { last = error; left += host; mute += host; says("sabr_server_silent attempt=$n failure=${error::class.simpleName}") }
            }
            // The first server is silent as well: it is the connection, which may be back in a moment, and nobody is to blame.
            if (home.host in mute) { left -= mute; mute.clear(); throw last ?: NoServerAnswers() }
            // All of them lead back, so only the silent one will do. It gets one more, longer chance before a fresh address,
            // and the longest when a fresh address has just led here again: it is worth waiting for then.
            request.leadTo(to, number); request.timeout { connectTimeoutMillis = if (before) WAITS_MS else HOME_CONNECTS_MS }
            try { val call = proceed(request); left -= to.host; mute -= to.host; silent.remove(to.host); says("sabr_server_back"); return@on call }
            catch (error: CancellationException) { throw error }
            catch (error: IOException) { says("sabr_server_silent attempt=4 failure=${error::class.simpleName}") }
            nowhere.set(true); throw NoServerAnswers()
        }
    }
    /** The same question, asked at [way]; the [number] the library gives each request stays. */
    private fun HttpRequestBuilder.leadTo(way: Url, number: String?) { url.parameters.clear(); url.takeFrom(way); if (number != null) url.parameters["rn"] = number }

    /** The second server that YouTube names in [url] for when the first does not answer: `mn` lists the places, `fvip` is its number there. */
    internal fun second(url: Url): Url? {
        val (name, place) = SERVER.matchEntire(url.host)?.destructured ?: return null
        val next = url.parameters["mn"]?.split(',')?.firstOrNull { it != place && PLACE.matches(it) } ?: return null
        val number = url.parameters["fvip"]?.toIntOrNull()?.takeIf { it in 1..99 } ?: return null
        return URLBuilder(url).apply { host = "$name$number---$next.googlevideo.com" }.build()
    }
    private val SERVER = Regex("(rr?)[0-9]+---(sn-[a-z0-9-]+)\\.googlevideo\\.com"); private val PLACE = Regex("sn-[a-z0-9-]+")

    /** A server that goes quiet in the middle of an answer is passed by too; the first one of a stream never is. */
    private class Falters : EventListener() {
        override fun responseFailed(call: Call, ioe: IOException) { if (ioe is SocketTimeoutException) passBy(call.request().url.host) }
    }

    /** Long enough for a second knock, which comes after a second. */
    private const val MOVED_CONNECTS_MS = 2_500L
    private const val SECOND_CONNECTS_MS = 1_500L
    private const val HOME_CONNECTS_MS = 5_000L
    private const val WAITS_MS = 10_000L
    private const val READS_MS = 6_000L
    internal const val SILENT_FOR_MS = 10 * 60_000L
}

/** Every server YouTube has for this address was tried: asking again is of no use, a fresh address may be. */
internal class NoServerAnswers : SabrPlaybackFailure("No media server answers", null)
