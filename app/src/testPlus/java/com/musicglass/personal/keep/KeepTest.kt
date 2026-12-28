package com.musicglass.personal.keep

import com.musicglass.personal.jellyfin.asTrack

import java.util.concurrent.Executor
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What is kept on the phone from a server: how it is fetched, goes on after a break, and is found again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KeepTest {
    @get:Rule val files = TemporaryFolder()
    private val here = Executor { it.run() }
    private val store by lazy { KeepStore(files.root, here) }
    private val asked = mutableListOf<String>()
    private var answer: (Request) -> Response = { said(it, 200, WHOLE) }
    private var room = Long.MAX_VALUE; private var online = true
    private val http = OkHttpClient.Builder().addInterceptor(Interceptor { asked += "${it.request().url.encodedPath} ${it.request().header("Range").orEmpty()}".trim(); answer(it.request()) }).build()
    private fun said(to: Request, code: Int, text: String, length: Long = text.length.toLong()) = Response.Builder().request(to).protocol(Protocol.HTTP_1_1).code(code).message("Said")
        .body(object : ResponseBody() { override fun contentLength() = length; override fun contentType(): MediaType? = null; override fun source() = Buffer().writeUtf8(text) }).build()
    private fun run(vararg more: KeepFile, allowed: (Kept) -> Boolean = { true }) = runBlocking { KeepRun(store, http, { KeepPlan(listOf(KeepFile(KeepStore.MEDIA, "http://den/file")) + more, mapOf("Authorization" to "x"), listOf(KeptWords("words-0.vtt", "en", "English", true))) }, { room }, { online }, allowed, retryMs = 1).run() }
    private val song = Kept("jf:s:a", film = false, "A song", "A band", "An album", 60)

    @Test fun aBrokenTransferGoesOnWhereItStopped() {
        var first = true
        answer = { if (it.url.encodedPath != "/file") said(it, 404, "") else if (first) { first = false; said(it, 200, WHOLE.take(4), 10) } else said(it, 206, WHOLE.drop(4)) }
        store.add(listOf(song)); assertTrue(run(KeepFile("words-0.vtt", "http://den/words", needed = false)))
        assertEquals(WHOLE, store.media(song.id)!!.readText()); assertEquals(listOf("/file", "/file bytes=4-", "/words"), asked); val now = store.of(song.id)!!
        assertEquals(KeepState.Done, now.state); assertEquals(10L, now.size); assertEquals(100, now.part); assertTrue("Subtitles that did not come are not listed", now.words.isEmpty())
        // The list is the same after the app starts again, and what is done is not fetched twice.
        assertEquals(listOf(now), KeepStore(files.root, here).all.value); store.add(listOf(song)); assertTrue(run()); assertEquals(3, asked.size); assertEquals("A band", now.asTrack().artist); assertEquals(60_000L, now.asTrack().durationMs)
    }
    @Test fun whatCannotBeHadSaysWhyAndCanBeTriedAgain() {
        answer = { said(it, 403, "") }; store.add(listOf(song, song.copy(id = "jf:s:b"))); assertTrue(run()); assertEquals(listOf(KeepTrouble.Refused, KeepTrouble.Refused), store.all.value.map { it.trouble }); assertEquals(2, asked.size); assertNull(store.media(song.id))
        room = KeepRun.SPARE; answer = { said(it, 200, WHOLE) }; store.add(listOf(song)); assertTrue(run()); assertEquals(KeepTrouble.Space, store.of(song.id)!!.trouble)
        room = Long.MAX_VALUE; answer = { said(it, 500, "") }; store.add(listOf(song)); assertTrue(run()); assertEquals(KeepTrouble.Server, store.of(song.id)!!.trouble)
        answer = { said(it, 200, WHOLE) }; store.add(listOf(song)); assertTrue(run()); assertEquals(KeepState.Done, store.of(song.id)!!.state); assertNull(store.of(song.id)!!.trouble)
    }
    @Test fun withoutAConnectionItWaits() {
        online = false; answer = { throw java.io.IOException("gone") }; store.add(listOf(song)); assertFalse(run()); assertEquals(KeepState.Waiting, store.of(song.id)!!.state)
        online = true; answer = { said(it, 200, WHOLE) }; store.add(listOf(song.copy(id = "jf:s:f", film = true)))
        assertFalse("A film waits for Wi-Fi", run(allowed = { !it.film })); assertEquals(KeepState.Done, store.of(song.id)!!.state); assertEquals(KeepState.Waiting, store.of("jf:s:f")!!.state)
    }
    @Test fun whatIsRemovedIsGone() {
        store.add(listOf(song, song.copy(id = "jf:t:c"))); assertTrue(run()); store.removeOf("jf:s:"); assertNull(store.media(song.id)); assertFalse(store.folder(song.id).exists()); assertEquals(listOf("jf:t:c"), store.all.value.map { it.id })
        store.change("jf:t:c") { it.copy(placeMs = 5_000, unsent = true) }; val again = KeepStore(files.root, here).all.value.single(); assertEquals(5_000L, again.placeMs); assertTrue(again.unsent); store.remove(listOf("jf:t:c")); assertTrue(files.root.listFiles()!!.isEmpty())
    }
    /** YouTube: the picture in pieces of a certain length, the sound poured out, and new addresses once one is refused. */
    @Test fun aVideoIsKeptAsPictureAndSoundAndAnOldAddressIsAskedForAgain() {
        val plans = mutableListOf<String>(); var broken = 0; val at = { "http://den/v${plans.size}" }
        answer = { if (it.url.encodedPath == "/v1") said(it, 403, "") else { val (from, to) = it.url.queryParameter("range")!!.split("-").map(String::toInt); said(it, 200, WHOLE.substring(from, minOf(to + 1, WHOLE.length))) } }
        val video = song.copy(id = "yt:a", film = true, high = 720, source = "UC1"); store.add(listOf(video))
        assertTrue(runBlocking { KeepRun(store, http, { plans += it.id; KeepPlan(listOf(KeepFile(KeepStore.SOUND, "", length = 4) { kotlinx.coroutines.flow.flowOf("so".toByteArray(), "nd".toByteArray()) }, KeepFile(KeepStore.MEDIA, at(), headers = mapOf("User-Agent" to "x"), ranged = true, length = 10))) { broken++ } }, { room }, { online }, retryMs = 1).run() })
        assertEquals(2, plans.size); assertEquals(1, broken); assertEquals(WHOLE, store.media(video.id)!!.readText()); assertEquals("sond", store.beside(video.id, KeepStore.SOUND)!!.readText())
        val now = KeepStore(files.root, here).all.value.single(); assertEquals(14L, now.size); assertEquals(720, now.high); assertEquals("UC1", now.source)
    }
    @Test fun aPouredFileCutShortIsNotKept() {
        store.add(listOf(song)); assertTrue(runBlocking { KeepRun(store, http, { KeepPlan(listOf(KeepFile(KeepStore.MEDIA, "", length = 9) { kotlinx.coroutines.flow.flowOf("four".toByteArray()) })) }, { room }, { online }, retryMs = 1).run() })
        assertEquals(KeepState.Failed, store.of(song.id)!!.state); assertNull(store.media(song.id))
    }
    /** The phone may be switched off while the note of a file is written: what nobody can name any more must not stay behind. */
    @Test fun aFileWithoutItsNoteIsCleared() {
        store.add(listOf(song, song.copy(id = "jf:s:b"))); assertTrue(run()); java.io.File(store.folder(song.id), "about.json").writeText("")
        assertEquals(listOf("jf:s:b"), KeepStore(files.root, here).all.value.map { it.id }); assertFalse(store.folder(song.id).exists())
    }
    @Test fun oneButtonStandsForAWholeAlbum() {
        val kept = listOf(song.copy(state = KeepState.Done), song.copy(id = "b", state = KeepState.Running, got = 5, size = 10)).associateBy { it.id }
        KeepSum.of(listOf(song.id, "b", "c"), kept).let { assertEquals(1, it.done); assertEquals(1, it.moving); assertEquals(3, it.of); assertFalse(it.whole) }
        assertEquals(50, KeepSum.of(listOf("b"), kept).part); assertTrue(KeepSum.of(listOf(song.id), kept).whole); assertFalse(KeepSum.of(emptyList(), kept).whole)
        assertEquals(KeepTrouble.Space, KeepSum.of(listOf("d"), mapOf("d" to song.copy(state = KeepState.Failed, trouble = KeepTrouble.Space))).trouble)
    }
    private companion object { const val WHOLE = "0123456789" }
}
