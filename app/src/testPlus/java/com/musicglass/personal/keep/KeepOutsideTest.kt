package com.musicglass.personal.keep

import java.io.File
import java.io.IOException
import java.util.concurrent.Executor
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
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

/** A download that ends as a file outside Riff: what is fetched for it, what is not, and that no half file stays. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KeepOutsideTest {
    @get:Rule val files = TemporaryFolder()
    private val here = Executor { it.run() }
    private val store by lazy { KeepStore(files.root, here) }
    private val video = Kept("yt:a", film = true, "A walk", "Someone", seconds = 60, high = 720, source = "UC1")
    private var plans = 0; private var room = Long.MAX_VALUE; private val made = mutableListOf<List<String>>(); private val dropped = mutableListOf<String>(); private val over = mutableListOf<KeepState>()
    private var fill: suspend (Kept, (String) -> Unit, (Float) -> Unit) -> Unit = { _, _, _ -> }
    private var plan: suspend (Kept) -> KeepPlan = { KeepPlan(listOf(poured(KeepStore.SOUND, "sound"), poured(KeepStore.MEDIA, "picture"))) }
    private fun poured(name: String, what: String) = KeepFile(name, "", length = what.length.toLong()) { flowOf(what.toByteArray()) }
    private fun run() = runBlocking { KeepRun(store, OkHttpClient(), { plans++; plan(it) }, { room }, { true }, retryMs = 1, make = { one, from, begun, progress -> made += from.map { it.readText() }; begun("content://half"); fill(one, begun, progress); "content://whole" to 12L }, drop = { dropped += it }).run({ over += it.state }) }

    @Test fun aFileOutsideIsAnEntryOfItsOwn() {
        val out = video.outside(); assertTrue(out.phone); assertEquals("yt:a", out.media); assertEquals("phone:720:yt:a", out.id); assertFalse(out.soundOnly); assertTrue(video.outside(0).soundOnly); assertEquals("yt:a", out.outside(480).media); assertFalse(Kept("jf:s:f", film = true, "Film", "").outside().soundOnly)
        store.add(listOf(out)); assertTrue(run()); val now = store.of(out.id)!!
        assertEquals(KeepState.Done, now.state); assertEquals("content://whole", now.out); assertEquals(12L, now.size); assertEquals(listOf(listOf("picture", "sound")), made); assertEquals(listOf(KeepState.Done), over); assertTrue(dropped.isEmpty())
        // Riff itself has nothing of it, needs no room for it, and still knows it after a new start.
        assertNull(store.media("yt:a")); assertNull(store.media(out.id)); assertNull(store.beside(out.id, KeepStore.SOUND)); assertEquals(listOf(now), KeepStore(files.root, here).all.value)
    }
    @Test fun whatRiffHasIsNotLoadedAgain() {
        store.add(listOf(video)); assertTrue(run()); assertEquals(1, plans); store.add(listOf(video.outside(), video.outside(0), video.outside(1080))); assertTrue(run())
        assertEquals("Only the other height is fetched", 2, plans); assertEquals(listOf(listOf("picture", "sound"), listOf("sound"), listOf("picture", "sound")), made); assertEquals("picture", store.media("yt:a")!!.readText())
    }
    @Test fun aHalfFileIsTakenAwayAndTheVideoIsNotFetchedTwice() {
        fill = { _, _, _ -> throw IOException("full") }; val out = video.outside(); store.add(listOf(out)); assertTrue(run())
        val now = store.of(out.id)!!; assertEquals(KeepState.Failed, now.state); assertEquals(KeepTrouble.File, now.trouble); assertNull(now.out); assertNull(now.saving); assertEquals(listOf("content://half"), dropped)
        fill = { _, _, _ -> }; store.add(listOf(out)); assertTrue(run()); assertEquals(1, plans); assertEquals(KeepState.Done, store.of(out.id)!!.state)
    }
    @Test fun aHalfFileOfAnAppThatWasClosedGoesWithTheNextTry() {
        val out = video.outside(); store.add(listOf(out)); store.change(out.id) { it.copy(out = "content://old", state = KeepState.Running) }; val again = KeepStore(files.root, here); assertEquals(KeepState.Waiting, again.of(out.id)!!.state)
        store.again {}; assertTrue(run()); assertEquals(listOf("content://old"), dropped)
    }
    @Test fun removedWhileItIsWrittenLeavesNothing() {
        fill = { one, _, progress -> store.remove(listOf(one.id)); progress(.5f) }; store.add(listOf(video.outside())); assertTrue(run()); assertTrue(store.all.value.isEmpty()); assertEquals(listOf("content://half"), dropped); assertTrue(over.isEmpty()); assertTrue(files.root.listFiles()!!.isEmpty())
    }
    @Test fun aPausedOneStandsStillAndGoesOn() {
        val out = video.outside(); fill = { one, _, progress -> store.pause(listOf(one.id)); progress(.5f) }; store.add(listOf(out)); assertTrue(run()); assertEquals(KeepState.Paused, store.of(out.id)!!.state)
        assertTrue(run()); assertEquals("Nobody asked for it", 1, plans); assertEquals(KeepState.Paused, KeepStore(files.root, here).of(out.id)!!.state)
        fill = { _, _, _ -> }; store.goOn { it.id == out.id }; assertTrue(run()); assertEquals(KeepState.Done, store.of(out.id)!!.state); assertEquals(1, plans)
    }
    @Test fun aRefusalAndALiveStreamSaySo() {
        plan = { throw KeepRefused(IOException("no")) }; store.add(listOf(video.outside())); assertTrue(run()); assertEquals(KeepTrouble.Refused, store.of(video.outside().id)!!.trouble); assertTrue("It tries a few times", plans > 1); plans = 0
        plan = { throw KeepStopped(KeepTrouble.Live) }; store.add(listOf(video)); assertTrue(run()); assertEquals(KeepTrouble.Live, store.of(video.id)!!.trouble); assertEquals(1, plans); assertEquals(listOf(KeepState.Failed, KeepState.Failed), over)
    }
    @Test fun theRoomIsLookedAtBeforeTheFileIsWritten() {
        plan = { KeepPlan(listOf(KeepFile(KeepStore.MEDIA, "", length = 7) { flow { emit("picture".toByteArray()); room = KeepRun.SPARE } })) }; store.add(listOf(video.outside())); assertTrue(run()); assertEquals(KeepTrouble.Space, store.of(video.outside().id)!!.trouble); assertTrue(made.isEmpty())
    }
    @Test fun howFarItIsCountsTheWritingToo() {
        val out = video.outside().copy(state = KeepState.Running, got = 50, size = 100); assertEquals(40, out.far()); assertEquals(90, out.copy(saving = 50).far()); assertEquals(50, video.copy(state = KeepState.Running, got = 50, size = 100).far())
    }
    @Test fun leftoversAreKnownByNameAndAge() { val day = 86_400_000L; val now = 1_000 * day
        fun file(name: String, old: Long) = File(files.root, name).apply { parentFile!!.mkdirs(); writeText("x"); setLastModified(now - old) }
        file("copy-1", 2 * day); file("copy-2", day / 2); file("clip.part", 2 * day); file("sing-12.raw", 2 * day); file("other", 9 * day); file("audio-cache-v1/a.exo", 9 * day); file("sabr-spool/a", 9 * day); file("m4a_export/new.m4a", day / 2); File(files.root, "m4a_export").setLastModified(now - 3 * day)
        assertEquals(setOf("copy-1", "clip.part", "sing-12.raw"), com.musicglass.personal.leftovers(files.root, now).map { it.name }.toSet())
    }
}
