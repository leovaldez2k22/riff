package com.musicglass.personal.jellyfin

import com.musicglass.personal.watch.get
import com.musicglass.personal.watch.string
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/** Why a server did not do what was asked, in the terms the page explains it in. */
internal enum class JellyfinTrouble { Address, Unreachable, NotJellyfin, TooOld, NotSetUp, Refused, NoQuickConnect, Failed }
internal class JellyfinException(val trouble: JellyfinTrouble, cause: Throwable? = null) : IOException(trouble.name, cause)

/** What a server says of itself to anyone who asks. [url] ends without a slash. */
internal data class JellyfinServer(val id: String, val name: String, val url: String, val version: String) {
    /** Whether what is sent to it can be read on the way. */
    val open get() = !url.startsWith("https://")
}
/** Someone signed in to a server. [token] stands for them from then on; the password is never kept. */
internal data class JellyfinUser(val id: String, val name: String, val token: String, val admin: Boolean)
internal data class JellyfinCode(val code: String, val secret: String)

/** How this phone introduces itself. [id] is made up once and is not the phone's own. */
internal class JellyfinDevice(val id: String, name: String, private val version: String) {
    val name = name.filter { it.code in 32..126 && it !in "\",\\" }.trim().ifEmpty { "Android" }
    /** Jellyfin 12 accepts this header only, and an address never carries the token. */
    fun header(token: String? = null) = "MediaBrowser Client=\"Riff\", Device=\"$name\", DeviceId=\"$id\", Version=\"$version\"" + if (token == null) "" else ", Token=\"$token\""
}

/** The oldest server that has what Riff asks for. */
internal val JELLYFIN_OLDEST = listOf(10, 10)
/** Whether [version], "12.4.0", is [JELLYFIN_OLDEST] or newer. One that says nothing readable is let in. */
internal fun jellyfinNewEnough(version: String): Boolean {
    val parts = version.split('.').map { it.toIntOrNull() ?: return true }
    for ((i, least) in JELLYFIN_OLDEST.withIndex()) { val has = parts.getOrElse(i) { 0 }; if (has != least) return has > least }
    return true
}

/**
 * The addresses to try for what was typed, best first. With a scheme only that is tried. Without one a home address is
 * tried on Jellyfin's own port first, and any other over HTTPS first.
 */
internal fun jellyfinAddresses(typed: String): List<String> {
    val text = typed.trim().trimEnd('/'); if (text.isEmpty() || text.any { it.isWhitespace() }) return emptyList()
    fun clean(url: String) = url.toHttpUrlOrNull()?.takeIf { it.username.isEmpty() && it.password.isEmpty() }?.newBuilder()?.query(null)?.fragment(null)?.build()?.toString()?.trimEnd('/')
    if ("://" in text) { val url = clean(text)?.takeIf { text.startsWith("http://", true) || text.startsWith("https://", true) } ?: return emptyList(); return listOf(url) }
    val probe = "http://$text".toHttpUrlOrNull() ?: return emptyList()
    val port = Regex("^(\\[[^]]*]|[^/:]*):\\d+").containsMatchIn(text)
    val rest = text.removePrefix(text.substringBefore('/')); val host = text.substringBefore('/')
    val all = when {
        port -> if (atHome(probe.host)) listOf("http://$text", "https://$text") else listOf("https://$text", "http://$text")
        atHome(probe.host) -> listOf("http://$host:8096$rest", "https://$host:8920$rest", "https://$text", "http://$text")
        else -> listOf("https://$text", "https://$host:8920$rest", "http://$host:8096$rest", "http://$text")
    }
    return all.mapNotNull(::clean).distinct()
}
/** An address only a home network has: private numbers, a name without dots, or one ending in .local, .lan or .home. */
internal fun atHome(host: String): Boolean {
    val n = host.split('.').map { it.toIntOrNull() }
    if (n.size == 4 && n.all { it != null && it in 0..255 }) return n[0] == 10 || n[0] == 127 || n[0] == 192 && n[1] == 168 || n[0] == 172 && n[1]!! in 16..31 || n[0] == 169 && n[1] == 254 || n[0] == 100 && n[1]!! in 64..127
    if (':' in host) return host == "::1" || host.startsWith("fe80", true) || host.startsWith("fc", true) || host.startsWith("fd", true)
    return '.' !in host || listOf(".local", ".lan", ".home", ".internal", ".home.arpa").any { host.endsWith(it, true) }
}

/** Talks to Jellyfin servers. Every call blocks, so it belongs on an IO thread, and throws only [JellyfinException]. */
internal class JellyfinApi(val device: JellyfinDevice, client: OkHttpClient = OkHttpClient()) {
    // Signed-in calls follow no redirects: a server must not be able to send the token elsewhere.
    private val http = client.newBuilder().cookieJar(CookieJar.NO_COOKIES).followRedirects(false).followSslRedirects(false).connectTimeout(6, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS).build()
    /** For sound and pictures: as long as they take. */
    val streaming: OkHttpClient = http.newBuilder().callTimeout(0, TimeUnit.SECONDS).build()
    private val asking = http.newBuilder().followRedirects(true).followSslRedirects(true).callTimeout(10, TimeUnit.SECONDS).build()

    /** The server at what was typed. It is asked who it is, without anything that says who the user is. */
    fun find(typed: String): JellyfinServer {
        val all = jellyfinAddresses(typed).ifEmpty { throw JellyfinException(JellyfinTrouble.Address) }; var last = JellyfinException(JellyfinTrouble.Unreachable)
        for (url in all) try { return ask(url) } catch (e: JellyfinException) { if (e.trouble == JellyfinTrouble.TooOld || e.trouble == JellyfinTrouble.NotSetUp) throw e; if (last.trouble != JellyfinTrouble.NotJellyfin) last = e }
        throw last
    }
    private fun ask(url: String): JellyfinServer {
        val response = try { asking.newCall(Request.Builder().url("$url$ABOUT").build()).execute() } catch (e: IOException) { throw JellyfinException(JellyfinTrouble.Unreachable, e) }
        response.use {
            val about = if (it.isSuccessful) parsed(it.peekBody(MOST_ABOUT).string()) else null
            val id = about["Id"].string; if (id.isNullOrBlank() || about["ProductName"].string?.contains("Jellyfin", true) == false) throw JellyfinException(JellyfinTrouble.NotJellyfin)
            val version = about["Version"].string.orEmpty(); if (!jellyfinNewEnough(version)) throw JellyfinException(JellyfinTrouble.TooOld)
            if (about["StartupWizardCompleted"].string == "false") throw JellyfinException(JellyfinTrouble.NotSetUp)
            // Where the question ended up, for a server that lives behind a redirect.
            val end = it.request.url.toString().takeIf { at -> at.endsWith(ABOUT, true) }?.dropLast(ABOUT.length) ?: url
            return JellyfinServer(id, about["ServerName"].string?.trim()?.take(80).orEmpty().ifEmpty { it.request.url.host }, end, version)
        }
    }

    fun signIn(server: JellyfinServer, name: String, password: String): JellyfinUser = signedIn(call(server.url, "/Users/AuthenticateByName", buildJsonObject { put("Username", name); put("Pw", password) }))

    /** A code to type where the user is signed in already; [approved] then says when they have. */
    fun code(server: JellyfinServer): JellyfinCode {
        if (parsed(call(server.url, "/QuickConnect/Enabled")).string != "true") throw JellyfinException(JellyfinTrouble.NoQuickConnect)
        val made = parsed(call(server.url, "/QuickConnect/Initiate", JsonObject(emptyMap())))
        return JellyfinCode(made["Code"].string ?: throw JellyfinException(JellyfinTrouble.Failed), made["Secret"].string ?: throw JellyfinException(JellyfinTrouble.Failed))
    }
    fun approved(server: JellyfinServer, code: JellyfinCode): Boolean = parsed(call(server.url, "/QuickConnect/Connect", query = listOf("secret" to code.secret)))["Authenticated"].string == "true"
    fun signIn(server: JellyfinServer, code: JellyfinCode): JellyfinUser = signedIn(call(server.url, "/Users/AuthenticateWithQuickConnect", buildJsonObject { put("Secret", code.secret) }))

    /** Makes the token worthless on the server too. */
    fun signOut(url: String, token: String) { call(url, "/Sessions/Logout", JsonObject(emptyMap()), token) }

    private fun signedIn(text: String): JellyfinUser { val all = parsed(text); val user = all["User"]
        return JellyfinUser(user["Id"].string ?: throw JellyfinException(JellyfinTrouble.Failed), user["Name"].string.orEmpty(), all["AccessToken"].string?.takeIf(TOKEN::matches) ?: throw JellyfinException(JellyfinTrouble.Failed), user["Policy"]["IsAdministrator"].string == "true") }

    /** One call: with [body] a POST, else a GET. */
    fun call(url: String, path: String, body: JsonObject? = null, token: String? = null, query: List<Pair<String, String>> = emptyList(), method: String? = null): String {
        val at: HttpUrl = "$url$path".toHttpUrlOrNull()?.newBuilder()?.apply { query.forEach { (k, v) -> addQueryParameter(k, v) } }?.build() ?: throw JellyfinException(JellyfinTrouble.Address)
        val request = Request.Builder().url(at).header("Authorization", device.header(token)).header("Accept", "application/json").apply { if (method != null) method(method, body?.toString()?.toRequestBody(JSON) ?: if (method == "POST") ByteArray(0).toRequestBody() else null) else if (body != null) post(body.toString().toRequestBody(JSON)) }.build()
        try { http.newCall(request).execute().use { return when {
            it.isSuccessful -> it.body.string()
            it.code == 401 -> throw JellyfinException(JellyfinTrouble.Refused)
            else -> throw JellyfinException(JellyfinTrouble.Failed) } } }
        catch (e: JellyfinException) { throw e } catch (e: IOException) { throw JellyfinException(JellyfinTrouble.Unreachable, e) }
    }
    /** A connection the server speaks through until it is closed; [onGone] when it broke. Returns once it stands. */
    fun line(url: String, token: String, onWord: (JsonElement?) -> Unit, onGone: () -> Unit): JellyfinLine {
        val at = "$url/socket".toHttpUrlOrNull()?.newBuilder()?.addQueryParameter("deviceId", device.id)?.build() ?: throw JellyfinException(JellyfinTrouble.Address); var closed = false; val open = CountDownLatch(1); var stands = false
        val socket = streaming.newWebSocket(Request.Builder().url(at).header("Authorization", device.header(token)).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) { stands = true; open.countDown() }
            override fun onMessage(webSocket: WebSocket, text: String) { if (!closed) onWord(parsed(text)) }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); if (!closed) { closed = true; onGone() } }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: okhttp3.Response?) { if (!stands) open.countDown() else if (!closed) { closed = true; onGone() } } })
        if (!open.await(10, TimeUnit.SECONDS) || !stands) { closed = true; socket.cancel(); throw JellyfinException(JellyfinTrouble.Unreachable) }
        return object : JellyfinLine { override fun say(type: String) { socket.send(buildJsonObject { put("MessageType", type) }.toString()) }; override fun close() { closed = true; socket.close(1000, null) } } }
    private fun parsed(text: String): JsonElement? = runCatching { Json.parseToJsonElement(text) }.getOrNull()
    private companion object { const val ABOUT = "/System/Info/Public"; const val MOST_ABOUT = 64L * 1024; val JSON = "application/json".toMediaType(); val TOKEN = Regex("[A-Za-z0-9._-]{8,512}") }
}
