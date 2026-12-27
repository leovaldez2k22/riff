package com.musicglass.personal

import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.toByteArray
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A stream that YouTube moved to a server that does not answer carries on where it began. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [36])
class SabrServersTest {
    private val asked = CopyOnWriteArrayList<String>(); private val said = CopyOnWriteArrayList<String>()
    private var clock = 1_000L; private val client = SabrServers.client()
    private val home = serve("127.0.0.1"); private val other = serve("127.0.0.3"); private val gone = serve("127.0.0.2").also { it.close() }
    private val homeUrl = "http://127.0.0.1:${home.localPort}/play?id=home&sig=a%2Cb"
    private val goneUrl = "http://127.0.0.2:${gone.localPort}/play?id=moved&rn=7"; private val otherUrl = "http://127.0.0.3:${other.localPort}/play?id=other"

    private fun serve(at: String) = ServerSocket(0, 50, InetAddress.getByName(at)).also { server ->
        Thread { while (!server.isClosed) { val socket = try { server.accept() } catch (_: Exception) { break }
            Thread { runCatching { socket.use { val input = it.getInputStream().bufferedReader(Charsets.ISO_8859_1); val out = it.getOutputStream()
                while (true) { val line = input.readLine() ?: return@use; val length = generateSequence { input.readLine()?.takeIf(String::isNotEmpty) }.firstOrNull { h -> h.startsWith("content-length", true) }?.substringAfter(':')?.trim()?.toInt() ?: 0
                    // The headers are read to their end, then the body.
                    while (input.readLine().orEmpty().isNotEmpty()) Unit; val body = CharArray(length).also { b -> var got = 0; while (got < length) got += input.read(b, got, length - got) }.concatToString()
                    asked += "$at ${line.split(' ')[1]} $body"
                    // An answer that breaks off: more is promised than comes.
                    if ("half" in line) { out.write("HTTP/1.1 200 OK\r\nContent-Length: 50\r\n\r\nab".toByteArray()); out.flush(); Thread.sleep(9_000); return@use }
                    out.write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\nok".toByteArray()); out.flush() } } } }.apply { isDaemon = true }.start() } }.apply { isDaemon = true }.start() }

    @Before fun begin() { SabrServers.forget(); SabrServers.now = { clock }; SabrServers.says = { said += it } }
    @After fun end() { SabrServers.forget(); SabrServers.now = android.os.SystemClock::elapsedRealtime; SabrServers.says = {}; home.close(); other.close(); client.close() }

    private fun ask(vararg urls: String) = runBlocking { SabrServers.stream(client, homeUrl) { own -> flow { urls.forEachIndexed { n, url -> emit(own.preparePost(url) { setBody(if ("same" in url) "part" else "part $n") }.execute { answer -> answer.bodyAsChannel().toByteArray().decodeToString() }) } } }.toList() }

    @Test fun aServerThatIsGoneIsLeftForTheFirstOne() {
        assertEquals(listOf("ok", "ok", "ok"), ask(homeUrl, goneUrl, goneUrl))
        assertEquals("Its question, its own address and the request's number", listOf("127.0.0.1 /play?id=home&sig=a%2Cb part 0") + List(2) { "127.0.0.1 /play?id=home&sig=a%2Cb&rn=7&fallback_count=1 part ${it + 1}" }, asked.toList())
        assertTrue(SabrServers.isSilent("127.0.0.2")); assertEquals(1, said.count { "silent" in it }); assertFalse("No address is noted", said.any { "127" in it })
        asked.clear(); val from = System.nanoTime(); ask(goneUrl); assertTrue("The next stream does not try it", System.nanoTime() - from < 1_500_000_000); assertEquals(1, asked.size)
        clock += SabrServers.SILENT_FOR_MS; assertFalse("Later it gets another chance", SabrServers.isSilent("127.0.0.2"))
    }
    @Test fun aServerThatAnswersKeepsTheStream() { assertEquals(listOf("ok", "ok"), ask(homeUrl, otherUrl)); assertTrue(asked[1].startsWith("127.0.0.3 /play?id=other")); assertFalse(SabrServers.isSilent("127.0.0.3")) }
    @Test fun aFirstServerThatOnlyLeadsBackIsNotAskedForEver() { try { ask(homeUrl, "$goneUrl&same", "$goneUrl&same"); fail("Only a fresh address helps") } catch (_: NoServerAnswers) { }
        assertEquals("Once as the first, once standing in", 2, asked.size); assertTrue(SabrServers.isSilent("127.0.0.2")); assertFalse(SabrServers.isSilent("127.0.0.1")) }
    @Test fun aSilentServerThatIsBackIsTakenAgain() { SabrServers.passBy("127.0.0.3"); assertEquals(listOf("ok", "ok", "ok"), ask("$otherUrl&same", "$otherUrl&same", otherUrl))
        assertEquals("The first one stands in once, then only the other will do", listOf("127.0.0.1", "127.0.0.3", "127.0.0.3"), asked.map { it.substringBefore(' ') }); assertFalse(SabrServers.isSilent("127.0.0.3")) }
    @Test fun aFreshAddressRulesNobodyOut() = assertEquals(RecoveryClass.ProviderUnavailable, classifyFault("ERROR_CODE_IO_UNSPECIFIED", listOf(java.io.IOException(), NoServerAnswers()), FaultSource.Provider, online = true, sessionExpired = false).kind)
    @Test fun theSecondServerIsTheOneTheAddressNames() {
        fun second(url: String) = SabrServers.second(io.ktor.http.Url(url))?.toString()
        assertEquals("https://rr3---sn-bbb-222.googlevideo.com/videoplayback?mn=sn-aaa111%2Csn-bbb-222&fvip=3&sig=x%2Cy", second("https://rr5---sn-aaa111.googlevideo.com/videoplayback?mn=sn-aaa111%2Csn-bbb-222&fvip=3&sig=x%2Cy"))
        for (none in listOf("https://rr5---sn-aaa111.googlevideo.com/videoplayback?mn=sn-aaa111&fvip=3", "https://rr5---sn-aaa111.googlevideo.com/videoplayback?mn=sn-aaa111%2Csn-bbb-222", "https://rr5---sn-aaa111.googlevideo.com/videoplayback?mn=sn-aaa111%2Cevil.example%2F&fvip=3", "https://example.org/videoplayback?mn=sn-a%2Csn-b&fvip=3")) assertEquals(null, second(none))
    }
    @Test fun withoutAnyConnectionNoServerIsBlamed() { home.close()
        try { ask(goneUrl); fail("Nothing answers") } catch (error: java.io.IOException) { assertFalse("The connection may come back: the usual retries stay", error is NoServerAnswers) }
        assertFalse(SabrServers.isSilent("127.0.0.2")) }
    @Test fun aServerThatFallsSilentInTheMiddleIsPassedByNextTime() { try { ask("$otherUrl&half"); fail("It broke off") } catch (_: java.io.IOException) { }
        assertTrue(SabrServers.isSilent("127.0.0.3")); assertEquals(listOf("ok"), ask(otherUrl)); assertTrue(asked.last().startsWith("127.0.0.1")) }
}
