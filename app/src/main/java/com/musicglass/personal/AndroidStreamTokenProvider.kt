package com.musicglass.personal

import kotlinx.coroutines.cancel
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import android.os.SystemClock
import com.metrolist.innertubex.bodyAsTextLimited
import com.metrolist.innertubex.extraction.PoTokenResult
import com.metrolist.innertubex.extraction.TokenProvider
import com.metrolist.innertubex.extraction.TokenProviderCapabilities
import com.metrolist.innertubex.extraction.potoken.parseAttestationChallengeData
import com.metrolist.innertubex.extraction.potoken.parseAttestationInterpreterUrl
import com.metrolist.innertubex.extraction.potoken.parseIntegrityTokenData
import com.metrolist.innertubex.extraction.potoken.parseWebPageAttestationContext
import com.metrolist.innertubex.extraction.potoken.requireTrustedAttestationInterpreterUrl
import com.metrolist.innertubex.extraction.potoken.stringToU8
import com.metrolist.innertubex.extraction.potoken.u8ToBase64
import com.metrolist.innertubex.extraction.strategy.PoTokenProviderKind
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.cancel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import android.content.Context

/** A browser that no song needed for this long goes; when memory is short, after [TOKEN_BROWSER_SPARE_MS]. */
internal const val TOKEN_BROWSER_IDLE_MS = 15 * 60_000L
internal const val TOKEN_BROWSER_SPARE_MS = 60_000L

/** Who an attestation was made for, the page that holds its minter, and how long it lasts. */
private class Attested(val visitor: String, val cookie: String?, val runtime: AndroidTokenRuntime) {
    var playerToken = ""
    var expiresAt = 0L
}

/**
 * Whether an attestation made with [old] is worth keeping beside a new one with [new]. A song asks as the account and a video
 * often as nobody, turn by turn; but of two accounts only the one in use now is kept.
 */
internal fun keptBeside(old: String?, new: String?): Boolean = old == null || new == null || old == new

/**
 * Owns the isolated Android attestation runtimes. The caller retains ownership of [httpClient].
 *
 * Two attestations are kept, the signed-in one and the signed-out one. With only one, each change between them made it anew,
 * which took 1.3 to 1.6 seconds on the owner's phone and was most of the wait between a tap on a video and its picture.
 */
internal class AndroidStreamTokenProvider(
    private val context: Context,
    httpClient: HttpClient,
    private val onEvent: (String) -> Unit = {},
) : TokenProvider {
    override val capabilities = TokenProviderCapabilities(setOf(PoTokenProviderKind.WEBPAGE_ATTESTATION), usesWebView = true)
    private val http =
        HttpClient(httpClient.engine) {
            expectSuccess = false
            followRedirects = false
        }
    private val mutex = Mutex()
    /** Started ahead of time and not made anyone's yet. */
    private var spare: AndroidTokenRuntime? = null
    /** Finished attestations, the one used last at the end. */
    private val made = ArrayList<Attested>()
    /** The scripts' turns: what a given-up one still finds out is then not taken for the answer to the next. */
    private var turn = 0
    @Volatile private var closed = false
    private val idle = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var letting: Job? = null
    @Volatile private var usedAtMs = 0L

    override suspend fun getPoToken(
        videoId: String,
        visitorData: String,
        cookie: String?,
    ): PoTokenResult =
        withContext(Dispatchers.IO) {
            StartupDiagnostics.locked(mutex, StartupDiagnostics.Stage.TokenLock, StartupDiagnostics.Kind.Token) {
                check(!closed) { "Token provider is closed" }
                require(videoId.matches(PLAYABLE_ID)) { "Invalid video ID" }
                require(
                    visitorData.isNotBlank() && visitorData.length <= 4096 && visitorData.all { it.code in 0x21..0x7e },
                ) { "Invalid visitor data" }
                require(cookie == null || (cookie.length <= 16_384 && '\r' !in cookie && '\n' !in cookie)) { "Invalid cookie" }
                val started = System.nanoTime()
                var stage = "bootstrap"
                // The one this lookup uses, and the only one that goes when it fails.
                var used: Attested? = null
                try {
                    dropUnusable()
                    val cached = made.firstOrNull { it.visitor == visitorData && it.cookie == cookie }
                    StartupDiagnostics.point(StartupDiagnostics.Stage.TokenLifetime, StartupDiagnostics.Kind.Token, ((cached?.expiresAt ?: 0L) - System.currentTimeMillis()).coerceAtLeast(0))
                    val one = (cached ?: Attested(visitorData, cookie, freeRuntime(cookie))).also { used = it }
                    val runtime = one.runtime
                    if (cached == null) {
                        StartupDiagnostics.point(StartupDiagnostics.Stage.TokenWatch, StartupDiagnostics.Kind.Token)
                        stage = "watch"
                        val userAgent = runtime.userAgent()
                        val page =
                            http
                                .get("https://www.youtube.com/watch") {
                                    parameter("v", videoId)
                                    parameter("app", "desktop")
                                    header(HttpHeaders.UserAgent, userAgent)
                                    header(HttpHeaders.Accept, "text/html")
                                    header("X-Goog-Visitor-Id", visitorData)
                                    header(HttpHeaders.Cookie, listOfNotNull(cookie, "SOCS=CAI").joinToString("; "))
                                }.bounded(4 * 1024 * 1024)
                        val attestation = parseWebPageAttestationContext(page)
                        StartupDiagnostics.point(StartupDiagnostics.Stage.TokenInterpreter, StartupDiagnostics.Kind.Token)
                        stage = "interpreter"
                        val interpreterUrl = requireTrustedAttestationInterpreterUrl(parseAttestationInterpreterUrl(attestation.challenge))
                        val interpreter = http.get(interpreterUrl) { header(HttpHeaders.UserAgent, userAgent) }.bounded(8 * 1024 * 1024)
                        val challengeData = parseAttestationChallengeData(attestation.challenge, interpreter)
                        StartupDiagnostics.point(StartupDiagnostics.Stage.TokenBrowser, StartupDiagnostics.Kind.Token)
                        stage = "browser"
                        runtime.evaluate(
                            """
                            globalThis.yt = {config_: {EVENT_ID: ${Json.encodeToString(attestation.eventId)}}};
                            window.yt = globalThis.yt;
                            globalThis.__po = {state:'running'};
                            runBotGuard($challengeData).then(r => {
                                globalThis.__signal = r.webPoSignalOutput;
                                globalThis.__po = {state:'ready', value:r.botguardResponse};
                            }).catch(() => {globalThis.__po = {state:'error'}});
                            'started';
                            """.trimIndent(),
                        )
                        val snapshot = await(runtime)
                        StartupDiagnostics.point(StartupDiagnostics.Stage.TokenIntegrity, StartupDiagnostics.Kind.Token)
                        stage = "integrity"
                        val response =
                            http
                                .post("https://www.youtube.com/api/jnn/v1/GenerateIT") {
                                    contentType(ContentType.parse("application/json+protobuf"))
                                    header(HttpHeaders.Accept, "application/json")
                                    header(HttpHeaders.UserAgent, userAgent)
                                    header("x-goog-api-key", "AIzaSyDyT5W0Jh49F30Pqqtyfdf7pDLFKLJoAnw")
                                    header("x-user-agent", "grpc-web-javascript/0.1")
                                    setBody("[\"O43z0dpjhgX20SCx4KAo\",${Json.encodeToString(snapshot)}]")
                                }.bounded(1024 * 1024)
                        val integrity = parseIntegrityTokenData(response)
                        StartupDiagnostics.point(StartupDiagnostics.Stage.TokenMinter, StartupDiagnostics.Kind.Token)
                        stage = "minter"
                        runtime.evaluate(
                            """
                            globalThis.__po = {state:'running'};
                            createPoTokenMinter(globalThis.__signal, ${integrity.tokenJavaScript}).then(() => {
                                globalThis.__po = {state:'ready', value:'ready'};
                            }).catch(() => {globalThis.__po = {state:'error'}});
                            'started';
                            """.trimIndent(),
                        )
                        await(runtime)
                        // Never extend a shorter server lifetime; leave a margin when one is available.
                        one.expiresAt = tokenExpiry(System.currentTimeMillis(), integrity.lifetimeSeconds)
                        stage = "player"
                        one.playerToken = mint(runtime, visitorData)
                    }
                    made.remove(one)
                    made.add(one)
                    usedAtMs = SystemClock.elapsedRealtime(); letGoLater()
                    StartupDiagnostics.point(StartupDiagnostics.Stage.TokenReady, StartupDiagnostics.Kind.Token)
                    stage = "video"
                    val gvs = mint(runtime, videoId)
                    check(System.currentTimeMillis() < one.expiresAt) { "Token integrity expired" }
                    onEvent(
                        "token_minted stage=visitor+video elapsedMs=${(System.nanoTime() - started) / 1_000_000} count=${if (cached != null) 1 else 2}",
                    )
                    PoTokenResult(one.playerToken, gvs, visitorData)
                } catch (error: CancellationException) {
                    if (error is kotlinx.coroutines.TimeoutCancellationException) {
                        drop(used)
                        onEvent("token_failed stage=$stage elapsedMs=${(System.nanoTime() - started) / 1_000_000} type=${error::class.simpleName}")
                        throw IllegalStateException("PO token minting timed out at $stage")
                    }
                    // Another player answered first, or the user went on. A finished attestation is still good for the next video.
                    if (used !in made) drop(used)
                    throw error
                } catch (error: Exception) {
                    drop(used)
                    onEvent(
                        "token_failed stage=$stage elapsedMs=${(System.nanoTime() - started) / 1_000_000} type=${error::class.simpleName}",
                    )
                    // Never propagate third-party HTTP, JavaScript, CDP or interpreter exception content.
                    if (error is IllegalStateException && error.message?.startsWith("Chromium unavailable") == true) throw error
                    throw IllegalStateException("PO token minting failed at $stage (${error::class.simpleName})")
                }
            }
        }

    /** The browser is built on the thread that draws, so one that nobody waits for yet is built once the screen has come to rest. */
    override suspend fun prewarm(cookie: String?) {
        ScreenRest.wait()
        withContext(Dispatchers.IO) {
            StartupDiagnostics.locked(mutex, StartupDiagnostics.Stage.TokenLock, StartupDiagnostics.Kind.Token) {
                check(!closed) { "Token provider is closed" }
                dropUnusable()
                if (spare == null && made.isEmpty()) {
                    try {
                        AndroidTokenRuntime(context).also { spare = it }.evaluate("'ready'")
                        onEvent("token_browser_ready")
                        usedAtMs = SystemClock.elapsedRealtime(); letGoLater()
                    } catch (error: CancellationException) {
                        if (error is kotlinx.coroutines.TimeoutCancellationException) {
                            reset()
                            throw IllegalStateException("Chromium token browser timed out")
                        }
                        withContext(NonCancellable) { reset() }
                        throw error
                    } catch (error: Exception) {
                        reset()
                        if (error is IllegalStateException && error.message?.startsWith("Chromium unavailable") == true) throw error
                        throw IllegalStateException("Chromium token browser failed to start (${error::class.simpleName})")
                    }
                }
            }
        }
    }

    /** Nobody is signed in as that account any more, or somebody else is. */
    suspend fun forgetAccounts() = withContext(Dispatchers.IO) { StartupDiagnostics.locked(mutex, StartupDiagnostics.Stage.TokenLock, StartupDiagnostics.Kind.Token) { made.filter { it.cookie != null }.forEach(::drop) } }

    override suspend fun invalidateAttestation() = withContext(Dispatchers.IO) { StartupDiagnostics.locked(mutex, StartupDiagnostics.Stage.TokenLock, StartupDiagnostics.Kind.Token) { reset() } }

    /** Lets the browsers go when none was needed for [unusedMs]. The next song signed out then waits for a new one. */
    fun letGo(unusedMs: Long) {
        if (SystemClock.elapsedRealtime() - usedAtMs < unusedMs || !mutex.tryLock()) return
        try { if (spare != null || made.isNotEmpty()) { reset(); onEvent("token_browser_let_go") } } finally { mutex.unlock() }
    }
    private fun letGoLater() {
        letting?.cancel()
        letting = idle.launch { delay(TOKEN_BROWSER_IDLE_MS); letGo(TOKEN_BROWSER_IDLE_MS) }
    }

    fun dispose() {
        closed = true
        idle.cancel()
        if (mutex.tryLock()) {
            try { try { reset() } finally { http.close() } } finally { mutex.unlock() }
        } else {
            kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { runCatching { close() } }
        }
    }

    override suspend fun close() =
        withContext(Dispatchers.IO) {
            StartupDiagnostics.locked(mutex, StartupDiagnostics.Stage.TokenLock, StartupDiagnostics.Kind.Token) {
                closed = true
                try {
                    reset()
                } finally {
                    http.close()
                }
            }
        }

    /**
     * The minter lived in the renderer, so once that has gone the attestation is made again here rather than failing the
     * song's lookup; the same when its time is up.
     */
    private fun dropUnusable() {
        if (spare?.alive == false || made.any { !it.runtime.alive }) onEvent("token_renderer_gone")
        if (spare?.alive == false) { spare?.close(); spare = null }
        val now = System.currentTimeMillis()
        made.filter { !it.runtime.alive || now >= it.expiresAt }.forEach(::drop)
    }

    /** A page for a new attestation with [cookie], after making room for it. */
    private fun freeRuntime(cookie: String?): AndroidTokenRuntime {
        made.filter { !keptBeside(it.cookie, cookie) }.forEach(::drop)
        while (made.size >= ATTESTATIONS_KEPT) drop(made.first())
        return spare?.also { spare = null } ?: AndroidTokenRuntime(context)
    }

    private fun drop(one: Attested?) {
        made.remove(one ?: return)
        one.runtime.close()
    }

    private fun reset() {
        try {
            spare?.close()
            made.forEach { it.runtime.close() }
        } finally {
            spare = null
            made.clear()
        }
    }

    private suspend fun mint(
        runtime: AndroidTokenRuntime,
        identifier: String,
    ): String {
        val mine = ++turn
        runtime.evaluate(
            """
            globalThis.__po = {state:'running', turn:$mine};
            obtainPoToken(${stringToU8(identifier)}).then(t => {
                if (globalThis.__po.turn === $mine) globalThis.__po = {state:'ready', value:Array.from(t).join(',')};
            }).catch(() => {if (globalThis.__po.turn === $mine) globalThis.__po = {state:'error'}});
            'started';
            """.trimIndent(),
        )
        return u8ToBase64(await(runtime))
    }

    private suspend fun await(runtime: AndroidTokenRuntime): String =
        withTimeout(17_000) {
            while (true) {
                val state = Json.parseToJsonElement(runtime.evaluate("JSON.stringify(globalThis.__po || null)")).jsonObject
                when (state["state"]?.jsonPrimitive?.content) {
                    "ready" -> return@withTimeout state["value"]?.jsonPrimitive?.content.orEmpty()
                    "error" -> error("Browser token computation failed")
                }
                delay(25)
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }

    private suspend fun io.ktor.client.statement.HttpResponse.bounded(limit: Int): String {
        if (!status.isSuccess()) {
            bodyAsChannel().cancel(null)
            error("Token endpoint HTTP ${status.value}")
        }
        return bodyAsTextLimited(limit)
    }
}

private const val ATTESTATIONS_KEPT = 2

internal fun tokenExpiry(
    nowMs: Long,
    lifetimeSeconds: Long,
): Long {
    require(lifetimeSeconds > 1) { "Token integrity expired" }
    val lifetime = lifetimeSeconds.coerceAtMost(6 * 3600)
    return nowMs + (lifetime - minOf(600L, (lifetime / 10).coerceAtLeast(1))) * 1000
}

