package com.musicglass.personal.watch

import com.musicglass.personal.ProviderSessionManager
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * YouTube tells which reply answers which only to a page that names the trials it takes part in, as its own site does; to
 * others all replies look alike, one level deep. The site gets that name, the same for everyone who asks at that time, with
 * its service worker, and so does Watch: once in a while, without any account. Without it replies still come, only flat.
 */
internal class ReplyTree(private val session: ProviderSessionManager, private val now: () -> Long = System::currentTimeMillis) {
    private val gate = Mutex(); @Volatile private var name: String? = null; private var asked = 0L

    /** YouTube turned a question down that named the trials: from now on they are left out. */
    @Volatile var off = false
    fun attach() { session.watchNext = { body, more -> if (off) body else edited(body, more) } }

    /** More of the comments waits for the name, for a moment; a video's page takes it when it is there already. */
    private suspend fun edited(body: String, more: Boolean): String {
        val fresh = name?.takeIf { now() - asked < KEPT_MS } ?: if (more) ask() else name
        return if (fresh == null) body else try { withTrials(body, fresh) } catch (_: IllegalArgumentException) { body }
    }

    private suspend fun ask(): String? = gate.withLock {
        if (name != null && now() - asked < KEPT_MS || name == null && asked > 0 && now() - asked < AGAIN_MS) return@withLock name
        asked = now()
        try { withTimeoutOrNull(WAITS_MS) { trialsIn(session.http.get(PLACE).bodyAsText()) }?.let { name = it } }
        catch (e: CancellationException) { throw e } catch (_: Exception) { /* Flat replies are better than none. */ }
        name
    }

    /** [body] with [trials] in its description of who asks. */
    private fun withTrials(body: String, trials: String): String {
        val root = session.json.parseToJsonElement(body) as? JsonObject ?: return body
        val context = root["context"] as? JsonObject ?: return body; val client = context["client"] as? JsonObject ?: return body
        val config = JsonObject((client["configInfo"] as? JsonObject).orEmpty() + ("appInstallData" to JsonPrimitive(trials)))
        return JsonObject(root + ("context" to JsonObject(context + ("client" to JsonObject(client + ("configInfo" to config)))))).toString()
    }

    private companion object {
        const val PLACE = "https://www.youtube.com/sw.js_data"
        const val KEPT_MS = 6 * 60 * 60_000L; const val AGAIN_MS = 60_000L; const val WAITS_MS = 4_000L
    }
}

private val LONG_WORDS = Regex("\"([A-Za-z0-9_%=+/-]{200,})\"")
/** The answer names several things in this form; the longest is the one with the trials. */
internal fun trialsIn(answer: String): String? = LONG_WORDS.findAll(answer).map { it.groupValues[1] }.maxByOrNull { it.length }?.let { if ('%' in it) java.net.URLDecoder.decode(it, "UTF-8") else it }
