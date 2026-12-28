package com.musicglass.personal

import android.content.Context
import android.os.Looper
import androidx.media3.datasource.PlaceholderDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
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
 * 1.0: YouTube Music's mixes ("All", "Popular", "Discover") for what autoplay adds. A real player and the real provider,
 * its requests answered here; every identifier and title is invented.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QueueMixesTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val world = shadowOf(context as android.app.Application).declareComponentUnbindable(android.content.ComponentName(context, SolverService::class.java)).let { ProviderWorld(context) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val events = PlaybackEventLog(context)
    private val order = PlaybackCommandOrder()
    private val player: ExoPlayer = ExoPlayer.Builder(context).setMediaSourceFactory(DefaultMediaSourceFactory(PlaceholderDataSource.FACTORY)).build()
    private val queue: QueueCoordinator = QueueCoordinator(context, scope, world.provider, SessionCoordinator({ world.provider.session.value }), OfflineMusicStore.get(context), events, order,
        AudioTransitionCoordinator(context, scope, world.runtime, events) { player }, { persistence }, InternalChange(), { player }) {}
    private val db = LibraryStateDb(context, "state-${UUID.randomUUID()}.db")
    private val rejected = File(context.filesDir, "rejected-${UUID.randomUUID()}.json")
    private val persistence: PlaybackPersistence = PlaybackPersistence(PlaybackSnapshotRepository(db, ScopeEpochs(db).also { it.warm() }, world.clock::wallTimeMillis, rejected) {},
        { CompletableDeferred(Unit) }, { "owner-a" }, { queue.radioSeed }, Dispatchers.Unconfined, radioMix = { queue.radioMix })
    @After fun close() { player.release(); scope.cancel(); world.close(); db.close(); rejected.delete() }

    private fun song(id: String) = """{"playlistPanelVideoRenderer":{"videoId":"$id","title":{"runs":[{"text":"Song $id"}]},"longBylineText":{"runs":[{"text":"Artist $id"}]},"navigationEndpoint":{"watchEndpoint":{"videoId":"$id"}}}}"""
    private fun chip(title: String, list: String, on: Boolean = false) = """{"chipCloudChipRenderer":{"text":{"runs":[{"text":"$title"}]},"isSelected":$on,"navigationEndpoint":{"queueUpdateCommand":{"fetchContentsCommand":{"watchEndpoint":{"playlistId":"$list","params":"mix-$list"}}}}}}"""
    private val save = """{"chipCloudChipRenderer":{"text":{"runs":[{"text":"Save"}]},"navigationEndpoint":{"modalEndpoint":{"modal":{}}}}}"""
    private val chips = listOf(chip("All", "RDAMVMfirst", on = true), chip("Popular", "RDATpopular"), chip("Discover", "RDATdiscover"))
    private fun page(songs: List<String>, next: String? = null, chips: List<String> = emptyList()) = ProviderWorld.Reply("""{"contents":{"musicQueueRenderer":{"header":{"musicQueueHeaderRenderer":{"buttons":[$save]}},"subHeaderChipCloud":{"chipCloudRenderer":{"chips":[${chips.joinToString(",")}]}},
        "content":{"playlistPanelRenderer":{"contents":[${songs.joinToString(",", transform = ::song)}]${next?.let { ""","continuations":[{"nextRadioContinuationData":{"continuation":"$it"}}]""" }.orEmpty()}}}}}}""")
    private fun named(kind: String, numbers: IntRange) = numbers.map { "$kind${it.toString().padStart(11 - kind.length, '0')}" }

    /** One song was started; YouTube Music follows it with "whole" songs and offers its mixes. */
    private fun start() {
        world.route = { call -> when (call.field("playlistId")) {
            "RDATpopular" -> if (call.continuation == null) page(named("popular", 1..3) + "whole000001", "popular-2") else page(named("popular", 4..5))
            "RDATdiscover" -> ProviderWorld.Reply("{}", status = 500)
            else -> page(listOf("first000001") + named("whole", 1..3), chips = chips)
        } }
        queue.restore(player, StoredSnapshot("owner-a", PlaybackSnapshot(listOf(SavedQueueItem("yt:first000001", "Song first000001", "Artist first000001")), 0, 0, radioSeed = "first000001"), 0))
    }
    private fun ids() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId.removePrefix("yt:") }
    private val extras get() = player.playlistMetadata.extras
    private fun until(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000L
        while (!condition()) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5); if (System.nanoTime() > end) fail("Timed out: $what ${ids()} $extras") }
    }
    private fun settled() = until("settled") { extras?.getBoolean("queueLoading") == false }

    @Test fun aMixTakesThePlaceOfWhatAutoplayAddedAndAllBringsItBack() {
        start()
        queue.replenish(player, onDemand = true); until("the first songs") { ids().size == 4 }; settled()
        assertEquals(listOf("All", "Popular", "Discover"), extras?.getStringArrayList("mixes")); assertEquals("All", extras?.getString("mix"))
        player.addMediaItem(1, queue.catalogItem(ProviderTrack("mine0000001", "Mine", "Me")))

        queue.chooseMix(player, "Popular")
        assertEquals("the chip answers at once", "Popular", extras?.getString("mix"))
        assertEquals("nothing leaves before the new songs are here", 5, ids().size)
        settled()
        assertEquals("the song playing and the user's own stay", listOf("first000001", "mine0000001") + named("popular", 1..3) + "whole000001", ids())
        assertEquals("RDATpopular", world.calls.last().field("playlistId")); assertEquals("mix-RDATpopular", world.calls.last().field("params"))

        queue.replenish(player, onDemand = true); until("the mix goes on") { ids().size == 8 }; settled()
        assertEquals(named("popular", 4..5), ids().takeLast(2)); assertEquals("Popular", extras?.getString("mix"))

        queue.chooseMix(player, "All"); settled()
        assertEquals(listOf("first000001", "mine0000001") + named("whole", 1..3), ids())
        assertNull(queue.radioMix)
    }

    @Test fun aMixThatCannotBeLoadedLeavesTheQueueAsItWas() {
        start()
        queue.replenish(player, onDemand = true); until("the first songs") { ids().size == 4 }; settled()
        val before = ids()
        queue.chooseMix(player, "Discover"); settled()
        assertEquals(before, ids()); assertEquals("All", extras?.getString("mix")); assertNull(queue.radioMix)
        queue.chooseMix(player, "Nothing of the kind"); queue.chooseMix(player, "All")
        assertEquals(before, ids())
    }

    @Test fun newOnesStayInTheMix() {
        start()
        queue.replenish(player, onDemand = true); until("the first songs") { ids().size == 4 }; settled()
        queue.chooseMix(player, "Discover"); assertEquals("Discover", extras?.getString("mix"))
        queue.chooseMix(player, "Popular"); assertEquals("a change of mind shows too", "Popular", extras?.getString("mix")); settled()
        queue.refreshSuggestions(player); until("new ones") { "popular0004" in ids() }; settled()
        assertEquals(listOf("first000001") + named("popular", 4..5), ids())
        assertEquals("Popular", extras?.getString("mix"))
    }

    @Test fun aRestoredQueueIsToldItsMixesWhenOpenedAndKeepsTheOneItHad() {
        start()
        queue.readMixes(player); until("the mixes") { extras?.getStringArrayList("mixes")?.size == 3 }
        assertEquals("opening the queue adds nothing", listOf("first000001"), ids())
        val asked = world.calls.size
        queue.readMixes(player); shadowOf(Looper.getMainLooper()).idle(); assertEquals("asked once", asked, world.calls.size)
        queue.chooseMix(player, "Popular"); settled()
        val kept = queue.radioMix
        val text = encodePlaybackSnapshot(PlaybackSnapshot(listOf(SavedQueueItem("yt:first000001", "Song first000001", "Artist first000001")), 0, 0, radioSeed = "first000001", radioMix = kept))
        queue.resetForNewQueue(); assertNull(queue.radioMix)
        queue.restore(player, StoredSnapshot("owner-a", decodePlaybackSnapshot(text)!!, 0))
        assertEquals(kept, queue.radioMix)
        queue.readMixes(player); until("the mixes again") { extras?.getString("mix") == "Popular" }
        queue.replenish(player, onDemand = true); until("the mix") { "popular0001" in ids() }
    }

    @Test fun moreSongsAskedForWhileTheMixesAreReadStillCome() {
        start()
        queue.readMixes(player); queue.replenish(player, onDemand = true)
        until("the songs") { ids().size == 4 }
        assertEquals("All", extras?.getString("mix"))
    }

    @Test fun anotherQueueForgetsTheMix() {
        start()
        queue.replenish(player, onDemand = true); until("the first songs") { ids().size == 4 }; settled()
        queue.chooseMix(player, "Popular"); queue.resetForNewQueue()
        repeat(40) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
        assertNull(extras?.getStringArrayList("mixes")); assertFalse("a late answer changes nothing", ids().any { it.startsWith("popular") })
    }

    @Test fun onlyWhatIsAMixIsRead() {
        fun read(vararg chips: String) = queueMixes(kotlinx.serialization.json.Json.parseToJsonElement("""{"musicQueueRenderer":{"header":{"musicQueueHeaderRenderer":{"buttons":[$save]}},"subHeaderChipCloud":{"chipCloudRenderer":{"chips":[${chips.joinToString(",")}]}}}}"""))
        assertEquals(listOf("All", "Popular", "Discover"), read(*chips.toTypedArray()).map { it.title })
        assertEquals("none said to be in use: the first is", listOf(true, false), read(chip("All", "RDa"), chip("Chill", "RDb")).map { it.whole })
        assertEquals("one alone is no choice", emptyList<QueueMix>(), read(save, chip("All", "RDa", on = true)))
        assertEquals(emptyList<QueueMix>(), read(chip("All", "RDa"), chip("Odd", "RD/../x")))
        assertNull(QueueMix.decode("Popular\nRD x\n")); assertNull(QueueMix.decode("Popular")); assertNull(QueueMix.decode(null))
    }
}
