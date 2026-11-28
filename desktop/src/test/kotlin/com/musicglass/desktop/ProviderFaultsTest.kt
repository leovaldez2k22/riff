package com.musicglass.desktop

import com.musicglass.data.PageState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.Rule
import org.junit.Test
import kotlin.test.*

/** Parity register, ProviderContracts.kt: provider failures classified as Android's ProviderFault, and shown in its words. */
class ProviderFaultsTest {
    @get:Rule internal val hosts = DesktopHostTestFixture()

    @Test fun failuresAreClassifiedByWhatWasObserved() {
        assertEquals(ProviderFault.Offline, classifyProviderFailure(RuntimeException(java.net.UnknownHostException("music.youtube.com"))))
        assertEquals(ProviderFault.Offline, classifyProviderFailure(java.net.ConnectException()))
        assertEquals(ProviderFault.Timeout, classifyProviderFailure(java.net.SocketTimeoutException()))
        assertEquals(ProviderFault.Auth, classifyProviderFailure(MusicSessionRefused()))
        assertEquals(ProviderFault.Auth, classifyProviderFailure(ProviderHttpException(401)))
        assertEquals(ProviderFault.Refused, classifyProviderFailure(ProviderHttpException(403)))
        assertEquals(ProviderFault.NotFound, classifyProviderFailure(ProviderHttpException(404)))
        assertEquals(ProviderFault.NotFound, classifyProviderFailure(ProviderHttpException(410)))
        assertEquals(ProviderFault.RateLimited, classifyProviderFailure(IllegalStateException("wrapped", ProviderHttpException(429))))
        assertEquals(ProviderFault.Provider, classifyProviderFailure(ProviderHttpException(503)))
        assertEquals(ProviderFault.Unknown, classifyProviderFailure(ProviderHttpException(400)))
        assertEquals(ProviderFault.Unknown, classifyProviderFailure(IllegalStateException("no status here")))
        assertEquals(ProviderFault.Refused, classifyProviderFailure(ProviderEnvelopeException(0, "PERMISSION_DENIED")))
        assertEquals(ProviderFault.RateLimited, classifyProviderFailure(ProviderEnvelopeException(0, "RESOURCE_EXHAUSTED")))
        assertEquals(ProviderFault.Provider, classifyProviderFailure(ProviderEnvelopeException(500, "INTERNAL")))
    }

    @Test fun theEnvelopeIsReadOnlyForItsNumberAndStatusWord() {
        val found = providerEnvelopeError(Json.parseToJsonElement("""{"error":{"code":403,"status":"PERMISSION_DENIED<script>","message":"secret"}}"""))
        assertEquals(403, found?.code); assertEquals("PERMISSION_DENIEDscript", found?.status)
        assertNull(providerEnvelopeError(Json.parseToJsonElement("""{"contents":{}}""")))
        assertNull(providerEnvelopeError(null))
    }

    @Test fun messagesAreAndroidsAndNeverAnHttpOrHostDetail() {
        assertEquals("You're offline. Check your connection and try again.", providerErrorMessage(java.net.UnknownHostException("music.youtube.com")))
        assertEquals("YouTube Music is having trouble. Try again later.", providerErrorMessage(ProviderHttpException(502, "Catalog")))
        assertEquals("This is not available on YouTube Music.", providerErrorMessage(ProviderHttpException(404, "Catalog")))
        assertEquals("YouTube Music could not load this content", providerErrorMessage(ProviderHttpException(400, "Catalog")))
        assertEquals("YouTube Music could not load this content", providerErrorMessage(IllegalStateException("Unable to resolve host x")))
        assertEquals("Provider response is not JSON", providerErrorMessage(IllegalStateException("Provider response is not JSON")))
    }

    @Test fun aFailedCatalogPageSaysWhatWentWrongInPlainWords() = runBlocking {
        val host = hosts.create(catalogGateway = { throw ProviderHttpException(503, "Catalog") })
        host.dispatch(DesktopCommand.BrowseProvider("MPREfailing"))
        val failed = withTimeout(10_000) { host.state.first { it.catalogPage is PageState.Failed } }.catalogPage as PageState.Failed
        assertEquals("YouTube Music is having trouble. Try again later.", failed.message)
        assertFalse(failed.offline)
    }
}
