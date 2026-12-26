package com.musicglass.personal

import android.content.Context
import android.os.Bundle
import android.os.Looper
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.datasource.PlaceholderDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

/**
 * Q11: the queue's commands and recommendations, apart from the service. A real player, the real provider with its
 * requests answered from fixtures, and a real store; every identifier, title and address is invented.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QueueCoordinatorTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    // The solver process does not exist here; its client is told so rather than handed an empty connection.
    private val world = shadowOf(context as android.app.Application).declareComponentUnbindable(android.content.ComponentName(context, SolverService::class.java)).let { ProviderWorld(context) }
    private val db = LibraryStateDb(context, "state-${UUID.randomUUID()}.db")
    private val rejected = File(context.filesDir, "rejected-${UUID.randomUUID()}.json")
    private val snapshots = PlaybackSnapshotRepository(db, ScopeEpochs(db).also { it.warm() }, world.clock::wallTimeMillis, rejected) {}
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val events = PlaybackEventLog(context)
    private val order = PlaybackCommandOrder()
    // Nothing is fetched or decoded here: every source refuses to open.
    private val player: ExoPlayer = ExoPlayer.Builder(context).setMediaSourceFactory(DefaultMediaSourceFactory(PlaceholderDataSource.FACTORY)).build()
    private val audio = AudioTransitionCoordinator(context, scope, world.runtime, events) { player }
    private val sessions = SessionCoordinator({ world.provider.session.value })
    private var resets = 0
    private val queue: QueueCoordinator = QueueCoordinator(context, scope, world.provider, sessions, OfflineMusicStore.get(context), events, order, audio,
        { persistence }, InternalChange(), { player }) { resets++ }
    private val persistence: PlaybackPersistence = PlaybackPersistence(snapshots, { CompletableDeferred(Unit) }, { "owner-a" }, { queue.radioSeed }, Dispatchers.Unconfined).also { it.start() }
    @After fun close() { player.release(); scope.cancel(); world.close(); db.close(); rejected.delete() }

    private fun saved(vararg ids: String, index: Int = 0, title: String = "Fixture Album") =
        PlaybackSnapshot(ids.map { SavedQueueItem(it, "Song ${it.takeLast(2)}", "Artist ${it.takeLast(2)}") }, index, 0, collectionTitle = title)
    private fun ticket(replaces: Boolean = true) = order.arrive(replaces)
    private fun ids() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
    private fun entries() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).entryId() }
    private fun stream(url: String = "https://rr1---sn-fixture.googlevideo.com/videoplayback?id=fixture") =
        ProviderStream(url, mapOf("User-Agent" to "fixture-agent"), "audio/webm", profileId = "fixture-profile", sourceVideoId = "fxsong00001")
    private fun streamArgs(vararg pairs: Pair<String, Any?>) = Bundle().apply {
        putString("url", "https://rr1---sn-fixture.googlevideo.com/videoplayback?id=fixture"); putString("videoId", "fxsong00001")
        putString("title", "Fixture Song 1"); putString("artist", "Fixture Artist")
        pairs.forEach { (k, v) -> when (v) { is String -> putString(k, v); is Boolean -> putBoolean(k, v); is Long -> putLong(k, v); is Bundle -> putBundle(k, v); null -> remove(k); else -> error(k) } }
    }
    private fun code(result: SessionResult) = result.resultCode
    @Test fun catalogRecoveryHonorsProfileExclusionsAndKeepsPositionAndPause() = kotlinx.coroutines.runBlocking {
        val original = queue.catalogItem(ProviderTrack("fxsong00001", "Song", "Artist"))
        player.setMediaItem(original, 42000)
        val resolver = world.runtime.resolver as ScriptedResolver
        resolver.enqueue().complete(Result.success(stream()))
        val step = RecoveryStep.Attempt(RecoveryAction.ExcludeProfile, 1, 0, 0, setOf("rejected-profile"))
        val outcome = queue.reload(original.entryId(), step) { _, _ -> error("unexpected recovery failure") }
        assertEquals(AttemptOutcome.Applied, outcome)
        assertEquals(setOf("rejected-profile"), resolver.requests().single().excludedProfiles)
        assertEquals(original.entryId(), player.currentMediaItem!!.entryId())
        assertEquals(42000L, player.currentPosition)
        assertFalse(player.playWhenReady)
        assertEquals("https", player.currentMediaItem!!.localConfiguration!!.uri.scheme)
    }
    private fun until(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000L
        while (!condition()) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5); if (System.nanoTime() > end) fail("Timed out: $what") }
    }

    /** Listen and Watch share the player: nothing of the side that is left may be there for a headset or a notification to start. */
    @Test fun leavingASideEmptiesThePlayerAndKeepsListensQueue() {
        player.setMediaItems(listOf("fxsong00001", "fxsong00002").map { queue.catalogItem(ProviderTrack(it, "Song", "Artist")) }, 1, 9_000); player.play()
        queue.clearForSide(player)
        assertEquals(0, player.mediaItemCount); assertFalse(player.playWhenReady); player.play(); assertEquals(0, player.mediaItemCount)
        val stored = snapshots.load("owner-a")!!; assertEquals(2, stored.snapshot.queue.size); assertEquals(1, stored.snapshot.index)
        persistence.save(player); assertEquals("An empty player does not clear it later", 2, snapshots.load("owner-a")!!.snapshot.queue.size)
        player.pause(); queue.restore(player, stored); assertEquals(2, player.mediaItemCount); assertEquals(1, player.currentMediaItemIndex); assertFalse("it comes back paused", player.playWhenReady)
    }

    // ---- what the service accepts as a resolved stream

    @Test fun aResolvedStreamIsAcceptedOnlyFromTheProvidersMediaHosts() {
        assertNotNull(providerStreamRequest(streamArgs()))
        assertNull(providerStreamRequest(streamArgs("url" to "http://rr1---sn-fixture.googlevideo.com/videoplayback")))
        assertNull(providerStreamRequest(streamArgs("url" to "https://googlevideo.com.example.invalid/videoplayback")))
        assertNull(providerStreamRequest(streamArgs("url" to "file:///data/data/other/files/a.mp3")))
        assertNull(providerStreamRequest(streamArgs("url" to null)))
        assertNull(providerStreamRequest(streamArgs("videoUrl" to "https://example.invalid/video")))
        assertNotNull(providerStreamRequest(streamArgs("videoUrl" to "https://rr2---sn-fixture.googlevideo.com/videoplayback")))
    }

    @Test fun aResolvedStreamNeedsWellFormedIdentifiersAndARegisteredSabrSelection() {
        assertNull(providerStreamRequest(streamArgs("videoId" to "short")))
        assertNull(providerStreamRequest(streamArgs("videoId" to "fxsong0000/")))
        assertNull(providerStreamRequest(streamArgs("streamVideoId" to "../../secret")))
        assertNull("a selection nobody registered", providerStreamRequest(streamArgs("sabrKey" to UUID.randomUUID().toString())))
        assertEquals("fxsong00002", providerStreamRequest(streamArgs("streamVideoId" to "fxsong00002"))!!.stream.sourceVideoId)
    }

    @Test fun onlyTheHeadersAStreamNeedsAreKeptAndTextIsBounded() {
        val headers = Bundle().apply { putString("User-Agent", "fixture-agent"); putString("Cookie", "fixture-cookie"); putString("Authorization", "fixture-auth"); putString("Referer", "https://music.youtube.com/") }
        val request = providerStreamRequest(streamArgs("headers" to headers, "title" to "T".repeat(500), "artworkUrl" to "http://example.invalid/art.jpg"))!!
        assertEquals(setOf("User-Agent", "Referer"), request.stream.headers.keys)
        assertEquals(180, request.track.title.length)
        assertNull("artwork from an unknown place is dropped", request.track.artworkUrl)
    }

    @Test fun aMusicVideoStreamPreservesNonMusicFlagSoPictureSwitchEnablesVideo() {
        val videoUrl = "https://rr2---sn-fixture.googlevideo.com/videoplayback"
        val request = providerStreamRequest(streamArgs(
            "music" to false,
            "includesVideo" to true,
            "videoUrl" to videoUrl,
            "videoMimeType" to "video/mp4",
        ))!!
        assertFalse("music=false must be preserved through provider stream handoff", request.track.isMusic)
        assertTrue(request.stream.includesVideo)
        assertEquals("video/mp4", request.stream.videoMimeType)
        val item = queue.providerItem(request.track, request.stream)
        assertTrue("music video item must pass takesPicture so C.TRACK_TYPE_VIDEO stays enabled", takesPicture(item))
        assertEquals(true, item.mediaMetadata.extras?.getBoolean("video"))
        assertEquals("video/mp4", item.mediaMetadata.extras?.getString("videoMimeType"))
    }

    // ---- a queue of catalog entries

    @Test fun aCollectionReplacesTheQueueWithEntriesThatAreLookedUpLater() {
        val result = queue.playCatalogQueue(player, Bundle().apply { putBoolean("autoplay", false) }, saved("yt:fxsong00001", "yt:fxsong00002", "yt:fxsong00003", index = 1), ticket()) { false }
        assertEquals(SessionResult.RESULT_SUCCESS, code(result))
        assertEquals(listOf("yt:fxsong00001", "yt:fxsong00002", "yt:fxsong00003"), ids())
        assertEquals(1, player.currentMediaItemIndex); assertFalse(player.playWhenReady)
        assertEquals(3, entries().filter { it.isNotEmpty() }.toSet().size)
        assertTrue((0 until 3).all { player.getMediaItemAt(it).localConfiguration!!.uri.scheme == "catalog" })
        assertEquals("Fixture Album", player.playlistMetadata.title.toString())
        assertNull("a collection does not start recommendations", queue.radioSeed)
        assertEquals("saved at once for its owner", 3, snapshots.load("owner-a")!!.snapshot.queue.size)
        assertEquals(1, resets)
    }

    @Test fun theRestOfAGrowingCollectionJoinsOnlyTheQueueItsRequestInstalled() {
        // 4.3.2: a tapped song plays from the loaded part; later pages are appended, duplicates included.
        val grow = Bundle().apply { putBoolean("autoplay", false); putString("growing", "request-1") }
        queue.playCatalogQueue(player, grow, saved("yt:fxsong00001", "yt:fxsong00002", index = 1), ticket()) { false }
        assertEquals(1, player.currentMediaItemIndex)
        fun append(request: String) = code(queue.playCatalogQueue(player, Bundle().apply { putString("appendTo", request); putBoolean("last", true) },
            saved("yt:fxsong00003", "yt:fxsong00001"), ticket(false)) { false })
        assertEquals("another request's pages are refused", SessionError.INFO_CANCELLED, append("request-2"))
        assertEquals(SessionResult.RESULT_SUCCESS, append("request-1"))
        assertEquals(listOf("yt:fxsong00001", "yt:fxsong00002", "yt:fxsong00003", "yt:fxsong00001"), ids())
        assertEquals("each occurrence keeps its own entry", 4, entries().toSet().size)
        assertEquals("the selected song is untouched", 1, player.currentMediaItemIndex)
        assertEquals("saved with the rest", 4, snapshots.load("owner-a")!!.snapshot.queue.size)
        assertEquals("the last page closes the request", SessionError.INFO_CANCELLED, append("request-1"))
        // A queue replaced in between is never added to.
        queue.playCatalogQueue(player, grow, saved("yt:fxsong00001"), ticket()) { false }
        queue.playCatalogQueue(player, Bundle().apply { putBoolean("autoplay", false) }, saved("yt:fxsong00005"), ticket()) { false }
        assertEquals(SessionError.INFO_CANCELLED, append("request-1"))
        assertEquals(listOf("yt:fxsong00005"), ids())
    }

    @Test fun aQueueWithAnythingButCatalogSongsIsRefusedAndNothingChanges() {
        queue.playCatalogQueue(player, Bundle(), saved("yt:fxsong00001"), ticket()) { false }
        val before = entries()
        assertEquals(SessionError.ERROR_BAD_VALUE, code(queue.playCatalogQueue(player, Bundle(), saved("yt:fxsong00002", "local:7"), ticket()) { false }))
        assertEquals(SessionError.ERROR_BAD_VALUE, code(queue.playCatalogQueue(player, Bundle(), saved("yt:../../etc/passwd"), ticket()) { false }))
        assertEquals(SessionError.ERROR_BAD_VALUE, code(queue.playCatalogQueue(player, Bundle(), null, ticket()) { false }))
        assertEquals(before, entries())
    }

    @Test fun aRequestFromAnEarlierOwnerOrOneAlreadyReplacedIsCancelled() {
        assertEquals(SessionError.INFO_CANCELLED, code(queue.playCatalogQueue(player, Bundle(), saved("yt:fxsong00001"), ticket()) { true }))
        val older = ticket(); ticket()
        assertEquals(SessionError.INFO_CANCELLED, code(queue.playCatalogQueue(player, Bundle(), saved("yt:fxsong00001"), older) { false }))
        assertEquals(0, player.mediaItemCount)
        assertEquals(SessionError.INFO_CANCELLED, code(queue.playProviderStream(player, streamArgs(), providerStreamRequest(streamArgs())!!, ticket()) { true }))
        assertEquals(0, player.mediaItemCount)
    }

    @Test fun aPauseMadeAfterAQueueWasAskedForWins() {
        val asked = ticket()
        order.userIntent(false)
        queue.playCatalogQueue(player, Bundle(), saved("yt:fxsong00001"), asked) { false }
        assertFalse(player.playWhenReady)
        assertEquals(1, player.mediaItemCount)
    }

    @Test fun undoPutsARemovedSongBackAtItsRow() {
        // Feature 26: the song left the third row; Undo asks for it back there.
        queue.playCatalogQueue(player, Bundle().apply { putBoolean("autoplay", false) }, saved("yt:fxsong00001", "yt:fxsong00002", "yt:fxsong00004"), ticket()) { false }
        val back = Bundle().apply { putBoolean("enqueueNext", false); putInt("insertAt", 2) }
        queue.playCatalogQueue(player, back, saved("yt:fxsong00003"), ticket(false)) { false }
        assertEquals(listOf("yt:fxsong00001", "yt:fxsong00002", "yt:fxsong00003", "yt:fxsong00004"), ids())
        // A row past the end (the queue shrank meanwhile) lands at the end.
        val far = Bundle().apply { putBoolean("enqueueNext", false); putInt("insertAt", 40) }
        queue.playCatalogQueue(player, far, saved("yt:fxsong00005"), ticket(false)) { false }
        assertEquals("yt:fxsong00005", ids().last())
    }

    private fun add(id: String) = queue.playCatalogQueue(player, Bundle().apply { putBoolean("enqueueNext", true) }, saved(id), ticket(false)) { false }

    @Test fun addedSongsPlayNextInTheOrderAddedAndNeverTwice() {
        queue.playCatalogQueue(player, Bundle().apply { putBoolean("autoplay", false) }, saved("yt:fxsong00001", "yt:fxsong00002", "yt:fxsong00003"), ticket()) { false }
        add("yt:fxsong00004"); add("yt:fxsong00005")
        assertEquals(listOf("yt:fxsong00001", "yt:fxsong00004", "yt:fxsong00005", "yt:fxsong00002", "yt:fxsong00003"), ids())
        add("yt:fxsong00003")
        assertEquals("already queued: never added twice", 5, player.mediaItemCount)
        // Owner, 13 Nov: it moves to play right after the current song, ahead of the earlier additions.
        assertEquals(listOf("yt:fxsong00001", "yt:fxsong00003", "yt:fxsong00004", "yt:fxsong00005", "yt:fxsong00002"), ids())
        add("yt:fxsong00001")
        assertEquals("the song playing stays where it is", listOf("yt:fxsong00001", "yt:fxsong00003", "yt:fxsong00004", "yt:fxsong00005", "yt:fxsong00002"), ids())
        add("yt:fxsong00006")
        assertEquals("a new song goes after the moved one and the earlier additions", "yt:fxsong00006", ids()[4])
        assertEquals(1, resets)
    }

    @Test fun aRearrangedAddedSongStaysWhereTheUserPutIt() {
        queue.playCatalogQueue(player, Bundle().apply { putBoolean("autoplay", false) }, saved("yt:fxsong00001", "yt:fxsong00002", "yt:fxsong00003"), ticket()) { false }
        add("yt:fxsong00004")
        player.moveMediaItem(1, 3)
        add("yt:fxsong00005")
        assertEquals(listOf("yt:fxsong00001", "yt:fxsong00005", "yt:fxsong00002", "yt:fxsong00003", "yt:fxsong00004"), ids())
    }

    // ---- shuffle: the list is the play order

    private val many = (1..9).map { "yt:fxsong0000$it" }.toTypedArray()
    private fun shuffled(index: Int) = queue.playCatalogQueue(player, Bundle().apply { putBoolean("autoplay", false) }, saved(*many).copy(index = index, shuffle = true), ticket()) { false }

    @Test fun shufflingAPlaylistOrdersItOnceWithTheChosenSongFirst() {
        shuffled(4)
        assertEquals(0, player.currentMediaItemIndex)
        assertEquals("yt:fxsong00005", ids().first())
        assertEquals(many.toSet(), ids().toSet())
        assertEquals(9, player.mediaItemCount)
        assertTrue(player.shuffleModeEnabled)
    }

    @Test fun anOutsideSongPlaysNextInAShuffledQueueUntilReshuffled() {
        shuffled(0)
        add("yt:fxoutside71")
        assertEquals("yt:fxoutside71", ids()[1])
        add("yt:fxoutside72")
        assertEquals("yt:fxoutside72", ids()[2])
        queue.queueOrder.reshuffle(player)
        add("yt:fxoutside73")
        assertEquals("a reshuffle ends what was waiting", "yt:fxoutside73", ids()[1])
    }

    @Test fun reshufflingKeepsTheSongPlayingAndBringsBackThePlayedOnes() {
        queue.playCatalogQueue(player, Bundle().apply { putBoolean("autoplay", false) }, saved(*many), ticket()) { false }
        player.seekTo(4, 12_000)
        val entry = player.currentMediaItem!!.entryId()
        val before = entries().toSet()
        queue.queueOrder.reshuffle(player)
        assertEquals(0, player.currentMediaItemIndex)
        assertEquals("the same entry", entry, player.currentMediaItem!!.entryId())
        assertEquals("not restarted", 12_000, player.currentPosition)
        assertEquals("the same entries, none new", before, entries().toSet())
        assertTrue(player.shuffleModeEnabled)
    }

    @Test fun turningShuffleOffGoesBackToTheOriginalOrderWithAddedSongsNext() {
        shuffled(3)
        add("yt:fxoutside71")
        player.shuffleModeEnabled = false
        queue.queueOrder.shuffleChanged(player, false)
        assertEquals(many.take(4) + "yt:fxoutside71" + many.drop(4), ids())
        assertEquals("yt:fxsong00004", player.currentMediaItem!!.mediaId)
        assertEquals(3, player.currentMediaItemIndex)
    }

    @Test fun turningShuffleOnFromAButtonShufflesOnce() {
        queue.playCatalogQueue(player, Bundle().apply { putBoolean("autoplay", false) }, saved(*many), ticket()) { false }
        queue.queueOrder.shuffleChanged(player, true)
        val once = ids()
        queue.queueOrder.shuffleChanged(player, true)
        assertEquals("told again, nothing more happens", once, ids())
        assertEquals("yt:fxsong00001", once.first())
        assertEquals(many.toSet(), once.toSet())
    }

    @Test fun replacingTheSelectedEntryKeepsItsIdentityAndIsCancelledWhenTheUserMovedOn() {
        queue.playCatalogQueue(player, Bundle().apply { putBoolean("autoplay", false) }, saved("yt:fxsong00001", "yt:fxsong00002"), ticket()) { false }
        val entry = entries()[0]
        val args = Bundle().apply { putLong("replacePosition", 42_000); putString("expectedEntry", entry) }
        assertEquals(SessionResult.RESULT_SUCCESS, code(queue.playCatalogQueue(player, args, saved("yt:fxvideo0001"), ticket(false)) { false }))
        assertEquals(listOf("yt:fxvideo0001", "yt:fxsong00002"), ids())
        assertEquals(entry, entries()[0]); assertEquals(42_000, player.currentPosition); assertFalse(player.playWhenReady)
        player.seekTo(1, 0)
        assertEquals(SessionError.INFO_CANCELLED, code(queue.playCatalogQueue(player, args, saved("yt:fxsong00003"), ticket(false)) { false }))
        assertEquals(listOf("yt:fxvideo0001", "yt:fxsong00002"), ids())
    }

    // ---- a resolved stream

    @Test fun aResolvedStreamStartsANewQueueAndItsAddressStaysInThisProcess() {
        val request = providerStreamRequest(streamArgs("headers" to Bundle().apply { putString("User-Agent", "fixture-agent") }))!!
        order.userIntent(false); val asked = ticket(); order.userIntent(false)
        assertEquals(SessionResult.RESULT_SUCCESS, code(queue.playProviderStream(player, streamArgs(), request, asked) { false }))
        val item = player.getMediaItemAt(0)
        assertEquals("googlevideo.com", item.localConfiguration!!.uri.host!!.takeLast(15))
        assertEquals(mapOf("User-Agent" to "fixture-agent"), queue.headersFor(item.localConfiguration!!.uri.toString()))
        assertSame(request.stream, queue.streamFor(item))
        assertEquals("one song starts recommendations from it", "fxsong00001", queue.radioSeed)
        // What is saved for the owner names the song, never where its audio came from.
        persistence.save(player)
        val stored = snapshots.load("owner-a")!!
        assertEquals(listOf("yt:fxsong00001"), stored.snapshot.queue.map { it.mediaId })
        assertNull(stored.snapshot.queue[0].localUri)
        assertFalse(encodePlaybackSnapshot(stored.snapshot).contains("googlevideo"))
        assertFalse(encodePlaybackSnapshot(stored.snapshot).contains("fixture-agent"))
        // A new queue: the old addresses can no longer be answered.
        queue.resetForNewQueue()
        assertTrue(queue.headersFor(item.localConfiguration!!.uri.toString()).isEmpty())
        assertNull(queue.streamFor(item)); assertNull(queue.radioSeed)
    }

    @Test fun streamsAndKeysGoWhenTheirEntryLeavesTheQueue() {
        // 4.2: keyed by entry, rebuilt copies replace their slot, and a removed entry gives its keys back at once.
        val request = providerStreamRequest(streamArgs("headers" to Bundle().apply { putString("User-Agent", "fixture-agent") }))!!
        order.userIntent(false); val asked = ticket(); order.userIntent(false)
        queue.playProviderStream(player, streamArgs(), request, asked) { false }
        val item = player.getMediaItemAt(0); val uri = item.localConfiguration!!.uri.toString()
        // The same entry with other metadata still finds its stream.
        val renamed = item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setTitle("Another title").build()).build()
        assertSame(request.stream, queue.streamFor(renamed))
        // Built again for the same entry: one copy held, not two. A crossfade copy is held until the crossfade lets it go.
        queue.providerItem(queue.trackFromItem(item), request.stream, item.entryId())
        val tail = queue.tailItem(item)
        assertEquals(2, queue.heldCounts().first)
        queue.tailReleased(item)
        assertEquals(1, queue.heldCounts().first)
        assertEquals(mapOf("User-Agent" to "fixture-agent"), queue.headersFor(uri))
        assertEquals(uri, tail.localConfiguration!!.uri.toString())
        // Still in the player: kept. Removed: gone.
        assertEquals(0, queue.trim(player))
        player.addMediaItem(queue.providerItem(queue.trackFromItem(item), request.stream))
        player.removeMediaItem(0)
        assertEquals(1, queue.trim(player))
        assertNull(queue.streamFor(item))
        assertEquals(1, queue.heldCounts().first)
        assertEquals(mapOf("User-Agent" to "fixture-agent"), queue.headersFor(uri))
        player.removeMediaItem(0); queue.trim(player)
        assertEquals(Triple(0, 0, 0), queue.heldCounts())
    }

    @Test fun aResolvedStreamCanReplaceTheSelectedEntryOrJoinTheQueue() {
        queue.playCatalogQueue(player, Bundle().apply { putBoolean("autoplay", false) }, saved("yt:fxsong00002", "yt:fxsong00003"), ticket()) { false }
        val entry = entries()[0]; val request = providerStreamRequest(streamArgs())!!
        queue.playProviderStream(player, streamArgs("replaceCurrent" to true, "position" to 9_000L, "expectedEntry" to entry), request, ticket(false)) { false }
        assertEquals(listOf("yt:fxsong00001", "yt:fxsong00003"), ids()); assertEquals(entry, entries()[0]); assertEquals(9_000, player.currentPosition)
        assertEquals(SessionError.INFO_CANCELLED, code(queue.playProviderStream(player, streamArgs("replaceCurrent" to true, "expectedEntry" to "someone-else"), request, ticket(false)) { false }))
        // The same recording is not queued twice.
        queue.playProviderStream(player, streamArgs("enqueue" to true), request, ticket(false)) { false }
        assertEquals(2, player.mediaItemCount)
        val other = providerStreamRequest(streamArgs("videoId" to "fxsong00009", "title" to "Another", "streamVideoId" to "fxsong00009"))!!
        queue.playProviderStream(player, streamArgs("enqueue" to true), other, ticket(false)) { false }
        assertEquals(listOf("yt:fxsong00001", "yt:fxsong00009", "yt:fxsong00003"), ids())
        assertEquals(1, resets)
    }

    // ---- saved queues

    @Test fun aSavedQueueIsLoadedPausedAndLooksItsSongsUpAgain() {
        val stored = StoredSnapshot("owner-a", PlaybackSnapshot(listOf(SavedQueueItem("yt:fxsong00001", "Song", "Artist"),
            SavedQueueItem("local:7", "File", "Artist", localUri = "content://media/external/audio/media/7")), 1, 30_000, shuffle = true, repeat = Player.REPEAT_MODE_ONE, radioSeed = "fxsong00001"), 1)
        player.playWhenReady = true
        queue.replaceWithSaved(player, stored)
        assertFalse("restoring never starts playback", player.playWhenReady)
        assertEquals(listOf("yt:fxsong00001", "local:7"), ids())
        assertEquals("catalog", player.getMediaItemAt(0).localConfiguration!!.uri.scheme)
        assertEquals("content://media/external/audio/media/7", player.getMediaItemAt(1).localConfiguration!!.uri.toString())
        assertEquals(1, player.currentMediaItemIndex); assertEquals(30_000, player.currentPosition)
        assertTrue(player.shuffleModeEnabled); assertEquals(Player.REPEAT_MODE_ONE, player.repeatMode)
        assertEquals("fxsong00001", queue.radioSeed)
        assertEquals("owner-a", persistence.owner)
        assertEquals(2, entries().filter { it.isNotEmpty() }.toSet().size)
    }

    @Test fun anOnDeviceFileReplacesTheQueueAndEndsRecommendations() {
        queue.playProviderStream(player, streamArgs(), providerStreamRequest(streamArgs())!!, ticket()) { false }
        val file = androidx.media3.common.MediaItem.Builder().setMediaId("local:7").setUri("content://media/external/audio/media/7").build()
        order.userIntent(false)
        assertEquals(SessionResult.RESULT_SUCCESS, code(queue.playLocal(player, file, order.arrive(true).also { order.userIntent(false) })))
        assertEquals(listOf("local:7"), ids()); assertNull(queue.radioSeed); assertFalse(player.playWhenReady)
    }

    // ---- recommendations

    /** The real player with the state a playing song has; nothing is decoded in these tests. */
    private fun playing() = object : ForwardingPlayer(player) {
        override fun getPlaybackState() = Player.STATE_READY
        override fun isPlaying() = true
    }

    @Test fun recommendationsAreAddedOnceAndOnlyThoseMayBePassedOver() {
        order.userIntent(false); val asked = ticket(); order.userIntent(false)
        queue.playProviderStream(player, streamArgs(), providerStreamRequest(streamArgs())!!, asked) { false }
        world.route = { ProviderWorld.Reply(providerFixture("watch-next.json")) }
        val before = queue.generation
        queue.replenish(playing())
        until("recommendations") { player.mediaItemCount == 3 && player.playlistMetadata.extras?.getBoolean("queueLoading") == false }
        assertEquals("the seed is not added again", listOf("yt:fxsong00001", "yt:fxsong00002", "yt:fxsong00003"), ids())
        assertEquals("Music from YouTube Music", player.playlistMetadata.subtitle.toString())
        assertEquals(before, queue.generation)
        val chosen = entries()[0]; val added = entries()[1]
        assertFalse(queue.isAutomatic(chosen)); assertTrue(queue.isAutomatic(added))
        assertFalse("a song the user chose is never passed over", queue.skipUnavailable(chosen))
        player.seekTo(1, 0)
        assertTrue(queue.skipUnavailable(added)); assertEquals(2, player.currentMediaItemIndex)
        assertFalse("nothing after the last entry", queue.skipUnavailable(entries()[2]))
    }

    @Test fun refreshingSuggestionsReplacesOnlyWhatAutoplayAdded() {
        // Owner, 13 Nov: the queue's refresh button keeps the song playing and the user's picks.
        order.userIntent(false); val asked = ticket(); order.userIntent(false)
        queue.playProviderStream(player, streamArgs(), providerStreamRequest(streamArgs())!!, asked) { false }
        world.route = { ProviderWorld.Reply(providerFixture("watch-next.json")) }
        queue.replenish(playing())
        until("recommendations") { player.mediaItemCount == 3 && player.playlistMetadata.extras?.getBoolean("queueLoading") == false }
        add("yt:fxsong00009")
        assertEquals(listOf("yt:fxsong00001", "yt:fxsong00009", "yt:fxsong00002", "yt:fxsong00003"), ids())
        var asks = 0
        world.route = { asks++; ProviderWorld.Reply(providerFixture("watch-next.json")) }
        queue.refreshSuggestions(playing())
        until("refreshed") { player.playlistMetadata.extras?.getBoolean("queueLoading") == false && asks > 0 }
        assertEquals("the user's pick stays; the songs just taken out do not come back",
            listOf("yt:fxsong00001", "yt:fxsong00009"), ids())
        assertTrue("a page with nothing new is followed by the next, at most three", asks in 1..3)
    }

    @Test fun recommendationsForAQueueThatWasReplacedAreDropped() {
        order.userIntent(false); val asked = ticket(); order.userIntent(false)
        queue.playProviderStream(player, streamArgs(), providerStreamRequest(streamArgs())!!, asked) { false }
        world.route = { ProviderWorld.Reply(providerFixture("watch-next.json")) }
        queue.replenish(playing())
        shadowOf(Looper.getMainLooper()).idle()
        queue.playCatalogQueue(player, Bundle().apply { putBoolean("autoplay", false) }, saved("yt:fxsong00007"), ticket()) { false }
        repeat(40) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertEquals(listOf("yt:fxsong00007"), ids())
        assertEquals("Fixture Album", player.playlistMetadata.title.toString())
    }

    @Test fun aFailedLookupSaysSoAndLeavesTheQueueAlone() {
        order.userIntent(false); val asked = ticket(); order.userIntent(false)
        queue.playProviderStream(player, streamArgs(), providerStreamRequest(streamArgs())!!, asked) { false }
        world.route = { ProviderWorld.Reply("{}", status = 500) }
        queue.replenish(playing())
        until("status") { player.playlistMetadata.subtitle?.toString()?.startsWith("Couldn't load recommendations") == true }
        assertEquals(1, player.mediaItemCount)
    }

    private fun addAll(vararg ids: String) = queue.playCatalogQueue(player, Bundle().apply { putBoolean("enqueueNext", true) }, saved(*ids), ticket(false)) { false }

    @Test fun severalPickedSongsPlayNextOnceInTheOrderTapped() {
        // Feature 22: after what the user already added next, in tap order; queued songs and repeats are left out.
        queue.playCatalogQueue(player, Bundle().apply { putBoolean("autoplay", false) }, saved("yt:fxsong00001", "yt:fxsong00002", "yt:fxsong00003"), ticket()) { false }
        add("yt:fxsong00009")
        addAll("yt:fxsong00006", "yt:fxsong00004", "yt:fxsong00006", "yt:fxsong00002", "yt:fxsong00005")
        assertEquals(listOf("yt:fxsong00001", "yt:fxsong00009", "yt:fxsong00006", "yt:fxsong00004", "yt:fxsong00005", "yt:fxsong00002", "yt:fxsong00003"), ids())
        assertEquals("The current song stays", 0, player.currentMediaItemIndex)
        assertEquals(1, resets)
    }

    @Test fun aBatchIsInsertedInOneChangeAndRefusesTwoUploadsOfOneRecordingWithinIt() {
        queue.playCatalogQueue(player, Bundle().apply { putBoolean("autoplay", false) }, saved("yt:fxsong00001", "yt:fxsong00002"), ticket()) { false }
        var changes = 0
        player.addListener(object : androidx.media3.common.Player.Listener {
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) { changes++ } })
        // Two uploads of one recording in the same batch: the second is refused, as Play next on it alone would be.
        val batch = PlaybackSnapshot(listOf(SavedQueueItem("yt:fxsong00007", "Same Song", "Singer"),
            SavedQueueItem("yt:fxsong00008", "Same Song (Official Video)", "Singer"), SavedQueueItem("yt:fxsong00009", "Other", "Singer")), 0, 0)
        queue.playCatalogQueue(player, Bundle().apply { putBoolean("enqueueNext", true) }, batch, ticket(false)) { false }
        assertEquals(listOf("yt:fxsong00001", "yt:fxsong00007", "yt:fxsong00009", "yt:fxsong00002"), ids())
        assertEquals("one addMediaItems for the whole batch", 1, changes)
    }

    @Test fun untitledSongsAreNotTakenForOneRecording() {
        queue.playCatalogQueue(player, Bundle().apply { putBoolean("autoplay", false) },
            PlaybackSnapshot(listOf(SavedQueueItem("yt:fxsong00001", "", "")), 0, 0), ticket()) { false }
        queue.playCatalogQueue(player, Bundle().apply { putBoolean("enqueueNext", true) },
            PlaybackSnapshot(listOf(SavedQueueItem("yt:fxsong00002", "", ""), SavedQueueItem("yt:fxsong00003", "", "")), 0, 0), ticket(false)) { false }
        assertEquals(listOf("yt:fxsong00001", "yt:fxsong00002", "yt:fxsong00003"), ids())
        assertTrue(sameRecording("yt:fxsong00002", null, null, ProviderTrack("fxsong00002", "", "")))
        assertFalse(sameRecording("yt:fxsong00002", null, null, ProviderTrack("fxsong00003", "", "")))
    }

    @Test fun aLargeBatchIsAddedWholeAfterTheAddedSongs() {
        fun unique(ids: List<String>) = PlaybackSnapshot(ids.map { SavedQueueItem(it, "Title $it", "Artist $it") }, 0, 0)
        val start = (1..1500).map { "yt:" + "q%010d".format(it) }
        queue.playCatalogQueue(player, Bundle().apply { putBoolean("autoplay", false) }, unique(start), ticket()) { false }
        val more = (1..500).map { "yt:" + "r%010d".format(it) }
        queue.playCatalogQueue(player, Bundle().apply { putBoolean("enqueueNext", true) }, unique(more), ticket(false)) { false }
        assertEquals(2000, player.mediaItemCount)
        assertEquals(more, ids().subList(1, 501)); assertEquals(start[1], ids()[501])
    }

    /** Runs [work] on a thread that is not main, as the decoding lane does. */
    private fun <T> offMain(work: () -> T): T {
        var out: Result<T>? = null
        Thread { out = runCatching(work) }.apply { start(); join(5_000) }
        return out!!.getOrThrow()
    }

    @Test fun aQueueBuiltOffMainIsInstalledOnMainAsTheOldPathWould() {
        val saved = saved("yt:fxsong00001", "yt:fxsong00002", "yt:fxsong00003", index = 1)
        val args = Bundle().apply { putBoolean("autoplay", false) }
        val scope = OfflineMusicStore.get(context).currentScope
        val prepared = offMain { queue.prepareCatalogQueue(saved, args, scope) }!!
        assertEquals("nothing reaches the player while it is built", 0, player.mediaItemCount)
        assertEquals(SessionResult.RESULT_SUCCESS, queue.install(player, prepared, ticket()) { false }.resultCode)
        assertEquals(listOf("yt:fxsong00001", "yt:fxsong00002", "yt:fxsong00003"), ids())
        assertEquals(1, player.currentMediaItemIndex); assertFalse(player.playWhenReady)
        assertEquals("Fixture Album", player.playlistMetadata.title.toString())
        assertEquals("every entry has its own identity", 3, entries().toSet().size)
        assertEquals(1, resets)
    }

    @Test fun aBuiltQueueIsDroppedWhenANewerRequestArrivedMeanwhile() {
        queue.playCatalogQueue(player, Bundle().apply { putBoolean("autoplay", false) }, saved("yt:fxsong00009"), ticket()) { false }
        val first = ticket()
        val prepared = offMain { queue.prepareCatalogQueue(saved("yt:fxsong00001"), Bundle(), "owner-a") }!!
        ticket()
        assertEquals(SessionError.INFO_CANCELLED, queue.install(player, prepared, first) { false }.resultCode)
        assertEquals(SessionError.INFO_CANCELLED, queue.install(player, prepared, ticket()) { true }.resultCode)
        assertEquals("the queue in place is untouched", listOf("yt:fxsong00009"), ids())
    }

    @Test fun oneBadEntryStillRejectsTheWholeBuiltQueue() {
        assertNull(queue.prepareCatalogQueue(saved("yt:fxsong00001", "local:42"), Bundle(), "owner-a"))
        assertNull(queue.prepareCatalogQueue(saved("yt:fxsong00001", "yt:bad"), Bundle(), "owner-a"))
    }

    @Test fun aBlockedSongIsPassedOverButTheOneTheUserStartedPlays() {
        // Feature 5: the never-play list of the account playing.
        val owner = OfflineMusicStore.get(context).currentScope
        val never = NeverPlayStore.get(context)
        val blocked = listOf("fxsong00001", "fxsong00002")
        blocked.forEach { never.add(owner, NeverPlayEntry(it, false)) }
        try {
            queue.playCatalogQueue(player, Bundle().apply { putBoolean("autoplay", false) }, saved("yt:fxsong00001", "yt:fxsong00002", "yt:fxsong00003"), ticket()) { false }
            queue.passNeverPlay(player)
            assertEquals("Chosen: it plays once", 0, player.currentMediaItemIndex)
            player.seekTo(1, 0); queue.passNeverPlay(player)
            assertEquals(2, player.currentMediaItemIndex)
            never.add(owner, NeverPlayEntry("fxsong00003", false))
            player.seekTo(1, 0); player.playWhenReady = true; queue.passNeverPlay(player)
            assertFalse("Nothing left that may play: it pauses", player.playWhenReady)
            assertEquals(context.getString(R.string.never_play_all_blocked), player.playlistMetadata.subtitle?.toString())
        } finally { (blocked + "fxsong00003").forEach { never.remove(owner, it, false) } }
    }

    @Test fun autoplayInstallSkipsStopAndReleasesOldStreamSlotsCleanly() {
        var stops = 0; var plays = 0
        val spy = object : ForwardingPlayer(player) {
            override fun stop() { stops++; super.stop() }
            override fun play() { plays++; super.play() }
        }
        val request = providerStreamRequest(streamArgs("headers" to Bundle().apply { putString("User-Agent", "fixture-agent") }))!!
        assertEquals(SessionResult.RESULT_SUCCESS, code(queue.playProviderStream(spy, streamArgs(), request, ticket()) { false }))
        val oldUri = player.getMediaItemAt(0).localConfiguration!!.uri.toString()
        assertEquals(Triple(1, 0, 1), queue.heldCounts())
        assertEquals(mapOf("User-Agent" to "fixture-agent"), queue.headersFor(oldUri))
        plays = 0

        // Rapid successive autoplay installs keep the audio pipeline warm (no stop()) and leak zero held slots.
        for (i in 1..3) {
            val id = "yt:fxsong0001$i"
            val prepared = queue.prepareCatalogQueue(saved(id), Bundle().apply { putBoolean("autoplay", true) }, "owner-a")!!
            assertEquals(SessionResult.RESULT_SUCCESS, code(queue.install(spy, prepared, ticket()) { false }))
            assertEquals(0, stops)
            assertEquals(i, plays)
            assertTrue(player.playWhenReady)
            assertEquals(Triple(0, 0, 0), queue.heldCounts())
            assertTrue(queue.headersFor(oldUri).isEmpty())
            assertEquals(listOf(id), ids())
            // Seed another held slot before the next switch to verify cleanup on every successive install.
            if (i < 3) queue.providerItem(ProviderTrack("fxsong0001$i", "Song", "Artist"), request.stream, entries()[0])
        }
        assertEquals(Triple(0, 0, 0), queue.heldCounts())
    }

    @Test fun nonAutoplayInstallAndPauseAfterTapStillStopPlayer() {
        var stops = 0
        val spy = object : ForwardingPlayer(player) {
            override fun stop() { stops++; super.stop() }
        }
        val silent = queue.prepareCatalogQueue(saved("yt:fxsong00001"), Bundle().apply { putBoolean("autoplay", false) }, "owner-a")!!
        assertEquals(SessionResult.RESULT_SUCCESS, code(queue.install(spy, silent, ticket()) { false }))
        assertEquals(1, stops)
        assertFalse(player.playWhenReady)

        val asked = ticket()
        order.userIntent(false)
        val pausedAfterTap = queue.prepareCatalogQueue(saved("yt:fxsong00002"), Bundle().apply { putBoolean("autoplay", true) }, "owner-a")!!
        assertEquals(SessionResult.RESULT_SUCCESS, code(queue.install(spy, pausedAfterTap, asked) { false }))
        assertEquals(2, stops)
        assertFalse(player.playWhenReady)
    }
}
