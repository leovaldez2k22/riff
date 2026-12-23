package com.musicglass.personal.jellyfin

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Watching together: what the server says is done here, and what is done here is told once. */
@OptIn(ExperimentalCoroutinesApi::class)
class JellyfinTogetherTest {
    private val server = StandInServer { when { it.path == "/GetUtcTime" -> Said(200, """{"RequestReceptionTime":"1970-01-01T00:16:40Z","ResponseTransmissionTime":"1970-01-01T00:16:40Z"}""")
        it.path == "/SyncPlay/List" -> Said(200, """[{"GroupId":"g1","GroupName":"Night","Participants":["Ann","Bo"]}]"""); else -> Said(204) } }
    private val groups = JellyfinGroups(JellyfinApi(JellyfinDevice("d", "Phone", "1.0")), JellyfinAccount(JellyfinServer("s1", "Den", server.url, "12.4.0"), "u1", "Ann", false, "token-123456"))
    @After fun stop() = server.close()
    private inner class Screen(val scope: TestScope) : GroupPlayer { override var item: String? = null; override var playing = false; override var loading = false; var at = 0L; var since = 0L; val done = mutableListOf<String>()
        override val placeMs get() = at + if (playing) scope.currentTime - since else 0
        override fun play(item: String, placeMs: Long) { this.item = item; at = placeMs; playing = false; done += "play $item $placeMs" }
        override fun go() { if (!playing) { since = scope.currentTime; playing = true }; done += "go" }
        override fun hold() { at = placeMs; playing = false; done += "hold" }
        override fun move(placeMs: Long) { at = placeMs; since = scope.currentTime; done += "move $placeMs" } }
    private fun asked() = server.asked.map { it.path.substringAfterLast('/') }.also { server.asked.clear() }
    private fun word(text: String) = groupWord(Json.parseToJsonElement(text))

    @Test fun theServersWordsAreRead() {
        assertEquals(GroupWord.Joined(JellyfinGroup("g1", "Night", listOf("Ann"))), word("""{"MessageType":"SyncPlayGroupUpdate","Data":{"Type":"GroupJoined","Data":{"GroupId":"g1","GroupName":"Night","Participants":["Ann"]}}}"""))
        assertEquals(GroupWord.Now("abc", "e1", 5_000, false), word("""{"MessageType":"SyncPlayGroupUpdate","Data":{"Type":"PlayQueue","Data":{"PlayingItemIndex":1,"StartPositionTicks":50000000,"IsPlaying":false,"Playlist":[{"ItemId":"x"},{"ItemId":"a-b-c","PlaylistItemId":"e1"}]}}}"""))
        assertEquals(GroupWord.Do(GroupWord.Act.Go, "e1", 1_000, 2_000), word("""{"MessageType":"SyncPlayCommand","Data":{"Command":"Unpause","PlaylistItemId":"e1","PositionTicks":10000000,"When":"1970-01-01T00:00:02Z"}}"""))
        assertEquals(GroupWord.Alive(60), word("""{"MessageType":"ForceKeepAlive","Data":60}""")); assertNull(word("""{"MessageType":"Sessions","Data":[]}""")); assertNull(word("[]"))
        assertEquals(JellyfinGroup("g1", "Night", listOf("Ann", "Bo")), groups.all().single())
        var at = 990_000L; assertEquals("The server is ten seconds ahead", 9_975L to 50L, groups.clock(1) { at.also { at += 50 } })
    }
    @Test fun theGroupMovesThisPhoneAndThisPhoneTheGroup() = runTest(UnconfinedTestDispatcher()) {
        val screen = Screen(this); val us = JellyfinTogether(backgroundScope, screen, UnconfinedTestDispatcher(testScheduler), { currentTime }); us.sit(groups)
        us.hear(GroupWord.Joined(JellyfinGroup("g1", "Night", listOf("Ann")))); us.hear(GroupWord.People("Bo", true)); assertEquals(listOf("Ann", "Bo"), us.group!!.people)
        us.hear(GroupWord.Now("film", "e1", 5_000, false)); assertEquals("play film 5000", screen.done.last()); screen.loading = true; us.look(); assertTrue(asked().isEmpty()); screen.loading = false; us.look(); assertEquals(listOf("Ready"), asked())
        us.hear(GroupWord.Do(GroupWord.Act.Go, "e1", 5_000, currentTime + 1_000)); assertFalse("It begins when all do", screen.playing); advanceTimeBy(1_001); assertTrue(screen.playing)
        repeat(5) { advanceTimeBy(400); us.look() }; assertTrue("What the group asked for is not told back", asked().isEmpty())
        // The user pauses, moves, and goes on here.
        screen.hold(); us.look(); assertEquals(listOf("Pause"), asked()); screen.move(60_000); us.look(); assertEquals(listOf("Seek"), asked()); screen.go(); us.look(); assertEquals(listOf("Unpause"), asked()); us.look(); assertTrue(asked().isEmpty())
        // Someone else pauses; then this phone has to load.
        us.hear(GroupWord.Do(GroupWord.Act.Hold, "e1", 61_000, currentTime)); assertFalse(screen.playing); assertEquals(61_000L, screen.placeMs); us.look(); assertTrue(asked().isEmpty()); screen.loading = true; us.look(); us.look(); assertEquals(listOf("Buffering"), asked())
        assertTrue("Something else is for everyone", us.share("other", 0)); assertEquals(listOf("SetNewQueue"), asked()); us.leave(); assertNull(us.group); assertEquals(listOf("Leave"), asked()); assertFalse(us.share("film", 0))
    }
}
