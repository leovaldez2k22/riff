package com.musicglass.desktop
import org.junit.Test
import java.net.URI
import java.nio.ByteBuffer
import kotlinx.coroutines.runBlocking
import kotlin.test.*
class ScrobbleTransportTest {
    @Test fun destinationsAreExactAndClientHasNoAmbientCookiesAuthenticatorOrRedirects() {
        for(url in listOf("https://api.listenbrainz.org/1/validate-token","https://api.listenbrainz.org/1/submit-listens","https://ws.audioscrobbler.com/2.0/"))assertTrue(scrobbleDestination(URI(url)))
        for(url in listOf("http://api.listenbrainz.org/1/submit-listens","https://evil.example/1/submit-listens","https://user@api.listenbrainz.org/1/submit-listens","https://api.listenbrainz.org:443/1/submit-listens","https://api.listenbrainz.org/1/submit-listens?token=x","https://ws.audioscrobbler.com/2.0/#x"))assertFalse(scrobbleDestination(URI(url)))
        val old=java.net.CookieHandler.getDefault();java.net.CookieHandler.setDefault(java.net.CookieManager())
        try{scrobbleHttpClient().use{client->assertTrue(client.cookieHandler().isEmpty);assertTrue(client.authenticator().isEmpty);assertEquals(java.net.http.HttpClient.Redirect.NEVER,client.followRedirects())}}finally{java.net.CookieHandler.setDefault(old)}
    }
    @Test fun replyBoundCancelsBeforeMoreThan64kBytesAreKept(){var cancelled=false;val body=BoundedMediaBody(64000)
        body.onSubscribe(object:java.util.concurrent.Flow.Subscription{override fun request(n:Long){};override fun cancel(){cancelled=true}})
        body.onNext(listOf(ByteBuffer.wrap(ByteArray(64000))));assertFalse(cancelled);body.onNext(listOf(ByteBuffer.wrap(byteArrayOf(1))));assertTrue(cancelled);assertFails{body.getBody().toCompletableFuture().join()}
    }
    @Test fun malformedSuccessNeverAcknowledgesARowAndNowPlayingOmitsListenTime()=runBlocking {
        val p=scrobbleFixture();assertEquals(setOf(p.id),ListenBrainzClient(FakeScrobbleHttp{_,_->ScrobbleReply(200,"{}")}).submit("fake",listOf(p)).retry)
        val cfg=LastFmConfiguration("fake-key","fake-secret")
        for(body in listOf("{}","{\"scrobbles\":{\"scrobble\":{\"ignoredMessage\":{\"code\":\"garbage\"}}}}"))assertEquals(setOf(p.id),LastFmClient(cfg,FakeScrobbleHttp{_,_->ScrobbleReply(200,body)}).submit("fake-session",listOf(p)).retry)
        val http=FakeScrobbleHttp{_,_->ScrobbleReply(200,"{\"status\":\"ok\"}")};ListenBrainzClient(http).nowPlaying("fake-token",p)
        assertTrue(http.sent.single().second!!.contains("playing_now"));assertFalse(http.sent.single().second!!.contains("listened_at"));assertEquals("Token fake-token",http.headers.single()["Authorization"])
    }
}
