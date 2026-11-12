package com.musicglass.desktop

import java.net.URI
import java.net.http.HttpRequest
import java.nio.ByteBuffer
import java.util.concurrent.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Test
import kotlin.test.*

internal fun replayRequestText(request:HttpRequest):String {
    val out=java.io.ByteArrayOutputStream();val done=CompletableFuture<Unit>()
    request.bodyPublisher().orElseThrow().subscribe(object:java.util.concurrent.Flow.Subscriber<ByteBuffer>{
        override fun onSubscribe(s:java.util.concurrent.Flow.Subscription){s.request(Long.MAX_VALUE)}
        override fun onNext(value:ByteBuffer){val bytes=ByteArray(value.remaining());value.get(bytes);out.write(bytes)}
        override fun onError(t:Throwable){done.completeExceptionally(t)}
        override fun onComplete(){done.complete(Unit)}
    });done.get(5,TimeUnit.SECONDS);return out.toString(Charsets.UTF_8)
}
class ReplayHttpTest {
    @Test fun exactAnonymousWebPostHasOnlyAndroidFieldsAndNoProviderOrAmbientCookies() {
        val old=java.net.CookieHandler.getDefault();java.net.CookieHandler.setDefault(java.net.CookieManager())
        try {val client=replayHttpClient();try{
            assertTrue(client.cookieHandler().isEmpty);assertTrue(client.authenticator().isEmpty);assertEquals(java.net.http.HttpClient.Redirect.NEVER,client.followRedirects())
            val request=replayRequest("Ab-_12345cd");assertEquals("POST",request.method());assertEquals(REPLAY_ENDPOINT,request.uri())
            assertTrue(request.headers().allValues("Cookie").isEmpty());assertTrue(request.headers().allValues("Authorization").isEmpty())
            assertEquals("https://www.youtube.com",request.headers().firstValue("Origin").orElseThrow())
            val body=Json.parseToJsonElement(replayRequestText(request)).jsonObject
            assertEquals(setOf("context","videoId"),body.keys);assertEquals("Ab-_12345cd",body.getValue("videoId").jsonPrimitive.content)
            val fields=body.getValue("context").jsonObject.getValue("client").jsonObject
            assertEquals(mapOf("clientName" to "WEB","clientVersion" to "2.20251015.01.00","hl" to "en","gl" to "US"),fields.mapValues{it.value.jsonPrimitive.content})
        }finally{client.shutdownNow()}}finally{java.net.CookieHandler.setDefault(old)}
        for(uri in listOf("http://www.youtube.com/youtubei/v1/next?prettyPrint=false","https://evil.example/youtubei/v1/next?prettyPrint=false","https://www.youtube.com:443/youtubei/v1/next?prettyPrint=false","https://user@www.youtube.com/youtubei/v1/next?prettyPrint=false","https://www.youtube.com/youtubei/v1/next?prettyPrint=false#extra","https://www.youtube.com/youtubei/v1/player?prettyPrint=false"))assertFalse(replayDestination(URI(uri)))
    }
    @Test fun nonSuccessAndOversizedRepliesGiveNoAnswer():Unit=runBlocking {
        ReplayNextHttp{ReplayReply(200,ByteArray(4000001))}.use{assertNull(it.read("Ab-_12345cd"))}
        ReplayNextHttp{ReplayReply(302,"redirect".toByteArray())}.use{assertNull(it.read("Ab-_12345cd"))}
        ReplayNextHttp{ReplayReply(200,"{}".toByteArray())}.use{assertEquals("{}",it.read("Ab-_12345cd"))}
    }
    @Test fun streamingBoundCancelsAtFourMillionBytes(){
        var cancelled=false;val body=BoundedMediaBody(REPLAY_RESPONSE_LIMIT)
        body.onSubscribe(object:java.util.concurrent.Flow.Subscription{override fun request(n:Long){};override fun cancel(){cancelled=true}})
        body.onNext(listOf(ByteBuffer.wrap(ByteArray(4000000))));assertFalse(cancelled)
        body.onNext(listOf(ByteBuffer.wrap(byteArrayOf(1))));assertTrue(cancelled);assertFails{body.getBody().toCompletableFuture().join()}
    }
}
