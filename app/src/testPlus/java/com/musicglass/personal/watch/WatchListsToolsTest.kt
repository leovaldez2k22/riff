package com.musicglass.personal.watch

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.keep.KeepRules
import com.musicglass.personal.keep.KeepState
import com.musicglass.personal.keep.KeepStore
import com.musicglass.personal.keep.Kept
import java.io.File
import java.util.concurrent.Executor
import kotlinx.coroutines.runBlocking
import org.junit.After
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

/** Playlists, the queue and downloads: the rules behind their tools, without a screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchListsToolsTest {
    @get:Rule val files = TemporaryFolder()
    private val store = WatchStore(ApplicationProvider.getApplicationContext<Context>(), null)
    private val here = Executor { it.run() }
    @After fun shut() = store.close()
    private fun id(n: Int) = "$n".padStart(11, 'v')
    private fun video(n: Int, title: String = "Title $n", channel: String = "Channel", seconds: Int = 600, age: String = "") = WatchVideo(id(n), title, channel, seconds = seconds, age = age)

    @Test fun severalAreChosenInTheOrderTheyWereTapped() {
        val picks = WatchPicks()
        assertFalse(picks.turn(video(1)))
        picks.begin(video(1)); picks.turn(video(3)); picks.turn(video(2))
        assertEquals(listOf(id(1), id(3), id(2)), picks.videos.map { it.id })
        picks.turn(video(3)); assertEquals(2, picks.count)
        picks.page = PickPage("l", listOf(video(1), video(4)), false); picks.all(); assertEquals(3, picks.count)
        listOf(1, 2, 4).forEach { picks.turn(video(it)) }
        assertFalse("With none left choosing is over", picks.on)
    }

    @Test fun onlyWhatIsNotHereIsDownloaded() {
        val all = listOf(video(1), video(2), video(2), video(3).copy(live = true), video(4).copy(upcoming = true))
        assertEquals(listOf("yt:" + id(2)), toKeepOf(all, 720) { it == "yt:" + id(1) }.map { it.id })
    }

    @Test fun timeOfAListCountsWhatWasWatched() {
        val all = listOf(video(1, seconds = 100), video(2, seconds = 200).copy(watched = 50), video(3, seconds = 300))
        assertEquals(600L to 200L, listTime(all, mapOf(id(3) to 95)))
    }

    @Test fun aQueueComesBackAsItWas() {
        val line = KeptLine("Boats", listOf(video(1), video(2)), id(2))
        assertEquals(line, KeptLine.of(line.body())!!.let { it.copy(videos = it.videos) })
        store.keep("me", Thing(ThingKind.Queue, "last", line.body(), 1))
        assertEquals(id(2), store.lastLine("me")!!.at); assertNull(store.lastLine("you"))
    }

    @Test fun aSmartPlaylistTakesWhatFits() {
        val rule = SmartRule("s", "Short boats", words = "boat, ship", most = 20, days = 7)
        fun one(v: WatchVideo, seen: Int = 0) = SmartOne(v, v.age.takeIf { it.isNotBlank() }?.let(::ageOf), seen)
        val all = listOf(one(video(1, "A BOAT trip", age = "2 days ago")), one(video(2, "A ship", age = "1 day ago")), one(video(3, "A boat", age = "3 weeks ago")), one(video(4, "A boat", seconds = 3_000, age = "1 day ago")), one(video(5, "A boat", age = "1 day ago"), seen = 100), one(video(6, "A train", age = "1 day ago")), one(video(7, "A boat")))
        assertEquals(listOf(id(2), id(1)), rule.of(all).map { it.id })
        assertEquals(listOf(id(1), id(2)), rule.copy(order = SmartOrder.Old).of(all).map { it.id })
        assertTrue(id(5) in rule.copy(unseen = false).of(all).map { it.id })
        val kept = rule.copy(from = setOf(SmartFrom.Past, SmartFrom.Kept), least = 4, order = SmartOrder.Long)
        assertEquals(kept, SmartRule.of(Thing(ThingKind.Smart, "s", kept.body(), 1)))
    }

    @Test fun doublesAndLostOnesAreFound() {
        val rows = listOf(ListRow(video(1), "a"), ListRow(video(2), "b"), ListRow(video(1), "c"))
        assertEquals(listOf("c"), doublesOf(rows).map { it.setId })
        val all = rows + ListRow(video(9), "d") + ListRow(WatchVideo(id(8), "[x]"), "b8")
        assertEquals(listOf("d", "b8"), lostOf(rows, all).map { it.setId })
        assertTrue(lostOf(rows, rows).isEmpty())
    }

    @Test fun nobodysAnswerIsNoLostVideo() = runBlocking {
        val gone = lostHere((1..9).map { ListRow(video(it)) }) { asked -> if (asked == id(3)) false else if (asked == id(4)) null else true }
        assertEquals(listOf(id(3)), gone.map { it.video.id })
    }

    @Test fun downloadsKeepTheirHours() {
        val night = KeepRules(charging = false, hours = 23 * 60 to 6 * 60)
        assertTrue(night.open(23 * 60)); assertTrue(night.open(0)); assertFalse(night.open(6 * 60)); assertFalse(night.open(12 * 60))
        assertEquals(11 * 3_600_000L, night.waitMs(12 * 60)); assertEquals(0L, night.waitMs(30))
        val day = KeepRules(charging = true, hours = 8 * 60 to 10 * 60)
        assertTrue(day.allow(9 * 60, plugged = true)); assertFalse(day.allow(9 * 60, plugged = false)); assertFalse(day.allow(11 * 60, plugged = true))
        assertTrue(KeepRules(false, null).allow(5, false))
    }

    @Test fun aDownloadIsInOneFolder() {
        store.keepFolder(KeepFolder("a", "Trips", emptySet())); store.keepFolder(KeepFolder("b", "Talks", emptySet()))
        store.toFolder("yt:1", "a"); store.toFolder("yt:2", "a"); store.toFolder("yt:1", "b")
        assertEquals(mapOf("Trips" to setOf("yt:2"), "Talks" to setOf("yt:1")), store.keepFolders().associate { it.name to it.of })
        store.toFolder("yt:1", null); assertTrue(store.keepFolders().single { it.id == "b" }.of.isEmpty())
    }

    @Test fun downloadsStandInTheOrderAskedFor() {
        fun kept(n: Int, title: String, by: String, long: Int, big: Long) = Kept("yt:$n", true, title, by, seconds = long, got = big, at = n.toLong())
        val all = listOf(kept(1, "b", "Z", 5, 9), kept(2, "A", "y", 9, 1), kept(3, "c", "y", 1, 5))
        fun ids(order: KeptOrder) = order.of(all).joinToString("") { it.media.removePrefix("yt:") }
        assertEquals(listOf("321", "123", "213", "321", "213", "132"), KeptOrder.entries.map(::ids))
    }

    @Test fun watchedDownloadsGoAfterTheirDays() {
        val day = 86_400_000L; val now = 100 * day
        val kept = listOf(Kept("yt:" + id(1), true, "a", high = 720, state = KeepState.Done), Kept("yt:" + id(2), true, "b", high = 720, state = KeepState.Done), Kept("yt:" + id(3), true, "c", high = 720, state = KeepState.Done), Kept("jf:x:y", true, "d", state = KeepState.Done))
        val places = listOf(WatchPlace(video(1), 600_000, 600_000, now - 8 * day), WatchPlace(video(2), 600_000, 600_000, now - day), WatchPlace(video(3), 10_000, 600_000, now - 9 * day))
        assertEquals(listOf("yt:" + id(1)), seenOff(kept, places, now, 7).map { it.id }); assertTrue(seenOff(kept, places, now, 0).isEmpty())
    }

    @Test fun aDownloadGoesToTheCardAndBack() = runBlocking {
        val phone = files.newFolder("phone"); val card = files.newFolder("card"); var there = true
        val keep = KeepStore(phone, here) { card.takeIf { there } }; val one = Kept("yt:a", true, "A", high = 720)
        keep.add(listOf(one)); val folder = keep.folder("yt:a"); File(folder, KeepStore.MEDIA).writeText("picture"); File(folder, KeepStore.SOUND).writeText("sound"); File(folder, KeepStore.DONE).writeText("1")
        keep.change("yt:a") { it.copy(state = KeepState.Done, got = 12, size = 12) }
        assertTrue(keep.toCardOrBack("yt:a", card = true))
        assertTrue(keep.media("yt:a")!!.path.startsWith(card.path)); assertEquals("sound", keep.beside("yt:a", KeepStore.SOUND)!!.readText()); assertFalse(File(folder, KeepStore.MEDIA).exists())
        // Riff starts anew, once with the card and once without it: it is known either way.
        assertEquals(KeepState.Done to 12L, KeepStore(phone, here) { card }.of("yt:a")!!.let { it.state to it.got })
        there = false; assertNull(keep.media("yt:a")); assertEquals(KeepState.Done, KeepStore(phone, here).of("yt:a")!!.state); assertFalse(keep.toCardOrBack("yt:a", card = false)); there = true
        assertTrue(keep.toCardOrBack("yt:a", card = false)); assertEquals("picture", File(folder, KeepStore.MEDIA).readText()); assertFalse(keep.of("yt:a")!!.card)
        keep.toCardOrBack("yt:a", card = true); keep.remove(listOf("yt:a")); assertTrue(card.walkTopDown().none { it.isFile })
    }
}
