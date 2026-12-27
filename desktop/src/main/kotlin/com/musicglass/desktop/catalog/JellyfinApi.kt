package com.musicglass.desktop

import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlinx.serialization.json.*

/*
 * 0.51.0 (owner, 27 December 2026): music from the user's own Jellyfin server, ported from the phone's jellyfin/ (music
 * only: no films, live TV, groups or managing the server). The rules are the phone's: servers from 10.10 on, the password
 * is never kept, the token goes in the Authorization header only, and nothing of a server is ever asked of YouTube.
 */

internal enum class JellyfinTrouble(val said: String) {
    Address("That is not an address."),
    Unreachable("Riff could not reach that server."),
    NotJellyfin("There is no Jellyfin server at that address."),
    TooOld("That server is too old. Riff needs Jellyfin 10.10 or newer."),
    NotSetUp("That server has not been set up yet."),
    Refused("The name or password is not right."),
    SignedOut("The server no longer knows this sign-in. Sign in again under Servers."),
    NoQuickConnect("This server has Quick Connect turned off."),
    Failed("The server could not do that. Try again."),
}
internal class JellyfinException(val trouble: JellyfinTrouble, cause: Throwable? = null) : IOException(trouble.said, cause)

/** What a server says of itself to anyone who asks. [url] ends without a slash. */
internal data class JellyfinServer(val id: String, val name: String, val url: String, val version: String) {
    /** Whether what is sent to it can be read on the way. */
    val open get() = !url.startsWith("https://")
}
/** Someone signed in to a server. [token] stands for them from then on; the password is never kept. */
internal data class JellyfinUser(val id: String, val name: String, val token: String) { override fun toString() = "JellyfinUser($id)" }
internal data class JellyfinCode(val code: String, val secret: String) { override fun toString() = "JellyfinCode" }

/** How this PC introduces itself. [id] is made up once and is not the PC's own. */
internal class JellyfinDevice(val id: String, name: String, private val version: String) {
    val name = name.filter { it.code in 32..126 && it !in "\",\\" }.trim().take(60).ifEmpty { "Windows" }
    /** Jellyfin 12 accepts this header only, and an address never carries the token. */
    fun header(token: String? = null) = "MediaBrowser Client=\"Riff\", Device=\"$name\", DeviceId=\"$id\", Version=\"$version\"" + if (token == null) "" else ", Token=\"$token\""
}

private val JELLYFIN_OLDEST = listOf(10, 10)
/** Whether [version], "12.4.0", is 10.10 or newer. One that says nothing readable is let in. */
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
    val text = typed.trim().trimEnd('/'); if (text.isEmpty() || text.length > 300 || text.any { it.isWhitespace() || it.isISOControl() }) return emptyList()
    fun clean(url: String): String? { val at = runCatching { URI(url) }.getOrNull() ?: return null
        val scheme = at.scheme?.lowercase()?.takeIf { it == "http" || it == "https" } ?: return null
        val host = at.host?.takeIf { it.isNotEmpty() && at.rawUserInfo == null }?.lowercase() ?: return null; if (at.port != -1 && at.port !in 1..65535) return null
        return scheme + "://" + host + (if (at.port == -1) "" else ":${at.port}") + at.rawPath.orEmpty().trimEnd('/') }
    if ("://" in text) return listOfNotNull(clean(text))
    val home = atHome(runCatching { URI("http://$text").host }.getOrNull()?.removeSurrounding("[", "]") ?: return emptyList())
    val port = Regex("^(\\[[^]]*]|[^/:]*):\\d+").containsMatchIn(text); val host = text.substringBefore('/'); val rest = text.removePrefix(host)
    val all = when {
        port -> if (home) listOf("http://$text", "https://$text") else listOf("https://$text", "http://$text")
        home -> listOf("http://$host:8096$rest", "https://$host:8920$rest", "https://$text", "http://$text")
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

internal fun JsonElement?.at(name: String): JsonElement? = (this as? JsonObject)?.get(name)
internal val JsonElement?.said: String? get() = (this as? JsonPrimitive)?.contentOrNull
internal val JsonElement?.all: List<JsonElement> get() = (this as? JsonArray).orEmpty()
internal fun jellyfinQuery(all: List<Pair<String, String>>) = all.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, Charsets.UTF_8).replace("+", "%20") }

/** Talks to Jellyfin servers. Every call blocks, so it belongs on an IO thread, and throws only [JellyfinException]. */
internal class JellyfinApi(val device: JellyfinDevice) {
    /** The server at what was typed. It is asked who it is, without anything that says who the user is. */
    fun find(typed: String): JellyfinServer {
        val all = jellyfinAddresses(typed).ifEmpty { throw JellyfinException(JellyfinTrouble.Address) }; var last = JellyfinException(JellyfinTrouble.Unreachable)
        for (url in all) try { return ask(url) } catch (e: JellyfinException) { if (e.trouble == JellyfinTrouble.TooOld || e.trouble == JellyfinTrouble.NotSetUp) throw e; if (last.trouble != JellyfinTrouble.NotJellyfin) last = e }
        throw last
    }
    private fun ask(url: String): JellyfinServer {
        val answer = send(asking, HttpRequest.newBuilder(URI(url + ABOUT)).timeout(Duration.ofSeconds(10)).header("Accept", "application/json").GET().build(), 64L * 1024)
        val about = if (answer.statusCode() == 200) parsed(answer.body()) else null
        val id = about.at("Id").said?.takeIf(ID::matches); if (id == null || about.at("ProductName").said?.contains("Jellyfin", true) == false) throw JellyfinException(JellyfinTrouble.NotJellyfin)
        val version = about.at("Version").said.orEmpty(); if (!jellyfinNewEnough(version)) throw JellyfinException(JellyfinTrouble.TooOld)
        if (about.at("StartupWizardCompleted").said == "false") throw JellyfinException(JellyfinTrouble.NotSetUp)
        // Where the question ended up, for a server that lives behind a redirect.
        val end = answer.uri().toString().takeIf { it.endsWith(ABOUT, true) }?.dropLast(ABOUT.length)?.let { jellyfinAddresses(it).firstOrNull() } ?: url
        return JellyfinServer(id, about.at("ServerName").said?.trim()?.take(80).orEmpty().ifEmpty { answer.uri().host.orEmpty() }, end, version)
    }

    fun signIn(server: JellyfinServer, name: String, password: String): JellyfinUser = signedIn(call(server.url, "/Users/AuthenticateByName", buildJsonObject { put("Username", name); put("Pw", password) }))
    /** A code to type where the user is signed in already; [approved] then says when they have. */
    fun code(server: JellyfinServer): JellyfinCode {
        if (parsed(call(server.url, "/QuickConnect/Enabled")).said != "true") throw JellyfinException(JellyfinTrouble.NoQuickConnect)
        val made = parsed(call(server.url, "/QuickConnect/Initiate", JsonObject(emptyMap())))
        return JellyfinCode(made.at("Code").said ?: throw JellyfinException(JellyfinTrouble.Failed), made.at("Secret").said ?: throw JellyfinException(JellyfinTrouble.Failed))
    }
    fun approved(server: JellyfinServer, code: JellyfinCode): Boolean = parsed(call(server.url, "/QuickConnect/Connect", query = listOf("secret" to code.secret))).at("Authenticated").said == "true"
    fun signIn(server: JellyfinServer, code: JellyfinCode): JellyfinUser = signedIn(call(server.url, "/Users/AuthenticateWithQuickConnect", buildJsonObject { put("Secret", code.secret) }))
    /** Makes the token worthless on the server too. */
    fun signOut(url: String, token: String) { call(url, "/Sessions/Logout", JsonObject(emptyMap()), token) }

    private fun signedIn(text: String): JellyfinUser { val all = parsed(text.toByteArray()); val user = all.at("User")
        return JellyfinUser(user.at("Id").said?.takeIf(ID::matches) ?: throw JellyfinException(JellyfinTrouble.Failed), user.at("Name").said.orEmpty().take(80), all.at("AccessToken").said?.takeIf(TOKEN::matches) ?: throw JellyfinException(JellyfinTrouble.Failed)) }

    /** One call: with [body] a POST, else a GET. */
    fun call(url: String, path: String, body: JsonObject? = null, token: String? = null, query: List<Pair<String, String>> = emptyList()): String {
        val at = runCatching { URI(url + path + if (query.isEmpty()) "" else "?" + jellyfinQuery(query)) }.getOrElse { throw JellyfinException(JellyfinTrouble.Address, it) }
        val request = HttpRequest.newBuilder(at).timeout(Duration.ofSeconds(20)).header("Authorization", device.header(token)).header("Accept", "application/json")
            .apply { if (body == null) GET() else header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body.toString())) }.build()
        val answer = send(plain, request, MOST_ANSWER)
        return when (answer.statusCode()) { in 200..299 -> answer.body().toString(Charsets.UTF_8); 401 -> throw JellyfinException(if (token == null) JellyfinTrouble.Refused else JellyfinTrouble.SignedOut); else -> throw JellyfinException(JellyfinTrouble.Failed) }
    }
    private fun send(http: HttpClient, request: HttpRequest, most: Long): HttpResponse<ByteArray> {
        val going = http.sendAsync(request) { BoundedMediaBody(most) }
        try { return going.get(30, TimeUnit.SECONDS) }
        catch (e: ExecutionException) { throw JellyfinException(JellyfinTrouble.Unreachable, e.cause) } catch (e: TimeoutException) { going.cancel(true); throw JellyfinException(JellyfinTrouble.Unreachable, e) }
        catch (e: InterruptedException) { going.cancel(true); throw e }
    }
    private fun parsed(text: String) = parsed(text.toByteArray())
    private fun parsed(bytes: ByteArray): JsonElement? = runCatching { Json.parseToJsonElement(bytes.toString(Charsets.UTF_8)) }.getOrNull()

    companion object {
        private const val ABOUT = "/System/Info/Public"; private const val MOST_ANSWER = 24L * 1024 * 1024; private val TOKEN = Regex("[A-Za-z0-9._-]{8,512}"); val ID = Regex("[A-Za-z0-9-]{1,64}")
        /** Signed-in calls and sound follow no redirects: a server must not be able to send the token elsewhere. */
        val plain: HttpClient by lazy { client(HttpClient.Redirect.NEVER) }
        private val asking: HttpClient by lazy { client(HttpClient.Redirect.NORMAL) }
        private fun client(redirects: HttpClient.Redirect) = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(6)).followRedirects(redirects).build()
    }
}
