package com.musicglass.personal.jellyfin

import com.musicglass.personal.watch.asVideo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A server's TV channels, their guide, recording, and that a tuner is let go. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JellyfinLiveTest {
    private fun program(id: String, from: String, to: String, more: String = "") = """{"Type":"Program","Id":"$id","ChannelId":"c1","Name":"Show $id","StartDate":"2026-12-23T$from:00.0000000Z","EndDate":"2026-12-23T$to:00.0000000Z"$more}"""
    private val server = StandInServer { when {
        it.auth?.contains("Token=\"token-123456\"") != true -> Said(401)
        it.path == "/LiveTv/Channels" -> Said(200, """{"Items":[{"Id":"c1","Name":"One","ChannelNumber":"1","ImageTags":{"Primary":"t"},"CurrentProgram":${program("p1", "09:00", "10:00")}},{"Id":"c2","Name":"Two","ImageTags":{}}]}""")
        it.path == "/LiveTv/Programs" -> Said(200, """{"Items":[${program("p1", "09:00", "10:00")},${program("p2", "10:00", "10:30", ",\"TimerId\":\"t1\"")}]}""")
        it.path == "/LiveTv/Timers/Defaults" -> Said(200, """{"ProgramId":"p2","PrePaddingSeconds":60}""")
        it.path == "/LiveTv/Timers" && it.method == "GET" -> Said(200, """{"Items":[{"Id":"t2","Name":"Late","StartDate":"2026-12-23T22:00:00Z","EndDate":"2026-12-23T23:00:00Z"},{"Id":"t1","Name":"Early","ChannelName":"One","Status":"InProgress","StartDate":"2026-12-23T10:00:00Z","EndDate":"2026-12-23T10:30:00Z"}]}""")
        it.path.startsWith("/LiveTv/Timers") -> Said(204)
        it.path == "/Items/c1/PlaybackInfo" -> Said(200, """{"PlaySessionId":"play1","MediaSources":[{"Id":"m1","LiveStreamId":"live1","TranscodingUrl":"/videos/c1/master.m3u8?a=1&ApiKey=token-123456&b=2"}]}""")
        else -> Said(404) } }
    private val tv = JellyfinLive(JellyfinApi(JellyfinDevice("d", "Phone", "1.0")), JellyfinAccount(JellyfinServer("s1", "Den", server.url, "12.4.0"), "u1", "Ann", false, "token-123456"))
    @After fun stop() = server.close()

    @Test fun channelsSayWhatTheyShowNow() {
        val (one, two) = tv.channels(); assertEquals("jf:s1:c1", one.id); assertTrue(one.picture); assertEquals("Show p1", one.now!!.title); assertNull(two.now); assertFalse(two.picture)
        assertEquals(.25f, one.now!!.part(time("2026-12-23T09:15:00Z")), .001f); assertEquals(1f, one.now!!.part(Long.MAX_VALUE), 0f); one.asVideo().let { assertTrue(it.live); assertEquals("Show p1", it.channel) }; assertEquals(0L, time("nonsense"))
    }
    @Test fun aProgrammeIsRecordedAndNot() {
        val list = tv.programs("c1", time("2026-12-23T09:15:00Z")); assertEquals(listOf(null, "t1"), list.map { it.timer }); assertTrue(server.asked.single().query!!.contains("minEndDate=2026-12-23T09:15:00Z"))
        tv.record("p2"); server.asked.last().let { assertEquals("POST", it.method); assertEquals("/LiveTv/Timers", it.path); assertTrue(it.body.contains("\"PrePaddingSeconds\":60")) }
        tv.unrecord("t1"); server.asked.last().let { assertEquals("DELETE", it.method); assertEquals("/LiveTv/Timers/t1", it.path) }
        assertEquals(listOf("Early" to true, "Late" to false), tv.timers().map { it.title to it.running })
    }
    @Test fun aChannelPlaysInPiecesAndItsTunerIsNamedAtTheEnd() {
        val now = tv.open("c1", jellyfinProfile { true }); assertEquals("${server.url}/videos/c1/master.m3u8?a=1&b=2", now.url); assertTrue(now.converted); assertEquals(JellyfinSession("play1", "m1", "live1"), now.session); assertTrue(server.asked.single().query!!.contains("autoOpenLiveStream=true"))
        val said = JellyfinReport.said("c1", 5, true, now.session).toString(); assertTrue(said, "\"LiveStreamId\":\"live1\"" in said && "\"PlaySessionId\":\"play1\"" in said && "\"PlayMethod\":\"Transcode\"" in said)
    }
}
