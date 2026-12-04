package com.musicglass.personal

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.os.Bundle
import android.os.Looper
import android.view.KeyEvent
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.test.core.app.ApplicationProvider
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.UUID

/** 0.46.0, item 5: how far an episode was heard, through every way of leaving it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
class EpisodeProgressTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val name = "places-${UUID.randomUUID()}.db"
    private val db = LibraryStateDb(context, name); private val epochs = ScopeEpochs(db).also { it.warm() }
    private val places = EpisodePlaces(db, epochs); private val me = "s2_" + "a".repeat(64)
    private var now = 1_000L; private var on = true
    private val scope = TestScope(StandardTestDispatcher())
    @After fun close() = db.close()

    private class Tape : SimpleBasePlayer(Looper.getMainLooper()) {
        private var tape = State.Builder().setAvailableCommands(Player.Commands.Builder().addAllCommands().build()).build()
        override fun getState(): State = tape
        fun change(edit: State.Builder.() -> Unit) { tape = tape.buildUpon().apply(edit).build(); invalidateState(); shadowOf(Looper.getMainLooper()).idle() }
        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> { tape = tape.buildUpon().setPlayWhenReady(playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST).build(); return Futures.immediateVoidFuture() }
        override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> { tape = tape.buildUpon().setCurrentMediaItemIndex(mediaItemIndex).setContentPositionMs(positionMs.coerceAtLeast(0)).build(); return Futures.immediateVoidFuture() }
        override fun handleRelease(): ListenableFuture<*> = Futures.immediateVoidFuture()
    }
    private val hour = 3_600_000L
    private fun item(id: String, music: Boolean = false, live: Boolean = false) = MediaItem.Builder().setMediaId("yt:$id").setMediaMetadata(MediaMetadata.Builder().setTitle("Episode $id").setArtist("The show")
        .setExtras(Bundle().apply { putBoolean("music", music); putBoolean("live", live); putString("albumId", "MPSPPLshow"); putString(ENTRY_ID, "entry-$id") }).build()).build()
    private val tape = Tape()
    private lateinit var keeper: EpisodeKeeper
    private fun start(vararg items: MediaItem, at: Long = 0) {
        if (!::keeper.isInitialized) { places.show(me, places.read(me)); tape.playbackState; keeper = EpisodeKeeper(scope, tape, places, { me }, { on }, { now }) { it() } }
        tape.change { setPlaylist(items.mapIndexed { i, m -> SimpleBasePlayer.MediaItemData.Builder("entry-$i-${m.mediaId}").setMediaItem(m).setDurationUs(hour * 1000).build() }); setCurrentMediaItemIndex(0); setContentPositionMs(at); setPlaybackState(Player.STATE_READY); setPlayWhenReady(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) } }
    /** Media3 moves the position on by itself while it plays; the tests say where it is. */
    private fun at(ms: Long) = tape.change { setContentPositionMs { ms } }
    private fun kept(id: String = A) = places.read(me)[id]

    @Test fun itIsWrittenEveryTenSecondsWhileItPlays() { start(item(A)); at(15_000); scope.testScheduler.advanceTimeBy(10_100)
        assertEquals(15_000, kept()!!.placeMs); assertEquals(hour, kept()!!.lengthMs); assertEquals("MPSPPLshow", kept()!!.showId); assertFalse(kept()!!.finished)
        at(25_000); now++; scope.testScheduler.advanceTimeBy(10_000); assertEquals(25_000, kept()!!.placeMs); assertEquals(25_000, places.shown[A]!!.placeMs) }
    @Test fun pausingWritesWhereItStopped() { start(item(A)); at(600_000); tape.pause(); shadowOf(Looper.getMainLooper()).idle(); assertEquals(600_000, kept()!!.placeMs) }
    @Test fun movingOnWritesWhereItWasLeft() { start(item(A), item(B)); at(700_000); tape.seekToNextMediaItem(); shadowOf(Looper.getMainLooper()).idle(); assertEquals(700_000, kept()!!.placeMs); assertNull(kept(B)) }
    @Test fun anotherQueueWritesWhereItWasLeft() { start(item(A)); at(800_000); start(item(S, music = true)); assertEquals(800_000, kept()!!.placeMs) }
    @Test fun closingWrites() { start(item(A)); at(900_000); keeper.close(); assertEquals(900_000, kept()!!.placeMs) }
    /** Nothing is called when the system ends the process: the last ten seconds at most are lost. */
    @Test fun afterTheProcessWasEndedItGoesOnFromTheLastTick() { start(item(A)); at(1_000_000); scope.testScheduler.advanceTimeBy(10_100)
        val again = LibraryStateDb(context, name); try { val next = EpisodePlaces(again, ScopeEpochs(again)); assertEquals(1_000_000L, next.read(me)[A]!!.resumeMs) } finally { again.close() } }
    @Test fun theEndMakesItFinishedAndTheNextTimeStartsAtTheStart() { start(item(A)); at(hour); tape.change { setPlaybackState(Player.STATE_ENDED) }
        assertTrue(kept()!!.finished); assertEquals(0, kept()!!.resumeMs); assertEquals(1f, kept()!!.part) }
    @Test fun oneLeftPartWayGoesOnThere() { places.put(places.ticket(me), EpisodePlace(A, "t", "s", null, null, 1_200_000, hour, false, 5)); start(item(A)); assertEquals(1_200_000, tape.currentPosition) }
    @Test fun aNamedPlaceIsKept() { places.put(places.ticket(me), EpisodePlace(A, "t", "s", null, null, 1_200_000, hour, false, 5)); start(item(A), at = 1); assertEquals(1, tape.currentPosition) }
    @Test fun songsAndStationsHaveNoPlace() { start(item(S, music = true)); at(60_000); tape.pause(); start(item(B, live = true)); at(60_000); tape.pause(); assertTrue(places.read(me).isEmpty()) }
    @Test fun aWrongTapLeavesNothing() { start(item(A)); at(4_000); tape.pause(); assertNull(kept()) }
    @Test fun withTheHistoryOffNothingIsRemembered() { on = false; start(item(A)); at(600_000); tape.pause(); keeper.close(); assertTrue(places.read(me).isEmpty()); assertTrue(places.shown.isEmpty()) }

    @Test fun finishedIsTheLastHalfMinuteOrThreeOfAHundred() { assertFalse(episodeFinished(hour - 120_000, hour)); assertTrue(episodeFinished(hour - 100_000, hour)); assertTrue(episodeFinished(600_000 - 30_000, 600_000)); assertFalse(episodeFinished(60_000, 90_000)); assertTrue(episodeFinished(88_000, 90_000)); assertFalse(episodeFinished(5, 0)) }
    @Test fun eachOwnerHasTheirOwnAndTheOlderWriteLoses() { val other = "s2_" + "b".repeat(64); val place = EpisodePlace(A, "t", "s", null, null, 50_000, hour, false, 10)
        assertEquals(StoreOutcome.Done, places.put(places.ticket(me), place)); places.put(places.ticket(me), place.copy(placeMs = 40_000, heardAt = 9))
        assertEquals(50_000, kept()!!.placeMs); assertTrue(places.read(other).isEmpty()) }
    @Test fun clearingTheHistoryClearsThemAndWhatWasOnItsWay() { val history = HistoryRepository(db, epochs, { now }); val ticket = places.ticket(me); val place = EpisodePlace(A, "t", "s", null, null, 50_000, hour, false, 10)
        places.put(ticket, place); val before = history.episodes.value; history.clear(me)
        assertTrue(places.read(me).isEmpty()); assertEquals(before + 1, history.episodes.value); assertEquals(StoreOutcome.Stale, places.put(ticket, place)); assertTrue(places.read(me).isEmpty()) }
    @Test fun onlyTheLastFiveHundredStay() { repeat(EPISODE_PLACES_KEPT + 3) { n -> places.put(places.ticket(me), EpisodePlace("ep%09d".format(n), "t", "s", null, null, 50_000, hour, false, n.toLong())) }
        val all = places.read(me); assertEquals(EPISODE_PLACES_KEPT, all.size); assertFalse("ep%09d".format(0) in all); assertEquals("ep%09d".format(EPISODE_PLACES_KEPT + 2), all.keys.first()) }
    @Test fun aDatabaseOfTheVersionBeforeGetsItsTableAndKeepsItsPlays() {
        val old = "old-${UUID.randomUUID()}.db"; LibraryStateDb(context, old).use { o -> HistoryRepository(o, ScopeEpochs(o).also { it.warm() }, { now }).let { h -> h.record(HistoryEntry("yt:$A", "Song", "Artist", null, 5, eventId = "e1"), h.ticket(me)) } }
        SQLiteDatabase.openDatabase(context.getDatabasePath(old).path, null, SQLiteDatabase.OPEN_READWRITE).use { it.execSQL("DROP TABLE episode_places"); it.version = 4 }
        LibraryStateDb(context, old).use { o -> val h = HistoryRepository(o, ScopeEpochs(o), { now }); assertEquals(1, h.count(me)); val p = EpisodePlaces(o, ScopeEpochs(o).also { it.warm() })
            assertEquals(StoreOutcome.Done, p.put(p.ticket(me), EpisodePlace(A, "t", "s", null, null, 50_000, hour, false, 10))); assertEquals(1, p.read(me).size) } }
    @Test fun aRecordTravelsAndNothingInItIsTrusted() { val place = EpisodePlace(A, "Title", "Show", "MPSPPLshow", "https://i.ytimg.com/vi/$A/hqdefault.jpg", 50_000, hour, false, 10)
        val line = episodeRecord(place).toString(); assertEquals(place, parseEpisodeRecord(JSONObject(line), 100_000))
        assertNull(parseEpisodeRecord(JSONObject(line).put("id", "no"), 1)); assertNull(parseEpisodeRecord(JSONObject(line).put("place", -5), 1)); assertNull(parseEpisodeRecord(JSONObject(line).put("title", ""), 1))
        assertNull(parseEpisodeRecord(JSONObject(line).put("show_id", "UCsomeone"), 1)!!.showId); assertNull(parseEpisodeRecord(JSONObject(line).put("artwork", "http://elsewhere/x"), 1)!!.picture) }

    // ---- the buttons outside the app

    private fun key(code: Int, down: Boolean = true) = Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, code))
    @Test fun aHeadsetGoesBackFifteenAndForwardThirtyInAnEpisode() { start(item(A), item(B)); at(60_000); tape.pause()
        assertTrue(episodeKey(tape, key(KeyEvent.KEYCODE_MEDIA_NEXT))); assertEquals(90_000, tape.currentPosition); assertTrue(episodeKey(tape, key(KeyEvent.KEYCODE_MEDIA_NEXT, down = false))); assertEquals(90_000, tape.currentPosition)
        assertTrue(episodeKey(tape, key(KeyEvent.KEYCODE_MEDIA_PREVIOUS))); assertEquals(75_000, tape.currentPosition); assertFalse(episodeKey(tape, key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)))
        assertTrue(episodeSkip(tape, EPISODE_BACK)); assertEquals(60_000, tape.currentPosition); assertFalse(episodeSkip(tape, TOGGLE_LIKE)) }
    @Test fun withASongThoseKeysAreTheSongs() { start(item(S, music = true), item(A)); assertFalse(episodeKey(tape, key(KeyEvent.KEYCODE_MEDIA_NEXT))) }
    @Test fun neverPastAnEnd() { start(item(A)); at(5_000); tape.pause(); skipInEpisode(tape, -15); assertEquals(0, tape.currentPosition); at(hour - 10_000); skipInEpisode(tape, 30); assertEquals(hour - 1000, tape.currentPosition) }
    @Test fun theNotificationShowsThem() { assertEquals(listOf(EPISODE_BACK, EPISODE_FORWARD), mediaButtons(MediaButtonState(likeable = true, liked = false, shuffle = false, episode = true)).map { it.sessionCommand?.customAction }) }

    private companion object { const val A = "aaaaaaaaaaa"; const val B = "bbbbbbbbbbb"; const val S = "sssssssssss" }
}
