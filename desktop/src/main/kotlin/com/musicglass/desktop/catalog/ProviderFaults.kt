package com.musicglass.desktop

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Parity register, ProviderContracts.kt: Android's provider failure classes. [what] names the request in the message, as
 * the desktop's checks did ("Catalog HTTP 503"); only the status is read when the failure is classified.
 */
internal class ProviderHttpException(val status: Int, what: String = "Provider") : IllegalStateException("$what HTTP $status")

/** HTTP 200 whose body is an error envelope: {"error":{"code":403,"status":"PERMISSION_DENIED"}}. */
internal class ProviderEnvelopeException(val code: Int, val status: String) : IllegalStateException("YouTube Music returned an error ($code)")

/** Android providerEnvelopeError: the error envelope of a response, if it is one. Only the number and the status word are read. */
internal fun providerEnvelopeError(root: JsonElement?): ProviderEnvelopeException? {
    val error = (root as? JsonObject)?.get("error") as? JsonObject ?: return null
    val code = (error["code"] as? JsonPrimitive)?.intOrNull ?: 0
    val status = (error["status"] as? JsonPrimitive)?.contentOrNull.orEmpty().take(40).filter { it.isLetterOrDigit() || it == '_' }
    return ProviderEnvelopeException(code, status)
}

/** Android ProviderFault, word for word: what kind of failure a provider request ended in, and only what the evidence supports. */
internal enum class ProviderFault(val message: String) {
    Offline("You're offline. Check your connection and try again."),
    Timeout("YouTube Music took too long to answer. Try again."),
    Auth("Your YouTube Music session has expired. Sign in again from Account."),
    RateLimited("YouTube Music is limiting requests. Try again shortly."),
    NotFound("This is not available on YouTube Music."),
    Refused("YouTube Music refused this request."),
    Provider("YouTube Music is having trouble. Try again later."),
    Unknown("YouTube Music could not load this content"),
}

private fun chain(e: Throwable) = generateSequence(e) { it.cause?.takeIf { cause -> cause !== it } }.take(8).toList()
private fun timedOut(e: Throwable) = chain(e).any { it is java.net.SocketTimeoutException || it.javaClass.simpleName.contains("Timeout") }

/**
 * Android classifyProviderFailure: by what was observed, the exception type for the network and the status number for
 * the provider. Offline is the desktop's own wider check ([isOfflineFailure]: a connect timeout and an unresolved
 * address count too). A region restriction is not a class: nothing Riff reads states one.
 */
internal fun classifyProviderFailure(e: Throwable): ProviderFault {
    if (isOfflineFailure(e)) return ProviderFault.Offline
    if (timedOut(e)) return ProviderFault.Timeout
    val links = chain(e)
    if (links.any { it is MusicSessionRefused }) return ProviderFault.Auth
    val status = links.firstNotNullOfOrNull {
        when (it) {
            is ProviderHttpException -> it.status
            is ProviderEnvelopeException -> it.code.takeIf { code -> code > 0 } ?: when (it.status) {
                "UNAUTHENTICATED" -> 401; "PERMISSION_DENIED" -> 403; "NOT_FOUND" -> 404; "RESOURCE_EXHAUSTED" -> 429; else -> null }
            is io.ktor.client.plugins.ResponseException -> it.response.status.value
            else -> null
        }
    } ?: return ProviderFault.Unknown
    return when {
        status == 401 -> ProviderFault.Auth
        status == 403 -> ProviderFault.Refused
        status == 404 || status == 410 -> ProviderFault.NotFound
        status == 429 -> ProviderFault.RateLimited
        status >= 500 -> ProviderFault.Provider
        else -> ProviderFault.Unknown
    }
}

/**
 * Android providerErrorMessage (YouTubeMusicProvider.kt): what a failed page says. Offline and too slow first; then what
 * the provider's own answer supports, in plain words; otherwise the request's own message when it is not an HTTP or host
 * detail, else the general one. Before this the desktop showed the raw exception text ("Catalog HTTP 503").
 */
internal fun providerErrorMessage(e: Throwable): String = when (val fault = classifyProviderFailure(e)) {
    ProviderFault.Offline, ProviderFault.Timeout, ProviderFault.RateLimited, ProviderFault.NotFound, ProviderFault.Refused, ProviderFault.Provider -> fault.message
    else -> e.message?.takeIf { it.isNotBlank() && !it.contains("http", true) && !it.contains("host", true) }?.take(160) ?: ProviderFault.Unknown.message
}
