package com.musicglass.personal

import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

/** Q11: saving and loading the queue, apart from the service. A real player and a real store; synthetic owners and songs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaybackPersistenceTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val clock = FakeClock()
    private val db = LibraryStateDb(context, "state-${UUID.randomUUID()}.db")
    private val epochs = ScopeEpochs(db).also { it.warm() }
    private val rejected = File(context.filesDir, "rejected-${UUID.randomUUID()}.json")
    private val snapshots = PlaybackSnapshotRepository(db, epochs, clock::wallTimeMillis, rejected) {}
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val ready = CompletableDeferred(Unit)
    private var owner = "owner-a"
    private var seed: String? = null
    // Writes run where they are sent, so each save is on disk when the call returns.
    private val persistence = PlaybackPersistence(snapshots, { ready }, { owner }, { seed }, Dispatchers.Unconfined).also { it.start() }
    private val player: ExoPlayer = ExoPlayer.Builder(context).build()
    @After fun close() { player.release(); scope.cancel(); db.close(); rejected.delete() }

    private fun song(id: String, title: String = "Song $id") = MediaItem.Builder().setMediaId("yt:$id").setUri("catalog://$id")
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist("Artist").setAlbumTitle("Album")
            .setExtras(Bundle().apply { putString(ENTRY_ID, UUID.randomUUID().toString()); putString("artistId", "UCfixture"); putBoolean("music", true) }).build()).build()
    private fun file(id: Long) = MediaItem.Builder().setMediaId("local:$id").setUri("content://media/external/audio/media/$id")
        .setMediaMetadata(MediaMetadata.Builder().setTitle("File $id").setArtist("Artist").build()).build()

    @Test fun aSavedQueueIsWrittenForItsOwnerWithWhatIsNeededToShowIt() {
        seed = "fixtureA001"
        player.setMediaItems(listOf(song("fixtureA001"), song("fixtureA002")), 1, 0)
        player.shuffleModeEnabled = true; player.repeatMode = Player.REPEAT_MODE_ALL
        persistence.save(player)
        assertEquals("owner-a", persistence.owner)
        val stored = snapshots.load("owner-a")!!
        assertEquals(listOf("yt:fixtureA001", "yt:fixtureA002"), stored.snapshot.queue.map { it.mediaId })
        assertEquals(1, stored.snapshot.index)
        assertTrue(stored.snapshot.shuffle); assertEquals(Player.REPEAT_MODE_ALL, stored.snapshot.repeat)
        assertEquals("fixtureA001", stored.snapshot.radioSeed)
        assertEquals("Song fixtureA002", stored.snapshot.queue[1].title)
        assertEquals("UCfixture", stored.snapshot.queue[1].artistId)
        assertNull("a catalog address is not a file to restore", stored.snapshot.queue[1].localUri)
        assertNull(snapshots.load(DEVICE_LOCAL_SCOPE_KEY))
    }

    @Test fun aVideoOfTheOtherSideLeavesTheSavedQueueAsItWas() {
        player.setMediaItems(listOf(song("fixtureA001"), song("fixtureA002"))); persistence.save(player)
        val video = song("fixtureV001").let { item -> item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(Bundle(item.mediaMetadata.extras).apply { putBoolean(WATCH_ITEM, true) }).build()).build() }
        player.setMediaItems(listOf(video)); persistence.save(player)
        assertEquals(listOf("yt:fixtureA001", "yt:fixtureA002"), snapshots.load("owner-a")!!.snapshot.queue.map { it.mediaId })
    }

    @Test fun onDeviceAudioBelongsToTheDeviceAndKeepsItsAddress() {
        player.setMediaItems(listOf(file(7), file(8)))
        persistence.save(player)
        assertEquals(DEVICE_LOCAL_SCOPE_KEY, persistence.owner)
        assertEquals("content://media/external/audio/media/8", snapshots.load(DEVICE_LOCAL_SCOPE_KEY)!!.snapshot.queue[1].localUri)
        assertNull(snapshots.load("owner-a"))
    }

    @Test fun anUnverifiedAccountSavesNothingForProviderSongs() {
        owner = UNVERIFIED_SCOPE_KEY
        player.setMediaItems(listOf(song("fixtureA001")))
        assertNull(persistence.capture(player))
        assertEquals("", persistence.owner)
        assertNull(snapshots.load(UNVERIFIED_SCOPE_KEY))
    }

    @Test fun emptyingTheQueueClearsOnlyItsOwnOwner() {
        player.setMediaItems(listOf(file(7))); persistence.save(player)
        player.setMediaItems(listOf(song("fixtureA001"))); persistence.save(player)
        assertNull("replaced by another kind of queue: no longer resumable", snapshots.load(DEVICE_LOCAL_SCOPE_KEY))
        snapshots.save(snapshots.ticket("owner-b"), PlaybackSnapshot(listOf(SavedQueueItem("yt:fixtureB001", "Other", "Artist")), 0, 0))
        player.clearMediaItems(); persistence.save(player)
        assertNull(snapshots.load("owner-a"))
        assertNotNull("another owner's queue is untouched", snapshots.load("owner-b"))
        assertEquals("", persistence.owner)
    }

    @Test fun aQueueTakenFromThePlayerForAnAccountSwitchStaysSaved() = runBlocking {
        player.setMediaItems(listOf(song("fixtureA001"), song("fixtureA002")), 1, 0)
        val pending = persistence.capture(player)!!
        // A later routine capture does not stop the committed write.
        persistence.capture(player)
        assertEquals(StoreOutcome.Done, persistence.commit(pending))
        persistence.release(); player.clearMediaItems(); persistence.save(player)
        assertEquals("the outgoing owner keeps its queue", 2, snapshots.load("owner-a")!!.snapshot.queue.size)
        assertEquals(snapshots.load("owner-a")!!.snapshot.queue.map { it.mediaId }, persistence.load("owner-a")!!.snapshot.queue.map { it.mediaId })
    }

    @Test fun aQueueLeftForTheOtherSideOfTheAppStaysSavedWithItsPlace() {
        player.setMediaItems(listOf(song("fixtureA001"), song("fixtureA002")), 1, 7_000)
        persistence.keep(persistence.capture(player)!!); persistence.release(); player.clearMediaItems(); persistence.save(player)
        val stored = snapshots.load("owner-a")!!.snapshot; assertEquals(2, stored.queue.size); assertEquals(1, stored.index); assertEquals(7_000, stored.positionMs)
    }
    @Test fun anAdoptedQueueIsClearedWhenItsOwnerEmptiesIt() {
        snapshots.save(snapshots.ticket("owner-a"), PlaybackSnapshot(listOf(SavedQueueItem("yt:fixtureA001", "Song", "Artist")), 0, 0))
        persistence.adopt("owner-a")
        assertEquals("owner-a", persistence.owner)
        persistence.save(player)
        assertNull(snapshots.load("owner-a"))
    }

    @Test fun onlyTheNewestOfSeveralCapturedSavesIsWritten() {
        // The writer is held back, as it is while the disk is busy.
        val held = PlaybackPersistence(snapshots, { ready }, { owner }, { seed }, Dispatchers.Unconfined)
        player.setMediaItems(listOf(song("fixtureA001"), song("fixtureA002")), 0, 0); held.save(player)
        player.seekTo(1, 0); held.save(player)
        assertNull(snapshots.load("owner-a"))
        held.start()
        assertEquals(1, snapshots.load("owner-a")!!.snapshot.index)
    }

    @Test fun theLastStateIsWrittenBeforeClosingAndNothingAfter() {
        player.setMediaItems(listOf(song("fixtureA001"), song("fixtureA002")), 0, 0); persistence.save(player)
        player.seekTo(1, 0)
        persistence.flushAndClose(player)
        assertTrue(persistence.closed)
        assertEquals(1, snapshots.load("owner-a")!!.snapshot.index)
        // Teardown empties the player; that must not read as the owner emptying the queue.
        player.clearMediaItems(); persistence.save(player); persistence.flushAndClose(player)
        assertEquals(2, snapshots.load("owner-a")!!.snapshot.queue.size)
        persistence.flushAndClose(null)
    }

    @Test fun aWriteHeldPastTheBoundDoesNotHoldTheMainThreadAndStillLands() {
        // R-C2, 3.2.3: the writer is stuck (a busy disk, a long queue); the caller must get its thread back at the bound.
        val release = java.util.concurrent.CountDownLatch(1)
        val pool = java.util.concurrent.Executors.newSingleThreadExecutor().also { it.execute { release.await() } }
        val closing = PlaybackPersistence(snapshots, { ready }, { owner }, { seed }, pool.asCoroutineDispatcher(), flushWaitMs = 100).also { it.start() }
        player.setMediaItems(listOf(song("fixtureA001"), song("fixtureA002")), 1, 0)
        val started = System.nanoTime()
        closing.flushAndClose(player)
        val waitedMs = (System.nanoTime() - started) / 1_000_000
        assertTrue("returned after ${waitedMs} ms", waitedMs in 90..1_000)
        assertNull("not written yet: the writer is still held", snapshots.load("owner-a"))
        release.countDown()
        var landed = snapshots.load("owner-a")
        repeat(500) { if (landed == null) { Thread.sleep(10); landed = snapshots.load("owner-a") } }
        assertEquals("the save lands once the writer is free", 1, landed!!.snapshot.index)
        // A second flush is a no-op: nothing is captured after closing.
        val again = System.nanoTime(); closing.flushAndClose(player)
        assertTrue((System.nanoTime() - again) / 1_000_000 < 90)
        pool.shutdown()
    }

    @Test fun aWriteThatFinishesInTimeReturnsAtOnce() {
        val closing = PlaybackPersistence(snapshots, { ready }, { owner }, { seed }, Dispatchers.Unconfined, flushWaitMs = 10_000).also { it.start() }
        player.setMediaItems(listOf(song("fixtureA001")), 0, 0)
        val started = System.nanoTime()
        closing.flushAndClose(player)
        assertTrue((System.nanoTime() - started) / 1_000_000 < 5_000)
        assertNotNull(snapshots.load("owner-a"))
        assertTrue("the flushed capture is known to be stored", closing.lastStored > 0)
    }

    @Test fun aPositionChangeWritesOnlyTheCheckpointAndLoadsWithIt() {
        // 3.2.1: the queue is written once; later saves move only where the player is.
        player.setMediaItems((1..40).map { song("fixtureC%03d".format(it)) }, 3, 0); persistence.save(player)
        val payload = { db.readableDatabase.rawQuery("SELECT payload,checkpoint FROM playback_snapshots WHERE scope='owner-a'", null)
            .use { it.moveToFirst(); it.getString(0) to it.getString(1) } }
        val (body, first) = payload()
        assertNull("a new queue carries its own position", first)
        player.seekTo(7, 1_234); player.shuffleModeEnabled = true; persistence.save(player)
        val (same, checkpoint) = payload()
        assertEquals("the queue text is not rewritten", body, same)
        assertNotNull(checkpoint)
        val loaded = snapshots.load("owner-a")!!.snapshot
        assertEquals(7, loaded.index); assertEquals(1_234, loaded.positionMs); assertTrue(loaded.shuffle)
        // A changed queue writes the whole queue again and drops the checkpoint.
        player.removeMediaItem(39); persistence.save(player)
        val (changed, cleared) = payload()
        assertNotEquals(body, changed); assertNull(cleared)
        assertEquals(39, snapshots.load("owner-a")!!.snapshot.queue.size)
    }

    @Test fun anUnchangedPausedQueueIsNotSentAgain() {
        player.setMediaItems(listOf(song("fixtureA001")), 0, 0)
        val first = persistence.capture(player, routine = true)
        assertNotNull(first)
        assertNull("the same owner, queue and position", persistence.capture(player, routine = true))
        player.seekTo(0, 5_000)
        assertNotNull(persistence.capture(player, routine = true))
        assertNotNull("a capture for a commit is never skipped", persistence.capture(player))
    }

    @Test fun aSaveForADeletedOwnerIsNotStoredAndNotReportedAsAFailure() {
        // 3.2.2: Stale is the owner's data being deleted meanwhile, not a storage failure.
        val said = mutableListOf<String>()
        val failing = PlaybackPersistence(snapshots, { ready }, { owner }, { seed }, Dispatchers.Unconfined, events = { said += it }).also { it.start() }
        player.setMediaItems(listOf(song("fixtureA001")), 0, 0); failing.save(player)
        val stored = failing.lastStored
        assertTrue(stored > 0); assertTrue(said.isEmpty())
        snapshots.delete("owner-a")
        player.seekTo(0, 9_000); failing.save(player)
        assertEquals("a save for an owner deleted meanwhile is not stored", stored, failing.lastStored)
        assertTrue("and not reported as a failure", said.isEmpty())
    }

    @Test fun theNewestOfTheOwnersAndTheDevicesQueueIsLoadedOnceOlderStateHasMoved() = runBlocking {
        val moving = CompletableDeferred<Unit>()
        val waiting = PlaybackPersistence(snapshots, { moving }, { owner }, { seed }, Dispatchers.Unconfined)
        clock.wall = 1_000; snapshots.save(snapshots.ticket("owner-a"), PlaybackSnapshot(listOf(SavedQueueItem("yt:fixtureA001", "Song", "Artist")), 0, 0))
        clock.wall = 2_000; snapshots.save(snapshots.ticket(DEVICE_LOCAL_SCOPE_KEY), PlaybackSnapshot(listOf(SavedQueueItem("local:7", "File", "Artist", localUri = "content://media/external/audio/media/7")), 0, 0))
        clock.wall = 3_000; snapshots.save(snapshots.ticket("owner-b"), PlaybackSnapshot(listOf(SavedQueueItem("yt:fixtureB001", "Other", "Artist")), 0, 0))
        val loading = scope.async { waiting.loadNewest() }
        assertFalse("waits for older state to be moved", loading.isCompleted)
        moving.complete(Unit)
        assertEquals("another owner's newer queue is never offered", DEVICE_LOCAL_SCOPE_KEY, loading.await()!!.ownerKey)
        owner = UNVERIFIED_SCOPE_KEY
        assertEquals(DEVICE_LOCAL_SCOPE_KEY, waiting.loadNewest()!!.ownerKey)
    }

    @Test fun aFailedMoveOfOlderStateIsNothingSavedButACancelledCallerStaysCancelled() = runBlocking {
        val failed = CompletableDeferred<Unit>().also { it.completeExceptionally(IllegalStateException("disk")) }
        assertNull(PlaybackPersistence(snapshots, { failed }, { owner }, { seed }, Dispatchers.Unconfined).loadNewest())
        val never = CompletableDeferred<Unit>()
        val waiting = PlaybackPersistence(snapshots, { never }, { owner }, { seed }, Dispatchers.Unconfined)
        var finishedNormally = false
        val caller = scope.async { waiting.loadNewest(); finishedNormally = true }
        caller.cancel(); caller.join()
        assertTrue(caller.isCancelled)
        assertFalse("cancellation is not turned into an empty result", finishedNormally)
    }
}
