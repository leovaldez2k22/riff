package com.musicglass.personal

import android.content.Context
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import com.google.common.util.concurrent.SettableFuture
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk = [36])
class PlaybackConnectionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun until(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000L
        while (!condition()) {
            shadowOf(Looper.getMainLooper()).idle()
            if (System.nanoTime() > deadline) fail("Controller did not reach expected state")
            Thread.sleep(5)
        }
    }

    @Test fun backgroundServiceDeathRebindsOnForegroundAndQueuedPauseWins() {
        ProviderWorld(context).use { world ->
            val first = ExoPlayer.Builder(context).build()
            val second = ExoPlayer.Builder(context).build()
            var session = MediaSession.Builder(context, first).setId("first").build()
            var builds = 0
            val gateway = MusicPlaybackGateway(context, world.runtime.copy(dispatchers = AppDispatchers())) { listener ->
                builds++
                MediaController.Builder(context, session.token).setListener(listener).buildAsync()
            }
            try {
                until { gateway.state.ready }
                gateway.backgrounded()
                session.release()
                until { !gateway.state.ready }
                assertEquals(1, builds)
                session = MediaSession.Builder(context, second).setId("second").build()
                second.setMediaItem(MediaItem.fromUri("file:///fixture.wav"))
                gateway.foregrounded()
                gateway.resume(); gateway.pause()
                until { gateway.state.ready && builds == 2 }
                shadowOf(Looper.getMainLooper()).idle()
                assertFalse("the final user intent survives rebinding", second.playWhenReady)
                gateway.foregrounded()
                assertEquals("foreground must not replace a live controller", 2, builds)
            } finally { gateway.close(); session.release(); first.release(); second.release() }
        }
    }

    @Test fun aCommandFromAFailedConnectionDoesNotRunOnALaterReconnect() {
        ProviderWorld(context).use { world ->
            val player = ExoPlayer.Builder(context).build()
            val session = MediaSession.Builder(context, player).setId("later").build()
            val failed = SettableFuture.create<MediaController>()
            var builds = 0
            val gateway = MusicPlaybackGateway(context, world.runtime.copy(dispatchers = AppDispatchers())) { listener ->
                if (++builds == 1) failed else MediaController.Builder(context, session.token).setListener(listener).buildAsync()
            }
            try {
                player.setMediaItem(MediaItem.fromUri("file:///fixture.wav"))
                gateway.resume()
                failed.setException(IllegalStateException("no service"))
                until { gateway.state.playback.failure != null }
                gateway.foregrounded()
                until { gateway.state.ready }
                shadowOf(Looper.getMainLooper()).idle()
                assertEquals(2, builds)
                assertFalse("the failed Play stays failed; the user presses it again", player.playWhenReady)
                assertNull("a working connection clears the notice", gateway.state.playback.failure)
            } finally { gateway.close(); session.release(); player.release() }
        }
    }

    @Test fun theSideThatIsLeftStartsNothingAnyMoreUntilItIsOpenAgain() {
        ProviderWorld(context).use { world ->
            val player = ExoPlayer.Builder(context).build(); val session = MediaSession.Builder(context, player).setId("left").build()
            val gateway = MusicPlaybackGateway(context, world.runtime.copy(dispatchers = AppDispatchers())) { listener -> MediaController.Builder(context, session.token).setListener(listener).buildAsync() }
            try {
                player.setMediaItem(MediaItem.fromUri("file:///fixture.wav")); until { gateway.state.ready }
                gateway.stopForSide(watch = true, leaving = true); gateway.resume(); shadowOf(Looper.getMainLooper()).idle(); assertFalse("a play that comes late", player.playWhenReady)
                gateway.staysOnSide(watch = false); gateway.resume(); until { player.playWhenReady }
            } finally { gateway.close(); session.release(); player.release() }
        }
    }

    @Test fun closingDuringConnectionCancelsFutureAndCannotReconnect() {
        ProviderWorld(context).use { world ->
            val connection = SettableFuture.create<MediaController>()
            var builds = 0
            val gateway = MusicPlaybackGateway(context, world.runtime.copy(dispatchers = AppDispatchers())) { builds++; connection }
            gateway.resume()
            gateway.close()
            gateway.foregrounded(); gateway.resume()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(connection.isCancelled)
            assertFalse(gateway.state.ready)
            assertEquals(1, builds)
        }
    }

    @Test fun queueRowsAreKeptAcrossEventsThatDoNotChangeTheQueueAndTheTickerRunsOnlyWhilePlayingOnScreen() {
        ProviderWorld(context).use { world ->
            val player = ExoPlayer.Builder(context).build()
            val session = MediaSession.Builder(context, player).setId("rows").build()
            val gateway = MusicPlaybackGateway(context, world.runtime.copy(dispatchers = AppDispatchers())) { listener ->
                MediaController.Builder(context, session.token).setListener(listener).buildAsync()
            }
            try {
                player.setMediaItems(listOf(MediaItem.fromUri("file:///a.wav"), MediaItem.fromUri("file:///b.wav")))
                until { gateway.state.ready && gateway.state.queue.size == 2 }
                val rows = gateway.state.queue
                player.volume = .4f; player.repeatMode = androidx.media3.common.Player.REPEAT_MODE_ALL
                until { gateway.state.repeat == androidx.media3.common.Player.REPEAT_MODE_ALL }
                assertSame("no queue rows were rebuilt for a volume step or a repeat change", rows, gateway.state.queue)
                player.addMediaItem(MediaItem.fromUri("file:///c.wav"))
                until { gateway.state.queue.size == 3 }
                assertFalse("paused: nothing ticks", gateway.tickScheduled)
                gateway.backgrounded(); gateway.foregrounded()
                assertFalse("still paused after coming back", gateway.tickScheduled)
            } finally { gateway.close(); session.release(); player.release() }
        }
    }
}
