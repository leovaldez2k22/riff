package com.musicglass.desktop

import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.HttpHeaders
import io.ktor.http.URLProtocol
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private val rotatingNames = setOf("__Secure-1PSIDTS", "__Secure-3PSIDTS", "SIDCC", "__Secure-1PSIDCC", "__Secure-3PSIDCC")
private val dateSeparators = Regex("(?<=\\d)-(?=[A-Za-z])|(?<=[A-Za-z])-(?=\\d)")

private fun validRotatedValue(value: String) = value.length in 1..4096 && value.all {
    it.code == 0x21 || it.code in 0x23..0x2b || it.code in 0x2d..0x3a ||
        it.code in 0x3c..0x5b || it.code in 0x5d..0x7e
}

/** Private response data. Its printable form contains neither names nor values. */
internal class MusicCookieRotation(values: Map<String, String>) {
    val values = values.toMap()

    init {
        require(this.values.isNotEmpty() && this.values.all { (name, value) ->
            name in rotatingNames && validRotatedValue(value)
        }) { "Invalid Music cookie rotation" }
    }

    fun applyTo(cookie: String): String {
        val remaining = values.toMutableMap()
        val seen = mutableSetOf<String>()
        val result = cookie.split(';').mapNotNull { field ->
            val pair = field.trim()
            val name = pair.substringBefore('=')
            if (name !in values) pair.takeIf { it.isNotEmpty() }
            else if (seen.add(name)) "$name=" + remaining.remove(name) else null
        }
        return (result + remaining.map { (name, value) -> "$name=$value" }).joinToString("; ")
    }

    override fun toString() = "MusicCookieRotation([redacted])"

    companion object { val maxCount = rotatingNames.size }
}

private fun youtubeHost(host: String) = host == "youtube.com" || host.endsWith(".youtube.com")

internal fun collectMusicCookieRotation(
    host: String,
    status: Int,
    headers: List<String>,
    now: Instant = Instant.now()
): MusicCookieRotation? {
    if (!youtubeHost(host) || status !in 200..299) return null
    val values = mutableMapOf<String, String>()
    for (header in headers) {
        val parts = header.split(';')
        val pair = parts.first().trim()
        val name = pair.substringBefore('=', "").trim()
        val value = pair.substringAfter('=', "").trim()
        if (name !in rotatingNames || !validRotatedValue(value)) continue
        val deletes = parts.drop(1).any { field ->
            val attribute = field.substringBefore('=').trim()
            val argument = field.substringAfter('=', "").trim()
            when {
                attribute.equals("max-age", ignoreCase = true) -> (argument.toLongOrNull() ?: 0) <= 0
                attribute.equals("expires", ignoreCase = true) -> {
                    val expiry = runCatching {
                        ZonedDateTime.parse(argument.replace(dateSeparators, " "), DateTimeFormatter.RFC_1123_DATE_TIME)
                            .toInstant()
                    }.getOrNull()
                    expiry == null || !expiry.isAfter(now)
                }
                else -> false
            }
        }
        if (!deletes) values[name] = value
    }
    return values.takeIf { it.isNotEmpty() }?.let(::MusicCookieRotation)
}

internal fun musicCookieRotationPlugin(session: MusicSession, persist: (MusicCookieRotation) -> Unit) =
    createClientPlugin("RiffDesktopMusicCookieRotation") {
        onRequest { request, _ ->
            if (request.url.protocol != URLProtocol.HTTPS || !youtubeHost(request.url.host)) return@onRequest
            val sent = request.headers[HttpHeaders.Cookie] ?: return@onRequest
            val current = session.cookie
            if (sent == current) return@onRequest
            val updated = collectMusicCookieRotation(request.url.host, 200, current.split(';'))?.applyTo(sent)
            if (updated != null && updated != sent) {
                request.headers.remove(HttpHeaders.Cookie)
                request.headers.append(HttpHeaders.Cookie, updated)
            }
        }
        onResponse { response ->
            val url = response.call.request.url
            if (url.protocol != URLProtocol.HTTPS) return@onResponse
            val rotation = collectMusicCookieRotation(url.host, response.status.value,
                response.headers.getAll(HttpHeaders.SetCookie).orEmpty()) ?: return@onResponse
            persist(rotation)
        }
    }
