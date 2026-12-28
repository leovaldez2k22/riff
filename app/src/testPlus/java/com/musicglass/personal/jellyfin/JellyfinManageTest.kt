package com.musicglass.personal.jellyfin

import com.musicglass.personal.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Managing a server from the phone: what is asked, and that nothing else is changed. */
class JellyfinManageTest {
    private var refuse = false
    private val server = StandInServer { when {
        refuse -> Said(403)
        it.method != "GET" -> Said(204)
        it.path == "/System/Info" -> Said(200, """{"ServerName":"Den","Version":"12.4.0","HasPendingRestart":true,"CanSelfRestart":true}""")
        it.path == "/System/Info/Storage" -> Said(200, """{"ProgramDataFolder":{"FreeSpace":5,"UsedSpace":6},"Libraries":[{"Folders":[{"FreeSpace":-1,"UsedSpace":-1},{"FreeSpace":100,"UsedSpace":300}]}]}""")
        it.path == "/Sessions" -> Said(200, """[{"Id":"a1","UserName":"Ann","Client":"Web","DeviceName":"PC"},{"Id":"b2","UserName":"Bo","Client":"TV","DeviceName":"Den TV","SupportsRemoteControl":true,"NowPlayingItem":{"Name":"Pilot","SeriesName":"Show"},"PlayState":{"IsPaused":true,"PlayMethod":"Transcode"}}]""")
        it.path == "/ScheduledTasks" -> Said(200, """[{"Id":"t1","Name":"Clean","State":"Idle","LastExecutionResult":{"Status":"Failed"}},{"Id":"t2","Name":"Scan","State":"Running","CurrentProgressPercentage":41.7}]""")
        it.path == "/Library/VirtualFolders" -> Said(200, """[{"Name":"Films","ItemId":"f1","RefreshStatus":"Active"},{"Name":"Music","ItemId":"f2","RefreshStatus":"Idle"}]""")
        it.path == "/Users" -> Said(200, """[{"Id":"u2","Name":"bo","Policy":{"IsAdministrator":false,"EnableContentDownloading":true,"MaxParentalRating":12}},{"Id":"u1","Name":"Ann","Policy":{"IsAdministrator":true}}]""")
        it.path == "/System/ActivityLog/Entries" -> Said(200, """{"Items":[{"Id":7,"Name":"Bo signed in","Date":"2026-12-23T10:00:00Z","Severity":"Information"}]}""")
        else -> Said(404) } }
    private val manage = JellyfinManage(JellyfinApi(JellyfinDevice("d", "Phone", "1.0")), JellyfinAccount(JellyfinServer("s1", "Den", server.url, "12.4.0"), "u1", "Ann", true, "token-123456"))
    @After fun stop() = server.close()

    @Test fun thePageKnowsHowTheServerIsDoing() = runTest {
        val desk = JellyfinDesk(manage, Dispatchers.Unconfined); desk.readAll(true); assertNull(desk.trouble); desk.state!!.let { assertTrue(it.restartNeeded); assertEquals(100L to 300L, it.free to it.used) }
        desk.guests.first().let { assertEquals("Bo", it.user); assertEquals("Show · Pilot", it.playing); assertTrue(it.paused && it.converted && it.remote) }; assertNull(desk.guests.last().playing)
        assertEquals(listOf(41, null), desk.tasks.map { it.part }); assertTrue(desk.tasks.last().failed); assertEquals(listOf(true, false), desk.folders.map { it.busy }); assertEquals(listOf("Ann", "bo"), desk.people.map { it.name }); assertEquals("Bo signed in", desk.events.single().what)
        refuse = true; assertEquals(JellyfinTrouble.Failed.said(), desk.act { restart() }); assertFalse(desk.busy); assertEquals("What was read stays", 2, desk.guests.size)
        refuse = false; desk.readAll(true); assertNull(desk.act(rests = R.string.jf_is_restarting) { restart() }); refuse = true; desk.readAll(false)
        assertEquals("Its silence was asked for", null, desk.trouble); assertEquals(R.string.jf_is_restarting, desk.away); refuse = false; desk.readAll(false); assertNull("It is back", desk.away)
    }
    @Test fun oneRightIsChangedAndTheOthersStay() {
        val bo = manage.people().last(); manage.allow(bo, JellyfinRight.Downloads, false)
        server.asked.last().let { assertEquals("/Users/u2/Policy", it.path); assertTrue(it.body, "\"EnableContentDownloading\":false" in it.body && "\"MaxParentalRating\":12" in it.body) }
    }
    @Test fun everyButtonAsksForItsOwnThing() {
        val all = listOf<Pair<String, JellyfinManage.() -> Unit>>("POST /Library/Refresh" to { scan() }, "POST /Items/f1/Refresh" to { scan("f1") }, "POST /ScheduledTasks/Running/t1" to { run("t1") }, "DELETE /ScheduledTasks/Running/t1" to { halt("t1") }, "POST /Sessions/b2/Playing/Stop" to { stop("b2") },
            "POST /Sessions/b2/Playing/PlayPause" to { pause("b2") }, "POST /Sessions/b2/Message" to { say("b2", "Dinner", "Ann") }, "POST /Users/New" to { addPerson(" Cy ", "x") }, "POST /System/Restart" to { restart() }, "POST /System/Shutdown" to { shutDown() })
        all.forEach { (asked, work) -> manage.work(); server.asked.last().let { assertEquals(asked, "${it.method} ${it.path}") } }
    }
}
