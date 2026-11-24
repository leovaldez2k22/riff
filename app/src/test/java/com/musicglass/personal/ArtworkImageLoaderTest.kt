package com.musicglass.personal

import okhttp3.OkHttpClient
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * C3-05: Coil asked for its network fetcher once per distinct artwork URL, and the factory built a new OkHttpClient in
 * that request. Each one brought its own dispatcher, connection pool, route database and DNS cache, so a Home or Search
 * screen made tens of TLS handshakes and thread pools and reused none of them. The factory now hands back one client.
 */
class ArtworkImageLoaderTest {
    @Test fun everyArtworkFetchSharesOneClient() {
        val first = artworkCallFactory()
        val second = artworkCallFactory()
        assertSame("the same client, not a new one per artwork", first, second)
        assertSame(artworkHttpClient, first)
        assertSame("and the artwork client is an OkHttpClient", OkHttpClient::class.java, first.javaClass)
    }
}
