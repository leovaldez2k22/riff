package com.musicglass.personal.watch

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.input.key.Key
import androidx.test.core.app.ApplicationProvider
import com.musicglass.personal.HistoryRepository
import com.musicglass.personal.LibraryStateDb
import com.musicglass.personal.ProviderTrack
import com.musicglass.personal.R
import com.musicglass.personal.SIDE_RECORD
import com.musicglass.personal.ScopeEpochs
import com.musicglass.personal.WifiSyncLog
import com.musicglass.personal.WifiSyncStores
import com.musicglass.personal.PhoneSyncStore
import com.musicglass.personal.sideAccount
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Watch outside of its own pages: a copy of its data, other devices, the car, the home screen, icons and keys. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WatchOutsideTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val here = WatchStore(context, null); private val there = WatchStore(context, null)
    private val me = "s2_" + "b".repeat(64); private val now = 1_800_000_000_000L
    private val copy = WatchCopy(here) { me }; private val other = WatchCopy(there) { me }
    @After fun close() { here.close(); there.close() }
    private fun video(n: Int, seconds: Int = 600) = WatchVideo("fxvideo%04d".format(n), "Video $n", "Channel $n", "UCfx$n", seconds = seconds)
    private fun seen(store: WatchStore, n: Int, placeMs: Long, at: Long) = store.watched(me, watchTrack(video(n)), placeMs, 600_000, at)
    private fun fill() { seen(here, 1, 120_000, now); here.follow(me, WatchChannel("UCfollowed", "Followed", "https://example.com/a.jpg"), now); here.hide(me, "UChidden", true); here.makeList(me, "phone:1", "Later on", now)
        here.save(me, "phone:1", video(2), true, now); here.keep(me, ThingKind.Note, "UCfollowed", now) { put("words", "good") }; here.keep(me, ThingKind.Queue, "now", now) { put("name", "stays") } }

    @Test fun everythingGoesAlongAndWhatIsOnlyOfThisPhoneStays() { fill(); val all = copy.all(me); assertEquals(6, all.size); assertFalse(all.keys.any { it.startsWith("t|queue") })
        all.forEach { (id, body) -> assertTrue(id, other.put(me, id, body)) }; assertEquals(all, other.all(me))
        assertEquals(120_000L, there.place(me, video(1).id)); assertEquals(listOf("Video 2"), there.inList(me, "phone:1").map { it.title }); assertTrue("UChidden" in there.hidden(me)); assertEquals("Followed", there.followed(me).single().name) }
    @Test fun theLaterOneStays() { seen(here, 1, 120_000, now); seen(there, 1, 300_000, now + 1000); val id = "w|" + video(1).id; assertTrue(other.put(me, id, copy.all(me).getValue(id))); assertEquals(300_000L, there.place(me, video(1).id))
        assertTrue(copy.put(me, id, other.all(me).getValue(id))); assertEquals(300_000L, here.place(me, video(1).id)) }
    @Test fun whatCannotBeReadIsLeftOut() { for ((id, body) in listOf("w|short" to "{}", "w|" + video(1).id to "[", "x|1" to "{}", "t|queue|now" to "{\"body\":\"{}\"}", "t|note|UC1" to "{\"body\":3}", "s|list" to "{}", "w" to "{}")) assertFalse(id, copy.put(me, id, body)); assertTrue(copy.all(me).isEmpty()) }
    @Test fun whatWasTakenAwayThereGoesHere() { fill(); copy.all(me).keys.toList().forEach { copy.drop(me, it) }; assertTrue(copy.all(me).isEmpty()); assertNotNull(here.thing(me, ThingKind.Queue, "now")) }

    @Test fun anotherPhoneGetsItThroughAComputerThatDoesNotKnowIt() = runBlocking {
        fun phone(name: String, side: WatchCopy): Triple<LibraryStateDb, WifiSyncLog, PhoneSyncStore> { val db = LibraryStateDb(context, null); val log = WifiSyncLog(context, null)
            return Triple(db, log, PhoneSyncStore(log, WifiSyncStores(context, db, HistoryRepository(db, ScopeEpochs(db).also { it.warm() }, { now }), { listOf(me) }, wallTime = { now }, side = { side }), name, { now })) }
        val (db1, log1, one) = phone("one", copy); val (db2, log2, two) = phone("two", other)
        fill(); one.refresh(); val sent = log1.changesSince(0, 10_000).records.filter { it.kind == SIDE_RECORD }
        assertEquals(6, sent.size); assertTrue(sent.all { it.account == sideAccount(me) }); two.refresh(); two.merge(sent)
        assertEquals(120_000L, there.place(me, video(1).id)); assertEquals("nothing is sent back", 0, two.refresh())
        there.forget(me, video(1).id); assertEquals(1, two.refresh()); val gone = log2.changesSince(0, 10_000).records.single { it.deleted }; one.merge(listOf(com.musicglass.sync.SyncRecord(gone.kind, gone.account, gone.id, now + 5, gone.device, true))); assertEquals(0L, here.place(me, video(1).id))
        log1.close(); log2.close(); db1.close(); db2.close() }

    @Test fun theCarHasWhatWasBegun() = runBlocking { seen(here, 1, 120_000, now); seen(here, 2, 599_000, now + 1); seen(here, 3, 60_000, now + 2); here.hide(me, "UCfx3", true)
        val car = WatchCar(here, { true }, { me }, { false }) { null }; assertEquals(listOf("on", "later"), car.folders().map { it.id }); assertEquals(listOf(video(1).id), car.tracks("on")!!.map { it.videoId }); assertTrue(car.tracks("on")!!.all(ProviderTrack::watch)); assertEquals(120_000L, car.placeOf(video(1).id)); assertNull(car.tracks("subs")) }

    @Test fun tabsHaveAddresses() { assertEquals(WatchLink.Home, watchLinkOf(WATCH_HOME)); assertEquals(WatchLink.Tab(WatchRoot.Subs), watchLinkOf(WatchWay.Subs.address)); assertEquals(WatchLink.Tab(WatchRoot.Shorts), watchLinkOf(WatchWay.Shorts.address)); assertEquals(WatchLink.Tab(WatchRoot.Search), watchLinkOf(WatchWay.Search.address))
        assertEquals(WatchLink.Search("two words"), watchLinkOf("https://www.youtube.com/results?search_query=two+words")); assertEquals("WL", (watchLinkOf(WatchWay.Later.address) as WatchLink.List).id); assertEquals(video(1).id, (watchLinkOf(videoAddress(video(1).id)) as WatchLink.Video).id); assertNull(watchLinkOf("https://music.youtube.com/")) }
    @Test fun theIconLeadsToWatch() { publishWatchShortcuts(context); val all = context.getSystemService(android.content.pm.ShortcutManager::class.java).dynamicShortcuts; assertEquals(WatchWay.entries.map { it.key }.toSet(), all.map { it.id }.toSet()); assertEquals(WatchWay.entries.map { it.address }.toSet(), all.map { it.intent!!.dataString }.toSet())
        openedByWatch(Intent(all.first { it.id == "watch_subs" }.intent)); assertEquals(WatchLink.Tab(WatchRoot.Subs), WatchInbox.value); WatchInbox.value = null }

    @Test fun aRowOnTheHomeScreenOpensItsVideo() { val row = ShelfRow(video(1), .4f); val view = WatchWidgets.row(context, row, null).apply(context, FrameLayout(context)); assertEquals("Video 1", view.findViewById<TextView>(R.id.watch_row_title).text)
        val whole = WatchWidgets.views(context, 7, HomeShelf.GoOn).apply(context, FrameLayout(context)); assertEquals(context.getString(R.string.watch_car_on), whole.findViewById<TextView>(R.id.watch_widget_title).text)
        LayoutInflater.from(context).inflate(R.layout.watch_widget, null) }
    @Test fun newVideosAreKeptForTheHomeScreen() { WatchWidgets.keep(here, me, listOf(video(1), video(2)), now); assertEquals(listOf("Video 1", "Video 2"), WatchWidgets.shelved(here.thing(me, ThingKind.Queue, "shelf")!!.body).map { it.title }) }

    @Test fun keysDoWhatTheyDoOnYouTube() { fun deed(key: Key, shift: Boolean = false, full: Boolean = false, bare: Boolean = true) = keyDeed(key, shift, full, bare)
        assertEquals(KeyDeed.Toggle, deed(Key.K)); assertEquals(KeyDeed.FarBack, deed(Key.J)); assertEquals(KeyDeed.FarOn, deed(Key.L)); assertEquals(KeyDeed.Full, deed(Key.F)); assertEquals(KeyDeed.FrameOn, deed(Key.Period)); assertEquals(KeyDeed.Faster, deed(Key.Period, shift = true)); assertEquals(KeyDeed.Next, deed(Key.N, shift = true)); assertNull(deed(Key.N))
        // Arrows choose on a page, and belong to a video that fills the screen as long as nothing over it is chosen.
        assertNull(deed(Key.DirectionRight)); assertEquals(KeyDeed.On, deed(Key.DirectionRight, full = true)); assertNull(deed(Key.DirectionRight, full = true, bare = false)); assertEquals(KeyDeed.Controls, deed(Key.DirectionUp, full = true)); assertEquals(KeyDeed.Toggle, deed(Key.DirectionCenter, full = true)); assertNull(deed(Key.Enter))
        assertEquals(KeyDeed.Tenth, deed(Key.Seven)); assertEquals(7, tenthOf(Key.Seven)); assertEquals(3, tenthOf(Key.NumPad3)); assertNull(tenthOf(Key.A)) }
    /** What the keyboard on the screen sends is a finger's, and a finger puts the ring away. */
    @Test fun onlyARealKeyBringsTheRing() { val soft = android.view.KeyEvent.FLAG_SOFT_KEYBOARD
        assertTrue(ringKey(0, touching = false)); org.junit.Assert.assertFalse(ringKey(soft, touching = false)); org.junit.Assert.assertFalse(ringKey(soft or android.view.KeyEvent.FLAG_KEEP_TOUCH_MODE, touching = true))
        val keys = WatchKeys(); keys.down(soft, touching = false); org.junit.Assert.assertFalse(keys.byKeys); keys.down(0, touching = false); assertTrue(keys.byKeys)
        val turns = keys.pressed; keys.turned(); assertEquals(turns + 1, keys.pressed); keys.touched(); org.junit.Assert.assertFalse(keys.byKeys); keys.turned(); assertEquals(turns + 1, keys.pressed) }
    @Test fun theRingStandsOnlyAroundAPart() { assertNull(ringPlace(android.graphics.Rect(0, 0, 400, 800), 400, 800)); assertNull(ringPlace(android.graphics.Rect(), 400, 800)); assertNotNull(ringPlace(android.graphics.Rect(0, 10, 400, 300), 400, 800)) }
}
