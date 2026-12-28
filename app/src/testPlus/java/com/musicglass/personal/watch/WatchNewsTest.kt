package com.musicglass.personal.watch

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Which new videos a phone tells of, from made-up lists. Nothing here reaches YouTube. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchNewsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val day = 86_400_000L; private val now = 1_800_000_000_000L
    private fun id(n: Int) = "video" + "$n".padStart(6, '0')
    private fun bell(since: Long = now - day, seen: List<String> = emptyList(), looked: Long = 0) = Bell("UC1", "Boats", null, "me", since, seen, looked)
    @Before fun clean() { context.getSharedPreferences("watch_bells", Context.MODE_PRIVATE).edit().clear().commit() }

    private fun entry(id: String, title: String, at: String, short: Boolean = false) = """<entry><id>yt:video:$id</id><yt:videoId>$id</yt:videoId><title>$title</title><link rel="alternate" href="https://www.youtube.com/${if (short) "shorts/$id" else "watch?v=$id"}"/><published>$at</published><media:group><media:title>$title</media:title></media:group></entry>"""
    private fun list(vararg entries: String, before: String = "") = """<?xml version="1.0" encoding="UTF-8"?>$before<feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns:media="http://search.yahoo.com/mrss/" xmlns="http://www.w3.org/2005/Atom"><title>Boats</title>${entries.joinToString("")}</feed>"""

    @Test fun aListIsRead() {
        val all = readUploads(list(entry(id(1), "Knots &amp; ropes", "2026-12-24T10:00:00+00:00"), entry(id(2), "Quick", "2026-12-23T10:00:00+00:00", short = true), entry("odd", "Bad id", "x")))
        assertEquals(listOf(id(1), id(2)), all.map { it.id }); assertEquals("Knots & ropes", all[0].title); assertEquals(java.time.Instant.parse("2026-12-24T10:00:00Z").toEpochMilli(), all[0].at); assertFalse(all[0].short); assertTrue(all[1].short)
    }
    @Test fun aListThatBringsEntitiesOrIsNoneIsLeftAlone() {
        assertEquals(emptyList<Upload>(), readUploads(list(entry(id(1), "&x;", "2026-12-24T10:00:00+00:00"), before = """<!DOCTYPE feed [<!ENTITY x SYSTEM "file:///etc/hosts">]>""")))
        listOf("", "<html><body>", "{}", "<feed><entry>").forEach { assertEquals(it, emptyList<Upload>(), readUploads(it)) }
    }
    @Test fun onlyWhatCameAfterTheBellIsNewAndOnlyOnce() {
        val all = listOf(Upload(id(3), "New", now - 1000), Upload(id(2), "Earlier today", now - 2000), Upload(id(1), "Before the bell", now - 2 * day))
        val (fresh, after) = newsOf(bell(), all, now); assertEquals("oldest first", listOf(id(2), id(3)), fresh.map { it.id }); assertEquals(now, after.looked)
        assertEquals(emptyList<Upload>(), newsOf(after, all, now + 1).first)
        assertEquals("a phone that was off for weeks does not ring for old ones", emptyList<Upload>(), newsOf(bell(since = now - 30 * day), listOf(Upload(id(4), "Old", now - 8 * day)), now).first)
    }
    @Test fun aListWithoutTimesOnlyCountsFromItsSecondLook() {
        val (first, after) = newsOf(bell(), listOf(Upload(id(1), "A", 0)), now); assertEquals(emptyList<Upload>(), first)
        assertEquals("what stands below the known one is old", listOf(id(2)), newsOf(after, listOf(Upload(id(2), "B", 0), Upload(id(1), "A", 0), Upload(id(9), "Long ago", 0)), now + 1).first.map { it.id })
        assertEquals(emptyList<Upload>(), newsOf(after, listOf(Upload(id(5), "None of it known", 0)), now + 1).first)
    }
    @Test fun whatIsKnownDoesNotGrowForever() { var one = bell(); repeat(20) { round -> one = newsOf(one, List(15) { Upload(id(round * 15 + it), "V", now) }, now).second }; assertEquals(60, one.seen.size); assertTrue(id(299) in one.seen) }

    private fun bells(vararg ids: String) = WatchBells(context).apply { ids.forEach { set("me", WatchChannel(it, it), true, now - day) } }
    @Test fun bellsAreKeptPerOwnerAndForgottenWhenTurnedOff() {
        val all = bells("UC1"); assertTrue(all.rings("me", "UC1")); assertFalse(all.rings("other", "UC1")); all.set("other", WatchChannel("UC1", "Boats", "face"), true, now)
        all.looked(all.all[0].copy(tag = "t", seen = listOf(id(1)))); val again = WatchBells(context).all; assertEquals(all.all, again); assertEquals("t", again[0].tag); assertNull(again[1].tag); assertEquals("face", again[1].face)
        val gone = all.all[0]; all.set("me", WatchChannel("UC1", "Boats"), false); all.looked(gone); assertFalse(all.rings("me", "UC1")); assertTrue(all.rings("other", "UC1"))
    }
    @Test fun aRoundTellsOfNewOnesLeavesShortsOutWhereTheyAreHiddenAndWaitsForWhatHasNotBegun() = runBlocking {
        val all = bells("UC1"); var kind = UploadKind.Waits; val told = mutableListOf<Pair<String, UploadKind>>()
        val round = NewsRound(all, { Look.Found(listOf(Upload(id(1), "Live later", now - 5), Upload(id(2), "Short", now - 4, short = true), Upload(id(3), "Other", now - 3)), "t", null) }, { if (it == id(1)) kind else UploadKind.Video }, shorts = false) { now }
        val tell: suspend (Bell, List<Pair<Upload, UploadKind>>) -> Unit = { _, new -> told += new.map { it.first.id to it.second } }
        round.run("me", tell); assertEquals(listOf(id(3) to UploadKind.Video), told); assertNull("or the next look would hear of no change", all.all[0].tag)
        told.clear(); round.run("me", tell); assertTrue(told.isEmpty()); kind = UploadKind.Live; round.run("me", tell); assertEquals(listOf(id(1) to UploadKind.Live), told); assertEquals("t", all.all[0].tag)
        told.clear(); round.run("me", tell); round.run("other", tell); assertTrue(told.isEmpty())
    }
    @Test fun aRefusalEndsTheRoundAndTheNextOnesWaitLongerEachTime() = runBlocking {
        val all = bells("UC1", "UC2", "UC3", "UC4", "UC5"); var at = now; var asked = 0; val round = NewsRound(all, { asked++; Look.Refused }, { UploadKind.Video }, true) { at }
        round.run("me") { _, _ -> error("told") }; assertEquals(3, asked); val first = all.rests.second; round.run("me") { _, _ -> }; assertEquals("it rests", 3, asked)
        at = all.rests.first; round.run("me") { _, _ -> }; assertEquals(6, asked); assertEquals(first * 2, all.rests.second); repeat(9) { at = all.rests.first; round.run("me") { _, _ -> } }; assertEquals(2 * day, all.rests.second)
    }

    private fun extras(answer: (Request) -> Pair<Int, String>, seen: MutableList<Request> = mutableListOf()) = WatchExtras(client = OkHttpClient.Builder().addInterceptor { chain -> seen += chain.request(); val (code, body) = answer(chain.request())
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("").header("ETag", "e1").body(body.toResponseBody()).build() }.build())
    @Test fun aLookIsAnonymousAndSaysWhatItKnows() = runBlocking {
        val seen = mutableListOf<Request>(); val outside = extras({ 200 to list(entry(id(1), "A", "2026-12-24T10:00:00+00:00")) }, seen); val found = outside.uploads(bell().copy(tag = "e0", changed = "Thu")) as Look.Found
        assertEquals("e1", found.tag); assertEquals(id(1), found.uploads.single().id); val one = seen.single(); assertEquals("/feeds/videos.xml", one.url.encodedPath); assertEquals("UC1", one.url.queryParameter("channel_id")); assertEquals("e0", one.header("If-None-Match")); assertEquals("Thu", one.header("If-Modified-Since")); assertNull(one.header("Cookie")); assertNull(one.header("Authorization"))
        assertEquals(Look.Same, extras({ 304 to "" }).uploads(bell())); assertEquals(Look.Refused, extras({ 429 to "" }).uploads(bell()))
    }
    @Test fun whereTheListIsGoneTheChannelsOwnIsRead() = runBlocking {
        val seen = mutableListOf<Request>(); val page = """{"contents":{"items":[{"playlistVideoRenderer":{"videoId":"${id(7)}","title":{"runs":[{"text":"Sail"}]}}}]}}"""
        val outside = extras({ if ("feeds" in it.url.encodedPath) 503 to "" else 200 to page }, seen); val found = outside.uploads(bell()); assertEquals("browse", seen.last().url.pathSegments.last())
        if (found is Look.Found) assertEquals(listOf(Upload(id(7), "Sail", 0)), found.uploads) else assertEquals(Look.Missed, found); assertEquals(Look.Missed, extras({ 503 to "" }).uploads(bell()))
    }
}
