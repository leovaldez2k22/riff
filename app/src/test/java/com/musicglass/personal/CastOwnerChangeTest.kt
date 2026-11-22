package com.musicglass.personal

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

/** Roadmap 1.5.2: a resolution for the outgoing account never reaches the speaker after the switch. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CastOwnerChangeTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    @After fun close() = scope.cancel()

    private fun item(id: String) = MediaItem.Builder().setMediaId("yt:$id")
        .setMediaMetadata(MediaMetadata.Builder().setExtras(Bundle().apply { putString(ENTRY_ID, id) }).build()).build()

    /** A [Player] that answers from [items] and records every other call by name. */
    private fun player(items: List<MediaItem>, calls: MutableList<String>): Player =
        Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, args ->
            when (method.name) {
                "getMediaItemCount" -> items.size
                "getMediaItemAt" -> items[args!![0] as Int]
                "getCurrentMediaItemIndex" -> 0
                "getCurrentPosition" -> 0L
                "getPlayWhenReady" -> true
                "getPlaybackParameters" -> PlaybackParameters.DEFAULT
                "hashCode" -> 0
                "equals" -> false
                else -> { calls += method.name; null }
            }
        } as Player

    private val stream = ProviderStream("https://rr1.googlevideo.com/videoplayback?id=1", emptyMap(), "audio/mp4")

    @Test fun aResolutionThatFinishesAfterTheSwitchNeverReachesTheSpeaker() = runBlocking {
        val phone = mutableListOf<String>(); val speakerCalls = mutableListOf<String>(); val events = mutableListOf<String>()
        val local = player(listOf(item("a"), item("b")), phone)
        val gate = CompletableDeferred<Unit>(); var refused = 0
        val sync = CastSync(scope, { local }, { gate.await(); stream }, { events += it }) { refused++ }
        sync.remote = player(emptyList(), speakerCalls)
        sync.start(local)
        sync.ownerChanged()
        gate.complete(Unit)
        assertTrue("the speaker is stopped and emptied", speakerCalls.containsAll(listOf("stop", "clearMediaItems")))
        assertFalse("nothing of the outgoing owner is loaded", "setMediaItems" in speakerCalls)
        assertEquals("a cut-short resolution is not a refusal", 0, refused)
        assertFalse(events.any { it.startsWith("cast_refused") })
    }

    @Test fun withoutASwitchTheQueueStillReachesTheSpeaker() = runBlocking {
        val speakerCalls = mutableListOf<String>()
        val local = player(listOf(item("a"), item("b")), mutableListOf())
        val sync = CastSync(scope, { local }, { stream }, {}) {}
        sync.remote = player(emptyList(), speakerCalls)
        sync.start(local)
        assertTrue(speakerCalls.containsAll(listOf("setMediaItems", "prepare", "setPlayWhenReady")))
    }

    /** A speaker that keeps what it is given. */
    private fun speaker(held: MutableList<MediaItem>, calls: MutableList<String>): Player =
        Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, args ->
            when (method.name) {
                "getMediaItemCount" -> held.size
                "getMediaItemAt" -> held[args!![0] as Int]
                "getCurrentMediaItemIndex" -> 0
                "setMediaItems" -> { calls += "setMediaItems"; held.clear(); @Suppress("UNCHECKED_CAST") held += args!![0] as List<MediaItem>; null }
                "addMediaItem" -> { calls += "addMediaItem"; held += args!![0] as MediaItem; null }
                "hashCode" -> 0
                "equals" -> false
                else -> { calls += method.name; null }
            }
        } as Player

    @Test fun theSelectedSongStartsWithoutWaitingForTheNextOnes() = runBlocking {
        // 4.3.1: the speaker starts once the selected song is resolved; slow later songs follow in queue order.
        val calls = mutableListOf<String>(); val held = mutableListOf<MediaItem>()
        val local = player(listOf(item("a"), item("b"), item("c"), item("d")), mutableListOf())
        val slow = mapOf("yt:b" to CompletableDeferred<Unit>(), "yt:c" to CompletableDeferred())
        val sync = CastSync(scope, { local }, { slow[it.mediaId]?.await(); stream }, {}) {}
        sync.remote = speaker(held, calls)
        sync.start(local)
        assertEquals(listOf("yt:a"), held.map { it.mediaId })
        assertTrue(calls.containsAll(listOf("setMediaItems", "prepare", "setPlayWhenReady")))
        // c is ready before b, but is added after it.
        slow.getValue("yt:c").complete(Unit)
        assertEquals(listOf("yt:a"), held.map { it.mediaId })
        slow.getValue("yt:b").complete(Unit)
        assertEquals(listOf("yt:a", "yt:b", "yt:c", "yt:d"), held.map { it.mediaId })
    }

    @Test fun aSwitchWhileNotCastingLeavesTheSpeakerAlone() {
        val speakerCalls = mutableListOf<String>()
        val sync = CastSync(scope, { null }, { stream }, {}) {}
        sync.remote = player(emptyList(), speakerCalls)
        sync.ownerChanged()
        assertFalse("stop" in speakerCalls)
    }

    @Test fun queueEditWhileCastingWaitsForAsyncRemoveBeforeToppingUp() = runBlocking {
        // M3 H1: RemoteCastPlayer.removeMediaItems is async; calling topUp() before the removal lands truncates the Cast queue.
        val localItems = mutableListOf(item("a"), item("b"), item("c"), item("d"))
        val local = player(localItems, mutableListOf())
        val held = mutableListOf<MediaItem>()
        val listeners = mutableListOf<Player.Listener>()
        var pendingRemove: Pair<Int, Int>? = null
        val asyncSpeaker = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, args ->
            when (method.name) {
                "getMediaItemCount" -> held.size
                "getMediaItemAt" -> held[args!![0] as Int]
                "getCurrentMediaItemIndex" -> 0
                "getCurrentMediaItem" -> held.firstOrNull()
                "addListener" -> { listeners += args!![0] as Player.Listener; null }
                "removeListener" -> { listeners -= args!![0] as Player.Listener; null }
                "setMediaItems" -> { held.clear(); @Suppress("UNCHECKED_CAST") held += args!![0] as List<MediaItem>; null }
                "addMediaItem" -> { held += args!![0] as MediaItem; null }
                "removeMediaItems" -> { pendingRemove = (args!![0] as Int) to (args[1] as Int); null }
                "hashCode" -> 0
                "equals" -> false
                else -> null
            }
        } as Player
        val sync = CastSync(scope, { local }, { stream }, {}) {}
        sync.remote = asyncSpeaker
        sync.start(local)
        assertEquals(listOf("yt:a", "yt:b", "yt:c", "yt:d"), held.map { it.mediaId })

        // Insert "x" as Play Next on the phone while casting.
        localItems.add(1, item("x"))
        sync.localListener.onTimelineChanged(androidx.media3.common.Timeline.EMPTY, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
        val range = pendingRemove ?: error("expected async removeMediaItems")
        held.subList(range.first, range.second).clear()
        pendingRemove = null
        listeners.forEach { it.onTimelineChanged(androidx.media3.common.Timeline.EMPTY, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) }

        assertEquals(listOf("yt:a", "yt:x", "yt:b", "yt:c"), held.map { it.mediaId })
    }
}
